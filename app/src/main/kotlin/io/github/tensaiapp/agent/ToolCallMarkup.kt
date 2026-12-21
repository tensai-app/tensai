package io.github.tensaiapp.agent

/** Whether [text] holds the opening of a tool call in any of the formats llama.cpp parses (a guess on the marker, not a parse). */
fun hasToolCallMarker(text: String): Boolean =
    ToolCallMarkers.any { text.contains(it, ignoreCase = true) }

private val ToolCallMarkers = listOf("tool_call", "python_tag", "<function", "<invoke", "<|eom_id|>", "<|eot_id|>")

/**
 * [text] without the tool calls the model wrote in it as plain text (TEN-221), the prose around them kept. A final
 * answer makes no call (the forced one past the guards, or one the engine's parser did not read as a call): a model
 * that still writes one, in its own template's shape or another's (LFM3 writing Qwen3-Coder's `<tool_call>
 * <function=...>`), must not have the markup shown or replayed. The shapes are Hermes and Qwen `<tool_call>`, LFM's
 * own markers, Llama's `<function=...>` and `<|python_tag|>`, Mistral's `[TOOL_CALLS]`, each tag with or without
 * attributes (TEN-225), and `<function_calls>` blocks. Each call runs to its closing tag or, unclosed, to the end of
 * the text; a closing or opening tag left alone is dropped too. The word "function" in prose is not a tag.
 *
 * Shapes that prose or XML can hold too are a call only for a tool of the turn ([toolNames]): LFM's `[name(args)]`
 * without its markers, `<invoke name="...">` and `<function name="...">`. A bare call ends at the first `)` followed
 * by `]`, so a `)]` inside a string argument ends it early. Unclosed, it is a call only while [streaming].
 *
 * Code is left as written: a ``` block or a `span` that starts outside a call is an answer about the format, not a
 * call. The extent of a call is read first, on the whole text, so a backtick inside its arguments does not split it.
 * A tag outside backticks is taken for a call, a real mention of one included: the two cannot be told apart.
 *
 * With [streaming] (a reply being written) the text a call is cut at its start, and so is a trailing fragment that
 * may be the start of one (`<tool_c`, `[TOOL_`, `[weat` for a tool `weather`), so the markup does not flash before
 * it is complete. That fragment comes back with the next chunk when it was prose.
 */
fun withoutToolCallMarkup(text: String, toolNames: Collection<String> = emptyList(), streaming: Boolean = false): String {
    val names = toolNames.toSet()
    var result = text
    if (hasToolCallMarker(text) || (names.isNotEmpty() && '[' in text)) {
        val stripped = withoutCalls(text, callPatterns(names, streaming))
        if (stripped != null) result = stripped
    }
    return if (streaming) withoutPartialOpener(result, names) else result
}

/** [text] without its calls, `null` when it has none. The gap a call leaves is closed, only there. */
private fun withoutCalls(text: String, calls: List<Regex>): String? {
    val out = StringBuilder()
    var at = 0
    var removed = false
    // The next match of each pattern and of a code span, kept until [at] passes its start: found once, not per call.
    val nextCall = arrayOfNulls<MatchResult>(calls.size)
    val noMoreCall = BooleanArray(calls.size)
    var nextCode: MatchResult? = null
    var noMoreCode = false
    while (true) {
        var call: MatchResult? = null
        for (i in calls.indices) {
            if (noMoreCall[i]) continue
            if (nextCall[i].let { it == null || it.range.first < at }) {
                nextCall[i] = calls[i].find(text, at)
                if (nextCall[i] == null) noMoreCall[i] = true
            }
            val found = nextCall[i] ?: continue
            if (call == null || found.range.first < call.range.first) call = found
        }
        if (call == null) break
        if (!noMoreCode && nextCode.let { it == null || it.range.first < at }) {
            nextCode = CodeSpans.find(text, at)
            if (nextCode == null) noMoreCode = true
        }
        val code = nextCode
        if (code != null && code.range.first < call.range.first) {
            out.append(text, at, code.range.last + 1)
            at = code.range.last + 1
            continue
        }
        removed = true
        out.append(text, at, call.range.first)
        // The whitespace on both sides of the call becomes one gap: a space, a line break or a blank line.
        var end = out.length
        while (end > 0 && out[end - 1].isWhitespace()) end--
        val before = out.substring(end)
        out.setLength(end)
        var next = call.range.last + 1
        while (next < text.length && text[next].isWhitespace()) next++
        val gap = before + text.substring(call.range.last + 1, next)
        out.append(
            when {
                gap.count { it == '\n' } >= 2 -> "\n\n"
                '\n' in gap -> "\n"
                gap.isEmpty() -> ""
                else -> " "
            },
        )
        at = next
    }
    if (!removed) return null
    out.append(text, at, text.length)
    return out.toString().trim()
}

