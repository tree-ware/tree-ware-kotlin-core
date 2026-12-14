package org.treeWare.model

import okio.Buffer
import okio.BufferedSource
import okio.buffer
import org.treeWare.metaModel.addressBookRootEntityFactory
import org.treeWare.metaModel.getResolvedRootMeta
import org.treeWare.metaModel.newAddressBookMetaModel
import org.treeWare.model.core.*
import org.treeWare.model.decoder.ModelDecoderOptions
import org.treeWare.model.decoder.decodeJsonEntity
import org.treeWare.model.decoder.stateMachine.MultiAuxDecodingStateMachineFactory
import org.treeWare.model.encoder.EncodePasswords
import org.treeWare.model.encoder.MultiAuxEncoder
import org.treeWare.model.encoder.encodeJson
import org.treeWare.model.operator.copy
import org.treeWare.model.traversal.AbstractLeader1Follower1ModelVisitor
import org.treeWare.model.traversal.AbstractLeader1MutableModelVisitor
import org.treeWare.model.traversal.TraversalAction
import org.treeWare.model.traversal.forEach
import org.treeWare.model.traversal.mutableForEach
import org.treeWare.util.BigDecimal
import org.treeWare.util.BigInteger
import org.treeWare.util.getFileSource
import org.treeWare.util.readFile
import org.treeWare.util.toBigDecimal
import org.treeWare.util.toBigInteger
import kotlin.test.assertEquals
import kotlin.test.assertTrue

fun testRoundTrip(
    inputFilePath: String,
    outputFilePath: String? = null,
    multiAuxEncoder: MultiAuxEncoder = MultiAuxEncoder(),
    encodePasswords: EncodePasswords = EncodePasswords.NONE,
    options: ModelDecoderOptions = ModelDecoderOptions(),
    expectedDecodeErrors: List<String> = emptyList(),
    hasher: Hasher? = null,
    cipher: Cipher? = null,
    multiAuxDecodingStateMachineFactory: MultiAuxDecodingStateMachineFactory = MultiAuxDecodingStateMachineFactory(),
    entityMeta: EntityModel = newAddressBookMetaModel(hasher, cipher).metaModel?.let { getResolvedRootMeta(it) }
        ?: throw IllegalStateException("Meta-model has validation errors"),
    entity: MutableEntityModel = MutableEntityModel(entityMeta, null)
) {
    decodeJsonFileIntoEntity(
        inputFilePath,
        options,
        expectedDecodeErrors,
        multiAuxDecodingStateMachineFactory,
        entity
    )
    assertMatchesJson(entity, outputFilePath ?: inputFilePath, encodePasswords, multiAuxEncoder)
}

fun decodeJsonStringIntoEntity(
    jsonString: String,
    options: ModelDecoderOptions = ModelDecoderOptions(),
    expectedDecodeErrors: List<String> = emptyList(),
    multiAuxDecodingStateMachineFactory: MultiAuxDecodingStateMachineFactory = MultiAuxDecodingStateMachineFactory(),
    entity: MutableEntityModel
) {
    val bufferedSource = Buffer().writeUtf8(jsonString)
    decodeJsonIntoEntity(
        bufferedSource,
        options,
        expectedDecodeErrors,
        multiAuxDecodingStateMachineFactory,
        entity
    )
}

fun decodeJsonFileIntoEntity(
    jsonFilePath: String,
    options: ModelDecoderOptions = ModelDecoderOptions(),
    expectedDecodeErrors: List<String> = emptyList(),
    multiAuxDecodingStateMachineFactory: MultiAuxDecodingStateMachineFactory = MultiAuxDecodingStateMachineFactory(),
    entity: MutableEntityModel
) = getFileSource(jsonFilePath).use {
    decodeJsonIntoEntity(
        it.buffer(),
        options,
        expectedDecodeErrors,
        multiAuxDecodingStateMachineFactory,
        entity
    )
}

fun decodeJsonIntoEntity(
    bufferedSource: BufferedSource,
    options: ModelDecoderOptions = ModelDecoderOptions(),
    expectedDecodeErrors: List<String> = emptyList(),
    multiAuxDecodingStateMachineFactory: MultiAuxDecodingStateMachineFactory = MultiAuxDecodingStateMachineFactory(),
    entity: MutableEntityModel
) {
    val decodeErrors = decodeJsonEntity(
        bufferedSource,
        entity,
        options,
        multiAuxDecodingStateMachineFactory
    )
    assertEquals(expectedDecodeErrors.joinToString("\n"), decodeErrors.joinToString("\n"))
}

