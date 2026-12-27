package com.deskcal.caldav

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Test

class CalDavClientTest {

    private fun client(base: String) = CalDavClient.create(base, "user", "pass", false)

    private fun discovered(path: String, base: String = "https://cal.example.com/") =
        DiscoveredCalendar(path, base.toHttpUrl().resolve(path)!!, "cal", null)

    @Test
    fun exactPathMatchUsesDiscoveredUrl() {
        val c = client("https://cal.example.com/")
        val d = listOf(discovered("/alice/personal/"), discovered("/alice/work/"))
        assertEquals(
            "https://cal.example.com/alice/work/",
            c.resolveCalendarUrl("/alice/work/", d).toString(),
        )
    }

    @Test
    fun storedPathWithExtraPrefixMatchesBySuffix() {
        // Stored when the server was exposed under /radicale, now served at the root.
        val c = client("https://cal.example.com/")
        val d = listOf(discovered("/alice/personal/"))
        assertEquals(
            "https://cal.example.com/alice/personal/",
            c.resolveCalendarUrl("/radicale/alice/personal/", d).toString(),
        )
    }

    @Test
    fun storedPathWithoutPrefixMatchesDiscoveredWithPrefix() {
        val c = client("https://cal.example.com/radicale/")
        val d = listOf(discovered("/radicale/alice/personal/", "https://cal.example.com/radicale/"))
        assertEquals(
            "https://cal.example.com/radicale/alice/personal/",
            c.resolveCalendarUrl("/alice/personal/", d).toString(),
        )
    }

    @Test
    fun similarButDifferentPathsDoNotMatch() {
        val c = client("https://cal.example.com/")
        val d = listOf(discovered("/alice/personal/"))
        // /alice/personal2/ shares a prefix but not a path-segment suffix -> fallback.
        assertEquals(
            "https://cal.example.com/alice/personal2/",
            c.resolveCalendarUrl("/alice/personal2/", d).toString(),
        )
    }

    @Test
    fun unknownPathFallsBackToBaseUrlResolve() {
        val c = client("https://cal.example.com/radicale/")
        val d = listOf(discovered("/bob/work/", "https://cal.example.com/radicale/"))
        assertEquals(
            "https://cal.example.com/alice/personal/",
            c.resolveCalendarUrl("/alice/personal/", d).toString(),
        )
    }

    @Test
    fun emptyDiscoveryFallsBackToBaseUrlResolve() {
        val c = client("https://cal.example.com/")
        assertEquals(
            "https://cal.example.com/alice/personal/",
            c.resolveCalendarUrl("/alice/personal/", emptyList()).toString(),
        )
    }
}