/** [text] without a trailing fragment that may be the start of a call being written, outside code. */
private fun withoutPartialOpener(text: String, names: Set<String>): String {
    for (open in charArrayOf('<', '[')) {
        val at = text.lastIndexOf(open)
        if (at >= 0 && isPartialOpener(text.substring(at), names) && !inCode(text, at)) return text.substring(0, at).trimEnd()
    }
    return text
}

private fun isPartialOpener(tail: String, names: Set<String>): Boolean {
    if (tail[0] == '[') {
        val name = tail.substring(1).trimStart()
        return "[TOOL_CALLS]".startsWith(tail) || names.any { it.startsWith(name) }
    }
    val lower = tail.lowercase()
    if (OpeningTokens.any { it.startsWith(lower) }) return true
    return '>' !in lower && OpeningTags.any {
        lower.startsWith("<$it") && (lower.length == it.length + 1 || lower[it.length + 1] in " \t\n=")
    }
}

/** Whether the character at [at] is inside a ``` block or an inline span (still open on its line included). */
private fun inCode(text: String, at: Int): Boolean {
    if (CodeSpans.findAll(text).any { at in it.range }) return true
    val lineStart = text.lastIndexOf('\n', at) + 1
    return text.substring(lineStart, at).count { it == '`' } % 2 == 1
}

private val OpeningTokens = listOf("<tool_call", "<function", "<function_calls", "<invoke", "<|tool_call_start|>", "<|python_tag|>")

private val OpeningTags = listOf("tool_call", "function", "function_calls", "invoke")

/** A ``` block (unclosed: to the end) or an inline `span`. */
private val CodeSpans = Regex("""```.*?(?:```|\z)|`[^`\n]*`""", RegexOption.DOT_MATCHES_ALL)

private val Written = setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)

/** The shapes that are a call whoever offered what. */
private val WrittenToolCalls = listOf(
    // Hermes, Qwen (JSON inside) and Qwen3-Coder (XML-ish inside).
    Regex("""<tool_call(?:\s[^>]*)?>.*?(?:</tool_call\s*>|\z)""", Written),
    // LFM's own.
    Regex("""<\|tool_call_start\|>.*?(?:<\|tool_call_end\|>|\z)""", Written),
    // Llama 3.x and Qwen3-Coder without the outer tag.
    Regex("""<function(?:=[^>]*)?>.*?(?:</function\s*>|\z)""", Written),
    Regex("""<function_calls\s*>.*?(?:</function_calls\s*>|\z)""", Written),
    // Llama 3.1's built-in tools and Mistral's list, both running to the end of the reply.
    Regex("""<\|python_tag\|>.*?(?:<\|e(?:om|ot)_id\|>|\z)""", Written),
    Regex("""\[TOOL_CALLS].*\z""", RegexOption.DOT_MATCHES_ALL),
    Regex("""</?tool_call(?:\s[^>]*)?>|</function\s*>|<\|(?:tool_call_(?:start|end)|python_tag|e(?:om|ot)_id)\|>""", RegexOption.IGNORE_CASE),
)

/** A few sets of names at most are in use (one per conversation's tools): the least recently used is dropped past [PatternCacheSize]. */
private val CallPatterns = java.util.Collections.synchronizedMap(
    object : LinkedHashMap<Pair<Set<String>, Boolean>, List<Regex>>(PatternCacheSize, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Pair<Set<String>, Boolean>, List<Regex>>) = size > PatternCacheSize
    },
)

private const val PatternCacheSize = 16

/** [WrittenToolCalls] and, with [names], the shapes that need a tool of the turn. Compiled once per set of names. */
private fun callPatterns(names: Set<String>, streaming: Boolean): List<Regex> =
    if (names.isEmpty()) WrittenToolCalls else CallPatterns.getOrPut(names to streaming) {
        val any = names.joinToString("|") { Regex.escape(it) }
        val named = """\s+name\s*=\s*["']?(?:$any)["']?(?=[\s>/])[^>]*>"""
        WrittenToolCalls + listOf(
            Regex("""<function$named.*?(?:</function\s*>|\z)""", Written),
            Regex("""<invoke$named.*?(?:</invoke\s*>|\z)""", Written),
            Regex("""\[\s*(?:$any)\(.*?(?:\)\s*]${if (streaming) "|\\z" else ""})""", RegexOption.DOT_MATCHES_ALL),
        )
    }
