package org.treeWare.model.operator

import org.treeWare.model.core.MutableEntityModel

/**
 * Patches [difference] onto [model] in-place.
 *
 * The result is the same as applying `difference.toSetRequest()` to (a copy
 * of) [model] with `set()`, but it is achieved with `union()` and `delete()`
 * instead: the create and update models are merged onto [model] with `union()`
 * and the delete model is then removed with `delete()`.
 *
 * Both trees must use the same meta-model.
 *
 * The [model] tree is updated in-place.
 */
fun patch(model: MutableEntityModel, difference: Difference) {
    val merged = difference.entityFactory(null)
    union(listOf(model, difference.createModel, difference.updateModel), merged)
    delete(merged, difference.deleteModel)
    model.detachAllFields()
    union(listOf(merged), model)
}
