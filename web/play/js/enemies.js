// Enemy soldiers: models, hitboxes, perception, patrol/combat AI with A* navigation.
import * as THREE from '../vendor/three.module.min.js';
import { coneRandom } from './player.js';
import { radialTexture } from './textures.js';

const DEG = Math.PI / 180;
const R = 0.32;
const DIFF = {
  easy: { dmg: 0.55, spread: 1.6, reaction: 1.5, aware: 0.6 },
  normal: { dmg: 1, spread: 1, reaction: 1, aware: 1 },
  realistic: { dmg: 1.6, spread: 0.75, reaction: 0.8, aware: 1.3 },
};

const shared = {};
function mats(outfit) {
  if (shared[outfit]) return shared[outfit];
  const base = new THREE.Color(outfit);
  const m = {
    cloth: new THREE.MeshStandardMaterial({ color: base, roughness: 0.95 }),
    pants: new THREE.MeshStandardMaterial({ color: base.clone().multiplyScalar(0.8), roughness: 0.95 }),
    vest: new THREE.MeshStandardMaterial({ color: base.clone().multiplyScalar(0.6), roughness: 0.85 }),
    helmet: new THREE.MeshStandardMaterial({ color: base.clone().multiplyScalar(0.7), roughness: 0.7 }),
    skin: new THREE.MeshStandardMaterial({ color: 0x8a6448, roughness: 0.8 }),
    mask: new THREE.MeshStandardMaterial({ color: 0x1d1d1b, roughness: 0.9 }),
    boots: new THREE.MeshStandardMaterial({ color: 0x1a1714, roughness: 0.8 }),
    gun: new THREE.MeshStandardMaterial({ color: 0x1b1c1e, roughness: 0.5, metalness: 0.7 }),
  };
  shared[outfit] = m;
  return m;
}
const geoCache = new Map();
function bx(w, h, d) {
  const k = `${w}|${h}|${d}`;
  if (!geoCache.has(k)) geoCache.set(k, new THREE.BoxGeometry(w, h, d));
  return geoCache.get(k);
}
function part(parent, w, h, d, mat, x, y, z) {
  const m = new THREE.Mesh(bx(w, h, d), mat);
  m.position.set(x, y, z);
  m.castShadow = true;
  parent.add(m);
  return m;
}

function buildSoldier(type) {
  const m = mats(type.outfit || '#4b5337');
  const root = new THREE.Group();
  const body = new THREE.Group(); // rotates for death fall
  root.add(body);
  const hipL = new THREE.Group(); hipL.position.set(-0.11, 0.92, 0); body.add(hipL);
  const hipR = new THREE.Group(); hipR.position.set(0.11, 0.92, 0); body.add(hipR);
  part(hipL, 0.16, 0.5, 0.18, m.pants, 0, -0.25, 0); part(hipL, 0.14, 0.42, 0.15, m.pants, 0, -0.68, 0); part(hipL, 0.15, 0.1, 0.26, m.boots, 0, -0.87, -0.04);
  part(hipR, 0.16, 0.5, 0.18, m.pants, 0, -0.25, 0); part(hipR, 0.14, 0.42, 0.15, m.pants, 0, -0.68, 0); part(hipR, 0.15, 0.1, 0.26, m.boots, 0, -0.87, -0.04);
  const torso = new THREE.Group(); torso.position.set(0, 0.92, 0); body.add(torso);
  part(torso, 0.42, 0.56, 0.24, m.cloth, 0, 0.3, 0);
  part(torso, 0.44, 0.4, 0.28, m.vest, 0, 0.32, 0);
  part(torso, 0.16, 0.1, 0.06, m.vest, -0.1, 0.22, -0.16); // pouches
  part(torso, 0.16, 0.1, 0.06, m.vest, 0.1, 0.22, -0.16);
  const head = new THREE.Group(); head.position.set(0, 0.62, 0); torso.add(head);
  part(head, 0.2, 0.22, 0.22, m.mask, 0, 0.1, 0);
  part(head, 0.14, 0.06, 0.02, m.skin, 0, 0.13, -0.11); // eyes slit
  part(head, 0.25, 0.13, 0.27, m.helmet, 0, 0.23, 0.01);
  // arms holding the rifle (aim group pitches with target)
  const aim = new THREE.Group(); aim.position.set(0, 0.5, 0); torso.add(aim);
  const armR = part(aim, 0.11, 0.11, 0.42, m.cloth, 0.2, -0.04, -0.12); armR.rotation.y = 0.25;
  const armL = part(aim, 0.11, 0.11, 0.46, m.cloth, -0.13, -0.06, -0.26); armL.rotation.y = -0.45;
  const gun = new THREE.Group(); gun.position.set(0.07, -0.02, -0.3); aim.add(gun);
  part(gun, 0.06, 0.09, 0.62, m.gun, 0, 0, -0.08);
  part(gun, 0.04, 0.12, 0.06, m.gun, 0, -0.09, -0.05);
  part(gun, 0.025, 0.025, 0.3, m.gun, 0, 0.01, -0.5);
  if (type.glint) part(gun, 0.05, 0.05, 0.2, m.gun, 0, 0.07, -0.05);
  const muzzle = new THREE.Object3D(); muzzle.position.set(0, 0.01, -0.68); gun.add(muzzle);
  root.userData = { body, hipL, hipR, torso, head, aim, muzzle, mats: m };
  return root;
}

