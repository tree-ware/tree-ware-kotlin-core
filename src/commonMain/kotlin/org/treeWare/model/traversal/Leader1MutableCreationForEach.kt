package org.treeWare.model.traversal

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
import org.treeWare.model.core.EntityModel
import org.treeWare.model.core.MutableAliasModel
import org.treeWare.model.core.MutableEntityModel
import org.treeWare.model.core.MutablePrimitiveModel
import org.treeWare.model.core.getMetaModelFullName
import org.treeWare.model.core.getMetaModelResolved
import org.treeWare.model.core.getOrNewMutableSetField
import org.treeWare.model.core.getOrNewMutableSingleEntity
import org.treeWare.model.core.getOrNewMutableSingleField
import org.treeWare.model.core.setEnumerationSingleField
import org.treeWare.model.core.setPassword1waySingleField
import org.treeWare.model.core.setPassword2waySingleField
import org.treeWare.util.encodeBase64

/**
 * Creates a model tree top-down starting from [root].
 *
 * The meta-model for each created entity is derived from the entity instance itself.
 * Composition fields are followed recursively: single compositions create one child
 * entity, set compositions create as many as the visitor requests. Key fields are
 * synthesized deterministically from the set-element index so elements of a set never
 * collide. Conditional and association fields are never followed (absence is valid);
 * associations are reported to the visitor for linking in a later pass.
 */
fun mutableCreationForEach(
    root: MutableEntityModel,
    config: CreationConfig = CreationConfig(),
    visitor: Leader1MutableCreationVisitor
): TraversalAction {
    CreationWalk(config, visitor).createEntity(root, CreationContext(depth = 0, isMinimal = false))
    return TraversalAction.CONTINUE
}

private class CreationWalk(val config: CreationConfig, val visitor: Leader1MutableCreationVisitor) {
    fun createEntity(instance: MutableEntityModel, context: CreationContext) {
        val entityMeta = instance.meta
            ?: throw IllegalStateException("Missing meta for entity being created")
        if (context.isMinimal && context.depth > 64) throw IllegalStateException(
            "Unsatisfiable required composition cycle at ${getMetaModelFullName(entityMeta)}"
        )
        visitor.visitEntity(entityMeta, instance, context)
        getFieldNames(entityMeta).forEach { fieldName ->
            val fieldMeta = getFieldMeta(entityMeta, fieldName)
            if (context.isMinimal && !isUnconditionallyRequiredFieldMeta(fieldMeta)) return@forEach
            createField(instance, fieldMeta, context)
        }
        visitor.leaveEntity(entityMeta, instance, context)
    }

    private fun createField(
        instance: MutableEntityModel,
        fieldMeta: EntityModel,
        context: CreationContext
    ) {
        val fieldName = getMetaName(fieldMeta)
        if (isAssociationFieldMeta(fieldMeta)) {
            visitor.visitAssociation(fieldMeta, instance, context)
            return
        }
        // Conditional fields are omitted; absence is valid.
        if (isConditionalFieldMeta(fieldMeta)) return
        if (isSetFieldMeta(fieldMeta)) {
            if (context.isMinimal) return
            createSetField(instance, fieldMeta, context)
            return
        }
        if (!context.isMinimal && !isUnconditionallyRequiredFieldMeta(fieldMeta) && !visitor.includeField(
                fieldMeta,
                context
            )
        ) return
        when (getFieldTypeMeta(fieldMeta)) {
            FieldType.COMPOSITION -> {
                if (context.depth >= config.maxDepth) {
                    if (!isUnconditionallyRequiredFieldMeta(fieldMeta)) return
                    val child = getOrNewMutableSingleEntity(instance, fieldName)
                    val targetMeta = getMetaModelResolved(fieldMeta)?.compositionMeta
                        ?: throw IllegalStateException("Unresolved composition $fieldName")
                    createEntity(child, context.copy(depth = context.depth + 1, isMinimal = true, setIndex = null))
                } else {
                    val child = getOrNewMutableSingleEntity(instance, fieldName)
                    val targetMeta = getMetaModelResolved(fieldMeta)?.compositionMeta
                        ?: throw IllegalStateException("Unresolved composition $fieldName")
                    createEntity(child, context.copy(depth = context.depth + 1, setIndex = null))
                }
            }
            FieldType.ENUMERATION -> {
                val names = enumerationNames(fieldMeta)
                if (names.isEmpty()) return
                setEnumerationSingleField(instance, fieldName, visitor.enumerationValue(fieldMeta, names, context))
            }
            // NOTE: setUnhashed/setUnencrypted (rather than direct field assignment)
            // so that password values are hashed/encrypted when the meta-model
            // configures a hasher/cipher. Without one they store the value as-is.
            FieldType.PASSWORD1WAY -> setPassword1waySingleField(instance, fieldName) {
                setUnhashed(visitor.scalarValue(fieldMeta, context))
            }
            FieldType.PASSWORD2WAY -> setPassword2waySingleField(instance, fieldName) {
                setUnencrypted(visitor.scalarValue(fieldMeta, context))
            }
            null -> throw IllegalStateException("Missing type for $fieldName")
            else -> setPrimitiveValue(instance, fieldMeta, visitor.scalarValue(fieldMeta, context))
        }
    }

