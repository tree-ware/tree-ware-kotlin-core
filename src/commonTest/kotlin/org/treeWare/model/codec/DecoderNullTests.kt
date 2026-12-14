package org.treeWare.model.codec

import org.treeWare.metaModel.addressBookRootEntityFactory
import org.treeWare.model.assertMatchesJsonString
import org.treeWare.model.core.MutableSetFieldModel
import org.treeWare.model.decodeJsonStringIntoEntity
import org.treeWare.model.encoder.EncodePasswords
import org.treeWare.model.testRoundTrip
import kotlin.test.Test
import kotlin.test.assertTrue

class DecoderNullTests {

    @Test
    fun `Decoding must fail for null objects`() {
        val modelJson = """
            |{
            |  "settings": null
            |}
        """.trimMargin()
        val expectedDecodeErrors = listOf("Entities must not be null; use empty object {} instead")
        val model = addressBookRootEntityFactory(null)
        decodeJsonStringIntoEntity(modelJson, expectedDecodeErrors = expectedDecodeErrors, entity = model)
    }

    @Test
    fun `Decoding must fail for null composition-keys`() {
        val modelJson = """
            |{
            |  "cities": [
            |    {
            |      "city": null
            |    }
            |  ]
            |}
        """.trimMargin()
        val expectedDecodeErrors = listOf("Entities must not be null; use empty object {} instead")
        val model = addressBookRootEntityFactory(null)
        decodeJsonStringIntoEntity(modelJson, expectedDecodeErrors = expectedDecodeErrors, entity = model)
    }

    @Test
    fun `Decoding must succeed for null composition-lists`() {
        // A null set is the deletion marker for the whole field (detach it),
        // symmetric with null single values.
        val modelJson = """
            |{
            |  "persons": null
            |}
        """.trimMargin()
        val model = addressBookRootEntityFactory(null)
        decodeJsonStringIntoEntity(modelJson, entity = model)
        val persons = model.getField("persons") as MutableSetFieldModel
        assertTrue(persons.isNull)
        assertTrue(persons.values.isEmpty())
        assertMatchesJsonString(model, modelJson, EncodePasswords.NONE)
    }

    @Test
    fun `Decoding must succeed for null single fields`() {
        val model = addressBookRootEntityFactory(null)
        testRoundTrip("model/address_book_null_fields.json", entity = model)
    }
}