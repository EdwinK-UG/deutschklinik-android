package com.deutschklinik.core

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/**
 * Reads the site's packed JSON straight from bytes. The dictionary index holds 37,000 rows; building a tree of
 * JSON objects for it would cost an old phone seconds and tens of megabytes.
 */
class JsonScanner(private val b: ByteArray, private var p: Int = 0, private val end: Int = b.size) {
    class Malformed(message: String) : IOException(message)

    private fun fail(what: String): Nothing = throw Malformed("$what at byte $p")

    private fun ws() { while (p < end && (b[p] == SPACE || b[p] == NL || b[p] == CR || b[p] == TAB)) p++ }

    fun peek(): Char { ws(); if (p >= end) fail("unexpected end"); return b[p].toInt().toChar() }

    fun take(c: Char) { if (peek() != c) fail("expected $c"); p++ }

    fun tryTake(c: Char): Boolean { if (peek() == c) { p++; return true }; return false }

    /** Calls [each] in front of every element; it must read or skip exactly one value. */
    inline fun array(each: (Int) -> Unit) {
        take('[')
        if (tryTake(']')) return
        var i = 0
        while (true) {
            each(i++)
            if (tryTake(',')) continue
            take(']')
            return
        }
    }

    inline fun obj(each: (String) -> Unit) {
        take('{')
        if (tryTake('}')) return
        while (true) {
            val k = string()
            take(':')
            each(k)
            if (tryTake(',')) continue
            take('}')
            return
        }
    }

    fun string(): String {
        take('"')
        val start = p
        while (p < end) {
            val c = b[p]
            if (c == QUOTE) return String(b, start, p++ - start, Charsets.UTF_8)
            if (c == BACKSLASH) return escaped(start)
            p++
        }
        fail("open string")
    }

    private fun escaped(start: Int): String {
        val out = StringBuilder(String(b, start, p - start, Charsets.UTF_8))
        while (p < end) {
            val c = b[p]
            if (c == QUOTE) { p++; return out.toString() }
            if (c == BACKSLASH) {
                if (p + 1 >= end) fail("open escape")
                when (val e = b[p + 1].toInt().toChar()) {
                    'n' -> out.append('\n'); 't' -> out.append('\t'); 'r' -> out.append('\r'); 'b' -> out.append('\b'); 'f' -> out.append('\u000C')
                    'u' -> {
                        if (p + 6 > end) fail("short escape")
                        out.append(String(b, p + 2, 4, Charsets.US_ASCII).toIntOrNull(16)?.toChar() ?: fail("bad escape")); p += 4
                    }
                    else -> out.append(e)
                }
                p += 2
            } else {
                val from = p
                while (p < end && b[p] != QUOTE && b[p] != BACKSLASH) p++
                out.append(String(b, from, p - from, Charsets.UTF_8))
            }
        }
        fail("open string")
    }

    fun int(): Int {
        if (peek() == 'n') { skip(); return 0 }
        val start = p
        while (p < end && (b[p] in ZERO..NINE || b[p] == MINUS || b[p] == DOT || b[p] == 'e'.code.toByte() || b[p] == 'E'.code.toByte() || b[p] == '+'.code.toByte())) p++
        return String(b, start, p - start, Charsets.US_ASCII).toDoubleOrNull()?.toInt() ?: fail("expected a number")
    }

    /** A string, or "" for null and anything else. */
    fun stringOrEmpty(): String = if (peek() == '"') string() else { skip(); "" }

    fun skip() {
        when (peek()) {
            '"' -> { p++; while (p < end) { when (b[p]) { QUOTE -> { p++; return }; BACKSLASH -> p += 2; else -> p++ } }; fail("open string") }
            '[', '{' -> {
                var depth = 0
                while (p < end) when (b[p].toInt().toChar()) {
                    '"' -> skip()
                    '[', '{' -> { depth++; p++ }
                    ']', '}' -> { p++; if (--depth == 0) return }
                    else -> p++
                }
                fail("open value")
            }
            else -> while (p < end && b[p].toInt().toChar() !in ",]}") p++
        }
    }

    companion object {
        private const val SPACE = ' '.code.toByte(); private const val NL = '\n'.code.toByte(); private const val CR = '\r'.code.toByte(); private const val TAB = '\t'.code.toByte()
        private const val QUOTE = '"'.code.toByte(); private const val BACKSLASH = '\\'.code.toByte()
        private const val ZERO = '0'.code.toByte(); private const val NINE = '9'.code.toByte(); private const val MINUS = '-'.code.toByte(); private const val DOT = '.'.code.toByte()
    }
}

/**
 * Copies a JSON array to [out] and notes where each of its elements starts. With these offsets one definition
 * is read from the file when its word is opened, instead of keeping all 17 MB in memory.
 * The result has one more entry than the array: the end of the last element + 1.
 */
fun indexJsonArray(input: InputStream, out: OutputStream): IntArray {
    var offsets = IntArray(40_000)
    var n = 0
    var depth = 0; var inString = false; var escape = false; var pending = false; var closed = false
    var pos = 0
    val buf = ByteArray(64 * 1024)
    fun mark(at: Int) { if (n == offsets.size) offsets = offsets.copyOf(n * 2); offsets[n++] = at }
    while (true) {
        val got = input.read(buf)
        if (got < 0) break
        out.write(buf, 0, got)
        for (i in 0 until got) {
            val c = buf[i].toInt()
            if (inString) {
                if (escape) escape = false else if (c == '\\'.code) escape = true else if (c == '"'.code) inString = false
            } else when (c) {
                ' '.code, '\n'.code, '\r'.code, '\t'.code -> {}
                '['.code, '{'.code -> { if (pending && depth == 1) { mark(pos); pending = false }; depth++; if (depth == 1) { if (c != '['.code) throw IOException("not an array"); pending = true } }
                ']'.code, '}'.code -> { depth--; if (depth == 0) { mark(pos + 1); closed = true } }
                ','.code -> if (depth == 1) pending = true
                else -> { if (pending && depth == 1) { mark(pos); pending = false }; if (c == '"'.code) inString = true }
            }
            pos++
        }
    }
    if (!closed) throw IOException("the file is incomplete")
    return offsets.copyOf(n)
}
