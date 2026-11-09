package org.treeWare.model.random

import io.kotest.property.Arb
import io.kotest.property.RandomSource
import io.kotest.property.arbitrary.arbitrary
import org.treeWare.metaModel.FieldType
import org.treeWare.metaModel.getEnumerationValuesMeta
import org.treeWare.metaModel.getFieldMeta
import org.treeWare.metaModel.getFieldNames
import org.treeWare.metaModel.getFieldTypeMeta
import org.treeWare.metaModel.getKeyFieldsMeta
import org.treeWare.metaModel.getMaxSizeConstraint
import org.treeWare.metaModel.getMetaName
import org.treeWare.metaModel.getMinSizeConstraint
import org.treeWare.metaModel.isAssociationFieldMeta
import org.treeWare.metaModel.isCompositionFieldMeta
import org.treeWare.metaModel.isConditionalFieldMeta
import org.treeWare.metaModel.isSetFieldMeta
import org.treeWare.metaModel.isUnconditionallyRequiredFieldMeta
import org.treeWare.model.core.EntityFactory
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
import org.treeWare.model.core.setPassword1waySingleField
import org.treeWare.model.core.setPassword2waySingleField
import org.treeWare.util.encodeBase64
import kotlin.random.Random

// region Public API

/**
 * Returns an [Arb] that generates random, valid model trees for the given meta-model.
 *
 * The trees are built top-down from [rootEntityMeta] using [rootFactory]. Keys are
 * synthesized deterministically (indexed per set) so set elements never collide, while
 * all other values are drawn from the [RandomSource] (and are therefore replayable
 * from the property-test seed). Generation is bounded by [ModelTreeConfig.maxDepth]
 * and [ModelTreeConfig.maxSetSize].
 */
fun Arb.Companion.modelTree(
    rootEntityMeta: EntityModel,
    rootFactory: EntityFactory,
    config: ModelTreeConfig = ModelTreeConfig()
): Arb<MutableEntityModel> = arbitrary { rs ->
    val state = GenerationState(RandomModelTreePolicy(rs.random), config)
    val root = rootFactory(null)
    state.populateEntity(root, rootEntityMeta, depth = 0)
    if (config.includeAssociations) state.populateAssociations(root)
    root
}

// endregion

// region Supported value helpers (also useful for direct unit testing)

/** Computes the [IntRange] of lengths for generated strings. */
fun stringLengthRange(minSize: UInt?, maxSize: UInt?, defaultMax: Int = 32): IntRange {
    val lo = (minSize?.toInt() ?: 0).coerceAtLeast(0)
    val hi = (maxSize?.toInt() ?: defaultMax).coerceAtLeast(lo)
    return lo..hi
}

/** Computes the [IntRange] of element counts for generated sets. */
fun setSizeRange(minSize: UInt?, maxSize: UInt?, configMax: Int): IntRange {
    val lo = (minSize?.toInt() ?: 1).coerceAtLeast(0)
    val hi = (maxSize?.toInt() ?: configMax).coerceAtMost(configMax).coerceAtLeast(lo)
    return lo..hi
}

// endregion

private val nameCodepoints: List<Int> = (('a'..'z') + ('0'..'9')).map { it.code } + '_'.code
private val printableAsciiCodepoints: List<Int> = (' '.code..'~'.code).toList()
private val hexDigits = "0123456789abcdef"

internal fun Random.nextString(lengthRange: IntRange, codepoints: List<Int> = printableAsciiCodepoints): String {
    val length = nextInt(lengthRange.first, lengthRange.last + 1)
    return (1..length).map { codepoints[nextInt(codepoints.size)].toChar() }.joinToString("")
}

internal fun Random.nextNameString(lengthRange: IntRange): String = nextString(lengthRange, nameCodepoints)

internal fun Random.nextHex(length: Int): String =
    (1..length).map { hexDigits[nextInt(16)] }.joinToString("")

internal fun Random.nextUuid(): String =
    "${nextHex(8)}-${nextHex(4)}-4${nextHex(3)}-8${nextHex(3)}-${nextHex(12)}"

/** Deterministic, format-valid UUID derived from a set-element index. */
fun indexedUuid(index: Int): String {
    val hex = index.toString(16).padStart(12, '0').takeLast(12)
    return "00000000-0000-4000-8000-$hex"
}

internal class GenerationState(val policy: ModelTreePolicy, val config: ModelTreeConfig) {
    /** Built entity instances by meta-model full name, for association target lookup. */
    val instancesByEntity = mutableMapOf<String, MutableList<MutableEntityModel>>()

    internal fun populateEntity(entity: MutableEntityModel, entityMeta: EntityModel, depth: Int) {
        registerInstance(entity, entityMeta)
        getFieldNames(entityMeta).forEach { fieldName ->
            val fieldMeta = getFieldMeta(entityMeta, fieldName)
            populateField(entity, fieldMeta, depth, minimal = false)
        }
    }

