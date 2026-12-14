package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.unit.dp
import com.example.data.preferences.BotSettings
import com.example.domain.model.CounterMode
import com.example.domain.model.OperatingMode
import com.example.domain.model.PerformanceMode
import com.example.engine.browser.InstalledBrowser

@Composable
fun SettingsScreen(
    settings: BotSettings,
    installedBrowsers: List<InstalledBrowser>,
    onBrowserSelected: (String) -> Unit,
    onPerformanceModeChanged: (PerformanceMode) -> Unit,
    onOcrThresholdChanged: (Float) -> Unit,
    onAnalysisIntervalChanged: (Int) -> Unit,
    onTaskCapChanged: (Int) -> Unit,
    onPauseMinutesChanged: (Int) -> Unit,
    onCounterModeChanged: (CounterMode) -> Unit,
    onLanguageChanged: (String) -> Unit,
    onDetailedLoggingChanged: (Boolean) -> Unit,
    onOperatingModeChanged: (OperatingMode) -> Unit,
    onTargetUrlChanged: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var urlInput by remember(settings.targetSiteUrl) { mutableStateOf(settings.targetSiteUrl) }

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
            Text("Paramètres", style = MaterialTheme.typography.headlineMedium)

            // 1. Browser selection
            SectionCard("Navigateur préféré") {
                installedBrowsers.forEach { browser ->
                    val selected = settings.selectedBrowserPackage == browser.packageName
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .selectable(
                                selected = selected,
                                onClick = { onBrowserSelected(browser.packageName) },
                                role = Role.RadioButton
                            )
                            .testTag("browser_option_${browser.packageName}"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = selected, onClick = null)
                        Column(modifier = Modifier.padding(start = 8.dp)) {
                            Text(browser.displayName, style = MaterialTheme.typography.bodyLarge)
                            if (!browser.isDefaultSystemChoice) {
                                Text(
                                    browser.packageName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // 2. Operating mode & Target URL
            SectionCard("Mode de fonctionnement & sécurité") {
                OperatingMode.entries.forEach { mode ->
                    val selected = settings.operatingMode == mode
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .selectable(
                                selected = selected,
                                onClick = { onOperatingModeChanged(mode) },
                                role = Role.RadioButton
                            )
                            .testTag("operating_mode_${mode.name}"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = selected, onClick = null)
                        Text(
                            text = mode.labelFr,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(start = 8.dp)
                        )
                    }
                }
                OutlinedTextField(
                    value = urlInput,
                    onValueChange = {
                        urlInput = it
                        onTargetUrlChanged(it)
                    },
                    label = { Text("URL cible par défaut") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("target_url_input")
                )
            }

            // 3. Performance Mode & OCR settings
            SectionCard("Performance & reconnaissance") {
                PerformanceMode.entries.forEach { mode ->
                    val selected = settings.performanceMode == mode
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .selectable(
                                selected = selected,
                                onClick = { onPerformanceModeChanged(mode) },
                                role = Role.RadioButton
                            )
                            .testTag("performance_mode_${mode.name}"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = selected, onClick = null)
                        Text(mode.labelFr, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 8.dp))
                    }
                }

                Text(
                    text = "Seuil de confiance OCR : ${(settings.ocrConfidenceThreshold * 100).toInt()}%",
                    style = MaterialTheme.typography.bodyMedium
                )
                Slider(
                    value = settings.ocrConfidenceThreshold,
                    onValueChange = onOcrThresholdChanged,
                    valueRange = 0.55f..0.95f,
                    modifier = Modifier.testTag("ocr_threshold_slider")
                )

                Text(
                    text = "Fréquence d'analyse : ${settings.analysisIntervalMs} ms",
                    style = MaterialTheme.typography.bodyMedium
                )
                Slider(
                    value = settings.analysisIntervalMs.toFloat(),
                    onValueChange = { onAnalysisIntervalChanged(it.toInt()) },
                    valueRange = 600f..4000f,
                    modifier = Modifier.testTag("analysis_interval_slider")
                )
            }

            // 4. Task Cap, Pause, Counter Mode
            SectionCard("Limites, pauses & compteur") {
                Text(
                    text = "Plafond de tâches par cycle : ${settings.taskCap}",
                    style = MaterialTheme.typography.bodyMedium
                )
                Slider(
                    value = settings.taskCap.toFloat(),
                    onValueChange = { onTaskCapChanged(it.toInt()) },
                    valueRange = 5f..100f,
                    modifier = Modifier.testTag("task_cap_slider")
                )

                Text(
                    text = "Durée de pause après plafond : ${settings.pauseDurationMinutes} min",
                    style = MaterialTheme.typography.bodyMedium
                )
                Slider(
                    value = settings.pauseDurationMinutes.toFloat(),
                    onValueChange = { onPauseMinutesChanged(it.toInt()) },
                    valueRange = 5f..60f,
                    modifier = Modifier.testTag("pause_duration_slider")
                )

                CounterMode.entries.forEach { mode ->
                    val selected = settings.counterMode == mode
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .selectable(
                                selected = selected,
                                onClick = { onCounterModeChanged(mode) },
                                role = Role.RadioButton
                            )
                            .testTag("counter_mode_${mode.name}"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = selected, onClick = null)
                        Text(mode.labelFr, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }

            // 5. Language & Logging
            SectionCard("Langue & journalisation") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    listOf("fr" to "Français", "en" to "English (reconnaissance FR+EN)").forEach { (code, label) ->
                        val selected = settings.language == code
                        Row(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .selectable(
                                    selected = selected,
                                    onClick = { onLanguageChanged(code) },
                                    role = Role.RadioButton
                                )
                                .testTag("language_option_$code"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = selected, onClick = null)
                            Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 4.dp))
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Journalisation détaillée", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "Enregistre le raisonnement sans mots de passe ni jetons.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = settings.detailedLogging,
                        onCheckedChange = onDetailedLoggingChanged,
                        modifier = Modifier.testTag("detailed_logging_switch")
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}
