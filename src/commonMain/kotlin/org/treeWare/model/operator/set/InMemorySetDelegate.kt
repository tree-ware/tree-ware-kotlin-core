package org.treeWare.model.operator.set

import org.treeWare.model.core.EntityModel
import org.treeWare.model.core.FieldModel
import org.treeWare.model.core.Keys
import org.treeWare.model.core.MissingKeysException
import org.treeWare.model.core.ModelElementType
import org.treeWare.model.core.MutableEntityModel
import org.treeWare.model.core.MutableFieldModel
import org.treeWare.model.core.isAssociationField
import org.treeWare.model.core.MutableSetFieldModel
import org.treeWare.model.core.MutableSingleFieldModel
import org.treeWare.model.core.SetFieldModel
import org.treeWare.model.core.SingleFieldModel
import org.treeWare.model.core.getEntityFieldName
import org.treeWare.model.core.getFieldName
import org.treeWare.model.core.getOrNewMutableSetField
import org.treeWare.model.core.getOrNewMutableSingleEntity
import org.treeWare.model.core.isCompositionKey
import org.treeWare.model.core.isKeyField
import org.treeWare.model.core.isRootEntity
import org.treeWare.model.operator.ElementModelError
import org.treeWare.model.operator.ErrorCode
import org.treeWare.model.operator.Response
import org.treeWare.model.operator.copy
import org.treeWare.metaModel.getKeyFieldsMeta
import org.treeWare.model.operator.set.aux.SetAux
import org.treeWare.model.operator.set.aux.getSetAux

/**
 * A [SetDelegate] that applies set-operations to an in-memory mutable model.
 *
 * The model to be updated is passed in as a constructor parameter and is updated in-place as
 * [setEntity] calls are received. Composition child entities are handled by separate [setEntity]
 * calls from [org.treeWare.model.operator.set], so only keys, associations and other
 * (non-composition) fields are copied for each entity.
 */
class InMemorySetDelegate(private val inMemoryRoot: MutableEntityModel) : SetDelegate {
    /**
     * Buffered DELETE requests (applied bottoms-up in [end]). A subtree is
     * only deleted when the request explicitly empties it: every composition
     * descendant must be listed for deletion (or the target must already be
     * empty of composition content). Buffering defers the emptiness check
     * until children requested later in traversal have been applied, mirroring
     * how the MySQL delegate issues row deletes leaf-first and lets foreign
     * keys reject parents with leftover children.
     */
    private data class PendingDelete(
        val requestEntity: EntityModel,
        val requestParentEntity: EntityModel,
        val fieldName: String,
        val isSetField: Boolean,
        val entityPath: String
    )

    private val pendingDeletes = mutableListOf<PendingDelete>()

    // Buffered root DELETE request (applied in [end] after the non-root
    // deletes). The root itself is never removed; a whole-claiming request
    // only empties it.
    private data class PendingRootDelete(
        val requestEntity: EntityModel,
        val entityPath: String
    )

    private var pendingRootDelete: PendingRootDelete? = null

    override fun begin(): Response = Response.Success

    override fun setEntity(
        setAux: SetAux,
        entity: EntityModel,
        fieldPath: String,
        entityPath: String,
        ancestorKeys: List<Keys>,
        keys: List<SingleFieldModel>,
        associations: List<FieldModel>,
        other: List<FieldModel>
    ): Response = try {
        if (isRootEntity(entity)) setRootEntity(setAux, entity, entityPath, associations, other)
        else setNonRootEntity(setAux, entity, entityPath, associations, other)
    } catch (e: MissingKeysException) {
        error(entityPath, e.message ?: "missing keys")
    } catch (e: IllegalStateException) {
        error(entityPath, e.message ?: "unable to set entity")
    }

    override fun end(): Response {
        val errors = mutableListOf<ElementModelError>()
        // Traversal visits parents before children, so the reversed buffering
        // order applies deletes bottoms-up: children first, parents last.
        // The root delete runs last so its emptiness check sees the tree
        // after all explicitly listed composition deletes have been applied.
        for (pending in pendingDeletes.asReversed()) applyPendingDelete(pending, errors)
        pendingDeletes.clear()
        pendingRootDelete?.let { applyPendingRootDelete(it, errors) }
        pendingRootDelete = null
        return if (errors.isEmpty()) Response.Success
        else Response.ErrorList(ErrorCode.CLIENT_ERROR, errors)
    }

