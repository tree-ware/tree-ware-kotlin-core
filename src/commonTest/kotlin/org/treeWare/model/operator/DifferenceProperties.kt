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
import org.treeWare.model.stripForComparison
import org.treeWare.model.traversal.AbstractLeader1ModelVisitor
import org.treeWare.model.traversal.TraversalAction
import org.treeWare.model.traversal.forEach
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private fun diff(old: EntityModel, new: EntityModel): Difference =
    difference(old, new, ::addressBookRootEntityFactory)

/**
 * Detects tree pairs that are ambiguous for any `subtract` implementation.
 *
 * A non-empty entity in [old] retained with no non-key fields in [new] (an
 * emptied single entity or a key-only set member) produces identical
 * `(merged, delete)` inputs to `subtract` as the entity being deleted
 * outright, yet the first demands the emptied entity be left behind while the
 * second demands it be removed. Such pairs are out of contract for `subtract`
 * and are skipped by the round-trip property test.
 *
 * For example, with `advanced` (whose only field `border_color` is optional),
 * both pairs below yield `delete = {"settings": {"advanced":
 * {"border_color": "red"}}}` and `merged = old`, so `subtract` sees identical
 * inputs but must produce different outputs:
 *
 *     // advanced retained but emptied: must keep `advanced: {}`
 *     old = {"settings": {"last_name_first": true, "advanced": {"border_color": "red"}}}
 *     new = {"settings": {"last_name_first": true, "advanced": {}}}
 *
 *     // advanced deleted outright: must detach `advanced`
 *     old = {"settings": {"last_name_first": true, "advanced": {"border_color": "red"}}}
 *     new = {"settings": {"last_name_first": true}}
 *
 * Likewise a key-only set member retained in [new] is indistinguishable from
 * the member being deleted: both pairs below yield `delete = {"groups":
 * [{"name": "g", "info": "x"}]}` and `merged = old`, but the first must leave
 * `{"name": "g"}` behind while the second must remove the member:
 *
 *     old = {"groups": [{"name": "g", "info": "x"}]}
 *     new = {"groups": [{"name": "g"}]}
 *
 *     old = {"groups": [{"name": "g", "info": "x"}]}
 *     new = {}
 */
