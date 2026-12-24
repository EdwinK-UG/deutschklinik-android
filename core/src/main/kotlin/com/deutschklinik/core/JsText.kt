package com.deutschklinik.core

import java.text.Normalizer

/** Text helpers that behave like the website's JavaScript (`\s`, `trim()`, `normalize('NFC')`). */
object JsText {
    /** What `\s` matches in JavaScript; Java's `\s` knows only ASCII spaces. */
    const val WS = "[\\t\\n\\u000B\\f\\r \\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000\\uFEFF]"
    private val spaces = Regex("$WS+")

    fun isSpace(c: Char): Boolean = when (c) {
        '\t', '\n', '\u000B', '\u000C', '\r', ' ', '\u00A0', '\u1680', '\u2028', '\u2029', '\u202F', '\u205F', '\u3000', '\uFEFF' -> true
        else -> c in '\u2000'..'\u200A'
    }

    fun trim(s: String): String = s.trim { isSpace(it) }
    fun squeeze(s: String): String = trim(spaces.replace(s, " "))
    fun nfc(s: String): String = Normalizer.normalize(s, Normalizer.Form.NFC)

    /** `Math.round(a / b * 100)`; 0 when there is nothing to count. */
    fun percent(a: Int, b: Int): Int = if (b > 0) Math.round(a.toDouble() / b * 100).toInt() else 0
}
