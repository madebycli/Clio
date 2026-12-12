// Adapted from Kototoro (Kototoro-app/Kototoro, Apache-2.0) at 81071b72b14c4ae6aa2114ad21ae6e1ff102c86f:
// app/src/main/kotlin/org/skepsun/kototoro/mihon/compat/KotoNetworkHelper.kt
// (earlier adaptations: f32242d649471627d8906a523511bc69217897eb, f4f37a5b7290da05c10b9325912f2a37ebeff0f9).
package io.github.landwarderer.futon.mihon.compat

import android.os.Looper
import android.util.Log
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.interceptor.CloudflareInterceptor
import eu.kanade.tachiyomi.network.interceptor.UncaughtExceptionInterceptor
import eu.kanade.tachiyomi.network.interceptor.UserAgentInterceptor
import io.github.landwarderer.futon.core.network.cloudflare.ClearanceSolver
import io.github.landwarderer.futon.core.network.cloudflare.solveClearanceAndRetry
import io.github.landwarderer.futon.core.network.webview.CloudflareSolveCoordinator
import io.github.landwarderer.futon.core.exceptions.CloudFlareBlockedException
import io.github.landwarderer.futon.core.exceptions.CloudFlareProtectedException
import io.github.landwarderer.futon.core.network.CloudFlareInterceptor as FutonCloudFlareInterceptor
import io.github.landwarderer.futon.core.network.cookies.sensitiveValueFingerprint
import io.github.landwarderer.futon.core.network.cookies.diagnosticIdentity
import io.github.landwarderer.futon.core.network.cookies.diagnosticHeaders
import io.github.landwarderer.futon.core.network.cookies.diagnosticSetCookie
import io.github.landwarderer.futon.mihon.model.toMangaSource
import io.github.landwarderer.futon.mihon.parsers.model.ContentSource
import io.github.landwarderer.futon.mihon.parsers.network.CloudFlareHelper
import io.github.landwarderer.futon.mihon.parsers.network.UserAgents
import okhttp3.CookieJar
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.brotli.BrotliInterceptor
import okhttp3.zstd.Zstd
import okio.Buffer
import org.koitharu.kotatsu.parsers.model.MangaSource
import java.util.concurrent.ConcurrentHashMap

