package org.treeWare.model.operator

import org.treeWare.metaModel.addressBookRootEntityFactory
import org.treeWare.model.copyOf
import org.treeWare.model.core.*
import org.treeWare.model.decodeJsonStringIntoEntity
import kotlin.test.Test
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
    fun `subtracting a set member with only keys removes nothing`() {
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
        val before = copyOf(a)
        // Keys are identity only, so a key-only member specifies nothing
        // removable and the tree is unchanged.
        val keysOnly = decode(
            """{
            |  "persons": [
            |    { "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f" }
            |  ]
            |}""".trimMargin()
        )
        subtract(a, keysOnly)
        assertTrue(equals(a, before))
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
}