package org.treeWare.model.operator.set

import org.treeWare.metaModel.addressBookRootEntityFactory
import org.treeWare.model.assertMatchesJsonString
import org.treeWare.model.core.MutableEntityModel
import org.treeWare.model.decodeJsonStringIntoEntity
import org.treeWare.model.decoder.stateMachine.MultiAuxDecodingStateMachineFactory
import org.treeWare.model.encoder.EncodePasswords
import org.treeWare.model.operator.ErrorCode
import org.treeWare.model.operator.Response
import org.treeWare.model.operator.set
import org.treeWare.model.operator.validateSet
import org.treeWare.model.operator.set.aux.SET_AUX_NAME
import org.treeWare.model.operator.set.aux.SetAuxStateMachine
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

private val auxDecodingFactory = MultiAuxDecodingStateMachineFactory(SET_AUX_NAME to { SetAuxStateMachine(it) })

private const val CLARK_ID = "cc477201-48ec-4367-83a4-7fdbd92f8a6f"
private const val LOIS_ID = "a8aacf55-7810-4b43-afe5-4344f25435fd"

class InMemorySetDelegateTests {
    @Test
    fun `create must add root fields, single entities and set entities`() {
        val inMemoryRoot = addressBookRootEntityFactory(null)
        val response = applySet(
            inMemoryRoot,
            """
            |{
            |  "set_": "update",
            |  "name": "Super Heroes",
            |  "settings": {
            |    "set_": "create",
            |    "last_name_first": true,
            |    "encrypt_hero_name": false
            |  },
            |  "persons": [
            |    {
            |      "set_": "create",
            |      "id": "$CLARK_ID",
            |      "first_name": "Clark",
            |      "last_name": "Kent"
            |    }
            |  ],
            |  "groups": [
            |    {
            |      "set_": "create",
            |      "name": "DC",
            |      "sub_groups": [
            |        {
            |          "set_": "create",
            |          "name": "Superman"
            |        }
            |      ]
            |    }
            |  ]
            |}
            """.trimMargin()
        )
        assertIs<Response.Success>(response)

        val expectedJson = """
            |{
            |  "name": "Super Heroes",
            |  "settings": {
            |    "last_name_first": true,
            |    "encrypt_hero_name": false
            |  },
            |  "persons": [
            |    {
            |      "id": "$CLARK_ID",
            |      "first_name": "Clark",
            |      "last_name": "Kent"
            |    }
            |  ],
            |  "groups": [
            |    {
            |      "name": "DC",
            |      "sub_groups": [
            |        {
            |          "name": "Superman"
            |        }
            |      ]
            |    }
            |  ]
            |}
        """.trimMargin()
        assertMatchesJsonString(inMemoryRoot, expectedJson, EncodePasswords.NONE)
    }

    @Test
    fun `update must merge fields and leave other fields intact`() {
        val inMemoryRoot = newInMemoryRoot(
            """
            |{
            |  "name": "Super Heroes",
            |  "persons": [
            |    {
            |      "id": "$CLARK_ID",
            |      "first_name": "Clark",
            |      "last_name": "Kent"
            |    }
            |  ]
            |}
            """.trimMargin()
        )

        val response = applySet(
            inMemoryRoot,
            """
            |{
            |  "persons": [
            |    {
            |      "set_": "update",
            |      "id": "$CLARK_ID",
            |      "hero_name": "Superman"
            |    }
            |  ]
            |}
            """.trimMargin()
        )
        assertIs<Response.Success>(response)

        val expectedJson = """
            |{
            |  "name": "Super Heroes",
            |  "persons": [
            |    {
            |      "id": "$CLARK_ID",
            |      "first_name": "Clark",
            |      "last_name": "Kent",
            |      "hero_name": "Superman"
            |    }
            |  ]
            |}
        """.trimMargin()
        assertMatchesJsonString(inMemoryRoot, expectedJson, EncodePasswords.NONE)
    }

    @Test
    fun `create must fail for duplicate entities`() {
        val inMemoryRoot = addressBookRootEntityFactory(null)
        val createJson = """
            |{
            |  "persons": [
            |    {
            |      "set_": "create",
            |      "id": "$CLARK_ID",
            |      "first_name": "Clark"
            |    }
            |  ]
            |}
        """.trimMargin()
        assertIs<Response.Success>(applySet(inMemoryRoot, createJson))

        val response = applySet(inMemoryRoot, createJson)
        assertSetError(response, "/persons/$CLARK_ID", "already exists")

        // The failed duplicate create must leave the in-memory root unchanged.
        val expectedJson = """
            |{
            |  "persons": [
            |    {
            |      "id": "$CLARK_ID",
            |      "first_name": "Clark"
            |    }
            |  ]
            |}
        """.trimMargin()
        assertMatchesJsonString(inMemoryRoot, expectedJson, EncodePasswords.NONE)
    }

