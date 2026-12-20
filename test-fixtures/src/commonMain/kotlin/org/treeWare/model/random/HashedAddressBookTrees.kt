package org.treeWare.model.random

import io.kotest.property.Arb
import org.treeWare.metaModel.getResolvedRootMeta
import org.treeWare.metaModel.newAddressBookMetaModel
import org.treeWare.model.TestCipherV1
import org.treeWare.model.TestHasherV1
import org.treeWare.model.core.EntityModel
import org.treeWare.model.core.MutableEntityModel
import org.treeWare.model.core.MutableFieldModel

/**
 * Shared config for random hashed/encrypted address-book trees.
 *
 * Uses [TestHasherV1] and [TestCipherV1] so generated 1-way password values
 * are hashed and 2-way password values are encrypted.
 */
val hashedAddressBookTreesConfig = ModelTreeConfig(hasher = TestHasherV1(), cipher = TestCipherV1())

/**
 * Shared root meta backing [hashedAddressBookTrees] and response models.
 *
 * A singleton (rather than `addressBookTrees(config)` per call, which builds
 * a fresh meta-model each time) so `old`, `new`, the `difference()` output
 * and the `get()` response all share meta identity, which `equals()` requires.
 */
val hashedAddressBookRootEntityMeta =
    newAddressBookMetaModel(hashedAddressBookTreesConfig.hasher, hashedAddressBookTreesConfig.cipher).metaModel
        ?.let { getResolvedRootMeta(it) }
        ?: throw IllegalStateException("Meta-model has validation errors")

/** Root factory bound to [hashedAddressBookRootEntityMeta] (for `difference()` and `get()` responses). */
fun hashedAddressBookRootEntityFactory(parent: MutableFieldModel?) =
    MutableEntityModel(hashedAddressBookRootEntityMeta, parent)

/**
 * Returns an [Arb] that generates random, valid address-book model trees with
 * hashed and encrypted passwords, all backed by [hashedAddressBookRootEntityMeta].
 *
 * Only [ModelTreeConfig.maxDepth] and [ModelTreeConfig.maxSetSize] from [config]
 * are honored; [ModelTreeConfig.hasher] and [ModelTreeConfig.cipher] are ignored
 * because the shared meta-model already determines password hashing/encryption.
 */
fun hashedAddressBookTrees(
    config: ModelTreeConfig = hashedAddressBookTreesConfig
): Arb<EntityModel> = Arb.modelTree(::hashedAddressBookRootEntityFactory, config)
