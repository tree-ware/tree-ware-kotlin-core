package org.treeWare.model.traversal

/** Computes the [IntRange] of lengths for created strings. */
fun stringLengthRange(minSize: UInt?, maxSize: UInt?, defaultMax: Int = 32): IntRange {
    val lo = (minSize?.toInt() ?: 0).coerceAtLeast(0)
    val hi = (maxSize?.toInt() ?: defaultMax).coerceAtLeast(lo)
    return lo..hi
}

/** Computes the [IntRange] of element counts for created sets. */
fun setSizeRange(minSize: UInt?, maxSize: UInt?, configMax: Int): IntRange {
    val lo = (minSize?.toInt() ?: 1).coerceAtLeast(0)
    val hi = (maxSize?.toInt() ?: configMax).coerceAtMost(configMax).coerceAtLeast(lo)
    return lo..hi
}
