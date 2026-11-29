package org.treeWare.model.operator

import io.kotest.property.checkAll
import kotlinx.coroutines.test.runTest
import org.treeWare.metaModel.addressBookRootEntityFactory
import org.treeWare.model.copyOf
import org.treeWare.model.core.*
import org.treeWare.model.random.addressBookTrees
import org.treeWare.model.traversal.AbstractLeader1MutableModelVisitor
import org.treeWare.model.traversal.TraversalAction
import org.treeWare.model.traversal.mutableForEach
import org.treeWare.util.BigDecimal
import org.treeWare.util.BigInteger
import org.treeWare.util.toBigDecimal
import org.treeWare.util.toBigInteger
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private fun unionOf(trees: List<EntityModel>): MutableEntityModel {
    val output = addressBookRootEntityFactory(null)
    union(trees, output)
    return output
}

private fun diff(old: EntityModel, new: EntityModel): DifferenceModels =
    difference(old, new, ::addressBookRootEntityFactory)

/**
 * Changes the first non-key primitive value in [tree] and returns `true` if
 * such a value was found. Key values are left alone so set-element identity
 * (and therefore set-element matching in `union`) is unaffected: only the
 * conflicting value should change.
 */
private fun mutateFirstNonKeyPrimitive(tree: MutableEntityModel): Boolean {
    val mutator = UnionNonKeyPrimitiveMutator()
    mutableForEach(tree, mutator, false)
    return mutator.mutated
}

private class UnionNonKeyPrimitiveMutator :
    AbstractLeader1MutableModelVisitor<TraversalAction>(TraversalAction.CONTINUE) {
    private var latestSingleField: MutableSingleFieldModel? = null
    var mutated = false

    override fun visitMutableSingleField(leaderField1: MutableSingleFieldModel): TraversalAction {
        latestSingleField = leaderField1
        return TraversalAction.CONTINUE
    }

    override fun leaveMutableSingleField(leaderField1: MutableSingleFieldModel) {
        latestSingleField = null
    }

    override fun visitMutablePrimitive(leaderValue1: MutablePrimitiveModel): TraversalAction {
        if (mutated) return TraversalAction.CONTINUE
        val field = latestSingleField ?: return TraversalAction.CONTINUE
        if (isKeyField(field)) return TraversalAction.CONTINUE
        when (val current = leaderValue1.value) {
            is String -> leaderValue1.value = current + "_mutated"
            is Boolean -> leaderValue1.value = !current
            is Byte -> leaderValue1.value = (current + 1).toByte()
            is Short -> leaderValue1.value = (current + 1).toShort()
            is Int -> leaderValue1.value = current + 1
            is Long -> leaderValue1.value = current + 1L
            is UByte -> leaderValue1.value = (current + 1u).toUByte()
            is UShort -> leaderValue1.value = (current + 1u).toUShort()
            is UInt -> leaderValue1.value = current + 1u
            is ULong -> leaderValue1.value = current + 1u
            is Float -> leaderValue1.value = current + 1f
            is Double -> leaderValue1.value = current + 1.0
            is ByteArray -> leaderValue1.value = current + 1.toByte()
            is BigInteger -> leaderValue1.value = toBigInteger(current.toString() + "1")
            is BigDecimal -> leaderValue1.value = toBigDecimal(current.toString() + "1")
        }
        mutated = true
        return TraversalAction.ABORT_TREE
    }
}

class UnionProperties {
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
    }

    @Test
    fun `empty tree is an identity element`() = runTest {
        checkAll(iterations = 20, addressBookTrees()) { tree ->
            val empty = addressBookRootEntityFactory(null)
            assertTrue(empty.isEmpty())
            assertTrue(equals(unionOf(listOf(tree, empty)), tree))
            assertTrue(equals(unionOf(listOf(empty, tree)), tree))
        }
    }

    @Test
    fun `union of two empty trees is empty`() {
        val first = addressBookRootEntityFactory(null)
        val second = addressBookRootEntityFactory(null)
        assertTrue(first.isEmpty())
        assertTrue(second.isEmpty())
        val output = unionOf(listOf(first, second))
        assertTrue(output.isEmpty())
        assertTrue(equals(output, first))
        assertTrue(equals(output, second))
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
    fun `nested unions flatten to a single union`() = runTest {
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

    @Test
    fun `repeating the last input does not change the result`() = runTest {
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
