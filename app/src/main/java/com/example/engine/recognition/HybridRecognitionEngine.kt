package com.example.engine.recognition

import com.example.domain.model.BotState
import com.example.domain.model.DetectionSource
import com.example.domain.model.OperatingMode
import com.example.domain.model.ProfileFollowState
import com.example.domain.model.RecognitionMatch
import com.example.domain.model.RecognitionRule
import com.example.domain.model.RecognitionRulesConfig
import com.example.domain.model.ScreenSnapshot
import com.example.domain.model.VisualButtonCandidate
import com.example.domain.model.VisualColorTone

class HybridRecognitionEngine(
    private val rulesConfig: RecognitionRulesConfig = RuleRepository.defaultConfig(),
    private val visualAnalyzer: VisualButtonAnalyzer = VisualButtonAnalyzer()
) {

    fun analyze(
        snapshot: ScreenSnapshot,
        previousState: BotState,
        operatingMode: OperatingMode,
        authorizedDomains: Set<String> = DEFAULT_AUTHORIZED_DOMAINS,
        minConfidenceOverride: Float? = null
    ): RecognitionMatch {
        val minConfidence = minConfidenceOverride ?: rulesConfig.confidenceThresholdDefault

        val candidates = if (snapshot.visualCandidates.isNotEmpty()) {
            snapshot.visualCandidates
        } else {
            visualAnalyzer.buildCandidates(
                accessibilityElements = snapshot.accessibilityElements,
                ocrBlocks = snapshot.ocrResult?.blocks.orEmpty(),
                excludedContainers = rulesConfig.excludedContainers,
                screenWidth = snapshot.screenWidth
            )
        }

        val combinedLines = buildList {
            snapshot.accessibilityElements.forEach { node ->
                if (node.isVisibleToUser) {
                    val t = node.text.ifBlank { node.contentDescription }.trim()
                    if (t.isNotEmpty()) add(t)
                }
            }
            snapshot.ocrResult?.blocks?.forEach { block ->
                if (block.text.isNotBlank()) add(block.text.trim())
            }
            if (snapshot.ocrResult?.fullText?.isNotBlank() == true) {
                snapshot.ocrResult.fullText.lines().forEach { line ->
                    if (line.isNotBlank()) add(line.trim())
                }
            }
        }.distinct()

        val fullNormalized = TextNormalizer.normalize(combinedLines.joinToString(" \n "))
        val primaryHandle = extractTargetHandle(combinedLines, snapshot.domainOrUrl)

        // Priority 1: Security checks, CAPTCHA, login/session expiry always trigger safe stop
        rulesConfig.rules.firstOrNull { it.stateName == "SECURITY_CHECK_OR_CAPTCHA" }?.let { secRule ->
            val secHit = findTextMatch(combinedLines, secRule)
            if (secHit != null) {
                val mapped = if (secHit.contains("connect") || secHit.contains("log in") || secHit.contains("sign in")) {
                    BotState.LOGIN_REQUIRED
                } else {
                    BotState.CAPTCHA_OR_SECURITY_CHECK
                }
                return RecognitionMatch(
                    ruleName = secRule.stateName,
                    detectedState = mapped,
                    matchedText = secHit,
                    targetCandidate = null,
                    profileFollowState = ProfileFollowState.UNKNOWN,
                    detectedHandle = primaryHandle,
                    confidence = 0.94f,
                    evidence = listOf("Mot-clé sécurité/session détecté: \"$secHit\""),
                    decisionReason = "Arrêt sûr déclenché: écran de sécurité ou reconnexion détecté (\"$secHit\").",
                    requiresHumanConfirmation = true
                )
            }
        }

        // Priority 2: Evaluate all rules with multi-signal scoring
        val scoredMatches = rulesConfig.rules
            .filter { it.stateName != "SECURITY_CHECK_OR_CAPTCHA" }
            .mapNotNull { rule ->
                scoreRule(
                    rule = rule,
                    combinedLines = combinedLines,
                    fullNormalized = fullNormalized,
                    candidates = candidates,
                    snapshot = snapshot,
                    previousState = previousState,
                    primaryHandle = primaryHandle
                )
            }
            .sortedByDescending { it.confidence }

        val best = scoredMatches.firstOrNull()
        if (best == null || best.confidence < minConfidence) {
            return RecognitionMatch(
                ruleName = "UNKNOWN_OR_LOW_CONFIDENCE",
                detectedState = BotState.ACTION_REQUIRES_CONFIRMATION,
                matchedText = best?.matchedText.orEmpty(),
                targetCandidate = best?.targetCandidate,
                profileFollowState = ProfileFollowState.UNKNOWN,
                detectedHandle = primaryHandle,
                confidence = best?.confidence ?: 0.0f,
                evidence = best?.evidence ?: listOf("Aucun motif fiable reconnu sur l'écran"),
                decisionReason = "Confiance insuffisante (${((best?.confidence ?: 0f) * 100).toInt()}% < ${(minConfidence * 100).toInt()}%) — validation humaine requise sans clic automatique.",
                requiresHumanConfirmation = true
            )
        }

        // Enforce policy: third-party domains always require human confirmation before interaction
        val isAuthorizedDomain = isDomainAuthorized(snapshot.domainOrUrl, authorizedDomains)
        val needsConfirmation = !isAuthorizedDomain ||
            operatingMode == OperatingMode.ASSISTED_CONFIRMATION ||
            best.detectedState == BotState.ACTION_REQUIRES_CONFIRMATION

        val finalState = if (best.detectedState == BotState.TASK_AVAILABLE && needsConfirmation && operatingMode == OperatingMode.ASSISTED_CONFIRMATION) {
            BotState.TASK_AVAILABLE
        } else {
            best.detectedState
        }

        return best.copy(
            detectedState = finalState,
            requiresHumanConfirmation = needsConfirmation
        )
    }

    private fun scoreRule(
        rule: RecognitionRule,
        combinedLines: List<String>,
        fullNormalized: String,
        candidates: List<VisualButtonCandidate>,
        snapshot: ScreenSnapshot,
        previousState: BotState,
        primaryHandle: String?
    ): RecognitionMatch? {
        // Filter out candidates in excluded containers (e.g., "Comptes à découvrir")
        val eligibleCandidates = candidates.filter { !it.isInsideExcludedContainer }

        // Check excluded phrases on whole screen for page-level & guard-sensitive rules
        val isPageRule = rule.stateName in setOf(
            "TASK_LIST_PAGE",
            "HOURLY_RATE_LIMIT_PAUSE",
            "TASK_IN_PROGRESS_VERIFY",
            "TASK_AVAILABLE_CTA",
            "TASK_COMPLETED_CONFIRMATION"
        )
        if (isPageRule && TextNormalizer.matchesAnyExcluded(fullNormalized, rule.excludedTextExpressions)) {
            return null
        }

        // Never classify as TASK_IN_PROGRESS or TASK_AVAILABLE while a cancel confirmation modal is visible
        if (rule.stateName in setOf("TASK_IN_PROGRESS_VERIFY", "TASK_AVAILABLE_CTA") &&
            (fullNormalized.contains("annuler cette tache") || fullNormalized.contains("cancel this task"))
        ) {
            return null
        }

        val matchedCandidate = eligibleCandidates.firstOrNull { candidate ->
            val normLabel = TextNormalizer.normalize(candidate.label)
            !TextNormalizer.matchesAnyExcluded(normLabel, rule.excludedTextExpressions) &&
                rule.textExpressions.any { expr -> TextNormalizer.matchesExpression(normLabel, expr) }
        }

        val matchedLine = matchedCandidate?.label ?: findTextMatch(combinedLines, rule) ?: return null

        var score = 0.45f
        val evidence = mutableListOf<String>()
        evidence.add("Texte reconnu: \"$matchedLine\" (règle ${rule.stateName})")

        // Accessibility / OCR source boost
        if (matchedCandidate != null) {
            score += when (matchedCandidate.source) {
                DetectionSource.ACCESSIBILITY -> 0.18f
                DetectionSource.VISUAL_FUSED -> 0.20f
                DetectionSource.OCR -> 0.14f
            }
            if (matchedCandidate.isClickable && matchedCandidate.isEnabled) {
                score += 0.08f
                evidence.add("Contrôle actif & cliquable (${matchedCandidate.shape.name})")
            } else if (!matchedCandidate.isEnabled && rule.stateName == "TASK_COUNTDOWN_WAIT") {
                score += 0.12f
                evidence.add("Contrôle inactif détecté comme attente")
            }

            // Color alignment check (never used alone, only corroborates text)
            val colorBonus = colorAlignmentBonus(rule.stateName, matchedCandidate.colorTone)
            if (colorBonus > 0f) {
                score += colorBonus
                evidence.add("Couleur cohérente (${matchedCandidate.colorTone.name})")
            }
        } else {
            // OCR-only line match without button candidate
            score += 0.15f
            val avgOcr = snapshot.ocrResult?.averageConfidence ?: 0.75f
            score += (avgOcr * 0.10f)
        }

        // Expected neighbor context corroboration
        val neighborHits = rule.expectedNeighbors.count { neighbor ->
            val normNeighbor = TextNormalizer.normalize(neighbor)
            normNeighbor.isNotEmpty() && fullNormalized.contains(normNeighbor)
        }
        if (neighborHits > 0) {
            score += (neighborHits.coerceAtMost(2) * 0.07f)
            evidence.add("$neighborHits repère(s) contextuel(s) voisin(s) confirmé(s)")
        }

        // Domain / URL corroboration
        if (snapshot.domainOrUrl.contains("pr.social", ignoreCase = true) ||
            snapshot.domainOrUrl.contains("127.0.0.1") ||
            snapshot.domainOrUrl.contains("localhost")
        ) {
            if (rule.stateName.startsWith("TASK_") || rule.stateName == "HOURLY_RATE_LIMIT_PAUSE") {
                score += 0.06f
                evidence.add("Domaine tâche vérifié (${snapshot.domainOrUrl})")
            }
        }

        // State machine continuity corroboration
        if (rule.previousState.equals(previousState.name, ignoreCase = true)) {
            score += 0.05f
            evidence.add("Transition cohérente depuis ${previousState.name}")
        }

        val finalScore = score.coerceIn(0f, 0.99f)
        val (mappedState, followState) = mapRuleToState(rule.stateName, matchedLine, matchedCandidate)

        // Special guard: if CTA "Commencer · $0.002" is visually dark/disabled, treat as loading wait
        if (rule.stateName == "TASK_AVAILABLE_CTA" && matchedCandidate != null &&
            (!matchedCandidate.isEnabled || matchedCandidate.colorTone == VisualColorTone.DARK_MUTED_OR_DONE)
        ) {
            return RecognitionMatch(
                ruleName = "TASK_COUNTDOWN_WAIT",
                detectedState = BotState.PAGE_LOADING,
                matchedText = matchedLine,
                targetCandidate = matchedCandidate,
                profileFollowState = ProfileFollowState.UNKNOWN,
                detectedHandle = primaryHandle,
                confidence = finalScore,
                evidence = evidence + "Bouton atténué/désactivé — attente avant interaction",
                decisionReason = "Bouton \"$matchedLine\" actuellement inactif/gris: attente sécurisée sans clic.",
                requiresHumanConfirmation = false
            )
        }

        return RecognitionMatch(
            ruleName = rule.stateName,
            detectedState = mappedState,
            matchedText = matchedLine,
            targetCandidate = matchedCandidate,
            profileFollowState = followState,
            detectedHandle = primaryHandle,
            confidence = finalScore,
            evidence = evidence,
            decisionReason = "${rule.description} — confiance ${(finalScore * 100).toInt()}% (${evidence.joinToString("; ")})",
            requiresHumanConfirmation = false
        )
    }

    private fun findTextMatch(lines: List<String>, rule: RecognitionRule): String? {
        for (line in lines) {
            val norm = TextNormalizer.normalize(line)
            if (TextNormalizer.matchesAnyExcluded(norm, rule.excludedTextExpressions)) continue
            if (rule.textExpressions.any { expr -> TextNormalizer.matchesExpression(norm, expr) }) {
                return line
            }
        }
        return null
    }

    private fun colorAlignmentBonus(ruleName: String, tone: VisualColorTone): Float = when (ruleName) {
        "TASK_AVAILABLE_CTA", "TASK_IN_PROGRESS_VERIFY" -> if (tone == VisualColorTone.ORANGE_PRIMARY) 0.10f else 0f
        "TASK_UNAVAILABLE_TAKEN" -> if (tone == VisualColorTone.ORANGE_PRIMARY || tone == VisualColorTone.AMBER_WARNING) 0.10f else 0f
        "PROFILE_NOT_SUBSCRIBED" -> if (tone == VisualColorTone.BLUE_ACTION) 0.12f else 0f
        "PROFILE_ALREADY_SUBSCRIBED" -> if (tone == VisualColorTone.DARK_MUTED_OR_DONE) 0.10f else 0f
        "TASK_COUNTDOWN_WAIT" -> if (tone == VisualColorTone.DARK_MUTED_OR_DONE) 0.10f else 0f
        else -> 0f
    }

    private fun mapRuleToState(
        ruleName: String,
        matchedLine: String,
        candidate: VisualButtonCandidate?
    ): Pair<BotState, ProfileFollowState> = when (ruleName) {
        "PROFILE_NOT_SUBSCRIBED" -> BotState.ACTION_REQUIRES_CONFIRMATION to ProfileFollowState.NOT_SUBSCRIBED
        "PROFILE_ALREADY_SUBSCRIBED" -> BotState.TASK_ALREADY_DONE to ProfileFollowState.ALREADY_SUBSCRIBED
        "TASK_LIST_PAGE" -> BotState.TASK_LIST to ProfileFollowState.UNKNOWN
        "TASK_AVAILABLE_CTA" -> {
            if (candidate?.isEnabled == false) BotState.PAGE_LOADING to ProfileFollowState.UNKNOWN
            else BotState.TASK_AVAILABLE to ProfileFollowState.UNKNOWN
        }
        "TASK_COUNTDOWN_WAIT" -> {
            val norm = TextNormalizer.normalize(candidate?.label ?: matchedLine)
            if (norm.contains("verification") || norm.contains("verifying")) {
                BotState.ACTION_VERIFYING to ProfileFollowState.UNKNOWN
            } else {
                BotState.PAGE_LOADING to ProfileFollowState.UNKNOWN
            }
        }
        "TASK_UNAVAILABLE_TAKEN" -> BotState.TASK_UNAVAILABLE to ProfileFollowState.UNKNOWN
        "TASK_IN_PROGRESS_VERIFY" -> BotState.TASK_IN_PROGRESS to ProfileFollowState.UNKNOWN
        "TASK_COMPLETED_CONFIRMATION" -> BotState.ACTION_CONFIRMED to ProfileFollowState.UNKNOWN
        "TASK_CANCEL_CONFIRM_DIALOG" -> BotState.ACTION_REQUIRES_CONFIRMATION to ProfileFollowState.UNKNOWN
        "HOURLY_RATE_LIMIT_PAUSE" -> BotState.PAUSED to ProfileFollowState.UNKNOWN
        else -> BotState.ACTION_REQUIRES_CONFIRMATION to ProfileFollowState.UNKNOWN
    }

    fun extractTargetHandle(combinedLines: List<String>, domainOrUrl: String): String? {
        val ownHandles = mutableSetOf<String>()
        for (i in combinedLines.indices) {
            val line = combinedLines[i]
            val norm = TextNormalizer.normalize(line)
            val lineHandles = TextNormalizer.extractHandles(line)
            if (norm.contains("taches") || norm.contains("tasks") || norm.contains("compte") || norm.contains("account")) {
                ownHandles.addAll(lineHandles)
            }
            if ((norm == "compte" || norm == "account") && i + 1 < combinedLines.size) {
                ownHandles.addAll(TextNormalizer.extractHandles(combinedLines[i + 1]))
            }
        }

        // Priority 1: handle after "Abonnement sur ..." or "En cours"
        for (i in combinedLines.indices) {
            val norm = TextNormalizer.normalize(combinedLines[i])
            if (norm.startsWith("abonnement sur") || norm == "en cours") {
                for (offset in 0..2) {
                    val idx = i + offset
                    if (idx < combinedLines.size) {
                        val hit = TextNormalizer.extractHandles(combinedLines[idx]).firstOrNull { it !in ownHandles }
                        if (hit != null) return hit
                    }
                }
            }
        }

        // Priority 2: any @handle not belonging to the user's own account
        val allHandles = TextNormalizer.extractHandles(combinedLines.joinToString(" "))
        allHandles.firstOrNull { it !in ownHandles }?.let { return it }

        // Priority 3: profile URL path (e.g., instagram.com/camerndlaz)
        val urlMatch = Regex("""(?:instagram\.com|profile)/([a-zA-Z0-9._]{2,30})""", RegexOption.IGNORE_CASE)
            .find(domainOrUrl)
        val slug = urlMatch?.groupValues?.getOrNull(1)?.lowercase()
        if (slug != null && slug !in setOf("p", "reel", "reels", "explore", "accounts", "stories", "tasks")) {
            return "@$slug"
        }

        return allHandles.firstOrNull()
    }

    fun isDomainAuthorized(domainOrUrl: String, authorizedDomains: Set<String>): Boolean {
        val clean = domainOrUrl.lowercase().trim()
        if (clean.isEmpty()) return false
        return authorizedDomains.any { allowed ->
            clean.contains(allowed.lowercase())
        }
    }

    companion object {
        val DEFAULT_AUTHORIZED_DOMAINS = setOf("127.0.0.1", "localhost", "prbot.local.demo")
    }
}
