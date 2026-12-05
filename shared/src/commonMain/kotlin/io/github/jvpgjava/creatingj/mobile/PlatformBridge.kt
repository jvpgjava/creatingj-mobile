package io.github.jvpgjava.creatingj.mobile

interface SecureStorage {
    fun get(key: String): String?
    fun put(key: String, value: String)
    fun remove(key: String)
    fun clearAll()
}

class InMemorySecureStorage : SecureStorage {
    private val map = mutableMapOf<String, String>()
    override fun get(key: String): String? = map[key]
    override fun put(key: String, value: String) {
        map[key] = value
    }

    override fun remove(key: String) {
        map.remove(key)
    }

    override fun clearAll() {
        map.clear()
    }
}

expect fun platformName(): String

expect fun currentEpochMillis(): Long

expect fun sha256Base64Url(input: String): String

expect fun randomBase64Url(byteCount: Int): String
