package com.jarvis.assistant.agent

import com.jarvis.assistant.access.ScreenSnapshot
import com.jarvis.assistant.ai.AiProvider
import javax.inject.Inject
import javax.inject.Singleton
import org.json.JSONObject

/** Asks the model for the single next step toward a spoken goal. */
@Singleton
class UiPlanner @Inject constructor(
    private val ai: AiProvider,
) {
    suspend fun next(goal: String, screen: ScreenSnapshot, history: List<String>): UiDecision {
        val prompt = buildString {
            append("Goal: ").append(goal).append("\n\n")
            append(screen.render()).append('\n')
            if (history.isNotEmpty()) {
                append("Steps already taken:\n")
                history.takeLast(HISTORY_LIMIT).forEach { append("- ").append(it).append('\n') }
            }
            append("\nChoose the next step as JSON.")
        }
        val raw = ai.completeJson(SYSTEM, prompt)
        return parse(raw)
    }

    private fun parse(raw: String): UiDecision {
        val json = try {
            JSONObject(raw)
        } catch (_: Exception) {
            return UiDecision.Fail("I couldn't work out the next step.")
        }
        return when (json.optString("action").lowercase()) {
            "tap" -> UiDecision.Tap(
                id = json.optInt("id", -1),
                sensitive = json.optBoolean("sensitive", false),
                say = json.optString("say"),
            )
            "type" -> UiDecision.Type(
                id = json.optInt("id", -1),
                text = json.optString("text"),
                submit = json.optBoolean("submit", false),
            )
            "scroll" -> UiDecision.Scroll(json.optString("direction", "down").lowercase() != "up")
            "open_app" -> UiDecision.OpenApp(json.optString("app"))
            "back" -> UiDecision.Back
            "home" -> UiDecision.Home
            "wait" -> UiDecision.Wait
            "done" -> UiDecision.Done(json.optString("say", "Done."))
            else -> UiDecision.Fail(json.optString("say", "I couldn't finish that."))
        }
    }

    private companion object {
        const val HISTORY_LIMIT = 8
        const val SYSTEM =
            "You drive an Android phone for its owner by reading the accessibility tree and choosing ONE next " +
                "step. Reply with a single JSON object and nothing else.\n" +
                "Actions:\n" +
                "{\"action\":\"tap\",\"id\":N,\"sensitive\":false,\"say\":\"\"}\n" +
                "{\"action\":\"type\",\"id\":N,\"text\":\"...\",\"submit\":false}  (id must be an input)\n" +
                "{\"action\":\"scroll\",\"direction\":\"down\"|\"up\"}\n" +
                "{\"action\":\"open_app\",\"app\":\"Messenger\"}\n" +
                "{\"action\":\"back\"} {\"action\":\"home\"} {\"action\":\"wait\"}\n" +
                "{\"action\":\"done\",\"say\":\"short spoken result\"}\n" +
                "{\"action\":\"fail\",\"say\":\"short spoken reason\"}\n" +
                "Rules:\n" +
                "- Use only ids shown in the screen list. Entries are [id] kind \"label\".\n" +
                "- The first line of the screen is App: <package>. Messenger is com.facebook.orca. " +
                "Facebook is com.facebook.katana. If the goal names an app and App: is a different package, " +
                "the only allowed action is open_app for that app. Do not tap, type, or scroll on the wrong app.\n" +
                "- Overlay windows sit above the app (ads, popups). If any node is marked overlay, dismiss it " +
                "first: tap Close, Skip, X, Not now, or an unlabeled button on the overlay. Do not tap the " +
                "app underneath until the overlay is gone. If no close control is listed, use back.\n" +
                "- Inputs are tagged search or compose. Search is at the top (Search, Ask Meta AI or search). " +
                "The chat box is compose at the bottom, usually hint Message. Never type a person's name into " +
                "compose. Never type a chat into search.\n" +
                "- To find a person: if their name is already a tap row, tap that row. Otherwise tap search, " +
                "type the name with submit false, wait, then tap the result whose label is that name. " +
                "Do not open a random inbox thread.\n" +
                "- To write a chat: after that person's thread is open, tap the compose input, type with " +
                "submit false, then tap Send. Set sensitive true for Send, Post, Share, Delete, Pay, Confirm, " +
                "Call, and anything irreversible; put a short summary in say.\n" +
                "- Never type into a node marked as the user's own draft. Never type passwords, PINs, or codes.\n" +
                "- Do not tap phone, video, or call buttons unless the goal is a call.\n" +
                "- Do not press Home. Use back if you opened the wrong screen.\n" +
                "- Do not repeat a step that did not change the screen; try another way or fail.\n" +
                "- If the goal only asks what is on screen, return done at once with the answer in say.\n" +
                "- Return done as soon as the goal is visibly complete. Keep say under twenty words."
    }
}
