package org.treeWare.model.operator

import org.treeWare.model.core.*
import org.treeWare.model.traversal.AbstractLeader1Follower1ModelVisitor
import org.treeWare.model.traversal.TraversalAction
import org.treeWare.model.traversal.forEach

/**
 * Removes [b] from [a], retaining shells.
 *
 * Unlike [subtract], `delete()` never prunes: entities emptied by field
 * removal are retained as (possibly key-only or empty) shells, and emptied
 * set fields are retained as well. Only entities specified whole in [b] are
 * removed whole. As a consequence `delete(a, a)` yields a skeleton of keys and
 * empty shells rather than an empty tree.
 *
 * Matching granularity mirrors `set()` DELETE: set members are matched by key
 * values (keys are identity and are never removed themselves) and single
 * fields are matched by field name. Concretely:
 * - An entity in [b] with no non-key fields (empty or keys-only) specifies the
 *   entity itself and removes the whole matching entity in [a] without
 *   recursing, just like `set()` DELETE with a keys-only request entity.
 *   (An empty set member carries no keys to match by and is therefore
 *   malformed; see below.)
 * - Any other entity in [b] is removed recursively field-by-field (key fields
 *   in [b] are identity only and are skipped). A `null` field of any kind in
 *   [b] is a deletion marker and detaches the corresponding field in [a]
 *   unconditionally; any other single value in [b] detaches the corresponding
 *   field in [a] only when the values match. An association in [b] detaches
 *   the corresponding field in [a] when the association paths match.
 * - Entities in [a] left with no non-key fields are retained as shells (this
 *   is the deliberate difference from [subtract], which detaches them).
 * - A set field in [a] left with no members is retained as an empty set.
 *
 * The shapes above are the shapes `Difference` emits directly (keys-only
 * wholesale entities, `null` markers for dropped fields, valued singles
 * elsewhere), so `delete(merged, deleteModel)` reproduces the new tree for
 * all inputs with no annotation and no ambiguity filter: whole entities are
 * removed by keys, `null`s detach unconditionally, and shells are retained
 * rather than pruned. (`Difference#annotateDeleteModel` only adds `set_` aux
 * on top, which `delete()` ignores.)
 *
 * Parts of [b] with no corresponding parts in [a] are ignored, so deleting
 * an empty tree is a no-op. The operation is idempotent.
 *
 * Both trees must use the same meta-model. Set members in [b] must have their
 * key fields, mirroring the `set()` requirement that delete requests specify
 * keys. A set member in [b] without key fields cannot be matched and an
 * [IllegalArgumentException] is thrown.
 *
 * The [a] tree is updated in-place.
 */
fun delete(a: MutableEntityModel, b: EntityModel) {
    try {
        val visitor = DeleteVisitor()
        forEach(b, a, visitor, false)
    } catch (e: MissingKeysException) {
        throw IllegalArgumentException("Set members in `b` must specify key fields", e)
    }
}