const S = { PATROL: 0, INVESTIGATE: 1, COMBAT: 2, SEARCH: 3 };

export class Enemies {
  constructor(game, data, difficulty) {
    this.game = game;
    this.list = [];
    this.diff = DIFF[difficulty] || DIFF.normal;
    const glintMat = new THREE.SpriteMaterial({ map: radialTexture('rgba(255,255,240,1)', 'rgba(255,255,240,0)'), color: 0xffffff, blending: THREE.AdditiveBlending, depthWrite: false, transparent: true, opacity: 0.0 });
    for (const [i, e] of (data.enemies || []).entries()) {
      const type = data.enemy_types[e.type];
      const mesh = buildSoldier(type);
      game.scene.add(mesh);
      const en = {
        id: i, type, typeId: e.type,
        pos: new THREE.Vector3(...e.pos),
        yaw: -(e.yaw || 0) * DEG,
        aimPitch: 0,
        health: type.health,
        dead: false,
        isStatic: !!e.static || e.pos[1] > 0.3,
        state: S.PATROL,
        awareness: 0,
        patrol: (e.patrol || []).map(([x, z]) => new THREE.Vector3(x, e.pos[1], z)),
        patrolIdx: 0,
        waitT: Math.random() * 2,
        path: null, pathIdx: 0, pathGoal: null, repathT: 0,
        lastKnown: null, lastSeen: -99, seeing: false,
        reactT: 0, burstLeft: 0, shotT: 0, burstPause: 0.5,
        strafeDir: Math.random() < 0.5 ? -1 : 1, strafeT: 0,
        senseT: Math.random() * 0.2,
        walkPhase: Math.random() * 6,
        stepDist: 0,
        hitFlash: 0, deathT: 0, flinch: 0,
        home: new THREE.Vector3(...e.pos), homeYaw: -(e.yaw || 0) * DEG,
        mesh,
      };
      if (type.glint) {
        en.glint = new THREE.Sprite(glintMat.clone());
        en.glint.scale.set(0.6, 0.6, 0.6);
        game.scene.add(en.glint);
      }
      // snap patrol points onto the navigation grid
      if (!en.isStatic) {
        en.patrol = en.patrol.map((p) => { const c = game.world.nearestWalkable(p.x, p.z); return c ? game.world.cellCenter(c[0], c[1]) : p; });
        const c = game.world.nearestWalkable(en.pos.x, en.pos.z);
        if (c && !game.world.walkable(...game.world.navCell(en.pos.x, en.pos.z))) en.pos.copy(game.world.cellCenter(c[0], c[1]));
      }
      this.list.push(en);
      this.syncMesh(en, 0);
    }
  }

