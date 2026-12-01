// Objects + "Ketika… maka…" rules at runtime. Rules are interpreted from an allow-listed vocabulary
// (see schema.js): there is no code in a package, only data describing what should happen.
import * as THREE from '../vendor/three.module.min.js';
import { referencedIds, LIMITS } from './schema.js';

const DEFAULT_SIZE = {
  block: [2, 2, 2], hazard: [4, 0.4, 4], door: [2, 3, 0.3], mover: [3, 0.4, 3], trampoline: [2, 0.3, 2],
  checkpoint: [1.6, 0.12, 1.6], finish: [3, 0.12, 3], coin: [0.8, 0.8, 0.8], sign: [2.4, 1.2, 0.1], stairs: [2, 2, 4],
};
export const sizeOf = (o) => o.size || DEFAULT_SIZE[o.type] || [1, 1, 1];

/**
 * Turns a scene (as saved by BLOXA Studio) into what the engine runs: static objects are merged into `blocks`,
 * enemies/pickups/lights/spawn go to their classic lists, everything interactive goes to `dynamic`.
 * The source scene is never mutated.
 */
export function expandScene(src) {
  const s = JSON.parse(JSON.stringify(src));
  s.blocks = s.blocks || [];
  s.weapons = s.weapons || {};
  s.enemy_types = s.enemy_types || {};
  s.enemies = s.enemies || [];
  s.pickups = s.pickups || [];
  s.lights = s.lights || [];
  s.player = Object.assign({ spawn: [0, 0, 0] }, s.player || {});
  s.player.loadout = s.player.loadout || [];
  s.rules = s.rules || [];
  s.dynamic = [];
  const targeted = referencedIds(s.rules);
  for (const o of s.objects || []) {
    const size = sizeOf(o);
    switch (o.type) {
      case 'block':
        if (targeted.has(o.id) || o.hidden) s.dynamic.push(o);
        else s.blocks.push({ id: o.id, pos: o.pos, size, material: o.material || 'concrete', color: o.color, solid: o.solid !== false, shadow: o.shadow !== false });
        break;
      case 'stairs': {
        const [w, h, d] = size;
        const n = Math.max(2, Math.round(h / 0.35));
        const rot = ((o.rot || 0) % 360 + 360) % 360; // direction the stairs climb toward: 0 = north (-z)
        for (let i = 0; i < n; i++) {
          const sh = (h * (i + 1)) / n, depth = d / n;
          const along = -d / 2 + depth * (i + 0.5); // distance from the low end
          // offset = climb direction × along, so step 0 (lowest) sits at the end opposite to where the stairs lead
          const off = { 0: [0, -along], 90: [along, 0], 180: [0, along], 270: [-along, 0] }[rot] || [0, -along];
          const cx = o.pos[0] + off[0], cz = o.pos[2] + off[1];
          const sz = rot === 90 || rot === 270 ? [depth, sh, w] : [w, sh, depth];
          s.blocks.push({ pos: [cx, o.pos[1] - h / 2 + sh / 2, cz], size: sz, material: o.material || 'concrete', color: o.color });
        }
        break;
      }
      case 'spawn':
        s.player.spawn = [o.pos[0], o.pos[1] - sizeOf(o)[1] / 2, o.pos[2]];
        s.player.yaw = o.yaw || 0;
        break;
      case 'enemy':
        s.enemies.push({ type: o.enemy || 'rifleman', pos: [o.pos[0], o.pos[1] - (o.size ? o.size[1] / 2 : 0), o.pos[2]], yaw: o.yaw || 0, patrol: o.patrol, static: o.static });
        break;
      case 'weapon':
        s.pickups.push({ kind: 'weapon', pos: o.pos, weapon: o.weapon });
        break;
      case 'health': case 'ammo':
        s.pickups.push({ kind: o.type, pos: o.pos, amount: o.amount || (o.type === 'health' ? 50 : 2) });
        break;
      case 'light':
        s.lights.push({ pos: o.pos, color: o.color || '#ffe6b0', intensity: o.intensity ?? 16, range: o.range ?? 16 });
        break;
      default:
        s.dynamic.push(o);
    }
  }
  if (!s.objective) s.objective = { type: s.enemies.length ? 'eliminate_all' : 'rules', title: s.name || 'Main' };
  return s;
}

