package com.fearmikey.garage.ui.util

/**
 * A one-paragraph plain-text version of Markdown [text] for places that can't render it, such as
 * the PDF report: links keep their label, emphasis/code/heading/list/quote markers are dropped,
 * and lines are joined with " · ". Longer results are cut at [maxLength] with an ellipsis.
 */
fun markdownToPlainText(text: String, maxLength: Int = Int.MAX_VALUE): String {
    val lines = text.replace("\r\n", "\n").lines()
        .map { line ->
            line.trim()
                .replace(Regex("""^(#{1,6}\s+|>\s?|[-*+]\s+\[[ xX]]\s+|[-*+]\s+|\d+[.)]\s+)"""), "")
                .replace(Regex("""!?\[([^\]]*)]\(([^)\s]*)[^)]*\)""")) { m -> m.groupValues[1].ifBlank { m.groupValues[2] } }
                .replace(Regex("""<(https?://[^>\s]+)>"""), "$1")
                .replace(Regex("""(\*\*|__|~~|`)"""), "")
                .replace(Regex("""(?<![\w*])[*_](?=\S)(.+?)(?<=\S)[*_](?![\w*])"""), "$1")
                .trim()
        }
        .filter { it.isNotEmpty() && !it.matches(Regex("""^([-*_=])\1{2,}$""")) }
    val joined = lines.joinToString(" · ")
    return if (joined.length <= maxLength) joined else joined.take(maxLength - 1).trimEnd() + "…"
}
