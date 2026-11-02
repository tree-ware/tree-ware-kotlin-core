package org.treeWare.json

import io.kotest.property.Arb
import io.kotest.property.arbitrary.Codepoint
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.of
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll
import kotlinx.coroutines.test.runTest
import okio.Buffer
import kotlin.test.Test
import kotlin.test.assertEquals

private fun String.jsonEscape(): String = buildString {
    for (c in this@jsonEscape) {
        when (c) {
            '\\' -> append("\\\\")
            '"' -> append("\\\"")
            else -> append(c)
        }
    }
}

/** Generates whitespace pads using exactly the characters the tokenizer skips. */
private fun Arb.Companion.jsonWhitespace(): Arb<String> {
    val codepoints = Arb.of(listOf(' ', '\n', '\r', '\t').map { Codepoint(it.code) })
    return Arb.string(0..4, codepoints)
}

private fun tokenize(json: String): List<JsonToken> =
    tokenizeJson(Buffer().writeUtf8(json)).toList()

class JsonTokenizeProperties {
    @Test
    fun `strings tokenize as VALUE_STRING with exact text regardless of surrounding whitespace`() = runTest {
        checkAll(
            iterations = 200,
            Arb.string(),
            Arb.jsonWhitespace(),
            Arb.jsonWhitespace()
        ) { value, leading, trailing ->
            val tokens = tokenize("$leading\"${value.jsonEscape()}\"$trailing")
            assertEquals(1, tokens.size)
            val token = tokens.single()
            assertEquals(JsonTokenType.VALUE_STRING, token.jsonTokenType)
            assertEquals(value, token.value)
        }
    }

    @Test
    fun `integers tokenize as VALUE_NUMBER with exact text regardless of surrounding whitespace`() = runTest {
        checkAll(
            iterations = 200,
            Arb.int(),
            Arb.jsonWhitespace(),
            Arb.jsonWhitespace()
        ) { number, leading, trailing ->
            val text = number.toString()
            val tokens = tokenize("$leading$text$trailing")
            assertEquals(1, tokens.size)
            val token = tokens.single()
            assertEquals(JsonTokenType.VALUE_NUMBER, token.jsonTokenType)
            assertEquals(text, token.value)
        }
    }
}