    // Helpers

    private fun setRootEntity(
        setAux: SetAux,
        entity: EntityModel,
        entityPath: String,
        associations: List<FieldModel>,
        other: List<FieldModel>
    ): Response {
        when (setAux) {
            SetAux.CREATE, SetAux.UPDATE -> copyFields(inMemoryRoot, associations + other)
            // DELETE requests are buffered for bottoms-up application in
            // end(), like non-root deletes: the emptiness check must see
            // composition children requested later in traversal after they
            // have been applied. The root itself is never removed.
            SetAux.DELETE -> pendingRootDelete = PendingRootDelete(entity, entityPath)
        }
        return Response.Success
    }

    private fun setNonRootEntity(
        setAux: SetAux,
        entity: EntityModel,
        entityPath: String,
        associations: List<FieldModel>,
        other: List<FieldModel>
    ): Response {
        val requestParentField = entity.parent
            ?: return error(entityPath, "entity has no parent field")
        val fieldName = getEntityFieldName(entity)
            ?: return error(entityPath, "entity has no field name")
        val requestParentEntity = requestParentField.parent
            ?: return error(entityPath, "parent field has no parent entity")
        if (setAux == SetAux.DELETE) {
            // Buffer DELETEs for bottoms-up application in end(), where the
            // emptiness check can see children requested later in traversal.
            pendingDeletes.add(
                PendingDelete(
                    entity,
                    requestParentEntity,
                    fieldName,
                    requestParentField.elementType == ModelElementType.SET_FIELD,
                    entityPath
                )
            )
            return Response.Success
        }
        val targetParent = inMemoryRoot.findCorrespondingEntity(requestParentEntity)
            ?: return error(entityPath, "parent entity not found")
        return if (requestParentField.elementType == ModelElementType.SET_FIELD) {
            setSetEntity(setAux, entity, entityPath, targetParent, fieldName, associations, other)
        } else {
            setSingleEntity(setAux, entity, entityPath, targetParent, fieldName, associations, other)
        }
    }

    private fun setSetEntity(
        setAux: SetAux,
        entity: EntityModel,
        entityPath: String,
        targetParent: MutableEntityModel,
        fieldName: String,
        associations: List<FieldModel>,
        other: List<FieldModel>
    ): Response {
        val targetSetField = targetParent.getField(fieldName) as? MutableSetFieldModel
        when (setAux) {
            SetAux.CREATE -> {
                if (targetSetField?.getValueMatching(entity) != null)
                    return error(entityPath, "entity already exists")
                val setField = targetSetField ?: getOrNewMutableSetField(targetParent, fieldName)
                val newEntity = setField.getOrNewValue() as MutableEntityModel
                copyKeysAndFields(newEntity, entity, associations, other)
                setField.addValue(newEntity)
            }
            SetAux.UPDATE -> {
                val existing = targetSetField?.getValueMatching(entity) as? MutableEntityModel
                    ?: return error(entityPath, "entity not found")
                copyFields(existing, associations + other)
            }
            // DELETE requests are buffered in setNonRootEntity and applied
            // bottoms-up in end(), so this branch is unreachable.
            else -> return error(entityPath, "unsupported set aux")
        }
        return Response.Success
    }

    private fun setSingleEntity(
        setAux: SetAux,
        entity: EntityModel,
        entityPath: String,
        targetParent: MutableEntityModel,
        fieldName: String,
        associations: List<FieldModel>,
        other: List<FieldModel>
    ): Response {
        when (setAux) {
            SetAux.CREATE -> {
                val existing = targetParent.getField(fieldName) as? MutableSingleFieldModel
                if (existing?.value != null) return error(entityPath, "entity already exists")
                val newEntity = getOrNewMutableSingleEntity(targetParent, fieldName)
                copyKeysAndFields(newEntity, entity, associations, other)
            }
            SetAux.UPDATE -> {
                val existing = targetParent.getField(fieldName) as? MutableSingleFieldModel
                val existingEntity = existing?.value as? MutableEntityModel
                    ?: return error(entityPath, "entity not found")
                copyFields(existingEntity, associations + other)
            }
            // DELETE requests are buffered in setNonRootEntity and applied
            // bottoms-up in end(), so this branch is unreachable.
            else -> return error(entityPath, "unsupported set aux")
        }
        return Response.Success
    }

