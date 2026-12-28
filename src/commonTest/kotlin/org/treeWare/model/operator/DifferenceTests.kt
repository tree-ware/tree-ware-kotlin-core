package org.treeWare.model.operator

import org.treeWare.metaModel.addressBookRootEntityFactory
import org.treeWare.model.assertMatchesJson
import org.treeWare.model.assertMatchesJsonString
import org.treeWare.model.copyOf
import org.treeWare.model.core.EntityModel
import org.treeWare.model.decodeJsonStringIntoEntity
import org.treeWare.model.encoder.EncodePasswords
import org.treeWare.model.encoder.MultiAuxEncoder
import org.treeWare.model.stripForComparison
import org.treeWare.model.operator.set.InMemorySetDelegate
import org.treeWare.model.operator.set.aux.SET_AUX_NAME
import org.treeWare.model.operator.set.aux.SetAuxEncoder
import org.treeWare.model.operator.set.aux.getSetAux
import org.treeWare.util.readFile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val setAuxEncoder = MultiAuxEncoder(SET_AUX_NAME to SetAuxEncoder())

class DifferenceTests {
    // region Primitive single-fields

    @Test
    fun must_not_detect_differences_for_identical_single_fields() {
        verifyDifference(
            old = """
            |{
            |  "name": "Test Book",
            |  "last_updated": "1587147731"
            |}""".trimMargin(),
            new = """
            |{
            |  "name": "Test Book",
            |  "last_updated": "1587147731"
            |}""".trimMargin(),
            expectedCreate = null,
            expectedDelete = null,
            expectedUpdate = null,
        )
    }

    @Test
    fun must_detect_created_primitive_single_fields() {
        verifyDifference(
            old = "{}",
            new = """
            |{
            |  "name": "Test Book",
            |  "last_updated": "1587147731"
            |}""".trimMargin(),
            expectedCreate = """
            |{
            |  "name": "Test Book",
            |  "last_updated": "1587147731"
            |}""".trimMargin(),
            expectedDelete = null,
            expectedUpdate = null,
        )
    }

    @Test
    fun must_detect_created_primitive_single_fields_amongst_unchanged_fields() {
        verifyDifference(
            old = """
            |{
            |  "name": "Test Book"
            |}""".trimMargin(),
            new = """
            |{
            |  "name": "Test Book",
            |  "last_updated": "1587147731"
            |}""".trimMargin(),
            expectedCreate = """
            |{
            |  "last_updated": "1587147731"
            |}""".trimMargin(),
            expectedDelete = null,
            expectedUpdate = null,
        )
    }

    @Test
    fun must_detect_deleted_primitive_single_fields() {
        verifyDifference(
            old = """
            |{
            |  "name": "Test Book",
            |  "last_updated": "1587147731"
            |}""".trimMargin(),
            new = "{}",
            expectedCreate = null,
            expectedDelete = """
            |{
            |  "name": "Test Book",
            |  "last_updated": "1587147731"
            |}""".trimMargin(),
            expectedUpdate = null,
        )
    }

    @Test
    fun must_detect_deleted_primitive_single_fields_amongst_unchanged_fields() {
        verifyDifference(
            old = """
            |{
            |  "name": "Test Book",
            |  "last_updated": "1587147731"
            |}""".trimMargin(),
            new = """
            |{
            |  "name": "Test Book"
            |}""".trimMargin(),
            expectedCreate = null,
            expectedDelete = """
            |{
            |  "last_updated": "1587147731"
            |}""".trimMargin(),
            expectedUpdate = null,
        )
    }

    @Test
    fun must_detect_updated_primitive_single_fields() {
        verifyDifference(
            old = """
            |{
            |  "name": "Test Book",
            |  "last_updated": "1587147731"
            |}""".trimMargin(),
            new = """
            |{
            |  "name": "Test Book 1",
            |  "last_updated": "1587147733"
            |}""".trimMargin(),
            expectedCreate = null,
            expectedDelete = null,
            expectedUpdate = """
            |{
            |  "name": "Test Book 1",
            |  "last_updated": "1587147733"
            |}""".trimMargin(),
        )
    }

    @Test
    fun must_detect_updated_primitive_single_fields_amongst_unchanged_fields() {
        verifyDifference(
            old = """
            |{
            |  "name": "Test Book",
            |  "last_updated": "1587147731"
            |}""".trimMargin(),
            new = """
            |{
            |  "name": "Test Book",
            |  "last_updated": "1587147733"
            |}""".trimMargin(),
            expectedCreate = null,
            expectedDelete = null,
            expectedUpdate = """
            |{
            |  "last_updated": "1587147733"
            |}""".trimMargin(),
        )
    }

    // endregion

    // region Composition single-field

    @Test
    fun must_not_detect_differences_for_identical_composition_single_field() {
        verifyDifference(
            old = """
            |{
            |    "settings": {
            |      "last_name_first": true,
            |      "encrypt_hero_name": false
            |    }
            |}""".trimMargin(),
            new = """
            |{
            |    "settings": {
            |      "last_name_first": true,
            |      "encrypt_hero_name": false
            |    }
            |}""".trimMargin(),
            expectedCreate = null,
            expectedDelete = null,
            expectedUpdate = null,
        )
    }

