package org.treeWare.property

import io.kotest.property.Arb
import io.kotest.property.arbitrary.Codepoint
import io.kotest.property.arbitrary.of
import io.kotest.property.arbitrary.string
import org.treeWare.metaModel.validation.ELEMENT_NAME_REGEX
import org.treeWare.metaModel.validation.PACKAGE_NAME_REGEX

/**
 * Generators for tree-ware domain values.
 *
 * Names must match the corresponding validation regexes
 * (see `ValidateNames`).
 */

private val elementNameCodepoints: List<Codepoint> =
    (('a'..'z') + ('0'..'9')).map { Codepoint(it.code) } + Codepoint('_'.code)

private val packageNameCodepoints: List<Codepoint> = elementNameCodepoints + Codepoint('.'.code)

/**
 * Generates valid tree-ware element names as defined by
 * `org.treeWare.metaModel.validation.ELEMENT_NAME_REGEX` (never empty).
 * Every allowed character (including the underscore) is picked uniformly,
 * so underscores can appear at any position in the name.
 */
fun Arb.Companion.elementName(minSize: Int = 1, maxSize: Int = 24): Arb<String> =
    Arb.string(minSize..maxSize, Arb.of(elementNameCodepoints))

/**
 * Generates valid tree-ware package names as defined by
 * `org.treeWare.metaModel.validation.PACKAGE_NAME_REGEX` (never empty).
 * Every allowed character (including underscores and dots) is picked
 * uniformly, so they can appear at any position in the name.
 */
fun Arb.Companion.packageName(minSize: Int = 1, maxSize: Int = 48): Arb<String> =
    Arb.string(minSize..maxSize, Arb.of(packageNameCodepoints))
