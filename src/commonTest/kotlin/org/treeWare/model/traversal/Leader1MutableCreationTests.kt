package org.treeWare.model.traversal

import kotlinx.coroutines.test.runTest
import org.treeWare.metaModel.addressBookRootEntityFactory
import org.treeWare.model.decodeJsonStringIntoEntity
import org.treeWare.model.encoder.EncodePasswords
import org.treeWare.model.getEncodedJsonString
import kotlin.test.Test
import kotlin.test.assertEquals

private fun defaultTreeJson(): String {
    val root = addressBookRootEntityFactory(null)
    mutableCreationForEach(root, CreationConfig(), DefaultLeader1MutableCreationVisitor())
    return getEncodedJsonString(root, EncodePasswords.NONE)
}

class Leader1MutableCreationTests {
    @Test
    fun `default creation builds a tree that survives an encode decode round-trip`() = runTest {
        val json = defaultTreeJson()
        val fresh = addressBookRootEntityFactory(null)
        decodeJsonStringIntoEntity(json, entity = fresh)
        assertEquals(json, getEncodedJsonString(fresh, EncodePasswords.NONE))
    }

    @Test
    fun `default creation is deterministic`() {
        assertEquals(defaultTreeJson(), defaultTreeJson())
    }
}