    private fun createSetField(
        instance: MutableEntityModel,
        fieldMeta: EntityModel,
        context: CreationContext
    ) {
        val fieldName = getMetaName(fieldMeta)
        val sizeRange =
            setSizeRange(getMinSizeConstraint(fieldMeta), getMaxSizeConstraint(fieldMeta), config.maxSetSize)
        val count = visitor.setElementCount(fieldMeta, sizeRange, context)
        if (count == 0) return
        val setField = getOrNewMutableSetField(instance, fieldName)
        repeat(count) { index ->
            val elementContext = context.copy(depth = context.depth + 1, isMinimal = false, setIndex = index)
            // NOTE: getOrNewValue (not getNewMutableSetEntity) so primitive sets work too.
            when (val value = setField.getOrNewValue()) {
                is MutableEntityModel -> {
                    val targetMeta = getMetaModelResolved(fieldMeta)?.compositionMeta
                        ?: throw IllegalStateException("Unresolved composition $fieldName")
                    if (context.depth >= config.maxDepth) createMinimalKeys(value, targetMeta, index, elementContext)
                    else {
                        createEntity(value, elementContext)
                        synthesizeKeys(value, targetMeta, index, elementContext)
                    }
                    setField.addValue(value)
                }
                is MutablePrimitiveModel -> {
                    check(value.setValue(visitor.scalarValue(fieldMeta, elementContext))) { "Cannot set $fieldName" }
                    setField.addValue(value)
                }
                is MutableAliasModel -> {
                    check(value.setValue(visitor.scalarValue(fieldMeta, elementContext))) { "Cannot set $fieldName" }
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
    private fun synthesizeKeys(
        element: MutableEntityModel,
        entityMeta: EntityModel,
        index: Int,
        context: CreationContext
    ) {
        getKeyFieldsMeta(entityMeta).forEach { keyFieldMeta ->
            synthesizeKey(element, keyFieldMeta, index, context)
        }
    }

    private fun createMinimalKeys(
        element: MutableEntityModel,
        entityMeta: EntityModel,
        index: Int,
        context: CreationContext
    ) {
        if (context.depth > 64) throw IllegalStateException(
            "Unsatisfiable required composition cycle at ${getMetaModelFullName(entityMeta)}"
        )
        visitor.visitEntity(entityMeta, element, context)
        synthesizeKeys(element, entityMeta, index, context)
        visitor.leaveEntity(entityMeta, element, context)
    }

    private fun synthesizeKey(
        element: MutableEntityModel,
        keyFieldMeta: EntityModel,
        index: Int,
        context: CreationContext
    ) {
        val keyFieldName = getMetaName(keyFieldMeta)
        if (isCompositionFieldMeta(keyFieldMeta)) {
            val child = getOrNewMutableSingleEntity(element, keyFieldName)
            val targetMeta = getMetaModelResolved(keyFieldMeta)?.compositionMeta
                ?: throw IllegalStateException("Unresolved composition $keyFieldName")
            createEntity(child, CreationContext(depth = 0, isMinimal = false))
            synthesizeKeys(child, targetMeta, index, context)
            return
        }
        when (getFieldTypeMeta(keyFieldMeta)) {
            FieldType.STRING -> setPrimitiveValue(element, keyFieldMeta, "key_${keyFieldName}_$index")
            FieldType.UUID -> setPrimitiveValue(element, keyFieldMeta, indexedUuid(index))
            FieldType.INT8, FieldType.INT16, FieldType.INT32 ->
                setPrimitiveValue(element, keyFieldMeta, index.toString())
            FieldType.UINT8, FieldType.UINT16, FieldType.UINT32 ->
                setPrimitiveValue(element, keyFieldMeta, index.toString())
            FieldType.INT64 -> setPrimitiveValue(element, keyFieldMeta, index.toLong().toString())
            FieldType.UINT64, FieldType.TIMESTAMP ->
                setPrimitiveValue(element, keyFieldMeta, index.toULong().toString())
            FieldType.BOOLEAN -> setPrimitiveValue(element, keyFieldMeta, (index % 2 == 0).toString())
            // NOTE: the field is set with an enumeration setter (not a primitive one) so that
            // enumeration keys do not fail the primitive value check.
            FieldType.ENUMERATION -> {
                val names = enumerationNames(keyFieldMeta)
                if (names.isEmpty()) throw IllegalStateException("No values for $keyFieldName")
                setEnumerationSingleField(element, keyFieldName, names[index % names.size])
            }
            FieldType.FLOAT, FieldType.DOUBLE ->
                setPrimitiveValue(element, keyFieldMeta, index.toDouble().toString())
            FieldType.BIG_INTEGER -> setPrimitiveValue(element, keyFieldMeta, index.toString())
            FieldType.BIG_DECIMAL -> setPrimitiveValue(element, keyFieldMeta, index.toDouble().toString())
            FieldType.BLOB -> setPrimitiveValue(element, keyFieldMeta, encodeBase64(byteArrayOf(index.toByte())))
            FieldType.PASSWORD1WAY, FieldType.PASSWORD2WAY ->
                throw IllegalStateException("Password cannot be a key: $keyFieldName")
            FieldType.ALIAS -> setPrimitiveValue(element, keyFieldMeta, "key_${keyFieldName}_$index")
            FieldType.ASSOCIATION ->
                throw IllegalStateException("Association cannot be a key: $keyFieldName")
            FieldType.COMPOSITION ->
                throw IllegalStateException("Unreachable composition key: $keyFieldName")
            null -> throw IllegalStateException("Missing type for $keyFieldName")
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

    private fun enumerationNames(fieldMeta: EntityModel): List<String> {
        val enumerationMeta = getMetaModelResolved(fieldMeta)?.enumerationMeta ?: return emptyList()
        return getEnumerationValuesMeta(enumerationMeta).values.mapNotNull { valueMeta ->
            (valueMeta as? EntityModel)?.let { getMetaName(it) }
        }
    }
}

/** Deterministic, format-valid UUID derived from a set-element index. */
private fun indexedUuid(index: Int): String {
    val hex = index.toString(16).padStart(12, '0').takeLast(12)
    return "00000000-0000-4000-8000-$hex"
}
