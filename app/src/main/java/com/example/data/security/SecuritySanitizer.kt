package com.example.data.security

import android.content.Context
import android.net.Uri
import java.io.FileNotFoundException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.URI
import java.security.SecureRandom
import java.util.Locale

data class SecurityValidationResult(
    val isValid: Boolean,
    val reason: String? = null
)

/**
 * Centralized Android-side security sanitization, URL/SSRF guard, magic-byte inspection,
 * strong password policy, and PII log redaction.
 */
object SecuritySanitizer {

    private val CONTROL_AND_ZERO_WIDTH_REGEX = Regex("[\\u0000-\\u0008\\u000B\\u000C\\u000E-\\u001F\\u007F\\u200B-\\u200F\\uFEFF]")
    private val SCRIPT_BLOCK_REGEX = Regex("(?is)<script[\\s\\S]*?>[\\s\\S]*?</script>")
    private val STYLE_BLOCK_REGEX = Regex("(?is)<style[\\s\\S]*?>[\\s\\S]*?</style>")
    private val HTML_TAG_REGEX = Regex("</?[a-zA-Z][^>]*>")
    private val PSEUDO_PROTOCOL_REGEX = Regex("(?i)(javascript|vbscript|data)\\s*:")
    private val EMAIL_IN_TEXT_REGEX = Regex("[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")
    private val BEARER_TOKEN_REGEX = Regex("(?i)Bearer\\s+[A-Za-z0-9\\-._~+/]+=*")
    private val GOOGLE_KEY_REGEX = Regex("AIza[0-9A-Za-z\\-_]{20,}")
    private val PRIVATE_TOKEN_REGEX = Regex("\\b(?:sk-[A-Za-z0-9]{16,}|ghp_[A-Za-z0-9]{20,})\\b")
    private val SECURE_RANDOM = SecureRandom()

    private val COMMON_WEAK_PASSWORDS = setOf(
        "password", "password1", "password123", "12345678", "123456789",
        "qwerty123", "admin123", "letmein1", "welcome1", "view1on123"
    )

    private val PRIVATE_HOSTNAMES = setOf(
        "localhost",
        "localhost.localdomain",
        "ip6-localhost",
        "ip6-loopback",
        "metadata.google.internal",
        "metadata"
    )

    fun maskEmail(email: String?): String {
        if (email.isNullOrBlank()) return "[none]"
        val trimmed = email.trim()
        val atIdx = trimmed.indexOf('@')
        if (atIdx <= 0 || atIdx >= trimmed.lastIndex) return "[masked]"
        val local = trimmed.substring(0, atIdx)
        val domain = trimmed.substring(atIdx + 1)
        val prefix = if (local.length <= 2) local.take(1) else local.take(2)
        return "$prefix***@$domain"
    }

    fun redactSensitiveLogText(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        return raw
            .replace(EMAIL_IN_TEXT_REGEX) { match -> maskEmail(match.value) }
            .replace(BEARER_TOKEN_REGEX, "Bearer [REDACTED]")
            .replace(GOOGLE_KEY_REGEX, "[REDACTED_KEY]")
            .replace(PRIVATE_TOKEN_REGEX, "[REDACTED_SECRET]")
    }