    @Test
    fun `create must fail for duplicate single entities`() {
        val inMemoryRoot = addressBookRootEntityFactory(null)
        val createJson = """
            |{
            |  "settings": {
            |    "set_": "create",
            |    "last_name_first": true
            |  }
            |}
        """.trimMargin()
        assertIs<Response.Success>(applySet(inMemoryRoot, createJson))

        val response = applySet(inMemoryRoot, createJson)
        assertSetError(response, "/settings", "already exists")

        // The failed duplicate create must leave the in-memory root unchanged.
        val expectedJson = """
            |{
            |  "settings": {
            |    "last_name_first": true
            |  }
            |}
        """.trimMargin()
        assertMatchesJsonString(inMemoryRoot, expectedJson, EncodePasswords.NONE)
    }

    @Test
    fun `update must fail for missing entities`() {
        val inMemoryRoot = newInMemoryRoot("{}")
        val response = applySet(
            inMemoryRoot,
            """
            |{
            |  "persons": [
            |    {
            |      "set_": "update",
            |      "id": "$CLARK_ID",
            |      "first_name": "Clark"
            |    }
            |  ]
            |}
            """.trimMargin()
        )
        assertSetError(response, "/persons/$CLARK_ID", "not found")

        val missingSettingsResponse = applySet(
            inMemoryRoot,
            """
            |{
            |  "settings": {
            |    "set_": "update",
            |    "last_name_first": true
            |  }
            |}
            """.trimMargin()
        )
        assertSetError(missingSettingsResponse, "/settings", "not found")

        // The failed updates must leave the in-memory root empty.
        assertMatchesJsonString(inMemoryRoot, "{}", EncodePasswords.NONE)
    }

    @Test
    fun `create must fail when the parent entity is missing`() {
        val inMemoryRoot = newInMemoryRoot("{}")
        val response = applySet(
            inMemoryRoot,
            """
            |{
            |  "groups": [
            |    {
            |      "name": "DC",
            |      "sub_groups": [
            |        {
            |          "set_": "create",
            |          "name": "Superman"
            |        }
            |      ]
            |    }
            |  ]
            |}
            """.trimMargin()
        )
        // The sub-group is created, but its parent group "DC" is neither in the
        // request (no set_ aux) nor in the in-memory-root model.
        assertSetError(response, "/groups/DC/sub_groups/Superman", "parent entity not found")

        // The failed create must leave the in-memory root empty.
        assertMatchesJsonString(inMemoryRoot, "{}", EncodePasswords.NONE)
    }

    @Test
    fun `delete must remove set entities and be idempotent`() {
        val inMemoryRoot = newInMemoryRoot(
            """
            |{
            |  "persons": [
            |    {
            |      "id": "$CLARK_ID",
            |      "first_name": "Clark"
            |    },
            |    {
            |      "id": "$LOIS_ID",
            |      "first_name": "Lois"
            |    }
            |  ]
            |}
            """.trimMargin()
        )

        val deleteResponse = applySet(
            inMemoryRoot,
            """
            |{
            |  "persons": [
            |    {
            |      "set_": "delete",
            |      "id": "$CLARK_ID"
            |    }
            |  ]
            |}
            """.trimMargin()
        )
        assertIs<Response.Success>(deleteResponse)
        val expectedJson = """
            |{
            |  "persons": [
            |    {
            |      "id": "$LOIS_ID",
            |      "first_name": "Lois"
            |    }
            |  ]
            |}
        """.trimMargin()
        assertMatchesJsonString(inMemoryRoot, expectedJson, EncodePasswords.NONE)

        // Deleting an already-deleted entity is a no-op.
        val repeatDeleteResponse = applySet(
            inMemoryRoot,
            """
            |{
            |  "persons": [
            |    {
            |      "set_": "delete",
            |      "id": "$CLARK_ID"
            |    }
            |  ]
            |}
            """.trimMargin()
        )
        assertIs<Response.Success>(repeatDeleteResponse)
        assertMatchesJsonString(inMemoryRoot, expectedJson, EncodePasswords.NONE)
    }

