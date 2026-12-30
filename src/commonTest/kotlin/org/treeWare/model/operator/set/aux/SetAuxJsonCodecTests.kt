package org.treeWare.model.operator.set.aux

import org.treeWare.metaModel.addressBookRootEntityFactory
import org.treeWare.model.core.getCollectionField
import org.treeWare.model.decodeJsonStringIntoEntity
import org.treeWare.model.decoder.stateMachine.MultiAuxDecodingStateMachineFactory
import org.treeWare.model.decoder.stateMachine.StringAuxStateMachine
import org.treeWare.model.encoder.MultiAuxEncoder
import org.treeWare.model.testRoundTrip
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SetAuxJsonCodecTests {
    private val auxFactory = MultiAuxDecodingStateMachineFactory(
        SET_AUX_NAME to { SetAuxStateMachine(it) }
    )

    @Test
    fun `SetAux JSON codec round trip must be lossless`() {
        testRoundTrip(
            "org/treeWare/model/operator/set/aux/set_aux_codec_test.json",
            multiAuxEncoder = MultiAuxEncoder(SET_AUX_NAME to SetAuxEncoder()),
            multiAuxDecodingStateMachineFactory = auxFactory
        )
    }

    @Test
    fun `Set aux on an absent field must fail decoding without creating the field`() {
        val entity = addressBookRootEntityFactory(null)
        decodeJsonStringIntoEntity(
            """{"last_updated__set_":"delete"}""",
            expectedDecodeErrors = listOf("Cannot attach 'set' aux to missing field 'last_updated'"),
            multiAuxDecodingStateMachineFactory = auxFactory,
            entity = entity
        )
        assertNull(entity.getField("last_updated"))
    }

    @Test
    fun `Set aux must attach in either order including to an explicit null`() {
        for (json in listOf(
            """{"last_updated__set_":"delete","last_updated":null}""",
            """{"last_updated":"1587147731","last_updated__set_":"delete"}"""
        )) {
            val entity = addressBookRootEntityFactory(null)
            decodeJsonStringIntoEntity(json, multiAuxDecodingStateMachineFactory = auxFactory, entity = entity)
            assertEquals(SetAux.DELETE, getSetAux(entity.getField("last_updated")))
        }
    }

    @Test
    fun `Set aux must be checked against its own collection element`() {
        val entity = addressBookRootEntityFactory(null)
        decodeJsonStringIntoEntity(
            """{"persons":[
                {"id":"cc477201-48ec-4367-83a4-7fdbd92f8a6f","first_name":"A","first_name__set_":"delete"},
                {"id":"cc477201-48ec-4367-83a4-7fdbd92f8a70"},
                {"id":"cc477201-48ec-4367-83a4-7fdbd92f8a71","last_name__set_":"delete"}
            ]}""",
            expectedDecodeErrors = listOf("Cannot attach 'set' aux to missing field 'last_name'"),
            multiAuxDecodingStateMachineFactory = auxFactory,
            entity = entity
        )
        assertEquals(2, getCollectionField(entity, "persons").values.size)
    }

    @Test
    fun `Other aux types ignore absent fields by default`() {
        val entity = addressBookRootEntityFactory(null)
        decodeJsonStringIntoEntity(
            """{"last_updated__error_":"message"}""",
            multiAuxDecodingStateMachineFactory = MultiAuxDecodingStateMachineFactory(
                "error" to { StringAuxStateMachine(it) }
            ),
            entity = entity
        )
        assertNull(entity.getField("last_updated"))
    }
}