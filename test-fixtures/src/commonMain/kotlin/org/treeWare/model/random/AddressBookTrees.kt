package org.treeWare.model.random

import io.kotest.property.Arb
import org.treeWare.metaModel.addressBookRootEntityFactory
import org.treeWare.metaModel.getResolvedRootMeta
import org.treeWare.metaModel.newAddressBookMetaModel
import org.treeWare.model.core.EntityFactory
import org.treeWare.model.core.EntityModel
import org.treeWare.model.core.MutableEntityModel
import org.treeWare.model.core.MutableFieldModel

/**
 * Returns an [Arb] that generates random, valid address-book model trees.
 *
 * Thin wrapper over [Arb.modelTree] bound to the address-book test meta-model,
 * shared by property tests for the various tree-ware operators.
 *
 * When [ModelTreeConfig.hasher] or [ModelTreeConfig.cipher] is non-null, a
 * fresh meta-model is built with them, so generated 1-way password values are
 * hashed and 2-way password values are encrypted. Otherwise the shared
 * meta-model without password codecs is used and password values stay
 * unhashed/unencrypted.
 *
 * NOTE: each call with a hasher/cipher builds a fresh meta-model, so trees
 * from different calls carry different `rootMeta` instances and `equals()`
 * (which requires meta identity) reports them unequal. When meta identity
 * must be shared across `old`/`new` trees, `difference()` factories, and
 * `get()` responses (e.g. random set-request round-trip patterns), use
 * [hashedAddressBookTrees] instead, which is backed by the single shared
 * [hashedAddressBookRootEntityMeta].
 */
fun addressBookTrees(config: ModelTreeConfig = ModelTreeConfig()): Arb<EntityModel> {
    if (config.hasher == null && config.cipher == null) return Arb.modelTree(::addressBookRootEntityFactory, config)
    val rootMeta = newAddressBookMetaModel(config.hasher, config.cipher).metaModel
        ?.let { getResolvedRootMeta(it) }
        ?: throw IllegalStateException("Meta-model has validation errors")
    val factory: EntityFactory = { parent: MutableFieldModel? -> MutableEntityModel(rootMeta, parent) }
    return Arb.modelTree(factory, config)
}
