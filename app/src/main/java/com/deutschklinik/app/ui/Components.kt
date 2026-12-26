package com.deutschklinik.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.deutschklinik.app.state.AppState
import com.deutschklinik.app.state.UiLang

val LocalApp = staticCompositionLocalOf<AppState> { error("AppState missing") }
val LocalReducedMotion = staticCompositionLocalOf { false }
/** True from 600 dp width: navigation in the header, two columns where the website has them. */
val LocalWide = compositionLocalOf { false }

/** Interface text in the chosen language. */
@Composable
fun tr(en: String, de: String): String = LocalApp.current.lang.t(en, de)

val DkShapeSm = RoundedCornerShape(10.dp)
val DkShapeMd = RoundedCornerShape(13.dp)
val DkShapeLg = RoundedCornerShape(18.dp)
val DkShapeXl = RoundedCornerShape(22.dp)

/** The site's page background: a faint blue light from above on warm paper. */
fun Modifier.pageBackground(c: DkColors): Modifier = background(c.bg).drawBehind {
    drawRect(
        Brush.radialGradient(
            listOf(c.ac.copy(alpha = .07f), Color.Transparent),
            center = Offset(size.width / 2, -60.dp.toPx()), radius = maxOf(size.width * .8f, 380.dp.toPx()),
        )
    )
}

/** A scrolling page at the site's width, with its footer. */
@Composable
fun Page(modifier: Modifier = Modifier, footer: Boolean = true, maxWidth: Dp = 920.dp, content: @Composable ColumnScope.() -> Unit) {
    val scroll = rememberScrollState()
    ScrollToTopEffect { scroll.animateScrollTo(0) }
    Box(modifier.fillMaxSize().verticalScroll(scroll), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = maxWidth).fillMaxWidth().padding(horizontal = 16.dp).padding(top = 12.dp)) {
            content()
            if (footer) SiteFooter()
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
fun Eyebrow(text: String, modifier: Modifier = Modifier, color: Color = Dk.c.ac) =
    Text(text.uppercase(), modifier, color = color, style = DkType.eyebrow)

@Composable
fun PageTitle(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier.semantics { heading() }, color = Dk.c.fg, style = DkType.page)

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier.semantics { heading() }, color = Dk.c.fg, style = DkType.section)

@Composable
fun Hairline(modifier: Modifier = Modifier, color: Color = Dk.c.line) = Box(modifier.fillMaxWidth().height(1.dp).background(color))

enum class BtnKind { Primary, Secondary, Quiet, Danger }

@Composable
fun DkButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: BtnKind = BtnKind.Secondary,
    enabled: Boolean = true,
    small: Boolean = false,
    icon: String? = null,
    trailingIcon: String? = null,
    busy: Boolean = false,
    text: String,
) {
    val c = Dk.c
    val bg = when (kind) { BtnKind.Primary -> c.primary; BtnKind.Secondary -> c.panel; else -> Color.Transparent }
    val fg = when (kind) { BtnKind.Primary -> c.onPrimary; BtnKind.Danger -> c.bad; BtnKind.Quiet -> c.ac; else -> c.fg }
    val shape = DkShapeMd
    Row(
        modifier
            .heightIn(min = 48.dp).padding(vertical = if (small) 5.dp else 2.dp)
            .alpha(if (enabled && !busy) 1f else .5f)
            .clip(shape).background(bg)
            .then(if (kind == BtnKind.Secondary) Modifier.border(1.dp, c.line, shape) else if (kind == BtnKind.Danger) Modifier.border(1.dp, c.bad.copy(alpha = .35f), shape) else Modifier)
            .clickable(enabled = enabled && !busy, role = Role.Button, onClick = onClick)
            .padding(horizontal = if (small) 12.dp else 16.dp, vertical = if (small) 8.dp else 11.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (busy) CircularProgressIndicator(Modifier.size(16.dp), color = fg, strokeWidth = 2.dp)
        else if (icon != null) LucideIcon(icon, size = if (small) 15.dp else 17.dp, tint = fg)
        Text(text, color = fg, style = if (small) DkType.buttonSmall else DkType.button)
        if (trailingIcon != null) LucideIcon(trailingIcon, size = if (small) 14.dp else 16.dp, tint = fg)
    }
}

/** A blue text link of at least 48 dp height. */
@Composable
fun TextLink(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: String? = null, trailingIcon: String? = null, color: Color = Dk.c.ac) {
    Row(
        modifier.heightIn(min = 48.dp).clip(DkShapeSm).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) LucideIcon(icon, size = 17.dp, tint = color)
        Text(text, color = color, style = DkType.button.copy(fontSize = DkType.small.fontSize * 1.06f))
        if (trailingIcon != null) LucideIcon(trailingIcon, size = 15.dp, tint = color)
    }
}

