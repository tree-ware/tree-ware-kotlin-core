package org.treeWare.model.operator

import io.kotest.property.checkAll
import kotlinx.coroutines.test.runTest
import org.treeWare.metaModel.addressBookRootEntityFactory
import org.treeWare.model.copyOf
import org.treeWare.model.core.*
import org.treeWare.model.operator.set.InMemorySetDelegate
import org.treeWare.model.random.addressBookTrees
import kotlin.test.Test
import kotlin.test.assertTrue

private fun diff(old: EntityModel, new: EntityModel): Difference =
    difference(old, new, ::addressBookRootEntityFactory)

class PatchProperties {
    @Test
    fun `patch equals set with toSetRequest`() = runTest {
        checkAll(
            iterations = 20,
            addressBookTrees(),
            addressBookTrees()
        ) { old, new ->
            val forward = diff(old, new)
            val viaPatch = copyOf(old)
            patch(viaPatch, forward)
            val viaSet = copyOf(old)
            val setResponse = set(forward.toSetRequest(), InMemorySetDelegate(viaSet), null)
            assertTrue(setResponse.isOk(), "set() failed: $setResponse")
            assertTrue(equals(viaPatch, viaSet), "old=\n$old\nnew=\n$new\nviaPatch=\n$viaPatch\nviaSet=\n$viaSet")
            assertTrue(equals(viaSet, viaPatch))
        }
    }

    @Test
    fun `patch yields new tree`() = runTest {
        checkAll(
            iterations = 20,
            addressBookTrees(),
            addressBookTrees()
        ) { old, new ->
            val forward = diff(old, new)
            val patched = copyOf(old)
            patch(patched, forward)
            assertTrue(equals(patched, new), "old=\n$old\nnew=\n$new\npatched=\n$patched")
            assertTrue(equals(new, patched))
        }
    }

    @Test
    fun `patch with empty difference leaves tree unchanged`() = runTest {
        checkAll(iterations = 20, addressBookTrees()) { tree ->
            val noChange = diff(tree, tree)
            val patched = copyOf(tree)
            patch(patched, noChange)
            assertTrue(equals(patched, tree))
            assertTrue(equals(tree, patched))
        }
    }
}
