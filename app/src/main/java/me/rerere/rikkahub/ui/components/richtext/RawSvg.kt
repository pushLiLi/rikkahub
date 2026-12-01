package me.rerere.rikkahub.ui.components.richtext

// 围栏代码块的开头、行内反引号、<svg 开始/闭合标签、换行
private val Token = Regex(
    """^[ \t]{0,3}(`{3,}|~{3,})|(`+)|(<svg(?=[\s/>]))|(</svg\s*>)|(\r?\n)""",
    setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE),
)
private val SvgTag = Regex("""(<svg(?=[\s/>]))|(</svg\s*>)""", RegexOption.IGNORE_CASE)
private val FenceLineStart = Regex("""^ {0,3}(`+)""", RegexOption.MULTILINE)
private val SvgPrologue = Regex(
    """^(?:\s|<\?xml[\s\S]*?\?>|<!--[\s\S]*?-->|<!DOCTYPE[^>]*>)*<svg(?=[\s/>])""",
    RegexOption.IGNORE_CASE,
)

/**
 * 把正文里没有加代码块围栏的 `<svg>` 包成 ```svg 围栏。
 *
 * BetterText 解析 HTML 时会把 `<svg>` 整个丢弃（`MarkdownParserKt.SKIPPED_TAGS`，Compose 文本画不出 SVG），
 * 模型直接输出在正文里的 SVG 连源码都看不到。渲染前先把它们包成代码块，交给 [HighlightCodeBlock] 的 SVG 预览去画。
 *
 * - 已经在围栏代码块（``` / ~~~）或行内反引号里的 `<svg` 不动，所以可以重复调用
 * - 和 `</svg>` 同一行的前后文字保留成独立段落，SVG 内部的换行和缩进原样保留
 * - 生成中还没写完的 `<svg`（位于行首且带 xmlns/viewBox）只补开围栏，先按代码块显示，闭合后自动变成图形
 * - 正文里随口提到的 `<svg>` 标签（没有属性也没有子元素）不算图形；行首缩进超过 3 个空格的是缩进代码块，本来就能显示
 */
internal fun fenceRawSvg(content: String): String {
    if (!content.contains("<svg", ignoreCase = true)) return content

    val sb = StringBuilder(content.length + 32)
    // content 里已经写进 sb 的位置，处理掉一段 SVG 后直接跳到它后面
    var copiedUpTo = 0
    // 当前所在的围栏代码块：围栏字符和长度
    var fence: Pair<Char, Int>? = null
    // 行内代码开着的反引号个数，0 表示不在行内代码里
    var openTicks = 0

    for (match in Token.findAll(content)) {
        val start = match.range.first
        val end = match.range.last + 1
        val token = match.value
        if (start < copiedUpTo) continue

        val currentFence = fence
        if (currentFence != null) {
            val (fenceChar, fenceLength) = currentFence
            val isFenceStart = match.groups[1] != null
            if (isFenceStart && token[0] == fenceChar && token.length >= fenceLength &&
                isBlankToLineEnd(content, end)) {
                fence = null
            }
            continue
        }

        val isOpenSvg = match.groups[3] != null
        if (!isOpenSvg) {
            val isNewline = token[0] == '\n' || token[0] == '\r'
            val isBacktickRun = token[0] == '`'
            when {
                match.groups[1] != null -> fence = token[0] to token.length
                // 行内代码不能跨空行，遇到空行就当作已经闭合
                isNewline -> if (openTicks > 0 && isBlankToLineEnd(content, end)) openTicks = 0
                openTicks > 0 -> if (isBacktickRun && token.length == openTicks) openTicks = 0
                isBacktickRun -> openTicks = token.length
            }
            continue
        }

        // 走到这里是围栏和行内代码之外的 <svg 开始标签
        val lineStart = content.lastIndexOf('\n', start - 1) + 1
        val prefix = content.substring(lineStart, start)
        val inline = prefix.isNotBlank()
        if (!inline && indentWidth(prefix) > 3) continue
        val openTagEnd = content.indexOf('>', start)
        if (openTagEnd == -1) continue
        val openTag = content.substring(start, openTagEnd + 1)
        val close = findSvgClose(content, openTagEnd + 1)
        // 行首的缩进由下面统一加回围栏各行，不放进前面的文字里
        val textBefore = if (inline) start else lineStart
        if (close == null) {
            if (inline || !isSvgRootTag(openTag)) continue
            appendBefore(sb, content, copiedUpTo, textBefore)
            sb.append(prefix).append("```svg\n").append(content, start, content.length)
            return sb.toString()
        }

        val body = content.substring(openTagEnd + 1, close.first)
        if (!isSvgElement(openTag, body)) continue
        val span = content.substring(start, close.last + 1)

        appendBefore(sb, content, copiedUpTo, textBefore)
        // SVG 里有以反引号开头的行时加长围栏，免得代码块被提前截断
        val innerTicks = FenceLineStart.findAll(span).maxOfOrNull { it.groupValues[1].length } ?: 0
        val fenceMark = "`".repeat(maxOf(3, innerTicks + 1))
        val indent = if (inline) "" else prefix
        sb.append(indent).append(fenceMark).append("svg\n")
        sb.append(indent).append(span).append('\n')
        sb.append(indent).append(fenceMark)
        // 跳过 </svg> 后面同一行的空白和换行，后面的文字另起一段
        copiedUpTo = afterLineTrailing(content, close.last + 1)
        if (copiedUpTo < content.length) sb.append("\n\n")
    }

    if (copiedUpTo == 0) return content
    sb.append(content, copiedUpTo, content.length)
    return sb.toString()
}