    @Test
    fun `delete must detach single entities and be idempotent`() {
        val inMemoryRoot = newInMemoryRoot(
            """
            |{
            |  "settings": {
            |    "last_name_first": true
            |  }
            |}
            """.trimMargin()
        )

        val deleteResponse = applySet(
            inMemoryRoot,
            """
            |{
            |  "settings": {
            |    "set_": "delete"
            |  }
            |}
            """.trimMargin()
        )
        assertIs<Response.Success>(deleteResponse)
        assertMatchesJsonString(inMemoryRoot, "{}", EncodePasswords.NONE)

        val repeatDeleteResponse = applySet(
            inMemoryRoot,
            """
            |{
            |  "settings": {
            |    "set_": "delete"
            |  }
            |}
            """.trimMargin()
        )
        assertIs<Response.Success>(repeatDeleteResponse)
        assertMatchesJsonString(inMemoryRoot, "{}", EncodePasswords.NONE)
    }

    @Test
    fun `delete must remove nested entities and the emptied parent`() {
        val inMemoryRoot = newInMemoryRoot(
            """
            |{
            |  "groups": [
            |    {
            |      "name": "DC",
            |      "sub_groups": [
            |        {
            |          "name": "Superman"
            |        }
            |      ]
            |    }
            |  ]
            |}
            """.trimMargin()
        )

        // The nested sub-group is removed by its own keys-only DELETE, which
        // empties the parent, so the parent is removed whole as well: a
        // subtree is only deleted when the request explicitly empties it.
        val deleteResponse = applySet(
            inMemoryRoot,
            """
            |{
            |  "groups": [
            |    {
            |      "set_": "delete",
            |      "name": "DC",
            |      "sub_groups": [
            |        {
            |          "set_": "delete",
            |          "name": "Superman"
            |        }
            |      ]
            |    }
            |  ]
            |}
            """.trimMargin()
        )
        assertIs<Response.Success>(deleteResponse)
        val expectedJson = """
            |{
            |  "groups": []
            |}
        """.trimMargin()
        assertMatchesJsonString(inMemoryRoot, expectedJson, EncodePasswords.NONE)
    }

    @Test
    fun `delete must fail when a keys-only delete leaves composition children`() {
        val inMemoryRoot = newInMemoryRoot(
            """
            |{
            |  "groups": [
            |    {
            |      "name": "DC",
            |      "sub_groups": [
            |        {
            |          "name": "Superman"
            |        }
            |      ]
            |    }
            |  ]
            |}
            """.trimMargin()
        )

        // The sparse keys-only DELETE names the group but does not empty its
        // subtree, so the delete fails and nothing is deleted (mirroring the
        // MySQL foreign-key rejection of a parent-row delete with leftover
        // child rows).
        val deleteResponse = applySet(
            inMemoryRoot,
            """
            |{
            |  "groups": [
            |    {
            |      "set_": "delete",
            |      "name": "DC"
            |    }
            |  ]
            |}
            """.trimMargin()
        )
        assertSetError(deleteResponse, "/groups/DC", "has children or source entity")
        val expectedJson = """
            |{
            |  "groups": [
            |    {
            |      "name": "DC",
            |      "sub_groups": [
            |        {
            |          "name": "Superman"
            |        }
            |      ]
            |    }
            |  ]
            |}
        """.trimMargin()
        assertMatchesJsonString(inMemoryRoot, expectedJson, EncodePasswords.NONE)
    }

    @Test
    fun `delete must fail when an explicit delete omits a composition child`() {
        val inMemoryRoot = newInMemoryRoot(
            """
            |{
            |  "groups": [
            |    {
            |      "name": "DC",
            |      "sub_groups": [
            |        {
            |          "name": "Superman"
            |        },
            |        {
            |          "name": "Batman"
            |        }
            |      ]
            |    }
            |  ]
            |}
            """.trimMargin()
        )

        // Superman is listed but Batman is not, so the request does not empty
        // the subtree and the delete of DC fails. Unlike the MySQL delegate
        // (which rolls the whole transaction back), the in-memory delegate
        // has no transaction: Superman's bottoms-up delete is already applied
        // when DC fails.
        val deleteResponse = applySet(
            inMemoryRoot,
            """
            |{
            |  "groups": [
            |    {
            |      "set_": "delete",
            |      "name": "DC",
            |      "sub_groups": [
            |        {
            |          "set_": "delete",
            |          "name": "Superman"
            |        }
            |      ]
            |    }
            |  ]
            |}
            """.trimMargin()
        )
        assertSetError(deleteResponse, "/groups/DC", "has children or source entity")
        val expectedJson = """
            |{
            |  "groups": [
            |    {
            |      "name": "DC",
            |      "sub_groups": [
            |        {
            |          "name": "Batman"
            |        }
            |      ]
            |    }
            |  ]
            |}
        """.trimMargin()
        assertMatchesJsonString(inMemoryRoot, expectedJson, EncodePasswords.NONE)
    }

