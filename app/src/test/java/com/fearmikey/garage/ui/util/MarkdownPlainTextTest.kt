package com.fearmikey.garage.ui.util

import org.junit.Assert.assertEquals
import org.junit.Test

class MarkdownPlainTextTest {

    @Test
    fun `strips markdown syntax and joins lines`() {
        val md = "## Parts\n- **Oil:** 5W-30 _synthetic_\n- [Wix 51348](https://example.com/x)\n\n1. `Drain` warm\n> Replace washer\n---"
        assertEquals("Parts · Oil: 5W-30 synthetic · Wix 51348 · Drain warm · Replace washer", markdownToPlainText(md))
    }

    @Test
    fun `keeps plain text and snake_case words`() {
        assertEquals("Used oil_filter_v2 from shop", markdownToPlainText("Used oil_filter_v2 from shop"))
        assertEquals("", markdownToPlainText("  \n\n"))
    }

    @Test
    fun `cuts long text with an ellipsis`() {
        assertEquals("abcd…", markdownToPlainText("abcdefghij", maxLength = 5))
    }
}
