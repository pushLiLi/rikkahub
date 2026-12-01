package me.rerere.rikkahub.ui.components.richtext

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class RawSvgTest {
    private val icon = """<svg xmlns="http://www.w3.org/2000/svg" width="24" height="24"><circle cx="12" cy="12" r="10"/></svg>"""

    @Test
    fun `content without svg is returned as is`() {
        val text = "hello ```kotlin\nval a = 1\n```\n<div>not svg</div>"
        assertSame(text, fenceRawSvg(text))
    }

    @Test
    fun `bare svg on its own line is fenced`() {
        val text = "这是图标：\n\n$icon\n\n完毕"
        assertEquals("这是图标：\n\n```svg\n$icon\n```\n\n完毕", fenceRawSvg(text))
    }

    @Test
    fun `svg inline in a paragraph is split out`() {
        assertEquals("图标如下：\n\n```svg\n$icon\n```\n\n请查收", fenceRawSvg("图标如下：$icon 请查收"))
    }

    @Test
    fun `multi-line svg keeps inner indentation and blank lines`() {
        val svg = "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 10 10\">\n" +
            "  <g>\n" +
            "    <rect width=\"4\" height=\"4\"/>\n" +
            "  </g>\n" +
            "\n" +
            "  <text>x</text>\n" +
            "</svg>"
        assertEquals("```svg\n$svg\n```", fenceRawSvg(svg))
    }

    @Test
    fun `svg at line start keeps up to three spaces of indent`() {
        val text = "  $icon"
        assertEquals("  ```svg\n  $icon\n  ```", fenceRawSvg(text))
    }

    @Test
    fun `already fenced svg is untouched`() {
        val text = "```svg\n$icon\n```"
        assertEquals(text, fenceRawSvg(text))
    }

    @Test
    fun `svg inside tilde fence is untouched`() {
        val text = "~~~xml\n$icon\n~~~"
        assertEquals(text, fenceRawSvg(text))
    }

    @Test
    fun `svg inside unclosed fence is untouched`() {
        val text = "```\n$icon"
        assertEquals(text, fenceRawSvg(text))
    }

    @Test
    fun `svg inside inline code is untouched`() {
        val text = "标签 `<svg>` 是根元素"
        assertEquals(text, fenceRawSvg(text))
    }

    @Test
    fun `inline code does not leak across blank lines`() {
        val text = "有个 ` 反引号\n\n$icon"
        assertEquals("有个 ` 反引号\n\n```svg\n$icon\n```", fenceRawSvg(text))
    }

    @Test
    fun `indented code block is untouched`() {
        val text = "    $icon"
        assertEquals(text, fenceRawSvg(text))
    }

    @Test
    fun `stray svg tags in prose are untouched`() {
        val text = "每个 SVG 以 <svg> 开头，以 </svg> 结尾"
        assertEquals(text, fenceRawSvg(text))
    }

    @Test
    fun `unclosed svg while streaming gets an open fence`() {
        val text = "图标：\n<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 10 10\">\n  <circle"
        assertEquals(
            "图标：\n\n```svg\n<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 10 10\">\n  <circle",
            fenceRawSvg(text),
        )
    }

    @Test
    fun `unclosed svg without root attributes is untouched`() {
        val text = "图标：\n<svg>\n  <circle"
        assertEquals(text, fenceRawSvg(text))
    }

    @Test
    fun `unclosed inline svg is untouched`() {
        val text = "图标：<svg xmlns=\"http://www.w3.org/2000/svg\">"
        assertEquals(text, fenceRawSvg(text))
    }

    @Test
    fun `nested svg element is fenced once`() {
        val svg = "<svg xmlns=\"http://www.w3.org/2000/svg\">\n  <svg x=\"1\"><rect/></svg>\n</svg>"
        assertEquals("```svg\n$svg\n```", fenceRawSvg(svg))
    }

    @Test
    fun `matching is case insensitive`() {
        val svg = "<SVG XMLNS=\"http://www.w3.org/2000/svg\"><PATH/></SVG>"
        assertEquals("```svg\n$svg\n```", fenceRawSvg(svg))
    }

    @Test
    fun `icon without xmlns but with children is fenced`() {
        val svg = "<svg fill=\"currentColor\"><path d=\"M0 0h1v1z\"/></svg>"
        assertEquals("```svg\n$svg\n```", fenceRawSvg(svg))
    }

    @Test
    fun `multiple svgs keep the text between them`() {
        val a = "<svg xmlns=\"a\"><rect/></svg>"
        val b = "<svg xmlns=\"b\"><circle/></svg>"
        val text = "$a\n\n中间文字\n\n$b"
        assertEquals("```svg\n$a\n```\n\n中间文字\n\n```svg\n$b\n```", fenceRawSvg(text))
    }

    @Test
    fun `backticks at line start inside svg lengthen the fence`() {
        val svg = "<svg xmlns=\"a\">\n```\n<text>x</text>\n</svg>"
        assertEquals("````svg\n$svg\n````", fenceRawSvg(svg))
    }

    @Test
    fun `is idempotent`() {
        val text = "说明：$icon\n\n<svg xmlns=\"b\" viewBox=\"0 0 1 1\"><rect/></svg>"
        val once = fenceRawSvg(text)
        assertEquals(once, fenceRawSvg(once))
    }

    @Test
    fun `looksLikeSvg ignores prologues`() {
        assertTrue(looksLikeSvg(icon))
        assertTrue(looksLikeSvg("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n$icon"))
        assertTrue(looksLikeSvg("<!-- icon -->\n<!DOCTYPE svg PUBLIC \"-//W3C//DTD SVG 1.1//EN\" \"x\">\n$icon"))
        assertTrue(looksLikeSvg("\n  <SVG viewBox=\"0 0 1 1\"/>"))
        assertFalse(looksLikeSvg("<html><body><svg/></body></html>"))
        assertFalse(looksLikeSvg("val a = \"<svg>\""))
        assertFalse(looksLikeSvg(""))
    }

    @Test
    fun `isSvgLanguage accepts common aliases`() {
        assertTrue(isSvgLanguage("svg"))
        assertTrue(isSvgLanguage("SVG"))
        assertTrue(isSvgLanguage("svg+xml"))
        assertTrue(isSvgLanguage("image/svg+xml"))
        assertTrue(isSvgLanguage("svgxml"))
        assertFalse(isSvgLanguage("xml"))
        assertFalse(isSvgLanguage("html"))
        assertFalse(isSvgLanguage(""))
    }
}
