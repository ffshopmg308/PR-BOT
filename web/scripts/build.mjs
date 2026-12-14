import fs from 'node:fs';
import path from 'node:path';

const root = path.resolve(import.meta.dirname, '..');
const dist = path.join(root, 'dist');

fs.rmSync(dist, { recursive: true, force: true });
fs.mkdirSync(path.join(dist, 'src'), { recursive: true });
fs.mkdirSync(path.join(dist, 'demo'), { recursive: true });
fs.mkdirSync(path.join(dist, 'config'), { recursive: true });
fs.mkdirSync(path.join(dist, 'assets'), { recursive: true });

fs.copyFileSync(path.join(root, 'index.html'), path.join(dist, 'index.html'));
fs.copyFileSync(path.join(root, 'src', 'styles.css'), path.join(dist, 'src', 'styles.css'));
fs.copyFileSync(path.join(root, 'src', 'rules-engine.js'), path.join(dist, 'src', 'rules-engine.js'));
fs.copyFileSync(path.join(root, 'src', 'app.js'), path.join(dist, 'src', 'app.js'));
fs.copyFileSync(path.join(root, 'demo', 'index.html'), path.join(dist, 'demo', 'index.html'));

const repoRules = path.resolve(root, '..', 'config', 'recognition_rules.json');
if (fs.existsSync(repoRules)) {
  fs.copyFileSync(repoRules, path.join(dist, 'config', 'recognition_rules.json'));
}

const repoLogo = path.resolve(root, '..', 'assets', 'logo', 'prbot-logo.svg');
if (fs.existsSync(repoLogo)) {
  fs.copyFileSync(repoLogo, path.join(dist, 'assets', 'prbot-logo.svg'));
}

console.log('PR BOT Web build terminé -> web/dist/');
