package org.treeWare.model.core

interface ElementModel {
    val elementType: ModelElementType
    val meta: ElementModel?
    val parent: ElementModel?
    val auxs: Map<String, Any>?

    fun setAux(auxName: String, aux: Any) // TODO(#77): remove when #77 is implemented
    fun unsetAux(auxName: String)
    fun matches(that: ElementModel): Boolean
    fun isEmpty(): Boolean = false
}

inline fun <reified Aux> ElementModel.getAux(auxName: String): Aux? = this.auxs?.let { it[auxName] as? Aux? }

fun ElementModel.getMetaResolved(): Resolved? = this.meta?.getAux<Resolved>(RESOLVED_AUX)

data class Keys(val available: List<SingleFieldModel>, val missing: List<String>)

val EmptyKeys = Keys(emptyList(), emptyList())

interface EntityModel : ElementModel {
    override val elementType: ModelElementType
        get() = ModelElementType.ENTITY

    override val meta: EntityModel?
    override val parent: FieldModel?

    val fields: Map<String, FieldModel>

    override fun isEmpty(): Boolean = fields.isEmpty()

    fun getField(fieldName: String): FieldModel?

    fun hasOnlyKeyFields(): Boolean = fields.all { (_, field) -> isKeyField(field) }
    fun getKeyFields(flatten: Boolean = false): Keys

    /** Returns key values. Keys are in sorted meta-model order and composite keys are flattened.
     */
    fun getKeyValues(): List<Any?>

    /**
     * Returns the entity from this root tree that corresponds to the specified entity
     * from another tree, or null if there is no corresponding entity.
     *
     * The specified entity may be the root of the other tree or any of its descendants.
     * Correspondence is determined by walking the parent links of the specified entity
     * up to its root and then walking down from this root entity, matching single
     * entities by field name and set entities by key values.
     */
    fun findCorrespondingEntity(entity: EntityModel): EntityModel? {
        if (isRootEntity(entity)) return this
        return findEntityByPath(entity.getPathFromRoot())
    }

    /**
     * Returns the entity in this tree found by following the specified path, or null if
     * there is no corresponding entity.
     *
     * The path must start at the root of another tree, with the first element corresponding
     * to this root entity. Each subsequent element is matched by field name for single
     * entities and by key values for set entities.
     */
    fun findEntityByPath(path: List<EntityModel>): EntityModel? {
        var targetCurrent: EntityModel = this
        // The first element is the root of the other tree, which maps to this root entity.
        for (index in 1 until path.size) {
            val pathChild = path[index]
            val fieldName = getEntityFieldName(pathChild) ?: return null
            val targetField = targetCurrent.getField(fieldName) ?: return null
            targetCurrent = when (targetField.elementType) {
                ModelElementType.SINGLE_FIELD ->
                    (targetField as? SingleFieldModel)?.value as? EntityModel
                        ?: return null
                ModelElementType.SET_FIELD -> try {
                    (targetField as? SetFieldModel)?.getValueMatching(pathChild) as? EntityModel
                } catch (e: MissingKeysException) {
                    null
                } ?: return null
                else -> return null
            }
        }
        return targetCurrent
    }
}

// Fields

interface FieldModel : ElementModel {
    override val meta: EntityModel?
    override val parent: EntityModel?
}

interface SingleFieldModel : FieldModel {
    override val elementType: ModelElementType
        get() = ModelElementType.SINGLE_FIELD

    val value: ElementModel?

    override fun isEmpty(): Boolean = value?.isEmpty() ?: (value == null)
}

interface CollectionFieldModel : FieldModel {
    val values: Collection<ElementModel>

    /**
     * Whether this field is explicitly nulled. A nulled collection is a
     * deletion marker (detach the whole field), distinct from both a missing
     * field (leave it alone) and an empty field (present but with no values).
     */
    val isNull: Boolean
        get() = false

    override fun isEmpty(): Boolean = values.isEmpty()
    fun firstValue(): ElementModel?
    fun getValueMatching(that: ElementModel): ElementModel?
}

interface SetFieldModel : CollectionFieldModel {
    override val elementType: ModelElementType
        get() = ModelElementType.SET_FIELD
}

// Values

interface PrimitiveModel : ElementModel {
    override val elementType: ModelElementType
        get() = ModelElementType.PRIMITIVE

    override val parent: FieldModel
    val value: Any
}

interface AliasModel : ElementModel {
    override val elementType: ModelElementType
        get() = ModelElementType.ALIAS

    override val parent: FieldModel
    val value: Any
}

interface Password1wayModel : ElementModel {
    override val elementType: ModelElementType
        get() = ModelElementType.PASSWORD1WAY

    override val parent: FieldModel

    val unhashed: String?
    val hashed: String?
    val hashVersion: Int
}

interface Password2wayModel : ElementModel {
    override val elementType: ModelElementType
        get() = ModelElementType.PASSWORD2WAY

    override val parent: FieldModel

    val unencrypted: String?
    val encrypted: String?
    val cipherVersion: Int
}

interface EnumerationModel : ElementModel {
    override val elementType: ModelElementType
        get() = ModelElementType.ENUMERATION

    override val meta: EntityModel?
    override val parent: FieldModel
    val value: String
    val number: UInt
}

interface AssociationModel : ElementModel {
    override val elementType: ModelElementType
        get() = ModelElementType.ASSOCIATION

    override val parent: FieldModel
    val value: EntityModel
}