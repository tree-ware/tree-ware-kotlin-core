package org.treeWare.model.traversal

import org.treeWare.metaModel.FieldType
import org.treeWare.metaModel.getFieldTypeMeta
import org.treeWare.metaModel.getMaxSizeConstraint
import org.treeWare.metaModel.getMetaName
import org.treeWare.metaModel.getMinSizeConstraint
import org.treeWare.metaModel.isUnconditionallyRequiredFieldMeta
import org.treeWare.model.core.EntityModel
import org.treeWare.util.encodeBase64

/**
 * Creation visitor that builds deterministic trees with first-valid values:
 * optional fields are always included, sets use the top of their allowed range,
 * and scalars take the first value of their full valid range.
 */
class DefaultLeader1MutableCreationVisitor : AbstractLeader1MutableCreationVisitor() {
    override fun scalarValue(fieldMeta: EntityModel, context: CreationContext): String =
        when (getFieldTypeMeta(fieldMeta)) {
            FieldType.BOOLEAN -> false.toString()
            FieldType.UINT8 -> 0L.toString()
            FieldType.UINT16 -> 0L.toString()
            FieldType.UINT32 -> 0L.toString()
            FieldType.UINT64 -> 0L.toString()
            FieldType.INT8 -> (-128L).toString()
            FieldType.INT16 -> (-32768L).toString()
            FieldType.INT32 -> Int.MIN_VALUE.toLong().toString()
            FieldType.INT64 -> Long.MIN_VALUE.toString()
            FieldType.FLOAT -> 0.0.toFloat().toString()
            FieldType.DOUBLE -> 0.0.toString()
            FieldType.BIG_INTEGER -> Long.MIN_VALUE.toString()
            FieldType.BIG_DECIMAL -> 0.0.toString()
            FieldType.TIMESTAMP -> 0L.toString()
            FieldType.STRING -> {
                val lengthRange =
                    stringLengthRange(getMinSizeConstraint(fieldMeta), getMaxSizeConstraint(fieldMeta))
                val range = if (isUnconditionallyRequiredFieldMeta(fieldMeta)) {
                    val lo = lengthRange.first.coerceAtLeast(1)
                    lo..lengthRange.last.coerceAtLeast(lo)
                } else lengthRange
                "x".repeat(range.first.coerceAtMost(32))
            }
            FieldType.UUID -> "00000000-0000-4000-8000-000000000000"
            FieldType.BLOB -> encodeBase64(ByteArray(0))
            FieldType.ALIAS -> "x"
            FieldType.PASSWORD1WAY, FieldType.PASSWORD2WAY -> "password"
            FieldType.ENUMERATION, FieldType.ASSOCIATION, FieldType.COMPOSITION ->
                throw IllegalStateException("Not a scalar value: ${getMetaName(fieldMeta)}")
            null -> throw IllegalStateException("Missing type for ${getMetaName(fieldMeta)}")
        }

    override fun enumerationValue(fieldMeta: EntityModel, names: List<String>, context: CreationContext): String =
        names.first()
}
