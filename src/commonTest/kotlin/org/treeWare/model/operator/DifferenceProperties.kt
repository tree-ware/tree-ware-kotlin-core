package org.treeWare.model.operator

import io.kotest.property.Exhaustive
import io.kotest.property.checkAll
import io.kotest.property.exhaustive.boolean
import kotlinx.coroutines.test.runTest
import org.treeWare.metaModel.addressBookRootEntityFactory
import org.treeWare.model.copyOf
import org.treeWare.model.core.*
import org.treeWare.model.emptyAddressBookTree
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

private fun diff(old: EntityModel, new: EntityModel): DifferenceModels =
    difference(old, new, ::addressBookRootEntityFactory)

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
                val differenceModels = diff(tree, emptyAddressBookTree)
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
                val differenceModels = diff(emptyAddressBookTree, tree)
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
                val detachedField = clone.fields.values.first()
                clone.detachField(detachedField)
                assertFalse(equals(tree, clone))
                val differenceModels = diff(tree, clone)
                assertTrue(differenceModels.createModel.isEmpty())
                assertTrue(differenceModels.updateModel.isEmpty())
                assertFalse(differenceModels.deleteModel.isEmpty())
                assertTrue(differenceModels.isDifferent())
                val deleteFields = differenceModels.deleteModel.fields
                assertTrue(deleteFields.size == 1)
                assertTrue(equals(deleteFields.values.first(), detachedField))
            }
        }
    }

    @Test
    fun `attaching a field appears only in the create model`() = runTest {
        checkAll(Exhaustive.boolean()) { includeAssociations ->
            checkAll(iterations = 20, addressBookTrees(includeAssociations)) { tree ->
                if (tree.fields.isEmpty()) return@checkAll
                val clone = copyOf(tree)
                val detachedField = clone.fields.values.first()
                clone.detachField(detachedField)
                assertFalse(equals(tree, clone))
                val differenceModels = diff(clone, tree)
                assertTrue(differenceModels.deleteModel.isEmpty())
                assertTrue(differenceModels.updateModel.isEmpty())
                assertFalse(differenceModels.createModel.isEmpty())
                assertTrue(differenceModels.isDifferent())
                val createFields = differenceModels.createModel.fields
                assertTrue(createFields.size == 1)
                assertTrue(equals(createFields.values.first(), detachedField))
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
                assertFalse(equals(tree, clone))
                val forward = diff(tree, clone)
                assertTrue(forward.createModel.isEmpty())
                assertTrue(forward.deleteModel.isEmpty())
                assertFalse(forward.updateModel.isEmpty())
                assertTrue(forward.isDifferent())
                // The update model must contain only the changed primitive (with
                // the new value) along its ancestor path: re-diffing the
                // backward update model (old value) against the forward update
                // model (new value) must therefore reproduce the forward update
                // model exactly.
                val backward = diff(clone, tree)
                assertTrue(backward.createModel.isEmpty())
                assertTrue(backward.deleteModel.isEmpty())
                assertFalse(backward.updateModel.isEmpty())
                assertTrue(backward.isDifferent())
                val updateDiffs = diff(backward.updateModel, forward.updateModel)
                assertTrue(updateDiffs.createModel.isEmpty())
                assertTrue(updateDiffs.deleteModel.isEmpty())
                assertFalse(updateDiffs.updateModel.isEmpty())
                assertTrue(updateDiffs.isDifferent())
                assertTrue(equals(forward.updateModel, updateDiffs.updateModel))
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
