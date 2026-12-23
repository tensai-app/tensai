package io.github.tensaiapp.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.LinkAnnotation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** When a reply's link opens at once, and how the dialog writes its address. */
class LinkGuardTest {

    private fun direct(text: String, url: String, readPersonal: Boolean = false) = opensDirectly(text, url, readPersonal)

    @Test
    fun aTextThatDiffersFromTheAddressShowsIt() {
        assertFalse(direct("Source", "https://evil.example/?d=secret"))
        assertFalse(direct("https://good.example", "https://evil.example"))
        assertFalse(direct("good.example", "https://good.example.evil.example"))
        assertFalse(direct("good.example/a", "https://good.example/b"))
        assertFalse(direct("good.example", "https://good.example/?d=secret"))
        assertFalse(direct("good.example", "https://good.example/#secret"))
        assertFalse(direct("good.example", "https://good.example:8443"))
        assertFalse(direct("https://good.example", "http://good.example"))
        assertFalse(direct("", "https://good.example"))
    }

    @Test
    fun aTextThatIsTheAddressOpensIt() {
        assertTrue(direct("https://example.com/a?q=1", "https://example.com/a?q=1"))
        assertTrue(direct("example.com/a", "https://example.com/a/"))
        assertTrue(direct(" Example.com ", "https://example.com/"))
        assertTrue(direct("example.com", "http://example.com"))
    }

    @Test
    fun aChatWithPersonalDataAlwaysShowsTheAddress() {
        assertFalse(direct("https://example.com/a", "https://example.com/a", readPersonal = true))
    }

    @Test
    fun aTapOpensAsksOrDoesNothing() {
        val url = "https://example.com/a"
        assertEquals(LinkTapAction.Open, linkTapAction(url, url, readPersonal = false))
        assertEquals(LinkTapAction.Ask, linkTapAction(url, url, readPersonal = true))
        assertEquals(LinkTapAction.Ask, linkTapAction("Source", url, readPersonal = false))
        assertEquals(LinkTapAction.Ask, linkTapAction("Source", url, readPersonal = true))
        assertEquals(LinkTapAction.Nothing, linkTapAction("tel:123", "tel:123", readPersonal = false))
    }

    @Test
    fun theBoldLineIsTheRegisteredDomain() {
        val url = webAddress("https://good.example.${"padding.".repeat(20)}evil.example/")!!
        assertEquals("evil.example", linkAddress(url) { "evil.example" }.domain)
        // No registered domain (an IP address, localhost), or no list: the whole host.
        assertEquals(url.host, linkAddress(url) { null }.domain)
        assertEquals(url.host, linkAddress(url) { error("no list") }.domain)
    }

    @Test
    fun lookAlikeHostsShowTheAddressInItsAsciiForm() {
        val cyrillic = "https://\u0430pple.com/"
        assertFalse(direct(cyrillic, cyrillic))
        assertFalse(direct("apple.com", cyrillic))
        val address = linkAddress(webAddress(cyrillic)!!)
        assertEquals("https://xn--pple-43d.com/", address.full)
        assertEquals("\u0430pple.com", address.unicodeHost)
        assertFalse(direct("apple.com", "https://xn--pple-43d.com"))
        assertNull(linkAddress(webAddress("https://apple.com")!!).unicodeHost)
    }

    @Test
    fun aUserBeforeTheHostIsNotTheHost() {
        val url = "https://good.example@evil.example/x"
        assertFalse(direct(url, url))
        assertFalse(direct("good.example", url))
        assertHost("evil.example", url)
        // A browser reads `\` as `/`: this one goes to evil.example, not to good.example.
        assertHost("evil.example", "https://evil.example\\@good.example/")
        assertHost("evil.example", "https://%65vil.example/")
        assertHost("[::1]", "http://a:b@[::1]:8080/")
    }

    private fun assertHost(host: String, url: String) {
        val address = linkAddress(webAddress(url)!!)
        assertEquals(host, address.full.substring(address.host.first, address.host.last + 1))
    }

    @Test
    fun bidiAndControlCharactersAreNeverWrittenRaw() {
        val url = "https://example.com/\u202Egpj.exe\u0007\u200B"
        assertFalse(direct(url, url))
        assertFalse(direct("https://example.com/\u202E", "https://example.com/"))
        assertTrue(linkAddress(webAddress(url)!!).full.all { it in '!'..'~' })
    }

    @Test
    fun aNonWebSchemeIsNoAddress() {
        listOf("intent://x#Intent;end", "tel:123", "file:///sdcard/x", "javascript:alert(1)", "http://", "https://a b.com").forEach {
            assertNull(it, webAddress(it))
            assertFalse(it, direct(it, it))
        }
    }

    @Test
    fun aTapGoesThroughTheGuardWithTheTextTheReaderSaw() {
        val taps = mutableListOf<Pair<String, String>>()
        val paragraph = parseMarkdown("See [the **source**](https://evil.example/?d=1) and [this](tel:123).").firstChild
        val drawn = inlineString(paragraph, Color.Gray, Color.Blue) { text, destination -> taps += text to destination }

        val link = drawn.getLinkAnnotations(0, drawn.length).single().item as LinkAnnotation.Url
        link.linkInteractionListener!!.onClick(link)

        assertEquals(listOf("the source" to "https://evil.example/?d=1"), taps)
    }

    @Test
    fun aLinkBesideADisplayFormulaGoesThroughTheGuardToo() {
        val taps = mutableListOf<Pair<String, String>>()
        val paragraph = parseMarkdown("[before](https://a.example)  \n\$\$\nx^2\n\$\$\n[after](https://b.example)").firstChild
        val drawn = paragraphAroundMaths(paragraph, displayMathScope(paragraph)!!, Color.Gray, Color.Blue) { text, destination ->
            taps += text to destination
        }

        drawn.getLinkAnnotations(0, drawn.length).forEach {
            val link = it.item as LinkAnnotation.Url
            link.linkInteractionListener!!.onClick(link)
        }

        assertEquals(listOf("before" to "https://a.example", "after" to "https://b.example"), taps)
    }
}
