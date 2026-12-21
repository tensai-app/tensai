package io.github.tensaiapp.agent

import org.junit.Assert.assertEquals
import org.junit.Test

/** Unit tests for [withoutToolCallMarkup] (TEN-221): a call written as text in a final answer is not shown. */
class WithoutToolCallMarkupTest {

    /** The phone's case: LFM3 writing Qwen3-Coder's shape, its closing parameter and function tags missing. */
    @Test
    fun aForeignCallWithMissingClosingTagsLeavesNothing() {
        assertEquals("", withoutToolCallMarkup("<tool_call> <function=web_search> <parameter=query> Lyon current weather </tool_call>"))
    }

    @Test
    fun proseAroundAStrayCallIsKept() {
        val text = "I could not check the weather.\n\n<tool_call>\n{\"name\": \"weather\", \"arguments\": {\"city\": \"Lyon\"}}\n</tool_call>\n\nTry again later."
        assertEquals("I could not check the weather.\n\nTry again later.", withoutToolCallMarkup(text))
    }

    @Test
    fun anUnclosedCallAtTheEndIsStripped() {
        assertEquals("Let me look that up.", withoutToolCallMarkup("Let me look that up.\n<tool_call>\n{\"name\": \"web_search\", \"arguments\": {\"query\": \"Lyon"))
    }

    @Test
    fun lfmOwnMarkersAreStrippedClosedOrNot() {
        assertEquals("Checking.", withoutToolCallMarkup("Checking. <|tool_call_start|>[weather(city=\"Lyon\")]<|tool_call_end|>"))
        assertEquals("Checking.", withoutToolCallMarkup("Checking. <|tool_call_start|>[weather(city=\"Ly"))
    }

    @Test
    fun aBareFunctionTagIsStripped() {
        assertEquals("Sure.", withoutToolCallMarkup("Sure. <function=weather>{\"city\": \"Lyon\"}</function>"))
    }

    @Test
    fun proseMentioningAFunctionIsUntouched() {
        val text = "A function maps each input to one output.\n\n\nIn Kotlin, `fun` declares a function; tool_call is just a word here."
        assertEquals(text, withoutToolCallMarkup(text))
    }

    @Test
    fun proseBetweenTwoCallsIsKept() {
        assertEquals("A B C", withoutToolCallMarkup("A <tool_call>x</tool_call> B <tool_call>y</tool_call> C"))
    }

    @Test
    fun aLoneClosingTagIsDropped() {
        assertEquals("Done.", withoutToolCallMarkup("Done.</tool_call>"))
    }

    @Test
    fun aFencedExampleIsKeptVerbatim() {
        val text = "Hermes writes a call like this:\n\n```\n<tool_call>\n{\"name\": \"weather\", \"arguments\": {}}\n</tool_call>\n```\n\nThe JSON goes inside."
        assertEquals(text, withoutToolCallMarkup(text))
    }

    @Test
    fun anInlineFunctionMentionIsKept() {
        val text = "Llama uses `<function=name>`, then the JSON arguments."
        assertEquals(text, withoutToolCallMarkup(text))
    }

    @Test
    fun anAnswerOpeningWithAnInlineToolCallMentionIsKept() {
        val text = "`<tool_call>` is the tag Hermes wraps the JSON in, then it closes it."
        assertEquals(text, withoutToolCallMarkup(text))
    }

    /** Outside backticks a mention cannot be told from a call: it is stripped, to the end of its prose. */
    @Test
    fun aBareMentionOutsideBackticksIsTakenForACall() {
        assertEquals("Llama uses", withoutToolCallMarkup("Llama uses <function=name> tags."))
    }

    /** TEN-225: a tag with a space or an attribute is a tag all the same. */
    @Test
    fun aToolCallTagWithASpaceIsStripped() {
        assertEquals("Sure.", withoutToolCallMarkup("Sure. <tool_call >{\"name\": \"x\", \"arguments\": {}}</tool_call >"))
        assertEquals("Sure.", withoutToolCallMarkup("Sure. <tool_call id=\"1\">{\"name\": \"x\"}"))
    }

