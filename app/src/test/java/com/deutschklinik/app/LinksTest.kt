package com.deutschklinik.app

import android.app.Application
import android.net.Uri
import com.deutschklinik.app.net.AppJson
import com.deutschklinik.app.state.Route
import com.deutschklinik.app.state.Tab
import com.deutschklinik.core.grammar.Catalog
import com.deutschklinik.core.grammar.ChapterMeta
import com.deutschklinik.core.grammar.Group
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class LinksTest {
    @Test fun vocabularyIdsOpenOnTheVocabTabEvenWithGrammarLinks() {
        val g = AppGraph(RuntimeEnvironment.getApplication())
        // Before any catalogue is cached: fallback recognises 201..299 as vocabulary.
        Links.open(Uri.parse("deutschklinik://g/201"), g)
        assertEquals(Tab.Vocab, g.app.tab)
        assertEquals(Route.Chapter(201), g.app.stack(Tab.Vocab).last())

        Links.open(Uri.parse("deutschklinik://g/5"), g)
        assertEquals(Tab.Grammar, g.app.tab)
        assertEquals(Route.Chapter(5), g.app.stack(Tab.Grammar).last())

        // With a cached catalogue, the catalogue decides even for custom ids.
        val cat = Catalog(
            groups = listOf(
                Group("V", vocab = true, chapters = listOf(ChapterMeta(350, "99", "Custom", "", "B2", ready = true, vocab = true))),
                Group("G", vocab = false, chapters = listOf(ChapterMeta(255, "55", "Grammar", "", "B2", ready = true, vocab = false))),
            ),
        )
        g.files.writeText("site/catalog.json", AppJson.encodeToString(Catalog.serializer(), cat))
        Links.open(Uri.parse("deutschklinik://g/350/grs-u"), g)
        assertEquals(Tab.Vocab, g.app.tab)
        assertEquals(Route.Chapter(350, "grs-u"), g.app.stack(Tab.Vocab).last())

        Links.open(Uri.parse("deutschklinik://v/255"), g)
        assertEquals(Tab.Grammar, g.app.tab)
        assertEquals(Route.Chapter(255), g.app.stack(Tab.Grammar).last())
    }
}
