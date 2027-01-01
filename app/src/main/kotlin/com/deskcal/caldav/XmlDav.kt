package com.deskcal.caldav

import com.deskcal.ical.IcsParser
import okhttp3.HttpUrl
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.w3c.dom.NodeList
import org.xml.sax.InputSource
import java.io.StringReader
import javax.xml.parsers.DocumentBuilderFactory

fun parseXml(xml: String): Document {
    if ("<!DOCTYPE" in xml.uppercase()) {
        throw IllegalArgumentException("DOCTYPE declarations are not allowed")
    }
    val factory = DocumentBuilderFactory.newInstance()
    factory.isNamespaceAware = true
    try {
        factory.isXIncludeAware = false
    } catch (_: Exception) {
    }
    try {
        factory.isExpandEntityReferences = false
    } catch (_: Exception) {
    }
    try {
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
    } catch (_: Exception) {
    }
    try {
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false)
    } catch (_: Exception) {
    }
    try {
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false)
    } catch (_: Exception) {
    }
    val builder = factory.newDocumentBuilder()
    return builder.parse(InputSource(StringReader(xml)))
}

fun Node.descendantElements(localName: String): List<Element> {
    val list: NodeList = when (this) {
        is Document -> getElementsByTagNameNS("*", localName)
        is Element -> getElementsByTagNameNS("*", localName)
        else -> (ownerDocument ?: return emptyList()).getElementsByTagNameNS("*", localName)
    }
    return (0 until list.length).map { list.item(it) as Element }
}

fun Element.childElements(localName: String): List<Element> =
    childNodes.toElementList().filter { it.localName == localName }

fun NodeList.toElementList(): List<Element> =
    (0 until length).mapNotNull { item(it) as? Element }

fun Element.descendantText(localName: String): String? =
    descendantElements(localName).firstOrNull()?.textContent

fun extractPropHref(doc: Document, propLocalName: String): String? {
    val prop = doc.descendantElements(propLocalName).firstOrNull() ?: return null
    return prop.descendantElements("href").firstOrNull()?.textContent?.trim()
}

/**
 * Maps event UID -> absolute resource URL from a calendar-query REPORT response.
 * Servers are free to name event resources anything (not necessarily `<uid>.ics`),
 * so writes must target the href the server reported, not a guessed filename —
 * otherwise Radicale answers 409 (CALDAV:no-uid-conflict) when the PUT would create
 * a second resource with an existing UID.
 */
fun parseEventHrefs(doc: Document, baseUrl: HttpUrl): Map<String, HttpUrl> {
    val map = LinkedHashMap<String, HttpUrl>()
    for (response in doc.descendantElements("response")) {
        val href = response.childElements("href").firstOrNull()?.textContent?.trim().orEmpty()
        val data = response.descendantText("calendar-data")?.trim().orEmpty()
        if (href.isEmpty() || data.isEmpty()) continue
        val url = baseUrl.resolve(href) ?: continue
        for (event in IcsParser.parseCalendar(data)) {
            if (event.uid.isNotBlank()) map.putIfAbsent(event.uid, url)
        }
    }
    return map
}

/**
 * All child resource hrefs of a collection PROPFIND (Depth 1), resolved against
 * [collectionUrl], excluding the collection itself. Used to locate an event's real
 * resource URL by scanning when a REPORT-based lookup misses.
 */
fun parseCollectionHrefs(doc: Document, collectionUrl: HttpUrl): List<HttpUrl> {
    val selfPath = collectionUrl.encodedPath.trimEnd('/')
    return doc.descendantElements("response").mapNotNull { response ->
        val href = response.childElements("href").firstOrNull()?.textContent?.trim().orEmpty()
        if (href.isEmpty()) return@mapNotNull null
        val url = collectionUrl.resolve(href) ?: return@mapNotNull null
        if (url.encodedPath.trimEnd('/') == selfPath) null else url
    }
}

fun parseCalendarCollections(doc: Document, homeUrl: HttpUrl): List<DiscoveredCalendar> {
    val homePath = homeUrl.encodedPath.trimEnd('/')
    return doc.descendantElements("response").mapNotNull { response ->
        val href = response.childElements("href").firstOrNull()?.textContent?.trim().orEmpty()
        if (href.isEmpty()) return@mapNotNull null
        // Resolve first, then compare encoded paths: hrefs may be absolute paths,
        // relative references or full URLs, and only the resolved URL is comparable.
        val url = homeUrl.resolve(href) ?: return@mapNotNull null
        if (url.encodedPath.trimEnd('/') == homePath) return@mapNotNull null
        val resourceType = response.descendantElements("resourcetype").firstOrNull()
        val isCalendar = resourceType?.descendantElements("calendar")?.isNotEmpty() == true
        if (!isCalendar) return@mapNotNull null
        val displayName =
            response.descendantElements("displayname").firstOrNull()?.textContent?.trim()
                ?.takeIf { it.isNotBlank() }
                ?: href.trim('/').substringAfterLast('/')
        val color = response.descendantElements("calendar-color").firstOrNull()?.textContent?.trim()
            ?.takeIf { it.isNotBlank() }
        DiscoveredCalendar(
            path = url.encodedPath,
            url = url,
            displayName = displayName,
            color = color,
        )
    }
}
