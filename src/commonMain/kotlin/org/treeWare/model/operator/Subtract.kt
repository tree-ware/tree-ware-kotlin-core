package org.treeWare.model.operator

import org.treeWare.model.core.*
import org.treeWare.model.traversal.AbstractLeader1Follower1ModelVisitor
import org.treeWare.model.traversal.TraversalAction
import org.treeWare.model.traversal.forEach

/**
 * Removes [b] from [a].
 *
 * The removal is done at the same granularity as the `set()` DELETE operator:
 * it is the same as applying the `set()` DELETE operator with [a] as the target
 * model and [b] as the set-request, but without requiring `set_: DELETE` aux
 * data in [b].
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
 *   in [b] are identity only and are skipped). A set member in [b] that covers
 *   the whole matching member in [a] removes the member without recursing,
 *   just like `set()` DELETE.
 * - A single entity in [a] left with no non-key fields is detached from its
 *   parent.
 * - A set member in [a] left with only its key fields is removed from its set
 *   field. (A member retained with only keys in the new tree is ambiguous with
 *   the member being deleted outright when both produce the same inputs here;
 *   such inputs are out of contract.)
 * - A set field in [a] left with no members is detached from its parent.
 * - A single value (primitive, alias, password, enumeration) in [b] detaches
 *   the corresponding field in [a] when the values match. An association in
 *   [b] detaches the corresponding field in [a] when the association paths
 *   match.
 *
 * Parts of [b] with no corresponding parts in [a] are ignored, so subtracting
 * an empty tree is a no-op and subtracting a tree from itself leaves an empty
 * tree. The operation is idempotent: subtracting [b] from [a] twice has the
 * same effect as subtracting it once.
 *
 * Both trees must use the same meta-model. Set members in [b] must have their
 * key fields, mirroring the `set()` requirement that delete requests specify
 * keys. A set member in [b] without key fields cannot be matched and an
 * [IllegalArgumentException] is thrown.
 *
 * The [a] tree is updated in-place.
 */
fun subtract(a: MutableEntityModel, b: EntityModel) {
    try {
        val visitor = SubtractVisitor()
        forEach(b, a, visitor, false)
    } catch (e: MissingKeysException) {
        throw IllegalArgumentException("Set members in `b` must specify key fields", e)
    }
}

private class SubtractVisitor :
    AbstractLeader1Follower1ModelVisitor<TraversalAction>(TraversalAction.CONTINUE) {
    override fun visitEntity(leaderEntity1: EntityModel, followerEntity1: EntityModel?): TraversalAction {
        val mutableFollower = followerEntity1 as? MutableEntityModel
            ?: return TraversalAction.ABORT_SUB_TREE
        if (isRootEntity(mutableFollower)) return TraversalAction.CONTINUE
        val parentField = mutableFollower.parent as? MutableFieldModel ?: return TraversalAction.ABORT_SUB_TREE
        // Key fields are identity only; key entities (composition keys) are
        // never removed. They are unreachable via the key-field abort in
        // visitSingleField/visitSetField; this guards the invariant.
        if (isKeyField(parentField)) return TraversalAction.ABORT_SUB_TREE
        val isSetMember = parentField.elementType == ModelElementType.SET_FIELD
        // An entity in `b` with no non-key fields specifies the entity itself
        // and removes the whole matching entity, just like `set()` DELETE with
        // a keys-only request entity.
        if (leaderEntity1.fields.values.none { !isKeyField(it) }) {
            if (isSetMember) (parentField as? MutableSetFieldModel)?.removeValue(mutableFollower)
            else parentField.parent?.detachField(parentField)
            return TraversalAction.ABORT_SUB_TREE
        }
        // A set member in `b` that covers the whole matching member in `a`
        // removes the member, just like `set()` DELETE removes the member
        // matching the request keys.
        if (isSetMember && equals(leaderEntity1, mutableFollower)) {
            (parentField as? MutableSetFieldModel)?.removeValue(mutableFollower)
            return TraversalAction.ABORT_SUB_TREE
        }
        return TraversalAction.CONTINUE
    }

    override fun leaveEntity(leaderEntity1: EntityModel, followerEntity1: EntityModel?) {
        val mutableFollower = followerEntity1 as? MutableEntityModel ?: return
        if (isRootEntity(mutableFollower)) return
        val parentField = mutableFollower.parent as? MutableFieldModel ?: return
        // Key fields are identity only; key entities are never pruned.
        if (isKeyField(parentField)) return
        when (parentField.elementType) {
            ModelElementType.SINGLE_FIELD -> {
                // Prune single entities left with no non-key fields: everything
                // specified in `b` was removed from them. Key fields are
                // identity only and are never removed, so remaining keys do
                // not keep the entity.
                if (mutableFollower.fields.values.any { !isKeyField(it) }) return
                parentField.parent?.detachField(parentField)
            }
            ModelElementType.SET_FIELD -> {
                // Prune set members left with only their key fields: everything
                // specified in `b` was removed from them.
                if (mutableFollower.fields.values.any { !isKeyField(it) }) return
                (parentField as? MutableSetFieldModel)?.removeValue(mutableFollower)
            }
            else -> return
        }
    }

    override fun visitSingleField(
        leaderField1: SingleFieldModel,
        followerField1: SingleFieldModel?
    ): TraversalAction {
        if (followerField1 == null) return TraversalAction.ABORT_SUB_TREE
        // Key fields are identity only (used to match set members and key
        // entities); they are never removed.
        if (isKeyField(leaderField1)) return TraversalAction.ABORT_SUB_TREE
        if (leaderField1.value == null) return TraversalAction.ABORT_SUB_TREE
        return TraversalAction.CONTINUE
    }

    override fun visitSetField(
        leaderField1: SetFieldModel,
        followerField1: SetFieldModel?
    ): TraversalAction {
        if (followerField1 == null) return TraversalAction.ABORT_SUB_TREE
        if (isKeyField(leaderField1)) return TraversalAction.ABORT_SUB_TREE
        // A null set is a deletion marker (it cannot be matched by keys):
        // detach the whole follower set field.
        if (leaderField1.isNull) {
            (followerField1 as? MutableFieldModel)?.detachFromParent()
            return TraversalAction.ABORT_SUB_TREE
        }
        return TraversalAction.CONTINUE
    }

    override fun leaveSetField(leaderField1: SetFieldModel, followerField1: SetFieldModel?) {
        val mutableFollower = followerField1 as? MutableSetFieldModel ?: return
        if (!mutableFollower.isEmpty()) return
        // Prune set fields emptied by the removal.
        mutableFollower.parent?.detachField(mutableFollower)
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
