package org.treeWare.model.operator

import io.kotest.property.checkAll
import kotlinx.coroutines.test.runTest
import org.treeWare.metaModel.addressBookRootEntityFactory
import org.treeWare.model.copyOf
import org.treeWare.model.core.*
import org.treeWare.model.decodeJsonStringIntoEntity
import org.treeWare.model.emptyAddressBookTree
import org.treeWare.model.random.addressBookTrees
import kotlin.test.Test
import kotlin.test.assertTrue

private fun diff(old: EntityModel, new: EntityModel): Difference =
    difference(old, new, ::addressBookRootEntityFactory)

private fun decode(json: String): MutableEntityModel {
    val entity = addressBookRootEntityFactory(null)
    decodeJsonStringIntoEntity(json, entity = entity)
    return entity
}

private fun subtracted(a: MutableEntityModel, b: EntityModel): MutableEntityModel {
    val result = copyOf(a)
    subtract(result, b)
    return result
}

class SubtractProperties {
    @Test
    fun `subtracting an empty tree changes nothing`() = runTest {
        checkAll(iterations = 20, addressBookTrees()) { tree ->
            val result = subtracted(tree, emptyAddressBookTree)
            assertTrue(equals(result, tree))
            assertTrue(equals(tree, result))
        }
    }

    @Test
    fun `subtracting a tree from itself yields an empty tree`() = runTest {
        checkAll(iterations = 20, addressBookTrees()) { tree ->
            if (tree.isEmpty()) return@checkAll
            val result = subtracted(tree, tree)
            assertTrue(result.isEmpty())
            assertTrue(equals(result, emptyAddressBookTree))
        }
    }

    @Test
    fun `subtract is idempotent`() = runTest {
        checkAll(
            iterations = 20,
            addressBookTrees(),
            addressBookTrees()
        ) { a, b ->
            val once = subtracted(a, b)
            val twice = copyOf(once)
            subtract(twice, b)
            assertTrue(equals(once, twice))
            assertTrue(equals(twice, once))
        }
    }

    @Test
    fun `subtract only removes, it never adds or updates`() = runTest {
        checkAll(
            iterations = 20,
            addressBookTrees(),
            addressBookTrees()
        ) { a, b ->
            val original = copyOf(a)
            val result = subtracted(a, b)
            // Everything in the result was already in the original with the
            // same values: diffing the original against the result reports no
            // creations and no updates, only deletions.
            val diffs = diff(original, result)
            assertTrue(diffs.createModel.isEmpty())
            assertTrue(diffs.updateModel.isEmpty())
        }
    }

    @Test
    fun `subtracting a missing field changes nothing`() = runTest {
        checkAll(iterations = 20, addressBookTrees()) { tree ->
            val extra = decode("""{ "last_updated": "1587147731" }""")
            val result = subtracted(tree, extra)
            if (tree.getField("last_updated") == null) assertTrue(equals(result, tree))
            else {
                // The tree already has the field with a (almost surely)
                // different value, so the value check keeps it.
                val diffs = diff(tree, result)
                assertTrue(diffs.createModel.isEmpty())
                assertTrue(diffs.updateModel.isEmpty())
            }
        }
    }
}
