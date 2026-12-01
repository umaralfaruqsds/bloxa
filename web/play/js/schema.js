// The allow-listed vocabulary of BLOXA games (objects + "Ketika… maka…" rules + visual blocks).
// Shared by the player, BLOXA Studio and scripts/pack-game.mjs. Rules are DATA interpreted by the engine:
// there is no scripting language and nothing in a package is executable.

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
  every: ['seconds'],
};

// action -> required params (optional ones in ACTION_OPTIONAL)
export const ACTIONS = {
  win: [], lose: [], kill: [], respawn: [],
  add_score: ['amount'], add_coins: ['amount'],
  open: ['target'], close: ['target'], show: ['target'], hide: ['target'],
  message: ['text'], start_timer: ['seconds'], sound: ['sound'],
  // stage 3 (visual blocks)
  if: ['cond'], repeat: ['times'], wait: ['seconds'],
  set_var: ['name', 'value'], change_var: ['name', 'amount'],
  move_by: ['target', 'by'], teleport: ['target'],
};
export const ACTION_OPTIONAL = { win: ['text'], lose: ['text'], message: ['seconds'], move_by: ['seconds'] };
export const CONTROL = new Set(['if', 'repeat', 'wait']);

export const COND_KINDS = ['compare', 'touching'];
export const COMPARE_LEFT = ['var', 'coins', 'score', 'health', 'timer'];
export const OPS = ['>=', '>', '==', '!=', '<', '<='];

export const SOUNDS = ['coin', 'win', 'lose', 'alarm', 'jump', 'click'];
export const MATERIALS = ['concrete', 'asphalt', 'brick', 'wood', 'metal', 'container', 'roof', 'sandbag', 'dirt', 'paint', 'hazard', 'lamp', 'glass', 'water', 'grass', 'lava', 'ice'];

export const LIMITS = { objects: 3000, rules: 300, actions: 10, text: 140, depth: 6, treeActions: 200, repeat: 100, variables: 50, perFrame: 2000, threads: 64 };
export const VAR_NAME = /^[A-Za-z0-9_][A-Za-z0-9_ ]{0,23}$/;

const isVec = (v, n) => Array.isArray(v) && v.length === n && v.every((x) => typeof x === 'number' && Number.isFinite(x));
const ID = /^[A-Za-z0-9_-]{1,40}$/;
const num = (v, lim = 1e6) => typeof v === 'number' && Number.isFinite(v) && Math.abs(v) <= lim;

