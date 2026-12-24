package com.deutschklinik.core.dictionary

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** An entry made with AI for a word the book doesn't have; everyone sees the reviewed ones. */
class AiEntry(
    val word: String, val article: String, val pos: String, val forms: String, val english: String,
    val senses: List<Sense>, val queries: List<String>,
) {
    class Example(val text: String, val source: String, val url: String, val year: String)
    class Sense(val definition: String, val examples: List<Example>)

    /** `aiToDf()`: the same markup as a book definition, so the word page needs one renderer only. */
    fun definitionHtml(): String {
        val head = "<b>${esc(word)}</b> " + (if (article.isEmpty()) "" else "<i class=\"g\">${esc(article)};</i> ") +
            (if (forms.isEmpty()) "" else esc(forms) + " ") + (if (english.isEmpty()) "" else "<i class=\"g\">engl. ${esc(english)}</i>")
        return head + " " + senses.mapIndexed { k, s ->
            "<span class=\"sn\">${k + 1}</span> ${esc(s.definition)} " + s.examples.joinToString("") { x ->
                "<small>|</small> <i class=\"g\">${esc(x.text)}</i> <a class=\"exsrc\" href=\"${esc(x.url.ifEmpty { "#" })}\" target=\"_blank\" rel=\"noopener\">— ${esc(x.source)}${if (x.year.isEmpty()) "" else ", " + esc(x.year)}</a> "
            }
        }.joinToString(" ")
    }

    companion object {
        val POS = mapOf(
            "Substantiv" to "n", "Verb" to "v", "Adjektiv" to "adj", "Adverb" to "adv", "Präposition" to "prp",
            "Konjunktion" to "kon", "Pronomen" to "pro", "Partikel" to "ptk",
        )
        private val WORD = Regex("^[A-Za-zÄÖÜäöüß][A-Za-zÄÖÜäöüß -]+$")

        /** Whether a search without results may offer to make an entry. */
        fun canAskFor(query: String): Boolean = query.trim().let { it.length >= 3 && WORD.matches(it) }

        fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;")

        private fun text(e: JsonElement?): String = (e as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content.orEmpty()
        private fun string(e: JsonElement?): String? = (e as? JsonPrimitive)?.takeIf { it.isString }?.content

        fun parseList(json: String): List<AiEntry> =
            (runCatching { Json.parseToJsonElement(json) }.getOrNull() as? JsonArray)?.mapNotNull(::parse).orEmpty()

        /** Null when a part is missing that the page needs; the site skips such entries too. */
        fun parse(e: JsonElement?): AiEntry? {
            val x = e as? JsonObject ?: return null
            val w = string(x["w"])?.takeIf { it.isNotEmpty() } ?: return null
            val senses = (x["senses"] as? JsonArray ?: return null).map { s ->
                val ex = ((s as? JsonObject ?: return null)["ex"] as? JsonArray ?: return null).map { q ->
                    val o = q as? JsonObject ?: return null
                    Example(string(o["t"]) ?: return null, text(o["src"]), text(o["url"]), text(o["y"]))
                }
                Sense(text(s["d"]), ex)
            }
            return AiEntry(w, text(x["ar"]), text(x["ps"]), text(x["forms"]), text(x["en"]), senses, (x["q"] as? JsonArray)?.mapNotNull(::string).orEmpty())
        }
    }
}
