package org.treeWare.model.operator.set

import org.treeWare.model.core.EntityModel
import org.treeWare.model.core.FieldModel
import org.treeWare.model.core.Keys
import org.treeWare.model.core.MissingKeysException
import org.treeWare.model.core.ModelElementType
import org.treeWare.model.core.MutableEntityModel
import org.treeWare.model.core.MutableFieldModel
import org.treeWare.model.core.isAssociationField
import org.treeWare.model.core.isCompositionField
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

/**
 * A [SetDelegate] that applies set-operations to an in-memory mutable model.
 *
 * The model to be updated is passed in as a constructor parameter and is updated in-place as
 * [setEntity] calls are received. Composition child entities are handled by separate [setEntity]
 * calls from [org.treeWare.model.operator.set], so only keys, associations and other
 * (non-composition) fields are copied for each entity.
 */
class InMemorySetDelegate(private val inMemoryRoot: MutableEntityModel) : SetDelegate {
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

    override fun end(): Response = Response.Success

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
            else detachNullSingles(inMemoryRoot, associations + other)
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
        val targetParent = inMemoryRoot.findCorrespondingEntity(requestParentEntity)
            ?: // A delete for a missing ancestor is a no-op: the entity is already gone.
            return if (setAux == SetAux.DELETE) Response.Success
            else error(entityPath, "parent entity not found")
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
            SetAux.DELETE -> {
                // A delete for a missing entity is a no-op: the entity is already gone.
                // This also handles children of an already-deleted parent.
                if (targetSetField == null) return Response.Success
                val existing = try {
                    targetSetField.getValueMatching(entity) as? MutableEntityModel
                } catch (e: MissingKeysException) {
                    // Requests without keys cannot be matched.
                    return Response.Success
                } ?: return Response.Success
                // A keys-only request or one covering the whole target removes
                // the member, mirroring subtract(). Any other request removes
                // only its null-valued singles (composition children are
                // handled by their own setEntity calls) and prunes members
                // left with only keys.
                if (isKeysOnly(entity) || coversRequest(existing, entity)) targetSetField.removeValue(existing)
                else {
                    detachNullSingles(existing, entity.fields.values.toList())
                    if (existing.fields.values.none { !isKeyField(it) }) targetSetField.removeValue(existing)
                }
            }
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
            SetAux.DELETE -> {
                val existing = targetParent.getField(fieldName) as? MutableSingleFieldModel
                val existingEntity = existing?.value as? MutableEntityModel
                // A delete for a missing entity is a no-op: the entity is already gone.
                if (existingEntity == null) {
                    existing?.detachFromParent()
                    return Response.Success
                }
                // A keys-only request or one covering the whole target detaches
                // the field, mirroring subtract(). Any other request removes
                // only its null-valued singles (composition children are
                // handled by their own setEntity calls) and detaches entities
                // left with no non-key fields.
                if (isKeysOnly(entity) || coversRequest(existingEntity, entity)) existing.detachFromParent()
                else {
                    detachNullSingles(existingEntity, entity.fields.values.toList())
                    if (existingEntity.fields.values.none { !isKeyField(it) }) existing.detachFromParent()
                }
            }
        }
        return Response.Success
    }

    /**
     * Returns true if [entity] has no non-key fields (it is empty or carries
     * only keys). Such a DELETE request specifies the entity itself.
     */
    private fun isKeysOnly(entity: EntityModel): Boolean =
        entity.fields.values.all { isKeyField(it) }

    /**
     * Returns true if [request] removes the whole [target], mirroring
     * subtract(): a keys-only request specifies the entity itself, and any
     * other request covers the target when every non-key field is accounted
     * for. Present null-valued singles are field-deletion markers detached by
     * [detachNullSingles]; present valued singles are ignored (validateSet
     * rejects them in DELETE requests, and previously any covering DELETE
     * removed the whole entity). Present compositions count only when their
     * own requests would remove the whole child (recursively); otherwise the
     * child is removed by its own setEntity call and the parent is handled
     * field-level. Keys are identity and are skipped on both sides.
     */
    private fun coversRequest(target: EntityModel, request: EntityModel): Boolean {
        if (isKeysOnly(request)) return true
        return target.fields.values.filter { !isKeyField(it) }.all { targetField ->
            val requestField = request.getField(getFieldName(targetField)) ?: return@all false
            if (!isCompositionField(requestField)) return@all true
            coversComposition(targetField, requestField)
        }
    }

    /** Returns true if [requestField] removes the whole [targetField]. */
    private fun coversComposition(targetField: FieldModel, requestField: FieldModel): Boolean {
        if (targetField is SingleFieldModel && requestField is SingleFieldModel) {
            // A nulled request composition detaches the child at the parent
            // level (there is no setEntity call for it).
            val requestChild = requestField.value as? EntityModel ?: return true
            val targetChild = targetField.value as? EntityModel ?: return true
            return coversRequest(targetChild, requestChild)
        }
        if (targetField is SetFieldModel && requestField is SetFieldModel) {
            return targetField.values.all { targetValue ->
                val targetMember = targetValue as? EntityModel ?: return@all false
                val requestMember = try {
                    requestField.getValueMatching(targetMember) as? EntityModel
                } catch (e: MissingKeysException) {
                    null
                } ?: return@all false
                coversRequest(targetMember, requestMember)
            }
        }
        return false
    }

    /**
     * Detaches target fields for the null-valued, non-key singles in
     * [requestFields] (field-deletion markers). Fields absent from the request
     * are left intact to preserve merge semantics for sparse requests, and
     * valued singles are ignored (validateSet rejects them in DELETE
     * requests). Composition children are handled by their own setEntity
     * calls. Key fields are identity and are never detached.
     */
    private fun detachNullSingles(targetEntity: MutableEntityModel, requestFields: List<FieldModel>) {
        requestFields.forEach { requestField ->
            val single = requestField as? SingleFieldModel ?: return@forEach
            if (single.value != null || isKeyField(single)) return@forEach
            val fieldName = getFieldName(single)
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
        // A single field present with a null value is the deletion marker
        // (produced by Difference#toSetRequest): detach the corresponding
        // target field instead of copying. Fields absent from the request are
        // still left intact to preserve merge semantics for sparse UPDATEs.
        if (requestField is SingleFieldModel && requestField.value == null) {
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
