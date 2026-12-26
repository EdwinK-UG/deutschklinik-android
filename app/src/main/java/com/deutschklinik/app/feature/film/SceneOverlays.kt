package com.deutschklinik.app.feature.film

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.deutschklinik.app.ui.Dk
import com.deutschklinik.app.ui.DkType
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** Placement & fit solver matching `grammatik/buehne/platz.js`. */
object Platz {
    data class SpotCandidate(val x: Float, val y: Float, val side: String = "up", val cost: Float = 0f, val dy: Float = 0f)
    data class SpotResult(val x: Float, val y: Float, val side: String, val score: Float, val index: Int)

    fun margin(wCss: Float): Float = max(8f, (wCss * 0.012f).roundToInt().toFloat())

    fun overlap(a: StageRect, b: StageRect): Float {
        val w = min(a.x + a.w, b.x + b.w) - max(a.x, b.x)
        val h = min(a.y + a.h, b.y + b.h) - max(a.y, b.y)
        return if (w > 0f && h > 0f) w * h else 0f
    }

    fun fitScale(w: Float, h: Float, stageW: Float, stageH: Float, m: Float = margin(stageW)): Float =
        max(0.3f, min(1f, min((stageW - 2f * m) / max(1f, w), (stageH - 2f * m) / max(1f, h))))

    fun bestSpot(
        cands: List<SpotCandidate>,
        w: Float,
        h: Float,
        stageW: Float,
        stageH: Float,
        busy: List<StageRect>,
        speaker: String? = null,
        prevIndex: Int? = null,
        faces: Boolean = false,
        m: Float = margin(stageW),
    ): SpotResult {
        fun fit(v: Float, lo: Float, hi: Float) = if (hi < lo) (lo + hi) / 2f else v.coerceIn(lo, hi)
        var best: SpotResult? = null
        cands.forEachIndexed { i, c ->
            var x = fit(c.x, m, stageW - w - m)
            var y = fit(c.y, m, stageH - h - m)
            // Keep clear of top-right corner buttons (CC, sound, fullscreen)
            if (y < 52f && x + w > stageW - 96f) {
                if (stageW - 96f - w >= m) x = stageW - 96f - w
                else y = fit(52f, m, stageH - h - m)
            }
            val box = StageRect(x, y, w, h)
            var score = i * 30f + c.cost
            for (q0 in busy) {
                val q = if (c.dy != 0f) q0.copy(y = q0.y + c.dy) else q0
                var ov = overlap(box, q)
                if (faces) ov += 5f * overlap(box, q.copy(h = q.h * 0.3f))
                if (q.who != null && q.who == speaker) ov *= 2f
                score += ov
            }
            if (prevIndex != null && prevIndex == i) score *= 0.75f
            if (best == null || score < best!!.score) {
                best = SpotResult(x, y, c.side, score, i)
            }
        }
        return best ?: SpotResult(m, m, "none", 0f, 0)
    }
}

/* ---------- Overlay state classes ---------- */

data class BubbleState(
    val on: Boolean = false,
    val who: String? = null,
    val kind: String = "say", // say | think | wish
    val pic: String? = null,
    val icon: String? = null,
    val text: String? = null,
    val strip: List<StripToken> = emptyList(),
    val clamp: Boolean = false,
    val t0: Float = 0f,
    val popAt: Float? = null,
)

data class BoardActiveState(
    val lineId: String,
    val board: BoardEntry.Content,
    val progress: Float,
    val linePlain: String,
    val strips: Map<String, List<StripToken>>,
    val t0: Float,
)

data class WheelOverlayState(val pre: String, val from: String, val to: String, val post: String, val fromPost: String?, val turned: Boolean)
data class LampItemState(val genre: String, val text: String, val lit: Boolean)

/* ---------- Sentence strip (`satzband.js`) ---------- */

fun seatLabel(parts: List<StripToken>, i: Int, lang: String): String {
    val p = parts.getOrNull(i) ?: return ""
    val v = parts.indexOfFirst { it.r == "v" }
    val hasC = parts.firstOrNull()?.r == "c"
    return when {
        p.r == "c" -> "0"
        p.r == "v" -> (i + 1 - if (hasC) 1 else 0).toString()
        i == (if (hasC) 1 else 0) && v != i -> "1"
        p.r == "t" && i == parts.lastIndex -> SceneUi.t(lang, "end")
        else -> ""
    }
}

