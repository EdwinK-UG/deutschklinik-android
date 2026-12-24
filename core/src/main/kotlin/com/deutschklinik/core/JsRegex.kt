package com.deutschklinik.core

/**
 * Regular expressions copied from the website. `\s`, `\S` and `\d` mean the same as in JavaScript on every
 * Android version (Android's own `\s` and `\d` know more characters, the JVM's fewer).
 */
object JsRegex {
    private const val INNER = "\\t\\n\\u000B\\f\\r \\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000\\uFEFF"

    fun of(pattern: String, vararg options: RegexOption): Regex {
        val out = StringBuilder(pattern.length + 64)
        var inClass = false
        var i = 0
        while (i < pattern.length) {
            val c = pattern[i]
            if (c == '\\' && i + 1 < pattern.length) {
                when (pattern[i + 1]) {
                    's' -> out.append(if (inClass) INNER else "[$INNER]")
                    'S' -> { require(!inClass) { "\\S inside a class" }; out.append("[^$INNER]") }
                    'd' -> out.append(if (inClass) "0-9" else "[0-9]")
                    else -> out.append(c).append(pattern[i + 1])
                }
                i += 2
                continue
            }
            if (c == '[' && !inClass) inClass = true else if (c == ']' && inClass) inClass = false
            out.append(c)
            i++
        }
        return Regex(out.toString(), options.toSet())
    }
}