/** Validates scene.objects / scene.rules / scene.variables. Calls fail(message) (which must throw) on the first problem. */
export function validateLogic(s, fail) {
  const objects = s.objects || [];
  const rules = s.rules || [];
  const variables = s.variables || [];
  if (!Array.isArray(objects) || objects.length > LIMITS.objects) fail(`objects harus maksimal ${LIMITS.objects}`);
  if (!Array.isArray(rules) || rules.length > LIMITS.rules) fail(`rules harus maksimal ${LIMITS.rules}`);
  if (!Array.isArray(variables) || variables.length > LIMITS.variables) fail(`variabel maksimal ${LIMITS.variables}`);
  const vars = new Set();
  variables.forEach((v, i) => {
    if (!v || typeof v.name !== 'string' || !VAR_NAME.test(v.name)) fail(`variabel #${i + 1}: nama tidak valid`);
    if (vars.has(v.name)) fail(`variabel "${v.name}" dobel`);
    if (v.value !== undefined && !num(v.value)) fail(`variabel "${v.name}": nilai awal`);
    vars.add(v.name);
  });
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

  const checkCond = (c, where) => {
    if (!c || !COND_KINDS.includes(c.kind)) fail(`${where}: syarat tidak dikenal`);
    if (c.kind === 'touching') { if (!ids.has(c.target)) fail(`${where}: benda "${c.target}" tidak ada`); return; }
    if (!COMPARE_LEFT.includes(c.left)) fail(`${where}: syarat`);
    if (c.left === 'var' && !vars.has(c.name)) fail(`${where}: variabel "${c.name}" belum dibuat`);
    if (!OPS.includes(c.op)) fail(`${where}: pembanding`);
    if (!num(c.value)) fail(`${where}: angka`);
  };

  let count = 0;
  const checkActions = (list, where, depth) => {
    if (!Array.isArray(list)) fail(`${where}: daftar aksi`);
    if (depth > LIMITS.depth) fail(`${where}: blok bertingkat terlalu dalam (maks ${LIMITS.depth})`);
    list.forEach((a, j) => {
      const at = `${where}, aksi #${j + 1}`;
      if (++count > LIMITS.treeActions) fail(`${where}: terlalu banyak aksi (maks ${LIMITS.treeActions})`);
      if (!a || !(a.action in ACTIONS)) fail(`${at}: aksi tidak dikenal`);
      for (const p of ACTIONS[a.action]) if (a[p] === undefined) fail(`${at}: "${p}" belum diisi`);
      if (a.target !== undefined && !ids.has(a.target)) fail(`${at}: benda "${a.target}" tidak ada`);
      if (a.text !== undefined && (typeof a.text !== 'string' || a.text.length > LIMITS.text)) fail(`${at}: teks terlalu panjang`);
      if (a.amount !== undefined && !num(a.amount)) fail(`${at}: jumlah`);
      if (a.value !== undefined && !num(a.value)) fail(`${at}: nilai`);
      if (a.seconds !== undefined) {
        const s2 = a.seconds;
        const ok = num(s2, 3600) && (a.action === 'wait' ? s2 >= 0.1 && s2 <= 600 : a.action === 'move_by' ? s2 >= 0 && s2 <= 600 : s2 > 0);
        if (!ok) fail(`${at}: detik`);
      }
      if (a.sound !== undefined && !SOUNDS.includes(a.sound)) fail(`${at}: suara tidak dikenal`);
      if (a.name !== undefined && !vars.has(a.name)) fail(`${at}: variabel "${a.name}" belum dibuat`);
      if (a.by !== undefined && (!isVec(a.by, 3) || a.by.some((v) => Math.abs(v) > 200))) fail(`${at}: arah gerak`);
      if (a.action === 'repeat' && !(Number.isInteger(a.times) && a.times >= 1 && a.times <= LIMITS.repeat)) fail(`${at}: ulangi 1–${LIMITS.repeat} kali`);
      if (a.action === 'if') {
        checkCond(a.cond, at);
        checkActions(a.then || [], `${at} (maka)`, depth + 1);
        checkActions(a.else || [], `${at} (lainnya)`, depth + 1);
      }
      if (a.action === 'repeat') checkActions(a.do || [], `${at} (ulangi)`, depth + 1);
    });
  };

  rules.forEach((r, i) => {
    const w = r && r.when;
    const where = `aturan #${i + 1}`;
    if (!w || !(w.event in EVENTS)) fail(`${where}: "ketika" tidak dikenal`);
    for (const p of EVENTS[w.event]) if (w[p] === undefined) fail(`${where}: "${p}" belum diisi`);
    if (w.target !== undefined && !ids.has(w.target)) fail(`${where}: benda "${w.target}" tidak ada`);
    if (w.count !== undefined && !(Number.isInteger(w.count) && w.count >= 0 && w.count <= 100000)) fail(`${where}: jumlah`);
    if (w.event === 'every' && !(num(w.seconds, 3600) && w.seconds >= 0.5)) fail(`${where}: "setiap" minimal 0.5 detik`);
    const plain = Array.isArray(r.do) && r.do.every((a) => a && !CONTROL.has(a.action));
    if (!Array.isArray(r.do) || r.do.length === 0) fail(`${where}: "maka" belum ada aksinya`);
    if (plain && r.do.length > LIMITS.actions && !r.blocks) fail(`${where}: "maka" maksimal ${LIMITS.actions} aksi`);
    count = 0;
    checkActions(r.do, where, 1);
  });
  if (s.player && s.player.on_death !== undefined && !['lose', 'respawn'].includes(s.player.on_death)) fail('player.on_death');
}

/** Every object id a rule list refers to (events, actions, nested blocks, conditions). */
export function referencedIds(rules) {
  const out = new Set();
  const walk = (list) => {
    for (const a of list || []) {
      if (a.target) out.add(a.target);
      if (a.cond && a.cond.target) out.add(a.cond.target);
      walk(a.then); walk(a.else); walk(a.do);
    }
  };
  for (const r of rules || []) { if (r.when && r.when.target) out.add(r.when.target); walk(r.do); }
  return out;
}