@Composable
fun SatzbandDisplay(
    parts: List<StripToken>,
    cases: Boolean,
    clampOn: Boolean,
    clampSlip: Boolean = false,
    highlighted: Map<String, String?> = emptyMap(),
    badIndex: Int = -1,
    lang: String = "en",
    onBoard: Boolean = false,
    modifier: Modifier = Modifier,
) {
    if (parts.isEmpty()) return
    val c = Dk.c
    val hasV = parts.indexOfFirst { it.r == "v" }
    val hasT = parts.size > 1 && parts.last().r == "t"

    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        // Optional gold/red clamp bracket connecting verb engine (v) to end wagon (t)
        if (clampOn && hasV >= 0 && hasT) {
            val bracketColor = if (clampSlip) c.bad else Color(0xFF1F6FEB)
            Canvas(Modifier.fillMaxWidth().height(14.dp).padding(horizontal = 18.dp)) {
                val yBot = size.height
                val yTop = 3.dp.toPx()
                val frac1 = (hasV + 0.5f) / parts.size
                val frac2 = (parts.lastIndex + 0.5f) / parts.size
                val x1 = size.width * frac1
                val x2 = size.width * frac2
                val p = Path().apply { moveTo(x1, yBot); lineTo(x1, yTop); lineTo(x2, yTop); lineTo(x2, yBot) }
                drawPath(p, bracketColor, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            itemVerticalAlignment = Alignment.Bottom,
        ) {
            parts.forEachIndexed { idx, tok ->
                val seat = seatLabel(parts, idx, lang)
                val hl = highlighted.containsKey(tok.id)
                val hlLabel = highlighted[tok.id]
                val isBad = idx == badIndex
                WagonChip(tok, seat, cases, hl, hlLabel, isBad, onBoard)
            }
        }
    }
}

@Composable
private fun WagonChip(
    tok: StripToken,
    seat: String,
    cases: Boolean,
    highlighted: Boolean,
    hlLabel: String?,
    isBad: Boolean,
    onBoard: Boolean,
) {
    val c = Dk.c
    val bg: Color
    val ink: Color
    val borderCol: Color
    val dashed: Boolean
    when {
        tok.r == "v" -> { bg = Color(0xFF20242B); ink = Color(0xFFF6F4EF); borderCol = Color(0xFF20242B); dashed = false }
        tok.r == "t" -> { bg = Color(0xFFFFFDF8); ink = Color(0xFF20242B); borderCol = Color(0xFF20242B); dashed = true }
        cases && tok.r == "n" -> { bg = Color(0xFFFCF0D9); ink = Color(0xFFB8730A); borderCol = Color(0xFFB8730A); dashed = false }
        cases && tok.r == "a" -> { bg = Color(0xFFDCF3EF); ink = Color(0xFF0B8579); borderCol = Color(0xFF0B8579); dashed = false }
        cases && tok.r == "d" -> { bg = Color(0xFFF1EAFE); ink = Color(0xFF7C3AED); borderCol = Color(0xFF7C3AED); dashed = false }
        cases && tok.r == "g" -> { bg = Color(0xFFE6EBF1); ink = Color(0xFF4B5D73); borderCol = Color(0xFF4B5D73); dashed = false }
        else -> { bg = Color(0xFFFFFDF8); ink = Color(0xFF20242B); borderCol = Color(0xFFE7E2D7); dashed = tok.r == "c" }
    }
    val shape = RoundedCornerShape(10.dp)
    val finalBorder = when {
        isBad -> c.bad
        highlighted -> Color(0xFFF2C94C)
        else -> borderCol
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        if (seat.isNotEmpty()) {
            val seatBg = if (tok.r == "v") Color(0xFF1F6FEB) else Color.Transparent
            val seatInk = if (tok.r == "v") Color.White else if (onBoard) Color(0xFFDFE6DC) else Color(0xFF6B7482)
            Text(
                seat,
                Modifier
                    .padding(bottom = 2.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(seatBg)
                    .padding(horizontal = if (tok.r == "v") 5.dp else 2.dp, vertical = 1.dp),
                color = seatInk,
                style = DkType.inter(10.5f, FontWeight.Bold, 1f),
            )
        }
        Box {
            Box(
                Modifier
                    .clip(shape)
                    .background(bg)
                    .then(
                        if (dashed) Modifier.drawBehind {
                            drawRoundRect(
                                finalBorder,
                                cornerRadius = CornerRadius(10.dp.toPx()),
                                style = Stroke(width = 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 6f))),
                            )
                        } else Modifier.border(if (highlighted || isBad) 2.5.dp else 1.5.dp, finalBorder, shape)
                    )
                    .padding(horizontal = 8.dp, vertical = 5.dp)
            ) {
                Text(
                    SceneMarkup.plain(tok.w),
                    color = ink,
                    style = DkType.inter(14.5f, FontWeight.SemiBold, 1.15f),
                    maxLines = 1,
                )
            }
            if (cases && tok.r in setOf("n", "a", "d", "g")) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 5.dp, y = (-6).dp)
                        .size(16.dp)
                        .clip(CircleShape)
                        .background(borderCol),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(tok.r.uppercase(), color = Color.White, style = DkType.inter(9.5f, FontWeight.ExtraBold, 1f))
                }
            }
        }
        if (!hlLabel.isNullOrBlank()) {
            Text(
                SceneMarkup.plain(hlLabel),
                Modifier
                    .padding(top = 3.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFFF2C94C))
                    .padding(horizontal = 6.dp, vertical = 1.dp),
                color = Color(0xFF2A2F3A),
                style = DkType.inter(11.5f, FontWeight.Bold, 1.15f),
            )
        }
    }
}

/* ---------- Speech / Thought / Wish Bubble (`blase.js`) ---------- */

