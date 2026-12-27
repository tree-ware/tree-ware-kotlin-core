package org.treeWare.model.operator.set

import org.treeWare.metaModel.FieldType
import org.treeWare.model.core.*
import org.treeWare.model.operator.*
import org.treeWare.model.operator.set.aux.SetAux
import org.treeWare.model.operator.set.aux.SetAuxStack
import org.treeWare.model.operator.set.aux.getSetAux
import org.treeWare.model.traversal.AbstractLeader1ModelVisitor
import org.treeWare.model.traversal.TraversalAction
import org.treeWare.model.traversal.forEach
import org.treeWare.util.assertInDevMode

class SetDelegateVisitor(
    private val setDelegate: SetDelegate,
    private val entityDelegates: EntityDelegateRegistry<SetEntityDelegate>?
) : AbstractLeader1ModelVisitor<TraversalAction>(TraversalAction.CONTINUE) {
    val errors = mutableListOf<ElementModelError>()

    private val modelPathStack = ModelPathStack()
    private val setAuxStack = SetAuxStack()

    override fun visitEntity(leaderEntity1: EntityModel): TraversalAction {
        if (isCompositionKey(leaderEntity1)) {
            modelPathStack.pushEntity(null)
            setAuxStack.push(null)
            return TraversalAction.ABORT_SUB_TREE
        }
        val entityFullName = getMetaModelFullName(leaderEntity1)
        val entityDelegate = entityDelegates?.get(entityFullName)
        if (entityDelegate?.isSingleValue() == true) {
            modelPathStack.pushEntity(null)
            setAuxStack.push(null)
            return TraversalAction.ABORT_SUB_TREE
        }

        // The field path and entity path are both needed.
        val fieldPath = if (modelPathStack.isEmpty()) "/" else modelPathStack.peekModelPath()
        modelPathStack.pushEntity(leaderEntity1)
        val entityPath = modelPathStack.peekModelPath()

        val setAuxError = setAuxStack.push(getSetAux(leaderEntity1))
        assertInDevMode(setAuxError == null)
        val keys = modelPathStack.peekKeys()
        val (associations, other) = getNonKeys(leaderEntity1)
        // An entity without its own aux still reaches the delegate when it
        // carries field-level deletes: it is merged as an update that
        // detaches the marked fields while retaining the rest.
        val activeSetAux = setAuxStack.peekActive()
            ?: if (hasDeleteMarkedFields(associations, other)) SetAux.UPDATE
            else return TraversalAction.CONTINUE
        val delegateResponse = setDelegate.setEntity(
            activeSetAux,
            leaderEntity1,
            fieldPath,
            entityPath,
            modelPathStack.ancestorKeys(),
            keys.available,
            associations,
            other
        )
        return when (delegateResponse) {
            Response.Success -> TraversalAction.CONTINUE
            is Response.ErrorList -> {
                errors.addAll(delegateResponse.errorList)
                TraversalAction.ABORT_SUB_TREE
            }
            is Response.ErrorModel -> TODO()
            is Response.Model -> TraversalAction.CONTINUE
        }
    }

    override fun leaveEntity(leaderEntity1: EntityModel) {
        modelPathStack.popEntity()
        setAuxStack.pop()
    }

    override fun visitSingleField(leaderField1: SingleFieldModel): TraversalAction {
        modelPathStack.pushField(leaderField1)
        if (isCompositionField(leaderField1)) {
            val setAuxError = setAuxStack.push(getSetAux(leaderField1))
            assertInDevMode(setAuxError == null)
        }
        return TraversalAction.CONTINUE
    }

    override fun leaveSingleField(leaderField1: SingleFieldModel) {
        modelPathStack.popField()
        if (isCompositionField(leaderField1)) setAuxStack.pop()
    }

    override fun visitSetField(leaderField1: SetFieldModel): TraversalAction {
        modelPathStack.pushField(leaderField1)
        val setAuxError = setAuxStack.push(getSetAux(leaderField1))
        assertInDevMode(setAuxError == null)
        return TraversalAction.CONTINUE
    }

    override fun leaveSetField(leaderField1: SetFieldModel) {
        modelPathStack.popField()
        setAuxStack.pop()
    }

    private fun getNonKeys(entity: EntityModel): NonKeys {
        val visitor = NonKeysVisitor(entityDelegates)
        forEach(entity, visitor, false)
        return NonKeys(visitor.associations, visitor.other)
    }

    private fun hasDeleteMarkedFields(associations: List<FieldModel>, other: List<FieldModel>): Boolean =
        associations.any { getSetAux(it) == SetAux.DELETE } ||
            other.any { getSetAux(it) == SetAux.DELETE }
}

/** Contains associations and non-composition/non-association fields. */
private data class NonKeys(val associations: List<FieldModel>, val other: List<FieldModel>)

private class NonKeysVisitor(
    private val entityDelegates: EntityDelegateRegistry<SetEntityDelegate>?
) : AbstractLeader1ModelVisitor<TraversalAction>(TraversalAction.CONTINUE) {
    val associations = mutableListOf<FieldModel>()
    val other = mutableListOf<FieldModel>()

    private var visitEntityCount = 0
    // Keys are match identity for set elements, but an entity that is the
    // value of a single field is matched by field name, so its keys are
    // ordinary values that set() must copy (e.g. updating a keyed child in
    // place). Composition-key entities never reach here: the visitor skips
    // them before collecting fields.
    private var parentIsSingleField = false

    override fun visitEntity(leaderEntity1: EntityModel): TraversalAction {
        ++visitEntityCount
        assertInDevMode(visitEntityCount == 1)
        if (visitEntityCount != 1) return TraversalAction.ABORT_SUB_TREE
        parentIsSingleField = leaderEntity1.parent?.elementType == ModelElementType.SINGLE_FIELD
        return TraversalAction.CONTINUE
    }

    override fun visitSingleField(leaderField1: SingleFieldModel): TraversalAction {
        when (getFieldType(leaderField1)) {
            FieldType.COMPOSITION -> {
                val compositionMeta = getMetaModelResolved(leaderField1.meta)?.compositionMeta
                val entityFullName = getMetaModelResolved(compositionMeta)?.fullName
                val entityDelegate = entityDelegates?.get(entityFullName)
                if (entityDelegate?.isSingleValue() == true) other.add(leaderField1)
            }
            FieldType.ASSOCIATION -> associations.add(leaderField1)
            else -> if (!isKeyField(leaderField1) || parentIsSingleField) other.add(leaderField1)
        }
        return TraversalAction.ABORT_SUB_TREE
    }

    override fun visitSetField(leaderField1: SetFieldModel): TraversalAction {
        // Nulled sets and sets marked DELETE are handled by the delegate at
        // the parent-entity level (there are no members to visit).
        if (leaderField1.isNull || getSetAux(leaderField1) == SetAux.DELETE) other.add(leaderField1)
        return TraversalAction.ABORT_SUB_TREE
    }
}