internal fun hasAmbiguousRetainedEmpty(old: MutableEntityModel, new: MutableEntityModel): Boolean {
    var ambiguous = false
    val visitor = object : AbstractLeader1ModelVisitor<TraversalAction>(TraversalAction.CONTINUE) {
        override fun visitEntity(entity: EntityModel): TraversalAction {
            if (ambiguous) return TraversalAction.ABORT_TREE
            val oldHasNonKeys = entity.fields.values.any { !isKeyField(it) }
            val counterpart = new.findCorrespondingEntity(entity) ?: return TraversalAction.CONTINUE
            val newHasNonKeys = counterpart.fields.values.any { !isKeyField(it) }
            if (oldHasNonKeys && !newHasNonKeys) {
                ambiguous = true
                return TraversalAction.ABORT_TREE
            }
            return TraversalAction.CONTINUE
        }
    }
    forEach(old, visitor, false)
    return ambiguous
}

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
            // Create and delete models are mirror images with different
            // representations (full copies vs stripped keys-only entities and
            // null sets), so they are compared by key paths and valued
            // singles rather than exact equality.
            val forwardCreate = copyOf(forward.createModel)
            stripForComparison(forwardCreate)
            val backwardDelete = copyOf(backward.deleteModel)
            stripForComparison(backwardDelete)
            assertTrue(equals(forwardCreate, backwardDelete))
            assertTrue(equals(backwardDelete, forwardCreate))
            val forwardDelete = copyOf(forward.deleteModel)
            stripForComparison(forwardDelete)
            val backwardCreate = copyOf(backward.createModel)
            stripForComparison(backwardCreate)
            assertTrue(equals(forwardDelete, backwardCreate))
            assertTrue(equals(backwardCreate, forwardDelete))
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
            // Singles are copied with values; dropped set fields are null
            // deletion markers rather than copies.
            assertTrue(deleteAllMatches(differenceModels.deleteModel, tree))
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
    fun `union of old with create and update and subtract of delete equals new`() = runTest {
        checkAll(
            iterations = 20,
            addressBookTrees(),
            addressBookTrees()
        ) { old, new ->
            // Skip pairs that are ambiguous for any subtract implementation:
            // a non-empty entity in `old` retained as an empty (or key-only
            // set member) entity in `new` produces identical `(merged, delete)`
            // inputs for "remove the whole entity" and "leave the emptied
            // entity", yet those demand different outputs.
            if (hasAmbiguousRetainedEmpty(old, new)) return@checkAll
            val forward = diff(old, new)
            // Last-writer-wins: update values overwrite the old values.
            val merged = unionOf(listOf(old, forward.createModel, forward.updateModel))
            // Union never removes fields, so subtracting the deleted fields
            // must yield the new tree exactly.
            subtract(merged, forward.deleteModel)
            assertTrue(equals(merged, new))
            assertTrue(equals(new, merged))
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

    @Test
    fun `validateSet of annotated delete model is clean`() = runTest {
        checkAll(
            iterations = 20,
            addressBookTrees(),
            addressBookTrees()
        ) { old, new ->
            val forward = diff(old, new)
            if (forward.deleteModel.isEmpty()) return@checkAll
            // Sub-tree-granularity members retained with composition deletions
            // cannot be expressed as DELETE requests (aux below a sub_tree
            // root is invalid and populated requests specify only the root),
            // so those pairs are out of contract.
            if (hasRetainedSubTreeCompositionDelete(old, new)) return@checkAll
            val errors = validateSet(forward.annotateDeleteModel())
            assertTrue(errors.isEmpty(), "validateSet errors: $errors")
        }
    }
}

/**
 * Returns true if [deleted] has the same shape as [original] modulo set
 * deletion markers: same fields, valued singles equal, single compositions
 * compared recursively, and dropped set fields represented as null markers.
 */
private fun deleteAllMatches(deleted: EntityModel, original: EntityModel): Boolean {
    if (deleted.fields.isEmpty()) return true
    if (deleted.fields.keys != original.fields.keys) return false
    return deleted.fields.values.all { deletedField ->
        val originalField = original.getField(getFieldName(deletedField)) ?: return@all false
        when {
            deletedField is SingleFieldModel && originalField is SingleFieldModel -> {
                val deletedValue = deletedField.value
                val originalValue = originalField.value
                if (deletedValue == null || originalValue == null) deletedValue == null && originalValue == null
                else if (deletedValue is EntityModel && originalValue is EntityModel) {
                    deleteAllMatches(deletedValue, originalValue)
                } else if (deletedValue is AssociationModel && originalValue is AssociationModel) {
                    equals(deletedValue.value, originalValue.value)
                } else deletedValue.matches(originalValue)
            }
            deletedField is SetFieldModel && originalField is SetFieldModel -> deletedField.isNull
            else -> false
        }
    }
}

/**
 * Returns true if [new] retains a sub_tree-granularity member that the delete
 * model deletes composition content from. Such partial sub_tree deletes are
 * out of contract for DELETE set-requests.
 */
private fun hasRetainedSubTreeCompositionDelete(old: MutableEntityModel, new: MutableEntityModel): Boolean {
    val deleteModel = diff(old, new).deleteModel
    val subTreeDeletes = deleteModel.getField("sub_tree_persons") as? SetFieldModel ?: return false
    return subTreeDeletes.values.any { member ->
        val memberEntity = member as? EntityModel ?: return@any false
        val retained = new.findCorrespondingEntity(memberEntity) != null
        retained && memberEntity.fields.values.any { !isKeyField(it) && isCompositionField(it) }
    }
}
