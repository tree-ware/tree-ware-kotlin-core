package org.treeWare.metaModel.validation

import io.kotest.property.Arb
import io.kotest.property.arbitrary.int
import io.kotest.property.checkAll
import kotlinx.coroutines.test.runTest
import org.treeWare.metaModel.ValidatedMetaModel
import org.treeWare.metaModel.addressBookRootEntityFactory
import org.treeWare.metaModel.newMetaModelFromJsonStrings
import org.treeWare.metaModel.newTestMetaModelJson
import org.treeWare.metaModel.testMetaModelCommonPackageJson
import org.treeWare.metaModel.testMetaModelCommonRootJson
import org.treeWare.property.elementName
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

private fun newTestMetaModel(testPackageJson: String): ValidatedMetaModel = newMetaModelFromJsonStrings(
    listOf(newTestMetaModelJson(testMetaModelCommonRootJson, testMetaModelCommonPackageJson, testPackageJson)),
    false,
    null,
    null,
    ::addressBookRootEntityFactory,
    emptyList(),
    true
)

private fun enumerationPackageJson(enumerationName: String, numbers: List<Int>): String {
    val values = numbers.mapIndexed { index, number ->
        """
        |        {
        |          "name": "test_value_$index",
        |          "number": $number
        |        }""".trimMargin()
    }.joinToString(",\n")
    return """
        |{
        |  "name": "org.tree_ware.test.main",
        |  "enumerations": [
        |    {
        |      "name": "$enumerationName",
        |      "values": [
        |$values
        |      ]
        |    }
        |  ]
        |}
    """.trimMargin()
}

class NumberValidationProperties {
    @Test
    fun `first enumeration value number must be zero`() = runTest {
        checkAll(iterations = 25, Arb.int(1..1000)) { firstNumber ->
            val testPackageJson = enumerationPackageJson("test_enumeration", listOf(firstNumber))
            val (metaModel, metaModelErrors) = newTestMetaModel(testPackageJson)
            assertNull(metaModel)
            val expectedErrors = listOf(
                "First Enumeration number $firstNumber is invalid " +
                    "for /org.tree_ware.test.main/test_enumeration/test_value_0"
            )
            assertEquals(expectedErrors.joinToString("\n"), metaModelErrors.joinToString("\n"))
        }
    }

    @Test
    fun `sequential enumeration numbers from zero are valid`() = runTest {
        checkAll(iterations = 25, Arb.int(0..8), Arb.elementName()) { lastNumber, enumerationName ->
            val testPackageJson = enumerationPackageJson(enumerationName, (0..lastNumber).toList())
            val (metaModel, metaModelErrors) = newTestMetaModel(testPackageJson)
            assertNotNull(metaModel)
            assertEquals(emptyList<String>(), metaModelErrors)
        }
    }

    @Test
    fun `repeated enumeration numbers are rejected`() = runTest {
        checkAll(iterations = 25, Arb.int(0..8)) { duplicate ->
            val numbers = (0..duplicate).toList() + duplicate
            val testPackageJson = enumerationPackageJson("test_enumeration", numbers)
            val (metaModel, metaModelErrors) = newTestMetaModel(testPackageJson)
            assertNull(metaModel)
            val expectedErrors = listOf(
                "Enumeration number $duplicate is a duplicate " +
                    "for /org.tree_ware.test.main/test_enumeration/test_value_${duplicate + 1}"
            )
            assertEquals(expectedErrors.joinToString("\n"), metaModelErrors.joinToString("\n"))
        }
    }
}
