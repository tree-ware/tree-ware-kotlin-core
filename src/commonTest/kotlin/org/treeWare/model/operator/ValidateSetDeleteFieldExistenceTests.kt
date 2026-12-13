package org.treeWare.model.operator

import org.treeWare.metaModel.addressBookRootEntityFactory
import org.treeWare.model.core.EntityModel
import org.treeWare.model.decodeJsonStringIntoEntity
import org.treeWare.model.decoder.stateMachine.MultiAuxDecodingStateMachineFactory
import org.treeWare.model.operator.set.aux.SET_AUX_NAME
import org.treeWare.model.operator.set.aux.SetAuxStateMachine
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Validate the DELETE content contract for set-requests.
 *
 * An entity under an active DELETE may contain only keys, null-valued single
 * fields (field-deletion markers), and DELETE-marked composition children.
 * Valued non-key singles are rejected. Field-existence (required,
 * exists_if) is never verified under DELETE.
 */
class ValidateSetDeleteFieldExistenceTests {
    // region Missing exists_if fields

    @Test
    fun `validateSet() must not return errors if exists_if fields are not found`() {
        val modelJson = """
            |{
            |  "persons": [
            |    {
            |      "set_": "delete",
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |      "first_name": null,
            |      "last_name": null
            |    }
            |  ],
            |  "cities": [
            |    {
            |      "set_": "delete",
            |      "city": {
            |        "name": "San Francisco",
            |        "state": "CA",
            |        "country": "USA"
            |      },
            |      "info": null
            |    }
            |  ]
            |}
        """.trimMargin()
        val model = getModel(modelJson)

        val expectedErrors = emptyList<String>()
        val actualErrors = validateSet(model)
        assertEquals(expectedErrors.joinToString("\n"), actualErrors.joinToString("\n"))
    }

    @Test
    fun `validateSet() must not return errors if exists_if fields are not found in an ancestor that is not being set`() {
        val modelJson = """
            |{
            |  "persons": [
            |    {
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |      "hero_name": "Superman",
            |      "relations": [
            |        {
            |          "set_": "delete",
            |          "id": "05ade278-4b44-43da-a0cc-14463854e397",
            |          "relationship": null
            |        }
            |      ]
            |    }
            |  ]
            |}
        """.trimMargin()
        val model = getModel(modelJson)

        val expectedErrors = emptyList<String>()
        val actualErrors = validateSet(model)
        assertEquals(expectedErrors.joinToString("\n"), actualErrors.joinToString("\n"))
    }

    // endregion

    // region Conditions are met

    @Test
    fun `validateSet() must not return errors if conditionally-required fields do not exist when conditions are met`() {
        val modelJson = """
            |{
            |  "cities": [
            |    {
            |      "set_": "delete",
            |      "city": {
            |        "name": "San Francisco",
            |        "state": "CA",
            |        "country": "USA"
            |      },
            |      "info": null,
            |      "is_coastal_city": null
            |    }
            |  ]
            |}
        """.trimMargin()
        val model = getModel(modelJson)

        val expectedErrors = emptyList<String>()
        val actualErrors = validateSet(model)
        assertEquals(expectedErrors.joinToString("\n"), actualErrors.joinToString("\n"))
    }

    @Test
    fun `validateSet() must not return errors if conditionally-required fields exist when conditions are met`() {
        val modelJson = """
            |{
            |  "cities": [
            |    {
            |      "set_": "delete",
            |      "city": {
            |        "name": "San Francisco",
            |        "state": "CA",
            |        "country": "USA"
            |      },
            |      "info": null,
            |      "is_coastal_city": null,
            |      "water_body_name": null
            |    }
            |  ]
            |}
        """.trimMargin()
        val model = getModel(modelJson)

        val expectedErrors = emptyList<String>()
        val actualErrors = validateSet(model)
        assertEquals(expectedErrors.joinToString("\n"), actualErrors.joinToString("\n"))
    }

    @Test
    fun `validateSet() must not return errors if conditionally-optional fields do not exist when conditions are met`() {
        val modelJson = """
            |{
            |  "persons": [
            |    {
            |      "set_": "delete",
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |      "first_name": null,
            |      "last_name": null,
            |      "is_hero": null
            |    }
            |  ]
            |}
        """.trimMargin()
        val model = getModel(modelJson)

        val expectedErrors = emptyList<String>()
        val actualErrors = validateSet(model)
        assertEquals(expectedErrors.joinToString("\n"), actualErrors.joinToString("\n"))
    }