export function signTexture(text) {
  const c = document.createElement('canvas');
  c.width = 512; c.height = 256;
  const g = c.getContext('2d');
  g.fillStyle = '#1c2029'; g.fillRect(0, 0, 512, 256);
  g.strokeStyle = '#7b61ff'; g.lineWidth = 10; g.strokeRect(5, 5, 502, 246);
  g.fillStyle = '#f3f4f7'; g.textAlign = 'center'; g.textBaseline = 'middle';
  let size = 54;
  g.font = `600 ${size}px Segoe UI, sans-serif`;
  const words = String(text || '').split(/\s+/);
  const lines = [];
  let line = '';
  for (const w of words) {
    const t = line ? `${line} ${w}` : w;
    if (g.measureText(t).width > 460 && line) { lines.push(line); line = w; } else line = t;
  }
  if (line) lines.push(line);
  if (lines.length > 3) { size = 38; g.font = `600 ${size}px Segoe UI, sans-serif`; }
  lines.slice(0, 5).forEach((l, i, arr) => g.fillText(l, 256, 128 + (i - (arr.length - 1) / 2) * size * 1.15));
  const t = new THREE.CanvasTexture(c);
  t.colorSpace = THREE.SRGBColorSpace;
  return t;
}

export class Logic {
  constructor(game, scene) {
    this.g = game;
    this.s = scene;
    this.rules = scene.rules || [];
    this.items = new Map();
    this.coins = 0;
    this.score = 0;
    this.timer = null;
    this.checkpoint = null;
    this.touching = new Set();
    this.counterFired = new Set();
    this.totalCoins = 0;
    this.vars = new Map((scene.variables || []).map((v) => [v.name, v.value || 0]));
    this.shownVars = (scene.variables || []).filter((v) => v.show).map((v) => v.name);
    this.threads = [];
    this.anims = [];
    this.everyT = new Map();
    this.budget = LIMITS.perFrame;
    this.objectPos = new Map((scene.objects || []).map((o) => [o.id, o]));
    for (const o of scene.dynamic || []) this.build(o);
    this.usesCoins = this.totalCoins > 0 || this.rules.some((r) => r.when.event === 'coins_at_least' || r.do.some((a) => a.action === 'add_coins'));
    const all = (pred) => this.rules.some((r) => pred(r.when) || walk(r.do, pred));
    const walk = (list, pred) => (list || []).some((a) => pred(a) || walk(a.then, pred) || walk(a.else, pred) || walk(a.do, pred) || (a.cond && pred(a.cond)));
    this.usesScore = all((x) => x.event === 'score_at_least' || x.action === 'add_score' || x.left === 'score');
    this.usesCoins = this.usesCoins || all((x) => x.left === 'coins');
  }

  build(o) {
    const w = this.g.world;
    const size = sizeOf(o);
    const e = { o, size, pos: new THREE.Vector3(...o.pos), base: new THREE.Vector3(...o.pos), visible: !o.hidden, t: 0, mesh: null, collider: null };
    let solid = false;
    switch (o.type) {
      case 'hazard': e.mesh = w.makeBox(size, o.material || 'lava', o.color); solid = true; break;
      case 'door': e.mesh = w.makeBox(size, o.material || 'wood', o.color || '#8b5a2b'); solid = true; e.open = !!o.open; break;
      case 'mover': e.mesh = w.makeBox(size, o.material || 'metal', o.color || '#7b61ff'); solid = true; break;
      case 'trampoline': e.mesh = w.makeBox(size, o.material || 'paint', o.color || '#22d3ee'); solid = true; break;
      case 'block': e.mesh = w.makeBox(size, o.material || 'concrete', o.color); solid = o.solid !== false; break;
      case 'checkpoint': {
        e.mesh = w.makeBox(size, 'paint', o.color || '#22d3ee', false);
        e.mesh.material = e.mesh.material.clone();
        e.mesh.material.emissive = new THREE.Color(o.color || '#22d3ee');
        e.mesh.material.emissiveIntensity = 0.5;
        break;
      }
      case 'finish': {
        const grp = new THREE.Group();
        const pad = w.makeBox(size, 'paint', o.color || '#f3f4f7', false);
        grp.add(pad);
        const postH = 3;
        for (const sx of [-1, 1]) {
          const post = w.makeBox([0.15, postH, 0.15], 'metal', '#2b2e33');
          post.position.set((sx * size[0]) / 2, postH / 2, 0);
          grp.add(post);
        }
        const banner = new THREE.Mesh(new THREE.PlaneGeometry(size[0], 0.6), new THREE.MeshBasicMaterial({ map: signTexture('FINISH'), side: THREE.DoubleSide }));
        banner.position.set(0, postH - 0.3, 0);
        grp.add(banner);
        e.mesh = grp;
        break;
      }
      case 'coin': {
        const m = new THREE.Mesh(new THREE.CylinderGeometry(0.32, 0.32, 0.07, 24),
          new THREE.MeshStandardMaterial({ color: 0xffcf3f, metalness: 0.35, roughness: 0.3, emissive: 0x7a5200, emissiveIntensity: 0.7 }));
        m.rotation.x = Math.PI / 2;
        const grp = new THREE.Group();
        grp.add(m);
        e.mesh = grp;
        e.spin = grp;
        this.totalCoins++;
        break;
      }
      case 'sign': {
        const plane = new THREE.Mesh(new THREE.PlaneGeometry(size[0], size[1]), new THREE.MeshBasicMaterial({ map: signTexture(o.text || ''), side: THREE.DoubleSide }));
        plane.rotation.y = -((o.yaw || 0) * Math.PI) / 180;
        e.mesh = plane;
        break;
      }
      default:
        return;
    }
    e.mesh.position.copy(e.pos);
    this.g.scene.add(e.mesh);
    if (solid) {
      const [mn, mx] = this.aabb(e);
      e.collider = w.addCollider(mn, mx, o.material || (o.type === 'hazard' ? 'lava' : 'concrete'), e);
    }
    this.items.set(o.id, e);
    this.applyState(e);
  }

