package com.example.engine.recognition

import java.text.Normalizer

object TextNormalizer {

    private val diacriticsRegex = Regex("\\p{InCombiningDiacriticalMarks}+")
    private val multiSpaceRegex = Regex("\\s+")
    private val apostrophesRegex = Regex("[’‘`´ʼ]")
    private val trailingSymbolsRegex = Regex("[⌄▾▼→›>•·]+")
    private val handleRegex = Regex("@([a-zA-Z0-9._]{2,30})")

    fun normalize(raw: String): String {
        if (raw.isBlank()) return ""
        val unifiedApostrophes = apostrophesRegex.replace(raw, "'")
        val cleanedSymbols = trailingSymbolsRegex.replace(unifiedApostrophes, " ")
        val decomposed = Normalizer.normalize(cleanedSymbols, Normalizer.Form.NFD)
        val noAccents = diacriticsRegex.replace(decomposed, "")
        return multiSpaceRegex.replace(noAccents.lowercase().trim(), " ")
    }

    fun normalizeStrictToken(raw: String): String {
        return normalize(raw)
            .replace("'", "")
            .replace("(", "")
            .replace(")", "")
            .trim()
    }

    fun extractHandles(text: String): List<String> {
        return handleRegex.findAll(text)
            .map { "@${it.groupValues[1].lowercase()}" }
            .distinct()
            .toList()
    }

    /**
     * Prevents false positives such as matching "suivre" inside "suivi(e)",
     * "follow" inside "following"/"followed", or "s'abonner" inside "abonné(e)".
     */
    fun matchesExpression(normalizedText: String, expression: String): Boolean {
        val normExpr = normalize(expression)
        if (normExpr.isEmpty() || normalizedText.isEmpty()) return false

        if (normalizedText == normExpr) return true

        // Multi-word phrase or ellipsis-suffixed expression (e.g. "verification...")
        if (normExpr.contains(' ') || normExpr.endsWith("...")) {
            if (normalizedText.contains(normExpr)) return true
            val baseExpr = normExpr.removeSuffix("...").trim()
            if (baseExpr.length >= 6 && normExpr.endsWith("...") &&
                Regex("\\b${Regex.escape(baseExpr)}\\.{2,}").containsMatchIn(normalizedText)
            ) {
                return true
            }
            if (normExpr.contains(' ')) return false
        }

        // Single-word strict lexical boundary check
        val tokens = normalizedText.split(Regex("[^a-z0-9']+")).filter { it.isNotEmpty() }
        if (tokens.any { it == normExpr }) return true

        // Handle truncated labels (e.g., "s'abonn..." or "verifier mon abonn...")
        if (normalizedText.endsWith("...") && normExpr.startsWith(normalizedText.removeSuffix("...").trim())) {
            val prefix = normalizedText.removeSuffix("...").trim()
            if (prefix.length >= 5) return true
        }

        // Strict root check for s'abonner / sabonner without matching abonne/abonnee
        val strictText = normalizeStrictToken(normalizedText)
        val strictExpr = normalizeStrictToken(normExpr)
        if (strictExpr == "sabonner" && strictText == "sabonner") return true

        return false
    }

    fun matchesAnyExcluded(normalizedText: String, excludedExpressions: List<String>): Boolean {
        if (excludedExpressions.isEmpty()) return false
        return excludedExpressions.any { matchesExpression(normalizedText, it) }
    }
}
