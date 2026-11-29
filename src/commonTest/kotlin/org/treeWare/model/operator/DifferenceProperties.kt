package org.treeWare.model.operator

import io.kotest.property.Exhaustive
import io.kotest.property.checkAll
import io.kotest.property.exhaustive.boolean
import kotlinx.coroutines.test.runTest
import org.treeWare.metaModel.addressBookRootEntityFactory
import org.treeWare.model.core.MutableEntityModel
import org.treeWare.model.core.MutableFieldModel
import org.treeWare.model.core.MutablePrimitiveModel
import org.treeWare.model.core.MutableSingleFieldModel
import org.treeWare.model.core.isKeyField
import org.treeWare.model.random.addressBookTrees
import org.treeWare.model.traversal.AbstractLeader1MutableModelVisitor
import org.treeWare.model.traversal.TraversalAction
import org.treeWare.model.traversal.mutableForEach
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private fun diff(old: MutableEntityModel, new: MutableEntityModel): DifferenceModels =
    difference(old, new, ::addressBookRootEntityFactory)

private fun copyOf(tree: MutableEntityModel): MutableEntityModel {
    val clone = addressBookRootEntityFactory(null)
    copy(tree, clone)
    return clone
}

/**
 * Changes the first non-key primitive value in [tree] and returns `true` if
 * such a value was found. Key values are left alone so set-element identity
 * (and therefore create/delete classification) is unaffected: only an update
 * should result.
 */
private fun mutateFirstNonKeyPrimitive(tree: MutableEntityModel): Boolean {
    val mutator = NonKeyPrimitiveMutator()
    mutableForEach(tree, mutator, false)
    return mutator.mutated
}

private class NonKeyPrimitiveMutator :
    AbstractLeader1MutableModelVisitor<TraversalAction>(TraversalAction.CONTINUE) {
    private val fieldStack = ArrayDeque<MutableFieldModel>()
    var mutated = false

    override fun visitMutableSingleField(leaderField1: MutableSingleFieldModel): TraversalAction {
        fieldStack.addFirst(leaderField1)
        return TraversalAction.CONTINUE
    }

    override fun leaveMutableSingleField(leaderField1: MutableSingleFieldModel) {
        fieldStack.removeFirst()
    }

    override fun visitMutablePrimitive(leaderValue1: MutablePrimitiveModel): TraversalAction {
        if (mutated) return TraversalAction.CONTINUE
        val field = fieldStack.firstOrNull() ?: return TraversalAction.CONTINUE
        if (isKeyField(field)) return TraversalAction.CONTINUE
        val mutatedValue = when (val current = leaderValue1.value) {
            is String -> current + "_mutated"
            is Boolean -> !current
            is Byte -> (current + 1).toByte()
            is Short -> (current + 1).toShort()
            is Int -> current + 1
            is Long -> current + 1L
            is UByte -> (current + 1u).toUByte()
            is UShort -> (current + 1u).toUShort()
            is UInt -> current + 1u
            is ULong -> current + 1u
            is Float -> current + 1f
            is Double -> current + 1.0
            else -> return TraversalAction.CONTINUE
        }
        leaderValue1.value = mutatedValue
        mutated = true
        return TraversalAction.ABORT_TREE
    }
}

class DifferenceProperties {
    @Test
    fun `difference of a tree with itself finds nothing`() = runTest {
        checkAll(Exhaustive.boolean()) { includeAssociations ->
            checkAll(iterations = 20, addressBookTrees(includeAssociations)) { tree ->
                val differenceModels = diff(tree, tree)
                assertTrue(differenceModels.createModel.isEmpty())
                assertTrue(differenceModels.deleteModel.isEmpty())
                assertTrue(differenceModels.updateModel.isEmpty())
                assertFalse(differenceModels.isDifferent())
            }
        }
    }

    @Test
    fun `difference of a tree and its copy finds nothing`() = runTest {
        checkAll(Exhaustive.boolean()) { includeAssociations ->
            checkAll(iterations = 20, addressBookTrees(includeAssociations)) { tree ->
                val clone = copyOf(tree)
                val forward = diff(tree, clone)
                assertFalse(forward.isDifferent())
                val backward = diff(clone, tree)
                assertFalse(backward.isDifferent())
            }
        }
    }

