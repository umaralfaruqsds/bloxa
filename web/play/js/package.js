// BLOXA package loader: reads a .bloxa (ZIP) and validates it exactly like the platform rules
// (shared/contracts/games/game-package-manifest.schema.json + private.validate_manifest).
// Packages are DATA ONLY. Nothing inside a package is ever executed.
import { validateLogic } from './schema.js';

const MAX_FILE = 32 * 1024 * 1024;
const MAX_TOTAL = 96 * 1024 * 1024;
const ALLOWED_PATHS = [
  /^manifest\.json$/,
  /^scenes\/[A-Za-z0-9_-]{1,64}\.json$/,
  /^(textures|audio|models)\/[A-Za-z0-9_./-]{1,120}\.(png|webp|ogg|glb)$/,
];

export class PackageError extends Error {}

export async function loadPackageFromUrl(url) {
  const res = await fetch(url, { cache: 'no-cache' });
  if (!res.ok) throw new PackageError(`Paket tidak bisa diunduh (${res.status}).`);
  return loadPackageFromBuffer(await res.arrayBuffer());
}

export async function loadPackageFromBuffer(buf) {
  const files = await unzip(buf);
  return openPackage(files);
}

function openPackage(files) {
  for (const name of files.keys()) {
    if (name.startsWith('/') || name.includes('..') || name.includes('\\') || !ALLOWED_PATHS.some((r) => r.test(name))) {
      throw new PackageError(`File tidak diizinkan di dalam paket: ${name}`);
    }
  }
  const manifest = readJson(files, 'manifest.json');
  validateManifest(manifest);
  const scene = readJson(files, manifest.entry_scene);
  validateScene(scene);
  return { manifest, scene, files };
}

function readJson(files, name) {
  const bytes = files.get(name);
  if (!bytes) throw new PackageError(`${name} tidak ditemukan di dalam paket.`);
  try {
    return JSON.parse(new TextDecoder().decode(bytes));
  } catch {
    throw new PackageError(`${name} bukan JSON yang valid.`);
  }
}

export function validateManifest(m) {
  const ok = m && typeof m === 'object' && !Array.isArray(m)
    && m.format === 'bloxa-package' && m.format_version === '1' && m.runtime === 'bloxa-scene-v1'
    && typeof m.entry_scene === 'string' && /^scenes\/[A-Za-z0-9_-]{1,64}\.json$/.test(m.entry_scene)
    && typeof m.title === 'string' && m.title.length >= 3 && m.title.length <= 60
    && !('scripts' in m)
    && (m.max_players === undefined || (Number.isInteger(m.max_players) && m.max_players >= 1 && m.max_players <= 8));
  if (!ok) throw new PackageError('Manifest paket tidak valid (format BLOXA, tanpa script).');
  const known = new Set(['format', 'format_version', 'runtime', 'entry_scene', 'title', 'max_players', 'assets']);
  for (const k of Object.keys(m)) if (!known.has(k)) throw new PackageError(`Kunci manifest tidak dikenal: ${k}`);
}

const isVec = (v, n) => Array.isArray(v) && v.length === n && v.every((x) => typeof x === 'number' && Number.isFinite(x));