  get alive() { return this.list.filter((e) => !e.dead).length; }

  // ---- hit detection ---------------------------------------------------------------
  hitboxes(e) {
    const p = e.pos;
    const crouch = 0;
    return [
      { part: 'head', min: [p.x - 0.14, p.y + 1.5 - crouch, p.z - 0.14], max: [p.x + 0.14, p.y + 1.8 - crouch, p.z + 0.14] },
      { part: 'body', min: [p.x - 0.25, p.y + 0.9, p.z - 0.25], max: [p.x + 0.25, p.y + 1.5, p.z + 0.25] },
      { part: 'legs', min: [p.x - 0.22, p.y, p.z - 0.22], max: [p.x + 0.22, p.y + 0.9, p.z + 0.22] },
    ];
  }

  raycast(o, d, maxDist) {
    let best = null;
    const inv = [1 / d.x, 1 / d.y, 1 / d.z];
    const oo = [o.x, o.y, o.z];
    for (const e of this.list) {
      if (e.dead) continue;
      for (const hb of this.hitboxes(e)) {
        let tmin = 0, tmax = best ? best.dist : maxDist, ok = true;
        for (let a = 0; a < 3; a++) {
          let t1 = (hb.min[a] - oo[a]) * inv[a], t2 = (hb.max[a] - oo[a]) * inv[a];
          if (t1 > t2) { const t = t1; t1 = t2; t2 = t; }
          tmin = Math.max(tmin, t1); tmax = Math.min(tmax, t2);
          if (tmin > tmax) { ok = false; break; }
        }
        if (ok) best = { enemy: e, part: hb.part, dist: tmin };
      }
    }
    if (best) best.point = new THREE.Vector3().copy(o).addScaledVector(d, best.dist);
    return best;
  }

  damage(e, amount, part, point, dir) {
    if (e.dead) return false;
    e.health -= amount;
    e.hitFlash = 0.1;
    e.flinch = 1;
    this.game.fx.blood(point, dir.clone().negate());
    const pl = this.game.player;
    e.lastKnown = pl.pos.clone();
    if (e.state !== S.COMBAT) { e.state = S.COMBAT; e.reactT = Math.min(e.reactT, 0.2); }
    e.awareness = 1;
    if (e.health <= 0) {
      e.dead = true;
      e.deathT = 0;
      e.deathDir = Math.random() < 0.5 ? -1 : 1;
      if (e.glint) e.glint.visible = false;
      this.game.hud.killfeed(`${e.type.name} dilumpuhkan${part === 'head' ? ' — tembakan kepala' : ''}`, part === 'head');
      this.game.onEnemyKilled(e);
      this.alertAround(e.pos, 18, pl.pos);
      return true;
    }
    return false;
  }

  // gunfire / footsteps: alert enemies within radius
  noise(pos, radius, gunshot = false) {
    for (const e of this.list) {
      if (e.dead) continue;
      const d = e.pos.distanceTo(pos);
      if (d > radius) continue;
      if (e.state === S.COMBAT) { if (gunshot && !e.seeing) e.lastKnown = pos.clone(); continue; }
      e.lastKnown = pos.clone();
      if (gunshot && d < radius * 0.5) { e.state = S.COMBAT; e.awareness = 1; e.reactT = 0; }
      else { e.state = S.INVESTIGATE; e.awareness = Math.max(e.awareness, 0.5); }
      e.path = null;
    }
  }

  alertAround(pos, radius, target) {
    for (const e of this.list) {
      if (e.dead || e.state === S.COMBAT) continue;
      if (e.pos.distanceTo(pos) < radius) { e.state = S.COMBAT; e.awareness = 1; e.lastKnown = target.clone(); e.reactT = 0; e.path = null; }
    }
  }

