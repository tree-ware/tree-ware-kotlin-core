package org.treeWare.model.operator

import io.kotest.property.Arb
import io.kotest.property.Exhaustive
import io.kotest.property.checkAll
import io.kotest.property.exhaustive.boolean
import kotlinx.coroutines.test.runTest
import org.treeWare.metaModel.addressBookRootEntityFactory
import org.treeWare.model.core.MutableElementModel
import org.treeWare.model.core.MutableEntityModel
import org.treeWare.model.encoder.EncodePasswords
import org.treeWare.model.getEncodedJsonString
import org.treeWare.model.random.ModelTreeConfig
import org.treeWare.model.random.modelTree
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private fun addressBookTrees(config: ModelTreeConfig = ModelTreeConfig()): Arb<MutableEntityModel> =
    Arb.modelTree(::addressBookRootEntityFactory, config)

private fun addressBookTrees(includeAssociations: Boolean): Arb<MutableEntityModel> =
    addressBookTrees(ModelTreeConfig(includeAssociations = includeAssociations))

private fun copyTree(tree: MutableEntityModel): MutableEntityModel {
    val clone = addressBookRootEntityFactory(null)
    copy(tree, clone)
    return clone
}

class CopyProperties {
    @Test
    fun `copy produces an equal tree`() = runTest {
        checkAll(Exhaustive.boolean()) { includeAssociations ->
            checkAll(iterations = 20, addressBookTrees(includeAssociations)) { tree ->
                val clone = copyTree(tree)
                assertTrue(equals(tree, clone))
                assertTrue(equals(clone, tree))
            }
        }
    }

    @Test
    fun `copy preserves encoded JSON`() = runTest {
        checkAll(Exhaustive.boolean()) { includeAssociations ->
            checkAll(iterations = 20, addressBookTrees(includeAssociations)) { tree ->
                val clone = copyTree(tree)
                assertEquals(
                    getEncodedJsonString(tree, EncodePasswords.ALL),
                    getEncodedJsonString(clone, EncodePasswords.ALL)
                )
            }
        }
    }

    @Test
    fun `copy of a copy is equal to the original`() = runTest {
        checkAll(Exhaustive.boolean()) { includeAssociations ->
            checkAll(iterations = 10, addressBookTrees(includeAssociations)) { tree ->
                val first = copyTree(tree)
                val second = copyTree(first)
                assertTrue(equals(tree, first))
                assertTrue(equals(first, second))
                assertTrue(equals(tree, second))
            }
        }
    }

    @Test
    fun `copy is a deep copy detached from the original`() = runTest {
        checkAll(Exhaustive.boolean()) { includeAssociations ->
            checkAll(iterations = 20, addressBookTrees(includeAssociations)) { tree ->
                if (tree.isEmpty()) return@checkAll
                val originalJson = getEncodedJsonString(tree, EncodePasswords.ALL)
                val clone = copyTree(tree)
                clone.detachAllFields()
                assertTrue(clone.isEmpty())
                // The original is unchanged by mutating the copy.
                assertEquals(originalJson, getEncodedJsonString(tree, EncodePasswords.ALL))
                assertFalse(equals(tree, clone))
                assertFalse(equals(clone, tree))
            }
        }
    }

    @Test
    fun `mutating the original after copy leaves the copy unchanged`() = runTest {
        checkAll(Exhaustive.boolean()) { includeAssociations ->
            checkAll(iterations = 20, addressBookTrees(includeAssociations)) { tree ->
                if (tree.isEmpty()) return@checkAll
                val clone = copyTree(tree)
                val cloneJson = getEncodedJsonString(clone, EncodePasswords.ALL)
                tree.detachAllFields()
                assertTrue(tree.isEmpty())
                // The copy is unchanged by mutating the original.
                assertEquals(cloneJson, getEncodedJsonString(clone, EncodePasswords.ALL))
                assertFalse(equals(tree, clone))
                assertFalse(equals(clone, tree))
            }
        }
    }

    @Test
    fun `copy preserves emptiness`() = runTest {
        checkAll(Exhaustive.boolean()) { includeAssociations ->
            checkAll(iterations = 20, addressBookTrees(includeAssociations)) { tree ->
                val clone = copyTree(tree)
                assertEquals(tree.isEmpty(), clone.isEmpty())
            }
        }
    }

    @Test
    fun `copy with mismatched element types throws`() = runTest {
        checkAll(Exhaustive.boolean()) { includeAssociations ->
            checkAll(iterations = 20, addressBookTrees(includeAssociations)) { tree ->
                if (tree.fields.isEmpty()) return@checkAll
                val field = tree.fields.values.first() as MutableElementModel
                assertFailsWith<IllegalArgumentException> {
                    copy(tree, field)
                }
            }
        }
    }
}
