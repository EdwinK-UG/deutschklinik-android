package com.deutschklinik.app.feature.account

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.deutschklinik.app.state.UiLang
import com.deutschklinik.app.ui.ChipRow
import com.deutschklinik.app.ui.Dk
import com.deutschklinik.app.ui.DkButton
import com.deutschklinik.app.ui.DkField
import com.deutschklinik.app.ui.DkSelect
import com.deutschklinik.app.ui.DkShapeMd
import com.deutschklinik.app.ui.DkType
import com.deutschklinik.app.ui.LocalApp
import com.deutschklinik.app.ui.tr
import com.deutschklinik.core.account.TeachingInfo
import kotlinx.coroutines.launch

fun orgTypes(l: UiLang): List<String> = listOf("Language school" to "Sprachschule", "School" to "Schule", "University" to "Universität", "Company" to "Firma", "Organisation / NGO" to "Verein / NGO", "Other" to "Andere").map { l.t(it.first, it.second) }

private val BRAND_COLOURS = listOf("#1f6feb", "#0e7490", "#0f766e", "#15803d", "#a16207", "#c2410c", "#b91c1c", "#be185d", "#7e22ce", "#4338ca", "#334155", "#111827")
fun parseColor(hex: String?): Color? = hex?.takeIf { Regex("#[0-9a-fA-F]{6}").matches(it) }?.let { Color(0xFF000000 or it.drop(1).toLong(16)) }

/** `detailFields()` (`konto.js`): shared by sign-up, "start teaching" and the page settings. */
@Composable
fun TeachingForm(school: Boolean, value: TeachingInfo, onChange: (TeachingInfo) -> Unit, logo: Logo?, onLogo: (Logo?) -> Unit, showName: Boolean = school) {
    val app = LocalApp.current
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (school) {
            if (showName) DkField(value.name, { onChange(value.copy(name = it.take(TeachingInfo.NAME))) }, label = tr("Name of the school *", "Name der Schule *"), placeholder = tr("e.g. Kampala German Centre", "z. B. Deutschzentrum Kampala"), keyboardOptions = WORDS)
            val types = orgTypes(app.lang)
            DkSelect(tr("Type", "Art"), value.orgType.ifEmpty { types.first() }, types.map { it to it }, { onChange(value.copy(orgType = it)) })
        }
        DkField(value.tagline, { onChange(value.copy(tagline = it.take(TeachingInfo.TAGLINE))) }, label = if (school) tr("Short slogan", "Kurzer Slogan") else tr("Your title", "Ihr Titel"),
            placeholder = if (school) tr("e.g. German for work, study and life", "z. B. Deutsch für Beruf, Studium und Alltag") else tr("e.g. German teacher · 8 years of experience", "z. B. Deutschlehrerin · 8 Jahre Erfahrung"), keyboardOptions = SENTENCES)
        DkField(value.about, { onChange(value.copy(about = it.take(TeachingInfo.ABOUT))) }, singleLine = false, minLines = 3, label = if (school) tr("About the school (shown on your page)", "Über die Schule (auf Ihrer Seite)") else tr("About you (shown on your page)", "Über Sie (auf Ihrer Seite)"),
            placeholder = if (school) tr("Courses, history, what students can expect …", "Kurse, Geschichte, was Lernende erwartet …") else tr("How you teach, who you teach, what makes your lessons special …", "Wie und wen Sie unterrichten, was Ihren Unterricht besonders macht …"), keyboardOptions = SENTENCES)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            DkField(value.city, { onChange(value.copy(city = it.take(TeachingInfo.PLACE))) }, Modifier.weight(1f), label = tr("City", "Stadt"), placeholder = "Kampala", keyboardOptions = WORDS)
            DkField(value.country, { onChange(value.copy(country = it.take(TeachingInfo.PLACE))) }, Modifier.weight(1f), label = tr("Country", "Land"), placeholder = "Uganda", keyboardOptions = WORDS)
        }
        if (!school) DkField(value.languages, { onChange(value.copy(languages = it.take(TeachingInfo.TAGLINE))) }, label = tr("Languages you speak", "Ihre Sprachen"), placeholder = tr("e.g. English, Luganda, German", "z. B. Englisch, Luganda, Deutsch"), keyboardOptions = WORDS)
        DkField(value.website, { onChange(value.copy(website = it.take(200))) }, label = tr("Website (optional)", "Website (optional)"), placeholder = "https://…", error = value.websiteWrong,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Uri))
        if (school) ColourField(value.theme) { onChange(value.copy(theme = it)) }
        LogoField(school, logo, onLogo)
    }
}

@Composable
fun ColourField(value: String, onChange: (String) -> Unit) {
    val c = Dk.c
    val name = tr("Brand colour", "Markenfarbe")
    Column {
        Text(name, Modifier.padding(bottom = 5.dp), color = c.mut, style = DkType.smallSemi)
        ChipRow(gap = 2.dp) {
            for (hex in (BRAND_COLOURS + value.lowercase()).distinct()) {
                val on = hex.equals(value, true); val colour = parseColor(hex) ?: continue
                Box(Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.RadioButton) { onChange(hex) }.semantics { contentDescription = "$name $hex"; selected = on }, contentAlignment = Alignment.Center) {
                    Box(Modifier.size(36.dp).border(if (on) 2.dp else 0.dp, if (on) c.fg else Color.Transparent, CircleShape).padding(4.dp).clip(CircleShape).background(colour))
                }
            }
        }
        DkField(value, { v -> onChange(("#" + v.filter { it in '0'..'9' || it.lowercaseChar() in 'a'..'f' }.take(6)).lowercase()) }, Modifier.padding(top = 4.dp), placeholder = "#1f6feb", error = parseColor(value) == null,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false))
    }
}

@Composable
fun LogoField(school: Boolean, logo: Logo?, onLogo: (Logo?) -> Unit) {
    val app = LocalApp.current; val c = Dk.c
    val context = LocalContext.current; val scope = rememberCoroutineScope()
    var reading by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch { reading = true; try { onLogo(Logo.from(context, uri)) } catch (e: Message) { onLogo(null); app.showToast(e.of(app.lang)) } finally { reading = false } }
    }
    Column {
        Text(if (school) tr("Logo (optional)", "Logo (optional)") else tr("Portrait or logo (optional)", "Porträt oder Logo (optional)"), Modifier.padding(bottom = 5.dp), color = c.mut, style = DkType.smallSemi)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (logo != null) {
                val picture = remember(logo) { logo.bytes.let { android.graphics.BitmapFactory.decodeByteArray(it, 0, it.size) }?.asImageBitmap() }
                if (picture != null) Image(picture, tr("Chosen picture", "Gewähltes Bild"), Modifier.size(64.dp).clip(DkShapeMd).background(c.panel))
            }
            DkButton({ pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, small = true, icon = "image", busy = reading, text = if (logo == null) tr("Choose a picture", "Bild auswählen") else tr("Change", "Ändern"))
            if (logo != null) DkButton({ onLogo(null) }, small = true, text = tr("Remove", "Entfernen"))
        }
        Text(tr("We fit your picture automatically, without cropping.", "Ihr Bild wird automatisch ohne Beschneiden eingepasst."), Modifier.padding(top = 4.dp), color = c.mut, style = DkType.small)
    }
}

private val WORDS = KeyboardOptions(capitalization = KeyboardCapitalization.Words)
private val SENTENCES = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)