    @Test
    fun aFunctionTagWithAnAttributeIsStripped() {
        assertEquals("Sure.", withoutToolCallMarkup("Sure. <function name=\"weather\">{\"city\": \"Lyon\"}</function>", listOf("weather")))
        assertEquals("Sure.", withoutToolCallMarkup("Sure. <function name=\"weather\">{\"city\": \"Ly", listOf("weather")))
        // Not a tool of the turn: markup of some other kind.
        val other = "Sure. <function name=\"other\">x"
        assertEquals(other, withoutToolCallMarkup(other, listOf("weather")))
    }

    @Test
    fun anInvokeBlockIsStripped() {
        val call = "<function_calls>\n<invoke name=\"weather\">\n<parameter name=\"city\">Lyon</parameter>\n</invoke>\n</function_calls>"
        assertEquals("Checking.", withoutToolCallMarkup("Checking.\n$call"))
        assertEquals("Checking.", withoutToolCallMarkup("Checking.\n<invoke name=\"weather\">\n<parameter name=\"city\">Lyon</parameter>\n</invoke>", listOf("weather")))
        assertEquals("Checking.", withoutToolCallMarkup("Checking. <invoke name=\"weather\"><parameter name=\"city\">Ly", listOf("weather")))
    }

    @Test
    fun aMistralCallIsStripped() {
        assertEquals("Checking.", withoutToolCallMarkup("Checking. [TOOL_CALLS][{\"name\": \"weather\", \"arguments\": {\"city\": \"Lyon\"}}]"))
        assertEquals("Checking.", withoutToolCallMarkup("Checking. [TOOL_CALLS] [{\"name\": \"wea"))
    }

    @Test
    fun aLlamaPythonTagCallIsStripped() {
        assertEquals("Checking.", withoutToolCallMarkup("Checking. <|python_tag|>{\"name\": \"weather\", \"parameters\": {\"city\": \"Lyon\"}}<|eom_id|>"))
        assertEquals("Checking.", withoutToolCallMarkup("Checking. <|python_tag|>weather.call(city=\"Ly"))
    }

    /** LFM's `[name(args)]` without its markers is a call only for a tool the turn offers. */
    @Test
    fun aBareLfmCallOfARegisteredToolIsStripped() {
        val tools = listOf("weather", "send_sms")
        assertEquals("Checking.", withoutToolCallMarkup("Checking. [weather(city=\"Lyon\")]", tools))
        assertEquals("", withoutToolCallMarkup("[weather(city=\"Lyon\"), send_sms(to=\"1\", body=\"hi (x)\")]", tools))
        assertEquals("Checking.", withoutToolCallMarkup("Checking. [weather(city=\"Ly", tools, streaming = true))
    }

    @Test
    fun aBareBracketOfAnUnregisteredNameStays() {
        val text = "See [note(1)] and [weather] below."
        assertEquals(text, withoutToolCallMarkup(text, listOf("weather")))
        assertEquals(text, withoutToolCallMarkup(text))
    }

    @Test
    fun aBareCallInCodeStays() {
        val text = "The format is `[weather(city=\"Lyon\")]`, or:\n```\n[weather(city=\"Lyon\")]\n```"
        assertEquals(text, withoutToolCallMarkup(text, listOf("weather")))
    }

    @Test
    fun aTagWithAnAttributeInCodeStays() {
        val text = "Write `<function name=\"x\">` like so."
        assertEquals(text, withoutToolCallMarkup(text))
    }

    @Test
    fun functionsAndInvokersInProseAreNotTags() {
        val text = "Use <functions> or <invoker> as names."
        assertEquals(text, withoutToolCallMarkup(text))
    }

    /** An XML answer is not a call: `<invoke>` of a name that is no tool, `<parameter>` outside a block. */
    @Test
    fun xmlInAnAnswerStays() {
        val text = "Config:\n<invoke name=\"deploy\"><parameter name=\"env\">prod</parameter></invoke>\nand <parameter> alone."
        assertEquals(text, withoutToolCallMarkup(text, listOf("weather")))
        assertEquals(text, withoutToolCallMarkup(text))
    }

