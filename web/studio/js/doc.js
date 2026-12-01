// The Studio project: objects + rules + world settings, with undo/redo and conversion to/from .bloxa scenes.
import { CATALOG, SKIES, DEFAULT_WEAPONS, DEFAULT_ENEMIES } from './catalog.js';
import { sizeOf } from '../../play/js/logic.js';

const clone = (x) => JSON.parse(JSON.stringify(x));
const POINT_TYPES = new Set(['enemy', 'weapon', 'health', 'ammo']); // pos = feet, not centre

export function isPointType(type) { return POINT_TYPES.has(type); }

export function blankProject() {
  return {
    name: 'Game Baruku',
    description: '',
    goal: '',
    sky: 'siang',
    onDeath: 'respawn',
    loadout: [],
    objects: [
      { id: 'lantai1', type: 'block', name: 'Lantai utama', pos: [0, -0.5, 0], size: [40, 1, 40], material: 'grass', color: '#ffffff' },
      { id: 'mulai1', type: 'spawn', name: 'Titik mulai', pos: [0, 0.5, 8], size: [1, 1, 1], yaw: 0 },
    ],
    rules: [],
    variables: [],
    looseBlocks: [],
    nextId: 1,
    gameId: null,
  };
}

export class Doc {
  constructor(project) {
    this.p = project || blankProject();
    this.undoStack = [];
    this.redoStack = [];
    this.listeners = new Set();
    this.saved = JSON.stringify(this.p);
  }

  on(fn) { this.listeners.add(fn); }
  emit(kind) { for (const fn of this.listeners) fn(kind); }

  get objects() { return this.p.objects; }
  get rules() { return this.p.rules; }
  get(id) { return this.p.objects.find((o) => o.id === id); }

  /** Call BEFORE changing the project; records an undo point. */
  snapshot() {
    this.undoStack.push(JSON.stringify(this.p));
    if (this.undoStack.length > 120) this.undoStack.shift();
    this.redoStack.length = 0;
  }
  changed(kind = 'change') { this.emit(kind); }

  undo() {
    if (!this.undoStack.length) return false;
    this.redoStack.push(JSON.stringify(this.p));
    this.p = JSON.parse(this.undoStack.pop());
    this.emit('reload');
    return true;
  }
  redo() {
    if (!this.redoStack.length) return false;
    this.undoStack.push(JSON.stringify(this.p));
    this.p = JSON.parse(this.redoStack.pop());
    this.emit('reload');
    return true;
  }

  newId(type) {
    const used = new Set(this.p.objects.map((o) => o.id));
    let id;
    do { id = `${type}${this.p.nextId++}`; } while (used.has(id));
    return id;
  }
  newRuleId() {
    const used = new Set(this.p.rules.map((r) => r.id));
    let id;
    do { id = `r${this.p.nextId++}`; } while (used.has(id));
    return id;
  }

  /** Adds an object from a catalog entry at pos; returns it. Adds the entry's friendly default rule. */
  add(entry, pos) {
    this.snapshot();
    if (entry.single) this.p.objects = this.p.objects.filter((o) => o.type !== entry.type);
    const o = { id: this.newId(entry.key || entry.type), type: entry.type, name: '', pos: pos.map((v) => Math.round(v * 100) / 100), ...clone(entry.props) };
    this.p.objects.push(o);
    let rule = null;
    if (entry.rule) {
      rule = { id: this.newRuleId(), ...entry.rule(o.id) };
      this.p.rules.push(rule);
    }
    this.emit('change');
    return { object: o, rule };
  }

  update(id, patch, record = true) {
    const o = this.get(id);
    if (!o) return;
    if (record) this.snapshot();
    Object.assign(o, patch);
    for (const k of Object.keys(patch)) if (patch[k] === undefined) delete o[k];
    this.emit('change');
  }

  remove(id) {
    this.snapshot();
    this.p.objects = this.p.objects.filter((o) => o.id !== id);
    // drop rules that depend on it
    this.p.rules = this.p.rules
      .filter((r) => r.when.target !== id)
      .map((r) => ({ ...r, do: r.do.filter((a) => a.target !== id) }))
      .filter((r) => r.do.length);
    this.emit('change');
  }

