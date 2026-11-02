package org.treeWare.property

import io.kotest.property.Arb
import io.kotest.property.checkAll
import kotlinx.coroutines.test.runTest
import org.treeWare.metaModel.validation.ELEMENT_NAME_REGEX
import org.treeWare.metaModel.validation.PACKAGE_NAME_REGEX
import kotlin.test.Test
import kotlin.test.assertTrue

class TreeWareArbsProperties {
    @Test
    fun `element names match ELEMENT_NAME_REGEX`() = runTest {
        checkAll(iterations = 200, Arb.elementName()) { name ->
            assertTrue(ELEMENT_NAME_REGEX.matches(name), "Element name does not match regex: $name")
        }
    }

    @Test
    fun `package names match PACKAGE_NAME_REGEX`() = runTest {
        checkAll(iterations = 200, Arb.packageName()) { name ->
            assertTrue(PACKAGE_NAME_REGEX.matches(name), "Package name does not match regex: $name")
        }
    }
}
