package io.github.tensaiapp.agent

/** Whether [text] holds the opening of a tool call in any of the formats llama.cpp parses (a guess on the marker, not a parse). */
fun hasToolCallMarker(text: String): Boolean =
    ToolCallMarkers.any { text.contains(it, ignoreCase = true) }

private val ToolCallMarkers = listOf("tool_call", "python_tag", "<function", "<invoke")

/**
 * [text] without the tool calls the model wrote in it as plain text (TEN-221), the prose around them kept. A final
 * answer makes no call (the forced one past the guards, or one the engine's parser did not read as a call): a model
 * that still writes one, in its own template's shape or another's (LFM3 writing Qwen3-Coder's `<tool_call>
 * <function=...>`), must not have the markup shown or replayed. Each call runs to its closing tag or, unclosed, to
 * the end of its stretch of prose; a closing or opening tag left alone is dropped too. The word "function" in prose
 * is not a tag.
 *
 * Code is left as written: a ``` block or a `span` showing a call is an answer about the format, not a call. A tag
 * outside backticks is taken for a call, a real mention of one included: the two cannot be told apart.
 */
fun withoutToolCallMarkup(text: String): String {
    if (!hasToolCallMarker(text)) return text
    val out = StringBuilder()
    var at = 0
    for (code in CodeSpans.findAll(text)) {
        out.append(withoutCalls(text.substring(at, code.range.first))).append(code.value)
        at = code.range.last + 1
    }
    out.append(withoutCalls(text.substring(at)))
    val stripped = out.toString()
    return if (stripped == text) text else stripped.trim()
}

/** [prose] (no code in it) without its calls, the blank lines and the gap a call leaves mid-line closed up. */
private fun withoutCalls(prose: String): String {
    val stripped = WrittenToolCalls.fold(prose) { acc, call -> acc.replace(call, "") }
    return if (stripped == prose) prose else stripped.replace(BlankLines, "\n\n").replace(InnerSpaces, " ")
}

/** A ``` block (unclosed: to the end) or an inline `span`. */
private val CodeSpans = Regex("""```.*?(?:```|\z)|`[^`\n]*`""", RegexOption.DOT_MATCHES_ALL)

private val WrittenToolCalls = listOf(
    // Hermes, Qwen (JSON inside) and Qwen3-Coder (XML-ish inside).
    Regex("""<tool_call>.*?(?:</tool_call>|\z)""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)),
    // LFM's own.
    Regex("""<\|tool_call_start\|>.*?(?:<\|tool_call_end\|>|\z)""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)),
    // Llama 3.x and Qwen3-Coder without the outer tag.
    Regex("""<function(?:=[^>]*)?>.*?(?:</function>|\z)""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)),
    Regex("""</?(?:tool_call|function|parameter)(?:=[^>]*)?>|<\|tool_call_(?:start|end)\|>""", RegexOption.IGNORE_CASE),
)

private val BlankLines = Regex("""\n\s*\n(?:\s*\n)+""")

private val InnerSpaces = Regex("""(?<=\S)[ \t]{2,}(?=\S)""")