/** Encode the model element to JSON and assert that it matches the specified JSON file. */
fun assertMatchesJson(
    element: ElementModel,
    expectedJsonFilePath: String,
    encodePasswords: EncodePasswords,
    multiAuxEncoder: MultiAuxEncoder = MultiAuxEncoder()
) {
    val expectedJsonString = readFile(expectedJsonFilePath)
    assertMatchesJsonString(element, expectedJsonString, encodePasswords, multiAuxEncoder)
}

/** Encode the model element to JSON and assert that it matches the specified JSON string. */
fun assertMatchesJsonString(
    element: ElementModel,
    expectedJsonString: String,
    encodePasswords: EncodePasswords,
    multiAuxEncoder: MultiAuxEncoder = MultiAuxEncoder()
) {
    val actualJsonString = getEncodedJsonString(element, encodePasswords, multiAuxEncoder)
    assertEquals(expectedJsonString, actualJsonString)
}

/** Encode the model element to JSON and assert that it contains the specified JSON string. */
fun assertContainsJsonString(
    element: ElementModel,
    expectedJsonStringSnippet: String,
    encodePasswords: EncodePasswords,
    multiAuxEncoder: MultiAuxEncoder = MultiAuxEncoder()
) {
    val actualJsonString = getEncodedJsonString(element, encodePasswords, multiAuxEncoder)
    assertTrue(actualJsonString.contains(expectedJsonStringSnippet))
}

fun getEncodedJsonString(
    element: ElementModel,
    encodePasswords: EncodePasswords,
    multiAuxEncoder: MultiAuxEncoder = MultiAuxEncoder()
): String {
    val buffer = Buffer()
    val isEncoded = try {
        encodeJson(element, buffer, multiAuxEncoder, encodePasswords, true)
    } catch (e: Throwable) {
        e.printStackTrace()
        println("Encoded so far:")
        println(buffer.readUtf8())
        println("End of encoded")
        false
    }
    assertTrue(isEncoded)
    return buffer.readUtf8()
}

val emptyAddressBookTree: EntityModel = addressBookRootEntityFactory(null)

/** Returns a copy of [tree] made with the `copy()` operator. */
fun copyOf(tree: MutableEntityModel): MutableEntityModel {
    val clone = addressBookRootEntityFactory(null)
    copy(tree, clone)
    return clone
}

/**
 * Strips a create/delete model to its comparison shape in place: every set
 * field is detached and every non-root entity whose parent is not a key
 * field is stripped to keys-only (composition-key subtrees are kept whole).
 * Keys-only wholesale entities and null sets need no handling since they
 * carry no removable content.
 *
 * Used to compare create output against flipped delete output: the two are
 * mirror images whose valued content differs by design (new values vs old
 * values, stripped wholesale entities vs full copies, null markers vs full
 * sets), so only the key paths are comparable.
 */
fun stripForComparison(root: MutableEntityModel) {
    val setFields = mutableListOf<MutableFieldModel>()
    val entities = mutableListOf<MutableEntityModel>()
    val collector = object : AbstractLeader1MutableModelVisitor<TraversalAction>(TraversalAction.CONTINUE) {
        override fun visitMutableEntity(entity: MutableEntityModel): TraversalAction {
            entities.add(entity)
            return TraversalAction.CONTINUE
        }

        override fun visitMutableSetField(field: MutableSetFieldModel): TraversalAction {
            setFields.add(field)
            return TraversalAction.CONTINUE
        }
    }
    mutableForEach(root, collector, false)
    // Detach sets first so nested entities are not visited after removal.
    setFields.forEach { it.detachFromParent() }
    entities.forEach { entity ->
        if (isRootEntity(entity)) return@forEach
        val parent = entity.parent as? MutableFieldModel ?: return@forEach
        if (isKeyField(parent)) return@forEach
        entity.fields.keys.toList().forEach { fieldName ->
            val field = entity.getField(fieldName) ?: return@forEach
            if (!isKeyField(field)) entity.detachField(field as MutableFieldModel)
        }
    }
}

/**
 * Canonicalizes [tree] the way subtract() would prune it given [deletions] as
 * the removal spec: entities and set fields left with no non-key fields are
 * removed, but only along paths present in [deletions] (untouched subtrees are
 * kept even if empty). Keys, key entities and the root are never removed, and
 * no values are compared — deletions are assumed to match, which holds when
 * [deletions] comes from diffing against the tree [tree] was built from.
 *
 * Unlike skipping ambiguous pairs, this lets round-trip properties assert on
 * every input: for pairs where subtract() retains everything, the canonical
 * tree is identical to the input; where subtract() prunes retained shells,
 * both sides prune the same way.
 */
