package org.treeWare.model.traversal

/**
 * Context for a single entity visit during creation.
 *
 * @param depth depth of the entity below the root (the root itself is 0).
 * @param isMinimal true when only unconditionally required fields may be created
 * (used when the depth budget is exhausted).
 * @param setIndex index of the entity within its parent set, or null when the entity
 * is not a set element. Key values are derived from this index so that set elements
 * never collide.
 */
data class CreationContext(
    val depth: Int,
    val isMinimal: Boolean,
    val setIndex: Int? = null
)
