package org.treeWare.model.traversal

import org.treeWare.model.core.EntityModel
import org.treeWare.model.core.MutableEntityModel

abstract class AbstractLeader1MutableCreationVisitor : Leader1MutableCreationVisitor {
    override fun visitEntity(entityMeta: EntityModel, instance: MutableEntityModel, context: CreationContext) {}
    override fun leaveEntity(entityMeta: EntityModel, instance: MutableEntityModel, context: CreationContext) {}
    override fun visitAssociation(fieldMeta: EntityModel, instance: MutableEntityModel, context: CreationContext) {}

    override fun includeField(fieldMeta: EntityModel, context: CreationContext): Boolean = true
    override fun setElementCount(fieldMeta: EntityModel, range: IntRange, context: CreationContext): Int = range.last

    // scalarValue and enumerationValue have no universal default and stay abstract.
}
