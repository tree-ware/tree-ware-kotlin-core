package org.treeWare.model.operator

import io.kotest.property.checkAll
import kotlinx.coroutines.test.runTest
import org.treeWare.metaModel.addressBookRootEntityMeta
import org.treeWare.model.core.EntityModel
import org.treeWare.model.core.MutableEntityModel
import org.treeWare.model.decodeJsonStringIntoEntity
import org.treeWare.model.encoder.EncodePasswords
import org.treeWare.model.getEncodedJsonString
import org.treeWare.model.random.addressBookTrees
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Clones [tree] via an encode/decode round-trip.
 *
 * Passwords are encoded with [EncodePasswords.ALL]: with `NONE` the encoder
 * omits password values, so the decoded clone would be missing password
 * fields that are present in the original and `equals` would (correctly)
 * report inequality.
 */
private fun clone(tree: EntityModel): MutableEntityModel {
    val json = getEncodedJsonString(tree, EncodePasswords.ALL)
    val fresh = MutableEntityModel(addressBookRootEntityMeta, null)
    decodeJsonStringIntoEntity(json, entity = fresh)
    return fresh
}

class EqualsProperties {
    @Test
    fun `equals is reflexive`() = runTest {
        checkAll(iterations = 20, addressBookTrees()) { tree ->
            assertTrue(equals(tree, tree))
        }
    }

    @Test
    fun `encode decode clone is equal and symmetric`() = runTest {
        checkAll(iterations = 20, addressBookTrees()) { tree ->
            val copy = clone(tree)
            assertTrue(equals(tree, copy))
            assertTrue(equals(copy, tree))
        }
    }

    @Test
    fun `equals is symmetric for random pairs`() = runTest {
        checkAll(
            iterations = 20,
            addressBookTrees(),
            addressBookTrees()
        ) { first, second ->
            assertEquals(equals(first, second), equals(second, first))
        }
    }

    @Test
    fun `equals is transitive via clones`() = runTest {
        checkAll(iterations = 10, addressBookTrees()) { tree ->
            val second = clone(tree)
            val third = clone(second)
            assertTrue(equals(tree, second))
            assertTrue(equals(second, third))
            assertTrue(equals(tree, third))
        }
    }

    @Test
    fun `equals is consistent across repeated calls`() = runTest {
        checkAll(
            iterations = 20,
            addressBookTrees(),
            addressBookTrees()
        ) { first, second ->
            val result = equals(first, second)
            assertEquals(result, equals(first, second))
            assertEquals(result, equals(second, first))
        }
    }

    @Test
    fun `emptying a non-empty clone breaks equality`() = runTest {
        checkAll(iterations = 20, addressBookTrees()) { tree ->
            if (tree.isEmpty()) return@checkAll
            val copy = clone(tree)
            copy.detachAllFields()
            assertTrue(copy.isEmpty())
            assertFalse(equals(tree, copy))
            assertFalse(equals(copy, tree))
        }
    }

    @Test
    fun `root never equals one of its own fields`() = runTest {
        checkAll(iterations = 20, addressBookTrees()) { tree ->
            if (tree.fields.isEmpty()) return@checkAll
            val field = tree.fields.values.first()
            assertFalse(equals(tree, field))
            assertFalse(equals(field, tree))
        }
    }

    @Test
    fun `corresponding non-root fields of clones are equal`() = runTest {
        checkAll(iterations = 20, addressBookTrees()) { tree ->
            if (tree.fields.isEmpty()) return@checkAll
            val copy = clone(tree)
            val fieldName = tree.fields.keys.first()
            val firstField = tree.getField(fieldName)
            val secondField = copy.getField(fieldName)
            assertNotNull(firstField)
            assertNotNull(secondField)
            assertTrue(equals(firstField, secondField))
            assertTrue(equals(secondField, firstField))
            assertTrue(equals(firstField, firstField))
        }
    }
}
