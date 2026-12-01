// First-person player: movement/collision, weapons, recoil, ADS.
import * as THREE from '../vendor/three.module.min.js';

const RADIUS = 0.3;
const STAND = 1.8;
const CROUCH = 1.15;
const STEP = 0.45;
const GRAVITY = 19;
const DEG = Math.PI / 180;

export class Player {
  constructor(game, data) {
    this.game = game;
    this.data = data;
    const p = data.player;
    this.pos = new THREE.Vector3(...p.spawn);
    this.vel = new THREE.Vector3();
    this.yaw = -(p.yaw || 0) * DEG;
    this.pitch = 0;
    this.height = STAND;
    this.onGround = false;
    this.maxHealth = p.health || 100;
    this.health = this.maxHealth;
    this.regen = p.regen || { delay: 5, rate: 6 };
    this.move = Object.assign({ walk: 4.3, sprint: 6.8, crouch: 2.0, jump: 5.4 }, p.move || {});
    this.lastHurt = -99;
    this.recoilPitch = 0;
    this.recoilYaw = 0;
    this.bloom = 0;
    this.ads = 0;
    this.stepDist = 0;
    this.sprinting = false;
    this.crouching = false;
    this.dead = false;
    this.stats = { shots: 0, hits: 0, heads: 0, kills: 0 };
    this.deaths = 0;
    this.inventory = [];
    for (const id of p.loadout || []) this.give(id);
    this.slot = 0;
    this.switchT = 0;
    this.reloadT = -1;
    this.reloadDur = 0;
    this.cooldown = 0;
    this.boltT = 0;
    this.triggerHeld = false;
    if (this.inventory.length) this.equip(0, true);
    else { this.game.viewmodel.setModel(null); this.game.hud.weapon(null); }
  }

  give(id) {
    const def = this.data.weapons[id];
    if (!def) return null;
    const have = this.inventory.find((w) => w.id === id);
    if (have) { have.reserve = Math.min(def.reserve * 2, have.reserve + def.magazine * 2); return have; }
    const w = { id, def, mag: def.magazine, reserve: def.reserve };
    this.inventory.push(w);
    if (this.inventory.length === 1 && this.game.player === this) this.equip(0, true); // first weapon in a weapon-less game
    return w;
  }

  get weapon() { return this.inventory[this.slot]; }

  equip(i, instant = false) {
    if (i < 0 || i >= this.inventory.length || (i === this.slot && !instant)) return;
    this.slot = i;
    this.reloadT = -1;
    this.boltT = 0;
    this.switchT = instant ? 0 : 0.45;
    this.game.viewmodel.setModel(this.weapon.def.model || 'rifle');
    this.game.viewmodel.lower = instant ? 0 : 1;
    this.game.hud.weapon(this.weapon);
  }

  eyeHeight() { return this.height - 0.14; }
  eye() { return new THREE.Vector3(this.pos.x, this.pos.y + this.eyeHeight(), this.pos.z); }

  aabb(pos = this.pos, h = this.height) {
    return [[pos.x - RADIUS, pos.y, pos.z - RADIUS], [pos.x + RADIUS, pos.y + h, pos.z + RADIUS]];
  }

  blocked(pos, h = this.height) {
    const [mn, mx] = this.aabb(pos, h);
    return this.game.world.overlaps(mn, mx).length > 0;
  }