    @Test
    fun must_detect_created_composition_single_field() {
        verifyDifference(
            old = """
            |{
            |}""".trimMargin(),
            new = """
            |{
            |  "settings": {
            |    "last_name_first": true,
            |    "encrypt_hero_name": false
            |  }
            |}""".trimMargin(),
            expectedCreate = """
            |{
            |  "settings": {
            |    "last_name_first": true,
            |    "encrypt_hero_name": false
            |  }
            |}""".trimMargin(),
            expectedDelete = null,
            expectedUpdate = null,
        )
    }

    @Test
    fun must_detect_created_composition_single_field_amongst_unchanged_fields() {
        verifyDifference(
            old = """
            |{
            |  "last_updated": "1587147731"
            |}""".trimMargin(),
            new = """
            |{
            |  "last_updated": "1587147731",
            |  "settings": {
            |    "last_name_first": true,
            |    "encrypt_hero_name": false
            |  }
            |}""".trimMargin(),
            expectedCreate = """
            |{
            |  "settings": {
            |    "last_name_first": true,
            |    "encrypt_hero_name": false
            |  }
            |}""".trimMargin(),
            expectedDelete = null,
            expectedUpdate = null,
        )
    }

    @Test
    fun must_detect_deleted_composition_single_field() {
        verifyDifference(
            old = """
            |{
            |  "settings": {
            |    "last_name_first": true,
            |    "encrypt_hero_name": false
            |  }
            |}""".trimMargin(),
            new = """
            |{
            |}""".trimMargin(),
            expectedCreate = null,
            // A wholesale-dropped entity is stripped to keys-only (empty for
            // keyless entities) so delete() removes it whole without aux.
            expectedDelete = """
            |{
            |  "settings": {}
            |}""".trimMargin(),
            expectedUpdate = null,
        )
    }

    @Test
    fun must_detect_deleted_composition_single_field_amongst_unchanged_fields() {
        verifyDifference(
            old = """
            |{
            |  "last_updated": "1587147731",
            |  "settings": {
            |    "last_name_first": true,
            |    "encrypt_hero_name": false
            |  }
            |}""".trimMargin(),
            new = """
            |{
            |  "last_updated": "1587147731"
            |}""".trimMargin(),
            expectedCreate = null,
            // A wholesale-dropped entity is stripped to keys-only (empty for
            // keyless entities) so delete() removes it whole without aux.
            expectedDelete = """
            |{
            |  "settings": {}
            |}""".trimMargin(),
            expectedUpdate = null,
        )
    }

    @Test
    fun must_detect_updated_composition_single_field() {
        verifyDifference(
            old = """
            |{
            |  "settings": {
            |    "last_name_first": true,
            |    "encrypt_hero_name": false
            |  }
            |}""".trimMargin(),
            new = """
            |{
            |  "settings": {
            |    "last_name_first": false,
            |    "encrypt_hero_name": true
            |  }
            |}""".trimMargin(),
            expectedCreate = null,
            expectedDelete = null,
            expectedUpdate = """
            |{
            |  "settings": {
            |    "last_name_first": false,
            |    "encrypt_hero_name": true
            |  }
            |}""".trimMargin(),
        )
    }

    @Test
    fun must_detect_updated_composition_single_field_amongst_unchanged_fields() {
        verifyDifference(
            old = """
            |{
            |  "last_updated": "1587147731",
            |  "settings": {
            |    "last_name_first": true,
            |    "encrypt_hero_name": false
            |  }
            |}""".trimMargin(),
            new = """
            |{
            |  "last_updated": "1587147731",
            |  "settings": {
            |    "last_name_first": false,
            |    "encrypt_hero_name": true
            |  }
            |}""".trimMargin(),
            expectedCreate = null,
            expectedDelete = null,
            expectedUpdate = """
            |{
            |  "settings": {
            |    "last_name_first": false,
            |    "encrypt_hero_name": true
            |  }
            |}""".trimMargin(),
        )
    }

    // endregion

    // region Composition set-field

    @Test
    fun must_not_detect_differences_for_identical_composition_set_field() {
        verifyDifference(
            old = """
            |{
            |    "persons": [
            |      {
            |        "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |        "first_name": "Clark"
            |      }
            |    ]
            |}""".trimMargin(),
            new = """
            |{
            |    "persons": [
            |      {
            |        "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |        "first_name": "Clark"
            |      }
            |    ]
            |}""".trimMargin(),
            expectedCreate = null,
            expectedDelete = null,
            expectedUpdate = null,
        )
    }

    @Test
    fun must_detect_created_composition_set_field() {
        verifyDifference(
            old = """
            |{
            |}""".trimMargin(),
            new = """
            |{
            |  "persons": [
            |    {
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |      "first_name": "Clark"
            |    }
            |  ]
            |}""".trimMargin(),
            expectedCreate = """
            |{
            |  "persons": [
            |    {
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |      "first_name": "Clark"
            |    }
            |  ]
            |}""".trimMargin(),
            expectedDelete = null,
            expectedUpdate = null,
        )
    }

