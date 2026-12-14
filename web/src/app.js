import { evaluateSampleText } from './rules-engine.js';

const DEFAULT_RULES = {
  version: '1.0.0',
  confidenceThresholdDefault: 0.72,
  rules: [
    {
      stateName: 'PROFILE_NOT_SUBSCRIBED',
      description: 'Profil cible non suivi',
      textExpressions: ['suivre', 'follow', "s'abonner", 'sabonner', 'subscribe'],
      excludedTextExpressions: ['suivi', 'suivie', 'following', 'followed', 'abonne', 'abonnee', 'subscribed'],
      nextState: 'ACTION_REQUIRES_CONFIRMATION',
      allowedAction: 'REQUEST_HUMAN_CONFIRMATION_OR_DEMO_CLICK'
    },
    {
      stateName: 'PROFILE_ALREADY_SUBSCRIBED',
      description: 'Profil déjà suivi (doublon évité)',
      textExpressions: ['suivi(e)', 'suivi', 'suivie', 'abonne', 'abonnee', 'abonne(e)', 'following', 'followed', 'subscribed'],
      excludedTextExpressions: ['abonnes', 'followers', "s'abonner", 'suivre'],
      nextState: 'TASK_ALREADY_DONE',
      allowedAction: 'RETURN_TO_TASK_VERIFICATION'
    },
    {
      stateName: 'TASK_AVAILABLE_CTA',
      description: 'Bouton Commencer actif',
      textExpressions: ['commencer', 'start task', 'start'],
      excludedTextExpressions: ['commencer dans', 'starting in', 'toutes les places sont prises'],
      nextState: 'TASK_RESERVED',
      allowedAction: 'START_TASK'
    }
  ]
};

let currentRules = DEFAULT_RULES;

async function init() {
  const editor = document.getElementById('rulesEditor');
  try {
    const res = await fetch('config/recognition_rules.json');
    if (res.ok) currentRules = await res.json();
  } catch {
    // Fallback to embedded rules when opened via file://
  }
  editor.value = JSON.stringify(currentRules, null, 2);

  document.getElementById('btnTestRule').addEventListener('click', runRuleTest);
  document.getElementById('btnDownloadRules').addEventListener('click', downloadRules);
  document.getElementById('jsonImport').addEventListener('change', handleImport);
  runRuleTest();
}

function runRuleTest() {
  const editor = document.getElementById('rulesEditor');
  try {
    currentRules = JSON.parse(editor.value);
  } catch (err) {
    document.getElementById('ruleTestOutput').textContent = `JSON invalide : ${err.message}`;
    return;
  }
  const sample = document.getElementById('ocrSampleInput').value;
  const result = evaluateSampleText(sample, currentRules);
  document.getElementById('ruleTestOutput').textContent = JSON.stringify(result, null, 2);
}

function downloadRules() {
  const blob = new Blob([document.getElementById('rulesEditor').value], { type: 'application/json' });
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = 'recognition_rules.json';
  a.click();
  URL.revokeObjectURL(url);
}

async function handleImport(event) {
  const file = event.target.files?.[0];
  if (!file) return;
  try {
    const data = JSON.parse(await file.text());
    renderImportedData(data);
  } catch (err) {
    alert(`Impossible de lire le JSON : ${err.message}`);
  }
}

function renderImportedData(data) {
  const s = data.session || {};
  document.getElementById('statSession').textContent = `${s.confirmedTasks ?? 0} / ${s.taskCap ?? 50}`;
  document.getElementById('statTotal').textContent = `${s.totalConfirmedAllTime ?? 0}`;
  document.getElementById('statMode').textContent = s.operatingMode || 'ASSISTED_CONFIRMATION';
  document.getElementById('statBrowser').textContent = s.selectedBrowser || 'system_default';

  const history = Array.isArray(data.history) ? data.history : [];
  document.getElementById('historyCount').textContent = String(history.length);
  const tbody = document.getElementById('historyBody');
  tbody.innerHTML = '';
  if (history.length === 0) {
    tbody.innerHTML = '<tr><td colspan="5" class="muted">Historique vide.</td></tr>';
  } else {
    for (const item of history) {
      const tr = document.createElement('tr');
      const dateStr = new Date(item.timestampMs || Date.now()).toLocaleString('fr-FR');
      const cells = [
        dateStr,
        item.targetHandle || '-',
        item.resultStatus || '-',
        `${item.durationMs ?? 0} ms`,
        item.confirmationProof || item.failureReason || '-'
      ];
      for (const value of cells) {
        const td = document.createElement('td');
        td.textContent = value;
        tr.appendChild(td);
      }
      tbody.appendChild(tr);
    }
  }

  const logs = Array.isArray(data.logs) ? data.logs : [];
  document.getElementById('logsCount').textContent = String(logs.length);
  const logsBox = document.getElementById('logsBox');
  logsBox.innerHTML = '';
  for (const log of logs) {
    const line = document.createElement('div');
    const t = new Date(log.timestampMs || Date.now()).toLocaleTimeString('fr-FR');
    line.textContent = `[${t}] ${log.level}/${log.category}: ${log.message}`;
    logsBox.appendChild(line);
  }
}

init();