    @Test
    fun `difference swaps create and delete when inputs are swapped`() = runTest {
        checkAll(Exhaustive.boolean()) { includeAssociations ->
            checkAll(
                iterations = 20,
                addressBookTrees(includeAssociations),
                addressBookTrees(includeAssociations)
            ) { first, second ->
                val forward = diff(first, second)
                val backward = diff(second, first)
                assertTrue(equals(forward.createModel, backward.deleteModel))
                assertTrue(equals(backward.deleteModel, forward.createModel))
                assertTrue(equals(forward.deleteModel, backward.createModel))
                assertTrue(equals(backward.createModel, forward.deleteModel))
                assertTrue(forward.isDifferent() == backward.isDifferent())
            }
        }
    }

    @Test
    fun `difference agrees with equals on random pairs`() = runTest {
        checkAll(Exhaustive.boolean()) { includeAssociations ->
            checkAll(
                iterations = 20,
                addressBookTrees(includeAssociations),
                addressBookTrees(includeAssociations)
            ) { first, second ->
                // Only the safe direction is asserted: difference() does not
                // traverse associations while equals() does, so equal-looking
                // differences need not imply inequality, but any reported
                // difference is a real mismatch that equals() must also see.
                if (diff(first, second).isDifferent()) assertFalse(equals(first, second))
            }
        }
    }

    @Test
    fun `deleting all fields appears only in the delete model`() = runTest {
        checkAll(Exhaustive.boolean()) { includeAssociations ->
            checkAll(iterations = 20, addressBookTrees(includeAssociations)) { tree ->
                if (tree.isEmpty()) return@checkAll
                val emptied = copyOf(tree)
                emptied.detachAllFields()
                val differenceModels = diff(tree, emptied)
                assertTrue(differenceModels.createModel.isEmpty())
                assertTrue(differenceModels.updateModel.isEmpty())
                assertTrue(equals(differenceModels.deleteModel, tree))
                assertTrue(differenceModels.isDifferent())
            }
        }
    }

    @Test
    fun `creating all fields appears only in the create model`() = runTest {
        checkAll(Exhaustive.boolean()) { includeAssociations ->
            checkAll(iterations = 20, addressBookTrees(includeAssociations)) { tree ->
                if (tree.isEmpty()) return@checkAll
                val empty = addressBookRootEntityFactory(null)
                val differenceModels = diff(empty, tree)
                assertTrue(differenceModels.deleteModel.isEmpty())
                assertTrue(differenceModels.updateModel.isEmpty())
                assertTrue(equals(differenceModels.createModel, tree))
                assertTrue(differenceModels.isDifferent())
            }
        }
    }

    @Test
    fun `detaching a field appears only in the delete model`() = runTest {
        checkAll(Exhaustive.boolean()) { includeAssociations ->
            checkAll(iterations = 20, addressBookTrees(includeAssociations)) { tree ->
                if (tree.fields.isEmpty()) return@checkAll
                val clone = copyOf(tree)
                clone.detachField(clone.fields.values.first())
                val differenceModels = diff(tree, clone)
                assertTrue(differenceModels.createModel.isEmpty())
                assertTrue(differenceModels.updateModel.isEmpty())
                assertFalse(differenceModels.deleteModel.isEmpty())
                assertTrue(differenceModels.isDifferent())
                assertFalse(equals(tree, clone))
            }
        }
    }

    @Test
    fun `changing a primitive value appears only in the update model`() = runTest {
        checkAll(Exhaustive.boolean()) { includeAssociations ->
            checkAll(iterations = 20, addressBookTrees(includeAssociations)) { tree ->
                if (tree.isEmpty()) return@checkAll
                val clone = copyOf(tree)
                if (!mutateFirstNonKeyPrimitive(clone)) return@checkAll
                val differenceModels = diff(tree, clone)
                assertTrue(differenceModels.createModel.isEmpty())
                assertTrue(differenceModels.deleteModel.isEmpty())
                assertFalse(differenceModels.updateModel.isEmpty())
                assertTrue(differenceModels.isDifferent())
                assertFalse(equals(tree, clone))
            }
        }
    }

    @Test
    fun `difference is deterministic across runs`() = runTest {
        checkAll(Exhaustive.boolean()) { includeAssociations ->
            checkAll(
                iterations = 20,
                addressBookTrees(includeAssociations),
                addressBookTrees(includeAssociations)
            ) { first, second ->
                val firstRun = diff(first, second)
                val secondRun = diff(first, second)
                assertTrue(equals(firstRun.createModel, secondRun.createModel))
                assertTrue(equals(firstRun.deleteModel, secondRun.deleteModel))
                assertTrue(equals(firstRun.updateModel, secondRun.updateModel))
            }
        }
    }
}
