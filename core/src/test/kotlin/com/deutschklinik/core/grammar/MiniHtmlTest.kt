package com.deutschklinik.core.grammar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MiniHtmlTest {
    private fun flat(list: List<Html>): String = list.joinToString("") { when (it) { is Html.Text -> it.text; is Html.Element -> "<${it.tag}>" + flat(it.children) + "</${it.tag}>" } }

    @Test fun `a table keeps rows, cells and styles`() {
        val t = Html.parse("<table class=\"gr-tbl\"><tr><th colspan=2>Zeit</th></tr><tr><td style=\"color:var(--ac);font-size:1.1rem\">um <b>acht</b></td><td>&uuml; &amp; &lt;</td></tr></table>")
        assertEquals("<table><tr><th>Zeit</th></tr><tr><td>um <b>acht</b></td><td>&uuml; & <</td></tr></table>", flat(t))
        val table = t.single() as Html.Element; assertTrue(table.has("gr-tbl"))
        val cell = ((table.children[1] as Html.Element).children[0] as Html.Element); assertEquals("1.1rem", cell.style["font-size"]); assertEquals("var(--ac)", cell.style["color"])
        assertEquals("2", ((table.children[0] as Html.Element).children[0] as Html.Element).attrs["colspan"])
    }

    @Test fun `a drawing keeps its source, also with a sign in an attribute`() {
        val svg = "<svg viewBox=\"0 0 9 9\"><g data-cap=\"a > b\"><path d=\"M0 0\"/></g></svg>"; val t = Html.parse("<p>vor</p>$svg<p>nach</p>")
        assertEquals(svg, (t[1] as Html.Element).source); assertEquals("<p>nach</p>", flat(t.drop(2)))
    }

    @Test fun `unclosed and unknown tags never lose text`() {
        assertEquals("<p>eins<b>zwei<br></br>drei</b></p>", flat(Html.parse("<p>eins<b>zwei<br>drei</p>")))
        assertEquals("a<foo>b</foo>", flat(Html.parse("a<foo>b"))); assertEquals("5 <", flat(Html.parse("5 <"))); assertTrue(Html.parse("").isEmpty())
    }
}
