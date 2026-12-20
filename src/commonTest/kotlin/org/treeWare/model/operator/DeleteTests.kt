package org.treeWare.model.operator

import org.treeWare.metaModel.addressBookRootEntityFactory
import org.treeWare.model.copyOf
import org.treeWare.model.core.*
import org.treeWare.model.decodeJsonStringIntoEntity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

private fun decode(json: String): MutableEntityModel {
    val entity = addressBookRootEntityFactory(null)
    decodeJsonStringIntoEntity(json, entity = entity)
    return entity
}

private fun diff(old: EntityModel, new: EntityModel): Difference =
    difference(old, new, ::addressBookRootEntityFactory)

class DeleteTests {
    @Test
    fun `deleting a matching single field removes the field`() {
        val a = decode(
            """{
            |  "name": "Test Book",
            |  "last_updated": "1587147731"
            |}""".trimMargin()
        )
        val b = decode(
            """{
            |  "last_updated": "1587147731"
            |}""".trimMargin()
        )
        delete(a, b)
        assertNull(a.getField("last_updated"))
        assertTrue(getSingleString(a, "name") == "Test Book")
    }

    @Test
    fun `deleting a single field with a different value keeps the field`() {
        val a = decode(
            """{
            |  "name": "Test Book",
            |  "last_updated": "1587147731"
            |}""".trimMargin()
        )
        val before = copyOf(a)
        val b = decode(
            """{
            |  "last_updated": "9999999999"
            |}""".trimMargin()
        )
        delete(a, b)
        assertTrue(equals(a, before))
    }

    @Test
    fun `deleting with a null value detaches the field unconditionally`() {
        val a = decode(
            """{
            |  "name": "Test Book",
            |  "last_updated": "1587147731"
            |}""".trimMargin()
        )
        // Unlike subtract(), a null value is a deletion marker rather than a
        // no-op: the field is detached without value matching.
        val nullHolder = addressBookRootEntityFactory(null)
        val nullField = getOrNewMutableSingleField(nullHolder, "last_updated")
        nullField.setValue(null)
        delete(a, nullHolder)
        assertNull(a.getField("last_updated"))
        assertTrue(getSingleString(a, "name") == "Test Book")
    }

    @Test
    fun `deleting with an empty single entity detaches the field`() {
        val a = decode(
            """{
            |  "name": "Test Book",
            |  "settings": {
            |    "last_name_first": true,
            |    "encrypt_hero_name": false
            |  }
            |}""".trimMargin()
        )
        // Unlike subtract(), specifying the entity itself with an empty entity
        // detaches it (it specifies the entity, not its fields)...
        val empty = decode(
            """{
            |  "settings": {
            |  }
            |}""".trimMargin()
        )
        delete(a, empty)
        assertNull(a.getField("settings"))
        assertTrue(getSingleString(a, "name") == "Test Book")
    }

    @Test
    fun `deleting all fields of a single entity retains an empty shell`() {
        val a = decode(
            """{
            |  "name": "Test Book",
            |  "settings": {
            |    "last_name_first": true,
            |    "encrypt_hero_name": false
            |  }
            |}""".trimMargin()
        )
        // ...but removing every field through field-level deletion retains the
        // emptied shell instead of pruning it.
        val full = decode(
            """{
            |  "settings": {
            |    "last_name_first": true,
            |    "encrypt_hero_name": false
            |  }
            |}""".trimMargin()
        )
        delete(a, full)
        val settings = assertNotNull(a.getField("settings")) as SingleFieldModel
        assertTrue((settings.value as EntityModel).fields.isEmpty())
        assertTrue(getSingleString(a, "name") == "Test Book")
    }

    @Test
    fun `deleting a key-only single entity detaches the field`() {
        val a = decode(
            """{
            |  "name": "Test Book",
            |  "persons": [
            |    {
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |      "first_name": "Clark",
            |      "keyless": {
            |        "name": "k",
            |        "keyed_child": {
            |          "name": "old",
            |          "other": 1
            |        }
            |      }
            |    }
            |  ]
            |}""".trimMargin()
        )
        val keyOnly = decode(
            """{
            |  "persons": [
            |    {
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |      "keyless": {
            |        "keyed_child": {
            |          "name": "old"
            |        }
            |      }
            |    }
            |  ]
            |}""".trimMargin()
        )
        delete(a, keyOnly)
        val persons = getCollectionField(a, "persons") as SetFieldModel
        val member = persons.values.first() as EntityModel
        val keyless = getSingleEntity(member, "keyless")
        assertNull(keyless.getField("keyed_child"))
        assertTrue(getSingleString(keyless, "name") == "k")
    }

    @Test
    fun `deleting a set member with only keys removes the member`() {
        val a = decode(
            """{
            |  "name": "Test Book",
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
            |}""".trimMargin()
        )
        val keysOnly = decode(
            """{
            |  "persons": [
            |    { "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f" }
            |  ]
            |}""".trimMargin()
        )
        delete(a, keysOnly)
        val persons = getCollectionField(a, "persons") as SetFieldModel
        assertTrue(persons.values.size == 1)
        val remaining = persons.values.first() as EntityModel
        assertTrue(getSingleString(remaining, "first_name") == "Lois")
    }

    @Test
    fun `deleting a whole set member retains a key-only shell`() {
        val a = decode(
            """{
            |  "name": "Test Book",
            |  "persons": [
            |    {
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |      "first_name": "Clark",
            |      "last_name": "Kent"
            |    }
            |  ]
            |}""".trimMargin()
        )
        // Unlike subtract(), an equals-covered member is removed field by
        // field and the key-only shell is retained.
        val whole = decode(
            """{
            |  "persons": [
            |    {
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |      "first_name": "Clark",
            |      "last_name": "Kent"
            |    }
            |  ]
            |}""".trimMargin()
        )
        delete(a, whole)
        val persons = getCollectionField(a, "persons") as SetFieldModel
        assertTrue(persons.values.size == 1)
        val remaining = persons.values.first() as EntityModel
        assertEquals(setOf("id"), remaining.fields.keys)
    }