    @Test
    fun `validateSet() must not return errors if conditionally-optional fields exist when conditions are met`() {
        val modelJson = """
            |{
            |  "persons": [
            |    {
            |      "set_": "delete",
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |      "first_name": null,
            |      "last_name": null,
            |      "is_hero": null,
            |      "hero_name": null
            |    }
            |  ]
            |}
        """.trimMargin()
        val model = getModel(modelJson)

        val expectedErrors = emptyList<String>()
        val actualErrors = validateSet(model)
        assertEquals(expectedErrors.joinToString("\n"), actualErrors.joinToString("\n"))
    }

    @Test
    fun `validateSet() must not return errors if required fields in a conditionally-optional entity do not exist when conditions are met`() {
        val modelJson = """
            |{
            |  "persons": [
            |    {
            |      "set_": "delete",
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |      "first_name": null,
            |      "last_name": null,
            |      "is_hero": null,
            |      "hero_details": {
            |        "set_": "delete"
            |      }
            |    }
            |  ]
            |}
        """.trimMargin()
        val model = getModel(modelJson)

        val expectedErrors = emptyList<String>()
        val actualErrors = validateSet(model)
        assertEquals(expectedErrors.joinToString("\n"), actualErrors.joinToString("\n"))
    }

    @Test
    fun `validateSet() must not return errors if required fields in a conditionally-optional entity exist when conditions are met`() {
        val modelJson = """
            |{
            |  "persons": [
            |    {
            |      "set_": "delete",
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |      "first_name": null,
            |      "last_name": null,
            |      "is_hero": null,
            |      "hero_details": {
            |        "set_": "delete",
            |        "strengths": null,
            |        "weaknesses": null
            |      }
            |    }
            |  ]
            |}
        """.trimMargin()
        val model = getModel(modelJson)

        val expectedErrors = emptyList<String>()
        val actualErrors = validateSet(model)
        assertEquals(expectedErrors.joinToString("\n"), actualErrors.joinToString("\n"))
    }

    // endregion

    // region Conditions are not met

    @Test
    fun `validateSet() must not return errors if conditionally-required fields exist when conditions are not met`() {
        val modelJson = """
            |{
            |  "cities": [
            |    {
            |      "set_": "delete",
            |      "city": {
            |        "name": "Sacramento",
            |        "state": "CA",
            |        "country": "USA"
            |      },
            |      "info": null,
            |      "is_coastal_city": null,
            |      "water_body_name": null
            |    }
            |  ]
            |}
        """.trimMargin()
        val model = getModel(modelJson)

        val expectedErrors = emptyList<String>()
        val actualErrors = validateSet(model)
        assertEquals(expectedErrors.joinToString("\n"), actualErrors.joinToString("\n"))
    }

    @Test
    fun `validateSet() must not return errors if conditionally-required fields do not exist when conditions are not met`() {
        val modelJson = """
            |{
            |  "cities": [
            |    {
            |      "set_": "delete",
            |      "city": {
            |        "name": "Sacramento",
            |        "state": "CA",
            |        "country": "USA"
            |      },
            |      "info": null,
            |      "is_coastal_city": null
            |    }
            |  ]
            |}
        """.trimMargin()
        val model = getModel(modelJson)

        val expectedErrors = emptyList<String>()
        val actualErrors = validateSet(model)
        assertEquals(expectedErrors.joinToString("\n"), actualErrors.joinToString("\n"))
    }

    @Test
    fun `validateSet() must not return errors if conditionally-optional fields exist when conditions are not met`() {
        val modelJson = """
            |{
            |  "persons": [
            |    {
            |      "set_": "delete",
            |      "id": "a8aacf55-7810-4b43-afe5-4344f25435fd",
            |      "first_name": null,
            |      "last_name": null,
            |      "is_hero": null,
            |      "hero_name": null
            |    }
            |  ]
            |}
        """.trimMargin()
        val model = getModel(modelJson)

        val expectedErrors = emptyList<String>()
        val actualErrors = validateSet(model)
        assertEquals(expectedErrors.joinToString("\n"), actualErrors.joinToString("\n"))
    }

    @Test
    fun `validateSet() must not return errors if conditionally-optional fields do not exist when conditions are not met`() {
        val modelJson = """
            |{
            |  "persons": [
            |    {
            |      "set_": "delete",
            |      "id": "a8aacf55-7810-4b43-afe5-4344f25435fd",
            |      "first_name": null,
            |      "last_name": null,
            |      "is_hero": null
            |    }
            |  ]
            |}
        """.trimMargin()
        val model = getModel(modelJson)

        val expectedErrors = emptyList<String>()
        val actualErrors = validateSet(model)
        assertEquals(expectedErrors.joinToString("\n"), actualErrors.joinToString("\n"))
    }

