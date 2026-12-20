package org.treeWare.model.random

import io.kotest.property.Arb
import io.kotest.property.RandomSource
import io.kotest.property.arbitrary.arbitrary
import io.kotest.property.arbitrary.withEdgecases
import org.treeWare.model.core.EntityFactory
import org.treeWare.model.core.EntityModel
import org.treeWare.model.core.MutableEntityModel
import org.treeWare.model.traversal.CreationConfig
import org.treeWare.model.traversal.mutableCreationForEach
import kotlin.random.Random

// region Public API

/**
 * Returns an [Arb] that generates random, valid model trees for the given meta-model.
 *
 * The trees are built top-down from the entity created by [rootFactory]. Keys are
 * synthesized deterministically (indexed per set) so set elements never collide, while
 * all other values are drawn from the [RandomSource] (and are therefore replayable
 * from the property-test seed). Generation is bounded by [ModelTreeConfig.maxDepth]
 * and [ModelTreeConfig.maxSetSize]. Password values are hashed/encrypted when the
 * meta-model behind [rootFactory] configures a hasher/cipher, and left
 * unhashed/unencrypted otherwise.
 *
 * The empty tree (`rootFactory(null)` with no fields populated) is declared as
 * an edge case, so property tests also cover identity/extreme inputs.
 */
fun Arb.Companion.modelTree(
    rootFactory: EntityFactory,
    config: ModelTreeConfig = ModelTreeConfig()
): Arb<EntityModel> = arbitrary { rs ->
    val visitor = RandomCreationVisitor(RandomModelTreePolicy(rs.random))
    val root = rootFactory(null)
    mutableCreationForEach(root, CreationConfig(config.maxDepth, config.maxSetSize), visitor)
    visitor.populateAssociations(root)
    root
}.withEdgecases(rootFactory(null))

// endregion

private val nameCodepoints: List<Int> = (('a'..'z') + ('0'..'9')).map { it.code } + '_'.code
private val printableAsciiCodepoints: List<Int> = (' '.code..'~'.code).toList()
private val hexDigits = "0123456789abcdef"

internal fun Random.nextString(lengthRange: IntRange, codepoints: List<Int> = printableAsciiCodepoints): String {
    val length = nextInt(lengthRange.first, lengthRange.last + 1)
    return (1..length).map { codepoints[nextInt(codepoints.size)].toChar() }.joinToString("")
}

internal fun Random.nextNameString(lengthRange: IntRange): String = nextString(lengthRange, nameCodepoints)

internal fun Random.nextHex(length: Int): String =
    (1..length).map { hexDigits[nextInt(16)] }.joinToString("")

internal fun Random.nextUuid(): String =
    "${nextHex(8)}-${nextHex(4)}-4${nextHex(3)}-8${nextHex(3)}-${nextHex(12)}"
