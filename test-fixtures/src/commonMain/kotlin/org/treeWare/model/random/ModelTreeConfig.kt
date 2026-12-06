package org.treeWare.model.random

import org.treeWare.model.core.Cipher
import org.treeWare.model.core.Hasher

/**
 * Configuration for random model-tree generation.
 *
 * @param maxDepth maximum depth of nested composition entities below the root.
 * @param maxSetSize upper bound (inclusive) for the number of elements generated for set fields.
 * @param hasher when non-null, generated 1-way password values are hashed with it.
 * @param cipher when non-null, generated 2-way password values are encrypted with it.
 *
 * Association fields are populated with links to entities generated in the same
 * tree (when such targets exist) on the same random basis as any other optional
 * field: required associations are always populated, optional ones follow the
 * active [ModelTreePolicy].
 *
 * The [hasher] and [cipher] are honored by [addressBookTrees], which builds its
 * meta-model with them. Generic [Arb.modelTree] callers instead supply
 * a root factory already bound to a meta-model configured with the desired
 * hasher/cipher; creation always routes password values through
 * `setUnhashed`/`setUnencrypted`, so hashing/encryption follows the meta-model.
 */
data class ModelTreeConfig(
    val maxDepth: Int = 3,
    val maxSetSize: Int = 3,
    val hasher: Hasher? = null,
    val cipher: Cipher? = null
)