    fun populateMinimalEntity(entity: MutableEntityModel, entityMeta: EntityModel, depth: Int) {
        if (depth > 64) throw IllegalStateException(
            "Unsatisfiable required composition cycle at ${getMetaModelFullName(entityMeta)}"
        )
        registerInstance(entity, entityMeta)
        getFieldNames(entityMeta).forEach { fieldName ->
            val fieldMeta = getFieldMeta(entityMeta, fieldName)
            if (!isUnconditionallyRequiredFieldMeta(fieldMeta)) return@forEach
            populateField(entity, fieldMeta, depth, minimal = true)
        }
    }

    private fun populateField(
        entity: MutableEntityModel,
        fieldMeta: EntityModel,
        depth: Int,
        minimal: Boolean
    ) {
        val fieldName = getMetaName(fieldMeta)
        if (isAssociationFieldMeta(fieldMeta)) return // handled in a second pass when enabled
        if (isConditionalFieldMeta(fieldMeta)) return // conditional fields are omitted; absence is valid
        if (isSetFieldMeta(fieldMeta)) {
            if (minimal) return
            populateSetField(entity, fieldMeta, depth)
            return
        }
        if (!minimal && !isUnconditionallyRequiredFieldMeta(fieldMeta) && !policy.includeOptionalField(fieldMeta)) return
        when (getFieldTypeMeta(fieldMeta)) {
            FieldType.COMPOSITION -> {
                if (depth >= config.maxDepth) {
                    if (!isUnconditionallyRequiredFieldMeta(fieldMeta)) return
                    val child = getOrNewMutableSingleEntity(entity, fieldName)
                    val targetMeta = getMetaModelResolved(fieldMeta)?.compositionMeta
                        ?: throw IllegalStateException("Unresolved composition $fieldName")
                    populateMinimalEntity(child, targetMeta, depth + 1)
                } else {
                    val child = getOrNewMutableSingleEntity(entity, fieldName)
                    val targetMeta = getMetaModelResolved(fieldMeta)?.compositionMeta
                        ?: throw IllegalStateException("Unresolved composition $fieldName")
                    populateEntity(child, targetMeta, depth + 1)
                }
            }
            FieldType.ENUMERATION -> setEnumerationValue(entity, fieldMeta)
            FieldType.PASSWORD1WAY -> setPassword1waySingleField(entity, fieldName) {
                unhashed = policy.passwordValue(fieldMeta)
            }
            FieldType.PASSWORD2WAY -> setPassword2waySingleField(entity, fieldName) {
                unencrypted = policy.passwordValue(fieldMeta)
            }
            else -> setPrimitiveValue(entity, fieldMeta, randomPrimitiveString(fieldMeta))
        }
    }

    private fun populateSetField(entity: MutableEntityModel, fieldMeta: EntityModel, depth: Int) {
        val fieldName = getMetaName(fieldMeta)
        val sizeRange = setSizeRange(getMinSizeConstraint(fieldMeta), getMaxSizeConstraint(fieldMeta), config.maxSetSize)
        val count = policy.setElementCount(fieldMeta, sizeRange)
        if (count == 0) return
        val setField = getOrNewMutableSetField(entity, fieldName)
        repeat(count) { index ->
            // NOTE: getOrNewValue (not getNewMutableSetEntity) so primitive sets work too.
            when (val value = setField.getOrNewValue()) {
                is MutableEntityModel -> {
                    val targetMeta = getMetaModelResolved(fieldMeta)?.compositionMeta
                        ?: throw IllegalStateException("Unresolved composition $fieldName")
                    if (depth >= config.maxDepth) populateMinimalEntityKeys(value, targetMeta, index, depth + 1)
                    else {
                        populateEntity(value, targetMeta, depth + 1)
                        synthesizeKeys(value, targetMeta, index)
                    }
                    setField.addValue(value)
                }
                is MutablePrimitiveModel -> {
                    check(value.setValue(randomPrimitiveString(fieldMeta))) { "Cannot set $fieldName" }
                    setField.addValue(value)
                }
                is MutableAliasModel -> {
                    check(value.setValue(policy.stringValue(fieldMeta, 0..32))) { "Cannot set $fieldName" }
                    setField.addValue(value)
                }
                else -> throw IllegalStateException("Unsupported set element for $fieldName")
            }
        }
    }

    /**
     * Sets key fields with deterministic indexed values so elements of a set never collide.
     * Must be called before the element is added to its set.
     */
    private fun synthesizeKeys(element: MutableEntityModel, entityMeta: EntityModel, index: Int) {
        getKeyFieldsMeta(entityMeta).forEach { keyFieldMeta ->
            synthesizeKey(element, keyFieldMeta, index)
        }
    }

    private fun populateMinimalEntityKeys(
        element: MutableEntityModel,
        entityMeta: EntityModel,
        index: Int,
        depth: Int
    ) {
        if (depth > 64) throw IllegalStateException(
            "Unsatisfiable required composition cycle at ${getMetaModelFullName(entityMeta)}"
        )
        registerInstance(element, entityMeta)
        synthesizeKeys(element, entityMeta, index)
    }