    @Test
    fun must_detect_created_composition_set_field_entity() {
        verifyDifference(
            old = """
            |{
            |  "persons": [
            |  ]
            |}""".trimMargin(),
            new = """
            |{
            |  "persons": [
            |    {
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |      "first_name": "Clark"
            |    }
            |  ]
            |}""".trimMargin(),
            expectedCreate = """
            |{
            |  "persons": [
            |    {
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |      "first_name": "Clark"
            |    }
            |  ]
            |}""".trimMargin(),
            expectedDelete = null,
            expectedUpdate = null,
        )
    }

    @Test
    fun must_detect_created_empty_composition_set_field() {
        verifyDifference(
            old = """
            |{
            |}""".trimMargin(),
            new = """
            |{
            |  "persons": []
            |}""".trimMargin(),
            expectedCreate = """
            |{
            |  "persons": []
            |}""".trimMargin(),
            expectedDelete = null,
            expectedUpdate = null,
        )
    }

    @Test
    fun must_detect_created_composition_set_field_entity_amongst_unchanged_entities() {
        verifyDifference(
            old = """
            |{
            |  "persons": [
            |    {
            |      "id": "a8aacf55-7810-4b43-afe5-4344f25435fd",
            |      "first_name": "Lois"
            |    }
            |  ]
            |}""".trimMargin(),
            new = """
            |{
            |  "persons": [
            |    {
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |      "first_name": "Clark"
            |    },
            |    {
            |      "id": "a8aacf55-7810-4b43-afe5-4344f25435fd",
            |      "first_name": "Lois"
            |    }
            |  ]
            |}""".trimMargin(),
            expectedCreate = """
            |{
            |  "persons": [
            |    {
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |      "first_name": "Clark"
            |    }
            |  ]
            |}""".trimMargin(),
            expectedDelete = null,
            expectedUpdate = null,
        )
    }

    @Test
    fun must_detect_deleted_composition_set_field() {
        verifyDifference(
            old = """
            |{
            |  "persons": [
            |    {
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |      "first_name": "Clark"
            |    }
            |  ]
            |}""".trimMargin(),
            new = """
            |{
            |}""".trimMargin(),
            expectedCreate = null,
            // A dropped set field is a null deletion marker rather than a
            // wholesale copy.
            expectedDelete = """
            |{
            |  "persons": null
            |}""".trimMargin(),
            expectedUpdate = null,
        )
    }

    @Test
    fun must_detect_deleted_composition_set_field_entity() {
        verifyDifference(
            old = """
            |{
            |  "persons": [
            |    {
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |      "first_name": "Clark"
            |    }
            |  ]
            |}""".trimMargin(),
            new = """
            |{
            |  "persons": [
            |  ]
            |}""".trimMargin(),
            expectedCreate = null,
            // A wholesale-dropped member is stripped to keys-only so
            // delete() removes it whole without aux.
            expectedDelete = """
            |{
            |  "persons": [
            |    {
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f"
            |    }
            |  ]
            |}""".trimMargin(),
            expectedUpdate = null,
        )
    }

    @Test
    fun must_detect_deleted_empty_composition_set_field() {
        verifyDifference(
            old = """
            |{
            |  "persons": []
            |}""".trimMargin(),
            new = """
            |{
            |}""".trimMargin(),
            expectedCreate = null,
            // A dropped set field is a null deletion marker even when the
            // dropped set is empty.
            expectedDelete = """
            |{
            |  "persons": null
            |}""".trimMargin(),
            expectedUpdate = null,
        )
    }

    @Test
    fun must_detect_deleted_composition_set_field_entity_amongst_unchanged_entities() {
        verifyDifference(
            old = """
            |{
            |  "persons": [
            |    {
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |      "first_name": "Clark"
            |    },
            |    {
            |      "id": "a8aacf55-7810-4b43-afe5-4344f25435fd",
            |      "first_name": "Lois"
            |    }
            |  ]
            |}""".trimMargin(),
            new = """
            |{
            |  "persons": [
            |    {
            |      "id": "a8aacf55-7810-4b43-afe5-4344f25435fd",
            |      "first_name": "Lois"
            |    }
            |  ]
            |}""".trimMargin(),
            expectedCreate = null,
            // A wholesale-dropped member is stripped to keys-only so
            // delete() removes it whole without aux.
            expectedDelete = """
            |{
            |  "persons": [
            |    {
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f"
            |    }
            |  ]
            |}""".trimMargin(),
            expectedUpdate = null,
        )
    }

    @Test
    fun must_detect_updated_composition_set_field_entity() {
        verifyDifference(
            old = """
            |{
            |  "persons": [
            |    {
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |      "first_name": "Clark"
            |    }
            |  ]
            |}""".trimMargin(),
            new = """
            |{
            |  "persons": [
            |    {
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |      "first_name": "Clarke"
            |    }
            |  ]
            |}""".trimMargin(),
            expectedCreate = null,
            expectedDelete = null,
            expectedUpdate = """
            |{
            |  "persons": [
            |    {
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |      "first_name": "Clarke"
            |    }
            |  ]
            |}""".trimMargin(),
        )
    }

