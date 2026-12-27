package org.treeWare.model.operator

import org.treeWare.metaModel.FieldType
import org.treeWare.metaModel.Multiplicity
import org.treeWare.metaModel.getFieldsMeta
import org.treeWare.metaModel.getFieldTypeMeta
import org.treeWare.metaModel.getMetaName
import org.treeWare.metaModel.getMultiplicityMeta
import org.treeWare.metaModel.isKeyFieldMeta
import org.treeWare.model.core.*
import org.treeWare.model.operator.set.aux.SET_AUX_NAME
import org.treeWare.model.operator.set.aux.SetAux
import org.treeWare.model.operator.set.aux.getSetAux
import org.treeWare.model.traversal.AbstractLeader1ModelVisitor
import org.treeWare.model.traversal.AbstractLeaderManyModelVisitor
import org.treeWare.model.traversal.TraversalAction
import org.treeWare.model.traversal.forEach

data class Difference(
    val createModel: MutableEntityModel,
    val deleteModel: MutableEntityModel,
    val updateModel: MutableEntityModel,
    val entityFactory: EntityFactory
) {
    // Entities in createModel/deleteModel that were themselves created/deleted
    // (as opposed to ancestors of changed elements). Recorded during
    // difference() so toSetRequest() can distinguish itself-created/deleted
    // (CREATE/DELETE aux) from ancestors (no aux or UPDATE aux). These sets
    // hold references to entities inside createModel/deleteModel; the models
    // themselves carry no set_ aux.
    internal val createdEntities = mutableSetOf<MutableEntityModel>()
    internal val deletedEntities = mutableSetOf<MutableEntityModel>()
    // Full (unstripped) copies of wholesale-deleted entities, keyed by their
    // stripped counterparts in deleteModel. Wholesale entities are stripped
    // to keys-only at the source so delete() removes them whole, but
    // toSetRequest() needs the full subtrees to mark every descendant for
    // deletion: set() only deletes a subtree when the request explicitly
    // empties it.
    internal val deletedFullCopies = mutableMapOf<MutableEntityModel, MutableEntityModel>()

    fun isDifferent(): Boolean =
        !createModel.isEmpty() || !deleteModel.isEmpty() || !updateModel.isEmpty()

    /**
     * Combines the create, delete and update models into a single set-request
     * model with `set_` aux data.
     *
     * The three difference models themselves carry no `set_` aux. Aux is set
     * only on the returned set-request model: itself-created/deleted entities
     * (recorded during difference()) get CREATE/DELETE, entities with update
     * content below get UPDATE, entities with created content below get
     * UPDATE, and delete-only subtrees get UPDATE when they detach marked
     * fields (including dropped sets) while DELETE-marked descendants apply
     * below them, and no aux when they are pure pass-throughs. DELETE aux
     * is reserved for whole-subtree removals: marking a surviving entity
     * DELETE would make strict set() fail on its retained content. Deleted
     * single (non-composition) fields inside UPDATE and DELETE parents are
     * marked DELETE (their values are irrelevant: marked fields are detached
     * whatever they carry). Associations are values: updating one replaces
     * the old path completely, and deleting one detaches the whole field.
     *
     * Itself-deleted (wholesale) entities are expanded into explicit subtree
     * deletes: the entity itself and every descendant carry DELETE aux and
     * key fields are copied for matching. set() only deletes a subtree when
     * the request explicitly lists it, so the keys-only stripping used in
     * deleteModel is not enough here. The expansion runs after the
     * aux-marking traversal since attaching fields during traversal is
     * unsafe.
     */
    fun toSetRequest(): MutableEntityModel {
        val output = entityFactory(null)
        union(listOf(createModel, deleteModel, updateModel), output)
        val wholesaleDeleted = mutableListOf<Pair<MutableEntityModel, MutableEntityModel?>>()
        val visitor = object : AbstractLeader1ModelVisitor<TraversalAction>(TraversalAction.CONTINUE) {
            override fun visitEntity(entity: EntityModel): TraversalAction {
                val mutable = entity as? MutableEntityModel ?: return TraversalAction.CONTINUE
                if (isCompositionKey(mutable)) return TraversalAction.CONTINUE
                val createCorr = createModel.findCorrespondingEntity(mutable) as? MutableEntityModel
                if (createCorr != null && createdEntities.contains(createCorr)) {
                    mutable.setAux(SET_AUX_NAME, SetAux.CREATE)
                    return TraversalAction.CONTINUE
                }
                val deleteCorr = deleteModel.findCorrespondingEntity(mutable) as? MutableEntityModel
                if (deleteCorr != null && deletedEntities.contains(deleteCorr)) {
                    mutable.setAux(SET_AUX_NAME, SetAux.DELETE)
                    wholesaleDeleted.add(mutable to deletedFullCopies[deleteCorr])
                    return TraversalAction.CONTINUE
                }
                val updateCorr = updateModel.findCorrespondingEntity(mutable) as? MutableEntityModel
                if (updateCorr != null && !updateCorr.isEmpty()) {
                    mutable.setAux(SET_AUX_NAME, SetAux.UPDATE)
                    markDeletedFieldsIn(mutable, createCorr, deleteCorr, updateCorr)
                    return TraversalAction.CONTINUE
                }
                // Ancestors with created content anywhere below stay UPDATE so
                // valued creates merge via the delegate.
                if (createCorr != null && !createCorr.isEmpty()) {
                    mutable.setAux(SET_AUX_NAME, SetAux.UPDATE)
                    markDeletedFieldsIn(mutable, createCorr, deleteCorr, updateCorr)
                    return TraversalAction.CONTINUE
                }
                // Delete-only subtrees are merged, never whole-removed: only
                // itself-deleted (wholesale) entities carry DELETE aux (marked
                // above). A partial entity survives in the new tree, so it is
                // marked UPDATE when it has fields to detach (null markers,
                // including dropped sets) and left unmarked when it is a pure
                // pass-through: its descendants carry their own aux. Marking
                // a surviving entity DELETE would make strict set() mistake
                // it for a whole-subtree delete and fail on the retained
                // content. The correspondence models are subtree-aware
                // (content below propagates up), so a marked ancestor here
                // never has update or create content below it.
                if (deleteCorr != null && !deleteCorr.isEmpty()) {
                    if (hasDetachableDeleteContent(mutable, createCorr, deleteCorr, updateCorr)) {
                        mutable.setAux(SET_AUX_NAME, SetAux.UPDATE)
                        markDeletedFieldsIn(mutable, createCorr, deleteCorr, updateCorr)
                    }
                }
                return TraversalAction.CONTINUE
            }
        }
        forEach(output, visitor, false)
        wholesaleDeleted.forEach { (outputEntity, fullCopy) ->
            if (fullCopy != null) expandExplicitDelete(outputEntity, fullCopy)
            else stripToKeys(outputEntity)
        }
        return output
    }

    /**
     * Returns a copy of the delete model with every entity marked DELETE:
     * valued non-key singles are nulled into field-deletion markers (the
     * shape [delete] consumes directly, since it ignores aux), and
     * wholesale-deleted entities are stripped to keys-only. This is not a
     * valid set-request (field deletions need field-level DELETE aux there);
     * for `set()`, use [toSetRequest], which expands wholesale deletes into
     * explicit subtree deletes with field-level DELETE aux.
     *
     * An empty delete model yields an empty request with no aux (there is
     * nothing to set).
     */
    fun annotateDeleteModel(): MutableEntityModel {
        val output = entityFactory(null)
        // NOTE: fully-qualified so this resolves to CopyKt.copy rather than
        // the copy() member generated for this data class.
        org.treeWare.model.operator.copy(deleteModel, output)
        if (output.isEmpty()) return output
        val wholesaleDeleted = mutableSetOf<MutableEntityModel>()
        val visitor = object : AbstractLeader1ModelVisitor<TraversalAction>(TraversalAction.CONTINUE) {
            override fun visitEntity(entity: EntityModel): TraversalAction {
                val mutable = entity as? MutableEntityModel ?: return TraversalAction.CONTINUE
                if (isCompositionKey(mutable)) return TraversalAction.CONTINUE
                mutable.setAux(SET_AUX_NAME, SetAux.DELETE)
                val deleteCorr = deleteModel.findCorrespondingEntity(mutable) as? MutableEntityModel
                if (deleteCorr != null && deletedEntities.contains(deleteCorr)) {
                    wholesaleDeleted.add(mutable)
                    return TraversalAction.CONTINUE
                }
                // Partially-deleted entity: null valued non-key singles into
                // field-deletion markers. Keys are identity and composition
                // children carry their own DELETE aux.
                mutable.fields.values.forEach { field ->
                    val single = field as? MutableSingleFieldModel ?: return@forEach
                    if (isKeyField(single) || isCompositionField(single)) return@forEach
                    if (single.value != null) single.setValue(null)
                }
                return TraversalAction.CONTINUE
            }
        }
        forEach(output, visitor, false)
        wholesaleDeleted.forEach { stripToKeys(it) }
        return output
    }

    /**
     * Expands a stripped wholesale-deleted [target] into an explicit subtree
     * delete using [source] (the full deleted subtree saved during
     * difference()): every descendant composition entity carries DELETE aux,
     * key fields are copied for matching, and valued non-key singles
     * (including associations) are nulled into field-deletion markers so the
     * target is emptied for the whole removal. Composition-key contents
     * (identity) are copied whole with no aux. Keyless composition singles
     * and sets need nothing in the target: keyless compositions have no
     * identity to match by, and unmarked singles die with the
     * whole-removed entity. Entities without composition children need no
     * expansion:
     * they are already keys-only, which names the entity itself for whole
     * removal (same-row singles never block).
     *
     * The expansion is a [forEach] traversal of [source] with
     * [ExplicitDeleteExpansionVisitor], which builds the [target] side as it
     * goes (field values themselves are copied with the `copy` operator).
     */
    private fun expandExplicitDelete(target: MutableEntityModel, source: EntityModel) {
        forEach(source, ExplicitDeleteExpansionVisitor(target), false)
    }

    /**
     * Returns true if [outputEntity] has fields that a DELETE aux would
     * detach: null sets (dropped compositions riding along from the union),
     * or valued singles that [markDeletedFieldsIn] would mark DELETE. Pure
     * pass-through entities (only DELETE-marked descendants) return false
     * and stay unmarked.
     */
    private fun hasDetachableDeleteContent(
        outputEntity: MutableEntityModel,
        createParent: MutableEntityModel?,
        deleteParent: MutableEntityModel?,
        updateParent: MutableEntityModel?
    ): Boolean {
        outputEntity.fields.values.forEach { outputField ->
            if (isKeyField(outputField)) return@forEach
            if (outputField is SetFieldModel && outputField.isNull) return true
        }
        val deleteFieldsParent = deleteParent ?: return false
        // Mirror markDeletedFieldsIn: a valued single present in the delete
        // model but in neither create nor update models is marked DELETE and
        // needs a marked parent to detach it.
        return outputEntity.fields.keys.any { fieldName ->
            val outputField = outputEntity.getField(fieldName) as? MutableSingleFieldModel ?: return@any false
            if (isKeyField(outputField) || isCompositionField(outputField)) return@any false
            if (outputField.value == null) return@any false
            val inDelete = deleteFieldsParent.getField(fieldName) != null
            val inCreate = createParent?.getField(fieldName) != null
            val inUpdate = updateParent?.getField(fieldName) != null
            inDelete && !inCreate && !inUpdate
        }
    }

    /**
     * Marks DELETE aux on the deleted fields of [outputEntity]: non-key,
     * non-composition singles (including associations) present in the delete
     * model but in neither create nor update models, and null (dropped)
     * sets. Values are kept as-is: marked fields are detached whatever they
     * carry. Never marks keys (identity) or compositions (deletions of
     * compositions are expressed via DELETE entities, not marked fields).
     */
    private fun markDeletedFieldsIn(
        outputEntity: MutableEntityModel,
        createParent: MutableEntityModel?,
        deleteParent: MutableEntityModel?,
        updateParent: MutableEntityModel?
    ) {
        val aux = getSetAux(outputEntity)
        if (aux != SetAux.UPDATE && aux != SetAux.DELETE) return
        val deleteFieldsParent = deleteParent ?: return
        // Snapshot field names to avoid surprises while marking fields.
        val fieldNames = outputEntity.fields.keys.toList()
        fieldNames.forEach { fieldName ->
            val outputField = outputEntity.getField(fieldName) as? MutableFieldModel ?: return@forEach
            if (isKeyField(outputField)) return@forEach
            // Only dropped (null) sets are marked here; other sets and
            // single compositions are handled via their members and entities.
            if (outputField is SetFieldModel) {
                if (!outputField.isNull) return@forEach
            } else if (isCompositionField(outputField)) return@forEach
            val inDelete = deleteFieldsParent.getField(fieldName) != null
            val inCreate = createParent?.getField(fieldName) != null
            val inUpdate = updateParent?.getField(fieldName) != null
            if (inDelete && !inCreate && !inUpdate) outputField.setAux(SET_AUX_NAME, SetAux.DELETE)
        }
    }
}

