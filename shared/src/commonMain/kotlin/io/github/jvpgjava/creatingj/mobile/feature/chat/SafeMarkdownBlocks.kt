package io.github.jvpgjava.creatingj.mobile.feature.chat

sealed interface ChatMarkdownBlock {
    data class Heading(val level: Int, val text: String) : ChatMarkdownBlock
    data class Paragraph(val text: String) : ChatMarkdownBlock
    data class BulletList(val items: List<String>) : ChatMarkdownBlock
    data class CodeBlock(val language: String, val code: String) : ChatMarkdownBlock
}

object SafeMarkdownParser {
    private val headingRegex = Regex("^(#{1,6})\\s+(.+)$")
    private val bulletRegex = Regex("^\\s*[-*+]\\s+(.+)$")
    private val unsafeLinkRegex = Regex("\\[([^\\]]+)]\\((javascript:|data:|vbscript:)[^)]*\\)", RegexOption.IGNORE_CASE)

    fun parse(markdown: String): List<ChatMarkdownBlock> {
        if (markdown.isEmpty()) return emptyList()
        val lines = markdown.replace("\r\n", "\n").split('\n')
        val blocks = mutableListOf<ChatMarkdownBlock>()
        val paragraphBuf = mutableListOf<String>()
        val bulletBuf = mutableListOf<String>()

        fun flushParagraph() {
            if (paragraphBuf.isNotEmpty()) {
                blocks.add(ChatMarkdownBlock.Paragraph(sanitizeInline(paragraphBuf.joinToString("\n"))))
                paragraphBuf.clear()
            }
        }

        fun flushBullets() {
            if (bulletBuf.isNotEmpty()) {
                blocks.add(ChatMarkdownBlock.BulletList(bulletBuf.toList()))
                bulletBuf.clear()
            }
        }

        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trimStart()
            if (trimmed.startsWith("```")) {
                flushParagraph()
                flushBullets()
                val lang = trimmed.removePrefix("```").trim().take(24)
                val codeLines = mutableListOf<String>()
                i++
                while (i < lines.size && !lines[i].trimStart().startsWith("```")) {
                    codeLines.add(lines[i])
                    i++
                }
                blocks.add(ChatMarkdownBlock.CodeBlock(language = lang, code = codeLines.joinToString("\n")))
                i++
                continue
            }
            if (line.isBlank()) {
                flushParagraph()
                flushBullets()
                i++
                continue
            }
            val heading = headingRegex.matchEntire(trimmed)
            if (heading != null) {
                flushParagraph()
                flushBullets()
                blocks.add(ChatMarkdownBlock.Heading(heading.groupValues[1].length, sanitizeInline(heading.groupValues[2])))
                i++
                continue
            }
            val bullet = bulletRegex.matchEntire(line)
            if (bullet != null) {
                flushParagraph()
                bulletBuf.add(sanitizeInline(bullet.groupValues[1]))
                i++
                continue
            }
            flushBullets()
            paragraphBuf.add(line)
            i++
        }
        flushParagraph()
        flushBullets()
        return blocks
    }

    private fun sanitizeInline(raw: String): String = raw
        .replace(unsafeLinkRegex, "$1")
        .replace(Regex("`([^`]+)`"), "$1")
        .replace(Regex("\\*\\*([^*]+)\\*\\*"), "$1")
}