  duplicate(id) {
    const o = this.get(id);
    if (!o) return null;
    this.snapshot();
    const c = clone(o);
    c.id = this.newId(o.type);
    c.name = o.name ? `${o.name} (salinan)` : '';
    const s = sizeOf(o);
    c.pos = [o.pos[0] + Math.max(1, s[0]), o.pos[1], o.pos[2]];
    this.p.objects.push(c);
    this.emit('change');
    return c;
  }

  setRule(rule) {
    this.snapshot();
    const i = this.p.rules.findIndex((r) => r.id === rule.id);
    if (i >= 0) this.p.rules[i] = rule; else this.p.rules.push(rule);
    this.emit('change');
  }

  removeRule(rid) {
    this.snapshot();
    this.p.rules = this.p.rules.filter((r) => r.id !== rid);
    this.emit('change');
  }

  // ---- several objects at once (multi-select, groups, custom objects) -------------------------
  updateMany(patches, record = true) {
    if (record) this.snapshot();
    for (const [id, patch] of Object.entries(patches)) {
      const o = this.get(id);
      if (!o) continue;
      Object.assign(o, patch);
      for (const k of Object.keys(patch)) if (patch[k] === undefined) delete o[k];
    }
    this.emit('change');
  }

  removeMany(ids) {
    const set = new Set(ids);
    this.snapshot();
    this.p.objects = this.p.objects.filter((o) => !set.has(o.id));
    this.p.rules = this.p.rules
      .filter((r) => !set.has(r.when.target))
      .map((r) => ({ ...r, do: r.do.filter((a) => !set.has(a.target)) }))
      .filter((r) => r.do.length);
    this.emit('change');
  }

  newGroupId() {
    const used = new Set(this.p.objects.map((o) => o.group).filter(Boolean));
    let g;
    do { g = `grup${this.p.nextId++}`; } while (used.has(g));
    return g;
  }

  /** Copies the objects (keeping them together as a new group when there are several). Returns the new ids. */
  duplicateMany(ids) {
    const src = ids.map((id) => this.get(id)).filter(Boolean);
    if (!src.length) return [];
    this.snapshot();
    const group = src.length > 1 ? this.newGroupId() : undefined;
    const minX = Math.min(...src.map((o) => o.pos[0] - sizeOf(o)[0] / 2));
    const maxX = Math.max(...src.map((o) => o.pos[0] + sizeOf(o)[0] / 2));
    const shift = Math.max(1, Math.ceil(maxX - minX + 1));
    const out = [];
    for (const o of src) {
      const c = clone(o);
      c.id = this.newId(o.type);
      c.pos = [o.pos[0] + shift, o.pos[1], o.pos[2]];
      if (group) c.group = group; else delete c.group;
      this.p.objects.push(c);
      out.push(c.id);
    }
    this.emit('change');
    return out;
  }

  groupIds(ids) {
    const g = this.newGroupId();
    this.updateMany(Object.fromEntries(ids.map((id) => [id, { group: g }])));
    return g;
  }

  ungroup(ids) { this.updateMany(Object.fromEntries(ids.map((id) => [id, { group: undefined }]))); }

  /** A reusable custom object ("benda buatan") from these objects, stored relative to their bottom centre. */
  static makePrefab(objects, name) {
    const minX = Math.min(...objects.map((o) => o.pos[0] - sizeOf(o)[0] / 2)), maxX = Math.max(...objects.map((o) => o.pos[0] + sizeOf(o)[0] / 2));
    const minZ = Math.min(...objects.map((o) => o.pos[2] - sizeOf(o)[2] / 2)), maxZ = Math.max(...objects.map((o) => o.pos[2] + sizeOf(o)[2] / 2));
    const minY = Math.min(...objects.map((o) => (isPointType(o.type) ? o.pos[1] : o.pos[1] - sizeOf(o)[1] / 2)));
    const maxY = Math.max(...objects.map((o) => o.pos[1] + sizeOf(o)[1] / 2));
    const cx = (minX + maxX) / 2, cz = (minZ + maxZ) / 2;
    const parts = objects.filter((o) => o.type !== 'spawn').map((o) => {
      const c = clone(o);
      delete c.id; delete c.group;
      c.pos = [+(o.pos[0] - cx).toFixed(3), +(o.pos[1] - minY).toFixed(3), +(o.pos[2] - cz).toFixed(3)];
      return c;
    });
    return { id: `bb${Date.now().toString(36)}`, name: (name || 'Benda buatanku').slice(0, 30), size: [maxX - minX, maxY - minY, maxZ - minZ].map((v) => +Math.max(0.2, v).toFixed(2)), parts };
  }