    @Test
    fun `delete must remove the whole subtree when delete is repeated on every entity`() {
        // The explicit subtree-delete shape (every entity marked `delete`,
        // keys-only leaves) is accepted by `validateSet`.
        // Keys-only entities are removed whole, and entities emptied by the
        // listed deletions are removed whole as well: a subtree is only
        // deleted when the request explicitly empties it. Unlike `delete()`,
        // which retains shells, `set()` removes fully-emptied entities.
        val inMemoryRoot = newInMemoryRoot(
            """
            |{
            |  "name": "Super Heroes",
            |  "persons": [
            |    {
            |      "id": "$CLARK_ID",
            |      "first_name": "Clark",
            |      "last_name": "Kent"
            |    }
            |  ],
            |  "groups": [
            |    {
            |      "name": "DC",
            |      "sub_groups": [
            |        {
            |          "name": "Superman"
            |        }
            |      ]
            |    }
            |  ]
            |}
            """.trimMargin()
        )
        val requestJson = """
            |{
            |  "set_": "delete",
            |  "persons": [
            |    {
            |      "set_": "delete",
            |      "id": "$CLARK_ID"
            |    }
            |  ],
            |  "groups": [
            |    {
            |      "set_": "delete",
            |      "name": "DC",
            |      "sub_groups": [
            |        {
            |          "set_": "delete",
            |          "name": "Superman"
            |        }
            |      ]
            |    }
            |  ]
            |}
        """.trimMargin()
        val request = addressBookRootEntityFactory(null)
        decodeJsonStringIntoEntity(
            requestJson,
            multiAuxDecodingStateMachineFactory = auxDecodingFactory,
            entity = request
        )
        assertTrue(validateSet(request).isEmpty(), "Explicit subtree delete must be valid")
        val deleteResponse = set(request, InMemorySetDelegate(inMemoryRoot), null)
        assertIs<Response.Success>(deleteResponse)
        val expectedJson = """
            |{
            |  "name": "Super Heroes",
            |  "persons": [],
            |  "groups": []
            |}
        """.trimMargin()
        assertMatchesJsonString(inMemoryRoot, expectedJson, EncodePasswords.NONE)
    }

    @Test
    fun `delete must clear the root entity`() {
        val inMemoryRoot = newInMemoryRoot(
            """
            |{
            |  "name": "Super Heroes"
            |}
            """.trimMargin()
        )

        val deleteResponse = applySet(inMemoryRoot, """{ "set_": "delete" }""")
        assertIs<Response.Success>(deleteResponse)
        assertMatchesJsonString(inMemoryRoot, "{}", EncodePasswords.NONE)
    }

    @Test
    fun `delete must fail when an empty root delete leaves composition children`() {
        val inMemoryRoot = newInMemoryRoot(
            """
            |{
            |  "name": "Super Heroes",
            |  "groups": [
            |    {
            |      "name": "DC",
            |      "sub_groups": [
            |        {
            |          "name": "Superman"
            |        }
            |      ]
            |    }
            |  ]
            |}
            """.trimMargin()
        )

        // Like any other subtree, the root is only emptied when the request
        // explicitly empties it: a bare empty root delete names the tree
        // itself but lists nothing, so it fails on the leftover composition
        // content instead of wiping the tree.
        val deleteResponse = applySet(inMemoryRoot, """{ "set_": "delete" }""")
        assertSetError(deleteResponse, "/", "has children or source entity")
        val expectedJson = """
            |{
            |  "name": "Super Heroes",
            |  "groups": [
            |    {
            |      "name": "DC",
            |      "sub_groups": [
            |        {
            |          "name": "Superman"
            |        }
            |      ]
            |    }
            |  ]
            |}
        """.trimMargin()
        assertMatchesJsonString(inMemoryRoot, expectedJson, EncodePasswords.NONE)
    }

    @Test
    fun `delete must wipe the root only when the request explicitly empties all compositions`() {
        val inMemoryRoot = newInMemoryRoot(
            """
            |{
            |  "name": "Super Heroes",
            |  "groups": [
            |    {
            |      "name": "DC",
            |      "sub_groups": [
            |        {
            |          "name": "Superman"
            |        }
            |      ]
            |    }
            |  ]
            |}
            """.trimMargin()
        )

        // Every stored composition is listed for deletion bottom-up and the
        // stored single is marked for deletion, so the request explicitly
        // empties the tree: the delete succeeds and only the never-removed
        // root shell remains (the emptied set field is retained).
        val deleteResponse = applySet(
            inMemoryRoot,
            """
            |{
            |  "set_": "delete",
            |  "name__set_": "delete",
            |  "name": "Super Heroes",
            |  "groups": [
            |    {
            |      "set_": "delete",
            |      "name": "DC",
            |      "sub_groups": [
            |        {
            |          "set_": "delete",
            |          "name": "Superman"
            |        }
            |      ]
            |    }
            |  ]
            |}
            """.trimMargin()
        )
        assertIs<Response.Success>(deleteResponse)
        val expectedJson = """
            |{
            |  "groups": []
            |}
        """.trimMargin()
        assertMatchesJsonString(inMemoryRoot, expectedJson, EncodePasswords.NONE)
    }