  // ---- AI update -------------------------------------------------------------------------
  update(dt) {
    const g = this.game;
    const pl = g.player;
    const plHead = pl.eye();
    const plChest = pl.pos.clone(); plChest.y += pl.height * 0.62;
    for (const e of this.list) {
      if (e.dead) { this.updateDeath(e, dt); continue; }
      const t = e.type;
      const eye = e.pos.clone(); eye.y += 1.62;
      const toP = new THREE.Vector3().subVectors(plChest, eye);
      const dist = toP.length();

      // perception (throttled)
      e.senseT -= dt;
      if (e.senseT <= 0) {
        e.senseT = 0.12;
        let sees = false;
        if (!pl.dead && dist < t.view * (pl.crouching ? 0.75 : 1)) {
          const fwd = new THREE.Vector3(-Math.sin(e.yaw), 0, -Math.cos(e.yaw));
          const flat = new THREE.Vector3(toP.x, 0, toP.z).normalize();
          const ang = Math.acos(Math.max(-1, Math.min(1, fwd.dot(flat)))) / DEG;
          const fov = e.state === S.COMBAT ? 200 : t.fov;
          if (ang < fov / 2 || dist < 3.5) sees = g.world.lineOfSight(eye, plHead) || g.world.lineOfSight(eye, plChest);
        }
        e.seeing = sees;
        if (sees) {
          const rate = (2.2 * (1 - dist / t.view) + 0.35) * (pl.crouching ? 0.6 : 1) * (pl.speed > 5 ? 1.5 : 1) * this.diff.aware;
          e.awareness = Math.min(1.2, e.awareness + 0.12 * rate * (e.state === S.INVESTIGATE ? 2 : 1));
          if (e.awareness >= 1 && e.state !== S.COMBAT) {
            e.state = S.COMBAT;
            e.reactT = 0;
            this.alertAround(e.pos, 15, pl.pos);
          }
          if (e.state === S.COMBAT) { e.lastSeen = g.time; e.lastKnown = pl.pos.clone(); }
        } else if (e.state === S.PATROL) {
          e.awareness = Math.max(0, e.awareness - 0.12 * 0.15);
        }
      }

      let moveTarget = null, speed = t.walk, faceTarget = null;
      if (e.state === S.PATROL) {
        if (!e.isStatic && e.patrol.length) {
          if (e.waitT > 0) e.waitT -= dt;
          else {
            const wp = e.patrol[e.patrolIdx];
            moveTarget = wp;
            if (Math.hypot(wp.x - e.pos.x, wp.z - e.pos.z) < 0.6) {
              e.patrolIdx = (e.patrolIdx + 1) % e.patrol.length;
              e.waitT = 1 + Math.random() * 2.5;
              e.path = null;
              moveTarget = null;
            }
          }
        } else {
          // idle scan
          e.yaw = e.homeYaw + Math.sin(g.time * 0.35 + e.id) * 0.7;
        }
      } else if (e.state === S.INVESTIGATE) {
        if (e.lastKnown) {
          faceTarget = e.lastKnown;
          if (!e.isStatic && Math.hypot(e.lastKnown.x - e.pos.x, e.lastKnown.z - e.pos.z) > 2) { moveTarget = e.lastKnown; speed = t.walk * 1.3; }
          else { e.searchT = (e.searchT || 0) + dt; if (e.searchT > 5) { e.state = S.PATROL; e.searchT = 0; e.path = null; } }
        }
      } else if (e.state === S.COMBAT) {
        if (e.seeing) {
          faceTarget = plChest;
          e.reactT += dt;
          // positioning
          if (!e.isStatic) {
            e.strafeT -= dt;
            if (e.strafeT <= 0) { e.strafeT = 1.2 + Math.random() * 2; e.strafeDir = Math.random() < 0.5 ? -1 : 1; e.holdStill = Math.random() < 0.35; }
            if (dist > t.range * 1.4) { moveTarget = pl.pos; speed = t.run * 0.75; }
            else if (dist < t.range * 0.4) {
              const away = new THREE.Vector3(e.pos.x - pl.pos.x, 0, e.pos.z - pl.pos.z).normalize().multiplyScalar(3).add(e.pos);
              moveTarget = away; speed = t.walk;
            } else if (!e.holdStill) {
              const side = new THREE.Vector3(toP.z, 0, -toP.x).normalize().multiplyScalar(2.5 * e.strafeDir).add(e.pos);
              moveTarget = side; speed = t.walk * 0.9; e.directMove = true;
            }
          }
          this.combatFire(e, dt, eye, dist);
        } else {
          e.reactT = Math.max(0, e.reactT - dt * 0.5);
          e.burstLeft = 0;
          const since = g.time - e.lastSeen;
          if (e.lastKnown) faceTarget = e.lastKnown;
          if (!e.isStatic && since > 0.8 && e.lastKnown) {
            moveTarget = e.lastKnown; speed = t.run;
            if (Math.hypot(e.lastKnown.x - e.pos.x, e.lastKnown.z - e.pos.z) < 1.5) { e.state = S.SEARCH; e.searchT = 0; e.path = null; }
          }
          if (e.isStatic && since > 12) e.state = S.SEARCH;
        }
      } else if (e.state === S.SEARCH) {
        e.searchT = (e.searchT || 0) + dt;
        e.yaw += dt * 1.2 * (e.id % 2 ? 1 : -1);
        if (e.searchT > 7) { e.state = S.PATROL; e.awareness = 0.4; e.path = null; e.searchT = 0; }
      }

      if (moveTarget) this.moveToward(e, moveTarget, speed, dt);
      else e.moving = 0;
      if (faceTarget) this.faceToward(e, faceTarget, dt, e.state === S.COMBAT ? 7 : 3);
      else if (e.moving && e.moveDir) this.faceDir(e, e.moveDir, dt, 5);

      // sniper glint warns the player
      if (e.glint) {
        const on = e.state === S.COMBAT && e.seeing && e.reactT > 0.2;
        e.glint.visible = on;
        if (on) {
          e.glint.position.copy(eye).add(new THREE.Vector3(-Math.sin(e.yaw) * 0.45, -0.05, -Math.cos(e.yaw) * 0.45));
          e.glint.material.opacity = 0.6 + Math.sin(g.time * 18) * 0.4;
        }
      }
      this.syncMesh(e, dt);
    }
  }