  /** Places a custom object with its bottom centre at pos; returns the new ids (one group). */
  placePrefab(prefab, pos) {
    this.snapshot();
    const group = prefab.parts.length > 1 ? this.newGroupId() : undefined;
    const ids = [];
    for (const part of prefab.parts) {
      const o = clone(part);
      o.id = this.newId(o.type);
      o.pos = [+(pos[0] + part.pos[0]).toFixed(3), +(pos[1] + part.pos[1]).toFixed(3), +(pos[2] + part.pos[2]).toFixed(3)];
      if (group) o.group = group;
      this.p.objects.push(o);
      ids.push(o.id);
    }
    this.emit('change');
    return ids;
  }

  setVariables(list) {
    this.snapshot();
    this.p.variables = list;
    this.emit('change');
  }

  setWorld(patch) {
    this.snapshot();
    Object.assign(this.p, patch);
    this.emit('world');
  }

  // ---- conversion -------------------------------------------------------------------
  manifest() {
    let title = (this.p.name || 'Game Baruku').trim().slice(0, 60);
    if (title.length < 3) title = `${title} BLOXA`.slice(0, 60);
    const maxPlayers = Math.max(1, Math.min(8, Math.round(this.p.maxPlayers || 1)));
    return { format: 'bloxa-package', format_version: '1', runtime: 'bloxa-scene-v1', entry_scene: 'scenes/main.json', title, max_players: maxPlayers };
  }

  toScene() {
    const p = this.p;
    const objects = clone(p.objects).map((o) => { if (!o.name) delete o.name; return o; });
    const usedWeapons = new Set([...(p.loadout || []), ...objects.filter((o) => o.type === 'weapon').map((o) => o.weapon)]);
    const usedEnemies = new Set(objects.filter((o) => o.type === 'enemy').map((o) => o.enemy || 'rifleman'));
    const weapons = {};
    for (const w of usedWeapons) { const d = (p.weapons || {})[w] || DEFAULT_WEAPONS[w]; if (d) weapons[w] = d; }
    const enemyTypes = {};
    for (const e of usedEnemies) { const d = (p.enemyTypes || {})[e] || DEFAULT_ENEMIES[e]; if (d) enemyTypes[e] = d; }
    // bounds = everything + margin (also the AI navigation area)
    let x0 = -20, z0 = -20, x1 = 20, z1 = 20;
    for (const o of objects) {
      const s = sizeOf(o);
      x0 = Math.min(x0, o.pos[0] - s[0] / 2 - 4); x1 = Math.max(x1, o.pos[0] + s[0] / 2 + 4);
      z0 = Math.min(z0, o.pos[2] - s[2] / 2 - 4); z1 = Math.max(z1, o.pos[2] + s[2] / 2 + 4);
    }
    const env = clone(p.customEnv || (SKIES[p.sky] || SKIES.siang).env);
    env.bounds = [Math.floor(x0), Math.floor(z0), Math.ceil(x1), Math.ceil(z1)].map((v) => Math.max(-400, Math.min(400, v)));
    const spawnObj = objects.find((o) => o.type === 'spawn');
    const hasWinRule = p.rules.some((r) => r.do.some((a) => a.action === 'win'));
    const scene = {
      format: 'bloxa-scene',
      format_version: '1',
      name: p.name || 'Game Baruku',
      genre: 'studio',
      description: p.description || '',
      environment: env,
      blocks: [],
      objects,
      rules: clone(p.rules),
      player: {
        spawn: spawnObj ? [spawnObj.pos[0], spawnObj.pos[1] - 0.5, spawnObj.pos[2]] : [0, 0, 0],
        yaw: spawnObj ? spawnObj.yaw || 0 : 0,
        health: 100,
        regen: { delay: 5, rate: 7 },
        on_death: p.onDeath === 'lose' ? 'lose' : 'respawn',
        loadout: [...(p.loadout || [])].filter((w) => weapons[w]),
      },
      objective: {
        type: !hasWinRule && usedEnemies.size ? 'eliminate_all' : 'rules',
        title: p.goal || p.name || 'Main',
        brief: p.description || '',
      },
    };
    const vars = (p.variables || []).filter((v) => v && v.name);
    if (vars.length) scene.variables = vars.map((v) => ({ name: v.name, value: +v.value || 0, ...(v.show ? { show: true } : {}) }));
    // Studio-only layout of block stacks is kept out of the game data
    scene.rules = scene.rules.filter((r) => r.do && r.do.length).map((r) => { const c = { ...r }; delete c.ui; return c; });
    if (Object.keys(weapons).length) scene.weapons = weapons;
    if (Object.keys(enemyTypes).length) scene.enemy_types = enemyTypes;
    for (const [k, v] of Object.entries(p.extra || {})) scene[k] = v; // classic data we keep as-is
    return scene;
  }

