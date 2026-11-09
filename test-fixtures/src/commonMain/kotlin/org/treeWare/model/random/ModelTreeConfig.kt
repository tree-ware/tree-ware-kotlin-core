package org.treeWare.model.random

/**
 * Configuration for random model-tree generation.
 *
 * @param maxDepth maximum depth of nested composition entities below the root.
 * @param maxSetSize upper bound (inclusive) for the number of elements generated for set fields.
 * @param includeAssociations when true, association fields are populated with links to
 * entities generated in the same tree when such targets exist; otherwise they are omitted.
 */
data class ModelTreeConfig(
    val maxDepth: Int = 3,
    val maxSetSize: Int = 3,
    val includeAssociations: Boolean = false
)
