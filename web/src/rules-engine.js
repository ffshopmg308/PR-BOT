export function normalizeText(raw) {
  if (!raw || typeof raw !== 'string') return '';
  return raw
    .replace(/[’‘`´ʼ]/g, "'")
    .replace(/[⌄▾▼→›>•·]+/g, ' ')
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .toLowerCase()
    .trim()
    .replace(/\s+/g, ' ');
}

export function matchesExpression(normalizedText, expression) {
  const normExpr = normalizeText(expression);
  if (!normExpr || !normalizedText) return false;
  if (normalizedText === normExpr) return true;
  if (normExpr.includes(' ')) return normalizedText.includes(normExpr);

  const tokens = normalizedText.split(/[^a-z0-9']+/).filter(Boolean);
  if (tokens.includes(normExpr)) return true;

  if (normalizedText.endsWith('...')) {
    const prefix = normalizedText.slice(0, -3).trim();
    if (prefix.length >= 5 && normExpr.startsWith(prefix)) return true;
  }

  const strictText = normalizedText.replace(/['()]/g, '').trim();
  const strictExpr = normExpr.replace(/['()]/g, '').trim();
  if (strictExpr === 'sabonner' && strictText === 'sabonner') return true;

  return false;
}

export function evaluateSampleText(sampleText, rulesConfig) {
  const norm = normalizeText(sampleText);
  if (!rulesConfig || !Array.isArray(rulesConfig.rules)) {
    return { matched: false, ruleName: 'NONE', reason: 'Aucune règle chargée' };
  }
  for (const rule of rulesConfig.rules) {
    const excluded = (rule.excludedTextExpressions || []).some((ex) =>
      matchesExpression(norm, ex)
    );
    if (excluded) continue;

    const hit = (rule.textExpressions || []).find((expr) =>
      matchesExpression(norm, expr)
    );
    if (hit) {
      return {
        matched: true,
        ruleName: rule.stateName,
        matchedExpression: hit,
        nextState: rule.nextState,
        allowedAction: rule.allowedAction,
        reason: `${rule.description} (expression "${hit}")`
      };
    }
  }
  return {
    matched: false,
    ruleName: 'UNKNOWN',
    reason: 'Aucune règle reconnue — validation humaine requise'
  };
}