  // ---- movement -------------------------------------------------------------------
  updateMovement(dt, input) {
    const world = this.game.world;
    let fx = 0, fz = 0;
    if (input.down('KeyW')) fz += 1;
    if (input.down('KeyS')) fz -= 1;
    if (input.down('KeyD')) fx += 1;
    if (input.down('KeyA')) fx -= 1;
    fx += input.moveX; fz += input.moveY;
    const len = Math.hypot(fx, fz);
    if (len > 1) { fx /= len; fz /= len; }

    const wantCrouch = input.down('ControlLeft') || input.down('KeyC') || input.touchCrouch;
    if (wantCrouch) this.crouching = true;
    else if (this.crouching && !this.blocked(this.pos, STAND)) this.crouching = false;
    const targetH = this.crouching ? CROUCH : STAND;
    const newH = this.height + (targetH - this.height) * Math.min(1, dt * 12);
    if (newH < this.height || !this.blocked(this.pos, newH)) this.height = newH;

    this.sprinting = (input.down('ShiftLeft') || input.touchSprint) && fz > 0.3 && !this.crouching && this.ads < 0.3 && this.reloadT < 0;
    let speed = this.crouching ? this.move.crouch : this.sprinting ? this.move.sprint : this.move.walk;
    speed *= 1 - this.ads * 0.4;

    const sin = Math.sin(this.yaw), cos = Math.cos(this.yaw);
    // forward = (-sin, -cos), right = (cos, -sin)
    const wx = (-sin * fz + cos * fx) * speed;
    const wz = (-cos * fz - sin * fx) * speed;
    const k = this.onGround ? 12 : 1.5;
    const a = 1 - Math.exp(-k * dt);
    this.vel.x += (wx - this.vel.x) * a;
    this.vel.z += (wz - this.vel.z) * a;

    if (this.onGround && input.take('Space') && !this.crouching) {
      this.vel.y = this.move.jump;
      this.onGround = false;
    }
    this.vel.y -= GRAVITY * dt;

    const wasGround = this.onGround;
    this.moveAxis(0, this.vel.x * dt, wasGround);
    this.moveAxis(2, this.vel.z * dt, wasGround);
    this.onGround = false;
    this.moveAxis(1, this.vel.y * dt, wasGround);

    // stick to ground when walking down steps
    if (!this.onGround && wasGround && this.vel.y <= 0) {
      const probe = this.pos.clone();
      probe.y -= STEP;
      const [mn, mx] = this.aabb(probe, this.height);
      let top = -Infinity;
      for (const c of world.overlaps(mn, mx)) if (c.max[1] <= this.pos.y + 0.001) top = Math.max(top, c.max[1]);
      if (top > -Infinity) { this.pos.y = top; this.onGround = true; this.vel.y = 0; }
    }
    if (this.pos.y < -25) { this.vel.set(0, 0, 0); this.game.killPlayer(); return; }

    // keep out of living enemies
    for (const e of this.game.enemies.list) {
      if (e.dead) continue;
      const dx = this.pos.x - e.pos.x, dz = this.pos.z - e.pos.z;
      const d = Math.hypot(dx, dz);
      if (d < 0.65 && d > 0.0001 && Math.abs(this.pos.y - e.pos.y) < 1.6) {
        const push = (0.65 - d) / d;
        this.pos.x += dx * push; this.pos.z += dz * push;
        if (this.blocked(this.pos)) { this.pos.x -= dx * push; this.pos.z -= dz * push; }
      }
    }

    const hSpeed = Math.hypot(this.vel.x, this.vel.z);
    this.speed = hSpeed;
    if (this.onGround && hSpeed > 1) {
      this.stepDist += hSpeed * dt;
      const stride = this.sprinting ? 2.3 : 1.9;
      if (this.stepDist > stride) {
        this.stepDist = 0;
        if (!this.crouching) {
          this.game.audio.footstep(null, this.sprinting ? 0.22 : 0.13);
          if (this.sprinting) this.game.enemies.noise(this.pos, 10);
        }
      }
    }
  }

  moveAxis(axis, delta, wasGround) {
    if (delta === 0) return;
    const world = this.game.world;
    const key = axis === 0 ? 'x' : axis === 1 ? 'y' : 'z';
    this.pos[key] += delta;
    const [mn, mx] = this.aabb();
    const hits = world.overlaps(mn, mx);
    if (!hits.length) return;
    if (axis === 1) {
      if (delta < 0) {
        let top = -Infinity;
        for (const c of hits) top = Math.max(top, c.max[1]);
        this.pos.y = top;
        this.onGround = true;
      } else {
        let bottom = Infinity;
        for (const c of hits) bottom = Math.min(bottom, c.min[1]);
        this.pos.y = bottom - this.height - 0.001;
      }
      this.vel.y = 0;
      return;
    }
    // try stepping up small ledges/stairs
    if (wasGround) {
      let top = -Infinity;
      for (const c of hits) top = Math.max(top, c.max[1]);
      if (top - this.pos.y <= STEP && top > this.pos.y) {
        const oldY = this.pos.y;
        this.pos.y = top + 0.001;
        if (!this.blocked(this.pos)) return;
        this.pos.y = oldY;
      }
    }
    for (const c of hits) {
      if (delta > 0) this.pos[key] = Math.min(this.pos[key], c.min[axis] - RADIUS - 0.001);
      else this.pos[key] = Math.max(this.pos[key], c.max[axis] + RADIUS + 0.001);
    }
    if (axis === 0) this.vel.x = 0; else this.vel.z = 0;
  }

  // ---- looking ------------------------------------------------------------------------
  updateLook(input, sens) {
    const [dx, dy] = input.consumeLook();
    this.lastLook = [dx, dy];
    const fovScale = this.game.camera.fov / this.game.baseFov;
    const s = 0.0022 * sens * fovScale;
    this.yaw -= dx * s;
    this.pitch -= dy * s;
    this.pitch = Math.max(-1.5, Math.min(1.5, this.pitch));
  }

