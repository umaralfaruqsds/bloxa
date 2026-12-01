// The allow-listed vocabulary of BLOXA games (objects + "Ketika… maka…" rules).
// Shared by the player, BLOXA Studio and scripts/pack-game.mjs. Rules are DATA: nothing here is executable.

export const OBJECT_TYPES = [
  'block', 'stairs', 'spawn', 'checkpoint', 'finish', 'coin', 'hazard', 'door', 'mover', 'trampoline',
  'enemy', 'weapon', 'health', 'ammo', 'light', 'sign',
];

// event -> required params
export const EVENTS = {
  start: [],
  touch: ['target'],
  coins_at_least: ['count'],
  score_at_least: ['count'],
  enemies_cleared: [],
  timer_done: [],
  player_died: [],
};

// action -> required params (optional ones are allowed too, see ACTION_OPTIONAL)
export const ACTIONS = {
  win: [], lose: [], kill: [], respawn: [],
  add_score: ['amount'], add_coins: ['amount'],
  open: ['target'], close: ['target'], show: ['target'], hide: ['target'],
  message: ['text'], start_timer: ['seconds'], sound: ['sound'],
};
export const ACTION_OPTIONAL = { win: ['text'], lose: ['text'], message: ['seconds'] };

export const SOUNDS = ['coin', 'win', 'lose', 'alarm', 'jump', 'click'];
export const MATERIALS = ['concrete', 'asphalt', 'brick', 'wood', 'metal', 'container', 'roof', 'sandbag', 'dirt', 'paint', 'hazard', 'lamp', 'glass', 'water', 'grass', 'lava', 'ice'];

export const LIMITS = { objects: 3000, rules: 300, actions: 10, text: 140 };

const isVec = (v, n) => Array.isArray(v) && v.length === n && v.every((x) => typeof x === 'number' && Number.isFinite(x));
const ID = /^[A-Za-z0-9_-]{1,40}$/;

/** Validates scene.objects / scene.rules. Calls fail(message) (which must throw) on the first problem. */
export function validateLogic(s, fail) {
  const objects = s.objects || [];
  const rules = s.rules || [];
  if (!Array.isArray(objects) || objects.length > LIMITS.objects) fail(`objects harus maksimal ${LIMITS.objects}`);
  if (!Array.isArray(rules) || rules.length > LIMITS.rules) fail(`rules harus maksimal ${LIMITS.rules}`);
  const ids = new Set((s.blocks || []).filter((b) => b.id).map((b) => b.id));
  objects.forEach((o, i) => {
    if (!o || typeof o !== 'object') fail(`object #${i}`);
    if (!OBJECT_TYPES.includes(o.type)) fail(`object #${i}: tipe "${o.type}" tidak dikenal`);
    if (typeof o.id !== 'string' || !ID.test(o.id)) fail(`object #${i}: id tidak valid`);
    if (ids.has(o.id)) fail(`object #${i}: id "${o.id}" dipakai dua kali`);
    ids.add(o.id);
    if (!isVec(o.pos, 3)) fail(`object #${i}: pos`);
    if (o.size !== undefined && (!isVec(o.size, 3) || o.size.some((v) => v <= 0 || v > 400))) fail(`object #${i}: size`);
    if (o.move !== undefined && (!isVec(o.move, 3) || o.move.some((v) => Math.abs(v) > 200))) fail(`object #${i}: move`);
    if (o.text !== undefined && (typeof o.text !== 'string' || o.text.length > LIMITS.text)) fail(`object #${i}: text`);
    if ('script' in o || 'scripts' in o || 'code' in o) fail(`object #${i}: kode tidak diizinkan`);
  });
  rules.forEach((r, i) => {
    const w = r && r.when;
    if (!w || !(w.event in EVENTS)) fail(`aturan #${i + 1}: "ketika" tidak dikenal`);
    for (const p of EVENTS[w.event]) {
      if (w[p] === undefined) fail(`aturan #${i + 1}: "${p}" belum diisi`);
    }
    if (w.target !== undefined && !ids.has(w.target)) fail(`aturan #${i + 1}: benda "${w.target}" tidak ada`);
    if (w.count !== undefined && !(Number.isInteger(w.count) && w.count >= 0 && w.count <= 100000)) fail(`aturan #${i + 1}: jumlah`);
    if (!Array.isArray(r.do) || r.do.length === 0 || r.do.length > LIMITS.actions) fail(`aturan #${i + 1}: "maka" harus 1–${LIMITS.actions} aksi`);
    r.do.forEach((a, j) => {
      const where = `aturan #${i + 1}, aksi #${j + 1}`;
      if (!a || !(a.action in ACTIONS)) fail(`${where}: aksi tidak dikenal`);
      for (const p of ACTIONS[a.action]) if (a[p] === undefined) fail(`${where}: "${p}" belum diisi`);
      if (a.target !== undefined && !ids.has(a.target)) fail(`${where}: benda "${a.target}" tidak ada`);
      if (a.text !== undefined && (typeof a.text !== 'string' || a.text.length > LIMITS.text)) fail(`${where}: teks terlalu panjang`);
      if (a.amount !== undefined && !(Number.isFinite(a.amount) && Math.abs(a.amount) <= 1e6)) fail(`${where}: jumlah`);
      if (a.seconds !== undefined && !(Number.isFinite(a.seconds) && a.seconds > 0 && a.seconds <= 3600)) fail(`${where}: detik`);
      if (a.sound !== undefined && !SOUNDS.includes(a.sound)) fail(`${where}: suara tidak dikenal`);
    });
  });
  if (s.player && s.player.on_death !== undefined && !['lose', 'respawn'].includes(s.player.on_death)) fail('player.on_death');
}