  aabb(e) {
    const [w, h, d] = e.size;
    return [[e.pos.x - w / 2, e.pos.y - h / 2, e.pos.z - d / 2], [e.pos.x + w / 2, e.pos.y + h / 2, e.pos.z + d / 2]];
  }

  applyState(e) {
    const shown = e.visible && !(e.o.type === 'door' && e.open);
    e.mesh.visible = shown;
    if (e.collider) e.collider.off = !shown;
  }

  start() { this.fire('start'); }

  // ---- per frame ---------------------------------------------------------------------
  /** Before the player moves: movers (carrying the player), timers. */
  pre(dt) {
    const pl = this.g.player;
    this.budget = LIMITS.perFrame;
    // "setiap N detik" rules
    for (const r of this.rules) {
      if (r.when.event !== 'every') continue;
      const t = (this.everyT.get(r) || 0) + dt;
      if (t >= r.when.seconds) { this.everyT.set(r, t - r.when.seconds); this.run(r); } else this.everyT.set(r, t);
    }
    // waiting block threads
    for (const th of [...this.threads]) {
      if (th.wait > 0) { th.wait -= dt; if (th.wait > 0) continue; }
      this.step(th);
    }
    // move_by animations
    for (const an of [...this.anims]) {
      an.t += dt;
      const k = an.dur > 0 ? Math.min(1, an.t / an.dur) : 1;
      const e = an.item;
      const next = an.from.clone().lerp(an.to, k * k * (3 - 2 * k));
      const delta = next.clone().sub(e.pos);
      const [mn0, mx0] = this.aabb(e);
      const riding = !pl.dead && Math.abs(pl.pos.y - mx0[1]) < 0.08 && pl.pos.x > mn0[0] - 0.3 && pl.pos.x < mx0[0] + 0.3 && pl.pos.z > mn0[2] - 0.3 && pl.pos.z < mx0[2] + 0.3;
      e.pos.copy(next); e.base.copy(next);
      e.mesh.position.copy(next);
      if (e.collider) { const [a, b] = this.aabb(e); e.collider.min = a; e.collider.max = b; }
      if (riding) { const old = pl.pos.clone(); pl.pos.add(delta); if (pl.blocked(pl.pos)) pl.pos.copy(old); }
      if (k >= 1) this.anims.splice(this.anims.indexOf(an), 1);
    }
    for (const e of this.items.values()) {
      if (e.o.type !== 'mover' || !e.o.move) continue;
      const mv = new THREE.Vector3(...e.o.move);
      const len = mv.length();
      if (len < 0.01) continue;
      e.t += dt;
      const period = (len / Math.max(0.1, e.o.speed || 2)) * 2;
      const k = 0.5 - 0.5 * Math.cos((e.t / period) * Math.PI * 2);
      const next = e.base.clone().addScaledVector(mv, k);
      const delta = next.clone().sub(e.pos);
      const [mn, mx] = this.aabb(e);
      const riding = !pl.dead && e.mesh.visible && Math.abs(pl.pos.y - mx[1]) < 0.08
        && pl.pos.x > mn[0] - 0.3 && pl.pos.x < mx[0] + 0.3 && pl.pos.z > mn[2] - 0.3 && pl.pos.z < mx[2] + 0.3;
      e.pos.copy(next);
      e.mesh.position.copy(next);
      if (e.collider) { const [a, b] = this.aabb(e); e.collider.min = a; e.collider.max = b; }
      if (riding) {
        const old = pl.pos.clone();
        pl.pos.add(delta);
        if (pl.blocked(pl.pos)) pl.pos.copy(old);
      }
    }
    if (this.timer) {
      this.timer.left -= dt;
      if (this.timer.left <= 0) { this.timer = null; this.fire('timer_done'); }
    }
  }

