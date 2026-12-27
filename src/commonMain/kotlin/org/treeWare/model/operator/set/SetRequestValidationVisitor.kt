package org.treeWare.model.operator.set

import org.treeWare.metaModel.*
import org.treeWare.model.core.*
import org.treeWare.model.operator.ElementModelError
import org.treeWare.model.operator.GranularityStack
import org.treeWare.model.operator.ModelPathStack
import org.treeWare.model.operator.set.aux.SetAux
import org.treeWare.model.operator.set.aux.SetAuxStack
import org.treeWare.model.operator.set.aux.getSetAux
import org.treeWare.model.traversal.AbstractLeader1ModelVisitor
import org.treeWare.model.traversal.TraversalAction
import org.treeWare.model.validation.validateAssociation
import org.treeWare.util.assertInDevMode

/**
 * Validates a set-request model.
 *
 * Validates the following:
 * 1. All required fields are specified.
 *    a. Keys are required fields, but since it is not possible to create a model without keys, they do not have to be
 *       validated here.
 * 2. Field constraints are met.
 * 3. Associations are valid.
 * 5. Nested set_ aux types are valid.
 * 6. Entities to be deleted contain only keys, null-valued single fields
 *    (field-deletion markers), and DELETE-marked composition children. Any
 *    other valued single field under an active DELETE is an error.
 */
class SetRequestValidationVisitor : AbstractLeader1ModelVisitor<TraversalAction>(TraversalAction.CONTINUE) {
    val errors = mutableListOf<ElementModelError>()

    private val modelPathStack = ModelPathStack()
    private val granularityStack = GranularityStack()
    private val setAuxStack = SetAuxStack()

    override fun visitEntity(leaderEntity1: EntityModel): TraversalAction {
        if (isCompositionKey(leaderEntity1)) {
            modelPathStack.pushEntity(leaderEntity1, true)
            granularityStack.push(leaderEntity1)
            setAuxStack.push(null)
            return TraversalAction.CONTINUE
        }

        modelPathStack.pushEntity(leaderEntity1)
        val entityPath = modelPathStack.peekModelPath()
        val missingKeys = modelPathStack.peekKeys().missing
        if (missingKeys.isNotEmpty()) errors.add(ElementModelError(entityPath, "missing keys: $missingKeys"))

        val previousGranularity = granularityStack.peekActive()
        granularityStack.push(leaderEntity1)
        val currentGranularity = granularityStack.peekActive()

        val setAuxError = setAuxStack.push(getSetAux(leaderEntity1), true, previousGranularity)
        if (setAuxError != null) {
            errors.add(ElementModelError(entityPath, setAuxError))
        } else when (setAuxStack.peekActive()) {
            SetAux.CREATE -> errors.addAll(validateFieldExistence(leaderEntity1, entityPath, true, true, true))
            SetAux.UPDATE -> errors.addAll(
                validateFieldExistence(
                    leaderEntity1,
                    entityPath,
                    currentGranularity == Granularity.SUB_TREE,
                    false,
                    true
                )
            )

            SetAux.DELETE -> {}
            null -> {}
        }

        return TraversalAction.CONTINUE
    }

    override fun leaveEntity(leaderEntity1: EntityModel) {
        setAuxStack.pop()
        granularityStack.pop()
        modelPathStack.popEntity()
        if (isRootEntity(leaderEntity1)) {
            assertInDevMode(setAuxStack.isEmpty())
            assertInDevMode(granularityStack.isEmpty())
            assertInDevMode(modelPathStack.isEmpty())
            if (setAuxStack.nothingToSet) errors.add(
                ElementModelError("/", "set_ aux not attached to any composition field or entity")
            )
        }
    }

    override fun visitSingleField(leaderField1: SingleFieldModel): TraversalAction {
        modelPathStack.pushField(leaderField1)
        if (isCompositionField(leaderField1)) return validateCompositionField(leaderField1)
        // Field-level aux is how fields are marked for deletion: push it so
        // nesting rules apply and field-only deletes count as something to set.
        val fieldAuxError = setAuxStack.push(getSetAux(leaderField1))
        fieldAuxError?.also {
            errors.add(ElementModelError(modelPathStack.peekModelPath(), it))
        }
        if (!isInCompositionKey(leaderField1)) {
            if (isKeyField(leaderField1)) {
                if (getSetAux(leaderField1) != null) {
                    errors.add(
                        ElementModelError(
                            modelPathStack.peekModelPath(),
                            "key field must not carry set_ aux"
                        )
                    )
                }
            } else if (isUnmarkedDeleteSingle(leaderField1)) {
                errors.add(
                    ElementModelError(
                        modelPathStack.peekModelPath(),
                        "field must be marked `delete` in a delete-request"
                    )
                )
            }
        }
        return when (getFieldType(leaderField1)) {
            FieldType.STRING -> validateSingleStringConstraints(leaderField1)
            FieldType.ASSOCIATION -> validateSingleAssociation(leaderField1)
            else -> TraversalAction.CONTINUE
        }
    }