    @Test
    fun `delete must retain compositions when a root request only detaches marked singles`() {
        val inMemoryRoot = newInMemoryRoot(
            """
            |{
            |  "name": "Super Heroes",
            |  "last_updated": "1587147731",
            |  "groups": [
            |    {
            |      "name": "DC"
            |    }
            |  ]
            |}
            """.trimMargin()
        )

        // A request that only marks singles for deletion is a partial field
        // delete, not a whole-tree claim: it detaches the marked single and
        // retains the shell along with the unlisted composition content. The
        // root entity itself carries no aux.
        val deleteResponse = applySet(
            inMemoryRoot,
            """
            |{
            |  "last_updated__set_": "delete",
            |  "last_updated": "1587147731"
            |}
            """.trimMargin()
        )
        assertIs<Response.Success>(deleteResponse)
        val expectedJson = """
            |{
            |  "name": "Super Heroes",
            |  "groups": [
            |    {
            |      "name": "DC"
            |    }
            |  ]
            |}
        """.trimMargin()
        assertMatchesJsonString(inMemoryRoot, expectedJson, EncodePasswords.NONE)
    }

    @Test
    fun `delete must detach only aux-marked root singles`() {
        val inMemoryRoot = newInMemoryRoot(
            """
            |{
            |  "name": "Super Heroes",
            |  "last_updated": "1587147731"
            |}
            """.trimMargin()
        )

        // A field-level DELETE aux is the field-deletion marker (the value
        // is irrelevant); other fields stay. The root entity itself carries
        // no aux: field-only deletes need no entity marking.
        val deleteResponse = applySet(
            inMemoryRoot,
            """
            |{
            |  "last_updated__set_": "delete",
            |  "last_updated": "1587147731"
            |}
            """.trimMargin()
        )
        assertIs<Response.Success>(deleteResponse)
        val expectedJson = """
            |{
            |  "name": "Super Heroes"
            |}
        """.trimMargin()
        assertMatchesJsonString(inMemoryRoot, expectedJson, EncodePasswords.NONE)
    }

    @Test
    fun `delete must detach only aux-marked singles of a single entity`() {
        val inMemoryRoot = newInMemoryRoot(
            """
            |{
            |  "name": "Super Heroes",
            |  "settings": {
            |    "last_name_first": true,
            |    "encrypt_hero_name": false
            |  }
            |}
            """.trimMargin()
        )

        // Only the aux-marked field is detached; the entity itself carries
        // no aux since the goal is not to delete the entity. The marked
        // value is irrelevant and is ignored.
        val deleteResponse = applySet(
            inMemoryRoot,
            """
            |{
            |  "settings": {
            |    "encrypt_hero_name__set_": "delete",
            |    "encrypt_hero_name": false
            |  }
            |}
            """.trimMargin()
        )
        assertIs<Response.Success>(deleteResponse)
        val expectedJson = """
            |{
            |  "name": "Super Heroes",
            |  "settings": {
            |    "last_name_first": true
            |  }
            |}
        """.trimMargin()
        assertMatchesJsonString(inMemoryRoot, expectedJson, EncodePasswords.NONE)
    }

    @Test
    fun `delete must retain an empty shell when aux markers cover the entity`() {
        val inMemoryRoot = newInMemoryRoot(
            """
            |{
            |  "name": "Super Heroes",
            |  "settings": {
            |    "last_name_first": true,
            |    "encrypt_hero_name": false
            |  }
            |}
            """.trimMargin()
        )

        // Every non-key field is detached, but the emptied shell is retained
        // (no prune), mirroring delete(). The entity itself carries no aux
        // since the goal is not to delete the entity.
        val deleteResponse = applySet(
            inMemoryRoot,
            """
            |{
            |  "settings": {
            |    "last_name_first__set_": "delete",
            |    "last_name_first": true,
            |    "encrypt_hero_name__set_": "delete",
            |    "encrypt_hero_name": false
            |  }
            |}
            """.trimMargin()
        )
        assertIs<Response.Success>(deleteResponse)
        val expectedJson = """
            |{
            |  "name": "Super Heroes",
            |  "settings": {}
            |}
        """.trimMargin()
        assertMatchesJsonString(inMemoryRoot, expectedJson, EncodePasswords.NONE)
    }

