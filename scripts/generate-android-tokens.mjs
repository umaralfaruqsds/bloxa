// Generates android/app/src/main/res/values/colors.xml from shared/design/tokens.json (single source of truth).
// Usage: node scripts/generate-android-tokens.mjs      (DesignTokensTest on Desktop fails if the files drift)
import { readFileSync, writeFileSync } from 'node:fs';
import { join, dirname } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = join(dirname(fileURLToPath(import.meta.url)), '..');
const t = JSON.parse(readFileSync(join(root, 'shared/design/tokens.json'), 'utf8'));
let x = `<?xml version="1.0" encoding="utf-8"?>\n<!-- BLOXA design tokens v${t.version} - GENERATED from shared/design/tokens.json by scripts/generate-android-tokens.mjs. Do not edit. -->\n<resources>\n`;
for (const [k, v] of Object.entries(t.color)) x += `    <color name="bx_${k.replace(/-/g, '_')}">${v}</color>\n`;
x += '</resources>\n';
writeFileSync(join(root, 'android/app/src/main/res/values/colors.xml'), x);
console.log(`wrote ${Object.keys(t.color).length} colors`);