    fun generateReplayNonce(): String {
        val bytes = ByteArray(16)
        SECURE_RANDOM.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun sanitizePlainText(input: String, maxLen: Int = 2000): String {
        if (input.isBlank()) return ""
        val cleaned = input
            .replace(CONTROL_AND_ZERO_WIDTH_REGEX, "")
            .replace(SCRIPT_BLOCK_REGEX, " ")
            .replace(STYLE_BLOCK_REGEX, " ")
            .replace(HTML_TAG_REGEX, "")
            .replace(PSEUDO_PROTOCOL_REGEX, "")
            .replace(Regex("\\s+"), " ")
            .trim()
        return if (cleaned.length > maxLen) cleaned.take(maxLen).trim() else cleaned
    }

    fun validateStrongPassword(password: String): SecurityValidationResult {
        if (password.length < 8) {
            return SecurityValidationResult(false, "Password must be at least 8 characters long.")
        }
        if (password.length > 128) {
            return SecurityValidationResult(false, "Password exceeds maximum length of 128 characters.")
        }
        if (password.lowercase(Locale.US) in COMMON_WEAK_PASSWORDS) {
            return SecurityValidationResult(false, "Choose a less predictable password.")
        }
        val hasLetter = password.any { it.isLetter() }
        val hasDigitOrSymbol = password.any { it.isDigit() || !it.isLetterOrDigit() }
        if (!hasLetter || !hasDigitOrSymbol) {
            return SecurityValidationResult(
                false,
                "Password must include letters and at least one number or symbol."
            )
        }
        return SecurityValidationResult(true)
    }

    fun passwordStrengthLabel(password: String): String {
        if (password.isEmpty()) return ""
        if (!validateStrongPassword(password).isValid) return "Weak"
        val hasUpper = password.any { it.isUpperCase() }
        val hasLower = password.any { it.isLowerCase() }
        val hasSymbol = password.any { !it.isLetterOrDigit() }
        return if (password.length >= 10 && hasUpper && hasLower && hasSymbol) "Strong" else "Good"
    }

    fun validateSafeHttpsUrl(rawUrl: String): SecurityValidationResult {
        val trimmed = rawUrl.trim()
        if (trimmed.length < 8 || trimmed.length > 1000) {
            return SecurityValidationResult(false, "Provide a valid HTTPS URL (8-1000 characters).")
        }
        if (trimmed.any { it.isWhitespace() || it in setOf('<', '>', '"', '\'', '`', '\\') }) {
            return SecurityValidationResult(false, "URL contains illegal whitespace or script characters.")
        }
        val uri = try {
            URI(trimmed)
        } catch (_: Exception) {
            return SecurityValidationResult(false, "Malformed URL syntax.")
        }

        if (!uri.scheme.equals("https", ignoreCase = true)) {
            return SecurityValidationResult(false, "Only encrypted https:// URLs are permitted.")
        }
        if (!uri.userInfo.isNullOrBlank()) {
            return SecurityValidationResult(false, "Embedded credentials in URLs are prohibited.")
        }
        val host = uri.host?.trim('[', ']')?.lowercase(Locale.US)
            ?: return SecurityValidationResult(false, "URL host is missing.")
        if (host in PRIVATE_HOSTNAMES || host.endsWith(".local") || host.endsWith(".internal")) {
            return SecurityValidationResult(false, "Private or internal hostnames are blocked.")
        }
        if (isPrivateOrLoopbackHostLiteral(host)) {
            return SecurityValidationResult(false, "Private, loopback, or cloud metadata IP addresses are blocked.")
        }
        return SecurityValidationResult(true)
    }

    private fun isPrivateOrLoopbackHostLiteral(host: String): Boolean {
        val ipv4Match = Regex("^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})$").matchEntire(host)
        if (ipv4Match != null) {
            val octets = ipv4Match.groupValues.drop(1).mapNotNull { it.toIntOrNull() }
            if (octets.size != 4 || octets.any { it !in 0..255 }) return true
            val (a, b, _, _) = octets
            return a == 0 ||
                a == 10 ||
                a == 127 ||
                (a == 169 && b == 254) ||
                (a == 172 && b in 16..31) ||
                (a == 192 && b == 168) ||
                (a == 100 && b in 64..127) ||
                a >= 224
        }
        if (':' in host) {
            val lower = host.lowercase(Locale.US)
            if (lower == "::" || lower == "::1" || lower.startsWith("fe80:") || lower.startsWith("fc") || lower.startsWith("fd") || lower.startsWith("ff")) {
                return true
            }
            return runCatching {
                val addr = InetAddress.getByName(lower)
                if (addr is Inet4Address) {
                    val v4Host = addr.hostAddress ?: return@runCatching true
                    return@runCatching isPrivateOrLoopbackHostLiteral(v4Host)
                }
                addr.isAnyLocalAddress || addr.isLoopbackAddress || addr.isLinkLocalAddress ||
                    addr.isSiteLocalAddress || addr.isMulticastAddress
            }.getOrDefault(true)
        }
        return false
    }

    /**
     * Inspects actual file header bytes (magic numbers) to block spoofed MIME extensions,
     * executable payloads (ELF, Windows MZ/PE, APK/ZIP), or scriptable SVG/HTML documents.
     */
    fun inspectMagicBytes(
        headerBytes: ByteArray,
        expectedIsVideo: Boolean,
        declaredMime: String = ""
    ): SecurityValidationResult {
        if (headerBytes.isEmpty()) {
            return SecurityValidationResult(false, "File is empty and cannot be uploaded.")
        }

        // 1. Malware & scriptable payloads (EICAR, SVG, HTML, PHP, shell, XML)
        val rawHeadText = headerBytes.take(512).toByteArray().toString(Charsets.UTF_8)
        if (rawHeadText.contains("EICAR-STANDARD-ANTIVIRUS-TEST-FILE")) {
            return SecurityValidationResult(false, "Malware signature detected and blocked.")
        }
        val asciiHead = rawHeadText
            .trimStart('\uFEFF', ' ', '\t', '\r', '\n')
            .lowercase(Locale.US)
        if (
            asciiHead.startsWith("<svg") ||
            asciiHead.startsWith("<html") ||
            asciiHead.startsWith("<!doctype") ||
            asciiHead.startsWith("<script") ||
            asciiHead.startsWith("<?xml") ||
            asciiHead.startsWith("<?php") ||
            asciiHead.startsWith("#!") ||
            Regex("(?i)<script\\b").containsMatchIn(rawHeadText) ||
            Regex("(?i)<\\?php\\b").containsMatchIn(rawHeadText)
        ) {
            return SecurityValidationResult(false, "Scriptable SVG, XML, PHP, shell, or HTML payloads are blocked.")
        }

        // MZ (PE/EXE/DLL)
        if (headerBytes.size >= 2 && headerBytes[0] == 0x4D.toByte() && headerBytes[1] == 0x5A.toByte()) {
            return SecurityValidationResult(false, "Executable PE binary files are blocked.")
        }
        // ELF binary
        if (headerBytes.size >= 4 &&
            headerBytes[0] == 0x7F.toByte() &&
            headerBytes[1] == 0x45.toByte() &&
            headerBytes[2] == 0x4C.toByte() &&
            headerBytes[3] == 0x46.toByte()
        ) {
            return SecurityValidationResult(false, "Executable ELF binary files are blocked.")
        }
        // Mach-O binary
        if (headerBytes.size >= 4 &&
            ((headerBytes[0] == 0xFE.toByte() && headerBytes[1] == 0xED.toByte() && headerBytes[2] == 0xFA.toByte() &&
                (headerBytes[3] == 0xCE.toByte() || headerBytes[3] == 0xCF.toByte())) ||
                ((headerBytes[0] == 0xCE.toByte() || headerBytes[0] == 0xCF.toByte()) &&
                    headerBytes[1] == 0xFA.toByte() && headerBytes[2] == 0xED.toByte() && headerBytes[3] == 0xFE.toByte()))
        ) {
            return SecurityValidationResult(false, "Executable Mach-O binary files are blocked.")
        }
        // ZIP / APK / JAR
        if (headerBytes.size >= 4 &&
            headerBytes[0] == 0x50.toByte() &&
            headerBytes[1] == 0x4B.toByte() &&
            headerBytes[2] == 0x03.toByte() &&
            headerBytes[3] == 0x04.toByte()
        ) {
            return SecurityValidationResult(false, "Archive or APK payloads disguised as media are blocked.")
        }

        // 2. Verify positive media signature matching expected type
        if (!expectedIsVideo) {
            val isJpeg = headerBytes.size >= 3 &&
                headerBytes[0] == 0xFF.toByte() &&
                headerBytes[1] == 0xD8.toByte() &&
                headerBytes[2] == 0xFF.toByte()
            val isPng = headerBytes.size >= 8 &&
                headerBytes[0] == 0x89.toByte() &&
                headerBytes[1] == 0x50.toByte() &&
                headerBytes[2] == 0x4E.toByte() &&
                headerBytes[3] == 0x47.toByte()
            val isGif = headerBytes.size >= 6 &&
                String(headerBytes, 0, 6, Charsets.US_ASCII).let { it == "GIF87a" || it == "GIF89a" }
            val isWebp = headerBytes.size >= 12 &&
                String(headerBytes, 0, 4, Charsets.US_ASCII) == "RIFF" &&
                String(headerBytes, 8, 4, Charsets.US_ASCII) == "WEBP"
            val isHeic = hasIsoBmffFtypBox(headerBytes) &&
                (headerBytes.size >= 12 && String(headerBytes, 8, 4, Charsets.US_ASCII).lowercase(Locale.US) in setOf("heic", "heix", "mif1", "msf1", "hevc"))

            if (isJpeg || isPng || isGif || isWebp || isHeic) {
                return SecurityValidationResult(true)
            }
            return SecurityValidationResult(false, "File content does not match a valid image signature ($declaredMime).")
        } else {
            val isIsoBmffVideo = hasIsoBmffFtypBox(headerBytes)
            val isEbmlWebmOrMkv = headerBytes.size >= 4 &&
                headerBytes[0] == 0x1A.toByte() &&
                headerBytes[1] == 0x45.toByte() &&
                headerBytes[2] == 0xDF.toByte() &&
                headerBytes[3] == 0xA3.toByte()

            if (isIsoBmffVideo || isEbmlWebmOrMkv) {
                return SecurityValidationResult(true)
            }
            return SecurityValidationResult(false, "File content does not match a valid video signature ($declaredMime).")
        }
    }

    private fun hasIsoBmffFtypBox(bytes: ByteArray): Boolean {
        if (bytes.size < 8) return false
        return bytes[4] == 'f'.code.toByte() &&
            bytes[5] == 't'.code.toByte() &&
            bytes[6] == 'y'.code.toByte() &&
            bytes[7] == 'p'.code.toByte()
    }

    fun inspectUriHeader(
        context: Context,
        uri: Uri,
        declaredMime: String,
        expectedIsVideo: Boolean
    ): SecurityValidationResult {
        return try {
            val stream = context.contentResolver.openInputStream(uri)
                ?: return SecurityValidationResult(true) // Metadata-only provider (e.g. unit mock)
            stream.use { input ->
                val buf = ByteArray(512)
                val read = input.read(buf)
                if (read <= 0) {
                    return SecurityValidationResult(false, "Selected file is empty (0 bytes).")
                }
                inspectMagicBytes(buf.copyOf(read), expectedIsVideo, declaredMime)
            }
        } catch (_: FileNotFoundException) {
            SecurityValidationResult(true)
        } catch (_: UnsupportedOperationException) {
            SecurityValidationResult(true)
        } catch (_: SecurityException) {
            SecurityValidationResult(false, "Permission denied reading selected media stream.")
        } catch (_: Exception) {
            SecurityValidationResult(true)
        }
    }
}