/** 源码去掉 `<?xml ?>`、注释、DOCTYPE 和空白后以 `<svg` 开头 */
internal fun looksLikeSvg(code: String): Boolean = SvgPrologue.containsMatchIn(code)

/** `svg`、`svg+xml`、`image/svg+xml`、`svgxml` */
internal fun isSvgLanguage(language: String): Boolean {
    val name = language.lowercase().trim().substringAfterLast('/').substringBefore('+')
    return name == "svg" || name == "svgxml"
}

// 没闭合时只认行首带 xmlns/viewBox 的根标签
private fun isSvgRootTag(openTag: String): Boolean {
    val tag = openTag.lowercase()
    return "xmlns" in tag || "viewbox" in tag
}

// 正文里随口提到的 <svg> 标签没有属性也没有子元素，不算图形
private fun isSvgElement(openTag: String, body: String): Boolean {
    if (isSvgRootTag(openTag)) return true
    val tag = openTag.lowercase()
    return "width" in tag || "height" in tag || '\n' in openTag || '\n' in body || '<' in body
}

/** 从 from 开始找与开始标签配对的 `</svg>`（处理嵌套的 `<svg>`），返回闭合标签的范围 */
private fun findSvgClose(content: String, from: Int): IntRange? {
    var depth = 1
    for (match in SvgTag.findAll(content, from)) {
        if (match.groups[1] != null) {
            depth++
        } else {
            depth--
            if (depth == 0) return match.range
        }
    }
    return null
}

// [from, to) 是 SVG 前面的文字：有内容时去掉尾部空白后空一行接代码块，只有空白时原样保留
private fun appendBefore(sb: StringBuilder, content: String, from: Int, to: Int) {
    if (from >= to) return
    val before = content.substring(from, to)
    if (before.isBlank()) {
        sb.append(before)
    } else {
        sb.append(before.trimEnd()).append("\n\n")
    }
}

// 跳过同一行剩余的空格/制表符和后面的换行，停在下一行第一个字符（保留下一行的缩进）
private fun afterLineTrailing(content: String, from: Int): Int {
    var i = from
    while (i < content.length && (content[i] == ' ' || content[i] == '\t')) i++
    while (i < content.length && (content[i] == '\n' || content[i] == '\r')) i++
    return i
}

private fun isBlankToLineEnd(content: String, from: Int): Boolean {
    var i = from
    while (i < content.length && content[i] != '\n') {
        if (!content[i].isWhitespace()) return false
        i++
    }
    return true
}

// 制表符按 4 个空格算
private fun indentWidth(prefix: String): Int = prefix.length + 3 * prefix.count { it == '\t' }