  // ---- weapons ------------------------------------------------------------------------
  updateWeapons(dt, input) {
    const g = this.game;
    const w = this.weapon;
    if (!w) { this.ads = 0; return; }
    const def = w.def;
    this.cooldown -= dt;
    this.bloom = Math.max(0, this.bloom - dt * 6);
    // recoil recovery (part of the kick returns)
    const rec = Math.min(1, dt * 7);
    const dp = this.recoilPitch * rec, dyw = this.recoilYaw * rec;
    this.pitch -= dp * 0.55; this.yaw -= dyw * 0.55;
    this.recoilPitch -= dp; this.recoilYaw -= dyw;

    // switching
    if (input.take('Digit1')) this.equip(0);
    if (input.take('Digit2')) this.equip(1);
    if (input.take('Digit3')) this.equip(2);
    if (input.take('KeyQ') || input.take('SwitchNext') || input.wheel > 0) this.equip((this.slot + 1) % this.inventory.length);
    if (input.wheel < 0) this.equip((this.slot - 1 + this.inventory.length) % this.inventory.length);
    if (this.switchT > 0) {
      this.switchT -= dt;
      g.viewmodel.lower = Math.max(0, this.switchT / 0.45);
      if (this.switchT > 0) { this.ads = Math.max(0, this.ads - dt * 6); return; }
    }

    // ADS
    const wantAds = input.aim && this.reloadT < 0 && !this.sprinting;
    const adsSpeed = 1 / (def.ads_time || 0.2);
    this.ads = Math.max(0, Math.min(1, this.ads + (wantAds ? adsSpeed : -adsSpeed * 1.4) * dt));

    // reload
    const startReload = () => {
      if (this.reloadT >= 0 || w.mag >= def.magazine || w.reserve <= 0) return;
      const empty = w.mag === 0;
      this.reloadDur = empty ? (def.reload_empty || def.reload) : def.reload;
      this.reloadT = 0;
      this.boltT = 0;
      g.audio.reloadSeq(this.reloadDur, empty || def.mode === 'bolt');
    };
    if (input.take('KeyR')) startReload();
    if (this.reloadT >= 0) {
      this.reloadT += dt;
      if (this.reloadT >= this.reloadDur) {
        const need = def.magazine - w.mag;
        const take = Math.min(need, w.reserve);
        w.mag += take; w.reserve -= take;
        this.reloadT = -1;
        g.hud.weapon(w);
      }
    }
    if (this.boltT > 0) this.boltT = Math.max(0, this.boltT - dt / 0.9);

    // firing
    const trigger = input.fire;
    const fresh = trigger && !this.triggerHeld;
    this.triggerHeld = trigger;
    if (!trigger) return;
    if (this.sprinting) { this.sprinting = false; return; }
    if (this.reloadT >= 0 || this.cooldown > 0 || this.boltT > 0) return;
    if (def.mode !== 'auto' && !fresh) return;
    if (w.mag <= 0) {
      if (fresh) { g.audio.click(0.3, 1800); startReload(); }
      return;
    }
    this.shoot(w);
    if (w.mag === 0) startReload();
  }

