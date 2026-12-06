package com.peppeosmio.lockate.service.invite

import com.peppeosmio.lockate.domain.ServerUrl
import java.net.URLDecoder
import java.net.URLEncoder
import kotlin.io.encoding.Base64

/**
 * An invite link, `https://join.lockate.org/#server=<server>&s=<secret>`: where the group is and
 * the secret that opens its invite. It reads the same tapped, pasted inside a message or scanned.
 */
class InviteLink(val server: String, val secret: ByteArray) {

    fun toUrl(): String {
        val address = server.removePrefix("https://")
        return "$PREFIX#server=${encode(address)}&s=${BASE64URL.encode(secret)}"
    }

    companion object {
        private const val PREFIX = "https://join.lockate.org/"
        private const val SECRET_BYTES = 32
        private val BASE64URL = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)
        private val LINK = Regex("""https://join\.lockate\.org/#(\S+)""", RegexOption.IGNORE_CASE)
        private val SECRET = Regex("""[A-Za-z0-9_-]{43}""")
        private val TRAILING_PUNCTUATION =
            charArrayOf('.', ',', ';', ':', '!', '?', ')', '>', '"', '\'')

        /** The first invite link in [text], which is a whole link or a message that holds one */
        fun parse(text: String): InviteLink? =
            LINK.findAll(text).firstNotNullOfOrNull {
                fromFragment(it.groupValues[1].trimEnd(*TRAILING_PUNCTUATION))
            }

        private fun fromFragment(fragment: String): InviteLink? {
            val params =
                fragment
                    .split('&')
                    .mapNotNull { pair ->
                        val parts = pair.split('=', limit = 2)
                        if (parts.size == 2) parts[0] to parts[1] else null
                    }
                    .toMap()
            val secretText = params["s"]?.takeIf { SECRET.matches(it) } ?: return null
            val secret =
                try {
                    BASE64URL.decode(secretText)
                } catch (_: IllegalArgumentException) {
                    return null
                }
            if (secret.size != SECRET_BYTES) return null
            val address =
                try {
                    params["server"]?.let(::decode)?.trim()?.takeIf { it.isNotEmpty() }
                } catch (_: IllegalArgumentException) {
                    null
                } ?: return null
            val server = ServerUrl.normalize(if ("://" in address) address else "https://$address")
            if (!server.startsWith("https://") && !server.startsWith("http://")) return null
            return InviteLink(server, secret)
        }

        // a server's ':' and '/' stay readable: they are fine after the '#'
        private fun encode(value: String) =
            URLEncoder.encode(value, "UTF-8").replace("%3A", ":").replace("%2F", "/")

        private fun decode(value: String) = URLDecoder.decode(value, "UTF-8")
    }
}