    @Test
    fun `delete must remove a childless entity emptied by aux markers`() {
        val inMemoryRoot = newInMemoryRoot(
            """
            |{
            |  "name": "Super Heroes",
            |  "settings": {
            |    "last_name_first": true,
            |    "encrypt_hero_name": false
            |  }
            |}
            """.trimMargin()
        )

        // Every non-key single in the entity is marked for deletion, so the
        // request explicitly empties the childless entity and it is removed
        // whole. `delete()` retains the shell; only `set()` removes
        // explicitly emptied entities.
        val deleteResponse = applySet(
            inMemoryRoot,
            """
            |{
            |  "settings": {
            |    "set_": "delete",
            |    "last_name_first__set_": "delete",
            |    "last_name_first": true,
            |    "encrypt_hero_name__set_": "delete",
            |    "encrypt_hero_name": false,
            |    "background_color__set_": "delete",
            |    "background_color": "white"
            |  }
            |}
            """.trimMargin()
        )
        assertIs<Response.Success>(deleteResponse)
        val expectedJson = """
            |{
            |  "name": "Super Heroes"
            |}
        """.trimMargin()
        assertMatchesJsonString(inMemoryRoot, expectedJson, EncodePasswords.NONE)
    }

    @Test
    fun `delete must retain unmarked valued singles`() {
        val inMemoryRoot = newInMemoryRoot(
            """
            |{
            |  "name": "Super Heroes",
            |  "settings": {
            |    "last_name_first": true,
            |    "encrypt_hero_name": false
            |  }
            |}
            """.trimMargin()
        )

        // Valued singles without their own DELETE aux are retained: only
        // marked fields are detached. The entity itself carries no aux since
        // the goal is not to delete the entity.
        val deleteResponse = applySet(
            inMemoryRoot,
            """
            |{
            |  "settings": {
            |    "encrypt_hero_name": false
            |  }
            |}
            """.trimMargin()
        )
        assertIs<Response.Success>(deleteResponse)
        val expectedJson = """
            |{
            |  "name": "Super Heroes",
            |  "settings": {
            |    "last_name_first": true,
            |    "encrypt_hero_name": false
            |  }
            |}
        """.trimMargin()
        assertMatchesJsonString(inMemoryRoot, expectedJson, EncodePasswords.NONE)
    }

    @Test
    fun `delete must remove a DELETE-marked entity with marked valued singles`() {
        val inMemoryRoot = newInMemoryRoot(
            """
            |{
            |  "name": "Super Heroes",
            |  "settings": {
            |    "last_name_first": true,
            |    "encrypt_hero_name": false
            |  }
            |}
            """.trimMargin()
        )

        // Marked valued singles are detached whatever they carry, then the
        // emptied entity is removed whole. Unmarked singles are rejected by
        // validateSet under an active DELETE, so every non-key single is
        // marked here.
        val deleteResponse = applySet(
            inMemoryRoot,
            """
            |{
            |  "settings": {
            |    "set_": "delete",
            |    "last_name_first__set_": "delete",
            |    "last_name_first": true,
            |    "encrypt_hero_name__set_": "delete",
            |    "encrypt_hero_name": false
            |  }
            |}
            """.trimMargin()
        )
        assertIs<Response.Success>(deleteResponse)
        val expectedJson = """
            |{
            |  "name": "Super Heroes"
            |}
        """.trimMargin()
        assertMatchesJsonString(inMemoryRoot, expectedJson, EncodePasswords.NONE)
    }

    @Test
    fun `delete must detach only aux-marked singles of a set member`() {
        val inMemoryRoot = newInMemoryRoot(
            """
            |{
            |  "persons": [
            |    {
            |      "id": "$CLARK_ID",
            |      "first_name": "Clark",
            |      "last_name": "Kent"
            |    }
            |  ]
            |}
            """.trimMargin()
        )

        // The member entity itself carries no aux since the goal is not to
        // delete the member: only the marked field is detached.
        val deleteResponse = applySet(
            inMemoryRoot,
            """
            |{
            |  "persons": [
            |    {
            |      "id": "$CLARK_ID",
            |      "first_name__set_": "delete",
            |      "first_name": "Clark"
            |    }
            |  ]
            |}
            """.trimMargin()
        )
        assertIs<Response.Success>(deleteResponse)
        val expectedJson = """
            |{
            |  "persons": [
            |    {
            |      "id": "$CLARK_ID",
            |      "last_name": "Kent"
            |    }
            |  ]
            |}
        """.trimMargin()
        assertMatchesJsonString(inMemoryRoot, expectedJson, EncodePasswords.NONE)
    }

