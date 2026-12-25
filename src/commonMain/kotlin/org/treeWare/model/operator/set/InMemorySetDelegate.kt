package org.treeWare.model.operator.set

import org.treeWare.model.core.AssociationModel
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
import org.treeWare.model.core.isKeyField
import org.treeWare.model.core.isRootEntity
import org.treeWare.model.operator.ElementModelError
import org.treeWare.model.operator.ErrorCode
import org.treeWare.model.operator.Response
import org.treeWare.model.operator.copy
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
        if (isRootEntity(entity)) setRootEntity(setAux, entity, associations, other)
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
        for (pending in pendingDeletes.asReversed()) applyPendingDelete(pending, errors)
        pendingDeletes.clear()
        return if (errors.isEmpty()) Response.Success
        else Response.ErrorList(ErrorCode.CLIENT_ERROR, errors)
    }

    // Helpers

    private fun setRootEntity(
        setAux: SetAux,
        entity: EntityModel,
        associations: List<FieldModel>,
        other: List<FieldModel>
    ): Response {
        when (setAux) {
            SetAux.CREATE, SetAux.UPDATE -> copyFields(inMemoryRoot, associations + other)
            // An empty DELETE request wipes the tree. Any other DELETE request
            // removes only its null-valued singles (field-deletion markers),
            // mirroring subtract(); composition children are handled by their
            // own setEntity calls. Composition-only requests must not wipe:
            // their singles (e.g. values set by updates) are left intact.
            SetAux.DELETE -> if (entity.fields.isEmpty()) inMemoryRoot.detachAllFields()
            else detachNullFields(inMemoryRoot, associations + other)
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
     * traversal, so they have already been applied). A subtree is only deleted
     * when the request explicitly empties it:
     * - a keys-only request names the entity itself and removes it whole, but
     *   fails when the stored entity still holds composition content (mirroring
     *   the MySQL foreign-key rejection of a parent-row delete with leftover
     *   child rows);
     * - any other request first detaches its null-marked fields and applies
     *   its DELETE-marked composition children (handled by their own buffered
     *   deletes), then removes the entity whole when nothing remains, retains
     *   the shell when only unmentioned singles remain, and fails when
     *   composition content remains that the request did not list.
     * A delete for a missing entity (or for a child of an already-deleted
     * parent) is a no-op success.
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
        if (isKeysOnly(request)) {
            if (hasBlockingContent(target)) {
                errors.add(ElementModelError(entityPath, "unable to delete: has children or source entity"))
                return
            }
            removeWhole()
            return
        }
        if (!hasDeleteChildren(request)) {
            // A null-marker-only partial delete detaches the marked fields
            // and always retains the shell.
            detachNullFields(target, request.fields.values.toList())
            return
        }
        detachNullFields(target, request.fields.values.toList())
        if (hasBlockingContent(target)) {
            errors.add(ElementModelError(entityPath, "unable to delete: has children or source entity"))
            return
        }
        if (hasAnyContent(target)) return
        removeWhole()
    }

    /**
     * Returns true if [target] holds composition content in other tables (or
     * documents): child entities or non-empty composition sets. Same-row
     * content (non-composition singles, including associations, which are
     * cleared or removed with the parent) never blocks. Incoming association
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
                    field.values.any { it is EntityModel }
                else -> false
            }
        }

    /**
     * Returns true if [target] holds any non-key content at all (singles with
     * values or non-empty sets, excluding associations). Outgoing association
     * references die with a whole-removed parent (and incoming references are
     * enforced by foreign keys in database backends, not here), so they
     * neither block whole removal nor retain a shell on their own. Used to
     * decide between retaining a partially-deleted shell and removing a fully
     * emptied entity whole.
     */
    private fun hasAnyContent(target: MutableEntityModel): Boolean =
        target.fields.values.any { field ->
            if (isKeyField(field)) false
            else when (field) {
                is SingleFieldModel -> {
                    val value = field.value
                    value != null && value !is AssociationModel
                }
                is SetFieldModel -> !field.isNull && field.values.any { it !is AssociationModel }
                else -> false
            }
        }

    /**
     * Returns true if [request] explicitly lists composition children for
     * deletion (a DELETE aux on a composition field or on a composition
     * value or set member). Such a request intends a subtree deletion: the
     * entity is removed whole when the listed deletions empty it, and the
     * delete fails when composition content remains that the request did not
     * list.
     */
    private fun hasDeleteChildren(request: EntityModel): Boolean =
        request.fields.values.any { field ->
            if (isKeyField(field)) return@any false
            if (getSetAux(field) == SetAux.DELETE) return@any true
            when (field) {
                is SingleFieldModel -> {
                    val value = field.value
                    value is EntityModel && !isCompositionKey(value) && getSetAux(value) == SetAux.DELETE
                }
                is SetFieldModel -> !field.isNull &&
                    field.values.any {
                        (it as? EntityModel)?.let { member -> getSetAux(member) == SetAux.DELETE } ?: false
                    }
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
     * Detaches target fields for the null-valued, non-key fields in
     * [requestFields] (field-deletion markers), whether single or set fields.
     * Fields absent from the request are left intact to preserve merge
     * semantics for sparse requests, and valued singles are ignored
     * (validateSet rejects them in DELETE requests). Non-null composition
     * children are handled by their own setEntity calls. Key fields are
     * identity and are never detached.
     */
    private fun detachNullFields(targetEntity: MutableEntityModel, requestFields: List<FieldModel>) {
        requestFields.forEach { requestField ->
            val isNullSingle = requestField is SingleFieldModel && requestField.value == null
            val isNullSet = requestField is SetFieldModel && requestField.isNull
            if ((!isNullSingle && !isNullSet) || isKeyField(requestField)) return@forEach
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
        // A field present with a null value is the deletion marker
        // (produced by Difference#toSetRequest): detach the corresponding
        // target field instead of copying. Fields absent from the request are
        // still left intact to preserve merge semantics for sparse UPDATEs.
        // Key fields are identity and are never detached.
        val isNullSingle = requestField is SingleFieldModel && requestField.value == null
        val isNullSet = requestField is SetFieldModel && requestField.isNull
        if ((isNullSingle || isNullSet) && !isKeyField(requestField)) {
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
