package org.treeWare.model.random

import io.kotest.property.Arb
import org.treeWare.metaModel.addressBookRootEntityFactory
import org.treeWare.model.core.MutableEntityModel

/**
 * Returns an [Arb] that generates random, valid address-book model trees.
 *
 * Thin wrapper over [Arb.modelTree] bound to the address-book test meta-model,
 * shared by property tests for the various tree-ware operators.
 */
fun addressBookTrees(config: ModelTreeConfig = ModelTreeConfig()): Arb<MutableEntityModel> =
    Arb.modelTree(::addressBookRootEntityFactory, config)

fun addressBookTrees(includeAssociations: Boolean): Arb<MutableEntityModel> =
    addressBookTrees(ModelTreeConfig(includeAssociations = includeAssociations))