  /** After the player moved: touches, spinning coins, HUD. */
  post(dt) {
    const pl = this.g.player;
    const r = 0.34;
    const pmin = [pl.pos.x - r, pl.pos.y - 0.08, pl.pos.z - r];
    const pmax = [pl.pos.x + r, pl.pos.y + pl.height, pl.pos.z + r];
    const now = new Set();
    for (const [id, e] of this.items) {
      if (e.spin) e.spin.rotation.y += dt * 3;
      if (!e.mesh.visible || pl.dead) continue;
      let [mn, mx] = this.aabb(e);
      if (e.o.type === 'checkpoint' || e.o.type === 'finish') mx = [mx[0], mx[1] + 2, mx[2]];
      if (pmin[0] < mx[0] && pmax[0] > mn[0] && pmin[1] < mx[1] && pmax[1] > mn[1] && pmin[2] < mx[2] && pmax[2] > mn[2]) {
        now.add(id);
        if (!this.touching.has(id)) this.onTouch(e);
      }
    }
    this.touching = now;
    this.g.hud.stats({
      coins: this.usesCoins ? this.coins : null,
      totalCoins: this.totalCoins,
      score: this.usesScore ? this.score : null,
      timer: this.timer ? this.timer.left : null,
      vars: this.shownVars.map((n) => [n, this.vars.get(n) ?? 0]),
    });
  }

  onTouch(e) {
    const g = this.g;
    const pl = g.player;
    switch (e.o.type) {
      case 'coin':
        e.visible = false; this.applyState(e);
        this.coins += e.o.value || 1;
        g.audio.sfx('coin');
        this.checkCounters();
        break;
      case 'checkpoint':
        if (!this.checkpoint || this.checkpoint.id !== e.o.id) {
          this.checkpoint = { id: e.o.id, pos: [e.pos.x, e.pos.y + e.size[1] / 2, e.pos.z] };
          g.hud.banner('Checkpoint!', 1.5);
          g.audio.sfx('click');
        }
        break;
      case 'trampoline': {
        const [, mx] = this.aabb(e);
        if (pl.pos.y >= mx[1] - 0.15) { pl.vel.y = e.o.power || 13; pl.onGround = false; g.audio.sfx('jump'); }
        break;
      }
      default:
    }
    this.fire('touch', e.o.id);
  }

  // ---- rules --------------------------------------------------------------------------
  fire(event, target) {
    if (this.g.state === 'ended') return;
    for (const r of this.rules) {
      if (r.when.event !== event) continue;
      if (target !== undefined && r.when.target !== target) continue;
      this.run(r);
    }
  }

  checkCounters() {
    for (const r of this.rules) {
      const ev = r.when.event;
      if ((ev !== 'coins_at_least' && ev !== 'score_at_least') || this.counterFired.has(r)) continue;
      const value = ev === 'coins_at_least' ? this.coins : this.score;
      if (value >= r.when.count) { this.counterFired.add(r); this.run(r); }
    }
  }

  /** Starts a rule as a "thread": runs right away until it finishes or reaches a wait block. */
  run(rule) {
    if (this.threads.length >= LIMITS.threads) return;
    const th = { gen: this.execList(rule.do), wait: 0 };
    this.threads.push(th);
    this.step(th);
  }