private class DeleteVisitor :
    AbstractLeader1Follower1ModelVisitor<TraversalAction>(TraversalAction.CONTINUE) {
    override fun visitEntity(leaderEntity1: EntityModel, followerEntity1: EntityModel?): TraversalAction {
        val mutableFollower = followerEntity1 as? MutableEntityModel
            ?: return TraversalAction.ABORT_SUB_TREE
        if (isRootEntity(mutableFollower)) return TraversalAction.CONTINUE
        val parentField = mutableFollower.parent as? MutableFieldModel ?: return TraversalAction.ABORT_SUB_TREE
        // Key fields are identity only; key entities (composition keys) are
        // never removed.
        if (isKeyField(parentField)) return TraversalAction.ABORT_SUB_TREE
        // An entity in `b` with no non-key fields specifies the entity itself
        // and removes the whole matching entity. Unlike subtract(), there is
        // no equals-covered whole removal: fully-specified entities recurse so
        // that emptied shells are retained.
        if (leaderEntity1.fields.values.none { !isKeyField(it) }) {
            if (parentField.elementType == ModelElementType.SET_FIELD) {
                (parentField as? MutableSetFieldModel)?.removeValue(mutableFollower)
            } else parentField.parent?.detachField(parentField)
            return TraversalAction.ABORT_SUB_TREE
        }
        return TraversalAction.CONTINUE
    }

    override fun visitSingleField(
        leaderField1: SingleFieldModel,
        followerField1: SingleFieldModel?
    ): TraversalAction {
        if (followerField1 == null) return TraversalAction.ABORT_SUB_TREE
        // Key fields are identity only (used to match set members and key
        // entities); they are never removed.
        if (isKeyField(leaderField1)) return TraversalAction.ABORT_SUB_TREE
        // A null value is the deletion marker: detach the corresponding field
        // unconditionally (keys were excluded above).
        if (leaderField1.value == null) {
            (followerField1 as? MutableFieldModel)?.detachFromParent()
            return TraversalAction.ABORT_SUB_TREE
        }
        return TraversalAction.CONTINUE
    }

    override fun visitSetField(
        leaderField1: SetFieldModel,
        followerField1: SetFieldModel?
    ): TraversalAction {
        if (followerField1 == null) return TraversalAction.ABORT_SUB_TREE
        if (isKeyField(leaderField1)) return TraversalAction.ABORT_SUB_TREE
        // A null value is the deletion marker: detach the whole set field
        // unconditionally.
        if (leaderField1.isNull) {
            (followerField1 as? MutableFieldModel)?.detachFromParent()
            return TraversalAction.ABORT_SUB_TREE
        }
        return TraversalAction.CONTINUE
    }

    override fun visitPrimitive(leaderValue1: PrimitiveModel, followerValue1: PrimitiveModel?): TraversalAction {
        if (followerValue1 == null) return TraversalAction.CONTINUE
        if (!followerValue1.matches(leaderValue1)) return TraversalAction.CONTINUE
        detachFollowerField(followerValue1)
        return TraversalAction.CONTINUE
    }

    override fun visitAlias(leaderValue1: AliasModel, followerValue1: AliasModel?): TraversalAction {
        if (followerValue1 == null) return TraversalAction.CONTINUE
        if (!followerValue1.matches(leaderValue1)) return TraversalAction.CONTINUE
        detachFollowerField(followerValue1)
        return TraversalAction.CONTINUE
    }

    override fun visitPassword1way(
        leaderValue1: Password1wayModel,
        followerValue1: Password1wayModel?
    ): TraversalAction {
        if (followerValue1 == null) return TraversalAction.CONTINUE
        if (!followerValue1.matches(leaderValue1)) return TraversalAction.CONTINUE
        detachFollowerField(followerValue1)
        return TraversalAction.CONTINUE
    }

    override fun visitPassword2way(
        leaderValue1: Password2wayModel,
        followerValue1: Password2wayModel?
    ): TraversalAction {
        if (followerValue1 == null) return TraversalAction.CONTINUE
        if (!followerValue1.matches(leaderValue1)) return TraversalAction.CONTINUE
        detachFollowerField(followerValue1)
        return TraversalAction.CONTINUE
    }

    override fun visitEnumeration(
        leaderValue1: EnumerationModel,
        followerValue1: EnumerationModel?
    ): TraversalAction {
        if (followerValue1 == null) return TraversalAction.CONTINUE
        if (!followerValue1.matches(leaderValue1)) return TraversalAction.CONTINUE
        detachFollowerField(followerValue1)
        return TraversalAction.CONTINUE
    }

    override fun visitAssociation(
        leaderValue1: AssociationModel,
        followerValue1: AssociationModel?
    ): TraversalAction {
        if (followerValue1 == null) return TraversalAction.CONTINUE
        // Associations are values: remove the field only when the paths match.
        if (!equals(leaderValue1.value, followerValue1.value)) return TraversalAction.CONTINUE
        detachFollowerField(followerValue1)
        return TraversalAction.CONTINUE
    }

    // Helpers

    private fun detachFollowerField(followerValue: ElementModel) {
        val followerField = followerValue.parent as? MutableSingleFieldModel ?: return
        followerField.parent?.detachField(followerField)
    }
}
