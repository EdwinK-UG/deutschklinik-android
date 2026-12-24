package com.deutschklinik.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp

/** The site's sheet (`openSheet()`): slides up from below, closes with a swipe, a tap outside or the back gesture. */
@Composable
fun DkSheet(onClose: () -> Unit, scroll: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    val c = Dk.c
    ModalBottomSheet(
        onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp), containerColor = c.card, contentColor = c.fg, sheetMaxWidth = 560.dp,
        contentWindowInsets = { WindowInsets.safeDrawing.only(WindowInsetsSides.Top) },
        scrimColor = androidx.compose.ui.graphics.Color.Black.copy(alpha = .45f),
        dragHandle = { Box(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 4.dp), contentAlignment = Alignment.Center) { Box(Modifier.size(width = 38.dp, height = 4.dp).clip(CircleShape).background(c.line)) } },
    ) {
        // The keyboard shrinks the scrolling part itself, so the field being typed in stays in view.
        Column((if (scroll) Modifier.imePadding().verticalScroll(rememberScrollState()) else Modifier.imePadding()).fillMaxWidth().padding(horizontal = 20.dp).padding(top = 8.dp, bottom = 20.dp).navigationBarsPadding(), content = content)
    }
}

/** A small `<details>` line with a turning arrow, for extras inside a text. */
@Composable
fun Disclose(title: String, open: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier, style: TextStyle = DkType.small, content: @Composable ColumnScope.() -> Unit) {
    val c = Dk.c
    val reduced = LocalReducedMotion.current
    val turn by animateFloatAsState(if (open) 90f else 0f, label = "arrow")
    val state = if (open) tr("open", "geöffnet") else tr("closed", "geschlossen")
    Column(modifier) {
        Row(
            Modifier.heightIn(min = 48.dp).clip(DkShapeSm).clickable(role = Role.Button, onClick = onToggle).semantics { stateDescription = state }.padding(end = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            LucideIcon("chevron-right", Modifier.rotate(if (reduced) (if (open) 90f else 0f) else turn), size = 15.dp, tint = c.mut)
            Text(title, color = c.mut, style = style)
        }
        AnimatedVisibility(open, enter = if (reduced) EnterTransition.None else fadeIn() + expandVertically(), exit = if (reduced) ExitTransition.None else fadeOut() + shrinkVertically()) {
            Column(Modifier.fillMaxWidth(), content = content)
        }
    }
}