@Composable
fun IconBtn(icon: String, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, tint: Color = Dk.c.mut, size: Dp = 20.dp, enabled: Boolean = true, background: Color = Color.Transparent, border: Boolean = false) {
    val c = Dk.c
    Box(
        modifier.size(48.dp).clip(CircleShape).clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label }.alpha(if (enabled) 1f else .4f),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(if (border || background != Color.Transparent) 42.dp else 40.dp).clip(CircleShape).background(background)
                .then(if (border) Modifier.border(1.dp, c.line, CircleShape) else Modifier),
            contentAlignment = Alignment.Center,
        ) { LucideIcon(icon, size = size, tint = tint) }
    }
}

@Composable
fun DkCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    padding: PaddingValues = PaddingValues(18.dp),
    shape: RoundedCornerShape = DkShapeLg,
    color: Color = Dk.c.card,
    border: Color = Dk.c.line,
    label: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier.clip(shape).background(color).border(BorderStroke(1.dp, border), shape)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClickLabel = label, onClick = onClick) else Modifier)
            .padding(padding),
        content = content,
    )
}

/** The website's checkbox; the row or box around it is what gets tapped. */
@Composable
fun DkCheck(on: Boolean, modifier: Modifier = Modifier) {
    val c = Dk.c; val shape = RoundedCornerShape(5.dp)
    Box(modifier.size(19.dp).clip(shape).background(if (on) c.primary else c.card).border(1.5.dp, if (on) c.primary else c.faint, shape), contentAlignment = Alignment.Center) { if (on) LucideIcon("check", size = 14.dp, tint = c.onPrimary) }
}

@Composable
fun LevelBadge(level: String, modifier: Modifier = Modifier) {
    val c = Dk.c
    Text(
        if (level == "Liste") tr("List", "Liste") else level,
        modifier.clip(CircleShape).background(c.levelBg(level)).padding(horizontal = 9.dp, vertical = 3.dp),
        color = c.levelFg(level), style = DkType.inter(12f, FontWeight.Bold, 1.35f), maxLines = 1,
    )
}

@Composable
fun ArticleBadge(article: String, modifier: Modifier = Modifier, size: Float = 15f) {
    val c = Dk.c
    Text(
        article, modifier.clip(RoundedCornerShape(8.dp)).background(c.articleSoft(article)).padding(horizontal = 9.dp, vertical = 2.dp),
        color = c.article(article), style = DkType.fraunces(size, line = 1.4f, tracking = 0f),
    )
}

/** A pill for choices: topics, filters, exercise jumps. */
@Composable
fun Chip(text: String, selected: Boolean = false, onClick: (() -> Unit)?, modifier: Modifier = Modifier, icon: String? = null, style: TextStyle = DkType.smallSemi) {
    val c = Dk.c
    Box(modifier.heightIn(min = if (onClick != null) 44.dp else 0.dp), contentAlignment = Alignment.Center) {
        Row(
            Modifier.clip(CircleShape).background(if (selected) c.fg else c.card).border(1.dp, if (selected) c.fg else c.line, CircleShape)
                .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick).semantics { if (selected) stateDescription = "✓" } else Modifier)
                .padding(horizontal = 13.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) LucideIcon(icon, size = 14.dp, tint = if (selected) c.bg else c.mut)
            Text(text, color = if (selected) c.bg else c.fg, style = style)
        }
    }
}

@Composable
fun ChipRow(modifier: Modifier = Modifier, gap: Dp = 7.dp, content: @Composable FlowRowScope.() -> Unit) =
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(gap), verticalArrangement = Arrangement.spacedBy(2.dp), itemVerticalAlignment = Alignment.CenterVertically, content = content)

