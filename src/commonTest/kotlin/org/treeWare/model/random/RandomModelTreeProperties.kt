package org.treeWare.model.random

import io.kotest.common.ExperimentalKotest
import io.kotest.property.Arb
import io.kotest.property.PropTestConfig
import io.kotest.property.checkAll
import kotlinx.coroutines.test.runTest
import org.treeWare.metaModel.addressBookRootEntityFactory
import org.treeWare.metaModel.addressBookRootEntityMeta
import org.treeWare.model.core.MutableEntityModel
import org.treeWare.model.decodeJsonStringIntoEntity
import org.treeWare.model.encoder.EncodePasswords
import org.treeWare.model.getEncodedJsonString
import kotlin.test.Test
import kotlin.test.assertEquals

private fun addressBookTrees(config: ModelTreeConfig = ModelTreeConfig()): Arb<MutableEntityModel> =
    Arb.modelTree(addressBookRootEntityMeta, ::addressBookRootEntityFactory, config)

private fun encode(tree: MutableEntityModel): String =
    getEncodedJsonString(tree, EncodePasswords.NONE)

private fun decodeClean(json: String) {
    val fresh = MutableEntityModel(addressBookRootEntityMeta, null)
    decodeJsonStringIntoEntity(json, entity = fresh)
}

class RandomModelTreeProperties {
    @Test
    fun `generated trees decode without errors`() = runTest {
        checkAll(iterations = 10, addressBookTrees()) { tree ->
            decodeClean(encode(tree))
        }
    }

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
    fun `generated trees with associations decode without errors`() = runTest {
        checkAll(iterations = 5, addressBookTrees(ModelTreeConfig(includeAssociations = true))) { tree ->
            decodeClean(encode(tree))
        }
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
