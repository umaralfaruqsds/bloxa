// Visual effects: bullet holes, impact particles, tracers, muzzle flashes.
import * as THREE from '../vendor/three.module.min.js';
import { bulletHoleTexture, muzzleTexture, radialTexture } from './textures.js';

const PCOUNT = 900;

export class Effects {
  constructor(scene) {
    this.scene = scene;
    // decals
    this.decalGeo = new THREE.PlaneGeometry(1, 1);
    this.decalMat = new THREE.MeshStandardMaterial({
      map: bulletHoleTexture(), transparent: true, depthWrite: false, polygonOffset: true, polygonOffsetFactor: -4, roughness: 1,
    });
    this.decals = [];
    this.decalIndex = 0;

    // particles
    this.pPos = new Float32Array(PCOUNT * 3);
    this.pCol = new Float32Array(PCOUNT * 3);
    this.pVel = new Float32Array(PCOUNT * 3);
    this.pLife = new Float32Array(PCOUNT);
    this.pGrav = new Float32Array(PCOUNT);
    this.pNext = 0;
    const g = new THREE.BufferGeometry();
    g.setAttribute('position', new THREE.BufferAttribute(this.pPos, 3));
    g.setAttribute('color', new THREE.BufferAttribute(this.pCol, 3));
    this.points = new THREE.Points(g, new THREE.PointsMaterial({
      size: 0.06, vertexColors: true, transparent: true, depthWrite: false, map: radialTexture('rgba(255,255,255,1)', 'rgba(255,255,255,0)'),
    }));
    this.points.frustumCulled = false;
    for (let i = 0; i < PCOUNT; i++) this.pPos[i * 3 + 1] = -999;
    scene.add(this.points);

    // smoke puffs (sprites)
    this.smokeMat = new THREE.SpriteMaterial({ map: radialTexture('rgba(200,195,185,0.55)', 'rgba(200,195,185,0)'), depthWrite: false, transparent: true });
    this.smoke = [];

    // tracers
    this.tracerMax = 48;
    this.tPos = new Float32Array(this.tracerMax * 6);
    this.tLife = new Float32Array(this.tracerMax);
    this.tNext = 0;
    const tg = new THREE.BufferGeometry();
    tg.setAttribute('position', new THREE.BufferAttribute(this.tPos, 3));
    this.tracers = new THREE.LineSegments(tg, new THREE.LineBasicMaterial({ color: 0xffd28a, transparent: true, opacity: 0.85, blending: THREE.AdditiveBlending, depthWrite: false }));
    this.tracers.frustumCulled = false;
    scene.add(this.tracers);

    // world muzzle flashes (enemy) + light
    this.flashMat = new THREE.SpriteMaterial({ map: muzzleTexture(), blending: THREE.AdditiveBlending, depthWrite: false, transparent: true });
    this.flashes = [];
    this.flashLight = new THREE.PointLight(0xffb060, 0, 9, 2);
    scene.add(this.flashLight);
    this.flashLightT = 0;
  }

  bulletHole(point, normal) {
    let m;
    if (this.decals.length < 160) {
      m = new THREE.Mesh(this.decalGeo, this.decalMat);
      m.matrixAutoUpdate = true;
      this.scene.add(m);
      this.decals.push(m);
    } else {
      m = this.decals[this.decalIndex];
      this.decalIndex = (this.decalIndex + 1) % this.decals.length;
    }
    const s = 0.07 + Math.random() * 0.04;
    m.scale.set(s, s, s);
    m.position.copy(point).addScaledVector(normal, 0.004);
    m.lookAt(point.clone().add(normal));
    m.rotateZ(Math.random() * Math.PI * 2);
  }

  burst(point, normal, color, count, speed, grav = 9, life = 0.6) {
    const c = new THREE.Color(color);
    for (let k = 0; k < count; k++) {
      const i = this.pNext;
      this.pNext = (this.pNext + 1) % PCOUNT;
      this.pPos[i * 3] = point.x; this.pPos[i * 3 + 1] = point.y; this.pPos[i * 3 + 2] = point.z;
      const v = new THREE.Vector3(Math.random() - 0.5, Math.random() - 0.5, Math.random() - 0.5).multiplyScalar(1.2).add(normal).normalize()
        .multiplyScalar(speed * (0.3 + Math.random() * 0.9));
      this.pVel[i * 3] = v.x; this.pVel[i * 3 + 1] = v.y; this.pVel[i * 3 + 2] = v.z;
      const j = 0.75 + Math.random() * 0.5;
      this.pCol[i * 3] = c.r * j; this.pCol[i * 3 + 1] = c.g * j; this.pCol[i * 3 + 2] = c.b * j;
      this.pLife[i] = life * (0.5 + Math.random() * 0.8);
      this.pGrav[i] = grav;
    }
  }

