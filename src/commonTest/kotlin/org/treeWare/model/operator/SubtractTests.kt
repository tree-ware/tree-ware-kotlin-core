package org.treeWare.model.operator

import org.treeWare.metaModel.addressBookRootEntityFactory
import org.treeWare.model.copyOf
import org.treeWare.model.core.*
import org.treeWare.model.decodeJsonStringIntoEntity
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

private fun decode(json: String): MutableEntityModel {
    val entity = addressBookRootEntityFactory(null)
    decodeJsonStringIntoEntity(json, entity = entity)
    return entity
}

class SubtractTests {
    @Test
    fun `subtracting a single field with a different value keeps the field`() {
        val a = decode(
            """{
            |  "name": "Test Book",
            |  "last_updated": "1587147731"
            |}""".trimMargin()
        )
        val b = decode(
            """{
            |  "last_updated": "9999999999"
            |}""".trimMargin()
        )
        subtract(a, b)
        // The value in `a` does not match the value in `b`, so the field stays.
        val field = assertNotNull(a.getField("last_updated")) as SingleFieldModel
        assertTrue((field.value as PrimitiveModel).value == 1587147731UL)
    }

    @Test
    fun `subtracting a matching single field removes the field`() {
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
        subtract(a, b)
        assertNull(a.getField("last_updated"))
        assertTrue(getSingleString(a, "name") == "Test Book")
    }

    @Test
    fun `subtracting a single entity removes only the matching fields`() {
        val a = decode(
            """{
            |  "name": "Test Book",
            |  "settings": {
            |    "last_name_first": true,
            |    "encrypt_hero_name": false
            |  }
            |}""".trimMargin()
        )
        val b = decode(
            """{
            |  "settings": {
            |    "encrypt_hero_name": false
            |  }
            |}""".trimMargin()
        )
        subtract(a, b)
        val settings = getSingleEntity(a, "settings")
        assertNull(settings.getField("encrypt_hero_name"))
        assertTrue(getSingleBoolean(settings, "last_name_first"))
    }

    @Test
    fun `subtracting a whole single entity detaches the field`() {
        val a = decode(
            """{
            |  "name": "Test Book",
            |  "settings": {
            |    "last_name_first": true,
            |    "encrypt_hero_name": false
            |  }
            |}""".trimMargin()
        )
        val b = decode(
            """{
            |  "settings": {
            |    "last_name_first": true,
            |    "encrypt_hero_name": false
            |  }
            |}""".trimMargin()
        )
        subtract(a, b)
        assertNull(a.getField("settings"))
        assertTrue(getSingleString(a, "name") == "Test Book")
    }

    @Test
    fun `subtracting a set member with only keys removes the member`() {
        val a = decode(
            """{
            |  "name": "Test Book",
            |  "persons": [
            |    {
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |      "first_name": "Clark",
            |      "last_name": "Kent",
            |      "is_hero": true
            |    },
            |    {
            |      "id": "a8aacf55-7810-4b43-afe5-4344f25435fd",
            |      "first_name": "Lois",
            |      "last_name": "Lane",
            |      "is_hero": false
            |    }
            |  ]
            |}""".trimMargin()
        )
        // A key-only member specifies the member itself (keys are identity),
        // so the whole matching member is removed, just like `set()` DELETE
        // with a keys-only request entity.
        val keysOnly = decode(
            """{
            |  "persons": [
            |    { "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f" }
            |  ]
            |}""".trimMargin()
        )
        subtract(a, keysOnly)
        val persons = getCollectionField(a, "persons") as SetFieldModel
        assertTrue(persons.values.size == 1)
        val remaining = persons.values.first() as EntityModel
        assertTrue(getSingleString(remaining, "first_name") == "Lois")
    }

    @Test
    fun `subtracting a whole set member removes the member`() {
        val a = decode(
            """{
            |  "name": "Test Book",
            |  "persons": [
            |    {
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |      "first_name": "Clark",
            |      "last_name": "Kent",
            |      "is_hero": true
            |    },
            |    {
            |      "id": "a8aacf55-7810-4b43-afe5-4344f25435fd",
            |      "first_name": "Lois",
            |      "last_name": "Lane",
            |      "is_hero": false
            |    }
            |  ]
            |}""".trimMargin()
        )
        // A whole member in `b` removes the whole matching member in `a`,
        // just like set() DELETE.
        val wholeMember = decode(
            """{
            |  "persons": [
            |    {
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |      "first_name": "Clark",
            |      "last_name": "Kent",
            |      "is_hero": true
            |    }
            |  ]
            |}""".trimMargin()
        )
        subtract(a, wholeMember)
        val persons = getCollectionField(a, "persons") as SetFieldModel
        assertTrue(persons.values.size == 1)
        val remaining = persons.values.first() as EntityModel
        assertTrue(getSingleString(remaining, "first_name") == "Lois")
    }

