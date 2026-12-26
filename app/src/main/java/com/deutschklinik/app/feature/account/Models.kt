package com.deutschklinik.app.feature.account

import androidx.compose.runtime.Immutable
import com.deutschklinik.app.net.arr
import com.deutschklinik.app.net.bool
import com.deutschklinik.app.net.long
import com.deutschklinik.app.net.obj
import com.deutschklinik.app.net.text
import com.deutschklinik.app.state.Level
import com.deutschklinik.app.state.UiLang
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

@Serializable
data class AuthUser(val id: String, val email: String, val helpLang: String? = null)

@Serializable
data class AuthSession(val access: String, val refresh: String, val expiresAt: Long, val user: AuthUser)

enum class Role(val key: String, private val en: String, private val de: String) {
    Learner("learner", "Learner", "Lernende/r"), Teacher("teacher", "Teacher", "Lehrkraft"), School("school", "School", "Sprachschule"), Founder("founder", "Founder", "Gründer/in");
    fun label(l: UiLang) = l.t(en, de)
    companion object { fun of(s: String?) = entries.firstOrNull { it.key == s } }
}

/** The row in `profiles`. Unknown roles count as learner; the server decides what is really allowed. */
@Immutable
data class Profile(val raw: JsonObject) {
    val userId = raw.text("user_id").orEmpty()
    val role = Role.of(raw.text("role")) ?: Role.Learner
    val requestedRole = Role.of(raw.text("requested_role"))
    val level = Level.of(raw.text("level"))
    val unlocked: List<Level> = raw.arr("unlocked").orEmpty().mapNotNull { Level.of((it as? JsonPrimitive)?.content) }.distinct().sorted()
    val orgId = raw.text("org_id")
    val name = raw.text("display_name")?.trim().orEmpty()
    val uiLang = raw.text("ui_lang") ?: "auto"
    val isStaff get() = role != Role.Learner
}

/** A school's or teacher's page (`orgs`), as the owner's row or as a member sees it (`my_org`). */
@Immutable
data class Org(val raw: JsonObject) {
    val id = raw.text("id").orEmpty()
    val name = raw.text("name").orEmpty()
    val isSchool = raw.text("kind") == "school"
    val theme = raw.text("theme")?.takeIf { Regex("#[0-9a-fA-F]{6}").matches(it) }
    val cover = raw.text("cover")?.takeIf { it.isNotBlank() } ?: "waves"
    val orgType = raw.text("org_type")?.takeIf { it.isNotBlank() }
    val welcome = raw.text("welcome")?.takeIf { it.isNotBlank() }
    val logo = raw.text("logo_url")?.takeIf(::safeUrl)
    val contactEmail = raw.text("contact_email")
    /** I own this page. */
    val owner = raw.bool("owner") == true
    private val course = raw.obj("class")
    val className = course?.text("name")
    val classLevel = Level.of(course?.text("level"))
    val termName = course?.text("term_name")?.takeIf { it.isNotBlank() }
    val startsOn = course?.text("starts_on")?.takeIf { it.isNotBlank() }
    val endsOn = course?.text("ends_on")?.takeIf { it.isNotBlank() }
    val schedule = course?.text("schedule")?.takeIf { it.isNotBlank() }
    val meetingDetails = course?.text("meeting_details")?.takeIf { it.isNotBlank() }
    /** `passMark()` (`konto.js`): the class decides, then the school, else 70 %. */
    val passMark: Int = sequenceOf(course?.long("pass_mark"), raw.long("pass_mark")).firstOrNull { it != null && it > 0 }?.toInt() ?: 70

    companion object { fun safeUrl(u: String) = Regex("""^https://[^\s<>"']+$""").matches(u) }
}

/** An opened invitation (`gd_inv`): [json] is the server's preview of what it is for. */
@Serializable
data class Invite(val code: String, val json: JsonObject) {
    val toOrg get() = json.text("type") == "org"
    val role get() = json.text("role")
    val orgName get() = json.text("org").orEmpty()
    val className get() = json.text("class")?.takeIf { it.isNotBlank() }
    val level get() = Level.of(json.text("level"))
    /** The sign-up role this invitation fixes. */
    val fixedRole: Role get() = if (toOrg) (if (role == "teacher") Role.Teacher else Role.Learner) else Role.of(role) ?: Role.Learner
}

class MailStatus(val required: Boolean, val verified: Boolean, val email: String, val stopped: Boolean)

enum class SignOut { Done, AskFirst, StorageFull }

/** What an account page tells the learner: plain text in both languages. */
class Message(val en: String, val de: String) : Exception(en) { fun of(l: UiLang) = l.t(en, de) }
