package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.engine.statemachine.StateMachineSnapshot
import com.example.service.LiveActivityInsight
import com.example.ui.theme.AmberOrange
import com.example.ui.theme.CrimsonDanger
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.SkyCyan

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ActivityScreen(
    machineState: StateMachineSnapshot,
    insight: LiveActivityInsight,
    onRunScenario: (String) -> Unit,
    modifier: Modifier = Modifier
) {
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
            Text(
                text = "Activité & Moteur de Décision",
                style = MaterialTheme.typography.headlineMedium
            )

            // Current Task & State Machine Step
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Tâche actuelle", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        text = machineState.currentTask?.let {
                            "${it.taskType} · ${it.targetHandle} (${it.rewardText})"
                        } ?: "Aucune tâche active sélectionnée",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.testTag("activity_current_task")
                    )

                    Text("Étape machine à états", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        text = "${machineState.state.name} (${machineState.state.labelFr})",
                        style = MaterialTheme.typography.labelMedium,
                        color = SkyCyan,
                        modifier = Modifier.testTag("activity_current_state")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Confiance hybride", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = "${(insight.confidence * 100).toInt()}%",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (insight.confidence >= 0.72f) EmeraldSuccess else AmberOrange,
                            modifier = Modifier.testTag("activity_confidence")
                        )
                    }
                    LinearProgressIndicator(
                        progress = { insight.confidence.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(99.dp)),
                        color = if (insight.confidence >= 0.72f) EmeraldSuccess else AmberOrange,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                }
            }

            // Decision & Verification card
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Décision du moteur", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = insight.decisionSummary,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.testTag("activity_decision_summary")
                    )

                    Text("Dernière vérification", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = insight.lastVerificationSummary,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Text("Texte reconnu (OCR / Accessibilité)", style = MaterialTheme.typography.titleMedium)
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = insight.recognizedTextPreview,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier
                                .padding(12.dp)
                                .testTag("activity_recognized_text")
                        )
                    }

                    if (!machineState.lastError.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = CrimsonDanger.copy(alpha = 0.14f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Alerte / Erreur : ${machineState.lastError}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = CrimsonDanger,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }
            }

            // Interactive Screenshot Scenario Runner
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = androidx.compose.foundation.BorderStroke(1.dp, AmberOrange.copy(alpha = 0.4f))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Simulateur de scénarios (captures réelles)", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Testez le moteur hybride et la machine à états sur chaque état observé dans les captures d'écran.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ScenarioChip("Liste tâches", "list", onRunScenario)
                        ScenarioChip("Compte à rebours 2s", "countdown", onRunScenario)
                        ScenarioChip("Places prises", "taken", onRunScenario)
                        ScenarioChip("Profil S'abonner", "profile_not_followed", onRunScenario)
                        ScenarioChip("Profil Abonné (doublon)", "profile_already_followed", onRunScenario)
                        ScenarioChip("Confirmer +1 tâche", "verify_confirm", onRunScenario)
                        ScenarioChip("Limite horaire 50", "hourly_limit", onRunScenario)
                    }
                }
            }
        }
    }
}

@Composable
private fun ScenarioChip(
    label: String,
    id: String,
    onRunScenario: (String) -> Unit
) {
    AssistChip(
        onClick = { onRunScenario(id) },
        label = { Text(label) },
        modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag("scenario_chip_$id")
    )
}
