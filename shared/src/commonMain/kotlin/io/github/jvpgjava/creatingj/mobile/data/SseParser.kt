package io.github.jvpgjava.creatingj.mobile.data

data class SseFrame(
    val event: String = "message",
    val id: String? = null,
    val data: String,
)

object SseParser {
    fun parseLines(lines: Sequence<String>, onFrame: (SseFrame) -> Unit) {
        var eventName = "message"
        var eventId: String? = null
        val dataLines = mutableListOf<String>()

        fun flush() {
            if (dataLines.isNotEmpty()) {
                onFrame(
                    SseFrame(
                        event = eventName,
                        id = eventId,
                        data = dataLines.joinToString("\n"),
                    ),
                )
                dataLines.clear()
            }
            eventName = "message"
            eventId = null
        }

        for (rawLine in lines) {
            val line = rawLine.trimEnd('\r')
            if (line.isEmpty()) {
                flush()
                continue
            }
            if (line.startsWith(":")) continue
            when {
                line.startsWith("event:") -> eventName = line.removePrefix("event:").trim()
                line.startsWith("id:") -> eventId = line.removePrefix("id:").trim()
                line.startsWith("data:") -> {
                    val value = line.removePrefix("data:")
                    dataLines.add(if (value.startsWith(" ")) value.substring(1) else value)
                }
            }
        }
        flush()
    }
}