/** The site's text field: white card, thin line, blue when focused. */
@Composable
fun DkField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    label: String? = null,
    singleLine: Boolean = true,
    minLines: Int = 1,
    enabled: Boolean = true,
    error: Boolean = false,
    style: TextStyle = DkType.body,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    fieldModifier: Modifier = Modifier,
    shape: RoundedCornerShape = DkShapeMd,
) {
    val c = Dk.c
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Column(modifier) {
        if (label != null) Text(label, Modifier.padding(bottom = 5.dp), color = c.mut, style = DkType.smallSemi)
        BasicTextField(
            value, onValueChange,
            fieldModifier.fillMaxWidth().semantics { contentDescription = label ?: placeholder },
            enabled = enabled, singleLine = singleLine, minLines = minLines,
            textStyle = style.copy(color = c.fg), cursorBrush = SolidColor(c.ac),
            keyboardOptions = keyboardOptions, keyboardActions = keyboardActions,
            visualTransformation = visualTransformation, interactionSource = interaction,
            decorationBox = { inner ->
                Row(
                    Modifier.defaultMinSize(minHeight = 48.dp).clip(shape).background(c.card)
                        .border(if (focused) 1.5.dp else 1.dp, if (error) c.bad else if (focused) c.ac else c.line, shape)
                        .padding(start = if (leading == null) 14.dp else 4.dp, end = if (trailing == null) 14.dp else 0.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    leading?.invoke()
                    Box(Modifier.weight(1f).padding(vertical = 11.dp)) {
                        if (value.isEmpty()) Text(placeholder, color = c.faint, style = style, maxLines = if (singleLine) 1 else 4, overflow = TextOverflow.Ellipsis)
                        inner()
                    }
                    trailing?.invoke()
                }
            },
        )
    }
}

/** `<details>` on the website: a line with a plus that turns when open. */
@Composable
fun Accordion(title: String, open: Boolean, onToggle: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val c = Dk.c
    val turn by animateFloatAsState(if (open) 45f else 0f, label = "plus")
    val state = if (open) tr("open", "geöffnet") else tr("closed", "geschlossen")
    Column {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(role = Role.Button, onClick = onToggle).semantics { stateDescription = state }.padding(vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, Modifier.weight(1f), color = c.fg, style = DkType.bodySemi)
            LucideIcon("plus", Modifier.rotate(turn), size = 18.dp, tint = c.mut)
        }
        AnimatedVisibility(open) { Column(Modifier.padding(bottom = 18.dp), content = content) }
    }
}

@Composable
fun Loading(modifier: Modifier = Modifier, text: String? = null) {
    Column(modifier.fillMaxWidth().padding(vertical = 40.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        CircularProgressIndicator(Modifier.size(26.dp).semantics { contentDescription = text ?: "…" }, color = Dk.c.ac, strokeWidth = 2.5.dp)
        if (text != null) Text(text, color = Dk.c.mut, style = DkType.small)
    }
}

/** `.quiet-empty`: drawing, headline, one line, one button. */
@Composable
fun QuietEmpty(art: String, title: String, text: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Column(modifier.fillMaxWidth().padding(vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        SiteArt(art, Modifier.widthIn(max = 210.dp))
        Text(title, Modifier.padding(top = 4.dp, bottom = 8.dp).semantics { heading() }, color = Dk.c.fg, style = DkType.fraunces(24f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Text(text, Modifier.widthIn(max = 320.dp).padding(bottom = 14.dp), color = Dk.c.mut, style = DkType.sub, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        action?.invoke()
    }
}

/** Something didn't load: what happened, in plain words, and one way on. */
@Composable
fun RetryBox(message: String, modifier: Modifier = Modifier, onRetry: () -> Unit) {
    DkCard(modifier.fillMaxWidth()) {
        Text(message, color = Dk.c.fg, style = DkType.sub)
        Spacer(Modifier.height(8.dp))
        DkButton(onRetry, icon = "rotate-ccw", small = true, text = tr("Try again", "Erneut versuchen"))
    }
}

@Composable
fun RowScope.Fill() = Spacer(Modifier.weight(1f))

@Composable
fun WithContentColor(color: Color, content: @Composable () -> Unit) = CompositionLocalProvider(LocalContentColor provides color, content = content)

fun Modifier.a11yLabel(text: String): Modifier = semantics { contentDescription = text }
fun Modifier.asImage(text: String): Modifier = semantics { contentDescription = text; role = Role.Image }

@Composable
fun ScrollToTopEffect(scroll: suspend () -> Unit) {
    val app = LocalApp.current
    val first = remember { app.scrollToTop }
    androidx.compose.runtime.LaunchedEffect(app.scrollToTop) { if (app.scrollToTop != first) scroll() }
}