    @Test
    fun `validateSet() must not return errors if required fields in a conditionally-optional entity exist when conditions are not met`() {
        val modelJson = """
            |{
            |  "persons": [
            |    {
            |      "set_": "delete",
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |      "first_name": null,
            |      "last_name": null,
            |      "is_hero": null,
            |      "hero_details": {
            |        "set_": "delete",
            |        "strengths": null,
            |        "weaknesses": null
            |      }
            |    }
            |  ]
            |}
        """.trimMargin()
        val model = getModel(modelJson)

        val expectedErrors = emptyList<String>()
        val actualErrors = validateSet(model)
        assertEquals(expectedErrors.joinToString("\n"), actualErrors.joinToString("\n"))
    }

    @Test
    fun `validateSet() must not return errors if required fields in a conditionally-optional entity do not exist when conditions are not met`() {
        val modelJson = """
            |{
            |  "persons": [
            |    {
            |      "set_": "delete",
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |      "first_name": null,
            |      "last_name": null,
            |      "is_hero": null,
            |      "hero_details": {
            |        "set_": "delete"
            |      }
            |    }
            |  ]
            |}
        """.trimMargin()
        val model = getModel(modelJson)

        val expectedErrors = emptyList<String>()
        val actualErrors = validateSet(model)
        assertEquals(expectedErrors.joinToString("\n"), actualErrors.joinToString("\n"))
    }

    // endregion

    // region Valued non-key singles under DELETE

    @Test
    fun `validateSet() must return errors if a delete-request contains a valued single field`() {
        val modelJson = """
            |{
            |  "persons": [
            |    {
            |      "set_": "delete",
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |      "first_name": "Clark",
            |      "last_name": null
            |    }
            |  ]
            |}
        """.trimMargin()
        val model = getModel(modelJson)

        val expectedErrors = listOf(
            "/persons/cc477201-48ec-4367-83a4-7fdbd92f8a6f/first_name: field must be null in a delete-request"
        )
        val actualErrors = validateSet(model)
        assertEquals(expectedErrors.joinToString("\n"), actualErrors.joinToString("\n"))
    }

    @Test
    fun `validateSet() must return errors if a delete-request contains a valued enumeration field`() {
        val modelJson = """
            |{
            |  "persons": [
            |    {
            |      "set_": "delete",
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |      "first_name": null,
            |      "relations": [
            |        {
            |          "set_": "delete",
            |          "id": "05ade278-4b44-43da-a0cc-14463854e397",
            |          "relationship": "colleague"
            |        }
            |      ]
            |    }
            |  ]
            |}
        """.trimMargin()
        val model = getModel(modelJson)

        val expectedErrors = listOf(
            "/persons/cc477201-48ec-4367-83a4-7fdbd92f8a6f/relations/05ade278-4b44-43da-a0cc-14463854e397/relationship: field must be null in a delete-request"
        )
        val actualErrors = validateSet(model)
        assertEquals(expectedErrors.joinToString("\n"), actualErrors.joinToString("\n"))
    }

    @Test
    fun `validateSet() must return errors if a delete-request contains a valued association field`() {
        val modelJson = """
            |{
            |  "persons": [
            |    {
            |      "set_": "delete",
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |      "group": {
            |        "groups": [
            |          {
            |            "name": "DC"
            |          }
            |        ]
            |      }
            |    }
            |  ]
            |}
        """.trimMargin()
        val model = getModel(modelJson)

        val expectedErrors = listOf(
            "/persons/cc477201-48ec-4367-83a4-7fdbd92f8a6f/group: field must be null in a delete-request"
        )
        val actualErrors = validateSet(model)
        assertEquals(expectedErrors.joinToString("\n"), actualErrors.joinToString("\n"))
    }

    @Test
    fun `validateSet() must not return errors for valued composition-key fields in a delete-request`() {
        // Composition keys are identity, never deletion markers, so their
        // valued contents are exempt from the DELETE content contract.
        val modelJson = """
            |{
            |  "cities": [
            |    {
            |      "set_": "delete",
            |      "city": {
            |        "name": "San Francisco",
            |        "state": "CA",
            |        "country": "USA"
            |      },
            |      "info": null
            |    }
            |  ]
            |}
        """.trimMargin()
        val model = getModel(modelJson)

        val expectedErrors = emptyList<String>()
        val actualErrors = validateSet(model)
        assertEquals(expectedErrors.joinToString("\n"), actualErrors.joinToString("\n"))
    }

    // endregion
}

private val auxDecodingFactory = MultiAuxDecodingStateMachineFactory(SET_AUX_NAME to { SetAuxStateMachine(it) })

private fun getModel(modelJson: String): EntityModel {
    val model = addressBookRootEntityFactory(null)
    decodeJsonStringIntoEntity(
        modelJson,
        multiAuxDecodingStateMachineFactory = auxDecodingFactory,
        entity = model
    )
    return model
}
