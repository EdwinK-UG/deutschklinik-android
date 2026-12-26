package com.deutschklinik.app.lab

import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.rive.Fit
import app.rive.Rive
import app.rive.RiveFileSource
import app.rive.ViewModelSource
import app.rive.rememberArtboard
import app.rive.rememberRiveFile
import app.rive.rememberRiveWorker
import app.rive.rememberStateMachine
import app.rive.rememberViewModelInstance
import com.deutschklinik.app.DkApplication
import com.deutschklinik.app.feature.grammar.LessonEngine
import com.deutschklinik.app.feature.grammar.SiteScripts
import com.deutschklinik.app.net.attempt
import com.deutschklinik.app.state.AppConfig
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay

/** Debug builds only: tries the two risky parts, lessons in QuickJS and several Rive characters at once. */
class LabActivity : ComponentActivity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        app.rive.runtime.kotlin.core.Rive.init(applicationContext)
        val graph = (application as DkApplication).graph
        setContent {
            var log by remember { mutableStateOf("") }
            var files by remember { mutableStateOf<Map<String, ByteArray>>(emptyMap()) }
            fun say(s: String) { Log.i("DKLAB", s); log += s + "\n" }
            LaunchedEffect(Unit) {
                attempt {
                    val t0 = System.nanoTime()
                    fun ms(t: Long) = (System.nanoTime() - t) / 1_000_000
                    val s = coroutineScope {
                        val g = async { graph.http.getText("${AppConfig.SITE}/grammatik/grammatik.js") }
                        val c = async { graph.http.getText("${AppConfig.SITE}/grammatik/catalog.js") }
                        val i = async { graph.http.getText("${AppConfig.SITE}/grammatik/illustrations.js") }
                        val v = async { graph.http.getText("${AppConfig.SITE}/grammatik/vocabulary-art.js") }
                        val h = async { graph.http.getText("${AppConfig.SITE}/js/lesson-help.js") }
                        SiteScripts(g.await(), c.await(), i.await(), v.await(), h.await(), null)
                    }
                    say("scripts fetched in ${ms(t0)} ms, ${(s.grammar.length + s.catalog.length + s.illustrations.length) / 1000} KB")
                    val engine = LessonEngine { assets.open(it).bufferedReader().readText() }
                    val t1 = System.nanoTime()
                    val cat = engine.start(s)
                    say("engine started in ${ms(t1)} ms: ${cat.groups.size} groups, ${cat.chapters.size} chapters, ${cat.exercisesByChapter.values.sumOf { it.size }} exercises, films ${cat.films.filter { it.value.hero }.keys}, speak ${cat.speakChapters}")
                    say("help languages ${engine.helpInfo()?.langs}")
                    for (n in listOf(5, 57, 97)) {
                        val script = graph.http.get("${AppConfig.SUPABASE}/functions/v1/lessons?chapter=$n", mapOf("apikey" to AppConfig.SUPABASE_PUBLIC_KEY)).text
                        val t2 = System.nanoTime()
                        engine.register(n, script)
                        val ch = engine.chapter(n)
                        say("chapter $n in ${ms(t2)} ms: ${ch.understand.size} blocks (${ch.understand.map { it.type }.distinct()}), ${ch.exercises.size} exercises, ${ch.exercises.sumOf { it.parsed().size }} items, hero ${ch.heroSVG?.length}")
                    }
                    say("QUICKJS OK")
                }.onFailure { say("LESSONS FAILED: $it") }
                attempt {
                    files = listOf("c01", "a02", "a03", "c02").associateWith { graph.http.get("${AppConfig.SITE}/tools/liv3d/models/cast/2d/$it.riv").body }
                    say("riv files: " + files.mapValues { it.value.size / 1024 })
                }.onFailure { say("RIVE FILES FAILED: $it") }
            }
            Column(Modifier.fillMaxSize().background(Color(0xFFF4F1EC)).safeDrawingPadding().padding(12.dp)) {
                Row(Modifier.fillMaxWidth().height(240.dp).background(Color(0xFFE9DCC6)), verticalAlignment = Alignment.Bottom) {
                    if (files.isNotEmpty()) {
                        val worker = rememberRiveWorker()
                        files.entries.forEachIndexed { i, (id, bytes) ->
                            Figure(worker, id, bytes, i, Modifier.weight(1f).fillMaxHeight(), ::say)
                        }
                    }
                }
                Text(log, Modifier.verticalScroll(rememberScrollState()), fontSize = 11.sp, color = Color.Black)
            }
        }
    }
}

@Composable
private fun Figure(worker: app.rive.core.CommandQueue, id: String, bytes: ByteArray, i: Int, m: Modifier, say: (String) -> Unit) {
    val file = rememberRiveFile(remember(bytes) { RiveFileSource.Bytes(bytes) }, worker)
    when (file) {
        is app.rive.Result.Loading -> Unit
        is app.rive.Result.Error -> LaunchedEffect(Unit) { say("$id: ${file.throwable}") }
        is app.rive.Result.Success -> {
            val f = file.value
            val board = rememberArtboard(f, "${id.uppercase()} 3q")
            val machine = rememberStateMachine(board, "Character")
            val vm = rememberViewModelInstance(f, ViewModelSource.DefaultForArtboard(board).defaultInstance())
            Rive(f, m, playing = true, artboard = board, stateMachine = machine, viewModelInstance = vm, fit = Fit.Contain(app.rive.Alignment.BottomCenter))
            LaunchedEffect(vm) {
                say("$id ready")
                delay(400L * i)
                while (true) {
                    vm.setBoolean("talking", true); vm.setEnum("face", "laugh"); vm.fireTrigger("wave"); delay(2500)
                    vm.setBoolean("talking", false); vm.setBoolean("walking", true); vm.setEnum("face", "happy"); delay(2000)
                    vm.setBoolean("walking", false); vm.setBoolean("facingLeft", i % 2 == 0); delay(800)
                }
            }
        }
    }
}
