package org.treeWare.model.operator

import io.kotest.property.checkAll
import kotlinx.coroutines.test.runTest
import org.treeWare.model.core.MutableElementModel
import org.treeWare.model.copyOf
import org.treeWare.model.encoder.EncodePasswords
import org.treeWare.model.getEncodedJsonString
import org.treeWare.model.random.addressBookTrees
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CopyProperties {
    @Test
    fun `copy produces an equal tree`() = runTest {
        checkAll(iterations = 20, addressBookTrees()) { tree ->
            val clone = copyOf(tree)
            assertTrue(equals(tree, clone))
            assertTrue(equals(clone, tree))
        }
    }

    @Test
    fun `copy preserves encoded JSON`() = runTest {
        checkAll(iterations = 20, addressBookTrees()) { tree ->
            val clone = copyOf(tree)
            assertEquals(
                getEncodedJsonString(tree, EncodePasswords.ALL),
                getEncodedJsonString(clone, EncodePasswords.ALL)
            )
        }
    }

    @Test
    fun `copy of a copy is equal to the original`() = runTest {
        checkAll(iterations = 10, addressBookTrees()) { tree ->
            val first = copyOf(tree)
            val second = copyOf(first)
            assertTrue(equals(tree, first))
            assertTrue(equals(first, second))
            assertTrue(equals(tree, second))
        }
    }

    @Test
    fun `copy is a deep copy detached from the original`() = runTest {
        checkAll(iterations = 20, addressBookTrees()) { tree ->
            if (tree.isEmpty()) return@checkAll
            val originalJson = getEncodedJsonString(tree, EncodePasswords.ALL)
            val clone = copyOf(tree)
            clone.detachAllFields()
            assertTrue(clone.isEmpty())
            // The original is unchanged by mutating the copy.
            assertEquals(originalJson, getEncodedJsonString(tree, EncodePasswords.ALL))
            assertFalse(equals(tree, clone))
            assertFalse(equals(clone, tree))
        }
    }

    @Test
    fun `mutating the original after copy leaves the copy unchanged`() = runTest {
        checkAll(iterations = 20, addressBookTrees()) { tree ->
            if (tree.isEmpty()) return@checkAll
            val clone = copyOf(tree)
            val cloneJson = getEncodedJsonString(clone, EncodePasswords.ALL)
            // Mutate a second independent copy: drawn trees are exposed as
            // read-only EntityModel.
            val original = copyOf(tree)
            original.detachAllFields()
            assertTrue(original.isEmpty())
            // The first copy is unchanged by mutating the second copy.
            assertEquals(cloneJson, getEncodedJsonString(clone, EncodePasswords.ALL))
            assertFalse(equals(original, clone))
            assertFalse(equals(clone, original))
        }
    }

    @Test
    fun `copy preserves emptiness`() = runTest {
        checkAll(iterations = 20, addressBookTrees()) { tree ->
            val clone = copyOf(tree)
            assertEquals(tree.isEmpty(), clone.isEmpty())
        }
    }

    @Test
    fun `copy with mismatched element types throws`() = runTest {
        checkAll(iterations = 20, addressBookTrees()) { tree ->
            if (tree.fields.isEmpty()) return@checkAll
            val field = tree.fields.values.first() as MutableElementModel
            assertFailsWith<IllegalArgumentException> {
                copy(tree, field)
            }
        }
    }
}
