package org.treeWare.model.random

import io.kotest.common.ExperimentalKotest
import io.kotest.property.PropTestConfig
import io.kotest.property.checkAll
import kotlinx.coroutines.test.runTest
import org.treeWare.metaModel.addressBookRootEntityMeta
import org.treeWare.model.TestCipherV1
import org.treeWare.model.TestHasherV1
import org.treeWare.model.core.MutableEntityModel
import org.treeWare.model.core.MutablePassword1wayModel
import org.treeWare.model.core.MutablePassword2wayModel
import org.treeWare.model.decodeJsonStringIntoEntity
import org.treeWare.model.encoder.EncodePasswords
import org.treeWare.model.getEncodedJsonString
import org.treeWare.model.traversal.AbstractLeader1MutableModelVisitor
import org.treeWare.model.traversal.TraversalAction
import org.treeWare.model.traversal.mutableForEach
import org.treeWare.model.traversal.setSizeRange
import org.treeWare.model.traversal.stringLengthRange
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private fun encode(tree: MutableEntityModel): String =
    getEncodedJsonString(tree, EncodePasswords.NONE)

private val hashedTreesConfig = ModelTreeConfig(hasher = TestHasherV1(), cipher = TestCipherV1())

private fun encodeHashed(tree: MutableEntityModel): String =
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
            mutableForEach(
                tree,
                object : AbstractLeader1MutableModelVisitor<TraversalAction>(TraversalAction.CONTINUE) {
                    override fun visitMutablePassword1way(leaderValue1: MutablePassword1wayModel): TraversalAction {
                        sawPassword = true
                        assertNull(leaderValue1.unhashed)
                        assertNotNull(leaderValue1.hashed)
                        assertEquals(1, leaderValue1.hashVersion)
                        return TraversalAction.CONTINUE
                    }

                    override fun visitMutablePassword2way(leaderValue1: MutablePassword2wayModel): TraversalAction {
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
            mutableForEach(
                tree,
                object : AbstractLeader1MutableModelVisitor<TraversalAction>(TraversalAction.CONTINUE) {
                    override fun visitMutablePassword1way(leaderValue1: MutablePassword1wayModel): TraversalAction {
                        sawPassword = true
                        assertNotNull(leaderValue1.unhashed)
                        assertNull(leaderValue1.hashed)
                        assertEquals(0, leaderValue1.hashVersion)
                        return TraversalAction.CONTINUE
                    }

                    override fun visitMutablePassword2way(leaderValue1: MutablePassword2wayModel): TraversalAction {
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

class ModelTreeRangeHelpersTests {
    @Test
    fun `string length ranges honor constraints`() {
        assertEquals(0..32, stringLengthRange(null, null))
        assertEquals(2..5, stringLengthRange(2u, 5u))
        assertEquals(10..10, stringLengthRange(10u, 5u))
    }

    @Test
    fun `set size ranges honor constraints and config cap`() {
        assertEquals(1..3, setSizeRange(null, null, 3))
        assertEquals(2..3, setSizeRange(2u, 100u, 3))
        assertEquals(0..0, setSizeRange(0u, 0u, 3))
    }
}
