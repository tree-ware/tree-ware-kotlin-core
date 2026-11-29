package org.treeWare.model.traversal

import org.treeWare.model.core.EntityModel
import org.treeWare.model.core.MutableEntityModel

/**
 * Visitor for creation of model trees with [mutableCreationForEach].
 *
 * The walk owns traversal: which entity meta to visit, composition recursion, set
 * repetition, depth budget, and key synthesis. The visitor owns data decisions:
 * which optional fields appear, set sizes, and scalar values. Association fields are
 * reported but never followed; the visitor may link them (possibly in a later pass)
 * or ignore them (absence is valid).
 */
interface Leader1MutableCreationVisitor {
    /** Called when an entity instance is created, before its fields are created. */
    fun visitEntity(entityMeta: EntityModel, instance: MutableEntityModel, context: CreationContext)

    /** Called after all fields of an entity instance have been created. */
    fun leaveEntity(entityMeta: EntityModel, instance: MutableEntityModel, context: CreationContext)

    /**
     * Called for association fields. The walk never follows associations.
     * Record them here when linking in a later pass.
     */
    fun visitAssociation(fieldMeta: EntityModel, instance: MutableEntityModel, context: CreationContext)

    /**
     * Whether to create an optional field. Unconditionally required fields are always
     * created and conditional fields are never created; this is consulted for the rest.
     */
    fun includeField(fieldMeta: EntityModel, context: CreationContext): Boolean

    /** Number of elements to create for a set field; [range] already honors constraints and config caps. */
    fun setElementCount(fieldMeta: EntityModel, range: IntRange, context: CreationContext): Int

    /**
     * Canonical string for a non-composition, non-enumeration single-field value
     * (primitives, aliases, and passwords, for which it is the unhashed/unencrypted content).
     * [CreationContext.setIndex] is non-null when the value is for a set element.
     */
    fun scalarValue(fieldMeta: EntityModel, context: CreationContext): String

    /** One of [names] for an enumeration field. */
    fun enumerationValue(fieldMeta: EntityModel, names: List<String>, context: CreationContext): String
}