    @Test
    fun aBackticksInsideACallDoNotSplitIt() {
        assertEquals("Ok.", withoutToolCallMarkup("Ok. <tool_call>{\"name\": \"send_sms\", \"arguments\": {\"body\": \"run `ls` now\"}}</tool_call>"))
        assertEquals("Ok.", withoutToolCallMarkup("Ok. <|python_tag|>{\"body\": \"```\nls\n```\"}<|eom_id|>"))
        assertEquals("Ok.", withoutToolCallMarkup("Ok. [TOOL_CALLS][{\"arguments\": {\"body\": \"a `b` c\"}}]"))
        assertEquals("Ok.", withoutToolCallMarkup("Ok. [send_sms(body=\"run `ls` now\")]", listOf("send_sms")))
    }

    @Test
    fun aSpanBeforeACallStaysAndTheCallGoes() {
        assertEquals("Use `ls`. Done.", withoutToolCallMarkup("Use `ls`. <tool_call>x</tool_call> Done."))
    }

    @Test
    fun theMistralMarkerIsCaseSensitive() {
        val text = "The [tool_calls] field lists them."
        assertEquals(text, withoutToolCallMarkup(text))
    }

    @Test
    fun linksAndNumbersInBracketsStayWhateverTheTools() {
        val text = "See [web_search](https://x.org), [1] and [1](x), or [web_search] itself."
        assertEquals(text, withoutToolCallMarkup(text, listOf("web_search")))
    }

    @Test
    fun anUnclosedBareCallStaysInTheFinalTextAndGoesWhileStreaming() {
        val text = "Use [weather(city to ask."
        assertEquals(text, withoutToolCallMarkup(text, listOf("weather")))
        assertEquals("Use", withoutToolCallMarkup(text, listOf("weather"), streaming = true))
    }

    /** A `)]` inside a string argument ends a bare call early: the tail stays. */
    @Test
    fun aBareCallEndsAtTheFirstClosingBracket() {
        assertEquals("""x")] tail""", withoutToolCallMarkup("""[weather(q="a)] x")] tail""", listOf("weather")))
        assertEquals("then", withoutToolCallMarkup("[a(x=1)] then [b(y=2)]", listOf("a", "b")))
    }

    @Test
    fun anEotIdTerminatorIsDropped() {
        assertEquals("Hi.", withoutToolCallMarkup("Hi.<|eot_id|>"))
    }

    @Test
    fun onlyTheGapOfACallIsNormalised() {
        assertEquals("a  b\n\n\n\nc d", withoutToolCallMarkup("a  b\n\n\n\nc  <tool_call>x</tool_call>  d"))
    }

    /** While streaming, a start of a call that is not complete yet is not shown. */
    @Test
    fun aPartialOpenerIsCutWhileStreaming() {
        val tools = listOf("weather")
        for (tail in listOf(
            "<", "<to", "<tool_call", "<tool_call id=\"1", "<function=web_sea", "<function", "<function name=\"we", "<invoke name=\"we",
            "<|python_tag", "<|tool_call_st", "<function_calls", "[", "[TOOL_C", "[TOOL_CALLS", "[weat", "[weather", "[ weat",
        )) {
            assertEquals("tail $tail", "Sure.", withoutToolCallMarkup("Sure. $tail", tools, streaming = true))
        }
    }

    @Test
    fun aPartialOpenerIsShownOnceItIsProse() {
        val tools = listOf("weather")
        for (text in listOf("a < b", "Use <functions", "See [note", "A [TOOL] x", "<b>bold</b>", "Done [1]")) {
            assertEquals(text, withoutToolCallMarkup(text, tools, streaming = true))
        }
        assertEquals("Write `<tool_c", withoutToolCallMarkup("Write `<tool_c", tools, streaming = true))
        assertEquals("```\n[TOOL_C", withoutToolCallMarkup("```\n[TOOL_C", tools, streaming = true))
    }

    @Test
    fun aPartialOpenerIsKeptInTheFinalText() {
        assertEquals("Sure. <tool_c", withoutToolCallMarkup("Sure. <tool_c", listOf("weather")))
    }
}