    /**
     * Applies one buffered DELETE bottoms-up (children were requested later in
     * traversal, so they have already been applied). A DELETE-marked entity
     * is removed whole once its DELETE-marked composition children have been
     * applied and its DELETE-marked fields detached; unmarked singles die
     * with the removed entity. Stored composition content the request did
     * not list makes the delete fail. A delete for a missing entity (or for
     * a child of an already-deleted parent) is a no-op success.
     */
    private fun applyPendingDelete(pending: PendingDelete, errors: MutableList<ElementModelError>) {
        val targetParent = inMemoryRoot.findCorrespondingEntity(pending.requestParentEntity)
            ?: return
        if (pending.isSetField) {
            val targetSet = targetParent.getField(pending.fieldName) as? MutableSetFieldModel ?: return
            val existing = try {
                targetSet.getValueMatching(pending.requestEntity) as? MutableEntityModel
            } catch (e: MissingKeysException) {
                // Requests without keys cannot be matched.
                return
            } ?: return
            applyDeleteToTarget(existing, pending.requestEntity, pending.entityPath, errors) {
                targetSet.removeValue(existing)
            }
        } else {
            val existingField = targetParent.getField(pending.fieldName) as? MutableSingleFieldModel ?: return
            val existingEntity = existingField.value as? MutableEntityModel
            if (existingEntity == null) {
                existingField.detachFromParent()
                return
            }
            applyDeleteToTarget(existingEntity, pending.requestEntity, pending.entityPath, errors) {
                existingField.detachFromParent()
            }
        }
    }

    private fun applyDeleteToTarget(
        target: MutableEntityModel,
        request: EntityModel,
        entityPath: String,
        errors: MutableList<ElementModelError>,
        removeWhole: () -> Unit
    ) {
        // A keyless entity has no identity to match members by: the parent
        // field names it, so it is removed whole unconditionally (its
        // children die with it).
        if (isKeylessEntity(request)) {
            removeWhole()
            return
        }
        // A keys-only DELETE names the entity itself. Any other DELETE first
        // detaches its DELETE-marked fields (DELETE-marked composition
        // children are handled by their own buffered deletes). Stored
        // composition content the request did not list makes the delete fail.
        // Unmarked singles die with the removed entity.
        if (!isKeysOnly(request)) detachDeleteMarkedFields(target, request.fields.values.toList())
        if (hasBlockingContent(target)) {
            errors.add(ElementModelError(entityPath, "unable to delete: has children or source entity"))
            return
        }
        removeWhole()
    }

    /**
     * Returns true if [entity]'s meta-model defines no key fields: such an
     * entity has no identity to match members by, so whole-removal needs no
     * emptiness proof.
     */
    private fun isKeylessEntity(entity: EntityModel): Boolean {
        val meta = entity.meta ?: return false
        return getKeyFieldsMeta(meta).isEmpty()
    }

    /**
     * Applies the buffered root DELETE bottoms-up (non-root composition
     * deletes were requested later in traversal, so they have already been
     * applied). The root follows the same explicit-emptiness rule as any
     * other subtree; only its outcome differs: the root itself is never
     * removed. An empty request names the root itself: it empties the tree
     * only when the stored tree holds no composition children, and fails
     * otherwise. Any other request detaches its DELETE-marked fields, then
     * fails when composition content remains that the request did not list,
     * and succeeds otherwise (retaining the shell and any unmarked fields).
     */
    private fun applyPendingRootDelete(pending: PendingRootDelete, errors: MutableList<ElementModelError>) {
        val request = pending.requestEntity
        val entityPath = pending.entityPath
        if (request.fields.isEmpty()) {
            if (hasBlockingContent(inMemoryRoot)) {
                errors.add(ElementModelError(entityPath, "unable to delete: has children or source entity"))
                return
            }
            inMemoryRoot.detachAllFields()
            return
        }
        detachDeleteMarkedFields(inMemoryRoot, request.fields.values.toList())
        if (hasBlockingContent(inMemoryRoot)) {
            errors.add(ElementModelError(entityPath, "unable to delete: has children or source entity"))
        }
    }