  step(th) {
    for (;;) {
      if (this.g.state === 'ended') { this.threads.splice(this.threads.indexOf(th), 1); return; }
      const r = th.gen.next();
      if (r.done) { const i = this.threads.indexOf(th); if (i >= 0) this.threads.splice(i, 1); return; }
      th.wait = r.value; // seconds to wait (0 = continue next frame)
      if (th.wait >= 0) return;
    }
  }

  *execList(list) {
    for (const a of list || []) {
      if (this.g.state === 'ended') return;
      if (--this.budget <= 0) yield 0; // too much work this frame: continue next frame
      switch (a.action) {
        case 'wait': yield a.seconds; break;
        case 'repeat':
          for (let i = 0; i < Math.min(LIMITS.repeat, a.times); i++) yield* this.execList(a.do);
          break;
        case 'if':
          if (this.test(a.cond)) yield* this.execList(a.then); else yield* this.execList(a.else);
          break;
        default: this.exec(a);
      }
    }
  }

  test(c) {
    if (!c) return false;
    if (c.kind === 'touching') return this.touching.has(c.target);
    const left = c.left === 'var' ? (this.vars.get(c.name) ?? 0) : c.left === 'coins' ? this.coins : c.left === 'score' ? this.score
      : c.left === 'health' ? this.g.player.health : c.left === 'timer' ? (this.timer ? this.timer.left : 0) : 0;
    switch (c.op) {
      case '>=': return left >= c.value;
      case '>': return left > c.value;
      case '==': return Math.abs(left - c.value) < 1e-9;
      case '!=': return Math.abs(left - c.value) >= 1e-9;
      case '<': return left < c.value;
      case '<=': return left <= c.value;
      default: return false;
    }
  }

  fill(text) {
    return String(text || '').replace(/\{([^{}]{1,24})\}/g, (m, k) => {
      const key = k.trim();
      if (key === 'koin') return String(this.coins);
      if (key === 'skor') return String(this.score);
      if (key === 'waktu') return String(Math.ceil(this.timer ? this.timer.left : this.g.elapsed || 0));
      if (key === 'nyawa') return String(Math.ceil(this.g.player.health));
      return this.vars.has(key) ? String(+this.vars.get(key).toFixed(2)) : m;
    });
  }

  exec(a) {
    const g = this.g;
    const item = a.target ? this.items.get(a.target) : null;
    switch (a.action) {
      case 'win': g.finish(true, a.text && this.fill(a.text)); break;
      case 'lose': g.finish(false, a.text && this.fill(a.text)); break;
      case 'set_var': this.vars.set(a.name, a.value); break;
      case 'change_var': this.vars.set(a.name, (this.vars.get(a.name) ?? 0) + a.amount); break;
      case 'move_by':
        if (item) {
          const from = item.pos.clone();
          this.anims = this.anims.filter((x) => x.item !== item);
          this.anims.push({ item, from, to: from.clone().add(new THREE.Vector3(...a.by)), t: 0, dur: a.seconds ?? 1 });
        }
        break;
      case 'teleport': {
        const pl = g.player;
        let dest = null;
        if (item) dest = [item.pos.x, item.pos.y + item.size[1] / 2, item.pos.z];
        else if (this.objectPos.has(a.target)) { const o = this.objectPos.get(a.target); dest = [o.pos[0], o.pos[1], o.pos[2]]; }
        if (dest && !pl.dead) { pl.pos.set(dest[0], dest[1] + 0.02, dest[2]); pl.vel.set(0, 0, 0); }
        break;
      }
      case 'kill': g.killPlayer(); break;
      case 'respawn': g.respawnPlayer(); break;
      case 'add_score': this.score += a.amount; this.checkCounters(); break;
      case 'add_coins': this.coins += a.amount; this.checkCounters(); break;
      case 'open': if (item) { item.open = true; this.applyState(item); g.audio.sfx('click'); } break;
      case 'close': if (item) { item.open = false; this.applyState(item); } break;
      case 'show': if (item) { item.visible = true; this.applyState(item); } break;
      case 'hide': if (item) { item.visible = false; this.applyState(item); } break;
      case 'message': g.hud.banner(this.fill(a.text), a.seconds || 3); break;
      case 'start_timer': this.timer = { left: a.seconds }; break;
      case 'sound': g.audio.sfx(a.sound); break;
      default:
    }
  }

  respawnPoint() {
    return this.checkpoint ? this.checkpoint.pos : this.s.player.spawn;
  }
}
