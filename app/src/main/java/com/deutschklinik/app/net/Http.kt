package com.deutschklinik.app.net

import com.deutschklinik.app.BuildConfig
import com.deutschklinik.app.state.AppConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import okhttp3.Cache
import okhttp3.CacheControl
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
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
    /** Debug builds only (`deutschklinik://debug-offline/on`): behaves as without internet. */
    @Volatile var testOffline = false

    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS).readTimeout(40, TimeUnit.SECONDS).callTimeout(120, TimeUnit.SECONDS)
        .apply { if (cacheDir != null) cache(Cache(File(cacheDir, "http"), 40L * 1024 * 1024)) }
        .addInterceptor { chain ->
            if (BuildConfig.DEBUG && testOffline) throw IOException("offline test")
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

    /** Streams a file to [use] with its progress from 0 to 1 (or null while the size is unknown). */
    suspend fun <T> download(url: String, onProgress: (Float?) -> Unit = {}, use: (InputStream) -> T): T = withContext(Dispatchers.IO) {
        // Large files may take minutes on a slow line; only silence ends a download.
        client.newBuilder().callTimeout(0, TimeUnit.SECONDS).build().newCall(Request.Builder().url(url).cacheControl(CacheControl.Builder().noStore().build()).build()).await().use { r ->
            if (r.code !in 200..299) throw HttpError(r.code, "")
            val total = r.body.contentLength(); var got = 0L; var last = -1
            use(object : FilterInputStream(r.body.byteStream()) {
                private fun count(n: Int): Int {
                    if (n > 0) { got += n; val pc = if (total > 0) (got * 100 / total).toInt() else -1; if (pc != last) { last = pc; onProgress(if (pc < 0) null else pc / 100f) } }
                    return n
                }
                override fun read(): Int = super.read().also { if (it >= 0) count(1) }
                override fun read(b: ByteArray, off: Int, len: Int): Int = count(super.read(b, off, len))
            })
        }
    }

    suspend fun request(method: String, url: String, body: JsonElement? = null, headers: Map<String, String> = emptyMap()): Reply {
        val payload = body?.toString()?.toRequestBody(JSON_TYPE)
        val b = Request.Builder().url(url)
        headers.forEach { (k, v) -> b.header(k, v) }
        b.method(method, payload ?: if (method in NEEDS_BODY) ByteArray(0).toRequestBody() else null)
        return send(b.build())
    }

    /** Sends a file as the body; anything but success throws [HttpError]. */
    suspend fun upload(url: String, bytes: ByteArray, type: String, headers: Map<String, String>): Reply {
        val b = Request.Builder().url(url).post(bytes.toRequestBody(type.toMediaType()))
        headers.forEach { (k, v) -> b.header(k, v) }
        return send(b.build()).also { if (!it.ok) throw HttpError(it.status, it.text.take(2000)) }
    }

    companion object {
        private val NEEDS_BODY = setOf("POST", "PUT", "PATCH")
        private val OUR_HOSTS get() = setOf(AppConfig.WORKER, AppConfig.SUPABASE).map { it.substringAfter("://").substringBefore('/').substringBefore(':') }.toSet()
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
