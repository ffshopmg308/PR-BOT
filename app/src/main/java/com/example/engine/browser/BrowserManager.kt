package com.example.engine.browser

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build

data class InstalledBrowser(
    val packageName: String,
    val displayName: String,
    val isDefaultSystemChoice: Boolean = false
)

sealed interface BrowserLaunchResult {
    data class Launched(val browserName: String, val url: String) : BrowserLaunchResult
    data class FallbackLaunched(val requestedPackage: String, val fallbackName: String, val url: String) : BrowserLaunchResult
    data class LoopPrevented(val url: String) : BrowserLaunchResult
    data class NoBrowserAvailable(val reason: String) : BrowserLaunchResult
}

class BrowserManager(private val context: Context) {

    private var lastLaunchedUrl: String? = null
    private var lastLaunchTimestampMs: Long = 0L

    fun getInstalledBrowsers(): List<InstalledBrowser> {
        val pm = context.packageManager
        val probeIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))
            .addCategory(Intent.CATEGORY_BROWSABLE)

        val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(probeIntent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(probeIntent, PackageManager.MATCH_ALL)
        }

        val discovered = resolveInfos.mapNotNull { info ->
            val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
            val appLabel = info.loadLabel(pm).toString().ifBlank { knownBrowserName(pkg) }
            InstalledBrowser(packageName = pkg, displayName = appLabel)
        }.distinctBy { it.packageName }

        return listOf(
            InstalledBrowser(
                packageName = SYSTEM_DEFAULT_PACKAGE,
                displayName = "Navigateur par défaut Android",
                isDefaultSystemChoice = true
            )
        ) + discovered.sortedBy { it.displayName }
    }

    fun isBrowserAvailable(packageName: String): Boolean {
        if (packageName == SYSTEM_DEFAULT_PACKAGE) return true
        return getInstalledBrowsers().any { it.packageName == packageName }
    }

    fun openUrl(
        url: String,
        preferredPackage: String,
        minRepeatIntervalMs: Long = 4_000L
    ): BrowserLaunchResult {
        val now = System.currentTimeMillis()
        if (url == lastLaunchedUrl && (now - lastLaunchTimestampMs) < minRepeatIntervalMs) {
            return BrowserLaunchResult.LoopPrevented(url)
        }

        val uri = Uri.parse(url)
        val baseIntent = Intent(Intent.ACTION_VIEW, uri).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        if (preferredPackage != SYSTEM_DEFAULT_PACKAGE && isBrowserAvailable(preferredPackage)) {
            val targeted = Intent(baseIntent).setPackage(preferredPackage)
            return try {
                context.startActivity(targeted)
                lastLaunchedUrl = url
                lastLaunchTimestampMs = now
                BrowserLaunchResult.Launched(knownBrowserName(preferredPackage), url)
            } catch (_: Exception) {
                launchSystemFallback(baseIntent, url, preferredPackage, now)
            }
        }

        if (preferredPackage != SYSTEM_DEFAULT_PACKAGE) {
            return launchSystemFallback(baseIntent, url, preferredPackage, now)
        }

        return try {
            context.startActivity(baseIntent)
            lastLaunchedUrl = url
            lastLaunchTimestampMs = now
            BrowserLaunchResult.Launched("Navigateur par défaut", url)
        } catch (e: Exception) {
            BrowserLaunchResult.NoBrowserAvailable(e.localizedMessage ?: "Aucun navigateur compatible trouvé")
        }
    }

    fun matchesExpectedDomain(currentUrlOrText: String, expectedDomain: String): Boolean {
        if (expectedDomain.isBlank()) return true
        return currentUrlOrText.lowercase().contains(expectedDomain.lowercase())
    }

    private fun launchSystemFallback(
        baseIntent: Intent,
        url: String,
        missingPkg: String,
        now: Long
    ): BrowserLaunchResult {
        return try {
            context.startActivity(baseIntent)
            lastLaunchedUrl = url
            lastLaunchTimestampMs = now
            BrowserLaunchResult.FallbackLaunched(
                requestedPackage = missingPkg,
                fallbackName = "Navigateur par défaut",
                url = url
            )
        } catch (e: Exception) {
            BrowserLaunchResult.NoBrowserAvailable(
                "Navigateur sélectionné absent ($missingPkg) et aucun navigateur de secours : ${e.localizedMessage}"
            )
        }
    }

    private fun knownBrowserName(pkg: String): String = when (pkg) {
        "com.brave.browser" -> "Brave"
        "com.android.chrome" -> "Google Chrome"
        "org.mozilla.firefox" -> "Firefox"
        "com.microsoft.emmx" -> "Microsoft Edge"
        "com.sec.android.app.sbrowser" -> "Samsung Internet"
        "com.opera.browser" -> "Opera"
        else -> pkg
    }

    companion object {
        const val SYSTEM_DEFAULT_PACKAGE = "system_default"
    }
}
