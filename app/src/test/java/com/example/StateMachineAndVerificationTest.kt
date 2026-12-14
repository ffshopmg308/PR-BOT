package com.example

import com.example.data.repository.LogSanitizer
import com.example.domain.model.AccessibilityElementSnapshot
import com.example.domain.model.BotCommand
import com.example.domain.model.BotState
import com.example.domain.model.BoundingRect
import com.example.domain.model.ButtonShape
import com.example.domain.model.CounterMode
import com.example.domain.model.DetectionSource
import com.example.domain.model.ProfileFollowState
import com.example.domain.model.RecognitionMatch
import com.example.domain.model.ScreenSnapshot
import com.example.domain.model.TaskItem
import com.example.domain.model.VisualButtonCandidate
import com.example.domain.model.VisualColorTone
import com.example.engine.recognition.ProfileVerificationEngine
import com.example.engine.recognition.SnapshotStabilityGuard
import com.example.engine.statemachine.BotStateMachine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StateMachineAndVerificationTest {

    @Test
    fun `click sent never increments counter until visual confirmation`() {
        var nowMs = 1_000L
        val sm = BotStateMachine { nowMs }
        sm.configure(taskCap = 50, pauseDurationMinutes = 30, counterMode = CounterMode.SESSION, totalConfirmedAllTime = 0)
        sm.executeCommand(BotCommand.START)
        sm.selectTask(TaskItem("t1", "Instagram", "Abonnement", "@camerndlaz", "$0.002", 100))

        val afterClick = sm.markActionSent("Commencer")
        assertEquals(BotState.ACTION_EXECUTED, afterClick.state)
        assertEquals(0, afterClick.progress.confirmedTasks)

        val failed = sm.failVerificationWithoutCounting("État inchangé après clic")
        assertEquals(BotState.RECOVERY, failed.state)
        assertEquals(0, failed.progress.confirmedTasks)

        val confirmed = sm.confirmTaskCompleted("Retour liste + solde vérifié")
        assertEquals(BotState.TASK_COMPLETED, confirmed.state)
        assertEquals(1, confirmed.progress.confirmedTasks)
        assertEquals(1, confirmed.progress.totalConfirmedAllTime)
    }

    @Test
    fun `reaching 50 tasks activates 30 min pause and blocks early resume`() {
        var nowMs = 10_000L
        val sm = BotStateMachine { nowMs }
        sm.configure(taskCap = 50, pauseDurationMinutes = 30, counterMode = CounterMode.SESSION, totalConfirmedAllTime = 0)

        for (i in 1..50) {
            sm.selectTask(TaskItem("t_$i", "Instagram", "Abonnement", "@user_$i", "$0.002", 10))
            sm.confirmTaskCompleted("OK #$i")
        }

        val paused = sm.current()
        assertEquals(BotState.PAUSED, paused.state)
        assertEquals(50, paused.progress.confirmedTasks)
        assertEquals(1800L, paused.progress.pauseRemainingSeconds)

        // Attempt premature resume after 10 minutes -> must remain paused
        nowMs += 10 * 60_000L
        val stillPaused = sm.executeCommand(BotCommand.RESUME)
        assertEquals(BotState.PAUSED, stillPaused.state)

        // Advance past 30 minutes -> pause finishes
        nowMs += 21 * 60_000L
        val resumed = sm.checkTimeout()
        assertEquals(BotState.IDLE, resumed.state)
        assertEquals(0, resumed.progress.confirmedTasks)
    }

    @Test
    fun `session mode resets counter on STOP while preserving all-time total`() {
        val sm = BotStateMachine { 1_000L }
        sm.configure(taskCap = 50, pauseDurationMinutes = 30, counterMode = CounterMode.SESSION, totalConfirmedAllTime = 12)
        sm.selectTask(TaskItem("t1", "Instagram", "Abonnement", "@ciwas19", "$0.002", 20))
        sm.confirmTaskCompleted("OK")
        assertEquals(1, sm.current().progress.confirmedTasks)

        val stopped = sm.executeCommand(BotCommand.STOP)
        assertEquals(BotState.STOPPED, stopped.state)
        assertEquals(0, stopped.progress.confirmedTasks)
        assertEquals(13, stopped.progress.totalConfirmedAllTime)
    }

    @Test
    fun `interrupted session recovery prompt restores or resets counter`() {
        val sm = BotStateMachine { 1_000L }
        sm.configure(
            taskCap = 50,
            pauseDurationMinutes = 30,
            counterMode = CounterMode.SESSION,
            totalConfirmedAllTime = 40,
            persistedSessionCount = 18,
            wasInterrupted = true
        )
        assertTrue(sm.current().pendingRecoveryPrompt)
        val resumed = sm.applyInterruptedRecoveryChoice(resumePreviousCount = true)
        assertEquals(18, resumed.progress.confirmedTasks)
        assertFalse(resumed.pendingRecoveryPrompt)
    }

    @Test
    fun `timeout triggers recovery then safe stop after max retries`() {
        var nowMs = 0L
        val sm = BotStateMachine { nowMs }
        sm.executeCommand(BotCommand.START) // enters BROWSER_OPENING (timeout 15_000ms, maxRetries 1)

        nowMs += 16_000L
        val recovery = sm.checkTimeout()
        assertEquals(BotState.RECOVERY, recovery.state)

        // Simulate second timeout in BROWSER_OPENING (maxRetries = 1) -> safeExit NAVIGATION_ERROR
        sm.onRecognitionState(BotState.BROWSER_OPENING, "Réouverture navigateur lente", false)
        nowMs += 16_000L
        val safeExit = sm.checkTimeout()
        assertEquals(BotState.NAVIGATION_ERROR, safeExit.state)
    }

    @Test
    fun `profile verification detects duplicates unavailable profiles and ambiguous handles`() {
        val verifier = ProfileVerificationEngine()
        val match = RecognitionMatch(
            ruleName = "PROFILE_NOT_SUBSCRIBED",
            detectedState = BotState.ACTION_REQUIRES_CONFIRMATION,
            matchedText = "S’abonner",
            targetCandidate = VisualButtonCandidate("S’abonner", BoundingRect(0, 0, 200, 80), ButtonShape.PILL, VisualColorTone.BLUE_ACTION, true, true, source = DetectionSource.ACCESSIBILITY),
            profileFollowState = ProfileFollowState.NOT_SUBSCRIBED,
            detectedHandle = "@camerndlaz",
            confidence = 0.90f,
            evidence = emptyList(),
            decisionReason = "OK",
            requiresHumanConfirmation = true
        )

        val duplicate = verifier.verify(
            expectedHandle = "@camerndlaz",
            snapshot = ScreenSnapshot("com.instagram.android", "instagram.com", listOf(AccessibilityElementSnapshot("1", "camerndlaz", "", "TextView", "", false, true, true, BoundingRect(0, 0, 100, 40))), null),
            recognition = match,
            previouslyConfirmedHandles = setOf("@camerndlaz")
        )
        assertTrue(duplicate.isDuplicateInHistory)
        assertEquals(ProfileFollowState.ALREADY_SUBSCRIBED, duplicate.followState)

        val missing = verifier.verify(
            expectedHandle = "@missing",
            snapshot = ScreenSnapshot("com.instagram.android", "instagram.com", listOf(AccessibilityElementSnapshot("1", "Cette page n'est pas disponible", "", "TextView", "", false, true, true, BoundingRect(0, 0, 300, 80))), null),
            recognition = match,
            previouslyConfirmedHandles = emptySet()
        )
        assertTrue(missing.isProfileUnavailable)
        assertEquals(ProfileFollowState.UNAVAILABLE, missing.followState)
    }

    @Test
    fun `log sanitizer masks tokens and passwords`() {
        val raw = "token=abc123456 password: secret99 user=@camerndlaz"
        val clean = LogSanitizer.sanitize(raw)
        assertFalse(clean.contains("abc123456"))
        assertFalse(clean.contains("secret99"))
        assertTrue(clean.contains("@camerndlaz"))
    }

    @Test
    fun `stability guard requires two consecutive coherent frames and blocks double clicks`() {
        var nowMs = 10_000L
        val guard = SnapshotStabilityGuard(clockMs = { nowMs })
        val match = RecognitionMatch(
            ruleName = "TASK_AVAILABLE_CTA",
            detectedState = BotState.TASK_AVAILABLE,
            matchedText = "Commencer · $0.002",
            targetCandidate = VisualButtonCandidate("Commencer · $0.002", BoundingRect(40, 1980, 1040, 2120), ButtonShape.WIDE_PILL, VisualColorTone.ORANGE_PRIMARY, true, true, source = DetectionSource.VISUAL_FUSED),
            profileFollowState = ProfileFollowState.UNKNOWN,
            detectedHandle = "@camerndlaz",
            confidence = 0.92f,
            evidence = emptyList(),
            decisionReason = "OK",
            requiresHumanConfirmation = false
        )

        val first = guard.evaluate(match)
        assertFalse(first.isStable)
        assertEquals(1, first.consecutiveMatches)

        nowMs += 900L
        val second = guard.evaluate(match)
        assertTrue(second.isStable)
        assertEquals(2, second.consecutiveMatches)

        guard.recordClick(match)
        nowMs += 500L
        val afterClick = guard.evaluate(match)
        assertFalse(afterClick.isStable)
        assertTrue(afterClick.inClickCooldown)
    }

    @Test
    fun `stopped state machine ignores stale background recognition until user starts again`() {
        val sm = BotStateMachine { 1_000L }
        sm.executeCommand(BotCommand.START)
        sm.executeCommand(BotCommand.STOP)
        assertEquals(BotState.STOPPED, sm.current().state)

        val ignored = sm.onRecognitionState(BotState.TASK_AVAILABLE, "Écran navigateur résiduel", false)
        assertEquals(BotState.STOPPED, ignored.state)

        val restarted = sm.executeCommand(BotCommand.START)
        assertEquals(BotState.BROWSER_OPENING, restarted.state)
    }
}
