package org.treeWare.model.operator

import io.kotest.property.checkAll
import kotlinx.coroutines.test.runTest
import org.treeWare.metaModel.addressBookRootEntityFactory
import org.treeWare.model.copyOf
import org.treeWare.model.core.*
import org.treeWare.model.emptyAddressBookTree
import org.treeWare.model.mutateFirstNonKeyPrimitive
import org.treeWare.model.random.addressBookTrees
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private fun unionOf(trees: List<EntityModel>): MutableEntityModel {
    val output = addressBookRootEntityFactory(null)
    union(trees, output)
    return output
}

private fun diff(old: EntityModel, new: EntityModel): Difference =
    difference(old, new, ::addressBookRootEntityFactory)

class UnionProperties {
    // region monoid

    @Test
    fun `empty tree is an identity element`() = runTest {
        checkAll(iterations = 20, addressBookTrees()) { tree ->
            assertTrue(emptyAddressBookTree.isEmpty())
            assertTrue(equals(unionOf(listOf(tree, emptyAddressBookTree)), tree))
            assertTrue(equals(unionOf(listOf(emptyAddressBookTree, tree)), tree))
        }
    }

    @Test
    fun `union is associative`() = runTest {
        checkAll(
            iterations = 10,
            addressBookTrees(),
            addressBookTrees(),
            addressBookTrees()
        ) { first, second, third ->
            val flat = unionOf(listOf(first, second, third))
            val nestedFirst = unionOf(listOf(unionOf(listOf(first, second)), third))
            assertTrue(equals(flat, nestedFirst))
            val nestedLast = unionOf(listOf(first, unionOf(listOf(second, third))))
            assertTrue(equals(flat, nestedLast))
        }
    }

    // endregion

    @Test
    fun `union of a single tree equals the tree`() = runTest {
        checkAll(iterations = 20, addressBookTrees()) { tree ->
            assertTrue(equals(unionOf(listOf(tree)), tree))
            assertTrue(equals(tree, unionOf(listOf(tree))))
        }
    }

    @Test
    fun `union is idempotent for copies`() = runTest {
        checkAll(iterations = 20, addressBookTrees()) { tree ->
            val copy = copyOf(tree)
            assertTrue(equals(unionOf(listOf(tree, copy)), tree))
            assertTrue(equals(unionOf(listOf(copy, tree)), tree))
        }
        checkAll(
            iterations = 20,
            addressBookTrees(),
            addressBookTrees()
        ) { first, second ->
            val secondCopy = copyOf(second)
            assertTrue(equals(unionOf(listOf(first, second)), unionOf(listOf(first, second, secondCopy))))
        }
    }

    @Test
    fun `union of two empty trees is empty`() {
        // The empty tree is a declared edge case of the model-tree generator
        // (see Arb.modelTree). Edge-case pins like this are property tests
        // even though they make no property-library call.
        val output = unionOf(listOf(emptyAddressBookTree, emptyAddressBookTree))
        assertTrue(output.isEmpty())
        assertTrue(equals(output, emptyAddressBookTree))
    }

    @Test
    fun `last writer wins for conflicting primitive values`() = runTest {
        checkAll(iterations = 20, addressBookTrees()) { tree ->
            if (tree.isEmpty()) return@checkAll
            val mutated = copyOf(tree)
            if (!mutateFirstNonKeyPrimitive(mutated)) return@checkAll
            assertFalse(equals(tree, mutated))
            // The last input wins, so the union must equal the last input.
            assertTrue(equals(unionOf(listOf(tree, mutated)), mutated))
            assertTrue(equals(unionOf(listOf(mutated, tree)), tree))
        }
    }

    @Test
    fun `union never deletes input fields`() = runTest {
        checkAll(
            iterations = 20,
            addressBookTrees(),
            addressBookTrees()
        ) { first, second ->
            val output = unionOf(listOf(first, second))
            // Everything in each input must still be present in the output:
            // diffing an input against the output must report no deletions
            // (updates may occur when the other input overwrites a value).
            val firstDiffs = diff(first, output)
            assertTrue(firstDiffs.deleteModel.isEmpty())
            val secondDiffs = diff(second, output)
            assertTrue(secondDiffs.deleteModel.isEmpty())
        }
    }

    @Test
    fun `union is deterministic across runs`() = runTest {
        checkAll(
            iterations = 20,
            addressBookTrees(),
            addressBookTrees()
        ) { first, second ->
            val firstRun = unionOf(listOf(first, second))
            val secondRun = unionOf(listOf(first, second))
            assertTrue(equals(firstRun, secondRun))
        }
    }
}