/**
 * Builds an explicit subtree delete into a stripped wholesale-deleted target
 * while traversing the full deleted source subtree with `forEach` (see
 * `Difference#toSetRequest`). The target side mirrors the `copy` operator's
 * visitor: target counterparts are pushed when visited and popped when left,
 * so composition members are created bottom-up with keys and DELETE aux.
 * Singles need nothing in the target (unmarked singles die with the
 * whole-removed entity); field values themselves are copied with the `copy`
 * operator where identity must be preserved.
 */
private class ExplicitDeleteExpansionVisitor(
    private val targetRoot: MutableEntityModel
) : AbstractLeader1ModelVisitor<TraversalAction>(TraversalAction.CONTINUE) {
    private val targetStack = ArrayDeque<MutableElementModel>()

    override fun visitEntity(entity: EntityModel): TraversalAction {
        val target = if (targetStack.isEmpty()) targetRoot
        else {
            // Composition members are matched by keys: copy the keys for
            // matching and mark DELETE so set() removes them whole once the
            // listed deletions empty them.
            val newMember = targetStack.first().getOrNewValue() as MutableEntityModel
            copyKeys(entity, newMember)
            newMember.setAux(SET_AUX_NAME, SetAux.DELETE)
            newMember
        }
        targetStack.addFirst(target)
        // Entities without composition children need no expansion: they are
        // already keys-only, which names the entity itself for whole removal.
        if (!hasCompositionChildren(entity)) return TraversalAction.ABORT_SUB_TREE
        return TraversalAction.CONTINUE
    }

    override fun leaveEntity(entity: EntityModel) {
        val target = targetStack.removeFirst() as MutableEntityModel
        // NOTE: entities are added to set-fields only after the entity has
        // key fields (copied in visitEntity above).
        val targetParent = targetStack.firstOrNull() ?: return
        if (targetParent.elementType == ModelElementType.SET_FIELD)
            (targetParent as MutableSetFieldModel).addValue(target)
    }

    override fun visitSingleField(field: SingleFieldModel): TraversalAction {
        val targetParent = targetStack.first() as MutableEntityModel
        if (isKeyField(field)) {
            // Keys are identity (already copied in visitEntity): push a dummy
            // so leave pops symmetrically without touching the target.
            targetStack.addFirst(targetParent)
            return TraversalAction.ABORT_SUB_TREE
        }
        val value = field.value
        if (value is EntityModel && isCompositionKey(value)) {
            // Composition-key contents are identity: copy whole with no aux.
            copy(field, targetParent.getOrNewField(getFieldName(field)))
            targetStack.addFirst(targetParent)
            return TraversalAction.ABORT_SUB_TREE
        }
        if (value is EntityModel && isCompositionField(field) &&
            value.fields.values.any { isKeyField(it) }
        ) {
            // A keyed composition value is expanded as its own entity:
            // its counterpart is created in visitEntity on the way down.
            targetStack.addFirst(targetParent.getOrNewField(getFieldName(field)))
            return TraversalAction.CONTINUE
        }
        if (value is EntityModel && isCompositionField(field)) {
            // A keyless composition value has no identity to match by: mark
            // the field itself for deletion so the whole field is detached.
            targetParent.getOrNewField(getFieldName(field)).setAux(SET_AUX_NAME, SetAux.DELETE)
        }
        // Anything else needs nothing in the target: valued or null singles
        // are irrelevant (unmarked singles die with the whole-removed
        // entity). Push a dummy so leave pops symmetrically.
        targetStack.addFirst(targetParent)
        return TraversalAction.ABORT_SUB_TREE
    }

    override fun leaveSingleField(field: SingleFieldModel) {
        targetStack.removeFirst()
    }

    override fun visitSetField(field: SetFieldModel): TraversalAction {
        val targetParent = targetStack.first() as MutableEntityModel
        if (isKeyField(field)) {
            // Keys are identity: push a dummy so leave pops symmetrically
            // without touching the target.
            targetStack.addFirst(targetParent)
            return TraversalAction.ABORT_SUB_TREE
        }
        if (!field.isNull) {
            val firstMember = field.values.firstOrNull() as? EntityModel
            if (firstMember != null && firstMember.fields.values.any { isKeyField(it) }) {
                // Keyed members are expanded one by one: member counterparts are
                // created in visitEntity on the way down.
                targetStack.addFirst(targetParent.getOrNewField(getFieldName(field)) as MutableSetFieldModel)
                return TraversalAction.CONTINUE
            }
        }
        // Anything else drops the whole set: null sets, and sets whose
        // members have no identity to match by, are marked on the field
        // itself so the whole field is detached. Non-entity members carry
        // no deletable identity. Push a dummy so leave pops symmetrically.
        targetParent.getOrNewField(getFieldName(field)).setAux(SET_AUX_NAME, SetAux.DELETE)
        targetStack.addFirst(targetParent)
        return TraversalAction.ABORT_SUB_TREE
    }

    override fun leaveSetField(field: SetFieldModel) {
        targetStack.removeFirst()
    }

    // Helpers

    private fun copyKeys(source: EntityModel, target: MutableEntityModel) {
        source.fields.values.forEach { keyField ->
            if (isKeyField(keyField)) copy(keyField, target.getOrNewField(getFieldName(keyField)))
        }
    }

    /**
     * Returns true if [source] holds composition children: single
     * compositions with entity values or non-null sets holding member
     * entities. Only such entities need explicit expansion; childless
     * entities are already keys-only, which names them whole.
     */
    private fun hasCompositionChildren(source: EntityModel): Boolean =
        source.fields.values.any { field ->
            if (isKeyField(field)) false
            else when (field) {
                is SingleFieldModel -> {
                    val value = field.value
                    value is EntityModel && !isCompositionKey(value)
                }
                is SetFieldModel -> !field.isNull && field.values.any { it is EntityModel }
                else -> false
            }
        }
}