  shoot(w) {
    const g = this.game;
    const def = w.def;
    w.mag--;
    this.cooldown = 60 / def.rpm;
    this.stats.shots++;
    if (def.mode === 'bolt') { this.boltT = 1; g.audio.bolt(); }

    const sp = def.spread || {};
    const moving = Math.min(1, (this.speed || 0) / this.move.walk);
    let spread = (sp.hip ?? 3) * (1 - this.ads) + (sp.ads ?? 0.2) * this.ads + moving * (sp.move ?? 2) * (1 - this.ads * 0.6) + this.bloom;
    if (!this.onGround) spread += 4;
    if (this.crouching) spread *= 0.7;
    if (this.game.scopeSway && def.scope && this.ads > 0.9) spread += 0; // sway is applied to the view instead

    const eye = this.eye();
    const cam = g.camera;
    const fwd = new THREE.Vector3();
    cam.getWorldDirection(fwd);
    const pellets = def.pellets || 1;
    let anyHit = false;
    for (let p = 0; p < pellets; p++) {
      const dir = coneRandom(fwd, spread * DEG * 0.5);
      const res = g.traceShot(eye, dir, def.range || 200);
      if (res.enemy) {
        anyHit = true;
        const dist = res.dist;
        const fo = def.falloff || { start: 999, end: 1000, min: 1 };
        const fall = dist <= fo.start ? 1 : dist >= fo.end ? fo.min : 1 - (1 - fo.min) * ((dist - fo.start) / (fo.end - fo.start));
        const mult = res.part === 'head' ? def.headshot || 2 : res.part === 'legs' ? 0.75 : 1;
        const killed = g.enemies.damage(res.enemy, def.damage * mult * fall, res.part, res.point, dir);
        this.stats.hits++;
        if (res.part === 'head') this.stats.heads++;
        g.hud.hitmarker(killed, res.part === 'head');
        g.audio.hitmarker(res.part === 'head');
        if (killed) { this.stats.kills++; g.audio.kill(); }
      } else if (res.hit) {
        g.fx.impact(res.hit);
        if (Math.random() < 0.5) g.audio.impact(res.hit.point, res.hit.metal);
      }
    }
    void anyHit;

    // recoil
    const r = def.recoil || { vertical: 0.6, horizontal: 0.3 };
    const adsDamp = 1 - this.ads * 0.3;
    const crouchDamp = this.crouching ? 0.75 : 1;
    const kickP = r.vertical * DEG * (0.85 + Math.random() * 0.3) * adsDamp * crouchDamp;
    const kickY = (Math.random() - 0.35) * 2 * r.horizontal * DEG * adsDamp * crouchDamp;
    this.pitch += kickP; this.yaw -= kickY;
    this.recoilPitch += kickP; this.recoilYaw -= kickY;
    this.bloom = Math.min(4, this.bloom + (def.mode === 'auto' ? 0.35 : 0.9) * (1 - this.ads * 0.7));

    g.viewmodel.fire();
    g.audio.shot(def.sound || 'rifle', null);
    const muzzleWorld = eye.clone().addScaledVector(fwd, 0.8);
    g.fx.light(muzzleWorld, 5);
    g.enemies.noise(this.pos, def.sound === 'pistol' ? 40 : 60, true);
    g.hud.weapon(w);
    g.shake = Math.min(1, (g.shake || 0) + (def.scope ? 0.6 : 0.18));
  }

  /** Instant death (lava, falling, rules). */
  die() {
    if (this.dead) return;
    this.health = 0;
    this.dead = true;
    this.deaths++;
    this.lastHurt = this.game.time;
    this.game.hud.damage(null, this);
    this.game.audio.hurt();
    this.game.onPlayerDeath();
  }

  respawn(spawn) {
    this.pos.set(spawn[0], spawn[1] + 0.01, spawn[2]);
    this.vel.set(0, 0, 0);
    this.health = this.maxHealth;
    this.dead = false;
    this.lastHurt = -99;
    this.recoilPitch = this.recoilYaw = 0;
    this.reloadT = -1;
  }

  hurt(amount, fromPos) {
    if (this.dead) return;
    this.health -= amount;
    this.lastHurt = this.game.time;
    this.game.hud.damage(fromPos, this);
    this.game.audio.hurt();
    // flinch
    this.pitch += (Math.random() * 0.6 + 0.2) * DEG * Math.min(3, amount / 8);
    this.yaw += (Math.random() - 0.5) * DEG * Math.min(3, amount / 8);
    if (this.health <= 0) {
      this.health = 0;
      this.dead = true;
      this.deaths++;
      this.game.onPlayerDeath();
    }
  }

  update(dt, input, sens) {
    if (this.dead) return;
    this.updateLook(input, sens);
    this.updateMovement(dt, input);
    this.updateWeapons(dt, input);
    if (this.game.time - this.lastHurt > this.regen.delay && this.health < this.maxHealth) {
      this.health = Math.min(this.maxHealth, this.health + this.regen.rate * dt);
    }
  }
}

export function coneRandom(dir, halfAngle) {
  if (halfAngle <= 0) return dir.clone();
  // gaussian-ish distribution inside the cone (more shots near the centre)
  const a = halfAngle * Math.sqrt(Math.random()) * (0.6 + Math.random() * 0.4);
  const phi = Math.random() * Math.PI * 2;
  const up = Math.abs(dir.y) < 0.99 ? new THREE.Vector3(0, 1, 0) : new THREE.Vector3(1, 0, 0);
  const u = new THREE.Vector3().crossVectors(dir, up).normalize();
  const v = new THREE.Vector3().crossVectors(dir, u).normalize();
  return dir.clone().multiplyScalar(Math.cos(a))
    .addScaledVector(u, Math.sin(a) * Math.cos(phi))
    .addScaledVector(v, Math.sin(a) * Math.sin(phi))
    .normalize();
}
