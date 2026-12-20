package org.treeWare.model.random

import io.kotest.common.ExperimentalKotest
import io.kotest.property.PropTestConfig
import io.kotest.property.checkAll
import kotlinx.coroutines.test.runTest
import org.treeWare.metaModel.addressBookRootEntityMeta
import org.treeWare.model.TestCipherV1
import org.treeWare.model.TestHasherV1
import org.treeWare.model.core.EntityModel
import org.treeWare.model.core.MutableEntityModel
import org.treeWare.model.core.Password1wayModel
import org.treeWare.model.core.Password2wayModel
import org.treeWare.model.decodeJsonStringIntoEntity
import org.treeWare.model.encoder.EncodePasswords
import org.treeWare.model.getEncodedJsonString
import org.treeWare.model.traversal.AbstractLeader1ModelVisitor
import org.treeWare.model.traversal.TraversalAction
import org.treeWare.model.traversal.forEach
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private fun encode(tree: EntityModel): String =
    getEncodedJsonString(tree, EncodePasswords.NONE)

private val hashedTreesConfig = ModelTreeConfig(hasher = TestHasherV1(), cipher = TestCipherV1())

private fun encodeHashed(tree: EntityModel): String =
    getEncodedJsonString(tree, EncodePasswords.HASHED_AND_ENCRYPTED)

class RandomModelTreeProperties {
    @Test
    fun `generated trees survive an encode decode round-trip`() = runTest {
        checkAll(iterations = 10, addressBookTrees()) { tree ->
            val json = encode(tree)
            val fresh = MutableEntityModel(addressBookRootEntityMeta, null)
            decodeJsonStringIntoEntity(json, entity = fresh)
            assertEquals(json, encode(fresh))
        }
    }

    @Test
    fun `hashed trees survive a hashed encode decode round-trip`() = runTest {
        checkAll(iterations = 10, addressBookTrees(hashedTreesConfig)) { tree ->
            val json = encodeHashed(tree)
            val fresh = MutableEntityModel(addressBookRootEntityMeta, null)
            decodeJsonStringIntoEntity(json, entity = fresh)
            assertEquals(json, encodeHashed(fresh))
        }
    }

    @Test
    fun `codec-configured trees contain only hashed and encrypted passwords`() = runTest {
        var sawPassword = false
        checkAll(iterations = 10, addressBookTrees(hashedTreesConfig)) { tree ->
            forEach(
                tree,
                object : AbstractLeader1ModelVisitor<TraversalAction>(TraversalAction.CONTINUE) {
                    override fun visitPassword1way(leaderValue1: Password1wayModel): TraversalAction {
                        sawPassword = true
                        assertNull(leaderValue1.unhashed)
                        assertNotNull(leaderValue1.hashed)
                        assertEquals(1, leaderValue1.hashVersion)
                        return TraversalAction.CONTINUE
                    }

                    override fun visitPassword2way(leaderValue1: Password2wayModel): TraversalAction {
                        sawPassword = true
                        assertNull(leaderValue1.unencrypted)
                        assertNotNull(leaderValue1.encrypted)
                        assertEquals(1, leaderValue1.cipherVersion)
                        return TraversalAction.CONTINUE
                    }
                },
                false
            )
        }
        assertTrue(sawPassword, "Expected at least one password value across sampled trees")
    }

    @Test
    fun `trees without codecs contain only unhashed and unencrypted passwords`() = runTest {
        var sawPassword = false
        checkAll(iterations = 10, addressBookTrees()) { tree ->
            forEach(
                tree,
                object : AbstractLeader1ModelVisitor<TraversalAction>(TraversalAction.CONTINUE) {
                    override fun visitPassword1way(leaderValue1: Password1wayModel): TraversalAction {
                        sawPassword = true
                        assertNotNull(leaderValue1.unhashed)
                        assertNull(leaderValue1.hashed)
                        assertEquals(0, leaderValue1.hashVersion)
                        return TraversalAction.CONTINUE
                    }

                    override fun visitPassword2way(leaderValue1: Password2wayModel): TraversalAction {
                        sawPassword = true
                        assertNotNull(leaderValue1.unencrypted)
                        assertNull(leaderValue1.encrypted)
                        assertEquals(0, leaderValue1.cipherVersion)
                        return TraversalAction.CONTINUE
                    }
                },
                false
            )
        }
        assertTrue(sawPassword, "Expected at least one password value across sampled trees")
    }

    @OptIn(ExperimentalKotest::class)
    @Test
    fun `same seed generates identical trees`() = runTest {
        val config = PropTestConfig(seed = 123456789L, iterations = 5)
        val first = mutableListOf<String>()
        checkAll(config, addressBookTrees()) { tree -> first.add(encode(tree)) }
        val second = mutableListOf<String>()
        checkAll(config, addressBookTrees()) { tree -> second.add(encode(tree)) }
        assertEquals(first, second)
    }
}
