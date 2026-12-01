#!/usr/bin/env node
// Packs and validates a BLOXA game folder into a .bloxa package (ZIP, data only).
//
//   node scripts/pack-game.mjs games/operasi-pelabuhan
//
// Output: dist/games/<name>.bloxa  (+ a copy in web/play/games/ so the web player can load it)
// Prints size + SHA-256, which are exactly what submit_game_version expects.
// Same rules as the server (private.validate_manifest) and the player (web/play/js/package.js).
import { readFileSync, writeFileSync, mkdirSync, readdirSync, statSync, copyFileSync } from 'node:fs';
import { join, relative, basename, resolve, dirname } from 'node:path';
import { deflateRawSync } from 'node:zlib';
import { createHash } from 'node:crypto';
import { fileURLToPath, pathToFileURL } from 'node:url';

const root = resolve(dirname(fileURLToPath(import.meta.url)), '..');
// the same allow-list the player and BLOXA Studio use
const { validateLogic } = await import(pathToFileURL(join(root, 'web', 'play', 'js', 'schema.js')).href);
const src = process.argv[2] && resolve(process.argv[2]);
if (!src) { console.error('usage: node scripts/pack-game.mjs <game-folder>'); process.exit(2); }

const ALLOWED = [
  /^manifest\.json$/,
  /^scenes\/[A-Za-z0-9_-]{1,64}\.json$/,
  /^(textures|audio|models)\/[A-Za-z0-9_./-]{1,120}\.(png|webp|ogg|glb)$/,
];
const errors = [];
const fail = (m) => errors.push(m);

// ---- collect files ------------------------------------------------------------------
const files = [];
(function walk(dir) {
  for (const name of readdirSync(dir)) {
    const full = join(dir, name);
    if (statSync(full).isDirectory()) walk(full);
    else files.push(relative(src, full).split('\\').join('/'));
  }
})(src);
for (const f of files) if (!ALLOWED.some((r) => r.test(f)) || f.includes('..')) fail(`file not allowed in a package: ${f}`);

// ---- manifest -------------------------------------------------------------------------
let manifest;
try { manifest = JSON.parse(readFileSync(join(src, 'manifest.json'), 'utf8')); } catch (e) { fail(`manifest.json: ${e.message}`); }
if (manifest) {
  const known = new Set(['format', 'format_version', 'runtime', 'entry_scene', 'title', 'max_players', 'assets']);
  for (const k of Object.keys(manifest)) if (!known.has(k)) fail(`manifest: unknown key "${k}"`);
  if (manifest.format !== 'bloxa-package') fail('manifest.format must be "bloxa-package"');
  if (manifest.format_version !== '1') fail('manifest.format_version must be "1"');
  if (manifest.runtime !== 'bloxa-scene-v1') fail('manifest.runtime must be "bloxa-scene-v1"');
  if (!/^scenes\/[A-Za-z0-9_-]{1,64}\.json$/.test(manifest.entry_scene || '')) fail('manifest.entry_scene must be scenes/<name>.json');
  if (typeof manifest.title !== 'string' || manifest.title.length < 3 || manifest.title.length > 60) fail('manifest.title must be 3–60 chars');
  if (manifest.max_players !== undefined && !(Number.isInteger(manifest.max_players) && manifest.max_players >= 1 && manifest.max_players <= 8)) fail('manifest.max_players must be 1-8');
  for (const a of manifest.assets || []) if (!files.includes(a)) fail(`manifest.assets lists missing file ${a}`);
}

// ---- scene ------------------------------------------------------------------------------
let scene;
if (manifest?.entry_scene) {
  try { scene = JSON.parse(readFileSync(join(src, manifest.entry_scene), 'utf8')); } catch (e) { fail(`${manifest.entry_scene}: ${e.message}`); }
}
const vec = (v, n) => Array.isArray(v) && v.length === n && v.every((x) => typeof x === 'number' && Number.isFinite(x));
if (scene) {
  if (scene.format !== 'bloxa-scene' || scene.format_version !== '1') fail('scene: format must be bloxa-scene v1');
  if ('scripts' in scene || 'script' in scene) fail('scene: scripts are not allowed');
  if (!Array.isArray(scene.blocks) || scene.blocks.length > 5000) fail('scene: blocks must have at most 5000 items');
  else if (!scene.blocks.length && !(scene.objects || []).length) fail('scene: the game is empty');
  (scene.blocks || []).forEach((b, i) => {
    if (!vec(b.pos, 3) || !vec(b.size, 3) || typeof b.material !== 'string') fail(`scene: block #${i} malformed`);
    else if (b.size.some((s) => s <= 0 || s > 400)) fail(`scene: block #${i} size out of range`);
  });
  const weapons = scene.weapons || {};
  const types = scene.enemy_types || {};
  if (!scene.player || !vec(scene.player.spawn, 3)) fail('scene: player.spawn missing');
  for (const id of scene.player?.loadout || []) if (!weapons[id]) fail(`scene: loadout weapon "${id}" not defined`);
  for (const [id, w] of Object.entries(weapons)) {
    for (const k of ['name', 'mode', 'damage', 'rpm', 'magazine', 'reserve', 'reload']) if (w[k] === undefined) fail(`scene: weapon ${id} missing ${k}`);
    if (!['auto', 'semi', 'bolt'].includes(w.mode)) fail(`scene: weapon ${id} mode must be auto|semi|bolt`);
  }
  if ((scene.enemies || []).length > 200) fail('scene: max 200 enemies');
  (scene.enemies || []).forEach((e, i) => { if (!types[e.type]) fail(`scene: enemy #${i} unknown type ${e.type}`); if (!vec(e.pos, 3)) fail(`scene: enemy #${i} pos`); });
  (scene.pickups || []).forEach((p, i) => {
    if (!['health', 'ammo', 'weapon'].includes(p.kind) || !vec(p.pos, 3)) fail(`scene: pickup #${i} malformed`);
    if (p.kind === 'weapon' && !weapons[p.weapon]) fail(`scene: pickup #${i} unknown weapon`);
  });
  try { validateLogic(scene, (m) => { throw new Error(m); }); } catch (e) { fail(`scene: ${e.message}`); }
}

