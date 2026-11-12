package io.github.tensaiapp.websearch

import java.text.Normalizer
import java.util.Locale

/**
 * Picks the passages of a page that answer a [focus] (TEN-183): a fact deep in a page is otherwise past the few
 * characters a small model's result can hold.
 *
 * The page's paragraphs (a long one split into sentences) are scored by how many of the focus's [terms] they hold, and
 * the best ones kept, then the head of the page in the room left, all in page order with `…` between what is not
 * adjacent. A focus with no term the page holds (missing, vague, all stopwords) keeps the head, as without one.
 */
internal object PageFocus {
    /** A paragraph past this is cut into sentences, so one long block does not take the whole budget. */
    private const val UnitChars = 400
    private const val Gap = "…"
    private val Paragraphs = Regex("\\n{2,}")
    private val Sentence = Regex("(?<=[.!?])\\s+(?=[\\p{Lu}\\p{N}\"“(])")
    private val Marks = Regex("\\p{Mn}+")
    private val DigitGroup = Regex("(?<=\\d)[,\\u00A0\\u202F](?=\\d{3}(?!\\d))")
    private val Word = Regex("[\\p{L}\\p{N}]+")

    /**
     * [body] (paragraphs separated by blank lines) held to [maxChars], the passages that match [focus] first. `null`
     * when nothing matches: the caller cuts the head as it would without a focus.
     */
    fun select(body: String, maxChars: Int, focus: String?): String? {
        val wanted = focus?.let(::terms).orEmpty()
        if (wanted.isEmpty()) return null
        val units = units(body)
        val scores = units.map { unit -> terms(unit.text).count { it in wanted } }
        if (scores.none { it > 0 }) return null

        val kept = sortedSetOf<Int>()
        fun size(with: Set<Int>): Int {
            val sorted = with.sorted()
            var chars = 0
            sorted.forEachIndexed { i, index ->
                if (i > 0) chars += 2 + if (index - sorted[i - 1] > 1) Gap.length + 2 else 0
                chars += units[index].text.length
            }
            return chars
        }
        fun tryAdd(index: Int): Boolean = index in kept || (size(kept + index) <= maxChars).also { if (it) kept += index }
        // Best first, the earlier on a tie; then the head up to the first passage that does not fit, for the context a
        // vague focus still needs (never stray headings from further down).
        units.indices.filter { scores[it] > 0 }.sortedWith(compareByDescending<Int> { scores[it] }.thenBy { it }).forEach { tryAdd(it) }
        for (index in units.indices) if (!tryAdd(index)) break
        if (kept.isEmpty()) return null

        return buildString {
            var previous: Int? = null
            for (index in kept) {
                previous?.let { append(if (index - it > 1) "\n\n$Gap\n\n" else if (units[index].paragraph == units[it].paragraph) " " else "\n\n") }
                append(units[index].text)
                previous = index
            }
        }
    }

    /**
     * The words of [text] that say what it is about: accents and case aside, numbers with their digit groups joined
     * ("1,006" is 1006), a plural `s` dropped, stopwords and lone letters left out.
     */
    fun terms(text: String): Set<String> {
        val flat = Normalizer.normalize(text, Normalizer.Form.NFD).replace(Marks, "").lowercase(Locale.ROOT)
            .replace(DigitGroup, "")
        return Word.findAll(flat).map { it.value }
            .filter { it !in Stopwords && (it.length > 1 || it[0].isDigit()) }
            .map { if (it.length > 3 && it.endsWith('s') && !it.endsWith("ss") && !it[0].isDigit()) it.dropLast(1) else it }
            .toSet()
    }

    private class Unit(val text: String, val paragraph: Int)

    private fun units(body: String): List<Unit> = body.split(Paragraphs).map { it.trim() }.filter { it.isNotEmpty() }
        .flatMapIndexed { paragraph, text ->
            if (text.length <= UnitChars) listOf(Unit(text, paragraph))
            else text.split(Sentence).map { Unit(it.trim(), paragraph) }
        }

    /** Words that say nothing of what a passage is about, English and French: a question's own words. */
    private val Stopwords = setOf(
        "a", "about", "after", "all", "an", "and", "any", "are", "as", "at", "be", "been", "before", "but", "by", "can",
        "could", "did", "do", "does", "for", "from", "give", "had", "has", "have", "how", "i", "if", "in", "into", "is",
        "it", "its", "look", "many", "me", "much", "my", "of", "on", "or", "please", "should", "so", "tell", "than",
        "that", "the", "their", "them", "then", "there", "these", "they", "this", "to", "up", "us", "was", "we", "were",
        "what", "when", "where", "which", "who", "whom", "why", "will", "with", "would", "you", "your",
        "au", "aux", "avec", "ce", "ces", "combien", "dans", "de", "des", "du", "elle", "en", "est", "et", "il", "la",
        "le", "les", "leur", "mais", "ou", "par", "pas", "pour", "quand", "que", "quel", "quelle", "qui", "quoi", "sa",
        "se", "ses", "son", "sur", "un", "une",
    )
}