fun newDifference(entityFactory: EntityFactory): Difference {
    return Difference(
        entityFactory(null),
        entityFactory(null),
        entityFactory(null),
        entityFactory
    )
}

fun difference(
    oldModel: EntityModel,
    newModel: EntityModel,
    entityFactory: EntityFactory,
): Difference {
    val differenceVisitor = DifferenceVisitor(entityFactory)
    forEach(listOf(oldModel, newModel), differenceVisitor, false)
    return differenceVisitor.output
}

private class DifferenceVisitor(
    private val entityFactory: EntityFactory,
) : AbstractLeaderManyModelVisitor<TraversalAction>(TraversalAction.CONTINUE) {
    val output: Difference = newDifference(entityFactory)

    private val createStack = ArrayDeque<MutableElementModel?>()
    private val deleteStack = ArrayDeque<MutableElementModel?>()
    private val updateStack = ArrayDeque<MutableElementModel?>()

    private val inclusionStack = ArrayDeque<Inclusions>()

    override fun visitEntity(leaderEntityList: List<EntityModel?>): TraversalAction {
        val oldEntity = leaderEntityList.first()
        val newEntity = leaderEntityList.last()

        val entityInclusions = Inclusions()
        inclusionStack.addFirst(entityInclusions)

        val createParent = createStack.firstOrNull()
        val createEntity = createParent?.getOrNewValue() ?: output.createModel
        createStack.addFirst(createEntity)

        val deleteParent = deleteStack.firstOrNull()
        val deleteEntity = deleteParent?.getOrNewValue() ?: output.deleteModel
        deleteStack.addFirst(deleteEntity)

        val updateParent = updateStack.firstOrNull()
        val updateEntity = updateParent?.getOrNewValue() ?: output.updateModel
        updateStack.addFirst(updateEntity)

        if (oldEntity == null) {
            entityInclusions.inCreate = true
            copy(checkNotNull(newEntity), createEntity)
            collectEntities(createEntity, output.createdEntities)
            return TraversalAction.ABORT_SUB_TREE
        }
        if (newEntity == null) {
            entityInclusions.inDelete = true
            copy(checkNotNull(oldEntity), deleteEntity)
            // Strip wholesale-deleted entities to keys-only at the source so
            // that delete() removes them whole without annotation (keys are
            // needed for matching; values would only specify field-level
            // removal and retain shells). The full subtree is saved first so
            // that toSetRequest() can expand the stripped entity into an
            // explicit subtree delete (set() only deletes explicitly emptied
            // subtrees).
            (deleteEntity as? MutableEntityModel)?.let {
                val fullCopy = MutableEntityModel(it.meta, null)
                copy(checkNotNull(oldEntity), fullCopy)
                stripToKeys(it)
                output.deletedFullCopies[it] = fullCopy
            }
            collectEntities(deleteEntity, output.deletedEntities)
            return TraversalAction.ABORT_SUB_TREE
        }

        return TraversalAction.CONTINUE
    }

    override fun leaveEntity(leaderEntityList: List<EntityModel?>) {
        val entityInclusions = inclusionStack.removeFirst()

        leaveEntity(createStack, entityInclusions.inCreate)
        leaveEntity(deleteStack, entityInclusions.inDelete)
        leaveEntity(updateStack, entityInclusions.inUpdate)

        val parentInclusions = inclusionStack.firstOrNull()
        parentInclusions?.addChildInclusions(entityInclusions)
    }

    override fun visitSingleField(leaderFieldList: List<SingleFieldModel?>): TraversalAction =
        visitField(leaderFieldList)

    override fun leaveSingleField(leaderFieldList: List<SingleFieldModel?>) =
        leaveField()

    override fun visitSetField(leaderFieldList: List<SetFieldModel?>): TraversalAction =
        visitField(leaderFieldList)

    override fun leaveSetField(leaderFieldList: List<SetFieldModel?>) =
        leaveField()


    override fun visitPrimitive(leaderValueList: List<PrimitiveModel?>): TraversalAction =
        visitValue(leaderValueList)

    override fun visitAlias(leaderValueList: List<AliasModel?>): TraversalAction =
        visitValue(leaderValueList)

    override fun visitPassword1way(leaderValueList: List<Password1wayModel?>): TraversalAction =
        visitValue(leaderValueList)

    override fun visitPassword2way(leaderValueList: List<Password2wayModel?>): TraversalAction =
        visitValue(leaderValueList)

    override fun visitEnumeration(leaderValueList: List<EnumerationModel?>): TraversalAction =
        visitValue(leaderValueList)

    override fun visitAssociation(leaderValueList: List<AssociationModel?>): TraversalAction =
        visitValue(leaderValueList)


    // Helpers

    private fun leaveEntity(stack: ArrayDeque<MutableElementModel?>, include: Boolean) {
        // Even if there are no differences, keys are added on the way down in case there are differences further below
        // in the tree. On the way up, the entity must be removed if it does not have any other fields. The entity is
        // indirectly removed by detaching all its field.
        val outputEntity = stack.removeFirst() as MutableEntityModel
        if (!include && !isCompositionKey(outputEntity)) {
            outputEntity.detachAllFields()
            return
        }
        val parent = stack.firstOrNull()
        if (parent?.elementType == ModelElementType.SET_FIELD) {
            // Entities must be added to a set-field only after all its key fields have been sent, and so this must
            // be done in leaveEntity() rather than in visitEntity().
            runCatching { (parent as MutableSetFieldModel).addValue(outputEntity) }
        }
    }

    private fun visitValue(
        leaderValueList: List<ElementModel?>
    ): TraversalAction {
        // NOTE: This only populates create and delete trees if the parent is a key field.

        val updateParent = updateStack.first() as MutableFieldModel
        val oldValue = leaderValueList.first()
        val newValue = leaderValueList.last()
        val parentInclusions = inclusionStack.first()

        if (isKeyField(updateParent)) {
            addValueToTree(leaderValueList, createStack)
            addValueToTree(leaderValueList, deleteStack)
        }

        // Check if it's been updated.
        val oldAndNewMatch =
            if (oldValue == null || newValue == null) false
            else if (oldValue.elementType == ModelElementType.ASSOCIATION)
                associationsMatch(oldValue as AssociationModel, newValue as AssociationModel)
            else oldValue.matches(newValue)

        if (!oldAndNewMatch || isKeyField(updateParent)) {
            addValueToTree(leaderValueList, updateStack)
            if (!oldAndNewMatch) parentInclusions.inUpdate = true
        }
        return TraversalAction.CONTINUE
    }

    private fun addValueToTree(
        leaderValueList: List<ElementModel?>,
        treeStack: ArrayDeque<MutableElementModel?>
    ) {
        val lastElement = leaderValueList.lastNotNullOf { it }
        val parent = treeStack.first() ?: throw IllegalStateException("Value parent is null")
        val newElement = parent.getOrNewValue()
        copy(lastElement, newElement)
    }

    private fun visitField(leaderFieldList: List<FieldModel?>): TraversalAction {
        val lastLeaderField = leaderFieldList.lastNotNullOf { it }
        val fieldName = getFieldName(lastLeaderField)

        val oldField = leaderFieldList.first()
        val newField = leaderFieldList.last()
        val fieldInclusions = Inclusions()
        inclusionStack.addFirst(fieldInclusions)

        val createParent = createStack.first() as MutableEntityModel?
            ?: throw IllegalStateException("Create-field parent is null")
        val createField = createParent.getOrNewField(fieldName)
        createStack.addFirst(createField)

        val deleteParent = deleteStack.first() as MutableEntityModel?
            ?: throw IllegalStateException("Delete-field parent is null")
        val deleteField = deleteParent.getOrNewField(fieldName)
        deleteStack.addFirst(deleteField)

        val updateParent = updateStack.first() as MutableEntityModel?
            ?: throw IllegalStateException("Update-field parent is null")
        val updateField = updateParent.getOrNewField(fieldName)
        updateStack.addFirst(updateField)

        if (oldField == null) {
            fieldInclusions.inCreate = true
            copy(checkNotNull(newField), createField)
            collectEntities(createField, output.createdEntities)
            return TraversalAction.ABORT_SUB_TREE
        }
        if (newField == null) {
            fieldInclusions.inDelete = true
            val oldNonNullField = checkNotNull(oldField)
            if (oldNonNullField is SetFieldModel) {
                // A dropped set field is a null deletion marker (detach the
                // whole field) rather than a wholesale copy: members are
                // matched by keys and nulls cannot be matched, so a copy
                // would be unusable downstream.
                (deleteField as? MutableSetFieldModel)?.isNull = true
                return TraversalAction.ABORT_SUB_TREE
            }
            copy(oldNonNullField, deleteField)
            // Strip wholesale-dropped single fields to keys-only (or empty)
            // so that delete() removes them whole without annotation. The
            // full value is saved first for toSetRequest() explicit expansion.
            (deleteField as? MutableSingleFieldModel)?.value?.let { value ->
                if (value is MutableEntityModel && !isCompositionKey(value)) {
                    val fullCopy = MutableEntityModel(value.meta, null)
                    copy(value, fullCopy)
                    stripToKeys(value)
                    output.deletedFullCopies[value] = fullCopy
                }
            }
            collectEntities(deleteField, output.deletedEntities)
            return TraversalAction.ABORT_SUB_TREE
        }

        return TraversalAction.CONTINUE
    }

    private fun leaveField() {
        val fieldInclusions = inclusionStack.removeFirst()

        leaveField(createStack, fieldInclusions.inCreate)
        leaveField(deleteStack, fieldInclusions.inDelete)
        leaveField(updateStack, fieldInclusions.inUpdate)

        val parentInclusions = inclusionStack.first()
        parentInclusions.addChildInclusions(fieldInclusions)
    }

    private fun leaveField(stack: ArrayDeque<MutableElementModel?>, include: Boolean) {
        val outputField = stack.removeFirst() as MutableFieldModel
        if (!include && !isKeyField(outputField)) {
            val outputParent = stack.first() as MutableEntityModel
            outputParent.detachField(outputField)
        }
    }

    // Uses the difference operator to compare associations.
    private fun associationsMatch(oldAssociation: AssociationModel, newAssociation: AssociationModel): Boolean {
        val oldPathTree = oldAssociation.value
        val newPathTree = newAssociation.value

        // TODO(performance): support difference with EntityModel to avoid copying the associations

        val oldModel = entityFactory(null)
        copy(oldPathTree, oldModel)

        val newModel = entityFactory(null)
        copy(newPathTree, newModel)

        val associationsDifference = difference(oldModel, newModel, entityFactory)
        return !associationsDifference.isDifferent()
    }
}

