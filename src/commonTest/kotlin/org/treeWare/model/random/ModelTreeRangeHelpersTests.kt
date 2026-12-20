package org.treeWare.model.random

import org.treeWare.model.traversal.setSizeRange
import org.treeWare.model.traversal.stringLengthRange
import kotlin.test.Test
import kotlin.test.assertEquals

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