    /**
     * Returns true if [target] holds composition content in other tables (or
     * documents): child entities or non-empty composition sets. Same-row
     * content never blocks: non-composition singles (including associations,
     * which are cleared or removed with the parent) and composition-key
     * members (identity, removed with the parent). Incoming association
     * references from other entities cannot be seen here and are not checked
     * (the MySQL foreign keys still reject those).
     */
    private fun hasBlockingContent(target: MutableEntityModel): Boolean =
        target.fields.values.any { field ->
            if (isKeyField(field)) false
            else when (field) {
                is SingleFieldModel -> {
                    val value = field.value
                    value is EntityModel && !isCompositionKey(value)
                }
                is SetFieldModel -> !field.isNull &&
                    field.values.any { it is EntityModel && !isCompositionKey(it) }
                else -> false
            }
        }

    /**
     * Returns true if [entity] has no non-key fields (it is empty or carries
     * only keys). Such a DELETE request specifies the entity itself.
     */
    private fun isKeysOnly(entity: EntityModel): Boolean =
        entity.fields.values.all { isKeyField(it) }

    /**
     * Detaches target fields for the DELETE-marked, non-key fields in
     * [requestFields], whether single, set, or association fields. Field
     * values are irrelevant (a marked field is detached whatever it
     * carries). Fields absent from the request are left intact to preserve
     * merge semantics for sparse requests, and unmarked fields die with a
     * whole-removed parent. Unmarked non-null composition children are
     * handled by their own setEntity calls. Key fields are identity and
     * are never detached.
     */
    private fun detachDeleteMarkedFields(targetEntity: MutableEntityModel, requestFields: List<FieldModel>) {
        requestFields.forEach { requestField ->
            if (getSetAux(requestField) != SetAux.DELETE || isKeyField(requestField)) return@forEach
            val fieldName = getFieldName(requestField)
            (targetEntity.getField(fieldName) as? MutableFieldModel)?.let {
                targetEntity.detachField(it)
            }
        }
    }

    /**
     * Copies top-level key fields from the request entity along with the specified
     * association and other fields into a new target entity. Key fields are copied from the
     * request entity (rather than the flattened `keys` list) so that nested composition
     * keys are preserved.
     */
    private fun copyKeysAndFields(
        targetEntity: MutableEntityModel,
        requestEntity: EntityModel,
        associations: List<FieldModel>,
        other: List<FieldModel>
    ) {
        requestEntity.fields.values.forEach { requestField ->
            if (isKeyField(requestField)) copyField(targetEntity, requestField)
        }
        copyFields(targetEntity, associations + other)
    }

    private fun copyFields(targetEntity: MutableEntityModel, requestFields: List<FieldModel>) {
        requestFields.forEach { requestField -> copyField(targetEntity, requestField) }
    }

    private fun copyField(targetEntity: MutableEntityModel, requestField: FieldModel) {
        // A field marked DELETE is detached instead of copied, whatever value
        // it carries. A field present with a null value (without DELETE aux)
        // is detached as well to preserve existing merge semantics for sparse
        // UPDATEs. Fields absent from the request are still left intact.
        // Key fields are identity and are never detached.
        val isNullSingle = requestField is SingleFieldModel && requestField.value == null
        val isNullSet = requestField is SetFieldModel && requestField.isNull
        val isMarkedDelete = getSetAux(requestField) == SetAux.DELETE
        if ((isNullSingle || isNullSet || isMarkedDelete) && !isKeyField(requestField)) {
            val fieldName = getFieldName(requestField)
            (targetEntity.getField(fieldName) as? MutableFieldModel)?.let {
                targetEntity.detachField(it)
            }
            return
        }
        // Associations are values, so an update replaces the old association
        // completely instead of merging the new path into it. Detaching first
        // turns the copy below into a replace (a no-op when the target has
        // no such field yet, as in CREATEs).
        if (requestField is SingleFieldModel && isAssociationField(requestField)) {
            val fieldName = getFieldName(requestField)
            (targetEntity.getField(fieldName) as? MutableFieldModel)?.let {
                targetEntity.detachField(it)
            }
        }
        copy(requestField, targetEntity.getOrNewField(getFieldName(requestField)))
    }

    private fun error(entityPath: String, message: String): Response =
        Response.ErrorList(ErrorCode.CLIENT_ERROR, listOf(ElementModelError(entityPath, message)))
}
