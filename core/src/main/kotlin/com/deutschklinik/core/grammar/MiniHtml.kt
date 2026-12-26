package com.deutschklinik.core.grammar

import com.deutschklinik.core.dictionary.DefinitionParser

/** The few HTML tags used in info boxes and notices of the vocabulary topics. A drawing keeps its source in [Element.source]. */
sealed interface Html {
    data class Text(val text: String) : Html
    data class Element(val tag: String, val attrs: Map<String, String> = emptyMap(), val children: List<Html> = emptyList(), val source: String = "") : Html {
        /** Inline CSS as a map: "font-size" → "1.15rem". */
        val style: Map<String, String> by lazy { attrs["style"].orEmpty().split(';').mapNotNull { d -> d.indexOf(':').takeIf { it > 0 }?.let { d.substring(0, it).trim().lowercase() to d.substring(it + 1).trim() } }.toMap() }
        fun has(name: String) = attrs["class"].orEmpty().split(' ').contains(name)
        val inline: Boolean get() = tag in INLINE
    }

    companion object {
        private val INLINE = setOf("b", "strong", "i", "em", "u", "s", "small", "span", "a", "br", "sup", "sub")
        private val VOID = setOf("br", "hr", "img", "input")
        private val ATTR = Regex("([\\w:-]+)(?:\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s\"'>]+)))?")

        /** Unknown or unclosed tags never throw: what is inside them stays readable. */
        fun parse(s: String): List<Html> {
            class Open(val tag: String, val attrs: Map<String, String>) { val children = ArrayList<Html>() }
            val stack = ArrayList<Open>().apply { add(Open("", emptyMap())) }
            fun close() { val o = stack.removeAt(stack.lastIndex); stack.last().children.add(Element(o.tag, o.attrs, o.children)) }
            var i = 0
            while (i < s.length) {
                val lt = s.indexOf('<', i)
                if (lt < 0 || lt == s.length - 1) { stack.last().text(s.substring(i)) { children.add(it) }; break }
                if (lt > i) stack.last().text(s.substring(i, lt)) { children.add(it) }
                val gt = end(s, lt); if (gt < 0) break
                val body = s.substring(lt + 1, gt); i = gt + 1
                if (body.startsWith("!")) continue
                if (body.startsWith("/")) {
                    val tag = body.drop(1).trim().lowercase()
                    if (stack.any { it.tag == tag }) while (stack.size > 1) { val done = stack.last().tag == tag; close(); if (done) break }
                    continue
                }
                val tag = body.takeWhile { it.isLetterOrDigit() }.lowercase(); if (tag.isEmpty()) continue
                val attrs = attributes(body.drop(tag.length))
                when {
                    tag == "svg" -> { val stop = s.indexOf("</svg>", i, ignoreCase = true).let { if (it < 0) s.length else it + 6 }; stack.last().children.add(Element("svg", attrs, source = s.substring(lt, stop))); i = stop }
                    tag in VOID || body.endsWith("/") -> stack.last().children.add(Element(tag, attrs))
                    else -> stack.add(Open(tag, attrs))
                }
            }
            while (stack.size > 1) close()
            return stack[0].children
        }

        private inline fun <T> T.text(t: String, add: T.(Text) -> Unit) { if (t.isNotEmpty()) add(Text(DefinitionParser.entities(t))) }
        fun attributes(s: String): Map<String, String> = ATTR.findAll(s).associate { m -> m.groupValues[1].lowercase() to DefinitionParser.entities(m.groupValues[2] + m.groupValues[3] + m.groupValues[4]) }
        /** The ">" that ends a tag; those inside quoted attributes don't count. */
        private fun end(s: String, from: Int): Int { var q = ' '; for (k in from until s.length) { val c = s[k]; if (q != ' ') { if (c == q) q = ' ' } else if (c == '"' || c == '\'') q = c else if (c == '>') return k }; return -1 }
    }
}