    @Test
    fun `delete must detach an aux-marked association`() {
        val inMemoryRoot = newInMemoryRoot(
            """
            |{
            |  "persons": [
            |    {
            |      "id": "$CLARK_ID",
            |      "first_name": "Clark",
            |      "group": {
            |        "groups": [
            |          {
            |            "name": "DC",
            |            "sub_groups": [
            |              {
            |                "name": "Superman"
            |              }
            |            ]
            |          }
            |        ]
            |      }
            |    }
            |  ]
            |}
            """.trimMargin()
        )

        // The member entity itself carries no aux; only the marked
        // association is detached (its path value is irrelevant).
        val deleteResponse = applySet(
            inMemoryRoot,
            """
            |{
            |  "persons": [
            |    {
            |      "id": "$CLARK_ID",
            |      "group__set_": "delete",
            |      "group": {
            |        "groups": [
            |          {
            |            "name": "DC"
            |          }
            |        ]
            |      }
            |    }
            |  ]
            |}
            """.trimMargin()
        )
        assertIs<Response.Success>(deleteResponse)
        val expectedJson = """
            |{
            |  "persons": [
            |    {
            |      "id": "$CLARK_ID",
            |      "first_name": "Clark"
            |    }
            |  ]
            |}
        """.trimMargin()
        assertMatchesJsonString(inMemoryRoot, expectedJson, EncodePasswords.NONE)
    }

    @Test
    fun `create and update must handle entities with composition keys`() {
        val inMemoryRoot = addressBookRootEntityFactory(null)
        assertIs<Response.Success>(
            applySet(
                inMemoryRoot,
                """
                |{
                |  "set_": "update",
                |  "name": "Super Heroes",
                |  "cities": [
                |    {
                |      "set_": "create",
                |      "city": {
                |        "country": "United States of America",
                |        "state": "New York",
                |        "name": "New York City"
                |      },
                |      "info": "One of the most populous cities in USA"
                |    }
                |  ]
                |}
                """.trimMargin()
            )
        )

        val expectedJson = """
            |{
            |  "name": "Super Heroes",
            |  "cities": [
            |    {
            |      "city": {
            |        "country": "United States of America",
            |        "state": "New York",
            |        "name": "New York City"
            |      },
            |      "info": "One of the most populous cities in USA"
            |    }
            |  ]
            |}
        """.trimMargin()
        assertMatchesJsonString(inMemoryRoot, expectedJson, EncodePasswords.NONE)

        // Update the non-key field of the city info.
        val updateResponse = applySet(
            inMemoryRoot,
            """
            |{
            |  "cities": [
            |    {
            |      "set_": "update",
            |      "city": {
            |        "country": "United States of America",
            |        "state": "New York",
            |        "name": "New York City"
            |      },
            |      "info": "The Big Apple"
            |    }
            |  ]
            |}
            """.trimMargin()
        )
        assertIs<Response.Success>(updateResponse)
        val expectedUpdatedJson = """
            |{
            |  "name": "Super Heroes",
            |  "cities": [
            |    {
            |      "city": {
            |        "country": "United States of America",
            |        "state": "New York",
            |        "name": "New York City"
            |      },
            |      "info": "The Big Apple"
            |    }
            |  ]
            |}
        """.trimMargin()
        assertMatchesJsonString(inMemoryRoot, expectedUpdatedJson, EncodePasswords.NONE)

        // A duplicate create with the same composition keys must fail.
        val duplicateResponse = applySet(
            inMemoryRoot,
            """
            |{
            |  "cities": [
            |    {
            |      "set_": "create",
            |      "city": {
            |        "country": "United States of America",
            |        "state": "New York",
            |        "name": "New York City"
            |      },
            |      "info": "Duplicate"
            |    }
            |  ]
            |}
            """.trimMargin()
        )
        assertSetError(
            duplicateResponse,
            "/cities/New York City/New York/United States of America",
            "already exists"
        )

        // The failed duplicate create must leave the in-memory root unchanged.
        assertMatchesJsonString(inMemoryRoot, expectedUpdatedJson, EncodePasswords.NONE)
    }

