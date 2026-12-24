package com.deutschklinik.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** `<select>`: the chosen value in a field; a tap opens the list. */
@Composable
fun <T> DkSelect(label: String?, value: T, options: List<Pair<T, String>>, onChange: (T) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val c = Dk.c
    var open by remember { mutableStateOf(false) }
    val shown = options.firstOrNull { it.first == value }?.second.orEmpty()
    Column(modifier) {
        if (label != null) Text(label, Modifier.padding(bottom = 5.dp), color = c.mut, style = DkType.smallSemi)
        Box {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(DkShapeMd).background(c.card).border(1.dp, c.line, DkShapeMd)
                    .clickable(enabled = enabled, role = Role.DropdownList) { open = true }
                    .semantics { if (label != null) contentDescription = label; stateDescription = shown }.padding(start = 14.dp, end = 12.dp, top = 11.dp, bottom = 11.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(shown, Modifier.weight(1f), color = c.fg, style = DkType.body)
                LucideIcon("chevron-down", size = 17.dp, tint = c.mut)
            }
            DropdownMenu(open, { open = false }, containerColor = c.card) {
                for ((v, text) in options) DropdownMenuItem(
                    text = { Text(text, color = c.fg, style = if (v == value) DkType.bodySemi else DkType.body) }, onClick = { open = false; onChange(v) },
                    trailingIcon = if (v == value) ({ LucideIcon("check", size = 16.dp, tint = c.ac) }) else null,
                )
            }
        }
    }
}

/** `.ks-seg`: a few choices side by side, each with an icon. */
@Composable
fun <T> Segments(value: T, options: List<Triple<T, String, String>>, onChange: (T) -> Unit, modifier: Modifier = Modifier) {
    val c = Dk.c
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        for ((v, icon, text) in options) {
            val on = v == value
            Column(
                Modifier.weight(1f).heightIn(min = 58.dp).clip(DkShapeMd).background(if (on) c.acSoft else c.panel).border(1.dp, if (on) c.ac else c.line, DkShapeMd)
                    .selectable(on, role = Role.RadioButton) { onChange(v) }.padding(horizontal = 4.dp, vertical = 9.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
            ) {
                LucideIcon(icon, size = 18.dp, tint = if (on) c.ac else c.mut)
                Text(text, color = if (on) c.ac else c.mut, style = DkType.smallSemi, textAlign = TextAlign.Center)
            }
        }
    }
}

/** Two equal tabs in one line (`.acct-tabs`). */
@Composable
fun <T> TwoTabs(value: T, options: List<Pair<T, String>>, onChange: (T) -> Unit, modifier: Modifier = Modifier) {
    val c = Dk.c
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        for ((v, text) in options) {
            val on = v == value
            Box(
                Modifier.weight(1f).heightIn(min = 48.dp).padding(vertical = 3.dp).clip(DkShapeSm).background(if (on) c.acSoft else c.panel).border(1.dp, if (on) c.ac else c.line, DkShapeSm)
                    .selectable(on, role = Role.Tab) { onChange(v) }.padding(horizontal = 8.dp, vertical = 9.dp),
                contentAlignment = Alignment.Center,
            ) { Text(text, color = if (on) c.ac else c.mut, style = DkType.smallSemi, textAlign = TextAlign.Center) }
        }
    }
}

/** A titled card on settings and dashboard pages (`.kd-card`). */
@Composable
fun SectionCard(icon: String?, title: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = DkCard(modifier.fillMaxWidth().padding(bottom = 14.dp)) {
    Row(Modifier.padding(bottom = 11.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (icon != null) LucideIcon(icon, size = 18.dp, tint = Dk.c.fg)
        Text(title, Modifier.semantics { heading() }, color = Dk.c.fg, style = DkType.inter(16f, FontWeight.SemiBold, 1.3f))
    }
    content()
}

/** A quiet line of help with an icon (`.ks-tip`, `.ks-n`). */
@Composable
fun Tip(text: String, modifier: Modifier = Modifier, icon: String? = "info") = Row(modifier.padding(top = 7.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
    if (icon != null) LucideIcon(icon, Modifier.padding(top = 2.dp), size = 15.dp, tint = Dk.c.mut)
    Text(text, color = Dk.c.mut, style = DkType.small)
}

/** What went wrong (or right) in a form; read out by TalkBack when it appears. */
@Composable
fun FormMessage(text: String?, good: Boolean = false) {
    if (!text.isNullOrEmpty()) Text(text, Modifier.semantics { liveRegion = LiveRegionMode.Assertive }, color = if (good) Dk.c.ok else Dk.c.bad, style = DkType.small)
}

@Composable
fun Avatar(name: String, modifier: Modifier = Modifier) = Box(modifier.size(44.dp).clip(CircleShape).background(Dk.c.primary), contentAlignment = Alignment.Center) {
    Text(name.take(1).uppercase().ifEmpty { "?" }, color = Dk.c.onPrimary, style = DkType.inter(19f, FontWeight.Bold, 1.2f))
}

/** A question with a clear yes and no, instead of the browser's `confirm()`. */
@Composable
fun AskSheet(title: String, text: String, yes: String, no: String, danger: Boolean = false, busy: Boolean = false, onNo: () -> Unit, onYes: () -> Unit) = DkSheet(onNo) {
    Text(title, Modifier.semantics { heading() }, color = Dk.c.fg, style = DkType.section)
    if (text.isNotEmpty()) Text(text, Modifier.padding(top = 8.dp), color = Dk.c.mut, style = DkType.sub)
    Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)) {
        DkButton(onNo, text = no)
        DkButton(onYes, kind = if (danger) BtnKind.Danger else BtnKind.Primary, busy = busy, text = yes)
    }
}
