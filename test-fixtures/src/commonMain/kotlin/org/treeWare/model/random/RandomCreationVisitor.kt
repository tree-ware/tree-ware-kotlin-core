package org.treeWare.model.random

import org.treeWare.metaModel.FieldType
import org.treeWare.metaModel.getFieldMeta
import org.treeWare.metaModel.getFieldNames
import org.treeWare.metaModel.getFieldTypeMeta
import org.treeWare.metaModel.getMaxSizeConstraint
import org.treeWare.metaModel.getMetaName
import org.treeWare.metaModel.getMinSizeConstraint
import org.treeWare.metaModel.isAssociationFieldMeta
import org.treeWare.metaModel.isSetFieldMeta
import org.treeWare.metaModel.isUnconditionallyRequiredFieldMeta
import org.treeWare.model.core.EntityModel
import org.treeWare.model.core.MutableAliasModel
import org.treeWare.model.core.MutableEntityModel
import org.treeWare.model.core.MutablePrimitiveModel
import org.treeWare.model.core.MutableSetFieldModel
import org.treeWare.model.core.MutableSingleFieldModel
import org.treeWare.model.core.PrimitiveModel
import org.treeWare.model.core.SingleFieldModel
import org.treeWare.model.core.getEntityFieldName
import org.treeWare.model.core.getMetaModelFullName
import org.treeWare.model.core.getMetaModelResolved
import org.treeWare.model.core.getNewMutableSetEntity
import org.treeWare.model.core.getOrNewMutableSetField
import org.treeWare.model.core.getOrNewMutableSingleAssociation
import org.treeWare.model.core.getOrNewMutableSingleEntity
import org.treeWare.model.core.getOrNewMutableSingleField
import org.treeWare.model.core.getPathFromRoot
import org.treeWare.model.core.setEnumerationSingleField
import org.treeWare.model.traversal.AbstractLeader1MutableCreationVisitor
import org.treeWare.model.traversal.CreationContext
import org.treeWare.model.traversal.stringLengthRange
import org.treeWare.util.encodeBase64

/** Creation visitor that draws every data decision from a [ModelTreePolicy]. */
class RandomCreationVisitor(val policy: ModelTreePolicy) : AbstractLeader1MutableCreationVisitor() {
    /** Built entity instances by meta-model full name, for association target lookup. */
    val instancesByEntity = mutableMapOf<String, MutableList<MutableEntityModel>>()

    override fun visitEntity(entityMeta: EntityModel, instance: MutableEntityModel, context: CreationContext) {
        val fullName = getMetaModelFullName(entityMeta) ?: return
        instancesByEntity.getOrPut(fullName) { mutableListOf() }.add(instance)
    }

    override fun includeField(fieldMeta: EntityModel, context: CreationContext): Boolean =
        policy.includeOptionalField(fieldMeta)

    override fun setElementCount(fieldMeta: EntityModel, range: IntRange, context: CreationContext): Int =
        policy.setElementCount(fieldMeta, range)