    @Test
    fun must_detect_updated_composition_set_field_entity_amongst_unchanged_entities() {
        verifyDifference(
            old = """
            |{
            |  "persons": [
            |    {
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |      "first_name": "Clark"
            |    },
            |    {
            |      "id": "a8aacf55-7810-4b43-afe5-4344f25435fd",
            |      "first_name": "Lois"
            |    }
            |  ]
            |}""".trimMargin(),
            new = """
            |{
            |  "persons": [
            |    {
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |      "first_name": "Clarke"
            |    },
            |    {
            |      "id": "a8aacf55-7810-4b43-afe5-4344f25435fd",
            |      "first_name": "Lois"
            |    }
            |  ]
            |}""".trimMargin(),
            expectedCreate = null,
            expectedDelete = null,
            expectedUpdate = """
            |{
            |  "persons": [
            |    {
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |      "first_name": "Clarke"
            |    }
            |  ]
            |}""".trimMargin(),
        )
    }

    // endregion

    // region Composite-key composition

    @Test
    fun must_not_detect_differences_for_identical_composite_key_composition() {
        verifyDifference(
            old = """
            |{
            |    "cities": [
            |      {
            |        "city": {
            |          "name": "Test City B",
            |          "state": "Test State B",
            |          "country": "Test Country B"
            |        }
            |      }
            |    ]
            |}""".trimMargin(),
            new = """
            |{
            |    "cities": [
            |      {
            |        "city": {
            |          "name": "Test City B",
            |          "state": "Test State B",
            |          "country": "Test Country B"
            |        }
            |      }
            |    ]
            |}""".trimMargin(),
            expectedCreate = null,
            expectedDelete = null,
            expectedUpdate = null,
        )
    }

    @Test
    fun must_detect_created_composite_key_composition() {
        verifyDifference(
            old = """
            |{
            |  "cities": [
            |  ]
            |}""".trimMargin(),
            new = """
            |{
            |  "cities": [
            |    {
            |      "city": {
            |        "name": "Test City B",
            |        "state": "Test State B",
            |        "country": "Test Country B"
            |      }
            |    }
            |  ]
            |}""".trimMargin(),
            expectedCreate = """
            |{
            |  "cities": [
            |    {
            |      "city": {
            |        "name": "Test City B",
            |        "state": "Test State B",
            |        "country": "Test Country B"
            |      }
            |    }
            |  ]
            |}""".trimMargin(),
            expectedDelete = null,
            expectedUpdate = null,
        )
    }

    @Test
    fun must_detect_deleted_composite_key_composition() {
        verifyDifference(
            old = """
            |{
            |  "cities": [
            |    {
            |      "city": {
            |        "name": "Test City B",
            |        "state": "Test State B",
            |        "country": "Test Country B"
            |      }
            |    }
            |  ]
            |}""".trimMargin(),
            new = """
            |{
            |  "cities": [
            |  ]
            |}""".trimMargin(),
            expectedCreate = null,
            expectedDelete = """
            |{
            |  "cities": [
            |    {
            |      "city": {
            |        "name": "Test City B",
            |        "state": "Test State B",
            |        "country": "Test Country B"
            |      }
            |    }
            |  ]
            |}""".trimMargin(),
            expectedUpdate = null,
        )
    }

    // endregion

    // region Association single-field

    @Test
    fun must_not_detect_differences_for_identical_association_single_field() {
        verifyDifference(
            old = """
            |{
            |    "persons": [
            |      {
            |        "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |        "group": {
            |          "groups": [
            |            {
            |              "name": "Group 1",
            |              "sub_groups": [
            |                {
            |                  "name": "Group 1 sub 1"
            |                }
            |              ]
            |            }
            |          ]
            |        }
            |      }
            |    ]
            |}""".trimMargin(),
            new = """
            |{
            |    "persons": [
            |      {
            |        "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |        "group": {
            |          "groups": [
            |            {
            |              "name": "Group 1",
            |              "sub_groups": [
            |                {
            |                  "name": "Group 1 sub 1"
            |                }
            |              ]
            |            }
            |          ]
            |        }
            |      }
            |    ]
            |}""".trimMargin(),
            expectedCreate = null,
            expectedDelete = null,
            expectedUpdate = null,
        )
    }

    @Test
    fun must_detect_created_association_single_field() {
        verifyDifference(
            old = """
            |{
            |}""".trimMargin(),
            new = """
            |{
            |  "persons": [
            |    {
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |      "group": {
            |        "groups": [
            |          {
            |            "name": "Group 1",
            |            "sub_groups": [
            |              {
            |                "name": "Group 1 sub 1"
            |              }
            |            ]
            |          }
            |        ]
            |      }
            |    }
            |  ]
            |}""".trimMargin(),
            expectedCreate = """
            |{
            |  "persons": [
            |    {
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |      "group": {
            |        "groups": [
            |          {
            |            "name": "Group 1",
            |            "sub_groups": [
            |              {
            |                "name": "Group 1 sub 1"
            |              }
            |            ]
            |          }
            |        ]
            |      }
            |    }
            |  ]
            |}""".trimMargin(),
            expectedDelete = null,
            expectedUpdate = null,
        )
    }