  combatFire(e, dt, eye, dist) {
    const t = e.type;
    const g = this.game;
    const pl = g.player;
    if (pl.dead) return;
    if (e.reactT < t.reaction * this.diff.reaction) return;
    e.shotT -= dt;
    if (e.burstLeft <= 0) {
      e.burstPause -= dt;
      if (e.burstPause > 0) return;
      const [a, b] = t.burst || [3, 5];
      e.burstLeft = a + Math.floor(Math.random() * (b - a + 1));
      e.burstPause = 0.35 + Math.random() * 0.8 + (t.rpm < 100 ? 2.2 : 0);
    }
    if (e.shotT > 0) return;
    e.shotT = 60 / t.rpm;
    e.burstLeft--;

    const muzzle = new THREE.Vector3();
    e.mesh.userData.muzzle.getWorldPosition(muzzle);
    const aimAt = pl.pos.clone();
    aimAt.y += pl.height * (Math.random() < 0.15 ? 0.92 : 0.6);
    const dir = aimAt.clone().sub(muzzle).normalize();
    const moveMul = 1 + Math.min(2, (pl.speed || 0) / 3.5);
    const freshMul = e.reactT < t.reaction + 1 ? 1.6 : 1; // first shots after spotting are wilder
    const distMul = 1 + dist / 60;
    const crouchMul = pl.crouching ? 0.85 : 1;
    const spread = t.spread * this.diff.spread * moveMul * freshMul * distMul * crouchMul;
    const shotDir = coneRandom(dir, spread * DEG * 0.5);

    g.audio.shot(t.sound || 'rifle', muzzle, 0.95);
    g.fx.muzzleWorld(muzzle);

    const maxD = 250;
    const wHit = g.world.raycast(muzzle, shotDir, maxD);
    const pHit = rayAabb(muzzle, shotDir, ...pl.aabb(), wHit ? wHit.dist : maxD);
    const end = pHit !== null ? muzzle.clone().addScaledVector(shotDir, pHit) : wHit ? wHit.point : muzzle.clone().addScaledVector(shotDir, maxD);
    if (Math.random() < 0.6) g.fx.tracer(muzzle, end);
    if (pHit !== null) {
      pl.hurt(t.damage * this.diff.dmg * (0.85 + Math.random() * 0.3), muzzle);
    } else {
      if (wHit) { g.fx.impact(wHit); }
      // near miss crack
      const head = pl.eye();
      const toHead = head.clone().sub(muzzle);
      const along = toHead.dot(shotDir);
      if (along > 0) {
        const closest = muzzle.clone().addScaledVector(shotDir, along);
        if (closest.distanceTo(head) < 1.6 && (!wHit || wHit.dist > along)) g.audio.whiz(closest);
      }
    }
  }