export function validateScene(s) {
  const fail = (msg) => { throw new PackageError(`Scene tidak valid: ${msg}`); };
  if (!s || typeof s !== 'object') fail('bukan objek');
  if (s.format !== 'bloxa-scene' || s.format_version !== '1') fail('format harus bloxa-scene versi 1');
  if ('scripts' in s || 'script' in s) fail('script tidak diizinkan');
  if (!Array.isArray(s.blocks) || s.blocks.length > 5000) fail('blocks maksimal 5000 item');
  if (s.blocks.length === 0 && !(s.objects || []).length) fail('game masih kosong');
  s.blocks.forEach((b, i) => {
    if (!isVec(b.pos, 3) || !isVec(b.size, 3) || typeof b.material !== 'string') fail(`block #${i}`);
    if (b.size.some((v) => v <= 0 || v > 400)) fail(`ukuran block #${i}`);
  });
  if (!s.player || !isVec(s.player.spawn, 3)) fail('player.spawn');
  const weapons = s.weapons || {};
  for (const id of s.player.loadout || []) if (!weapons[id]) fail(`senjata "${id}" tidak didefinisikan`);
  const types = s.enemy_types || {};
  if ((s.enemies || []).length > 200) fail('maksimal 200 musuh');
  (s.enemies || []).forEach((e, i) => {
    if (!types[e.type]) fail(`musuh #${i}: tipe "${e.type}" tidak ada`);
    if (!isVec(e.pos, 3)) fail(`musuh #${i}: pos`);
  });
  (s.pickups || []).forEach((p, i) => {
    if (!['health', 'ammo', 'weapon'].includes(p.kind) || !isVec(p.pos, 3)) fail(`pickup #${i}`);
    if (p.kind === 'weapon' && !weapons[p.weapon]) fail(`pickup #${i}: senjata tidak ada`);
  });
  validateLogic(s, fail);
  for (const o of s.objects || []) {
    if (o.type === 'enemy' && !types[o.enemy || 'rifleman']) fail(`musuh "${o.id}": tipe tidak ada`);
    if (o.type === 'weapon' && !weapons[o.weapon]) fail(`senjata "${o.id}" tidak didefinisikan`);
  }
}

// --- minimal ZIP reader (store + deflate via DecompressionStream) ------------------
async function unzip(buf) {
  const dv = new DataView(buf);
  const u8 = new Uint8Array(buf);
  let eocd = -1;
  for (let i = buf.byteLength - 22; i >= Math.max(0, buf.byteLength - 65557); i--) {
    if (dv.getUint32(i, true) === 0x06054b50) { eocd = i; break; }
  }
  if (eocd < 0) throw new PackageError('Bukan file .bloxa (ZIP) yang valid.');
  const count = dv.getUint16(eocd + 10, true);
  let off = dv.getUint32(eocd + 16, true);
  const dec = new TextDecoder();
  const out = new Map();
  let total = 0;
  for (let n = 0; n < count; n++) {
    if (dv.getUint32(off, true) !== 0x02014b50) throw new PackageError('Direktori ZIP rusak.');
    const flags = dv.getUint16(off + 8, true);
    const method = dv.getUint16(off + 10, true);
    const csize = dv.getUint32(off + 20, true);
    const usize = dv.getUint32(off + 24, true);
    const nlen = dv.getUint16(off + 28, true);
    const xlen = dv.getUint16(off + 30, true);
    const clen = dv.getUint16(off + 32, true);
    const lho = dv.getUint32(off + 42, true);
    const name = dec.decode(u8.subarray(off + 46, off + 46 + nlen));
    off += 46 + nlen + xlen + clen;
    if (name.endsWith('/')) continue;
    if (flags & 1) throw new PackageError('Paket terenkripsi tidak didukung.');
    if (usize > MAX_FILE || (total += usize) > MAX_TOTAL) throw new PackageError('Paket terlalu besar.');
    if (dv.getUint32(lho, true) !== 0x04034b50) throw new PackageError('Entri ZIP rusak.');
    const start = lho + 30 + dv.getUint16(lho + 26, true) + dv.getUint16(lho + 28, true);
    const data = u8.subarray(start, start + csize);
    let bytes;
    if (method === 0) bytes = data;
    else if (method === 8) bytes = await inflateRaw(data);
    else throw new PackageError(`Metode kompresi ZIP ${method} tidak didukung.`);
    if (bytes.length !== usize) throw new PackageError(`Ukuran file ${name} tidak cocok.`);
    out.set(name, bytes);
  }
  return out;
}

async function inflateRaw(data) {
  const stream = new Blob([data]).stream().pipeThrough(new DecompressionStream('deflate-raw'));
  return new Uint8Array(await new Response(stream).arrayBuffer());
}
