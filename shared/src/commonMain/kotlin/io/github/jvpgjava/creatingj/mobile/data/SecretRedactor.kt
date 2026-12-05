package io.github.jvpgjava.creatingj.mobile.data

object SecretRedactor {
    private val patterns = listOf(
        Regex("""(?i)(Bearer\s+)[A-Za-z0-9._\-+/=]{8,}"""),
        Regex("""\bsk-[A-Za-z0-9_\-]{10,}\b"""),
        Regex("""\bgh[pou]_[A-Za-z0-9]{10,}\b"""),
        Regex("""(?i)((?:api_key|apikey|token|secret|password|stac_api_key|crj_api_key)\s*[=:]\s*)([^\s"',;&]+)"""),
    )

    fun redact(input: String): String {
        var result = input
        result = patterns[0].replace(result) { "${it.groupValues[1]}[REDACTED]" }
        result = patterns[1].replace(result, "[REDACTED]")
        result = patterns[2].replace(result, "[REDACTED]")
        result = patterns[3].replace(result) { "${it.groupValues[1]}[REDACTED]" }
        return result
    }

    fun containsSecret(input: String): Boolean = redact(input) != input
}