    /** Canonical string for a random value of a scalar field type. */
    override fun scalarValue(fieldMeta: EntityModel, context: CreationContext): String =
        when (getFieldTypeMeta(fieldMeta)) {
            FieldType.BOOLEAN -> policy.booleanValue(fieldMeta).toString()
            FieldType.UINT8 -> policy.intValue(fieldMeta, 0L..255L).toString()
            FieldType.UINT16 -> policy.intValue(fieldMeta, 0L..65535L).toString()
            FieldType.UINT32 -> policy.intValue(fieldMeta, 0L..4294967295L).toString()
            // NOTE: ULong range exceeds Long; the top slice is best-effort uncovered.
            FieldType.UINT64 -> policy.intValue(fieldMeta, 0L..Long.MAX_VALUE).toString()
            FieldType.INT8 -> policy.intValue(fieldMeta, -128L..127L).toString()
            FieldType.INT16 -> policy.intValue(fieldMeta, -32768L..32767L).toString()
            FieldType.INT32 -> policy.intValue(fieldMeta, Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()).toString()
            FieldType.INT64 -> policy.intValue(fieldMeta, Long.MIN_VALUE..Long.MAX_VALUE).toString()
            FieldType.FLOAT -> policy.floatValue(fieldMeta).toFloat().toString()
            FieldType.DOUBLE -> policy.floatValue(fieldMeta).toString()
            FieldType.BIG_INTEGER -> policy.intValue(fieldMeta, Long.MIN_VALUE..Long.MAX_VALUE).toString()
            FieldType.BIG_DECIMAL -> policy.floatValue(fieldMeta).toString()
            FieldType.TIMESTAMP -> policy.intValue(fieldMeta, 0L..2_000_000_000L).toString()
            FieldType.STRING -> {
                val lengthRange =
                    stringLengthRange(getMinSizeConstraint(fieldMeta), getMaxSizeConstraint(fieldMeta))
                val range = if (isUnconditionallyRequiredFieldMeta(fieldMeta)) {
                    val lo = lengthRange.first.coerceAtLeast(1)
                    lo..lengthRange.last.coerceAtLeast(lo)
                } else lengthRange
                policy.stringValue(fieldMeta, range)
            }
            FieldType.UUID -> policy.uuidValue(fieldMeta)
            FieldType.BLOB -> encodeBase64(policy.blobValue(fieldMeta, 32))
            FieldType.ALIAS ->
                if (context.setIndex == null) policy.stringValue(fieldMeta, 1..32)
                else policy.stringValue(fieldMeta, 0..32)
            FieldType.PASSWORD1WAY, FieldType.PASSWORD2WAY -> policy.passwordValue(fieldMeta)
            FieldType.ENUMERATION, FieldType.ASSOCIATION, FieldType.COMPOSITION -> throw IllegalStateException(
                "Not a scalar value: ${getMetaName(fieldMeta)}"
            )
            null -> throw IllegalStateException("Missing type for ${getMetaName(fieldMeta)}")
        }

    override fun enumerationValue(
        fieldMeta: EntityModel,
        names: List<String>,
        context: CreationContext
    ): String = policy.enumerationValue(fieldMeta, names)

    // region Associations (second pass)

    fun populateAssociations(root: MutableEntityModel) {
        walkAssociations(root, root.meta ?: return)
    }

    private fun walkAssociations(instance: MutableEntityModel, entityMeta: EntityModel) {
        getFieldNames(entityMeta).forEach { fieldName ->
            val fieldMeta = getFieldMeta(entityMeta, fieldName)
            if (isAssociationFieldMeta(fieldMeta)) {
                // Like any other field: required associations always populate,
                // optional ones follow the policy, so randomness covers both
                // presence and absence over time.
                if (isUnconditionallyRequiredFieldMeta(fieldMeta) || policy.includeOptionalField(fieldMeta)) {
                    linkAssociation(instance, fieldMeta)
                }
                return@forEach
            }
            val field = instance.getField(fieldName) ?: return@forEach
            when (field) {
                is MutableSingleFieldModel -> {
                    val value = field.value as? MutableEntityModel ?: return@forEach
                    val childMeta = value.meta ?: return@forEach
                    walkAssociations(value, childMeta)
                }
                is MutableSetFieldModel -> field.values.forEach { element ->
                    val child = element as? MutableEntityModel ?: return@forEach
                    val childMeta = child.meta ?: return@forEach
                    walkAssociations(child, childMeta)
                }
                else -> Unit
            }
        }
    }

    private fun linkAssociation(instance: MutableEntityModel, fieldMeta: EntityModel) {
        val associationMeta = getMetaModelResolved(fieldMeta)?.associationMeta ?: return
        val targetFullName = getMetaModelFullName(associationMeta.targetEntityMeta) ?: return
        val candidates = instancesByEntity[targetFullName] ?: return
        if (candidates.isEmpty()) return
        val target = policy.chooseFrom(candidates)
        val association = getOrNewMutableSingleAssociation(instance, getMetaName(fieldMeta))
        mirrorPath(association.value, target)
    }

