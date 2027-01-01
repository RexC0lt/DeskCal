package com.deskcal.caldav

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.Calendar
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

data class DiscoveredCalendar(
    val path: String,
    val url: HttpUrl,
    val displayName: String,
    val color: String?,
)

class CalDavClient private constructor(
    val baseUrl: HttpUrl,
    private val username: String,
    private val password: String,
    trustSelfSigned: Boolean,
) {

    private val client: OkHttpClient = sharedClient(trustSelfSigned)

    fun resolve(path: String): HttpUrl? = baseUrl.resolve(path)

    /**
     * Maps a stored calendar path to the URL to talk to. A fresh discovery wins:
     * the stored path may predate a change of the server URL or reverse-proxy
     * prefix (or the calendar may have been renamed/deleted server-side), in
     * which case resolving it against the base URL points at a resource that no
     * longer exists and every REPORT 404s even though discovery still works.
     */
    fun resolveCalendarUrl(path: String, discovered: List<DiscoveredCalendar>): HttpUrl {
        discovered.firstOrNull { it.path == path }?.let { return it.url }
        val p = path.trim('/')
        if (p.isNotEmpty()) {
            discovered.firstOrNull { d ->
                val dp = d.path.trim('/')
                dp.isNotEmpty() && (p.endsWith("/$dp") || dp.endsWith("/$p"))
            }?.let { return it.url }
        }
        return resolve(path) ?: baseUrl
    }

    suspend fun discover(): List<DiscoveredCalendar> = withContext(Dispatchers.IO) {
        val rootWellKnown = HttpUrl.Builder()
            .scheme(baseUrl.scheme)
            .host(baseUrl.host)
            .port(baseUrl.port)
            .addPathSegments(".well-known/caldav")
            .build()
        val baseWellKnown = baseUrl.newBuilder().addPathSegments(".well-known/caldav").build()

        var principalUrl: HttpUrl? = null
        for (candidate in listOf(rootWellKnown, baseWellKnown)) {
            try {
                val doc = propfind(candidate, depth = 0)
                principalUrl = extractPropHref(doc, "current-user-principal")?.let { baseUrl.resolve(it) }
                if (principalUrl != null) break
            } catch (e: CalDavException) {
                if (e is CalDavException.Auth || e is CalDavException.Tls) throw e
            }
        }
        if (principalUrl == null) principalUrl = baseUrl

        val homeUrl: HttpUrl = try {
            val doc = propfind(principalUrl, depth = 0)
            extractPropHref(doc, "calendar-home-set")?.let { baseUrl.resolve(it) } ?: principalUrl
        } catch (e: CalDavException) {
            if (e is CalDavException.Auth || e is CalDavException.Tls) throw e
            principalUrl
        }

        val homeDoc = propfind(homeUrl, depth = 1)
        parseCalendarCollections(homeDoc, homeUrl)
    }

    suspend fun fetchEvents(
        calendarUrl: HttpUrl,
        rangeStart: Long,
        rangeEnd: Long,
    ): List<String> = withContext(Dispatchers.IO) {
        val body = calendarQueryBody(rangeStart, rangeEnd).toRequestBody(XML_MEDIA_TYPE)
        val doc = parseReport(report(calendarUrl, body))
        doc.descendantElements("response").mapNotNull { response ->
            response.descendantText("calendar-data")?.trim()?.takeIf { it.isNotBlank() }
        }
    }

    /**
     * All event resources of a calendar as UID -> absolute URL (from a calendar-query
     * REPORT without time-range). Used to address events by their real href instead of
     * a guessed `<uid>.ics` filename: a PUT to a fresh filename whose UID already exists
     * in the collection is rejected by Radicale with 409 (CALDAV:no-uid-conflict).
     */
    suspend fun listEventHrefs(calendarUrl: HttpUrl): Map<String, HttpUrl> =
        withContext(Dispatchers.IO) {
            val body = CALENDAR_QUERY_ALL_BODY.toRequestBody(XML_MEDIA_TYPE)
            val doc = parseReport(report(calendarUrl, body))
            parseEventHrefs(doc, calendarUrl)
        }

    /** Child resource URLs of a collection (PROPFIND Depth 1), without the collection itself. */
    suspend fun listCollectionHrefs(collectionUrl: HttpUrl): List<HttpUrl> =
        withContext(Dispatchers.IO) {
            parseCollectionHrefs(propfind(collectionUrl, depth = 1), collectionUrl)
        }

    private fun parseReport(xml: String): org.w3c.dom.Document = try {
        parseXml(xml)
    } catch (e: Exception) {
        throw CalDavException.Parse("Invalid XML in REPORT response: ${e.message}")
    }

    private suspend fun report(calendarUrl: HttpUrl, body: RequestBody): String =
        withContext(Dispatchers.IO) {
            var currentUrl = calendarUrl
            var redirects = 0
            while (true) {
                val request = newRequest(currentUrl)
                    .method("REPORT", body)
                    .header("Depth", "1")
                    .build()
                val (code, location, text) = executeRaw(request)
                if (code == 207 || code == 200) return@withContext text
                if (code in 300..399 && redirects < MAX_REDIRECTS) {
                    val target = location?.let { currentUrl.resolve(it) }
                    if (target == null) {
                        throw CalDavException.HttpError(code, "Redirect without valid location (HTTP $code)")
                    }
                    currentUrl = target
                    redirects++
                    continue
                }
                throw httpError(code, currentUrl)
            }
            // The while(true) loop never falls through; this only satisfies the compiler.
            @Suppress("UNREACHABLE_CODE")
            throw CalDavException.HttpError(-1, "unreachable")
        }

    suspend fun getEvent(eventUrl: HttpUrl): String? {
        val (code, _, text) = davRequest(eventUrl, "GET", null)
        return if (code == 200) text else null
    }

    suspend fun putEvent(eventUrl: HttpUrl, ics: String, create: Boolean) {
        val body = ics.toRequestBody(CALENDAR_MEDIA_TYPE)
        val headers = if (create) mapOf("If-None-Match" to "*") else emptyMap()
        val (code, _, _) = davRequest(eventUrl, "PUT", body, headers)
        if (code !in listOf(200, 201, 204)) throw httpError(code, eventUrl)
    }

    suspend fun deleteEvent(eventUrl: HttpUrl) {
        val (code, _, _) = davRequest(eventUrl, "DELETE", null)
        if (code !in listOf(200, 204)) throw httpError(code, eventUrl)
    }

    /** Fallback resource name for a new event: `<calendar>/<uid>.ics`. */
    fun eventUrl(calendarUrl: HttpUrl, uid: String): HttpUrl =
        calendarUrl.newBuilder().addPathSegment("$uid.ics").build()

    private suspend fun davRequest(
        url: HttpUrl,
        method: String,
        body: RequestBody?,
        extraHeaders: Map<String, String> = emptyMap(),
    ): Triple<Int, String?, String> = withContext(Dispatchers.IO) {
        davRequestBlocking(url, method, body, extraHeaders)
    }

    private fun davRequestBlocking(
        url: HttpUrl,
        method: String,
        body: RequestBody?,
        extraHeaders: Map<String, String>,
    ): Triple<Int, String?, String> {
        var currentUrl = url
        var redirects = 0
        while (true) {
            val builder = newRequest(currentUrl).method(method, body)
            for ((k, v) in extraHeaders) builder.header(k, v)
            val (code, location, text) = executeRaw(builder.build())
            if (code in 300..399 && redirects < MAX_REDIRECTS) {
                val target = location?.let { currentUrl.resolve(it) }
                    ?: throw CalDavException.HttpError(code, "Redirect without valid location (HTTP $code)")
                currentUrl = target
                redirects++
                continue
            }
            return Triple(code, location, text)
        }
    }

    private suspend fun propfind(url: HttpUrl, depth: Int): org.w3c.dom.Document =
        withContext(Dispatchers.IO) {
            var currentUrl = url
            var redirects = 0
            var xml = ""
            while (true) {
                val body = PROPFIND_BODY.toRequestBody(XML_MEDIA_TYPE)
                val request = newRequest(currentUrl)
                    .method("PROPFIND", body)
                    .header("Depth", depth.toString())
                    .build()
                val (code, location, text) = executeRaw(request)
                if (code == 207 || code == 200) {
                    xml = text
                    break
                }
                if (code in 300..399 && redirects < MAX_REDIRECTS) {
                    val target = location?.let { currentUrl.resolve(it) }
                    if (target == null) {
                        throw CalDavException.HttpError(code, "Redirect without valid location (HTTP $code)")
                    }
                    currentUrl = target
                    redirects++
                    continue
                }
                throw httpError(code, currentUrl)
            }
            try {
                parseXml(xml)
            } catch (e: Exception) {
                throw CalDavException.Parse("Invalid XML in PROPFIND response: ${e.message}")
            }
        }

    private fun executeRaw(request: Request): Triple<Int, String?, String> {
        client.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            return Triple(response.code, response.header("Location"), text)
        }
    }

    private fun httpError(code: Int, url: HttpUrl): CalDavException = when {
        code == 401 || code == 403 -> CalDavException.Auth("HTTP $code")
        code == 404 -> CalDavException.NotFound("HTTP 404 for $url")
        else -> CalDavException.HttpError(code, "HTTP $code for $url")
    }

    private fun newRequest(url: HttpUrl): Request.Builder {
        val builder = Request.Builder()
            .url(url)
            .header("Accept", "application/xml, text/xml, */*")
        // Never hand the stored Basic credentials to a different host or over a
        // downgrade from https to http (cross-origin redirects / absolute hrefs would
        // otherwise leak them in cleartext).
        val sameHost = url.host == baseUrl.host
        val downgrade = baseUrl.scheme == "https" && url.scheme == "http"
        if (sameHost && !downgrade) {
            builder.header("Authorization", Credentials.basic(username, password))
        }
        return builder
    }

    companion object {
        private val XML_MEDIA_TYPE = "application/xml; charset=utf-8".toMediaType()
        private val CALENDAR_MEDIA_TYPE = "text/calendar; charset=utf-8".toMediaType()
        private const val MAX_REDIRECTS = 5

        private val sharedClients = ConcurrentHashMap<Boolean, OkHttpClient>()

        /** One OkHttpClient per TLS mode: shares its connection pool and dispatcher. */
        private fun sharedClient(trustSelfSigned: Boolean): OkHttpClient =
            sharedClients.getOrPut(trustSelfSigned) {
                val builder = OkHttpClient.Builder()
                    .connectTimeout(10, TimeUnit.SECONDS)
                    .readTimeout(30, TimeUnit.SECONDS)
                    .writeTimeout(30, TimeUnit.SECONDS)
                    .callTimeout(60, TimeUnit.SECONDS)
                    // DAV discovery relies on redirects (e.g. /.well-known/caldav -> /user/).
                    // OkHttp converts a redirected PROPFIND/REPORT into a GET, which makes the
                    // server answer with HTML instead of XML. Redirects are therefore followed
                    // manually, preserving the original request method.
                    .followRedirects(false)
                    .followSslRedirects(false)
                if (trustSelfSigned) {
                    val trustManager = object : X509TrustManager {
                        override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {}
                        override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {}
                        override fun getAcceptedIssuers(): Array<X509Certificate> = arrayOf()
                    }
                    val sslContext = SSLContext.getInstance("TLS")
                    sslContext.init(null, arrayOf(trustManager), SecureRandom())
                    builder.sslSocketFactory(sslContext.socketFactory, trustManager)
                    builder.hostnameVerifier { _, _ -> true }
                }
                builder.build()
            }

        fun create(
            serverUrl: String,
            username: String,
            password: String,
            trustSelfSigned: Boolean,
        ): CalDavClient {
            var normalized = serverUrl.trim().trimEnd('/') + "/"
            if (!normalized.startsWith("http://") && !normalized.startsWith("https://")) {
                normalized = "https://$normalized"
            }
            return CalDavClient(normalized.toHttpUrl(), username, password, trustSelfSigned)
        }

        private const val PROPFIND_BODY =
            """<?xml version="1.0" encoding="utf-8"?>""" +
                """<D:propfind xmlns:D="DAV:" xmlns:C="urn:ietf:params:xml:ns:caldav">""" +
                """<D:prop><D:current-user-principal/><C:calendar-home-set/>""" +
                """<D:resourcetype/><D:displayname/></D:prop></D:propfind>"""

        private const val CALENDAR_QUERY_ALL_BODY =
            """<?xml version=\"1.0\" encoding=\"utf-8\"?>""" +
                """<C:calendar-query xmlns:D=\"DAV:\" xmlns:C=\"urn:ietf:params:xml:ns:caldav\">""" +
                """<D:prop><D:getetag/><C:calendar-data/></D:prop>""" +
                """<C:filter><C:comp-filter name=\"VCALENDAR\"><C:comp-filter name=\"VEVENT\"/>""" +
                """</C:comp-filter></C:filter></C:calendar-query>"""

        fun calendarQueryBody(rangeStart: Long, rangeEnd: Long): String {
            val start = icalUtc(rangeStart)
            val end = icalUtc(rangeEnd)
            return """<?xml version="1.0" encoding="utf-8"?>""" +
                """<C:calendar-query xmlns:D="DAV:" xmlns:C="urn:ietf:params:xml:ns:caldav">""" +
                """<D:prop><D:getetag/><C:calendar-data/></D:prop>""" +
                """<C:filter><C:comp-filter name="VCALENDAR"><C:comp-filter name="VEVENT">""" +
                """<C:time-range start="$start" end="$end"/>""" +
                """</C:comp-filter></C:comp-filter></C:filter></C:calendar-query>"""
        }

        fun icalUtc(millis: Long): String {
            val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
            cal.timeInMillis = millis
            fun two(n: Int) = n.toString().padStart(2, '0')
            return buildString {
                append(cal.get(Calendar.YEAR))
                append(two(cal.get(Calendar.MONTH) + 1))
                append(two(cal.get(Calendar.DAY_OF_MONTH)))
                append('T')
                append(two(cal.get(Calendar.HOUR_OF_DAY)))
                append(two(cal.get(Calendar.MINUTE)))
                append(two(cal.get(Calendar.SECOND)))
                append('Z')
            }
        }
    }
}