    @Test
    fun `deleting part of a set member removes only those fields`() {
        val a = decode(
            """{
            |  "name": "Test Book",
            |  "persons": [
            |    {
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |      "first_name": "Clark",
            |      "last_name": "Kent"
            |    }
            |  ]
            |}""".trimMargin()
        )
        val partial = decode(
            """{
            |  "persons": [
            |    {
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |      "first_name": "Clark"
            |    }
            |  ]
            |}""".trimMargin()
        )
        delete(a, partial)
        val persons = getCollectionField(a, "persons") as SetFieldModel
        val remaining = persons.values.first() as EntityModel
        assertNull(remaining.getField("first_name"))
        assertTrue(getSingleString(remaining, "last_name") == "Kent")
    }

    @Test
    fun `deleting an association with a matching path detaches the field`() {
        val a = decode(
            """{
            |  "name": "Test Book",
            |  "persons": [
            |    {
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |      "first_name": "Clark",
            |      "group": {
            |        "groups": [
            |          {
            |            "name": "DC"
            |          }
            |        ]
            |      }
            |    }
            |  ]
            |}""".trimMargin()
        )
        val matching = decode(
            """{
            |  "persons": [
            |    {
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
            |}""".trimMargin()
        )
        delete(a, matching)
        val persons = getCollectionField(a, "persons") as SetFieldModel
        val member = persons.values.first() as EntityModel
        assertNull(member.getField("group"))
        assertTrue(getSingleString(member, "first_name") == "Clark")
    }

    @Test
    fun `deleting a non-key field of a composition-key member keeps the key`() {
        val a = decode(
            """{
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
            |}""".trimMargin()
        )
        val partial = decode(
            """{
            |  "cities": [
            |    {
            |      "city": {
            |        "country": "United States of America",
            |        "state": "New York",
            |        "name": "New York City"
            |      },
            |      "info": "The Big Apple"
            |    }
            |  ]
            |}""".trimMargin()
        )
        delete(a, partial)
        val cities = getCollectionField(a, "cities") as SetFieldModel
        assertTrue(cities.values.size == 1)
        val remaining = cities.values.first() as EntityModel
        assertNull(remaining.getField("info"))
        assertNotNull(remaining.getField("city"))
        assertNotNull(remaining.getField("is_coastal_city"))
    }

    @Test
    fun `deleting a tree from itself yields key-only shells rather than an empty tree`() {
        val a = decode(
            """{
            |  "name": "Test Book",
            |  "settings": {
            |    "last_name_first": true,
            |    "encrypt_hero_name": false
            |  },
            |  "persons": [
            |    {
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |      "first_name": "Clark",
            |      "last_name": "Kent"
            |    }
            |  ]
            |}""".trimMargin()
        )
        val b = copyOf(a)
        delete(a, b)
        // Values are gone but shells (and keys) are retained: unlike
        // subtract(), delete() never prunes.
        val expected = decode(
            """{
            |  "settings": {
            |  },
            |  "persons": [
            |    {
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f"
            |    }
            |  ]
            |}""".trimMargin()
        )
        assertTrue(equals(a, expected))
    }

    @Test
    fun `deleting with a null set field detaches the field`() {
        val a = decode(
            """{
            |  "name": "Test Book",
            |  "settings": {
            |    "last_name_first": true
            |  },
            |  "persons": [
            |    {
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |      "first_name": "Clark"
            |    }
            |  ]
            |}""".trimMargin()
        )
        // A null set is the deletion marker for the whole field, symmetric
        // with null singles.
        val nullHolder = addressBookRootEntityFactory(null)
        val nullField = getOrNewMutableSetField(nullHolder, "persons")
        nullField.isNull = true
        delete(a, nullHolder)
        assertNull(a.getField("persons"))
        assertTrue(getSingleString(a, "name") == "Test Book")
        assertNotNull(a.getField("settings"))
    }

    @Test
    fun `deleting a set member without keys throws`() {
        val a = decode(
            """{
            |  "name": "Test Book",
            |  "persons": [
            |    {
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |      "first_name": "Clark"
            |    }
            |  ]
            |}""".trimMargin()
        )
        val keyless = decode(
            """{
            |  "persons": [
            |    {
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |      "first_name": "Clark"
            |    }
            |  ]
            |}""".trimMargin()
        )
        val persons = keyless.getField("persons") as MutableSetFieldModel
        val member = persons.values.first() as MutableEntityModel
        member.detachField(member.getField("id") as MutableFieldModel)
        assertFailsWith<IllegalArgumentException> {
            delete(a, keyless)
        }
    }

    @Test
    fun `delete of merged annotated delete model yields new for a dropped set field`() {
        // Random trees never drop whole set fields, so this hand-written
        // pair pins the null-marker round-trip explicitly.
        val old = decode(
            """{
            |  "name": "Test Book",
            |  "persons": [
            |    {
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |      "first_name": "Clark",
            |      "last_name": "Kent"
            |    }
            |  ]
            |}""".trimMargin()
        )
        val new = decode("""{ "name": "Test Book" }""")
        val forward = diff(old, new)
        val merged = addressBookRootEntityFactory(null)
        union(listOf(old, forward.createModel, forward.updateModel), merged)
        val result = copyOf(merged)
        delete(result, forward.annotateDeleteModel())
        assertTrue(equals(result, new))
        assertTrue(equals(new, result))
    }
}