    @Test
    fun must_detect_deleted_association_single_field() {
        verifyDifference(
            old = """
            |{
            |  "persons": [
            |    {
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |      "group": {
            |        "groups": [
            |          {
            |            "name": "Group 1",
            |            "sub_groups": [
            |              {
            |                "name": "Group 1 sub 1"
            |              }
            |            ]
            |          }
            |        ]
            |      }
            |    }
            |  ]
            |}""".trimMargin(),
            new = """
            |{
            |}""".trimMargin(),
            expectedCreate = null,
            // A dropped set field is a null deletion marker rather than a
            // wholesale copy.
            expectedDelete = """
            |{
            |  "persons": null
            |}""".trimMargin(),
            expectedUpdate = null,
        )
    }

    @Test
    fun must_detect_updated_association_single_field() {
        verifyDifference(
            old = """
            |{
            |  "persons": [
            |    {
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |      "group": {
            |        "groups": [
            |          {
            |            "name": "Group 1",
            |            "sub_groups": [
            |              {
            |                "name": "Group 1 sub 1"
            |              }
            |            ]
            |          }
            |        ]
            |      }
            |    }
            |  ]
            |}""".trimMargin(),
            new = """
            |{
            |  "persons": [
            |    {
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |      "group": {
            |        "groups": [
            |          {
            |            "name": "Group 2",
            |            "sub_groups": [
            |              {
            |                "name": "Group 2 sub 2"
            |              }
            |            ]
            |          }
            |        ]
            |      }
            |    }
            |  ]
            |}""".trimMargin(),
            expectedCreate = null,
            expectedDelete = null,
            expectedUpdate = """
            |{
            |  "persons": [
            |    {
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |      "group": {
            |        "groups": [
            |          {
            |            "name": "Group 2",
            |            "sub_groups": [
            |              {
            |                "name": "Group 2 sub 2"
            |              }
            |            ]
            |          }
            |        ]
            |      }
            |    }
            |  ]
            |}""".trimMargin(),
        )
    }

    // endregion

    // region Full models

    @Test
    fun must_return_difference_of_its_inputs() {
        val one = readFile("model/operator/difference/mini_test_book_1.json")
        val two = readFile("model/operator/difference/mini_test_book_2.json")
        // Ensure inputs are all different so that the test is not trivial.
        assertNotEquals(one, two)

        verifyDifference(
            old = one,
            new = two,
            expectedCreate = readFile("model/operator/difference/mini_test_book_difference_create_1_2.json"),
            expectedDelete = null,
            expectedUpdate = readFile("model/operator/difference/mini_test_book_difference_update_1_2.json"),
        )
    }

    @Test
    fun union_of_old_with_create_and_update_models_must_result_in_the_new_model() {
        val jsonInput1 = readFile("model/operator/difference/mini_test_book_1.json")
        val jsonInput2 = readFile("model/operator/difference/mini_test_book_2.json")
        val expectedMergeTestResult = "model/operator/difference/mini_test_book_2_reordered.json"

        val input1 = addressBookRootEntityFactory(null)
        decodeJsonStringIntoEntity(jsonInput1, entity = input1)
        val input2 = addressBookRootEntityFactory(null)
        decodeJsonStringIntoEntity(jsonInput2, entity = input2)
        val output = difference(input1, input2, ::addressBookRootEntityFactory)
        val createOutput = output.createModel
        val updateOutput = output.updateModel

        assertFalse(createOutput.isEmpty())
        assertFalse(updateOutput.isEmpty())

        val mergeCreateOutput = addressBookRootEntityFactory(null)
        val mergeUpdateOutput = addressBookRootEntityFactory(null)
        union(listOf(input1, createOutput), mergeCreateOutput)
        union(listOf(mergeCreateOutput, updateOutput), mergeUpdateOutput)
        assertMatchesJson(
            mergeUpdateOutput, expectedMergeTestResult, EncodePasswords.ALL, MultiAuxEncoder()
        )
    }

    @Test
    fun switching_difference_operator_inputs_must_produce_flipped_add_and_delete_outputs() {
        // Ensure inputs are all different so that the test is not trivial.
        val jsonInput1 = readFile("model/operator/difference/mini_test_book_1.json")
        val jsonInput2 = readFile("model/operator/difference/mini_test_book_2.json")
        val expectedCreateTestOutput = "model/operator/difference/mini_test_book_difference_create_1_2.json"
        assertNotEquals(jsonInput1, jsonInput2)


        val input1 = addressBookRootEntityFactory(null)
        decodeJsonStringIntoEntity(jsonInput1, entity = input1)
        val input2 = addressBookRootEntityFactory(null)
        decodeJsonStringIntoEntity(jsonInput2, entity = input2)
        val output = difference(input2, input1, ::addressBookRootEntityFactory)
        val createOutput = output.createModel
        val deleteOutput = output.deleteModel

        assertFalse(deleteOutput.isEmpty())
        // The flipped delete model is compared by key paths and valued
        // singles: wholesale entities are stripped to keys-only and dropped
        // sets are null markers, while the create golden holds full copies.
        val expectedCreateModel = addressBookRootEntityFactory(null)
        decodeJsonStringIntoEntity(readFile(expectedCreateTestOutput), entity = expectedCreateModel)
        stripForComparison(expectedCreateModel)
        val strippedDelete = copyOf(deleteOutput)
        stripForComparison(strippedDelete)
        assertTrue(equals(strippedDelete, expectedCreateModel))
        assertTrue(equals(expectedCreateModel, strippedDelete))

        assertTrue(createOutput.isEmpty())
    }