  moveToward(e, target, speed, dt) {
    const g = this.game;
    let waypoint = target;
    if (e.directMove) {
      e.directMove = false;
      if (!g.world.straightWalkable(e.pos, target)) { e.moving = 0; return; }
    } else {
      e.repathT -= dt;
      const goalMoved = !e.pathGoal || e.pathGoal.distanceTo(target) > 2;
      if (!e.path || (goalMoved && e.repathT <= 0)) {
        e.path = g.world.straightWalkable(e.pos, target) ? [target.clone()] : g.world.findPath(e.pos, target);
        e.pathIdx = 0;
        e.pathGoal = target.clone();
        e.repathT = 0.6;
        if (!e.path) { e.moving = 0; return; }
      }
      waypoint = e.path[e.pathIdx];
      if (!waypoint) { e.moving = 0; e.path = null; return; }
      if (Math.hypot(waypoint.x - e.pos.x, waypoint.z - e.pos.z) < 0.35) {
        e.pathIdx++;
        waypoint = e.path[e.pathIdx];
        if (!waypoint) { e.moving = 0; e.path = null; return; }
      }
    }
    const d = new THREE.Vector3(waypoint.x - e.pos.x, 0, waypoint.z - e.pos.z);
    const len = d.length();
    if (len < 0.05) { e.moving = 0; return; }
    d.divideScalar(len);
    // separation from other enemies
    for (const o of this.list) {
      if (o === e || o.dead) continue;
      const dx = e.pos.x - o.pos.x, dz = e.pos.z - o.pos.z;
      const dd = Math.hypot(dx, dz);
      if (dd < 1.0 && dd > 0.001) { d.x += (dx / dd) * (1 - dd); d.z += (dz / dd) * (1 - dd); }
    }
    d.normalize();
    const step = Math.min(len, speed * dt);
    this.slide(e, d.x * step, d.z * step);
    e.moving = speed / (e.type.walk || 1.6);
    e.moveDir = d;
    e.stepDist += step;
    if (e.stepDist > (speed > e.type.walk * 1.5 ? 2.0 : 1.6)) {
      e.stepDist = 0;
      const dpl = e.pos.distanceTo(g.player.pos);
      if (dpl < 22) g.audio.footstep(e.pos.clone(), speed > e.type.walk * 1.5 ? 0.35 : 0.2);
    }
  }

  slide(e, dx, dz) {
    const w = this.game.world;
    const tryMove = (ax, delta) => {
      const p = e.pos.clone();
      p[ax] += delta;
      const hits = w.overlaps([p.x - R, p.y + 0.3, p.z - R], [p.x + R, p.y + 1.7, p.z + R]);
      if (!hits.length) e.pos.copy(p);
    };
    tryMove('x', dx);
    tryMove('z', dz);
  }