    @Test
    fun `subtracting part of a set member removes only those fields`() {
        val a = decode(
            """{
            |  "name": "Test Book",
            |  "persons": [
            |    {
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |      "first_name": "Clark",
            |      "last_name": "Kent",
            |      "is_hero": true,
            |      "picture": "a2VudA=="
            |    }
            |  ]
            |}""".trimMargin()
        )
        val partialMember = decode(
            """{
            |  "persons": [
            |    {
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |      "picture": "a2VudA=="
            |    }
            |  ]
            |}""".trimMargin()
        )
        subtract(a, partialMember)
        val persons = getCollectionField(a, "persons") as SetFieldModel
        assertTrue(persons.values.size == 1)
        val remaining = persons.values.first() as EntityModel
        assertTrue(getSingleString(remaining, "first_name") == "Clark")
        assertNull(remaining.getField("picture"))
    }

    @Test
    fun `subtracting a missing set member changes nothing`() {
        val a = decode(
            """{
            |  "name": "Test Book",
            |  "persons": [
            |    {
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |      "first_name": "Clark",
            |      "last_name": "Kent",
            |      "is_hero": true
            |    }
            |  ]
            |}""".trimMargin()
        )
        val before = copyOf(a)
        val missing = decode(
            """{
            |  "persons": [
            |    { "id": "a8aacf55-7810-4b43-afe5-4344f25435fd" }
            |  ]
            |}""".trimMargin()
        )
        subtract(a, missing)
        assertTrue(equals(a, before))
    }

    @Test
    fun `subtracting all set members detaches the set field`() {
        val a = decode(
            """{
            |  "name": "Test Book",
            |  "persons": [
            |    {
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |      "first_name": "Clark",
            |      "last_name": "Kent",
            |      "is_hero": true
            |    }
            |  ]
            |}""".trimMargin()
        )
        val b = decode(
            """{
            |  "persons": [
            |    {
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |      "first_name": "Clark",
            |      "last_name": "Kent",
            |      "is_hero": true
            |    }
            |  ]
            |}""".trimMargin()
        )
        subtract(a, b)
        assertNull(a.getField("persons"))
        assertTrue(getSingleString(a, "name") == "Test Book")
    }

    @Test
    fun `subtracted tree matches expected tree`() {
        val a = decode(
            """{
            |  "name": "Test Book",
            |  "last_updated": "1587147731",
            |  "settings": {
            |    "last_name_first": true,
            |    "encrypt_hero_name": false
            |  },
            |  "persons": [
            |    {
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |      "first_name": "Clark",
            |      "last_name": "Kent",
            |      "is_hero": true
            |    },
            |    {
            |      "id": "a8aacf55-7810-4b43-afe5-4344f25435fd",
            |      "first_name": "Lois",
            |      "last_name": "Lane",
            |      "is_hero": false
            |    }
            |  ]
            |}""".trimMargin()
        )
        val b = decode(
            """{
            |  "last_updated": "1587147731",
            |  "settings": {
            |    "encrypt_hero_name": false
            |  },
            |  "persons": [
            |    {
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |      "first_name": "Clark",
            |      "last_name": "Kent",
            |      "is_hero": true
            |    }
            |  ]
            |}""".trimMargin()
        )
        val expected = decode(
            """{
            |  "name": "Test Book",
            |  "settings": {
            |    "last_name_first": true
            |  },
            |  "persons": [
            |    {
            |      "id": "a8aacf55-7810-4b43-afe5-4344f25435fd",
            |      "first_name": "Lois",
            |      "last_name": "Lane",
            |      "is_hero": false
            |    }
            |  ]
            |}""".trimMargin()
        )
        subtract(a, b)
        assertTrue(equals(a, expected))
        assertTrue(equals(expected, a))
        assertFalse(equals(a, b))
    }

    @Test
    fun `subtracting an entity with a null value removes nothing`() {
        val a = decode(
            """{
            |  "name": "Test Book",
            |  "last_updated": "1587147731"
            |}""".trimMargin()
        )
        val before = copyOf(a)
        // A null value carries no value to match, so the field stays.
        val nullHolder = addressBookRootEntityFactory(null)
        val nullField = getOrNewMutableSingleField(nullHolder, "last_updated")
        nullField.setValue(null)
        subtract(a, nullHolder)
        assertNotNull(a.getField("last_updated"))
        assertTrue(equals(a, before))
    }