@Composable
fun SceneBubbleOverlay(
    bubble: BubbleState,
    assets: BakedAssets,
    anchor: StageRect?,
    occupied: List<StageRect>,
    stageW: Float,
    stageH: Float,
    roomy: Boolean,
    cases: Boolean,
    inPractice: Boolean,
    lang: String,
    sceneTimeProvider: () -> Float,
    frameTickProvider: () -> Int,
    onOverChanged: (Triple<Float, Float, Float>?) -> Unit,
) {
    if (!bubble.on) {
        onOverChanged(null)
        return
    }
    val density = LocalDensity.current
    var boxW by remember(bubble.t0) { mutableFloatStateOf(if (stageW < 520f) 180f else 260f) }
    var boxH by remember(bubble.t0) { mutableFloatStateOf(96f) }
    var prevIdx by remember(bubble.t0) { mutableStateOf<Int?>(null) }

    val m = Platz.margin(stageW)
    val k = Platz.fitScale(boxW, boxH, stageW, stageH, m)
    val w = boxW * k; val h = boxH * k
    val gap = if (bubble.kind == "think" || bubble.kind == "wish") 22f else 16f
    val besideCost = if (roomy && stageW < 520f) 1e5f else 0f

    val cands = if (anchor == null) {
        listOf(
            Platz.SpotCandidate((stageW - w) / 2f, m, "none"),
            Platz.SpotCandidate(m, m, "none"),
            Platz.SpotCandidate(stageW - w - m, m, "none"),
        )
    } else {
        val ax = anchor.x + anchor.w / 2f; val ay = anchor.y + anchor.h * 0.04f
        fun far(x: Float) = if (!roomy) 400f else 400f + 40f * max(0f, max(x - ax, ax - x - w))
        listOf(
            Platz.SpotCandidate(ax - w / 2f, ay - h - gap, "up"),
            Platz.SpotCandidate(ax - w * 0.15f, ay - h - gap, "up"),
            Platz.SpotCandidate(ax - w * 0.85f, ay - h - gap, "up"),
            Platz.SpotCandidate(ax + anchor.w * 0.6f + gap, ay - h * 0.3f, "right", besideCost),
            Platz.SpotCandidate(ax - anchor.w * 0.6f - gap - w, ay - h * 0.3f, "left", besideCost),
            Platz.SpotCandidate(m, m, "up", far(m)),
            Platz.SpotCandidate(stageW - w - m, m, "up", far(stageW - w - m)),
        )
    }
    val spot = Platz.bestSpot(cands, w, h, stageW, stageH, occupied, bubble.who, prevIdx, faces = roomy, m = m)
    prevIdx = spot.index
    val topBound = if (stageW - 96f - w >= m) m else 52f
    onOverChanged(Triple(spot.x, w, if (spot.side == "up") topBound + h + 8f else spot.y + h - 7f))

    val isWish = bubble.kind == "wish"
    val isThink = bubble.kind == "think" || isWish
    val popAt = bubble.popAt

    Box(Modifier.fillMaxSize()) {
        // Tail & optional pop sparkles
        if (anchor != null && spot.side != "none" && popAt == null) {
            val ax = anchor.x + anchor.w / 2f; val ay = anchor.y + anchor.h * 0.04f
            val bx = when (spot.side) {
                "up" -> ax.coerceIn(spot.x + 18f, max(spot.x + 18f, spot.x + w - 18f))
                "right" -> spot.x + 2f
                else -> spot.x + w - 2f
            }
            val by = when (spot.side) {
                "up" -> spot.y + h - 2f
                else -> ay.coerceIn(spot.y + 16f, max(spot.y + 16f, spot.y + h - 16f))
            }
            val tx = ax + when (spot.side) { "right" -> anchor.w * 0.35f; "left" -> -anchor.w * 0.35f; else -> 0f }
            val ty = ay - if (spot.side == "up") 6f else 0f
            val tailFill = if (isWish) Color(0xFFF6EFFF) else Color(0xFFFFFDF8)
            val tailStroke = if (isWish) Color(0xFFB48CF0) else if (isThink) Color(0xFF6B7482) else Color(0xFF2A2F3A)
            Canvas(Modifier.fillMaxSize()) {
                val d = this.density
                if (isThink) {
                    val ks = floatArrayOf(0.3f, 0.58f, 0.82f)
                    val rs = floatArrayOf(7f, 5f, 3.4f)
                    for (i in 0..2) {
                        val cx = (bx + (tx - bx) * ks[i]) * d
                        val cy = (by + (ty - by) * ks[i]) * d
                        drawCircle(tailFill, rs[i] * d, Offset(cx, cy))
                        drawCircle(tailStroke, rs[i] * d, Offset(cx, cy), style = Stroke(1.8f * d))
                    }
                } else {
                    val dx = tx - bx; val dy = ty - by; val len = max(1f, hypot(dx, dy))
                    val nx = -dy / len; val ny = dx / len
                    val reach = if (roomy) min(0.82f, 70f / len) else 0.82f
                    val ex = bx + dx * reach; val ey = by + dy * reach
                    val sw = if (len > 120f) 6f else 9f
                    val p = Path().apply {
                        moveTo((bx + nx * sw) * d, (by + ny * sw) * d)
                        lineTo(ex * d, ey * d)
                        lineTo((bx - nx * sw) * d, (by - ny * sw) * d)
                        close()
                    }
                    drawPath(p, tailFill)
                    drawPath(p, tailStroke, style = Stroke(1.8f * d, join = StrokeJoin.Round))
                }
            }
        }
        if (popAt != null) {
            Canvas(Modifier.fillMaxSize()) {
                val _t = frameTickProvider()
                val popT = ((sceneTimeProvider() - popAt) / 0.35f).coerceIn(0f, 1f)
                val d = this.density
                val cx = (spot.x + w / 2f) * d; val cy = (spot.y + h / 2f) * d
                val dist = 0.45f * max(w, h) * d * popT
                for (i in 0 until 12) {
                    val ang = (i / 12.0) * 2.0 * PI
                    val sx = cx + cos(ang).toFloat() * dist
                    val sy = cy + sin(ang).toFloat() * dist
                    drawCircle(Color(0xFFFBF6FF).copy(alpha = 1f - popT), (4.5f * (1f - 0.5f * popT)) * d, Offset(sx, sy))
                }
            }
        }

        val shape = RoundedCornerShape(if (isThink) 26.dp else 18.dp)
        val borderCol = if (isWish) Color(0xFFB48CF0) else if (isThink) Color(0xFF6B7482) else Color(0xFF2A2F3A)
        val bgMod = if (isWish) {
            Modifier.background(Brush.linearGradient(listOf(Color(0xFFFDFAFF), Color(0xFFEFE4FF))), shape)
        } else {
            Modifier.background(Color(0xFFFFFDF8), shape)
        }
        val compactRow = (inPractice || (roomy && stageW < 520f)) && !bubble.pic.isNullOrEmpty() && !bubble.text.isNullOrEmpty()
        val picW = if (inPractice) 64.dp else if (stageW < 520f) 112.dp else 176.dp
        val picH = if (inPractice) 40.dp else if (stageW < 520f) 70.dp else 110.dp

        Box(
            Modifier
                .offset(spot.x.dp, spot.y.dp)
                .widthIn(max = min(stageW * 0.92f, 560f).dp)
                .onSizeChanged { sz ->
                    val nw = sz.width / density.density; val nh = sz.height / density.density
                    if (nw > 4f && nh > 4f) { boxW = nw; boxH = nh }
                }
                .graphicsLayer {
                    val popT = popAt?.let { ((sceneTimeProvider() - it) / 0.35f).coerceIn(0f, 1f) }
                    val popSc = if (popT != null) 1f + 0.15f * popT else 1f
                    scaleX = k * popSc; scaleY = k * popSc
                    alpha = if (popT != null) 1f - popT else 1f
                    transformOrigin = TransformOrigin(0f, 0f)
                }
                .shadow(6.dp, shape)
                .clip(shape)
                .then(bgMod)
                .border(2.dp, borderCol, shape)
                .padding(horizontal = 11.dp, vertical = 7.dp)
        ) {
            if (compactRow) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    BubblePictureBox(bubble.pic!!, bubble.icon, assets, { sceneTimeProvider() - bubble.t0 }, frameTickProvider, picW, picH)
                    Text(
                        SceneMarkup.annotated(bubble.text, roomyBubble = roomy),
                        color = Color(0xFF2A2F3A),
                        style = DkType.inter(14f, FontWeight.SemiBold, 1.28f),
                    )
                }
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (!bubble.pic.isNullOrEmpty()) {
                        BubblePictureBox(bubble.pic, bubble.icon, assets, { sceneTimeProvider() - bubble.t0 }, frameTickProvider, picW, picH)
                    } else if (!bubble.icon.isNullOrEmpty()) {
                        Canvas(Modifier.size(28.dp)) {
                            assets.drawIcon(drawContext.canvas.nativeCanvas, bubble.icon, 0f, 0f, size.width, size.height)
                        }
                    }
                    if (!bubble.text.isNullOrEmpty()) {
                        Text(
                            SceneMarkup.annotated(bubble.text, roomyBubble = roomy),
                            color = Color(0xFF2A2F3A),
                            style = DkType.inter(14.5f, FontWeight.SemiBold, 1.3f),
                            textAlign = TextAlign.Center,
                        )
                    }
                    if (bubble.strip.isNotEmpty() && bubble.text.isNullOrEmpty()) {
                        SatzbandDisplay(bubble.strip, cases = cases, clampOn = bubble.clamp, lang = lang)
                    }
                }
            }
        }
    }
}

