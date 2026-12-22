package io.github.tensaiapp.agent

import io.github.tensaiapp.data.chat.ChatSearchDao
import io.github.tensaiapp.data.memory.MemoryDao
import io.github.tensaiapp.ui.tools.ToolUiCatalog
import io.github.tensaiapp.websearch.HttpFetcher
import io.github.tensaiapp.websearch.PageReader
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * What each registered tool says about [Tool.runsAgain] and [Tool.hasEffect]. Every tool of the UI catalogue, which
 * holds every registered one, needs a row here: a new tool has to choose.
 */
class ToolRepeatPolicyTest {

    private inline fun <reified T> stub(): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, _ -> error("not called: ${method.name}") } as T

    private val phone = stub<PhoneActions>()
    private val contacts = stub<ContactsSource>()
    private val access = stub<NotificationAccess>()
    private val http = stub<HttpFetcher>()

    private val tools = listOf(
        DateTimeTool(), CalculateTool(), ConvertTool(), ConvertTimeTool(),
        DeviceInfoTool(stub()), SearchChatsTool(stub<ChatSearchDao>()), ClipboardTool(stub()), TorchTool(stub()),
        MemoryTool(stub<MemoryDao>()), AskUserTool(AskUserGate()),
        ReadNotificationsTool(access, NotificationBuffer()),
        ReplyNotificationTool(access), SetTimerTool(phone), SetAlarmTool(phone), CreateEventTool(phone),
        DraftSmsTool(phone, contacts), DraftEmailTool(phone, contacts), OpenAppTool(phone), OpenUrlTool(phone),
        MediaControlTool(phone), FindContactTool(contacts) { true }, ReadCalendarTool(stub(), { true }),
        LocationTool(stub(), { true }), ReadSmsTool(stub(), contacts, { true }), WebSearchTool { error("unused") },
        WebFetchTool(PageReader(http, httpsOnly = true)), WeatherTool(http), WikipediaTool(http, "test"),
    ).associateBy { it.name }

    private class Policy(val runsAgain: Boolean, val hasEffect: Boolean, val args: String = "{}")

    private val lookup = Policy(runsAgain = false, hasEffect = false)
    private val movingRead = Policy(runsAgain = true, hasEffect = false)
    private val action = Policy(runsAgain = false, hasEffect = true)

    private fun on(action: String, policy: Policy) = Policy(policy.runsAgain, policy.hasEffect, """{"action":"$action"}""")

    private val expected: Map<String, List<Policy>> = mapOf(
        "calculate" to listOf(lookup), "convert" to listOf(lookup), "convert_time" to listOf(lookup),
        "web_search" to listOf(lookup), "web_fetch" to listOf(lookup), "wikipedia" to listOf(lookup),
        "weather" to listOf(lookup), "search_chats" to listOf(lookup),
        "datetime" to listOf(movingRead), "device_info" to listOf(movingRead), "read_notifications" to listOf(movingRead),
        "read_sms" to listOf(movingRead), "read_calendar" to listOf(movingRead), "location" to listOf(movingRead),
        "find_contact" to listOf(movingRead), "ask_user" to listOf(lookup),
        "clipboard" to listOf(on("get", movingRead), on("set", action)),
        "memory" to listOf(on("list", movingRead), on("remember", action), on("forget", action)),
        "media_control" to listOf(
            on("next", Policy(true, true)), on("previous", Policy(true, true)), on("play_pause", Policy(true, true)),
            on("play", action), on("pause", action),
        ),
        "torch" to listOf(action), "set_timer" to listOf(action), "set_alarm" to listOf(action),
        "create_event" to listOf(action), "draft_sms" to listOf(action), "draft_email" to listOf(action),
        "open_app" to listOf(action), "open_url" to listOf(action), "reply_notification" to listOf(action),
    )

    @Test
    fun everyRegisteredToolHasChosen() {
        assertEquals(ToolUiCatalog.ids.sorted(), expected.keys.sorted())
        assertEquals(expected.keys.sorted(), tools.keys.sorted())
        for ((name, policies) in expected) {
            val tool = tools.getValue(name)
            for (policy in policies) {
                assertEquals("$name ${policy.args} runsAgain", policy.runsAgain, tool.runsAgain(policy.args))
                assertEquals("$name ${policy.args} hasEffect", policy.hasEffect, tool.hasEffect(policy.args))
            }
        }
    }
}