    @Test
    fun `subtracting an empty single entity detaches the field`() {
        val a = decode(
            """{
            |  "name": "Test Book",
            |  "settings": {
            |    "last_name_first": true,
            |    "encrypt_hero_name": false
            |  }
            |}""".trimMargin()
        )
        // An empty entity specifies the entity itself, so the whole single
        // entity is detached, just like `set()` DELETE with a keys-only
        // request entity.
        val empty = decode(
            """{
            |  "settings": {
            |  }
            |}""".trimMargin()
        )
        subtract(a, empty)
        assertNull(a.getField("settings"))
        assertTrue(getSingleString(a, "name") == "Test Book")
    }

    @Test
    fun `subtracting a key-only single entity detaches the field`() {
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
        // A key-only single entity specifies the entity itself (it is matched
        // by field name, so its keys are not needed for matching), so the
        // whole single entity is detached.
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
        subtract(a, keyOnly)
        val persons = getCollectionField(a, "persons") as SetFieldModel
        val member = persons.values.first() as EntityModel
        val keyless = getSingleEntity(member, "keyless")
        assertNull(keyless.getField("keyed_child"))
        assertTrue(getSingleString(keyless, "name") == "k")
    }

    @Test
    fun `subtracting an association with a matching path detaches the field`() {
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
            |            "name": "DC",
            |            "sub_groups": [
            |              {
            |                "name": "Superman"
            |              }
            |            ]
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
            |            "name": "DC",
            |            "sub_groups": [
            |              {
            |                "name": "Superman"
            |              }
            |            ]
            |          }
            |        ]
            |      }
            |    }
            |  ]
            |}""".trimMargin()
        )
        subtract(a, matching)
        val persons = getCollectionField(a, "persons") as SetFieldModel
        val member = persons.values.first() as EntityModel
        assertNull(member.getField("group"))
        assertTrue(getSingleString(member, "first_name") == "Clark")
    }

    @Test
    fun `subtracting an association with a different path keeps the field`() {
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
            |            "name": "DC",
            |            "sub_groups": [
            |              {
            |                "name": "Superman"
            |              }
            |            ]
            |          }
            |        ]
            |      }
            |    }
            |  ]
            |}""".trimMargin()
        )
        val before = copyOf(a)
        val different = decode(
            """{
            |  "persons": [
            |    {
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |      "group": {
            |        "groups": [
            |          {
            |            "name": "Marvel"
            |          }
            |        ]
            |      }
            |    }
            |  ]
            |}""".trimMargin()
        )
        subtract(a, different)
        assertTrue(equals(a, before))
    }

    @Test
    fun `subtracting a whole composition-key member removes the member`() {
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
            |      "info": "The Big Apple"
            |    }
            |  ]
            |}""".trimMargin()
        )
        // Whole-covering input removes the whole member; the composition key
        // goes with it since the member itself is gone.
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
        // Whole-covering input removes the whole member (keys go with it).
        subtract(a, partial)
        assertNull(a.getField("cities"))
        assertTrue(getSingleString(a, "name") == "Test Book")
    }

    @Test
    fun `subtracting a non-key field of a composition-key member keeps the key`() {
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
        // Only `info` is specified (with the key for matching); only `info`
        // is removed while the composition key stays intact.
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
        subtract(a, partial)
        val cities = getCollectionField(a, "cities") as SetFieldModel
        assertTrue(cities.values.size == 1)
        val remaining = cities.values.first() as EntityModel
        assertNull(remaining.getField("info"))
        assertNotNull(remaining.getField("city"))
        assertNotNull(remaining.getField("is_coastal_city"))
    }

    @Test
    fun `subtracting with a null set field detaches the field`() {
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
        // A null set is a deletion marker (it cannot be matched by keys),
        // symmetric with the delete() operator.
        val nullHolder = addressBookRootEntityFactory(null)
        val nullField = getOrNewMutableSetField(nullHolder, "persons")
        nullField.isNull = true
        subtract(a, nullHolder)
        assertNull(a.getField("persons"))
        assertTrue(getSingleString(a, "name") == "Test Book")
    }

    @Test
    fun `subtracting a set member without keys throws`() {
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
        // Set members without keys cannot be matched, mirroring the `set()`
        // requirement that delete requests specify keys. The key is stripped
        // after decoding (the decoder itself skips keyless members).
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
            subtract(a, keyless)
        }
    }
}