    @Test
    fun identical_inputs_must_return_all_null_outputs() {
        val one = readFile("model/operator/difference/mini_test_book_1.json")
        verifyDifference(
            old = one,
            new = one,
            expectedCreate = null,
            expectedDelete = null,
            expectedUpdate = null,
        )
    }

    @Test
    fun must_produce_three_correct_non_null_models() {
        val old = readFile("model/operator/difference/mini_test_book_2.json")
        val new = readFile("model/operator/difference/mini_test_book_3.json")
        // Ensure inputs are all different so that the test is not trivial.
        assertNotEquals(old, new)

        verifyDifference(
            old = old,
            new = new,
            expectedCreate = readFile("model/operator/difference/mini_test_book_difference_create_2_3.json"),
            expectedDelete = readFile("model/operator/difference/mini_test_book_difference_delete_2_3.json"),
            expectedUpdate = readFile("model/operator/difference/mini_test_book_difference_update_2_3.json"),
        )
    }

    // endregion

    // region toSetRequest and annotateDeleteModel

    @Test
    fun `toSetRequest must keep childless wholesale-deleted members keys-only`() {
        val oldModel = addressBookRootEntityFactory(null)
        decodeJsonStringIntoEntity(
            """{
            |  "name": "Test Book",
            |  "persons": [
            |    {
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |      "first_name": "Clark",
            |      "last_name": "Kent"
            |    },
            |    {
            |      "id": "a8aacf55-7810-4b43-afe5-4344f25435fd",
            |      "first_name": "Lois",
            |      "last_name": "Lane"
            |    }
            |  ]
            |}""".trimMargin(),
            entity = oldModel
        )
        val newModel = addressBookRootEntityFactory(null)
        decodeJsonStringIntoEntity(
            """{
            |  "name": "Test Book",
            |  "persons": [
            |    {
            |      "id": "a8aacf55-7810-4b43-afe5-4344f25435fd",
            |      "first_name": "Lois",
            |      "last_name": "Lane"
            |    }
            |  ]
            |}""".trimMargin(),
            entity = newModel
        )

        val request = difference(oldModel, newModel, ::addressBookRootEntityFactory).toSetRequest()
        // Childless members need no expansion: keys-only names the member
        // itself for whole removal (same-row singles never block).
        val expectedJson = """
            {
              "persons": [
                {
                  "set_": "delete",
                  "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f"
                }
              ]
            }
        """.trimIndent()
        assertMatchesJsonString(request, expectedJson, EncodePasswords.NONE, setAuxEncoder)
        assertTrue(validateSet(request).isEmpty())
        // The keys-only request round-trips through set(): the member is
        // removed whole and Lois is retained.
        val result = copyOf(oldModel)
        val setResponse = set(request, InMemorySetDelegate(result), null)
        assertTrue(setResponse.isOk(), "set() failed: $setResponse")
        assertTrue(equals(newModel, result))
    }

    @Test
    fun `toSetRequest must expand wholesale-deleted subtrees into explicit deletes`() {
        val oldModel = addressBookRootEntityFactory(null)
        decodeJsonStringIntoEntity(
            """{
            |  "name": "Test Book",
            |  "groups": [
            |    {
            |      "name": "DC",
            |      "sub_groups": [
            |        {
            |          "name": "Superman"
            |        }
            |      ]
            |    }
            |  ]
            |}""".trimMargin(),
            entity = oldModel
        )
        val newModel = addressBookRootEntityFactory(null)
        // The new tree retains the groups set (now empty): dropping the set
        // itself would be a null deletion marker, but here the DC member is
        // wholesale-deleted and must be expanded into an explicit subtree
        // delete instead.
        decodeJsonStringIntoEntity(
            """{
            |  "name": "Test Book",
            |  "groups": []
            |}""".trimMargin(),
            entity = newModel
        )

        val request = difference(oldModel, newModel, ::addressBookRootEntityFactory).toSetRequest()
        // Explicit: the sub-group is listed for deletion, so set() can empty
        // the subtree and remove the group whole. Unmarked singles need no
        // markers: they die with the whole-removed entity.
        val expectedJson = """
            {
              "groups": [
                {
                  "set_": "delete",
                  "name": "DC",
                  "sub_groups": [
                    {
                      "set_": "delete",
                      "name": "Superman"
                    }
                  ]
                }
              ]
            }
        """.trimIndent()
        assertMatchesJsonString(request, expectedJson, EncodePasswords.NONE, setAuxEncoder)
        assertTrue(validateSet(request).isEmpty())
        // The explicit request round-trips through set(): the whole subtree
        // is removed.
        val result = copyOf(oldModel)
        val setResponse = set(request, InMemorySetDelegate(result), null)
        assertTrue(setResponse.isOk(), "set() failed: $setResponse")
        assertTrue(equals(newModel, result))
    }

