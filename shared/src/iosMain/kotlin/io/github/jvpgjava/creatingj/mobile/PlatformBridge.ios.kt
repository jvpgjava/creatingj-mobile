package io.github.jvpgjava.creatingj.mobile

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.CoreCrypto.CC_SHA256
import platform.CoreCrypto.CC_SHA256_DIGEST_LENGTH
import platform.Foundation.NSDate
import platform.Foundation.NSUserDefaults
import platform.Foundation.timeIntervalSince1970
import platform.Security.SecRandomCopyBytes
import platform.Security.kSecRandomDefault

actual fun platformName(): String = "iOS"

actual fun currentEpochMillis(): Long = (NSDate().timeIntervalSince1970 * 1000.0).toLong()

@OptIn(ExperimentalForeignApi::class)
actual fun sha256Base64Url(input: String): String {
    val data = input.encodeToByteArray()
    val digest = UByteArray(CC_SHA256_DIGEST_LENGTH)
    data.usePinned { src ->
        digest.usePinned { dst ->
            CC_SHA256(src.addressOf(0), data.size.toUInt(), dst.addressOf(0))
        }
    }
    return encodeBase64Url(digest.asByteArray())
}

@OptIn(ExperimentalForeignApi::class)
actual fun randomBase64Url(byteCount: Int): String {
    val bytes = ByteArray(byteCount)
    bytes.usePinned { pinned ->
        SecRandomCopyBytes(kSecRandomDefault, byteCount.toULong(), pinned.addressOf(0))
    }
    return encodeBase64Url(bytes)
}

class IosSecureStorage : SecureStorage {
    private val defaults = NSUserDefaults.standardUserDefaults
    private val prefix = "io.github.jvpgjava.creatingj.secure."

    override fun get(key: String): String? = defaults.stringForKey(prefix + key)

    override fun put(key: String, value: String) {
        defaults.setObject(value, forKey = prefix + key)
    }

    override fun remove(key: String) {
        defaults.removeObjectForKey(prefix + key)
    }

    override fun clearAll() {
        val dict = defaults.dictionaryRepresentation()
        dict.keys.forEach { k ->
            val name = k?.toString() ?: return@forEach
            if (name.startsWith(prefix)) {
                defaults.removeObjectForKey(name)
            }
        }
    }
}

private fun encodeBase64Url(bytes: ByteArray): String {
    val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
    val out = StringBuilder((bytes.size * 4 + 2) / 3)
    var i = 0
    while (i < bytes.size) {
        val b0 = bytes[i].toInt() and 0xFF
        val b1 = if (i + 1 < bytes.size) bytes[i + 1].toInt() and 0xFF else 0
        val b2 = if (i + 2 < bytes.size) bytes[i + 2].toInt() and 0xFF else 0
        out.append(alphabet[(b0 ushr 2) and 0x3F])
        out.append(alphabet[((b0 and 0x03) shl 4) or ((b1 ushr 4) and 0x0F)])
        if (i + 1 < bytes.size) {
            out.append(alphabet[((b1 and 0x0F) shl 2) or ((b2 ushr 6) and 0x03)])
        }
        if (i + 2 < bytes.size) {
            out.append(alphabet[b2 and 0x3F])
        }
        i += 3
    }
    return out.toString()
}
