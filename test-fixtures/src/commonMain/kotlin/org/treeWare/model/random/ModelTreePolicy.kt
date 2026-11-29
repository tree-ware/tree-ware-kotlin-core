package org.treeWare.model.random

import org.treeWare.model.core.EntityModel
import org.treeWare.model.traversal.mutableCreationForEach
import kotlin.random.Random

/**
 * Policy decisions for model-tree generation, separated from the tree-walking mechanics.
 *
 * The walker ([mutableCreationForEach]) owns traversal: which entity meta to visit, composition
 * recursion, set repetition, depth budget, and key synthesis. The policy owns data decisions: whether optional
 * fields appear, set sizes, and scalar values. This mirrors the `forEach`+visitor
 * combinations used elsewhere: the walk is fixed, the policy varies.
 *
 * All methods have deterministic defaults (first value / minimum size / always include),
 * so a custom policy only overrides what it varies.
 */
interface ModelTreePolicy {
    /** Whether to populate an optional (non-required) field. Required fields always populate. */
    fun includeOptionalField(fieldMeta: EntityModel): Boolean = true

    /** Number of elements for a set field; [range] already honors constraints and config caps. */
    fun setElementCount(fieldMeta: EntityModel, range: IntRange): Int = range.last

    /** Value for a boolean field. */
    fun booleanValue(fieldMeta: EntityModel): Boolean = false

    /** Value for an integer field; [range] is the full valid range for the field type. */
    fun intValue(fieldMeta: EntityModel, range: LongRange): Long = range.first

    /** Value for a floating-point field. */
    fun floatValue(fieldMeta: EntityModel): Double = 0.0

    /** Value for a string field; [range] is the allowed length range. */
    fun stringValue(fieldMeta: EntityModel, range: IntRange): String =
        "x".repeat(range.first.coerceAtMost(32))

    /** Format-valid UUID string for a UUID field. */
    fun uuidValue(fieldMeta: EntityModel): String = "00000000-0000-4000-8000-000000000000"

    /** Raw bytes for a blob field; [maxSize] bounds the length. */
    fun blobValue(fieldMeta: EntityModel, maxSize: Int): ByteArray = ByteArray(0)

    /** One of [names] for an enumeration field. */
    fun enumerationValue(fieldMeta: EntityModel, names: List<String>): String = names.first()

    /** Unhashed (1-way) or unencrypted (2-way) content for a password field. */
    fun passwordValue(fieldMeta: EntityModel): String = "password"

    /** Pick one candidate (e.g. an association target) from a non-empty list. */
    fun <T> chooseFrom(candidates: List<T>): T = candidates.first()
}

/** [ModelTreePolicy] that draws every decision from a seeded [Random]. */
class RandomModelTreePolicy(private val random: Random) : ModelTreePolicy {
    override fun includeOptionalField(fieldMeta: EntityModel): Boolean = random.nextBoolean()

    override fun setElementCount(fieldMeta: EntityModel, range: IntRange): Int =
        random.nextInt(range.first, range.last + 1)

    override fun booleanValue(fieldMeta: EntityModel): Boolean = random.nextBoolean()

    override fun intValue(fieldMeta: EntityModel, range: LongRange): Long =
        // nextLong(from, until) excludes `until`; avoid overflow when it is already max.
        if (range.last == Long.MAX_VALUE) random.nextLong(range.first, Long.MAX_VALUE)
        else random.nextLong(range.first, range.last + 1)

    override fun floatValue(fieldMeta: EntityModel): Double = random.nextDouble()

    override fun stringValue(fieldMeta: EntityModel, range: IntRange): String =
        random.nextString(range)

    override fun uuidValue(fieldMeta: EntityModel): String = random.nextUuid()

    override fun blobValue(fieldMeta: EntityModel, maxSize: Int): ByteArray =
        ByteArray(random.nextInt(0, maxSize + 1)) { random.nextInt(256).toByte() }

    override fun enumerationValue(fieldMeta: EntityModel, names: List<String>): String =
        names[random.nextInt(names.size)]

    override fun passwordValue(fieldMeta: EntityModel): String = random.nextString(8..16)

    override fun <T> chooseFrom(candidates: List<T>): T = candidates[random.nextInt(candidates.size)]
}