    @Test
    fun `toSetRequest must leave partial ancestors unmarked so retained siblings survive`() {
        val oldModel = addressBookRootEntityFactory(null)
        decodeJsonStringIntoEntity(
            """{
            |  "name": "Test Book",
            |  "groups": [
            |    {
            |      "name": "A",
            |      "sub_groups": [
            |        { "name": "B" },
            |        { "name": "C" }
            |      ]
            |    }
            |  ]
            |}""".trimMargin(),
            entity = oldModel
        )
        val newModel = addressBookRootEntityFactory(null)
        decodeJsonStringIntoEntity(
            """{
            |  "name": "Test Book",
            |  "groups": [
            |    {
            |      "name": "A",
            |      "sub_groups": [
            |        { "name": "B" }
            |      ]
            |    }
            |  ]
            |}""".trimMargin(),
            entity = newModel
        )

        // Only C is deleted: A survives, so A must stay unmarked (a DELETE
        // aux would make strict set() mistake it for a whole-subtree delete
        // and fail on the retained B).
        val request = difference(oldModel, newModel, ::addressBookRootEntityFactory).toSetRequest()
        val expectedJson = """
            {
              "groups": [
                {
                  "name": "A",
                  "sub_groups": [
                    {
                      "set_": "delete",
                      "name": "C"
                    }
                  ]
                }
              ]
            }
        """.trimIndent()
        assertMatchesJsonString(request, expectedJson, EncodePasswords.NONE, setAuxEncoder)
        assertTrue(validateSet(request).isEmpty())
        val result = copyOf(oldModel)
        val setResponse = set(request, InMemorySetDelegate(result), null)
        assertTrue(setResponse.isOk(), "set() failed: $setResponse")
        assertTrue(equals(newModel, result))
    }

    @Test
    fun `toSetRequest must emit null for a dropped set field`() {
        val oldModel = addressBookRootEntityFactory(null)
        decodeJsonStringIntoEntity(
            """{
            |  "name": "Test Book",
            |  "persons": [
            |    {
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |      "first_name": "Clark",
            |      "last_name": "Kent"
            |    }
            |  ]
            |}""".trimMargin(),
            entity = oldModel
        )
        val newModel = addressBookRootEntityFactory(null)
        decodeJsonStringIntoEntity("""{ "name": "Test Book" }""", entity = newModel)

        val request = difference(oldModel, newModel, ::addressBookRootEntityFactory).toSetRequest()
        // The surviving root is merged, not whole-removed: UPDATE aux detaches
        // the DELETE-marked set while the root shell is retained. DELETE aux
        // is reserved for whole-subtree removals.
        val expectedJson = """
            {
              "set_": "update",
              "persons__set_": "delete",
              "persons": null
            }
        """.trimIndent()
        assertMatchesJsonString(request, expectedJson, EncodePasswords.NONE, setAuxEncoder)
        // The marked request validates and detaches the whole field.
        assertTrue(validateSet(request).isEmpty())
        val result = copyOf(oldModel)
        val setResponse = set(request, InMemorySetDelegate(result), null)
        assertTrue(setResponse.isOk(), "set() failed: $setResponse")
        assertTrue(equals(newModel, result))
    }

    @Test
    fun `annotateDeleteModel must mark DELETE and null valued singles`() {
        val oldModel = addressBookRootEntityFactory(null)
        decodeJsonStringIntoEntity(
            """{
            |  "name": "Test Book",
            |  "last_updated": "1587147731"
            |}""".trimMargin(),
            entity = oldModel
        )
        val newModel = addressBookRootEntityFactory(null)
        decodeJsonStringIntoEntity("""{ "name": "Test Book" }""", entity = newModel)

        val annotated = difference(oldModel, newModel, ::addressBookRootEntityFactory).annotateDeleteModel()
        val expectedJson = """
            {
              "set_": "delete",
              "last_updated": null
            }
        """.trimIndent()
        assertMatchesJsonString(annotated, expectedJson, EncodePasswords.NONE, setAuxEncoder)
        // NOTE: the annotated model is delete()'s input shape (delete()
        // ignores aux), not a valid set-request: bare nulls under DELETE
        // must carry field-level DELETE aux to validate.
    }