@Composable
private fun BubblePictureBox(
    pic: String,
    icon: String?,
    assets: BakedAssets,
    ageProvider: () -> Float,
    frameTickProvider: () -> Int,
    w: androidx.compose.ui.unit.Dp,
    h: androidx.compose.ui.unit.Dp,
) {
    Box(Modifier.size(w, h)) {
        Canvas(Modifier.fillMaxSize()) {
            val _t = frameTickProvider()
            assets.drawPicture(drawContext.canvas.nativeCanvas, pic, ageProvider(), 0f, 0f, size.width, size.height)
        }
        if (!icon.isNullOrEmpty()) {
            Canvas(Modifier.align(Alignment.TopEnd).size(24.dp)) {
                assets.drawIcon(drawContext.canvas.nativeCanvas, icon, 0f, 0f, size.width, size.height)
            }
        }
    }
}

/* ---------- Narrator Chalkboard (`tafel.js` + `details.js` fitBoard) ---------- */

@Composable
fun SceneBoardOverlay(
    active: BoardActiveState?,
    assets: BakedAssets,
    occupied: List<StageRect>,
    actorTopY: Float,
    stageW: Float,
    stageH: Float,
    roomy: Boolean,
    details: Boolean,
    corner: Boolean,
    cases: Boolean,
    lang: String,
    sceneTimeProvider: () -> Float,
    frameTickProvider: () -> Int,
    onOverChanged: (Triple<Float, Float, Float>?) -> Unit,
) {
    if (active == null) {
        onOverChanged(null)
        return
    }
    val board = active.board
    val lineText = active.linePlain
    val len = max(1, lineText.length)
    val p = active.progress

    // Compute monotonically searched reveal thresholds (`when(at)` in `tafel.js`)
    var cursor = 0
    fun threshold(atEl: kotlinx.serialization.json.JsonElement?): Float {
        if (atEl == null) return 0f
        val prim = atEl as? JsonPrimitive ?: return 0f
        prim.doubleOrNull?.let { return it.toFloat() }
        val word = prim.content
        var i = lineText.indexOf(word, cursor)
        if (i < 0) {
            i = lineText.indexOf(word)
            return if (i < 0) 0f else max(0f, i.toFloat() / len - 0.02f)
        }
        cursor = i
        return max(0f, i.toFloat() / len - 0.02f)
    }

    // Pre-evaluate every item's visibility & morph state at current `progress`
    val visibleItems = ArrayList<BoardItemRender>()
    var anySeen = !board.title.isNullOrBlank()
    for (it in board.items) {
        when {
            it["strip"] != null -> {
                val stripId = it.str("strip").orEmpty()
                val tokens = active.strips[stripId] ?: emptyList()
                val hl = LinkedHashMap<String, String?>()
                var clamp = false
                (it["steps"] as? JsonArray)?.forEach { sEl ->
                    val s = sEl as? JsonObject ?: return@forEach
                    if (p >= threshold(s["at"])) {
                        s.str("mark")?.let { mk -> hl[mk] = s.str("label") }
                        if (s.bool("clamp") == true) clamp = true
                    }
                }
                anySeen = true
                visibleItems.add(BoardItemRender.Strip(tokens, hl, clamp))
            }
            it["rows"] != null -> {
                val rows = (it["rows"] as? JsonArray)?.mapNotNull { rEl ->
                    val r = rEl as? JsonObject ?: return@mapNotNull null
                    val th = threshold(r["at"])
                    val shown = r["at"] == null || p >= th
                    val cells = r.strList("c")
                    val fresh = shown && r["at"] != null && (p - th) < 0.14f
                    if (shown) anySeen = true
                    BoardRowRender(cells, shown, fresh)
                } ?: emptyList()
                visibleItems.add(BoardItemRender.Rows(rows))
            }
            it["chips"] != null -> {
                val chips = (it["chips"] as? JsonArray)?.mapNotNull { cEl ->
                    val ch = cEl as? JsonObject ?: return@mapNotNull null
                    val th = threshold(ch["at"])
                    val shown = ch["at"] == null || p >= th
                    if (shown) anySeen = true
                    BoardChipRender(ch.str("t").orEmpty(), ch.str("c"), shown)
                } ?: emptyList()
                visibleItems.add(BoardItemRender.Chips(chips))
            }
            it["morph"] != null -> {
                val morphs = (it["morph"] as? JsonArray)?.mapNotNull { mEl ->
                    val m = mEl as? JsonObject ?: return@mapNotNull null
                    val th = threshold(m["at"])
                    val shown = m["at"] == null || p >= th
                    val toTh = if (m["to"] != null) threshold(m["toAt"]) else 2f
                    val morphed = m["to"] != null && p >= toTh
                    val twinStr = m.str("twin")
                    val twinShown = twinStr != null && p >= threshold(m["twinAt"] ?: m["at"]) && !morphed
                    if (shown) anySeen = true
                    BoardMorphRender(
                        text = if (morphed) m.str("to").orEmpty() else m.str("t").orEmpty(),
                        shown = shown,
                        lit = morphed,
                        stamp = if (morphed && m.str("fx") == "stamp") m.str("stamp") else null,
                        twin = if (twinShown) "${m.str("t").orEmpty()} (${twinStr.orEmpty()})" else null,
                    )
                } ?: emptyList()
                visibleItems.add(BoardItemRender.Morphs(morphs))
            }
            it["cards"] != null -> {
                val cards = (it["cards"] as? JsonArray)?.mapNotNull { cEl ->
                    val cd = cEl as? JsonObject ?: return@mapNotNull null
                    val shown = cd["at"] == null || p >= threshold(cd["at"])
                    if (shown) anySeen = true
                    BoardCardRender(cd.str("pic"), cd.str("icon"), cd.str("t").orEmpty(), shown)
                } ?: emptyList()
                visibleItems.add(BoardItemRender.Cards(cards))
            }
            it["wheels"] != null -> {
                val ats = (it["at"] as? JsonArray)?.toList() ?: emptyList()
                val ws = (it["wheels"] as? JsonArray)?.mapIndexedNotNull { idx, wEl ->
                    val arr = (wEl as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content } ?: return@mapIndexedNotNull null
                    if (arr.size < 4) return@mapIndexedNotNull null
                    val turned = p >= threshold(ats.getOrNull(idx))
                    anySeen = true
                    BoardWheelRender(arr[0], arr[1], arr[2], arr[3], arr.getOrNull(4), turned)
                } ?: emptyList()
                visibleItems.add(BoardItemRender.Wheels(ws))
            }
            it["pic"] != null -> {
                anySeen = true
                visibleItems.add(BoardItemRender.Pic(it.str("pic").orEmpty(), it.str("icon")))
            }
            it["drawers"] != null -> {
                val drs = (it["drawers"] as? JsonArray)?.mapNotNull { dEl ->
                    val dr = dEl as? JsonObject ?: return@mapNotNull null
                    val shown = dr["at"] == null || p >= threshold(dr["at"])
                    val isOpen = if (dr["open"] != null) p >= threshold(dr["open"]) else (dr["items"] as? JsonArray)?.isNotEmpty() == true
                    val sub = (dr["items"] as? JsonArray)?.mapNotNull { xEl ->
                        when (xEl) {
                            is JsonPrimitive -> xEl.content to true
                            is JsonObject -> xEl.str("t").orEmpty() to (xEl["at"] == null || p >= threshold(xEl["at"]))
                            else -> null
                        }
                    } ?: emptyList()
                    if (shown) anySeen = true
                    BoardDrawerRender(dr.str("t").orEmpty(), dr.str("c"), shown, isOpen, sub)
                } ?: emptyList()
                visibleItems.add(BoardItemRender.Drawers(drs))
            }
            it["timeline"] != null -> {
                val tl = it["timeline"] as? JsonObject
                if (tl != null) {
                    anySeen = true
                    val marks = (tl["marks"] as? JsonArray)?.mapNotNull { mEl ->
                        val mk = mEl as? JsonObject ?: return@mapNotNull null
                        val shown = mk["at"] == null || p >= threshold(mk["at"])
                        BoardTlMark(mk.flt("x") ?: 0f, mk.str("t").orEmpty(), mk.bool("flag") == true, shown)
                    } ?: emptyList()
                    val notes = (tl["notes"] as? JsonArray)?.mapNotNull { nEl ->
                        val nt = nEl as? JsonObject ?: return@mapNotNull null
                        val shown = nt["at"] == null || p >= threshold(nt["at"])
                        BoardTlNote(nt.flt("x") ?: 0f, nt.str("t").orEmpty(), nt.intVal("row") ?: 0, shown)
                    } ?: emptyList()
                    val arcs = (tl["arcs"] as? JsonArray)?.mapNotNull { aEl ->
                        val ar = aEl as? JsonObject ?: return@mapNotNull null
                        val shown = ar["at"] == null || p >= threshold(ar["at"])
                        BoardTlArc(ar.flt("from") ?: 0f, ar.flt("to") ?: 1f, ar.str("t"), shown)
                    } ?: emptyList()
                    visibleItems.add(BoardItemRender.Timeline(tl.flt("now"), marks, notes, arcs))
                }
            }
        }
    }

    if (!anySeen) {
        onOverChanged(null)
        return
    }

    // Apply `turn` pagination (`tafel.js` + `details.js`: first `turn` entries drop when newer entries appear)
    val turn = board.turn
    val prunedItems = if (turn != null && turn > 0 && (roomy || details)) {
        visibleItems.map { item ->
            when (item) {
                is BoardItemRender.Chips -> {
                    val shown = item.chips.filter { it.shown }
                    if (shown.size > turn) BoardItemRender.Chips(shown.drop(turn)) else item
                }
                is BoardItemRender.Rows -> {
                    val shown = item.rows.filter { it.shown }
                    if (shown.size > turn) BoardItemRender.Rows(shown.drop(turn)) else item
                }
                else -> item
            }
        }
    } else visibleItems

    val density = LocalDensity.current
    var boxW by remember(active.lineId) { mutableFloatStateOf(min(stageW * 0.9f, 320f)) }
    var boxH by remember(active.lineId) { mutableFloatStateOf(100f) }
    var prevIdx by remember(active.lineId) { mutableStateOf<Int?>(null) }

    val m = Platz.margin(stageW)
    val posX: Float
    val posY: Float
    val scale: Float
    if (details) {
        // `details.js:fitBoard`: centered top (y = 48), scaled to stay strictly above heads!
        val top = 48f
        val space = max(56f, min(actorTopY, stageH * 0.58f) - top - 6f)
        scale = min(1f, min(space / max(1f, boxH), (stageW - 18f) / max(1f, boxW))).coerceAtLeast(0.35f)
        posX = (stageW - boxW * scale) / 2f
        posY = top
        onOverChanged(null)
    } else {
        scale = Platz.fitScale(boxW, boxH, stageW, stageH, m)
        val ow = boxW * scale; val oh = boxH * scale
        val cands = buildList {
            add(Platz.SpotCandidate(m, m))
            add(Platz.SpotCandidate((stageW - ow) / 2f, m))
            add(Platz.SpotCandidate(stageW - ow - m, m))
            if (corner && stageW >= 520f) add(Platz.SpotCandidate(stageW - ow - m, 52f))
        }
        val spot = Platz.bestSpot(cands, ow, oh, stageW, stageH, occupied, prevIndex = prevIdx, faces = roomy, m = m)
        prevIdx = spot.index
        posX = spot.x; posY = spot.y
        onOverChanged(Triple(posX, ow, posY + oh))
    }

    val shape = RoundedCornerShape(16.dp)
    val maxBoardW = min(stageW * 0.94f, if (details) 850f else 720f).dp
    val small = stageW < 520f

    Box(Modifier.fillMaxSize()) {
        val posMod = if (details) {
            Modifier.align(Alignment.TopCenter).padding(top = posY.dp, start = 8.dp, end = 8.dp)
        } else {
            Modifier.offset(posX.dp, posY.dp)
        }
        Box(
            posMod
                .widthIn(max = maxBoardW)
                .onSizeChanged { sz ->
                    val nw = sz.width / density.density; val nh = sz.height / density.density
                    if (nw > 4f && nh > 4f) { boxW = nw; boxH = nh }
                }
                .graphicsLayer {
                    scaleX = scale; scaleY = scale
                    transformOrigin = if (details) TransformOrigin(0.5f, 0f) else TransformOrigin(0f, 0f)
                }
                .shadow(8.dp, shape)
                .clip(shape)
                .background(Color(0xFF2F4A3F))
                .border(3.dp, Color(0xFF8A5A33), shape)
                .padding(horizontal = if (small) 10.dp else 16.dp, vertical = if (small) 6.dp else 9.dp)
        ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
            if (!board.title.isNullOrBlank()) {
                BoardRichCell(board.title, fontSize = if (small) 15f else 18f, bold = true, align = TextAlign.Center)
            }
            for (item in prunedItems) {
                when (item) {
                    is BoardItemRender.Strip -> SatzbandDisplay(item.tokens, cases = cases, clampOn = item.clamp, highlighted = item.highlighted, lang = lang, onBoard = true)
                    is BoardItemRender.Rows -> {
                        val rowsToShow = item.rows.filter { it.shown || (!roomy && !details) }
                        if (rowsToShow.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                for (r in rowsToShow) {
                                    Row(
                                        Modifier
                                            .alpha(if (r.shown) 1f else 0f)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(if (r.fresh) Color(0x40F2C94C) else Color.Transparent)
                                            .padding(horizontal = 4.dp, vertical = 2.dp),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        r.cells.forEachIndexed { ci, cell ->
                                            val isLast = ci == r.cells.lastIndex
                                            BoardRichCell(
                                                cell,
                                                fontSize = if (small) 14f else 17f,
                                                bold = isLast && r.cells.size > 1,
                                                muted = ci == 0 && r.cells.size > 1,
                                                align = if (ci == 0 && r.cells.size > 1) TextAlign.End else TextAlign.Start,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    is BoardItemRender.Chips -> {
                        val list = if (roomy || details) item.chips.filter { it.shown } else item.chips
                        if (list.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                for (ch in list) {
                                    val chipBorder = when (ch.caseKind) {
                                        "n" -> Color(0xFFF2B450); "a" -> Color(0xFF4FD1C0)
                                        "d" -> Color(0xFFB794F6); else -> Color(0x80F4F1E6)
                                    }
                                    val chipBg = when (ch.caseKind) {
                                        "n" -> Color(0xFFFCF0D9); "a" -> Color(0xFFDCF3EF)
                                        "d" -> Color(0xFFEFE6FD); else -> Color(0x1FF4F1E6)
                                    }
                                    val chipInk = when (ch.caseKind) {
                                        "n" -> Color(0xFFB8730A); "a" -> Color(0xFF0B8579)
                                        "d" -> Color(0xFF7C3AED); else -> Color(0xFFF4F1E6)
                                    }
                                    Box(
                                        Modifier
                                            .alpha(if (ch.shown) 1f else 0f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(chipBg)
                                            .border(1.5.dp, chipBorder, RoundedCornerShape(10.dp))
                                            .padding(horizontal = 9.dp, vertical = 4.dp)
                                    ) {
                                        BoardRichCell(ch.text, fontSize = if (small) 14f else 17f, bold = true, overrideColor = chipInk, align = TextAlign.Center)
                                    }
                                }
                            }
                        }
                    }
                    is BoardItemRender.Morphs -> {
                        val list = if (roomy || details) item.morphs.filter { it.shown } else item.morphs
                        if (list.isNotEmpty()) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                for (mo in list) {
                                    Row(Modifier.alpha(if (mo.shown) 1f else 0f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Box(
                                            Modifier
                                                .clip(RoundedCornerShape(9.dp))
                                                .background(if (mo.lit) Color(0x38F2C94C) else Color.Transparent)
                                                .padding(horizontal = 7.dp, vertical = 2.dp)
                                        ) {
                                            BoardRichCell(mo.text, fontSize = if (small) 16f else 20f, bold = true, serif = true)
                                            if (!mo.stamp.isNullOrBlank()) {
                                                Text(
                                                    SceneMarkup.plain(mo.stamp),
                                                    Modifier.align(Alignment.Center).border(2.dp, Color(0xFFFF7A6B), RoundedCornerShape(5.dp)).padding(horizontal = 4.dp),
                                                    color = Color(0xFFFF7A6B),
                                                    style = DkType.inter(11f, FontWeight.ExtraBold, 1f),
                                                )
                                            }
                                        }
                                        if (!mo.twin.isNullOrBlank()) {
                                            Text(SceneMarkup.plain(mo.twin), color = Color(0xFFCFD8CF), style = DkType.inter(12f))
                                        }
                                    }
                                }
                            }
                        }
                    }
                    is BoardItemRender.Cards -> {
                        val list = if (roomy || details) item.cards.filter { it.shown } else item.cards
                        if (list.isNotEmpty()) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                for (cd in list) {
                                    val isIconOnly = cd.pic.isNullOrEmpty() && !cd.icon.isNullOrEmpty()
                                    if (isIconOnly) {
                                        Row(Modifier.alpha(if (cd.shown) 1f else 0f), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Canvas(Modifier.size(if (small) 24.dp else 30.dp)) {
                                                assets.drawIcon(drawContext.canvas.nativeCanvas, cd.icon!!, 0f, 0f, size.width, size.height)
                                            }
                                            if (cd.caption.isNotEmpty()) BoardRichCell(cd.caption, fontSize = if (small) 12.5f else 14.5f, bold = true)
                                        }
                                    } else {
                                        Column(
                                            Modifier.alpha(if (cd.shown) 1f else 0f).width(if (small) 82.dp else 112.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(3.dp),
                                        ) {
                                            if (!cd.pic.isNullOrEmpty()) {
                                                Box(Modifier.size(if (small) 74.dp else 108.dp, if (small) 46.dp else 68.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFFFFFDF8))) {
                                                    Canvas(Modifier.fillMaxSize()) {
                                                        val _t = frameTickProvider()
                                                        assets.drawPicture(drawContext.canvas.nativeCanvas, cd.pic, sceneTimeProvider() - active.t0, 0f, 0f, size.width, size.height)
                                                    }
                                                }
                                            }
                                            if (cd.caption.isNotEmpty()) BoardRichCell(cd.caption, fontSize = if (small) 11.5f else 13.5f, bold = true, align = TextAlign.Center)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    is BoardItemRender.Wheels -> {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                            for (w in item.wheels) {
                                Row(
                                    Modifier.clip(RoundedCornerShape(10.dp)).background(Color(0xFFFFFCF6)).padding(horizontal = 8.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(w.pre, color = Color(0xFF2A2F3A), style = DkType.fraunces(if (small) 18f else 24f, FontWeight.SemiBold, 1.15f))
                                    Text(
                                        if (w.turned) w.to else w.from,
                                        Modifier.padding(horizontal = 2.dp).clip(RoundedCornerShape(5.dp)).background(Color(0xFFFCF0D9)).border(1.5.dp, Color(0xFFD9A521), RoundedCornerShape(5.dp)).padding(horizontal = 4.dp),
                                        color = Color(0xFFB8730A),
                                        style = DkType.fraunces(if (small) 18f else 24f, FontWeight.Bold, 1.15f),
                                    )
                                    Text(if (w.turned || w.fromPost == null) w.post else w.fromPost, color = Color(0xFF2A2F3A), style = DkType.fraunces(if (small) 18f else 24f, FontWeight.SemiBold, 1.15f))
                                }
                            }
                        }
                    }
                    is BoardItemRender.Pic -> {
                        Box(Modifier.size(if (small) 128.dp else 196.dp, if (small) 80.dp else 122.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFFFFFDF8))) {
                            Canvas(Modifier.fillMaxSize()) {
                                val _t = frameTickProvider()
                                assets.drawPicture(drawContext.canvas.nativeCanvas, item.pic, sceneTimeProvider() - active.t0, 0f, 0f, size.width, size.height)
                                if (!item.icon.isNullOrEmpty()) {
                                    val ic = 28.dp.toPx()
                                    assets.drawIcon(drawContext.canvas.nativeCanvas, item.icon, size.width - ic - 4f, 4f, ic, ic)
                                }
                            }
                        }
                    }
                    is BoardItemRender.Drawers -> {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            for (dr in item.drawers) {
                                Column(
                                    Modifier.alpha(if (dr.shown) 1f else 0f).widthIn(min = 96.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF6D4526)).border(2.dp, Color(0xFF8A5A33), RoundedCornerShape(8.dp))
                                ) {
                                    Row(
                                        Modifier.fillMaxWidth().background(Color(0xFF9A6838)).padding(horizontal = 8.dp, vertical = 4.dp),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(SceneMarkup.plain(dr.title), color = Color(0xFFFFFCF6), style = DkType.fraunces(15f, FontWeight.SemiBold, 1.15f))
                                        Box(Modifier.size(16.dp, 4.dp).clip(RoundedCornerShape(2.dp)).background(Color(0xFFF2C94C)))
                                    }
                                    if (dr.open) {
                                        Column(Modifier.fillMaxWidth().background(Color(0xFFFFFCF6)).padding(horizontal = 8.dp, vertical = 5.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            for ((txt, vis) in dr.items) {
                                                if (vis) Text(SceneMarkup.annotated(txt), color = Color(0xFF2A2F3A), style = DkType.inter(13.5f, FontWeight.SemiBold, 1.25f))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    is BoardItemRender.Timeline -> BoardTimelineView(item, stageW)
                }
            }
        }
        }
    }
}

@Composable
private fun BoardRichCell(
    raw: String,
    fontSize: Float,
    bold: Boolean = false,
    serif: Boolean = false,
    muted: Boolean = false,
    overrideColor: Color? = null,
    align: TextAlign = TextAlign.Start,
) {
    val (main, tr) = SceneMarkup.splitTranslation(raw)
    val ink = overrideColor ?: if (muted) Color(0xFFCFD8CF) else Color(0xFFF4F1E6)
    val mainStyle = if (serif) DkType.fraunces(fontSize, if (bold) FontWeight.SemiBold else FontWeight.Normal, 1.22f)
    else DkType.inter(fontSize, if (bold) FontWeight.Bold else FontWeight.Medium, 1.25f)
    Column(horizontalAlignment = if (align == TextAlign.Center) Alignment.CenterHorizontally else if (align == TextAlign.End) Alignment.End else Alignment.Start) {
        Text(SceneMarkup.annotated(main, onBoard = true), color = ink, style = mainStyle, textAlign = align)
        if (!tr.isNullOrBlank()) {
            Text(SceneMarkup.plain(tr), color = ink.copy(alpha = 0.86f), style = DkType.inter(fontSize * 0.78f, FontWeight.Medium, 1.2f), textAlign = align)
        }
    }
}

@Composable
private fun BoardTimelineView(tl: BoardItemRender.Timeline, stageW: Float) {
    val small = stageW < 520f
    val wDp = min(if (small) 280f else 520f, max(190f, stageW * 0.88f - 36f))
    val hasRow1 = tl.notes.any { it.row > 0 }
    val hDp = if (hasRow1) (if (small) 114f else 128f) else (if (small) 90f else 102f)
    val ly = hDp - 28f

    Box(Modifier.size(wDp.dp, hDp.dp)) {
        Canvas(Modifier.fillMaxSize()) {
            val d = density
            val lineY = ly * d
            val nowFrac = tl.now?.coerceIn(0.05f, 0.95f) ?: 0.5f
            drawLine(
                brush = Brush.horizontalGradient(
                    0f to Color(0x28B07C42),
                    max(0f, nowFrac - 0.18f) to Color(0xFFB07C42),
                    nowFrac to Color(0xFFFFFBE6),
                    min(1f, nowFrac + 0.06f) to Color(0xFFCDEBFF),
                    1f to Color(0x28CDEBFF),
                ),
                start = Offset(0f, lineY),
                end = Offset(size.width, lineY),
                strokeWidth = 6f * d,
                cap = StrokeCap.Round,
            )
            if (tl.now != null) {
                val nx = tl.now.coerceIn(0f, 1f) * size.width
                drawCircle(Color(0xFFFFFDF2), 7f * d, Offset(nx, lineY))
                drawCircle(Color(0xFFE0A92A), 7f * d, Offset(nx, lineY), style = Stroke(2f * d))
            }
            for (mk in tl.marks) {
                if (!mk.shown) continue
                val mx = mk.x.coerceIn(0f, 1f) * size.width
                drawLine(Color(0xFFF4F1E6), Offset(mx, lineY - 6f * d), Offset(mx, lineY + 7f * d), strokeWidth = 2f * d)
            }
            for (ar in tl.arcs) {
                if (!ar.shown) continue
                val x0 = ar.from.coerceIn(0f, 1f) * size.width
                val x1 = ar.to.coerceIn(0f, 1f) * size.width
                val topY = (ly - if (small) 50f else 60f) * d
                val p = Path().apply { moveTo(x0, lineY - 5f * d); quadraticTo((x0 + x1) / 2f, topY, x1, lineY - 5f * d) }
                drawPath(p, Color(0xFFF2C94C), style = Stroke(2.5f * d, pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f))))
            }
        }
        for (mk in tl.marks) {
            if (!mk.shown) continue
            val tx = (mk.x.coerceIn(0.05f, 0.92f) * wDp - 24f).coerceIn(0f, wDp - 48f)
            Text(
                (if (mk.flag) "⚑ " else "") + SceneMarkup.plain(mk.t),
                Modifier.offset(tx.dp, (ly + 8f).dp),
                color = Color(0xFFF4F1E6),
                style = DkType.inter(11.5f, FontWeight.Bold, 1.1f),
                maxLines = 1,
            )
        }
        for (nt in tl.notes) {
            if (!nt.shown) continue
            val ny = ly - 32f - if (nt.row > 0) 26f else 0f
            val nx = (nt.x.coerceIn(0.05f, 0.85f) * wDp - 36f).coerceIn(0f, wDp - 72f)
            Text(
                SceneMarkup.annotated(nt.t, onBoard = true),
                Modifier.offset(nx.dp, ny.coerceAtLeast(0f).dp).clip(RoundedCornerShape(7.dp)).background(Color(0x28F4F1E6)).border(1.dp, Color(0x70F4F1E6), RoundedCornerShape(7.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
                color = Color(0xFFF4F1E6),
                style = DkType.inter(12f, FontWeight.SemiBold, 1.15f),
                maxLines = 1,
            )
        }
    }
}

private sealed interface BoardItemRender {
    data class Strip(val tokens: List<StripToken>, val highlighted: Map<String, String?>, val clamp: Boolean) : BoardItemRender
    data class Rows(val rows: List<BoardRowRender>) : BoardItemRender
    data class Chips(val chips: List<BoardChipRender>) : BoardItemRender
    data class Morphs(val morphs: List<BoardMorphRender>) : BoardItemRender
    data class Cards(val cards: List<BoardCardRender>) : BoardItemRender
    data class Wheels(val wheels: List<BoardWheelRender>) : BoardItemRender
    data class Pic(val pic: String, val icon: String?) : BoardItemRender
    data class Drawers(val drawers: List<BoardDrawerRender>) : BoardItemRender
    data class Timeline(val now: Float?, val marks: List<BoardTlMark>, val notes: List<BoardTlNote>, val arcs: List<BoardTlArc>) : BoardItemRender
}

private data class BoardRowRender(val cells: List<String>, val shown: Boolean, val fresh: Boolean)
private data class BoardChipRender(val text: String, val caseKind: String?, val shown: Boolean)
private data class BoardMorphRender(val text: String, val shown: Boolean, val lit: Boolean, val stamp: String?, val twin: String?)
private data class BoardCardRender(val pic: String?, val icon: String?, val caption: String, val shown: Boolean)
private data class BoardWheelRender(val pre: String, val from: String, val to: String, val post: String, val fromPost: String?, val turned: Boolean)
private data class BoardDrawerRender(val title: String, val caseKind: String?, val shown: Boolean, val open: Boolean, val items: List<Pair<String, Boolean>>)
private data class BoardTlMark(val x: Float, val t: String, val flag: Boolean, val shown: Boolean)
private data class BoardTlNote(val x: Float, val t: String, val row: Int, val shown: Boolean)
private data class BoardTlArc(val from: Float, val to: Float, val t: String?, val shown: Boolean)

/* ---------- Bottom animated visualCue card (`details.js` + `detailbilder.js`) ---------- */

@Composable
fun DetailCardOverlay(
    ops: String,
    stageW: Float,
    stageH: Float,
    modifier: Modifier = Modifier,
) {
    if (ops.isEmpty()) return
    val replay = remember { CanvasReplay() }
    val widthDp = min(stageW * 0.96f, min(480f, stageH * 0.61f)).coerceAtLeast(160f)
    Box(
        modifier
            .padding(bottom = 5.dp)
            .width(widthDp.dp)
            .aspectRatio(360f / 108f)
            .shadow(4.dp, RoundedCornerShape(12.dp))
            .clip(RoundedCornerShape(12.dp))
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val nc = drawContext.canvas.nativeCanvas
            nc.save()
            nc.scale(size.width / 1080f, size.height / 324f)
            replay.replay(nc, ops)
            nc.restore()
        }
    }
}

/* ---------- Merksatz, Vowel Wheel & Article Lamps overlays ---------- */

@Composable
fun MerkCardOverlay(title: String, body: String, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier
            .fillMaxWidth(0.86f)
            .padding(bottom = 14.dp)
            .shadow(8.dp, shape)
            .clip(shape)
            .background(Color(0xF7FFFCF6))
            .border(1.dp, Color(0xFFE7E2D7), shape)
            .drawBehind { drawRect(Color(0xFF2F7D5B), size = Size(size.width, 4.dp.toPx())) }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (title.isNotEmpty()) {
            Text(SceneMarkup.plain(title).uppercase(), color = Color(0xFF2F7D5B), style = DkType.inter(11f, FontWeight.Bold, 1.2f))
        }
        Text(SceneMarkup.annotated(body), color = Color(0xFF2A2F3A), style = DkType.inter(15.5f, FontWeight.Medium, 1.35f), textAlign = TextAlign.Center)
    }
}

@Composable
fun VowelWheelOverlay(wheel: WheelOverlayState, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier
            .padding(top = 18.dp)
            .shadow(8.dp, shape)
            .clip(shape)
            .background(Color(0xF5FFFCF6))
            .padding(horizontal = 18.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(wheel.pre, color = Color(0xFF2A2F3A), style = DkType.fraunces(30f, FontWeight.SemiBold, 1.15f))
        Text(
            if (wheel.turned) wheel.to else wheel.from,
            Modifier.padding(horizontal = 3.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFFFCF0D9)).border(2.dp, Color(0xFFD9A521), RoundedCornerShape(6.dp)).padding(horizontal = 5.dp),
            color = Color(0xFFB8730A),
            style = DkType.fraunces(30f, FontWeight.Bold, 1.15f),
        )
        Text(if (wheel.turned || wheel.fromPost == null) wheel.post else wheel.fromPost, color = Color(0xFF2A2F3A), style = DkType.fraunces(30f, FontWeight.SemiBold, 1.15f))
    }
}

@Composable
fun ArticleLampsOverlay(lamps: List<LampItemState>, modifier: Modifier = Modifier) {
    if (lamps.isEmpty()) return
    Row(modifier.padding(top = 14.dp, start = 8.dp, end = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (l in lamps) {
            val topCol = if (l.lit) Color(0xFF0B8579) else Color(0xFFC8C2B6)
            Column(
                Modifier
                    .widthIn(min = 56.dp)
                    .shadow(4.dp, RoundedCornerShape(12.dp))
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xF5FFFCF6))
                    .drawBehind { drawRect(topCol, size = Size(size.width, 4.dp.toPx())) }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(l.genre.uppercase(), color = Color(0xFF6B7482), style = DkType.inter(9.5f, FontWeight.Bold, 1.1f))
                Text(l.text, color = if (l.lit) Color(0xFF0B8579) else Color(0xFF2A2F3A), style = DkType.fraunces(20f, FontWeight.SemiBold, 1.15f))
            }
        }
    }
}