    /**
     * Recreates the path from the root to [target] inside [cursor] (an association value
     * root), copying key values along the way so the link resolves to [target].
     */
    private fun mirrorPath(cursor: MutableEntityModel, target: MutableEntityModel) {
        val valueRootMeta = cursor.meta
        val path = target.getPathFromRoot()
        if (path.isEmpty() || path.first().meta != valueRootMeta) return
        var current = cursor
        for (level in 1 until path.size) {
            val step = path[level]
            val stepFieldName = getEntityFieldName(step) ?: return
            val stepField = current.getField(stepFieldName)
            val child: MutableEntityModel = when (stepField) {
                is MutableSetFieldModel -> findOrCreateSetElement(stepField, step)
                is MutableSingleFieldModel ->
                    stepField.value as? MutableEntityModel
                        ?: getOrNewMutableSingleEntity(current, stepFieldName)
                null -> {
                    // The field does not exist yet in the value tree: mirror the
                    // multiplicity from the value entity's own meta-model.
                    val currentMeta = current.meta ?: return
                    val valueFieldMeta = getFieldMeta(currentMeta, stepFieldName)
                    if (isSetFieldMeta(valueFieldMeta)) {
                        findOrCreateSetElement(
                            getOrNewMutableSetField(current, stepFieldName),
                            step
                        )
                    } else getOrNewMutableSingleEntity(current, stepFieldName)
                }
                else -> return
            }
            copyKeys(child, step)
            current = child
        }
    }

    private fun findOrCreateSetElement(
        setField: MutableSetFieldModel,
        step: EntityModel
    ): MutableEntityModel {
        setField.values.forEach { element ->
            val candidate = element as? MutableEntityModel ?: return@forEach
            if (keysMatch(candidate, step)) return candidate
        }
        val created = getNewMutableSetEntity(setField)
        copyKeys(created, step)
        setField.addValue(created)
        return created
    }

    private fun keysMatch(a: MutableEntityModel, b: EntityModel): Boolean {
        val aKeys = try {
            a.getKeyFields()
        } catch (_: Exception) {
            return false
        }
        val bKeys = try {
            b.getKeyFields()
        } catch (_: Exception) {
            return false
        }
        if (aKeys.missing.isNotEmpty() || bKeys.missing.isNotEmpty()) return false
        if (aKeys.available.size != bKeys.available.size) return false
        return aKeys.available.zip(bKeys.available).all { (aKey, bKey) ->
            getMetaName(aKey.meta) == getMetaName(bKey.meta) && keyValuesEqual(aKey, bKey)
        }
    }

    private fun keyValuesEqual(aKey: SingleFieldModel, bKey: SingleFieldModel): Boolean {
        val aValue = (aKey.value as? PrimitiveModel)?.value
        val bValue = (bKey.value as? PrimitiveModel)?.value
        if (aValue is ByteArray && bValue is ByteArray) return aValue.contentEquals(bValue)
        return aValue == bValue
    }

    private fun copyKeys(target: MutableEntityModel, source: EntityModel) {
        val (availableKeys, _) = source.getKeyFields()
        availableKeys.forEach { sourceKey ->
            copyKey(target, sourceKey)
        }
    }

    private fun copyKey(target: MutableEntityModel, sourceKey: SingleFieldModel) {
        val keyFieldName = getMetaName(sourceKey.meta)
        val targetMeta = target.meta ?: throw IllegalStateException("Missing meta for association target")
        val keyFieldMeta = getFieldMeta(targetMeta, keyFieldName)
        val sourceValue = sourceKey.value
        if (sourceValue is EntityModel) {
            val child = getOrNewMutableSingleEntity(target, keyFieldName)
            copyKeys(child, sourceValue as EntityModel)
            return
        }
        val canonical = when (val v = (sourceValue as? PrimitiveModel)?.value) {
            is ByteArray -> encodeBase64(v)
            else -> v.toString()
        }
        when (getFieldTypeMeta(keyFieldMeta)) {
            FieldType.ENUMERATION -> setEnumerationSingleField(target, keyFieldName, canonical)
            else -> setPrimitiveValue(target, keyFieldMeta, canonical)
        }
    }

    private fun setPrimitiveValue(entity: MutableEntityModel, fieldMeta: EntityModel, canonical: String) {
        val field = getOrNewMutableSingleField(entity, getMetaName(fieldMeta))
        val set = when (val value = field.getOrNewValue()) {
            is MutablePrimitiveModel -> value.setValue(canonical)
            is MutableAliasModel -> value.setValue(canonical)
            else -> throw IllegalStateException("Not a primitive value: ${getMetaName(fieldMeta)}")
        }
        check(set) { "Cannot set ${getMetaName(fieldMeta)} to $canonical" }
    }

    // endregion
}
