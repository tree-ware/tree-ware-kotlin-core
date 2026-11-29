package org.treeWare.model.traversal

/**
 * Configuration for creation of model trees.
 *
 * @param maxDepth maximum depth of nested composition entities below the root.
 * @param maxSetSize upper bound (inclusive) for the number of elements created for set fields.
 */
data class CreationConfig(
    val maxDepth: Int = 3,
    val maxSetSize: Int = 3
)