if (errors.length) {
  console.error(`✗ ${basename(src)} is not a valid BLOXA package:\n  - ${errors.join('\n  - ')}`);
  process.exit(1);
}

// ---- write ZIP (deflate) --------------------------------------------------------------------
const CRC = new Int32Array(256).map((_, n) => { let c = n; for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1; return c; });
const crc32 = (buf) => { let c = -1; for (const b of buf) c = CRC[(c ^ b) & 0xff] ^ (c >>> 8); return (c ^ -1) >>> 0; };
const locals = [], centrals = [];
let offset = 0;
const DOS_TIME = 0, DOS_DATE = (2026 - 1980) << 9 | 12 << 5 | 1; // fixed timestamp => reproducible hash
for (const name of files.sort()) {
  const data = readFileSync(join(src, name));
  const comp = deflateRawSync(data, { level: 9 });
  const nameBuf = Buffer.from(name, 'utf8');
  const crc = crc32(data);
  const lh = Buffer.alloc(30);
  lh.writeUInt32LE(0x04034b50, 0); lh.writeUInt16LE(20, 4); lh.writeUInt16LE(0x0800, 6); lh.writeUInt16LE(8, 8);
  lh.writeUInt16LE(DOS_TIME, 10); lh.writeUInt16LE(DOS_DATE, 12); lh.writeUInt32LE(crc, 14);
  lh.writeUInt32LE(comp.length, 18); lh.writeUInt32LE(data.length, 22); lh.writeUInt16LE(nameBuf.length, 26); lh.writeUInt16LE(0, 28);
  locals.push(lh, nameBuf, comp);
  const ch = Buffer.alloc(46);
  ch.writeUInt32LE(0x02014b50, 0); ch.writeUInt16LE(20, 4); ch.writeUInt16LE(20, 6); ch.writeUInt16LE(0x0800, 8); ch.writeUInt16LE(8, 10);
  ch.writeUInt16LE(DOS_TIME, 12); ch.writeUInt16LE(DOS_DATE, 14); ch.writeUInt32LE(crc, 16); ch.writeUInt32LE(comp.length, 20);
  ch.writeUInt32LE(data.length, 24); ch.writeUInt16LE(nameBuf.length, 28); ch.writeUInt32LE(offset, 42);
  centrals.push(ch, nameBuf);
  offset += 30 + nameBuf.length + comp.length;
}
const cdSize = centrals.reduce((a, b) => a + b.length, 0);
const end = Buffer.alloc(22);
end.writeUInt32LE(0x06054b50, 0); end.writeUInt16LE(files.length, 8); end.writeUInt16LE(files.length, 10);
end.writeUInt32LE(cdSize, 12); end.writeUInt32LE(offset, 16);
const zip = Buffer.concat([...locals, ...centrals, end]);

const name = `${basename(src)}.bloxa`;
const outDir = join(root, 'dist', 'games');
mkdirSync(outDir, { recursive: true });
const out = join(outDir, name);
writeFileSync(out, zip);
const webDir = join(root, 'web', 'play', 'games');
mkdirSync(webDir, { recursive: true });
copyFileSync(out, join(webDir, name));

console.log(`✓ ${manifest.title}`);
console.log(`  files   : ${files.length} (${files.join(', ')})`);
console.log(`  blocks  : ${scene.blocks.length}, enemies: ${(scene.enemies || []).length}, pickups: ${(scene.pickups || []).length}`);
console.log(`  package : ${relative(root, out)}  (${zip.length} bytes)`);
console.log(`  sha256  : ${createHash('sha256').update(zip).digest('hex')}`);
console.log(`  web copy: ${relative(root, join(webDir, name))}`);
