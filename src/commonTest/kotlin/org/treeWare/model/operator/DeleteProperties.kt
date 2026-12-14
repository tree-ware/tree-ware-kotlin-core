package org.treeWare.model.operator

import io.kotest.property.checkAll
import kotlinx.coroutines.test.runTest
import org.treeWare.metaModel.addressBookRootEntityFactory
import org.treeWare.model.copyOf
import org.treeWare.model.core.*
import org.treeWare.model.random.addressBookTrees
import kotlin.test.Test
import kotlin.test.assertTrue

private fun diff(old: EntityModel, new: EntityModel): Difference =
    difference(old, new, ::addressBookRootEntityFactory)

private fun decode(json: String): MutableEntityModel {
    val entity = addressBookRootEntityFactory(null)
    org.treeWare.model.decodeJsonStringIntoEntity(json, entity = entity)
    return entity
}

class DeleteProperties {
    @Test
    fun `delete of merged annotated delete model yields new`() = runTest {
        checkAll(
            iterations = 20,
            addressBookTrees(),
            addressBookTrees()
        ) { old, new ->
            // No ambiguity filter: delete() retains shells, so even pairs
            // retaining emptied entities round-trip exactly. delete() ignores
            // aux, so the annotated request applies directly.
            val forward = diff(old, new)
            val merged = addressBookRootEntityFactory(null)
            union(listOf(old, forward.createModel, forward.updateModel), merged)
            val result = copyOf(merged)
            delete(result, forward.annotateDeleteModel())
            assertTrue(equals(result, new), "old=\n$old\nnew=\n$new\nresult=\n$result")
            assertTrue(equals(new, result))
        }
    }

    @Test
    fun `delete of merged annotated delete model yields new for a dropped set field`() {
        // Random trees never drop whole set fields, so this hand-written
        // pair pins the null-marker round-trip explicitly.
        val old = decode(
            """{
            |  "name": "Test Book",
            |  "persons": [
            |    {
            |      "id": "cc477201-48ec-4367-83a4-7fdbd92f8a6f",
            |      "first_name": "Clark",
            |      "last_name": "Kent"
            |    }
            |  ]
            |}""".trimMargin()
        )
        val new = decode("""{ "name": "Test Book" }""")
        val forward = diff(old, new)
        val merged = addressBookRootEntityFactory(null)
        union(listOf(old, forward.createModel, forward.updateModel), merged)
        val result = copyOf(merged)
        delete(result, forward.annotateDeleteModel())
        assertTrue(equals(result, new))
        assertTrue(equals(new, result))
    }

    @Test
    fun `delete of merged raw delete model yields new without annotation`() = runTest {
        checkAll(iterations = 20, addressBookTrees(), addressBookTrees()) { old, new ->
            // The delete model itself carries an executable shape (stripped
            // keys-only wholesale entities and null deletion markers), so no
            // annotation step is needed and no ambiguity filter applies.
            val forward = diff(old, new)
            val merged = addressBookRootEntityFactory(null)
            union(listOf(old, forward.createModel, forward.updateModel), merged)
            val result = copyOf(merged)
            delete(result, forward.deleteModel)
            assertTrue(equals(result, new), "old=\n$old\nnew=\n$new\nresult=\n$result")
            assertTrue(equals(new, result))
        }
    }

    @Test
    fun `delete is idempotent`() = runTest {
        checkAll(
            iterations = 20,
            addressBookTrees(),
            addressBookTrees()
        ) { a, b ->
            val once = copyOf(a)
            delete(once, b)
            val twice = copyOf(once)
            delete(twice, b)
            assertTrue(equals(once, twice))
            assertTrue(equals(twice, once))
        }
    }

    @Test
    fun `delete only removes, it never adds or updates`() = runTest {
        checkAll(
            iterations = 20,
            addressBookTrees(),
            addressBookTrees()
        ) { a, b ->
            val original = copyOf(a)
            val result = copyOf(a)
            delete(result, b)
            // Everything in the result was already in the original with the
            // same values: diffing the original against the result reports no
            // creations and no updates, only deletions.
            val diffs = diff(original, result)
            assertTrue(diffs.createModel.isEmpty())
            assertTrue(diffs.updateModel.isEmpty())
        }
    }
}