/** Mihon/Keiyoushi network host with the same default-client ABI and Cloudflare semantics. */
class MihonNetworkHelper(
    baseClient: OkHttpClient,
    val cookieJar: CookieJar,
    private val clearanceSolver: ClearanceSolver? = null,
    private val solveCoordinator: CloudflareSolveCoordinator? = null,
    /** Read on every request, so a changed User-Agent setting applies without a restart. */
    private val userAgentProvider: () -> String = { UserAgents.CHROME_MOBILE },
) : NetworkHelper() {

    private val zstdRuntimeDependency = Zstd

    override val client: OkHttpClient = run {
        val builder = baseClient.newBuilder().apply {
            interceptors().clear()
            networkInterceptors().clear()
            cookieJar(cookieJar)
        }

        // Keep the exact three Mihon/Keiyoushi default interceptors first.
        builder.addInterceptor(UncaughtExceptionInterceptor())
        builder.addInterceptor(UserAgentInterceptor(::defaultUserAgentProvider))
        builder.addInterceptor(
            CloudflareInterceptor(
                delegate = Interceptor { chain -> chain.proceed(chain.request()) },
            ),
        )

        baseClient.interceptors.forEach { interceptor ->
            if (isCompatibleInterceptor(interceptor) && !isDefaultMihonInterceptor(interceptor)) {
                builder.addInterceptor(interceptor)
            }
        }
        baseClient.networkInterceptors.forEach { interceptor ->
            if (isCompatibleInterceptor(interceptor)) builder.addNetworkInterceptor(interceptor)
        }

        // Real Cloudflare handling. A genuine challenge is solved by Kototoro's current strategy: a fresh off-screen
        // WebView, shared per host, followed by one retry of the source request. This adapter also recovers the
        // request's source context and keeps the user agent Cloudflare accepted for the host.
        builder.addInterceptor { chain ->
            val originalRequest = chain.request()
                .withSourceRequestContext()
                .withCloudflareUserAgent()
            // Request headers belong to the extension: no browser-like headers are added here (Kototoro's
            // enrichApiRequestHeadersIfNeeded is deliberately not ported, see MihonNetworkHelperTest).
            val request = originalRequest
            val response = chain.proceed(request)
            val challengeUrl = request.toChallengeUrl()
            val protection = CloudFlareHelper.checkResponseForProtection(response)
            if (protection != CloudFlareHelper.PROTECTION_NOT_DETECTED) {
                // The pinned agent was challenged: the next clearance may be issued to another one.
                acceptedCloudflareUserAgents.remove(request.url.host.lowercase())
            }
            rememberAcceptedCloudflareUserAgent(request, response, protection)
            if (protection != CloudFlareHelper.PROTECTION_NOT_DETECTED) {
                Log.w(
                    TAG,
                    "Protection detected: type=${protectionLabel(protection)}, host=${request.url.host}, " +
                        "code=${response.code}, server=${sensitiveValueFingerprint(response.header("server"))}, " +
                        "cf-ray=${sensitiveValueFingerprint(response.header("cf-ray"))}, cf-mitigated=${sensitiveValueFingerprint(response.header("cf-mitigated"))}, " +
                        "url=${request.url.diagnosticIdentity()}",
                )
            }

            when (protection) {
                CloudFlareHelper.PROTECTION_BLOCKED -> response.closeThrowing(
                    CloudFlareBlockedException(
                        url = challengeUrl,
                        source = request.requestSource(),
                    ),
                )

                CloudFlareHelper.PROTECTION_CAPTCHA -> {
                    // Thrown when the challenge cannot be solved here: the screen then offers "Solve", which opens
                    // the challenge in a visible WebView (a checkbox challenge needs the user).
                    val error = CloudFlareProtectedException(
                        url = CloudFlareHelper.getBrowserChallengeUrl(request.url.toString()),
                        source = request.requestSource(),
                        headers = request.headers,
                        method = request.method,
                        body = request.replayableUtf8Body(),
                        contentType = request.header("Content-Type"),
                        originalUrl = request.url.toString(),
                    )
                    solveAndRetry(chain, request, response, error)
                }

                else -> response
            }
        }

        // Diagnostics deliberately run after the challenge interceptor so device logs show the
        // extension-visible request/response and distinguish a CF challenge from API errors such
        // as Comix's JSON {"message":"Invalid token."} response.
        builder.addInterceptor { chain ->
            val request = chain.request()
            val requestCookies = cookieJar.loadForRequest(request.url)
            val cfClearanceCookie = requestCookies.firstOrNull { it.name == "cf_clearance" }?.value
            val cookieNames = requestCookies.joinToString(",") { it.name }
            Log.d(
                TAG,
                "RequestMeta: host=${request.url.host}, ${request.diagnosticHeaders()}, " +
                    "hasCfClearance=${cfClearanceCookie != null}, " +
                    "cfClearanceFingerprint=${sensitiveValueFingerprint(cfClearanceCookie)}, cookies=[$cookieNames]",
            )
            Log.d(TAG, "Request: ${request.method} ${request.url.diagnosticIdentity()}")

            val response = chain.proceed(request)
            logCloudflareSetCookies(response)
            val responseCode = response.code
            val contentType = sensitiveValueFingerprint(response.header("Content-Type"))
            Log.d(
                TAG,
                "Response: $responseCode, Content-Type: $contentType, cf-ray=${sensitiveValueFingerprint(response.header("cf-ray"))}, cf-mitigated=${sensitiveValueFingerprint(response.header("cf-mitigated"))}, server=${sensitiveValueFingerprint(response.header("server"))}, URL: ${request.url.diagnosticIdentity()}",
            )

            if (!response.isSuccessful) {
                Log.w(TAG, "Non-successful response status=$responseCode; body omitted")
            }
            response
        }

        builder.build()
    }

    private fun isCompatibleInterceptor(interceptor: Interceptor): Boolean =
        interceptor !== BrotliInterceptor &&
            interceptor.javaClass.simpleName != "BrotliInterceptor" &&
            interceptor.javaClass.simpleName != "GZipInterceptor" &&
            interceptor.javaClass.simpleName != "IgnoreGzipInterceptor" &&
            interceptor !is FutonCloudFlareInterceptor

    private fun isDefaultMihonInterceptor(interceptor: Interceptor): Boolean =
        interceptor.javaClass.simpleName in MIHON_COMPAT_INTERCEPTOR_NAMES

    @Deprecated("The regular client handles Cloudflare by default")
    override val cloudflareClient: OkHttpClient = client.newBuilder()
        .addNetworkInterceptor(BrotliInterceptor)
        .build()

    override fun defaultUserAgentProvider(): String = userAgentProvider()

    private fun Response.closeThrowing(error: Throwable): Nothing {
        try {
            close()
        } catch (e: Exception) {
            error.addSuppressed(e)
        }
        throw error
    }

    private fun Request.toChallengeUrl(): String {
        val referer = header("Referer")?.toHttpUrlOrNull()
        if (referer != null && referer.host == url.host) {
            return referer.newBuilder().username("").password("").query(null).fragment(null).build().toString()
        }
        return url.newBuilder().username("").password("").encodedPath("/").query(null).fragment(null).build().toString()
    }

    /**
     * Kototoro's MIHON strategy: solves the challenge once per host in an off-screen WebView and retries [request]
     * once. Throws [error] when the challenge could not be solved or the retry is still challenged, and
     * [CloudFlareBlockedException] when the retry is blocked. The challenged [response] is closed in every case.
     */
    private fun solveAndRetry(
        chain: Interceptor.Chain,
        request: Request,
        response: Response,
        error: CloudFlareProtectedException,
    ): Response {
        val host = request.url.host.lowercase()
        val solver = clearanceSolver ?: response.closeThrowing(error)
        if (Looper.myLooper() == Looper.getMainLooper()) {
            Log.w(TAG, "Cloudflare automatic solve skipped on the main thread host=$host")
            response.closeThrowing(error)
        }
        response.close()
        val retried = runCatching { chain.solveClearanceAndRetry(request, solver, solveCoordinator) }
            .onFailure { Log.w(TAG, "Cloudflare offscreen solve failed host=$host type=${it.javaClass.simpleName}") }
            .getOrNull()
        if (retried == null) {
            Log.w(TAG, "Cloudflare offscreen solve did not pass host=$host; the user can solve it")
            throw error
        }
        val retryProtection = CloudFlareHelper.checkResponseForProtection(retried)
        rememberAcceptedCloudflareUserAgent(retried.request, retried, retryProtection)
        return when (retryProtection) {
            CloudFlareHelper.PROTECTION_NOT_DETECTED -> {
                Log.i(TAG, "Cloudflare solved host=$host; retry status=${retried.code}")
                retried
            }

            CloudFlareHelper.PROTECTION_BLOCKED -> retried.closeThrowing(
                CloudFlareBlockedException(url = request.toChallengeUrl(), source = request.requestSource()),
            )

            else -> {
                Log.w(TAG, "Cloudflare retry still challenged host=$host status=${retried.code}")
                retried.closeThrowing(error)
            }
        }
    }

    private fun Request.requestSource(): MangaSource? =
        tag(SourceRequestContext::class.java)?.source?.toMangaSource()
            ?: (tag(ContentSource::class.java) as MangaSource?)

    /** Recovers the source tag for requests an extension built without it (nested/legacy calls). */
    private fun Request.withSourceRequestContext(): Request {
        tag(SourceRequestContext::class.java)?.let { return this }
        val legacySource = tag(ContentSource::class.java)
            ?: MihonRequestContext.currentSource()
            ?: MihonRequestContext.sourceForHost(url.host)
            ?: return this
        Log.d(TAG, "Recovered source request context: host=${url.host}, source=${legacySource.name}")
        return newBuilder()
            .tag(ContentSource::class.java, legacySource)
            .tag(SourceRequestContext::class.java, SourceRequestContext.from(legacySource))
            .build()
    }

    /** A host that accepted a user agent with its clearance keeps getting that one, as Cloudflare binds the two. */
    private fun Request.withCloudflareUserAgent(): Request {
        val currentUserAgent = header("User-Agent")?.takeIf { it.isNotBlank() }
        val pinnedUserAgent = if (hasCloudflareClearance()) {
            acceptedCloudflareUserAgents[url.host.lowercase()]
        } else {
            null
        }
        val targetUserAgent = pinnedUserAgent ?: currentUserAgent ?: defaultUserAgentProvider()
        if (currentUserAgent == targetUserAgent) return this
        if (!pinnedUserAgent.isNullOrBlank() && !currentUserAgent.isNullOrBlank()) {
            Log.d(
                TAG,
                "Using accepted Cloudflare UA for host=${url.host}: " +
                    "from=${maskUserAgent(currentUserAgent)} to=${maskUserAgent(targetUserAgent)}",
            )
        }
        return newBuilder().header("User-Agent", targetUserAgent).build()
    }

    private fun Request.hasCloudflareClearance(): Boolean =
        cookieJar.loadForRequest(url).any { it.name == "cf_clearance" }

    private fun rememberAcceptedCloudflareUserAgent(request: Request, response: Response, protection: Int) {
        if (protection != CloudFlareHelper.PROTECTION_NOT_DETECTED || !response.isSuccessful) return
        if (!request.hasCloudflareClearance()) return
        val userAgent = request.header("User-Agent")?.takeIf { it.isNotBlank() } ?: return
        val host = request.url.host.lowercase()
        val previous = acceptedCloudflareUserAgents.put(host, userAgent)
        if (previous != userAgent) {
            Log.d(TAG, "Remembered accepted Cloudflare UA for host=$host: ${maskUserAgent(userAgent)}")
        }
    }

    private fun Request.replayableUtf8Body(): String? {
        val requestBody = body ?: return null
        if (requestBody.isDuplex() || requestBody.isOneShot() || requestBody.contentLength() > MAX_REPLAY_BODY_BYTES) {
            return null
        }
        return runCatching { Buffer().use { buffer -> requestBody.writeTo(buffer); buffer.readUtf8() } }.getOrNull()
    }

    private fun maskUserAgent(value: String?): String = sensitiveValueFingerprint(value)

    private fun logCloudflareSetCookies(response: Response) {
        val headers = response.headers("Set-Cookie").filter { it.startsWith("cf_clearance=", ignoreCase = true) }
        if (headers.isEmpty()) return
        Log.i(
            TAG,
            "Set-Cookie cf_clearance: status=${response.code}, url=${response.request.url.diagnosticIdentity()}, " +
                "cf-ray=${sensitiveValueFingerprint(response.header("cf-ray"))}, headers=${headers.joinToString(" | ", transform = ::summarizeSetCookie)}",
        )
    }

    private fun summarizeSetCookie(header: String): String = diagnosticSetCookie(header)

    companion object {
        private const val TAG = "MihonNetwork"
        private const val MAX_REPLAY_BODY_BYTES = 2L * 1024L * 1024L
        private val SAFE_COOKIE_ATTRIBUTES = setOf("domain", "path", "max-age", "expires", "samesite", "secure", "httponly")
        private val acceptedCloudflareUserAgents = ConcurrentHashMap<String, String>()

        private fun protectionLabel(protection: Int): String = when (protection) {
            CloudFlareHelper.PROTECTION_CAPTCHA -> "captcha"
            CloudFlareHelper.PROTECTION_BLOCKED -> "blocked"
            else -> "none"
        }
        private val MIHON_COMPAT_INTERCEPTOR_NAMES = setOf(
            "UncaughtExceptionInterceptor",
            "UserAgentInterceptor",
            "CloudflareInterceptor",
        )
    }
}
