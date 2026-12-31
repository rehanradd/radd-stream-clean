package com.raddstream.app.network.models

import org.junit.Assert.assertEquals
import org.junit.Test

/** Extract-minted cleartext upgrade (31 Dec 2026): named-host http
 *  becomes https; loopback/private/IP-literal/.local stay http. */
class CleartextUpgrade20261231Test {

    @Test fun namedHostHttpUpgrades() {
        assertEquals(
            "https://cdn.example.org/v/movie.mp4?token=abc",
            WireText.upgradeCleartextUrl(
                "http://cdn.example.org/v/movie.mp4?token=abc"),
        )
    }

    @Test fun uppercaseSchemeUpgrades() {
        assertEquals(
            "https://cdn.example.org/a.m3u8",
            WireText.upgradeCleartextUrl("HTTP://cdn.example.org/a.m3u8"),
        )
    }

    @Test fun explicitPort80DroppedOtherPortsKept() {
        assertEquals(
            "https://cdn.example.org/v.mp4",
            WireText.upgradeCleartextUrl("http://cdn.example.org:80/v.mp4"),
        )
        assertEquals(
            "https://cdn.example.org:8443/v.mp4",
            WireText.upgradeCleartextUrl(
                "http://cdn.example.org:8443/v.mp4"),
        )
    }

    @Test fun httpsAndProtocolRelativeUntouched() {
        assertEquals(
            "https://cdn.example.org/v.mp4",
            WireText.upgradeCleartextUrl("https://cdn.example.org/v.mp4"),
        )
        assertEquals(
            "//cdn.example.org/v.mp4",
            WireText.upgradeCleartextUrl("//cdn.example.org/v.mp4"),
        )
    }

    @Test fun loopbackAndLocalStayHttp() {
        for (url in listOf(
            "http://127.0.0.1:8080/file?t=x",
            "http://localhost:9000/v.mp4",
            "http://10.0.2.2:8080/v.mp4",
            "http://192.168.1.20:8080/v.mp4",
            "http://nas.local/v.mp4",
        )) assertEquals(url, WireText.upgradeCleartextUrl(url))
    }

    @Test fun ipLiteralStaysHttp() {
        // Plain-http fallback backend / bare-IP media: no TLS cert to
        // upgrade to; already NSC-excepted or already dead, never break
        // a working cleartext path by guessing https.
        assertEquals(
            "http://203.0.113.7/v.mp4",
            WireText.upgradeCleartextUrl("http://203.0.113.7/v.mp4"),
        )
        assertEquals(
            "http://[2001:db8::1]/v.mp4",
            WireText.upgradeCleartextUrl("http://[2001:db8::1]/v.mp4"),
        )
    }

    @Test fun userinfoAndSpacesPreserved() {
        assertEquals(
            "https://user@cdn.example.org/My Movie.mp4",
            WireText.upgradeCleartextUrl(
                "http://user@cdn.example.org/My Movie.mp4"),
        )
    }

    @Test fun malformedUntouched() {
        assertEquals("http:///v.mp4",
            WireText.upgradeCleartextUrl("http:///v.mp4"))
        assertEquals("", WireText.upgradeCleartextUrl(""))
    }
}
