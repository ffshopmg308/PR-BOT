package com.example

import com.example.domain.model.AccessibilityElementSnapshot
import com.example.domain.model.BotState
import com.example.domain.model.BoundingRect
import com.example.domain.model.ButtonShape
import com.example.domain.model.DetectionSource
import com.example.domain.model.OcrBlock
import com.example.domain.model.OcrResult
import com.example.domain.model.OperatingMode
import com.example.domain.model.ProfileFollowState
import com.example.domain.model.ScreenSnapshot
import com.example.domain.model.VisualButtonCandidate
import com.example.domain.model.VisualColorTone
import com.example.engine.recognition.HybridRecognitionEngine
import com.example.engine.recognition.TextNormalizer
import com.example.engine.recognition.VisualButtonAnalyzer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TextRecognitionAndRulesTest {

    private val engine = HybridRecognitionEngine()

    @Test
    fun `normalizes accents apostrophes spaces and truncation`() {
        assertEquals("s'abonner", TextNormalizer.normalize("  S’ABONNER  "))
        assertEquals("abonne", TextNormalizer.normalize("Abonné ⌄"))
        assertEquals("tache suivante", TextNormalizer.normalize("Tâche suivante →"))
        assertTrue(TextNormalizer.matchesExpression(TextNormalizer.normalize("S'abonn..."), "S'abonner"))
    }

    @Test
    fun `never confuses follow vs following or suivre vs suivi or s abonner vs abonne`() {
        assertTrue(TextNormalizer.matchesExpression("follow", "follow"))
        assertFalse(TextNormalizer.matchesExpression("following", "follow"))
        assertFalse(TextNormalizer.matchesExpression("followed", "follow"))

        assertTrue(TextNormalizer.matchesExpression("suivre", "suivre"))
        assertFalse(TextNormalizer.matchesExpression("suivi", "suivre"))
        assertFalse(TextNormalizer.matchesExpression("suivie", "suivre"))

        assertTrue(TextNormalizer.matchesExpression("s'abonner", "s'abonner"))
        assertFalse(TextNormalizer.matchesExpression("abonne", "s'abonner"))
        assertFalse(TextNormalizer.matchesExpression("abonnee", "s'abonner"))
    }

    @Test
    fun `detects button even when size and color vary across screens`() {
        val compactOrange = ScreenSnapshot(
            packageName = "com.android.chrome",
            domainOrUrl = "http://127.0.0.1:8765/tasks",
            accessibilityElements = listOf(
                AccessibilityElementSnapshot("1", "Ouvrez le profil et suivez-le", "", "TextView", "", false, true, true, BoundingRect(40, 900, 700, 980)),
                AccessibilityElementSnapshot("2", "Confirmez votre abonnement", "", "TextView", "", false, true, true, BoundingRect(40, 1100, 700, 1180))
            ),
            ocrResult = OcrResult("Ouvrez le profil et suivez-le Confirmez votre abonnement Start task", emptyList(), 0.90f, 18L),
            visualCandidates = listOf(
                VisualButtonCandidate("Start task", BoundingRect(80, 1400, 420, 1490), ButtonShape.ROUNDED_RECT, VisualColorTone.BLUE_ACTION, isEnabled = true, isClickable = true, source = DetectionSource.OCR)
            )
        )
        val match = engine.analyze(compactOrange, BotState.TASK_DETAILS, OperatingMode.AUTHORIZED_AUTO)
        assertEquals(BotState.TASK_AVAILABLE, match.detectedState)
        assertTrue(match.confidence >= 0.72f)
    }

    @Test
    fun `detects OCR-only element absent from accessibility tree`() {
        val snapshot = ScreenSnapshot(
            packageName = "com.brave.browser",
            domainOrUrl = "pr.social/tasks",
            accessibilityElements = emptyList(),
            ocrResult = OcrResult(
                fullText = "Toutes les places sont prises\nQuelqu'un vient de prendre la dernière place.\nTâche suivante",
                blocks = listOf(
                    OcrBlock("Toutes les places sont prises", 0.93f, BoundingRect(60, 1750, 950, 1830)),
                    OcrBlock("Tâche suivante", 0.95f, BoundingRect(60, 1980, 1000, 2100))
                ),
                averageConfidence = 0.94f,
                durationMs = 24L
            )
        )
        val match = engine.analyze(snapshot, BotState.TASK_AVAILABLE, OperatingMode.ASSISTED_CONFIRMATION)
        assertEquals(BotState.TASK_UNAVAILABLE, match.detectedState)
    }

    @Test
    fun `ignores S abonner buttons inside Comptes a decouvrir suggestion carousel`() {
        val analyzer = VisualButtonAnalyzer()
        val nodes = listOf(
            AccessibilityElementSnapshot("1", "camerndlaz", "", "TextView", "", false, true, true, BoundingRect(100, 100, 400, 160)),
            AccessibilityElementSnapshot("2", "Abonné ⌄", "", "Button", "", true, true, true, BoundingRect(40, 860, 480, 950)),
            AccessibilityElementSnapshot("3", "Envoyer un message", "", "Button", "", true, true, true, BoundingRect(500, 860, 920, 950)),
            AccessibilityElementSnapshot("4", "Comptes à découvrir", "", "TextView", "", false, true, true, BoundingRect(40, 1020, 460, 1080)),
            AccessibilityElementSnapshot("5", "S’abonner", "", "Button", "", true, true, true, BoundingRect(80, 1500, 400, 1590), ancestorTexts = listOf("Comptes à découvrir"))
        )
        val candidates = analyzer.buildCandidates(
            accessibilityElements = nodes,
            ocrBlocks = emptyList(),
            excludedContainers = listOf("Comptes à découvrir"),
            screenWidth = 1080
        )
        val snapshot = ScreenSnapshot(
            packageName = "com.instagram.android",
            domainOrUrl = "instagram.com/camerndlaz",
            accessibilityElements = nodes,
            ocrResult = OcrResult("camerndlaz Abonné Envoyer un message Comptes à découvrir S'abonner", emptyList(), 0.92f, 20L),
            visualCandidates = candidates
        )
        val match = engine.analyze(snapshot, BotState.TASK_IN_PROGRESS, OperatingMode.ASSISTED_CONFIRMATION)
        assertEquals(BotState.TASK_ALREADY_DONE, match.detectedState)
        assertEquals(ProfileFollowState.ALREADY_SUBSCRIBED, match.profileFollowState)
    }

    @Test
    fun `triggers safe stop when security check or login screen appears`() {
        val captchaSnapshot = ScreenSnapshot(
            packageName = "com.brave.browser",
            domainOrUrl = "pr.social/tasks",
            accessibilityElements = listOf(
                AccessibilityElementSnapshot("1", "Vérification de sécurité : je ne suis pas un robot", "", "TextView", "", false, true, true, BoundingRect(40, 400, 900, 500))
            ),
            ocrResult = null
        )
        val match = engine.analyze(captchaSnapshot, BotState.TASK_LIST, OperatingMode.AUTHORIZED_AUTO)
        assertEquals(BotState.CAPTCHA_OR_SECURITY_CHECK, match.detectedState)
        assertTrue(match.requiresHumanConfirmation)
    }

    @Test
    fun `treats disabled countdown button as loading wait`() {
        val snapshot = ScreenSnapshot(
            packageName = "com.brave.browser",
            domainOrUrl = "pr.social/tasks",
            accessibilityElements = listOf(
                AccessibilityElementSnapshot("1", "RÉCOMPENSE", "", "TextView", "", false, true, true, BoundingRect(40, 700, 300, 760)),
                AccessibilityElementSnapshot("2", "Commencer dans 2s", "", "Button", "", false, false, true, BoundingRect(40, 1980, 1040, 2120))
            ),
            ocrResult = null
        )
        val match = engine.analyze(snapshot, BotState.TASK_DETAILS, OperatingMode.AUTHORIZED_AUTO)
        assertEquals(BotState.PAGE_LOADING, match.detectedState)
    }

    @Test
    fun `dark muted Commencer button is treated as loading wait never clicked`() {
        val snapshot = ScreenSnapshot(
            packageName = "com.brave.browser",
            domainOrUrl = "http://127.0.0.1:8765/tasks",
            accessibilityElements = listOf(
                AccessibilityElementSnapshot("1", "Ouvrez le profil et suivez-le", "", "TextView", "", false, true, true, BoundingRect(40, 900, 700, 980)),
                AccessibilityElementSnapshot("2", "Confirmez votre abonnement", "", "TextView", "", false, true, true, BoundingRect(40, 1100, 700, 1180))
            ),
            ocrResult = OcrResult("Abonnement sur Instagram @ciwas19 Commencer · $0.002", emptyList(), 0.93f, 22L),
            visualCandidates = listOf(
                VisualButtonCandidate("Commencer · $0.002", BoundingRect(40, 1980, 1040, 2120), ButtonShape.WIDE_PILL, VisualColorTone.DARK_MUTED_OR_DONE, isEnabled = true, isClickable = true, source = DetectionSource.VISUAL_FUSED)
            )
        )
        val match = engine.analyze(snapshot, BotState.TASK_DETAILS, OperatingMode.AUTHORIZED_AUTO)
        assertEquals(BotState.PAGE_LOADING, match.detectedState)
    }

    @Test
    fun `verification spinner overrides En cours badge to ACTION_VERIFYING`() {
        val snapshot = ScreenSnapshot(
            packageName = "com.brave.browser",
            domainOrUrl = "http://127.0.0.1:8765/tasks",
            accessibilityElements = listOf(
                AccessibilityElementSnapshot("1", "En cours", "", "TextView", "", false, true, true, BoundingRect(160, 420, 320, 470)),
                AccessibilityElementSnapshot("2", "Vérification...", "", "Button", "", false, false, true, BoundingRect(40, 1980, 1040, 2120))
            ),
            ocrResult = OcrResult("En cours @camerndlaz www.instagram.com Confirmez votre abonnement Vérification...", emptyList(), 0.94f, 24L),
            visualCandidates = listOf(
                VisualButtonCandidate("En cours", BoundingRect(160, 420, 320, 470), ButtonShape.BADGE, VisualColorTone.AMBER_WARNING, isEnabled = true, isClickable = false, source = DetectionSource.ACCESSIBILITY),
                VisualButtonCandidate("Vérification...", BoundingRect(40, 1980, 1040, 2120), ButtonShape.WIDE_PILL, VisualColorTone.DARK_MUTED_OR_DONE, isEnabled = false, isClickable = false, source = DetectionSource.VISUAL_FUSED)
            )
        )
        val match = engine.analyze(snapshot, BotState.TASK_IN_PROGRESS, OperatingMode.AUTHORIZED_AUTO)
        assertEquals(BotState.ACTION_VERIFYING, match.detectedState)
    }

    @Test
    fun `cancel confirmation modal never selects Oui annuler and requires confirmation`() {
        val snapshot = ScreenSnapshot(
            packageName = "com.brave.browser",
            domainOrUrl = "http://127.0.0.1:8765/tasks",
            accessibilityElements = listOf(
                AccessibilityElementSnapshot("1", "Annuler cette tâche ?", "", "TextView", "", false, true, true, BoundingRect(80, 700, 900, 780)),
                AccessibilityElementSnapshot("2", "Garder la tâche", "", "Button", "", true, true, true, BoundingRect(80, 1100, 480, 1200)),
                AccessibilityElementSnapshot("3", "Oui, annuler", "", "Button", "", true, true, true, BoundingRect(520, 1100, 960, 1200))
            ),
            ocrResult = OcrResult("Annuler cette tâche ? Garder la tâche Oui, annuler", emptyList(), 0.95f, 20L)
        )
        val match = engine.analyze(snapshot, BotState.TASK_IN_PROGRESS, OperatingMode.AUTHORIZED_AUTO)
        assertEquals(BotState.ACTION_REQUIRES_CONFIRMATION, match.detectedState)
        assertTrue(match.requiresHumanConfirmation)
        assertFalse(match.targetCandidate?.label?.contains("Oui", ignoreCase = true) == true)
    }

    @Test
    fun `explicit task confirmed banner maps to ACTION_CONFIRMED`() {
        val snapshot = ScreenSnapshot(
            packageName = "com.android.chrome",
            domainOrUrl = "http://127.0.0.1:8765/tasks",
            accessibilityElements = listOf(
                AccessibilityElementSnapshot("1", "Tâche confirmée !", "", "TextView", "", false, true, true, BoundingRect(40, 700, 600, 780))
            ),
            ocrResult = OcrResult("Tâche confirmée ! $0.312 Commencer · $0.002", emptyList(), 0.95f, 19L)
        )
        val match = engine.analyze(snapshot, BotState.ACTION_VERIFYING, OperatingMode.AUTHORIZED_AUTO)
        assertEquals(BotState.ACTION_CONFIRMED, match.detectedState)
    }

    @Test
    fun `extracts target handle ciwas19 from pr social modal instead of own COMPTE handle joh_nah_308`() {
        val snapshot = ScreenSnapshot(
            packageName = "com.brave.browser",
            domainOrUrl = "pr.social/tasks",
            accessibilityElements = listOf(
                AccessibilityElementSnapshot("1", "53 tâches · @joh_nah_308", "", "TextView", "", false, true, true, BoundingRect(80, 300, 600, 350)),
                AccessibilityElementSnapshot("2", "Abonnement sur Instagram", "", "TextView", "", false, true, true, BoundingRect(160, 820, 800, 880)),
                AccessibilityElementSnapshot("3", "@ciwas19", "", "TextView", "", false, true, true, BoundingRect(160, 890, 420, 940)),
                AccessibilityElementSnapshot("4", "COMPTE", "", "TextView", "", false, true, true, BoundingRect(350, 1020, 560, 1060)),
                AccessibilityElementSnapshot("5", "@joh_nah_308", "", "TextView", "", false, true, true, BoundingRect(350, 1080, 650, 1130)),
                AccessibilityElementSnapshot("6", "Commencer · $0.002", "", "Button", "", true, true, true, BoundingRect(40, 1980, 1040, 2120))
            ),
            ocrResult = null
        )
        val match = engine.analyze(snapshot, BotState.TASK_DETAILS, OperatingMode.ASSISTED_CONFIRMATION)
        assertEquals("@ciwas19", match.detectedHandle)
    }
}
