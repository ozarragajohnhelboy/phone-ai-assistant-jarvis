package com.jarvis.assistant.agent

import com.jarvis.assistant.access.AccessibilityHub
import com.jarvis.assistant.access.JarvisAccessibilityService
import com.jarvis.assistant.access.KeyguardGate
import com.jarvis.assistant.access.DismissLabels
import com.jarvis.assistant.access.FieldKind
import com.jarvis.assistant.access.ScreenSnapshot
import com.jarvis.assistant.apps.AppLauncher
import com.jarvis.assistant.apps.LaunchOutcome
import com.jarvis.assistant.core.AssistantState
import com.jarvis.assistant.core.JarvisStatus
import com.jarvis.assistant.voice.TtsSpeaker
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive

/**
 * Finishes a spoken goal inside other apps by reading the screen, asking the
 * planner for one step, and acting through the accessibility service.
 * Irreversible taps pause for a spoken yes. Passwords and PINs are never typed.
 */
@Singleton
class UiAgent @Inject constructor(
    private val hub: AccessibilityHub,
    private val planner: UiPlanner,
    private val apps: AppLauncher,
    private val keyguard: KeyguardGate,
    private val tts: TtsSpeaker,
    private val status: JarvisStatus,
    private val confirm: ConfirmGate,
) {
    private class Run {
        var steps = 0
        var lastTyped = ""
        var lastScreen: ScreenSnapshot? = null
        val history = ArrayList<String>()
        val repeats = HashMap<String, Int>()
    }

    suspend fun run(goal: String): TurnResult {
        if (hub.service == null) return say("Enable Jarvis in Accessibility settings first.")
        if (keyguard.isSecurelyLocked()) return say("Unlock the phone first.")
        status.setState(AssistantState.EXECUTING)
        status.log("Screen task started")
        tts.speakAndWait("On it.")
        return loop(goal, Run(), null)
    }

    private suspend fun loop(goal: String, run: Run, approved: UiDecision?): TurnResult {
        var forced = approved
        while (run.steps < MAX_STEPS) {
            currentCoroutineContext().ensureActive()
            val service = hub.service ?: return say("Accessibility was turned off, so I stopped.")

            val screen: ScreenSnapshot
            val decision: UiDecision
            val resumed = forced
            if (resumed != null) {
                forced = null
                screen = run.lastScreen ?: return say("I lost track of the screen.")
                decision = resumed
            } else {
                screen = readScreen(service) ?: return say("I can't read this screen.")
                run.lastScreen = screen
                val overlay = screen.nodes.firstOrNull {
                    it.overlay && DismissLabels.matches(it.label)
                }
                if (overlay != null) {
                    val ok = service.clickNode(overlay.index, overlay.label)
                    val note = "dismiss overlay \"${overlay.label}\" ${if (ok) "ok" else "failed"}"
                    status.log("Dismissed overlay ${overlay.label}")
                    run.history += note
                    run.steps++
                    if (isStuck(run, screen, note)) return finish("I couldn't close that popup.")
                    delay(SETTLE_MS)
                    continue
                }
                decision = try {
                    val guided = ChatGuide.next(goal, screen, run.history, run.lastTyped)
                    if (guided != null) {
                        status.log("Chat guide: ${guided.javaClass.simpleName}")
                        guided
                    } else {
                        planner.next(goal, screen, run.history)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    status.log("Planner failed: ${e.javaClass.simpleName}")
                    return say("I lost the connection while working.")
                }
            }

            when (decision) {
                is UiDecision.Done -> return finish(decision.say)
                is UiDecision.Fail -> return finish(decision.say)
                is UiDecision.Tap -> {
                    val node = screen.nodeAt(decision.id)
                    if (node != null && resumed == null &&
                        (decision.sensitive || SensitiveTaps.matches(node.label))
                    ) {
                        return askBeforeStep(goal, run, decision, decision.say, "tap ${node.label}")
                    }
                }
                is UiDecision.Type -> {
                    // The keyboard action key sends a chat message in many apps.
                    if (decision.submit && resumed == null) {
                        return askBeforeStep(goal, run, decision, "", "submit what I typed")
                    }
                }
                else -> Unit
            }

            val note = execute(decision, screen, service, run)
            status.log(
                "On ${screen.packageName}; step ${run.steps + 1}: " +
                    "${decision.javaClass.simpleName} ${if (note.ok) "ok" else "failed"}",
            )
            run.history += note.text
            run.steps++
            if (decision !is UiDecision.Wait && isStuck(run, screen, note.text)) {
                return finish("I'm stuck, so I stopped.")
            }
            delay(
                when (decision) {
                    is UiDecision.OpenApp -> OPEN_SETTLE_MS
                    is UiDecision.Type -> TYPE_SETTLE_MS
                    UiDecision.Wait -> WAIT_SETTLE_MS
                    else -> SETTLE_MS
                },
            )
        }
        return finish("That took too many steps, so I stopped.")
    }

    private suspend fun askBeforeStep(
        goal: String,
        run: Run,
        decision: UiDecision,
        say: String,
        what: String,
    ): TurnResult {
        val typed = if (run.lastTyped.isNotBlank()) " Text: ${run.lastTyped}." else ""
        val lead = say.ifBlank { "I'm about to $what." }
        val spoken = "$lead$typed Say yes to continue, or cancel."
        confirm.offer(
            PendingConfirm.Resume(spoken) {
                status.setState(AssistantState.EXECUTING)
                loop(goal, run, decision)
            },
        )
        status.log("Screen task waiting for confirm")
        tts.speakAndWait(spoken)
        return TurnResult.ContinueListening
    }

    private class Note(val ok: Boolean, val text: String)

    private suspend fun execute(
        decision: UiDecision,
        screen: ScreenSnapshot,
        service: JarvisAccessibilityService,
        run: Run,
    ): Note = when (decision) {
        is UiDecision.Tap -> {
            val node = screen.nodeAt(decision.id)
            if (node == null) Note(false, "tap failed: no element ${decision.id}")
            else tapNote(service.clickNode(node.index, node.label), node.index, node.label)
        }
        is UiDecision.Type -> typeInto(decision, screen, service, run)
        is UiDecision.Scroll -> {
            val ok = service.scrollScreen(decision.down)
            Note(ok, "scroll ${if (decision.down) "down" else "up"} ${if (ok) "ok" else "failed"}")
        }
        is UiDecision.OpenApp -> {
            val ok = apps.launch(decision.app) is LaunchOutcome.Opened
            if (ok) awaitForeground(service, decision.app, screen.packageName)
            Note(ok, "open ${decision.app} ${if (ok) "ok" else "failed"}")
        }
        UiDecision.Back -> Note(service.goBack(), "back")
        UiDecision.Home -> Note(service.goHome(), "home")
        UiDecision.Wait -> Note(true, "wait")
        is UiDecision.Done, is UiDecision.Fail -> Note(true, "end")
    }

    private suspend fun typeInto(
        decision: UiDecision.Type,
        screen: ScreenSnapshot,
        service: JarvisAccessibilityService,
        run: Run,
    ): Note {
        val node = screen.nodeAt(decision.id)
        if (node == null || !node.editable) {
            return Note(false, "type failed: element ${decision.id} is not an input; tap it first")
        }
        if (node.draft) {
            return Note(false, "type refused: that field holds the user's own draft; stop with fail")
        }
        if (node.kind == FieldKind.SEARCH && decision.text.trim().length > 48) {
            return Note(false, "type refused: chat text does not go in search")
        }
        val ok = service.typeIntoNode(node.index, node.label, decision.text, decision.submit)
        if (ok) run.lastTyped = decision.text
        return Note(ok, "type into [${node.index}] ${if (ok) "ok" else "failed"}")
    }

    private fun tapNote(ok: Boolean, index: Int, label: String): Note =
        Note(ok, "tap [$index] \"$label\" ${if (ok) "ok" else "failed"}")

    /** Waits until the launched app, not the previous one, is the active window. */
    private suspend fun awaitForeground(
        service: JarvisAccessibilityService,
        spokenApp: String,
        previous: String,
    ) {
        val expected = packageFor(spokenApp)
        repeat(FOREGROUND_ATTEMPTS) {
            val now = service.snapshotScreen()?.packageName.orEmpty()
            if (expected != null && now == expected) return
            if (expected == null && now.isNotEmpty() && now != previous) return
            delay(FOREGROUND_POLL_MS)
        }
    }

    private fun packageFor(spokenApp: String): String? {
        val q = spokenApp.lowercase()
        return when {
            "messenger" in q -> "com.facebook.orca"
            "facebook" in q || q.trim() == "fb" -> "com.facebook.katana"
            "youtube music" in q -> "com.google.android.apps.youtube.music"
            "youtube" in q -> "com.google.android.youtube"
            "chrome" in q -> "com.android.chrome"
            "instagram" in q -> "com.instagram.android"
            else -> null
        }
    }

    private suspend fun readScreen(service: JarvisAccessibilityService): ScreenSnapshot? {
        repeat(READ_ATTEMPTS) {
            service.snapshotScreen()?.takeIf { it.nodes.isNotEmpty() }?.let { return it }
            delay(READ_RETRY_MS)
        }
        return null
    }

    private fun isStuck(run: Run, screen: ScreenSnapshot, note: String): Boolean {
        val key = "${screen.render().hashCode()}|$note"
        val seen = (run.repeats[key] ?: 0) + 1
        run.repeats[key] = seen
        return seen >= MAX_REPEATS
    }

    private suspend fun finish(spoken: String): TurnResult {
        status.log("Screen task ended after planner decision")
        return say(spoken)
    }

    private suspend fun say(spoken: String): TurnResult {
        tts.speakAndWait(spoken)
        return TurnResult.ContinueListening
    }

    private companion object {
        const val MAX_STEPS = 22
        const val MAX_REPEATS = 3
        const val SETTLE_MS = 900L
        const val TYPE_SETTLE_MS = 1_400L
        const val WAIT_SETTLE_MS = 1_800L
        const val OPEN_SETTLE_MS = 1_200L
        const val FOREGROUND_ATTEMPTS = 15
        const val FOREGROUND_POLL_MS = 400L
        const val READ_ATTEMPTS = 3
        const val READ_RETRY_MS = 500L
    }
}