    @Test
    fun `toSetRequest output passes validateSet`() {
        // Wholesale deletes are expanded into explicit subtree DELETEs
        // (childless members stay keys-only).
        verifyToSetRequestValidates(
            old = """
            |{
            |  "name": "Test Book",
            |  "persons": [
            |    {
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |      "first_name": "Clark",
            |      "last_name": "Kent"
            |    }
            |  ]
            |}""".trimMargin(),
            new = """
            |{
            |  "name": "Test Book"
            |}""".trimMargin()
        )
        // Wholesale-deleted keyless singles validate as empty DELETEs.
        verifyToSetRequestValidates(
            old = """
            |{
            |  "name": "Test Book",
            |  "settings": {
            |    "last_name_first": true,
            |    "encrypt_hero_name": false
            |  }
            |}""".trimMargin(),
            new = """
            |{
            |  "name": "Test Book"
            |}""".trimMargin()
        )
        // Partial deletes validate as UPDATEs with field-level DELETE aux.
        // The updated condition field is included so exists_if clauses can
        // be evaluated.
        verifyToSetRequestValidates(
            old = """
            |{
            |  "name": "Test Book",
            |  "cities": [
            |    {
            |      "city": {
            |        "country": "United States of America",
            |        "state": "New York",
            |        "name": "New York City"
            |      },
            |      "info": "The Big Apple",
            |      "is_coastal_city": false
            |    }
            |  ]
            |}""".trimMargin(),
            new = """
            |{
            |  "name": "Test Book",
            |  "cities": [
            |    {
            |      "city": {
            |        "country": "United States of America",
            |        "state": "New York",
            |        "name": "New York City"
            |      },
            |      "is_coastal_city": true
            |    }
            |  ]
            |}""".trimMargin()
        )
        // Partial deletes of plain fields validate once the (changed)
        // condition field they depend on is present.
        verifyToSetRequestValidates(
            old = """
            |{
            |  "name": "Test Book",
            |  "persons": [
            |    {
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |      "first_name": "Clark",
            |      "last_name": "Kent",
            |      "is_hero": false
            |    }
            |  ]
            |}""".trimMargin(),
            new = """
            |{
            |  "name": "Test Book",
            |  "persons": [
            |    {
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |      "last_name": "Kent",
            |      "is_hero": true
            |    }
            |  ]
            |}""".trimMargin()
        )
        // Entities without exists_if fields validate with sparse updates.
        verifyToSetRequestValidates(
            old = """
            |{
            |  "name": "Test Book",
            |  "groups": [
            |    {
            |      "name": "DC",
            |      "info": "Superheroes"
            |    }
            |  ]
            |}""".trimMargin(),
            new = """
            |{
            |  "name": "Test Book",
            |  "groups": [
            |    {
            |      "name": "DC"
            |    }
            |  ]
            |}""".trimMargin()
        )
        // Plain primitive updates validate.
        verifyToSetRequestValidates(
            old = """
            |{
            |  "name": "Test Book",
            |  "last_updated": "1587147731"
            |}""".trimMargin(),
            new = """
            |{
            |  "name": "Test Book",
            |  "last_updated": "1587147733"
            |}""".trimMargin()
        )
    }

    @Test
    fun `annotateDeleteModel of an empty delete model is empty and carries no aux`() {
        val oldModel = addressBookRootEntityFactory(null)
        decodeJsonStringIntoEntity("""{ "name": "Test Book" }""", entity = oldModel)
        val newModel = addressBookRootEntityFactory(null)
        decodeJsonStringIntoEntity(
            """{
            |  "name": "Test Book",
            |  "last_updated": "1587147731"
            |}""".trimMargin(),
            entity = newModel
        )

        val diff = difference(oldModel, newModel, ::addressBookRootEntityFactory)
        assertTrue(diff.deleteModel.isEmpty())
        val annotated = diff.annotateDeleteModel()
        assertTrue(annotated.isEmpty())
        assertNull(getSetAux(annotated))
    }

    // endregion
}

private fun verifyToSetRequestValidates(old: String, new: String) {
    val oldModel = addressBookRootEntityFactory(null)
    decodeJsonStringIntoEntity(old, entity = oldModel)
    val newModel = addressBookRootEntityFactory(null)
    decodeJsonStringIntoEntity(new, entity = newModel)
    val request = difference(oldModel, newModel, ::addressBookRootEntityFactory).toSetRequest()
    val errors = validateSet(request)
    assertTrue(errors.isEmpty(), "validateSet errors for $old -> $new: $errors")
}

private fun verifyDifference(
    old: String,
    new: String,
    expectedCreate: String?,
    expectedDelete: String?,
    expectedUpdate: String?
) {
    val oldModel = addressBookRootEntityFactory(null)
    decodeJsonStringIntoEntity(old, entity = oldModel)
    val newModel = addressBookRootEntityFactory(null)
    decodeJsonStringIntoEntity(new, entity = newModel)

    val difference = difference(oldModel, newModel, ::addressBookRootEntityFactory)

    verifyDifferenceModel("create", expectedCreate, difference.createModel)
    verifyDifferenceModel("delete", expectedDelete, difference.deleteModel)
    verifyDifferenceModel("update", expectedUpdate, difference.updateModel)
}

private fun verifyDifferenceModel(differenceType: String, expected: String?, actual: EntityModel) {
    if (expected == null) {
        if (!actual.isEmpty()) {
            println("Expected $differenceType model to be empty, but was:")
            logModel("", actual)
            assertTrue(actual.isEmpty())
        }
    } else assertMatchesJsonString(actual, expected, EncodePasswords.ALL)
}
