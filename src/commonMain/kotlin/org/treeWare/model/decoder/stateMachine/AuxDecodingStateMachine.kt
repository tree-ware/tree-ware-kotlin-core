package org.treeWare.model.decoder.stateMachine

interface AuxDecodingStateMachine : DecodingStateMachine {
    /** Whether field-level aux must fail decoding if its target field is absent. */
    val requiresField: Boolean get() = false

    fun newAux()
    fun getAux(): Any?
}