  puff(point, scale = 0.5, life = 0.9) {
    let s = this.smoke.find((x) => x.life <= 0);
    if (!s) {
      if (this.smoke.length >= 40) return;
      s = { sprite: new THREE.Sprite(this.smokeMat.clone()), life: 0, max: 1, scale: 1 };
      this.scene.add(s.sprite);
      this.smoke.push(s);
    }
    s.sprite.position.copy(point);
    s.life = s.max = life;
    s.scale = scale;
    s.sprite.visible = true;
  }

  impact(hit) {
    this.bulletHole(hit.point, hit.normal);
    const mat = hit.material;
    if (hit.metal) {
      this.burst(hit.point, hit.normal, '#ffd27a', 8, 6, 12, 0.25);
      this.burst(hit.point, hit.normal, '#777', 5, 2, 6, 0.5);
    } else {
      const col = mat === 'wood' ? '#a5814f' : mat === 'sandbag' ? '#b49c72' : mat === 'brick' ? '#8b4a35' : '#9a958c';
      this.burst(hit.point, hit.normal, col, 12, 3.2, 9, 0.7);
      this.puff(hit.point.clone().addScaledVector(hit.normal, 0.1), 0.35, 0.7);
    }
  }

  blood(point, dir) {
    this.burst(point, dir, '#6e0d0d', 14, 2.8, 9, 0.5);
  }

  tracer(a, b) {
    const i = this.tNext;
    this.tNext = (this.tNext + 1) % this.tracerMax;
    // short streak travelling from a to b
    const len = a.distanceTo(b);
    const d = new THREE.Vector3().subVectors(b, a).normalize();
    const start = a.clone().addScaledVector(d, Math.min(len, 1.2 + Math.random() * len * 0.4));
    const end = start.clone().addScaledVector(d, Math.min(3.5, len * 0.3));
    this.tPos.set([start.x, start.y, start.z, end.x, end.y, end.z], i * 6);
    this.tLife[i] = 0.05;
  }

  muzzleWorld(pos) {
    let f = this.flashes.find((x) => x.life <= 0);
    if (!f) {
      f = { sprite: new THREE.Sprite(this.flashMat), life: 0 };
      this.scene.add(f.sprite);
      this.flashes.push(f);
    }
    f.sprite.position.copy(pos);
    const s = 0.45 + Math.random() * 0.25;
    f.sprite.scale.set(s, s, s);
    f.sprite.material.rotation = Math.random() * 6.28;
    f.sprite.visible = true;
    f.life = 0.045;
    this.light(pos, 6);
  }

  light(pos, intensity) {
    this.flashLight.position.copy(pos);
    this.flashLight.intensity = intensity;
    this.flashLightT = 0.05;
  }

  update(dt) {
    for (let i = 0; i < PCOUNT; i++) {
      if (this.pLife[i] <= 0) continue;
      this.pLife[i] -= dt;
      if (this.pLife[i] <= 0) { this.pPos[i * 3 + 1] = -999; continue; }
      this.pVel[i * 3 + 1] -= this.pGrav[i] * dt;
      this.pPos[i * 3] += this.pVel[i * 3] * dt;
      this.pPos[i * 3 + 1] += this.pVel[i * 3 + 1] * dt;
      this.pPos[i * 3 + 2] += this.pVel[i * 3 + 2] * dt;
      if (this.pPos[i * 3 + 1] < 0.01) { this.pPos[i * 3 + 1] = 0.01; this.pVel[i * 3 + 1] *= -0.3; this.pVel[i * 3] *= 0.6; this.pVel[i * 3 + 2] *= 0.6; }
    }
    this.points.geometry.attributes.position.needsUpdate = true;
    this.points.geometry.attributes.color.needsUpdate = true;

    let tracerDirty = false;
    for (let i = 0; i < this.tracerMax; i++) {
      if (this.tLife[i] > 0) {
        this.tLife[i] -= dt;
        if (this.tLife[i] <= 0) { this.tPos.fill(0, i * 6, i * 6 + 6); }
        tracerDirty = true;
      }
    }
    if (tracerDirty) this.tracers.geometry.attributes.position.needsUpdate = true;

    for (const s of this.smoke) {
      if (s.life <= 0) continue;
      s.life -= dt;
      const t = 1 - s.life / s.max;
      const sc = s.scale * (0.6 + t * 1.8);
      s.sprite.scale.set(sc, sc, sc);
      s.sprite.position.y += dt * 0.35;
      s.sprite.material.opacity = (1 - t) * 0.8;
      if (s.life <= 0) s.sprite.visible = false;
    }
    for (const f of this.flashes) {
      if (f.life <= 0) continue;
      f.life -= dt;
      if (f.life <= 0) f.sprite.visible = false;
    }
    if (this.flashLightT > 0) {
      this.flashLightT -= dt;
      if (this.flashLightT <= 0) this.flashLight.intensity = 0;
    }
  }
}