    /**
     * Returns true if [field] is a non-key single field without its own
     * DELETE aux under an active DELETE. Fields are deleted only via
     * field-level DELETE aux, so an unmarked single — valued or null — is
     * rejected: its intent is ambiguous (retain or detach?), and a bare null
     * in particular catches requests written against the old null-marker
     * rule.
     *
     * Contents of composition keys are identity, so they are exempt. Sets
     * need no marking: an unmarked set is governed by its members, each of
     * which carries its own aux under an active DELETE.
     */
    private fun isUnmarkedDeleteSingle(field: SingleFieldModel): Boolean {
        if (setAuxStack.peekActive() != SetAux.DELETE) return false
        if (getSetAux(field) != null) return false
        return true
    }

    /**
     * Returns true if [field] is a null set field without its own DELETE aux
     * under an active DELETE. Like bare null singles, a null set without
     * field-level DELETE aux is rejected.
     *
     * Contents of composition keys are identity, so they are exempt.
     */
    private fun isBareNullDeleteSet(field: SetFieldModel): Boolean {
        if (setAuxStack.peekActive() != SetAux.DELETE) return false
        if (getSetAux(field) != null) return false
        if (!field.isNull) return false
        return true
    }

    private fun isInCompositionKey(field: FieldModel): Boolean =
        (field.parent as? EntityModel)?.let { isCompositionKey(it) } ?: false

    override fun leaveSingleField(leaderField1: SingleFieldModel) {
        modelPathStack.popField()
        setAuxStack.pop()
    }

    override fun visitSetField(leaderField1: SetFieldModel): TraversalAction {
        modelPathStack.pushField(leaderField1)
        if (!isInCompositionKey(leaderField1) && !isKeyField(leaderField1) &&
            isBareNullDeleteSet(leaderField1)
        ) {
            errors.add(
                ElementModelError(
                    modelPathStack.peekModelPath(),
                    "field must be marked `delete` in a delete-request"
                )
            )
        }
        return validateCompositionField(leaderField1)
    }

    override fun leaveSetField(leaderField1: SetFieldModel) {
        modelPathStack.popField()
        setAuxStack.pop()
    }

    private fun validateSingleStringConstraints(field: SingleFieldModel): TraversalAction {
        // Skip if there are no constraints.
        val fieldMeta = field.meta ?: throw IllegalStateException("Meta-model is missing for field")
        // TODO(performance): need a single flag to avoid individual checks
        val minSize = getMinSizeConstraint(fieldMeta)?.toInt()
        val maxSize = getMaxSizeConstraint(fieldMeta)?.toInt()
        val regex = getRegexConstraint(fieldMeta)
        if (minSize == null && maxSize == null && regex == null) return TraversalAction.CONTINUE

        // A null value is the deletion marker for a single field
        // (produced by Difference#toSetRequest): it carries no value to
        // constrain, so it is accepted here and handled by SetDelegates.
        val fieldPath = modelPathStack.peekModelPath()
        val primitive = field.value as PrimitiveModel?
        if (primitive != null) validateStringValue(fieldPath, primitive.value as String, minSize, maxSize, regex)

        return TraversalAction.CONTINUE
    }

    private fun validateStringValue(
        fieldPath: String,
        value: String,
        minSize: Int?,
        maxSize: Int?,
        regex: String?
    ) {
        val length = value.length
        if (minSize != null && length < minSize) {
            errors.add(
                ElementModelError(fieldPath, "length $length of string '$value' is less than minimum size $minSize")
            )
        }
        if (maxSize != null && length > maxSize) {
            errors.add(
                ElementModelError(fieldPath, "length $length of string '$value' is more than maximum size $maxSize")
            )
        }
        if (regex != null && !Regex(regex).matches(value)) {
            errors.add(ElementModelError(fieldPath, "string '$value' does not match regex '$regex'"))
        }
    }

    private fun validateSingleAssociation(field: SingleFieldModel): TraversalAction {
        // A null value is the deletion marker for a single field
        // (produced by Difference#toSetRequest): there is no path to validate,
        // so it is accepted here and handled by SetDelegates.
        val value = field.value as AssociationModel?
        val error = value?.let { validateAssociation(it) }
        error?.also {
            val fieldPath = modelPathStack.peekModelPath()
            errors.add(ElementModelError(fieldPath, it))
        }
        return TraversalAction.CONTINUE
    }

    private fun validateCompositionField(field: FieldModel): TraversalAction {
        val setAuxError = setAuxStack.push(getSetAux(field))
        setAuxError?.also {
            val fieldPath = modelPathStack.peekModelPath()
            errors.add(ElementModelError(fieldPath, it))
        }
        return TraversalAction.CONTINUE
    }
}