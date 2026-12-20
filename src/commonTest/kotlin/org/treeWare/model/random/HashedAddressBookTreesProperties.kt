package org.treeWare.model.random

import io.kotest.property.checkAll
import kotlinx.coroutines.test.runTest
import org.treeWare.model.TestCipherV1
import org.treeWare.model.TestHasherV1
import org.treeWare.model.core.MutableEntityModel
import org.treeWare.model.decodeJsonStringIntoEntity
import org.treeWare.model.encoder.EncodePasswords
import org.treeWare.model.getEncodedJsonString
import org.treeWare.model.operator.copy
import org.treeWare.model.operator.difference
import org.treeWare.model.operator.equals
import kotlin.test.Test
import kotlin.test.assertSame
import kotlin.test.assertTrue

class HashedAddressBookTreesProperties {
    @Test
    fun `factory and trees share singleton meta`() = runTest {
        assertSame(
            hashedAddressBookRootEntityMeta,
            hashedAddressBookRootEntityFactory(null).meta,
            "Factory must bind the shared root meta"
        )
        checkAll(iterations = 10, hashedAddressBookTrees()) { tree ->
            assertSame(
                hashedAddressBookRootEntityMeta,
                tree.meta,
                "Generated trees must share the singleton root meta so equals() works"
            )
        }
    }

    @Test
    fun `separately generated hashed trees share meta identity`() = runTest {
        checkAll(
            iterations = 10,
            hashedAddressBookTrees(),
            hashedAddressBookTrees()
        ) { first, second ->
            assertSame(first.meta, second.meta, "Shared helper must preserve meta identity across calls")
            assertSame(
                hashedAddressBookRootEntityMeta,
                first.meta,
                "Generated trees must use the exposed shared root meta"
            )
        }
    }

    @Test
    fun `copy via shared factory is equal`() = runTest {
        checkAll(iterations = 10, hashedAddressBookTrees()) { tree ->
            val copy = hashedAddressBookRootEntityFactory(null)
            copy(tree, copy)
            assertTrue(equals(tree, copy), "Copy via shared factory must equal the original")
        }
    }

    @Test
    fun `hashed encode decode round-trip via shared meta is equal`() = runTest {
        checkAll(iterations = 10, hashedAddressBookTrees()) { tree ->
            val json = getEncodedJsonString(tree, EncodePasswords.HASHED_AND_ENCRYPTED)
            val fresh = MutableEntityModel(hashedAddressBookRootEntityMeta, null)
            decodeJsonStringIntoEntity(json, entity = fresh)
            assertTrue(equals(tree, fresh), "Hashed round-trip via shared meta must preserve equality")
        }
    }

    @Test
    fun `difference with shared factory supports set-request round-trip pattern`() = runTest {
        val hashedConfig = ModelTreeConfig(hasher = TestHasherV1(), cipher = TestCipherV1())
        // Document the problem: per-call addressBookTrees builds a fresh meta-model each time.
        // (No assertion on inequality of content here; just meta identity.)
        checkAll(
            iterations = 5,
            addressBookTrees(hashedConfig),
            addressBookTrees(hashedConfig)
        ) { first, second ->
            // Fresh meta-models must NOT share identity; this is why the shared helper exists.
            assertTrue(first.meta !== second.meta, "Per-call hashed trees build fresh meta-models")
        }
        checkAll(
            iterations = 10,
            hashedAddressBookTrees(),
            hashedAddressBookTrees()
        ) { old, new ->
            val setRequest = difference(old, new, ::hashedAddressBookRootEntityFactory).toSetRequest()
            // The set-request must be buildable from shared-meta trees; response models
            // bound to the same shared meta preserve equals() identity requirements.
            val response = MutableEntityModel(hashedAddressBookRootEntityMeta, null)
            copy(new, response)
            assertTrue(equals(new, response), "Response bound to shared meta must equal the new tree")
            assertTrue(setRequest.meta === hashedAddressBookRootEntityMeta)
        }
    }
}