fun canonicalizeForSubtract(tree: MutableEntityModel, deletions: EntityModel) {
    val visitor = object : AbstractLeader1Follower1ModelVisitor<TraversalAction>(TraversalAction.CONTINUE) {
        override fun visitEntity(leaderEntity1: EntityModel, followerEntity1: EntityModel?): TraversalAction {
            val follower = followerEntity1 as? MutableEntityModel ?: return TraversalAction.ABORT_SUB_TREE
            if (isRootEntity(follower)) return TraversalAction.CONTINUE
            val parentField = follower.parent as? MutableFieldModel ?: return TraversalAction.ABORT_SUB_TREE
            if (isKeyField(parentField)) return TraversalAction.ABORT_SUB_TREE
            return TraversalAction.CONTINUE
        }

        override fun leaveEntity(leaderEntity1: EntityModel, followerEntity1: EntityModel?) {
            val follower = followerEntity1 as? MutableEntityModel ?: return
            if (isRootEntity(follower)) return
            val parentField = follower.parent as? MutableFieldModel ?: return
            if (isKeyField(parentField)) return
            if (follower.fields.values.any { !isKeyField(it) }) return
            when (parentField.elementType) {
                ModelElementType.SINGLE_FIELD -> parentField.parent?.detachField(parentField)
                ModelElementType.SET_FIELD -> (parentField as? MutableSetFieldModel)?.removeValue(follower)
                else -> return
            }
        }

        override fun visitSingleField(
            leaderField1: SingleFieldModel,
            followerField1: SingleFieldModel?
        ): TraversalAction {
            if (followerField1 == null) return TraversalAction.ABORT_SUB_TREE
            if (isKeyField(leaderField1)) return TraversalAction.ABORT_SUB_TREE
            return TraversalAction.CONTINUE
        }

        override fun visitSetField(leaderField1: SetFieldModel, followerField1: SetFieldModel?): TraversalAction {
            if (followerField1 == null) return TraversalAction.ABORT_SUB_TREE
            if (isKeyField(leaderField1)) return TraversalAction.ABORT_SUB_TREE
            return TraversalAction.CONTINUE
        }

        override fun leaveSetField(leaderField1: SetFieldModel, followerField1: SetFieldModel?) {
            val follower = followerField1 as? MutableSetFieldModel ?: return
            if (!follower.isEmpty()) return
            follower.parent?.detachField(follower)
        }
    }
    forEach(deletions, tree, visitor, false)
}

/** Returns `true` if a value was mutated. */
fun mutateFirstNonKeyPrimitive(tree: MutableEntityModel): Boolean {
    val mutator = NonKeyPrimitiveMutator()
    mutableForEach(tree, mutator, false)
    return mutator.mutated
}

private class NonKeyPrimitiveMutator :
    AbstractLeader1MutableModelVisitor<TraversalAction>(TraversalAction.CONTINUE) {
    private var latestSingleField: MutableSingleFieldModel? = null
    var mutated = false

    override fun visitMutableSingleField(leaderField1: MutableSingleFieldModel): TraversalAction {
        latestSingleField = leaderField1
        return TraversalAction.CONTINUE
    }

    override fun leaveMutableSingleField(leaderField1: MutableSingleFieldModel) {
        latestSingleField = null
    }

    override fun visitMutablePrimitive(leaderValue1: MutablePrimitiveModel): TraversalAction {
        if (mutated) return TraversalAction.CONTINUE
        val field = latestSingleField ?: return TraversalAction.CONTINUE
        if (isKeyField(field)) return TraversalAction.CONTINUE
        when (val current = leaderValue1.value) {
            is String -> leaderValue1.value = current + "_mutated"
            is Boolean -> leaderValue1.value = !current
            is Byte -> leaderValue1.value = (current + 1).toByte()
            is Short -> leaderValue1.value = (current + 1).toShort()
            is Int -> leaderValue1.value = current + 1
            is Long -> leaderValue1.value = current + 1L
            is UByte -> leaderValue1.value = (current + 1u).toUByte()
            is UShort -> leaderValue1.value = (current + 1u).toUShort()
            is UInt -> leaderValue1.value = current + 1u
            is ULong -> leaderValue1.value = current + 1u
            is Float -> leaderValue1.value = current + 1f
            is Double -> leaderValue1.value = current + 1.0
            is ByteArray -> leaderValue1.value = current + 1.toByte()
            is BigInteger -> leaderValue1.value = toBigInteger(current.toString() + "1")
            is BigDecimal -> leaderValue1.value = toBigDecimal(current.toString() + "1")
        }
        mutated = true
        return TraversalAction.ABORT_TREE
    }
}