  static fromScene(scene, manifest) {
    const p = blankProject();
    p.objects = [];
    p.name = manifest?.title || scene.name || 'Game';
    p.maxPlayers = manifest?.max_players || 1;
    p.description = scene.description || '';
    p.goal = scene.objective?.title || '';
    p.onDeath = scene.player?.on_death === 'respawn' ? 'respawn' : 'lose';
    p.loadout = [...(scene.player?.loadout || [])];
    p.weapons = scene.weapons || {};
    p.enemyTypes = scene.enemy_types || {};
    p.customEnv = scene.environment ? clone(scene.environment) : null;
    if (p.customEnv) delete p.customEnv.bounds;
    p.sky = 'custom';
    let n = 0;
    const id = (t) => `${t}_${++n}`;
    for (const b of scene.blocks || []) {
      p.objects.push({ id: b.id || id('blok'), type: 'block', pos: b.pos, size: b.size, material: b.material, color: b.color, solid: b.solid === false ? false : undefined, shadow: b.shadow === false ? false : undefined });
    }
    for (const o of scene.objects || []) p.objects.push(clone(o));
    if (!(scene.objects || []).some((o) => o.type === 'spawn') && scene.player?.spawn) {
      const s = scene.player.spawn;
      p.objects.push({ id: id('mulai'), type: 'spawn', pos: [s[0], s[1] + 0.5, s[2]], size: [1, 1, 1], yaw: scene.player.yaw || 0 });
    }
    for (const e of scene.enemies || []) p.objects.push({ id: id('musuh'), type: 'enemy', pos: e.pos, enemy: e.type, yaw: e.yaw || 0, patrol: e.patrol, static: e.static });
    for (const k of scene.pickups || []) {
      if (k.kind === 'weapon') p.objects.push({ id: id('senjata'), type: 'weapon', pos: k.pos, weapon: k.weapon });
      else p.objects.push({ id: id(k.kind), type: k.kind, pos: k.pos, amount: k.amount });
    }
    for (const l of scene.lights || []) p.objects.push({ id: id('lampu'), type: 'light', pos: l.pos, color: l.color, intensity: l.intensity, range: l.range });
    p.rules = clone(scene.rules || []);
    p.variables = clone(scene.variables || []);
    // keep an "all enemies defeated -> win" behaviour for classic shooter scenes
    if (scene.objective?.type === 'eliminate_all' && !p.rules.some((r) => r.when.event === 'enemies_cleared')) {
      p.rules.push({ id: 'r_menang', when: { event: 'enemies_cleared' }, do: [{ action: 'win' }] });
    }
    for (const o of p.objects) for (const k of Object.keys(o)) if (o[k] === undefined) delete o[k];
    p.nextId = p.objects.length + p.rules.length + 1;
    return p;
  }

  get dirty() { return JSON.stringify(this.p) !== this.saved; }
  markSaved() { this.saved = JSON.stringify(this.p); }
}

export { CATALOG };