    private fun synthesizeKey(element: MutableEntityModel, keyFieldMeta: EntityModel, index: Int) {
        val keyFieldName = getMetaName(keyFieldMeta)
        if (isCompositionFieldMeta(keyFieldMeta)) {
            val child = getOrNewMutableSingleEntity(element, keyFieldName)
            val targetMeta = getMetaModelResolved(keyFieldMeta)?.compositionMeta
                ?: throw IllegalStateException("Unresolved composition $keyFieldName")
            populateEntity(child, targetMeta, depth = 0)
            synthesizeKeys(child, targetMeta, index)
            return
        }
        val canonical = when (getFieldTypeMeta(keyFieldMeta)) {
            FieldType.STRING -> "key_${keyFieldName}_$index"
            FieldType.UUID -> indexedUuid(index)
            FieldType.INT8, FieldType.INT16, FieldType.INT32 -> index.toString()
            FieldType.UINT8, FieldType.UINT16, FieldType.UINT32 -> index.toString()
            FieldType.INT64 -> index.toLong().toString()
            FieldType.UINT64, FieldType.TIMESTAMP -> index.toULong().toString()
            FieldType.BOOLEAN -> (index % 2 == 0).toString()
            FieldType.ENUMERATION -> enumerationNames(keyFieldMeta).let { names ->
                if (names.isEmpty()) throw IllegalStateException("No values for $keyFieldName")
                names[index % names.size]
            }
            FieldType.FLOAT, FieldType.DOUBLE -> index.toDouble().toString()
            FieldType.BIG_INTEGER -> index.toString()
            FieldType.BIG_DECIMAL -> index.toDouble().toString()
            FieldType.BLOB -> encodeBase64(byteArrayOf(index.toByte()))
            FieldType.PASSWORD1WAY, FieldType.PASSWORD2WAY ->
                throw IllegalStateException("Password cannot be a key: $keyFieldName")
            FieldType.ALIAS -> "key_${keyFieldName}_$index"
            FieldType.ASSOCIATION ->
                throw IllegalStateException("Association cannot be a key: $keyFieldName")
            FieldType.COMPOSITION ->
                throw IllegalStateException("Unreachable composition key: $keyFieldName")
            null -> throw IllegalStateException("Missing type for $keyFieldName")
        }
        setPrimitiveValue(element, keyFieldMeta, canonical)
    }

    private fun setEnumerationValue(entity: MutableEntityModel, fieldMeta: EntityModel) {
        val names = enumerationNames(fieldMeta)
        if (names.isEmpty()) return
        setEnumerationSingleField(entity, getMetaName(fieldMeta), policy.enumerationValue(fieldMeta, names))
    }

    private fun enumerationNames(fieldMeta: EntityModel): List<String> {
        val enumerationMeta = getMetaModelResolved(fieldMeta)?.enumerationMeta ?: return emptyList()
        return getEnumerationValuesMeta(enumerationMeta).values.mapNotNull { valueMeta ->
            (valueMeta as? EntityModel)?.let { getMetaName(it) }
        }
    }

    /** Canonical string for a random value of a primitive field type. */
    private fun randomPrimitiveString(fieldMeta: EntityModel): String = when (getFieldTypeMeta(fieldMeta)) {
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
            val lengthRange = stringLengthRange(getMinSizeConstraint(fieldMeta), getMaxSizeConstraint(fieldMeta))
            val range = if (isUnconditionallyRequiredFieldMeta(fieldMeta)) {
                val lo = lengthRange.first.coerceAtLeast(1)
                lo..lengthRange.last.coerceAtLeast(lo)
            } else lengthRange
            policy.stringValue(fieldMeta, range)
        }
        FieldType.UUID -> policy.uuidValue(fieldMeta)
        FieldType.BLOB -> encodeBase64(policy.blobValue(fieldMeta, 32))
        FieldType.ALIAS -> policy.stringValue(fieldMeta, 1..32)
        FieldType.ENUMERATION, FieldType.PASSWORD1WAY, FieldType.PASSWORD2WAY,
        FieldType.ASSOCIATION, FieldType.COMPOSITION -> throw IllegalStateException(
            "Not a primitive: ${getMetaName(fieldMeta)}"
        )
        null -> throw IllegalStateException("Missing type for ${getMetaName(fieldMeta)}")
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

    private fun registerInstance(entity: MutableEntityModel, entityMeta: EntityModel) {
        val fullName = getMetaModelFullName(entityMeta) ?: return
        instancesByEntity.getOrPut(fullName) { mutableListOf() }.add(entity)
    }

    // region Associations (second pass)

    internal fun populateAssociations(root: MutableEntityModel) {
        walkAssociations(root, root.meta ?: return)
    }

    private fun walkAssociations(instance: MutableEntityModel, entityMeta: EntityModel) {
        getFieldNames(entityMeta).forEach { fieldName ->
            val fieldMeta = getFieldMeta(entityMeta, fieldName)
            if (isAssociationFieldMeta(fieldMeta)) {
                linkAssociation(instance, fieldMeta)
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
}
