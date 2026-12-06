package com.peppeosmio.lockate.service.invite

import kotlin.io.encoding.Base64
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InviteLinkTest {
    private val secret = ByteArray(32) { (it * 7).toByte() }
    private val secretText = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT).encode(secret)

    @Test
    fun `a link is the join page with the server and the secret after the hash`() {
        val url = InviteLink("https://lockate.example.org", secret).toUrl()

        assertEquals("https://join.lockate.org/#server=lockate.example.org&s=$secretText", url)
        assertEquals(43, secretText.length)
    }

    @Test
    fun `a server that isn't plain https keeps its scheme and port`() {
        val url = InviteLink("http://10.0.2.2:3118", secret).toUrl()

        assertTrue(url.startsWith("https://join.lockate.org/#server=http"))
        val parsed = InviteLink.parse(url)!!
        assertEquals("http://10.0.2.2:3118", parsed.server)
    }

    @Test
    fun `a tapped link reads back`() {
        val parsed =
            InviteLink.parse("https://join.lockate.org/#server=lockate.example.org&s=$secretText")!!

        assertEquals("https://lockate.example.org", parsed.server)
        assertArrayEquals(secret, parsed.secret)
    }

    @Test
    fun `a link inside a pasted message is found`() {
        val message =
            "Join my group on Lockate: https://join.lockate.org/#server=lockate.example.org&s=$secretText\nSee you there!"

        val parsed = InviteLink.parse(message)!!

        assertEquals("https://lockate.example.org", parsed.server)
        assertArrayEquals(secret, parsed.secret)
    }

    @Test
    fun `punctuation after the link is not part of it`() {
        val parsed =
            InviteLink.parse(
                "Here: https://join.lockate.org/#server=lockate.example.org&s=$secretText."
            )

        assertNotNull(parsed)
        assertArrayEquals(secret, parsed!!.secret)
    }

    @Test
    fun `the parameters can come in any order`() {
        val parsed =
            InviteLink.parse("https://join.lockate.org/#s=$secretText&server=lockate.example.org")!!

        assertEquals("https://lockate.example.org", parsed.server)
    }

    @Test
    fun `a link on another host is rejected`() {
        assertNull(
            InviteLink.parse("https://evil.example.com/#server=lockate.example.org&s=$secretText")
        )
        assertNull(InviteLink.parse("https://join.lockate.org.evil.com/#server=a.b&s=$secretText"))
        assertNull(InviteLink.parse("http://join.lockate.org/#server=a.b&s=$secretText"))
    }

    @Test
    fun `a link without a secret or a server is rejected`() {
        assertNull(InviteLink.parse("https://join.lockate.org/#server=lockate.example.org"))
        assertNull(InviteLink.parse("https://join.lockate.org/#s=$secretText"))
        assertNull(InviteLink.parse("https://join.lockate.org/"))
        assertNull(InviteLink.parse("nothing to see here"))
    }

    @Test
    fun `a secret that isn't 32 bytes of base64url is rejected`() {
        assertNull(
            InviteLink.parse("https://join.lockate.org/#server=a.b&s=${secretText.dropLast(1)}")
        )
        assertNull(
            InviteLink.parse("https://join.lockate.org/#server=a.b&s=${secretText.dropLast(4)}")
        )
        assertNull(InviteLink.parse("https://join.lockate.org/#server=a.b&s=${"!".repeat(43)}"))
        assertNull(InviteLink.parse("https://join.lockate.org/#server=a.b&s=${secretText}A"))
    }
}
