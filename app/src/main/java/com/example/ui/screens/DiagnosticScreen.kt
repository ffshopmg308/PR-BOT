package com.example.ui.screens

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.local.BotLogEntity
import com.example.engine.browser.InstalledBrowser
import com.example.engine.performance.DeviceTelemetry
import com.example.service.LiveActivityInsight
import com.example.ui.theme.CrimsonDanger
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.GoldWarning
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DiagnosticScreen(
    accessibilityEnabled: Boolean,
    insight: LiveActivityInsight,
    telemetry: DeviceTelemetry,
    installedBrowsers: List<InstalledBrowser>,
    logs: List<BotLogEntity>,
    onRefresh: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onClearLogs: () -> Unit,
    modifier: Modifier = Modifier
) {
    val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.FRANCE)
    val realBrowsers = installedBrowsers.filter { !it.isDefaultSystemChoice }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 600.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Diagnostic réel", style = MaterialTheme.typography.headlineMedium)
                FilledTonalButton(
                    onClick = onRefresh,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("diagnostic_refresh_button")
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Actualiser")
                }
            }

            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DiagLine(
                        "Service d'accessibilité",
                        if (accessibilityEnabled) "Actif" else "Désactivé",
                        if (accessibilityEnabled) EmeraldSuccess else GoldWarning
                    )
                    DiagLine(
                        "OCR ML Kit (FR/EN)",
                        "Disponible (Play Services ML Kit)",
                        EmeraldSuccess
                    )
                    DiagLine(
                        "Capture écran API",
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) "TakeScreenshot API 30+ actif" else "Fallback Accessibilité (API < 30)",
                        MaterialTheme.colorScheme.onSurface
                    )
                    DiagLine(
                        "Dernière erreur capture",
                        insight.lastCaptureError ?: "Aucune",
                        if (insight.lastCaptureError == null) EmeraldSuccess else CrimsonDanger
                    )
                    DiagLine(
                        "Navigateurs détectés",
                        if (realBrowsers.isEmpty()) "Aucun navigateur externe détecté" else realBrowsers.joinToString { it.displayName },
                        MaterialTheme.colorScheme.onSurface
                    )
                    DiagLine(
                        "Version Android",
                        "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · ${Build.MODEL}",
                        MaterialTheme.colorScheme.onSurface
                    )
                    DiagLine(
                        "Mémoire disponible",
                        "${telemetry.availableRamMb} Mo / ${telemetry.totalRamMb} Mo (${telemetry.cpuCoreCount} cœurs)",
                        MaterialTheme.colorScheme.onSurface
                    )
                    DiagLine(
                        "Batterie & thermique",
                        "${telemetry.batteryPercent}%${if (telemetry.isCharging) " (en charge)" else ""} · ${telemetry.thermalStatusLabel}${telemetry.batteryTempCelsius?.let { " · ${it}°C" } ?: ""}",
                        MaterialTheme.colorScheme.onSurface
                    )
                    DiagLine(
                        "Temps moyen OCR",
                        if (telemetry.averageOcrMs > 0) "${telemetry.averageOcrMs} ms" else "Non encore mesuré",
                        MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Sources mesurées : ${telemetry.metricSources}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (!accessibilityEnabled) {
                        FilledTonalButton(
                            onClick = onOpenAccessibilitySettings,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("diagnostic_open_accessibility")
                        ) {
                            Text("Ouvrir les paramètres d'accessibilité Android")
                        }
                    }
                }
            }

            // Live sanitized logs
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Journaux récents (${logs.size})", style = MaterialTheme.typography.titleMedium)
                        IconButton(
                            onClick = onClearLogs,
                            modifier = Modifier.testTag("clear_logs_button")
                        ) {
                            Icon(Icons.Default.DeleteSweep, contentDescription = "Effacer les journaux")
                        }
                    }

                    if (logs.isEmpty()) {
                        Text(
                            text = "Aucun événement journalisé.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        logs.take(25).forEach { log ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "[${timeFmt.format(Date(log.timestampMs))}] ${log.level}/${log.category}: ${log.message}",
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DiagLine(
    label: String,
    value: String,
    valueColor: androidx.compose.ui.graphics.Color
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, color = valueColor)
    }
}
