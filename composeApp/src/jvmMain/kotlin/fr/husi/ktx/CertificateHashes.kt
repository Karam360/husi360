package fr.husi.ktx

import okio.Buffer
import okio.ByteString
import okio.ByteString.Companion.decodeBase64
import okio.ByteString.Companion.decodeHex
import okio.ByteString.Companion.toByteString
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate

/**
 * V2Ray `pinnedPeerCertificateChainSha256`: certificate hashes chained as
 * `sha256(previous || sha256(next))`, encoded in standard Base64.
 * Returns an empty string when [pem] contains no block.
 */
fun pemToV2RayCertChainHash(pem: String): String {
    val chainHash = decodePemBlocks(pem)
        .map(ByteString::sha256)
        .reduceOrNull { previous, next ->
            Buffer().write(previous).write(next).sha256()
        }
        ?: return ""
    return chainHash.base64()
}

/**
 * Hysteria `pinSHA256`: hex SHA-256 of the first certificate's DER.
 * Returns an empty string when [pem] contains no block.
 */
fun pemToHysteriaCertSha256Hex(pem: String): String {
    val certificate = decodePemBlocks(pem).firstOrNull() ?: return ""
    return certificate.sha256().hex()
}

/**
 * sing-box `certificate_public_key_sha256`: Base64 SHA-256 of the first certificate's
 * SubjectPublicKeyInfo DER. Returns an empty string when [pem] contains no block.
 */
fun pemToSingPublicKeySha256(pem: String): String {
    val certificateDer = decodePemBlocks(pem).firstOrNull() ?: return ""
    val certificate = CertificateFactory.getInstance("X.509")
        .generateCertificate(certificateDer.toByteArray().inputStream()) as X509Certificate
    return certificate.publicKey.encoded.toByteString().sha256().base64()
}

private const val SHA256_SIZE_BYTES = 32
private val PIN_SEPARATORS = Regex("[,~\\s]+")

/**
 * Converts Xray `pinnedPeerCertSha256` (share-link `pcs`, as 3x-ui exports it) to sing-box
 * `certificate_sha256`. Both hash the whole DER certificate; Xray writes hex (optionally with
 * colons) and sing-box wants Base64. Pins already in Base64 pass through. Unreadable pins are
 * dropped, and the result holds one pin per line.
 */
fun xrayPinnedCertSha256ToSing(pins: String): String {
    return pins.split(PIN_SEPARATORS)
        .mapNotNull { pin -> decodeSha256Pin(pin.replace(":", "")) }
        .joinToString("\n") { it.base64() }
}

/** The reverse of [xrayPinnedCertSha256ToSing], for exporting links Xray clients understand. */
fun singCertificateSha256ToXray(pins: String): String {
    return pins.lines()
        .mapNotNull { pin -> decodeSha256Pin(pin.trim()) }
        .joinToString(",") { it.hex() }
}

private fun decodeSha256Pin(pin: String): ByteString? {
    if (pin.isEmpty()) return null
    val isHex = pin.length == SHA256_SIZE_BYTES * 2 && pin.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }
    val decoded = if (isHex) pin.decodeHex() else pin.decodeBase64()
    return decoded?.takeIf { it.size == SHA256_SIZE_BYTES }
}
