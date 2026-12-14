package org.treeWare.model.decoder.stateMachine

import org.treeWare.model.core.MutableFieldModel
import org.treeWare.model.core.MutableSetFieldModel
import org.treeWare.util.assertInDevMode

class CollectionFieldModelStateMachine(
    private val collectionFieldModel: MutableFieldModel,
    private val listElementStateMachine: DecodingStateMachine,
    private val stack: DecodingStack,
    private val errors: MutableList<String>
) : ValueDecodingStateMachine, AbstractDecodingStateMachine(true) {
    override fun setAux(auxName: String, aux: Any?) {
        if (aux == null) return
        collectionFieldModel.setAux(auxName, aux)
    }

    override fun decodeObjectStart(): Boolean {
        // This method should never get called
        assertInDevMode(false)
        return false
    }

    override fun decodeObjectEnd(): Boolean {
        // This method should never get called
        assertInDevMode(false)
        return false
    }

    override fun decodeListStart(): Boolean {
        stack.addFirst(listElementStateMachine)
        return true
    }

    override fun decodeListEnd(): Boolean {
        // Remove self from stack
        stack.removeFirst()
        return true
    }

    override fun decodeNullValue(): Boolean {
        // A null list is the deletion marker for a set field (detach the
        // whole field), symmetric with null single values.
        (collectionFieldModel as? MutableSetFieldModel)?.isNull = true
        // Remove self from stack
        stack.removeFirst()
        return true
    }
}