  faceToward(e, target, dt, rate) {
    const dx = target.x - e.pos.x, dz = target.z - e.pos.z;
    this.turn(e, Math.atan2(-dx, -dz), dt, rate);
    const dy = target.y - (e.pos.y + 1.45);
    const want = Math.atan2(dy, Math.hypot(dx, dz));
    e.aimPitch += (want - e.aimPitch) * Math.min(1, dt * 8);
  }

  faceDir(e, d, dt, rate) {
    this.turn(e, Math.atan2(-d.x, -d.z), dt, rate);
    e.aimPitch += (0 - e.aimPitch) * Math.min(1, dt * 4);
  }

  turn(e, want, dt, rate) {
    let diff = want - e.yaw;
    while (diff > Math.PI) diff -= Math.PI * 2;
    while (diff < -Math.PI) diff += Math.PI * 2;
    e.yaw += diff * Math.min(1, dt * rate);
  }

  syncMesh(e, dt) {
    const u = e.mesh.userData;
    e.mesh.position.copy(e.pos);
    e.mesh.rotation.y = e.yaw;
    if (e.dead) return;
    e.walkPhase += dt * 7 * (e.moving || 0) ** 0.6;
    const swing = e.moving ? Math.sin(e.walkPhase) * 0.55 * Math.min(1, e.moving) : 0;
    u.hipL.rotation.x = swing;
    u.hipR.rotation.x = -swing;
    u.torso.position.y = 0.92 + (e.moving ? Math.abs(Math.cos(e.walkPhase)) * 0.03 : 0);
    e.flinch = Math.max(0, e.flinch - dt * 6);
    u.torso.rotation.x = -e.flinch * 0.25;
    u.aim.rotation.x = e.state === S.COMBAT ? e.aimPitch : -0.5;
    u.aim.rotation.y = e.state === S.COMBAT ? 0 : 0.4;
    if (e.hitFlash > 0) {
      e.hitFlash -= dt;
      e.mesh.traverse((o) => { if (o.isMesh && !o.material.userData.orig) o.material = o.material.userData.flash || makeFlash(o.material); });
      if (e.hitFlash <= 0) e.mesh.traverse((o) => { if (o.isMesh && o.material.userData.orig) o.material = o.material.userData.orig; });
    }
  }

  updateDeath(e, dt) {
    if (e.deathT >= 1) return;
    e.deathT = Math.min(1, e.deathT + dt * 1.6);
    const u = e.mesh.userData;
    const k = e.deathT * e.deathT;
    u.body.rotation.x = k * 1.5 * e.deathDir;
    u.body.position.y = -k * 0.12;
    u.body.position.z = k * 0.4 * e.deathDir;
    u.aim.rotation.x = -k;
    if (e.hitFlash > 0) {
      e.hitFlash = 0;
      e.mesh.traverse((o) => { if (o.isMesh && o.material.userData.orig) o.material = o.material.userData.orig; });
    }
  }
}

function makeFlash(orig) {
  const f = orig.clone();
  f.emissive = new THREE.Color(0x661111);
  f.userData = { orig };
  orig.userData.flash = f;
  return f;
}

function rayAabb(o, d, min, max, maxDist) {
  let tmin = 0, tmax = maxDist;
  const oo = [o.x, o.y, o.z], dd = [d.x, d.y, d.z];
  for (let a = 0; a < 3; a++) {
    const inv = 1 / dd[a];
    let t1 = (min[a] - oo[a]) * inv, t2 = (max[a] - oo[a]) * inv;
    if (t1 > t2) { const t = t1; t1 = t2; t2 = t; }
    tmin = Math.max(tmin, t1); tmax = Math.min(tmax, t2);
    if (tmin > tmax) return null;
  }
  return tmin;
}
