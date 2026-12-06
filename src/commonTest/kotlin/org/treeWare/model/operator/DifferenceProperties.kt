package org.treeWare.model.operator

import io.kotest.property.checkAll
import kotlinx.coroutines.test.runTest
import org.treeWare.metaModel.addressBookRootEntityFactory
import org.treeWare.model.copyOf
import org.treeWare.model.core.*
import org.treeWare.model.emptyAddressBookTree
import org.treeWare.model.mutateFirstNonKeyPrimitive
import org.treeWare.model.operator.set.InMemorySetDelegate
import org.treeWare.model.random.addressBookTrees
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private fun diff(old: EntityModel, new: EntityModel): Difference =
    difference(old, new, ::addressBookRootEntityFactory)

private fun unionOf(trees: List<EntityModel>): MutableEntityModel {
    val output = addressBookRootEntityFactory(null)
    union(trees, output)
    return output
}

class DifferenceProperties {
    @Test
    fun `difference of a tree with itself finds nothing`() = runTest {
        checkAll(iterations = 20, addressBookTrees()) { tree ->
            val differenceModels = diff(tree, tree)
            assertTrue(differenceModels.createModel.isEmpty())
            assertTrue(differenceModels.deleteModel.isEmpty())
            assertTrue(differenceModels.updateModel.isEmpty())
            assertFalse(differenceModels.isDifferent())
        }
    }

    @Test
    fun `difference of a tree and its copy finds nothing`() = runTest {
        checkAll(iterations = 20, addressBookTrees()) { tree ->
            val clone = copyOf(tree)
            val forward = diff(tree, clone)
            assertFalse(forward.isDifferent())
            val backward = diff(clone, tree)
            assertFalse(backward.isDifferent())
        }
    }

    @Test
    fun `difference swaps create and delete when inputs are swapped`() = runTest {
        checkAll(
            iterations = 20,
            addressBookTrees(),
            addressBookTrees()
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

    @Test
    fun `difference agrees with equals on random pairs`() = runTest {
        checkAll(
            iterations = 20,
            addressBookTrees(),
            addressBookTrees()
        ) { first, second ->
            assertTrue(diff(first, second).isDifferent() == !equals(first, second))
        }
    }

    @Test
    fun `deleting all fields appears only in the delete model`() = runTest {
        checkAll(iterations = 20, addressBookTrees()) { tree ->
            if (tree.isEmpty()) return@checkAll
            val differenceModels = diff(tree, emptyAddressBookTree)
            assertTrue(differenceModels.createModel.isEmpty())
            assertTrue(differenceModels.updateModel.isEmpty())
            assertTrue(equals(differenceModels.deleteModel, tree))
            assertTrue(differenceModels.isDifferent())
        }
    }

    @Test
    fun `creating all fields appears only in the create model`() = runTest {
        checkAll(iterations = 20, addressBookTrees()) { tree ->
            if (tree.isEmpty()) return@checkAll
            val differenceModels = diff(emptyAddressBookTree, tree)
            assertTrue(differenceModels.deleteModel.isEmpty())
            assertTrue(differenceModels.updateModel.isEmpty())
            assertTrue(equals(differenceModels.createModel, tree))
            assertTrue(differenceModels.isDifferent())
        }
    }

    @Test
    fun `detaching a field appears only in the delete model`() = runTest {
        checkAll(iterations = 20, addressBookTrees()) { tree ->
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

    @Test
    fun `attaching a field appears only in the create model`() = runTest {
        checkAll(iterations = 20, addressBookTrees()) { tree ->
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

    @Test
    fun `changing a primitive value appears only in the update model`() = runTest {
        checkAll(iterations = 20, addressBookTrees()) { tree ->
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

    @Test
    fun `union of old with create and update leaves only deletions against new`() = runTest {
        checkAll(
            iterations = 20,
            addressBookTrees(),
            addressBookTrees()
        ) { old, new ->
            val forward = diff(old, new)
            // Last-writer-wins: update values overwrite the old values.
            val merged = unionOf(listOf(old, forward.createModel, forward.updateModel))
            // Union never removes fields, so the merged tree can only differ
            // from the new tree by the deleted fields.
            val reDiff = diff(merged, new)
            assertTrue(reDiff.createModel.isEmpty())
            assertTrue(reDiff.updateModel.isEmpty())
            assertTrue(equals(reDiff.deleteModel, forward.deleteModel))
            // The same leftover viewed from the other side.
            val backDiff = diff(new, merged)
            assertTrue(backDiff.deleteModel.isEmpty())
            assertTrue(backDiff.updateModel.isEmpty())
            assertTrue(equals(backDiff.createModel, forward.deleteModel))
        }
    }

    @Test
    fun `difference is deterministic across runs`() = runTest {
        checkAll(
            iterations = 20,
            addressBookTrees(),
            addressBookTrees()
        ) { first, second ->
            val firstRun = diff(first, second)
            val secondRun = diff(first, second)
            assertTrue(equals(firstRun.createModel, secondRun.createModel))
            assertTrue(equals(firstRun.deleteModel, secondRun.deleteModel))
            assertTrue(equals(firstRun.updateModel, secondRun.updateModel))
        }
    }

    @Test
    fun `applying toSetRequest to old yields new`() = runTest {
        checkAll(
            iterations = 20,
            addressBookTrees(),
            addressBookTrees()
        ) { old, new ->
            val setRequest = diff(old, new).toSetRequest()
            val result = copyOf(old)
            val setDelegate = InMemorySetDelegate(result)
            set(setRequest, setDelegate, null)
            assertTrue(equals(new, result))
        }
    }

    @Test
    fun `toSetRequest of identical trees is empty`() = runTest {
        checkAll(iterations = 20, addressBookTrees()) { tree ->
            val setRequest = diff(tree, tree).toSetRequest()
            assertTrue(setRequest.isEmpty())
        }
    }

    @Test
    fun `toSetRequest is deterministic across runs`() = runTest {
        checkAll(
            iterations = 20,
            addressBookTrees(),
            addressBookTrees()
        ) { first, second ->
            val firstRun = diff(first, second).toSetRequest()
            val secondRun = diff(first, second).toSetRequest()
            assertTrue(equals(firstRun, secondRun))
        }
    }
}