    @Test
    fun `create and update must handle associations`() {
        val inMemoryRoot = addressBookRootEntityFactory(null)
        assertIs<Response.Success>(
            applySet(
                inMemoryRoot,
                """
                |{
                |  "set_": "create",
                |  "name": "Super Heroes",
                |  "persons": [
                |    {
                |      "id": "$CLARK_ID",
                |      "group": {
                |        "groups": [
                |          {
                |            "name": "DC",
                |            "sub_groups": [
                |              {
                |                "name": "Superman"
                |              }
                |            ]
                |          }
                |        ]
                |      }
                |    }
                |  ]
                |}
                """.trimMargin()
            )
        )

        val expectedJson = """
            |{
            |  "name": "Super Heroes",
            |  "persons": [
            |    {
            |      "id": "$CLARK_ID",
            |      "group": {
            |        "groups": [
            |          {
            |            "name": "DC",
            |            "sub_groups": [
            |              {
            |                "name": "Superman"
            |              }
            |            ]
            |          }
            |        ]
            |      }
            |    }
            |  ]
            |}
        """.trimMargin()
        assertMatchesJsonString(inMemoryRoot, expectedJson, EncodePasswords.NONE)

        // Updating the association replaces the old path with the new one:
        // associations are values, not merged collections.
        val updateResponse = applySet(
            inMemoryRoot,
            """
            |{
            |  "persons": [
            |    {
            |      "set_": "update",
            |      "id": "$CLARK_ID",
            |      "group": {
            |        "groups": [
            |          {
            |            "name": "Marvel",
            |            "sub_groups": [
            |              {
            |                "name": "Spider-Man"
            |              }
            |            ]
            |          }
            |        ]
            |      }
            |    }
            |  ]
            |}
            """.trimMargin()
        )
        assertIs<Response.Success>(updateResponse)
        val expectedUpdatedJson = """
            |{
            |  "name": "Super Heroes",
            |  "persons": [
            |    {
            |      "id": "$CLARK_ID",
            |      "group": {
            |        "groups": [
            |          {
            |            "name": "Marvel",
            |            "sub_groups": [
            |              {
            |                "name": "Spider-Man"
            |              }
            |            ]
            |          }
            |        ]
            |      }
            |    }
            |  ]
            |}
        """.trimMargin()
        assertMatchesJsonString(inMemoryRoot, expectedUpdatedJson, EncodePasswords.NONE)
    }

    @Test
    fun `update must overwrite keys of single composition entities`() {
        val inMemoryRoot = newInMemoryRoot(
            """
            |{
            |  "persons": [
            |    {
            |      "id": "$CLARK_ID",
            |      "first_name": "Clark",
            |      "last_name": "Kent",
            |      "is_hero": false,
            |      "keyless": {
            |        "name": "k",
            |        "keyed_child": {
            |          "name": "old",
            |          "other": 1
            |        },
            |        "keyless_child": {
            |          "name": "c"
            |        }
            |      }
            |    }
            |  ]
            |}
            """.trimMargin()
        )

        // Only the key changes; nothing else in the request is updated.
        val response = applySet(
            inMemoryRoot,
            """
            |{
            |  "persons": [
            |    {
            |      "set_": "update",
            |      "id": "$CLARK_ID",
            |      "keyless": {
            |        "keyed_child": {
            |          "set_": "update",
            |          "name": "new",
            |          "other": 1
            |        }
            |      }
            |    }
            |  ]
            |}
            """.trimMargin()
        )
        assertIs<Response.Success>(response)
        // The keyed child is matched by field name (its parent is a single
        // field), so its key is an ordinary value and is overwritten.
        val expectedJson = """
            |{
            |  "persons": [
            |    {
            |      "id": "$CLARK_ID",
            |      "first_name": "Clark",
            |      "last_name": "Kent",
            |      "is_hero": false,
            |      "keyless": {
            |        "name": "k",
            |        "keyed_child": {
            |          "name": "new",
            |          "other": 1
            |        },
            |        "keyless_child": {
            |          "name": "c"
            |        }
            |      }
            |    }
            |  ]
            |}
        """.trimMargin()
        assertMatchesJsonString(inMemoryRoot, expectedJson, EncodePasswords.NONE)
    }

    // Helpers

    private fun newInMemoryRoot(modelJson: String): MutableEntityModel {
        val inMemoryRoot = addressBookRootEntityFactory(null)
        decodeJsonStringIntoEntity(modelJson, entity = inMemoryRoot)
        return inMemoryRoot
    }

    private fun applySet(inMemoryRoot: MutableEntityModel, requestJson: String): Response {
        val request = addressBookRootEntityFactory(null)
        decodeJsonStringIntoEntity(
            requestJson,
            multiAuxDecodingStateMachineFactory = auxDecodingFactory,
            entity = request
        )
        return set(request, InMemorySetDelegate(inMemoryRoot), null)
    }

    private fun assertSetError(response: Response, path: String, messageSnippet: String) {
        assertIs<Response.ErrorList>(response)
        assertEquals(ErrorCode.CLIENT_ERROR, response.errorCode)
        assertTrue(
            response.errorList.any { it.path == path && it.error.contains(messageSnippet) },
            "Expected error with path $path containing \"$messageSnippet\", got: ${response.errorList}"
        )
    }
}