/**
 * Detaches all non-key fields from [entity], leaving keys-only (composition
 * keys are identity and are kept whole). Wholesale-deleted entities are
 * removed whole by key matching, so anything beyond keys is redundant, and
 * valued singles would violate the DELETE content contract.
 */
private fun stripToKeys(entity: MutableEntityModel) {
    entity.fields.keys.toList().forEach { fieldName ->
        val field = entity.getField(fieldName) as? MutableFieldModel ?: return@forEach
        if (!isKeyField(field)) entity.detachField(field)
    }
}

private fun collectEntities(root: MutableElementModel, into: MutableSet<MutableEntityModel>) {
    val visitor = object : AbstractLeader1ModelVisitor<TraversalAction>(TraversalAction.CONTINUE) {
        override fun visitEntity(entity: EntityModel): TraversalAction {
            (entity as? MutableEntityModel)?.let { into.add(it) }
            return TraversalAction.CONTINUE
        }
    }
    forEach(root, visitor, false)
}

private data class Inclusions(
    var inCreate: Boolean = false,
    var inDelete: Boolean = false,
    var inUpdate: Boolean = false
) {
    fun addChildInclusions(child: Inclusions) {
        this.inCreate = this.inCreate || child.inCreate
        this.inDelete = this.inDelete || child.inDelete
        this.inUpdate = this.inUpdate || child.inUpdate
    }
}
