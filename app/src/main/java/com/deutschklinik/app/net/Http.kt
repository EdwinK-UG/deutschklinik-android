package com.deutschklinik.app.net

import com.deutschklinik.app.state.AppConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import okhttp3.Cache
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** An answer that wasn't 2xx. [body] is for decisions in code, never shown to learners. */
class HttpError(val status: Int, val body: String) : IOException("HTTP $status")

val AppJson: Json = Json { ignoreUnknownKeys = true; isLenient = true; explicitNulls = false; coerceInputValues = true }
val JSON_TYPE = "application/json; charset=utf-8".toMediaType()

class Reply(val status: Int, val body: ByteArray, val headers: okhttp3.Headers) {
    val text: String get() = body.decodeToString()
    val ok: Boolean get() = status in 200..299
}

/** One client for everything. The app's own servers get the client header; nothing ever gets an `Origin`. */
class Http(cacheDir: File?) {
    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS).readTimeout(40, TimeUnit.SECONDS).callTimeout(120, TimeUnit.SECONDS)
        .apply { if (cacheDir != null) cache(Cache(File(cacheDir, "http"), 40L * 1024 * 1024)) }
        .addInterceptor { chain ->
            val r = chain.request()
            val ours = r.url.host in OUR_HOSTS
            chain.proceed(
                r.newBuilder().removeHeader("Origin")
                    .header("User-Agent", "Deutschklinik-Android")
                    .apply { if (ours) header(AppConfig.CLIENT_HEADER, AppConfig.clientHeaderValue) }
                    .build()
            )
        }
        .build()

    suspend fun send(request: Request): Reply = withContext(Dispatchers.IO) {
        client.newCall(request).await().use { Reply(it.code, it.body.bytes(), it.headers) }
    }

    /** GET that must succeed. */
    suspend fun get(url: String, headers: Map<String, String> = emptyMap(), fresh: Boolean = false): Reply {
        val b = Request.Builder().url(url)
        headers.forEach { (k, v) -> b.header(k, v) }
        if (fresh) b.header("Cache-Control", "no-cache")
        return send(b.build()).also { if (!it.ok) throw HttpError(it.status, it.text.take(2000)) }
    }

    suspend fun getText(url: String, fresh: Boolean = false): String = get(url, fresh = fresh).text

    suspend fun request(method: String, url: String, body: JsonElement? = null, headers: Map<String, String> = emptyMap()): Reply {
        val payload = body?.toString()?.toRequestBody(JSON_TYPE)
        val b = Request.Builder().url(url)
        headers.forEach { (k, v) -> b.header(k, v) }
        b.method(method, payload ?: if (method in NEEDS_BODY) ByteArray(0).toRequestBody() else null)
        return send(b.build())
    }

    companion object {
        private val NEEDS_BODY = setOf("POST", "PUT", "PATCH")
        private val OUR_HOSTS = setOf(AppConfig.WORKER, AppConfig.SUPABASE).map { it.substringAfter("://") }.toSet()
    }
}

suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
    cont.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) { if (cont.isActive) cont.resumeWithException(e) }
        override fun onResponse(call: Call, response: Response) { if (cont.isActive) cont.resume(response) { _, r, _ -> r.close() } else response.close() }
    })
}

/** `runCatching` that lets coroutine cancellation through. */
inline fun <T> attempt(block: () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Result.failure(e)
}
