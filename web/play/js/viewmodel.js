// First-person weapon models built from simple shapes, rendered in their own pass (no wall clipping).
import * as THREE from '../vendor/three.module.min.js';
import { muzzleTexture } from './textures.js';

const M = {
  steel: new THREE.MeshStandardMaterial({ color: 0x40444b, roughness: 0.4, metalness: 0.7 }),
  polymer: new THREE.MeshStandardMaterial({ color: 0x2e3033, roughness: 0.7, metalness: 0.1 }),
  tan: new THREE.MeshStandardMaterial({ color: 0x8c7b5c, roughness: 0.8, metalness: 0.05 }),
  glove: new THREE.MeshStandardMaterial({ color: 0x2a2a26, roughness: 0.9 }),
  sleeve: new THREE.MeshStandardMaterial({ color: 0x4a5236, roughness: 0.95 }),
  lens: new THREE.MeshStandardMaterial({ color: 0x3a6a88, roughness: 0.05, metalness: 0.5, transparent: true, opacity: 0.16, depthWrite: false }),
  dot: new THREE.MeshBasicMaterial({ color: 0xff2a1a }),
};

function box(w, h, d, mat, x, y, z, parent) {
  const m = new THREE.Mesh(new THREE.BoxGeometry(w, h, d), mat);
  m.position.set(x, y, z);
  parent.add(m);
  return m;
}
function cyl(r, len, mat, x, y, z, parent, seg = 12, open = false) {
  const m = new THREE.Mesh(new THREE.CylinderGeometry(r, r, len, seg, 1, open), mat);
  m.rotation.x = Math.PI / 2;
  m.position.set(x, y, z);
  parent.add(m);
  return m;
}

// Each model: sight line at local (0, 0, *) so ADS just centres the group.
function rifle() {
  const g = new THREE.Group();
  box(0.05, 0.07, 0.34, M.steel, 0, -0.045, -0.02, g); // receiver
  box(0.056, 0.06, 0.26, M.polymer, 0, -0.05, -0.29, g); // handguard
  cyl(0.011, 0.24, M.steel, 0, -0.04, -0.52, g); // barrel
  cyl(0.018, 0.06, M.steel, 0, -0.04, -0.66, g); // muzzle brake
  const mag = box(0.034, 0.13, 0.07, M.polymer, 0, -0.13, -0.08, g); mag.rotation.x = 0.18;
  const grip = box(0.032, 0.1, 0.045, M.polymer, 0, -0.11, 0.09, g); grip.rotation.x = -0.35;
  box(0.045, 0.07, 0.2, M.polymer, 0, -0.055, 0.25, g); // stock
  box(0.05, 0.1, 0.03, M.polymer, 0, -0.07, 0.35, g); // butt pad
  // red dot sight
  box(0.03, 0.02, 0.07, M.steel, 0, -0.008, -0.02, g);
  const housing = cyl(0.019, 0.05, M.steel, 0, 0.0, -0.02, g, 16, true);
  housing.material = M.steel.clone(); housing.material.side = THREE.DoubleSide;
  housing.scale.set(1, 1, 1);
  const lens = new THREE.Mesh(new THREE.CircleGeometry(0.015, 20), M.lens);
  lens.position.set(0, 0, 0.006); g.add(lens);
  const dot = new THREE.Mesh(new THREE.CircleGeometry(0.0018, 12), M.dot);
  dot.position.set(0, 0, 0.0); g.add(dot);
  return { group: g, mag, muzzle: new THREE.Vector3(0, -0.04, -0.7), hip: new THREE.Vector3(0.15, -0.15, -0.42), ads: new THREE.Vector3(0, 0, -0.3), kick: 0.035 };
}

function pistol() {
  const g = new THREE.Group();
  box(0.032, 0.035, 0.18, M.steel, 0, -0.02, -0.06, g); // slide
  box(0.03, 0.03, 0.16, M.polymer, 0, -0.05, -0.06, g); // frame
  const grip = box(0.03, 0.1, 0.05, M.polymer, 0, -0.1, 0.0, g); grip.rotation.x = -0.25;
  const mag = box(0.024, 0.02, 0.035, M.steel, 0, -0.15, 0.012, g);
  box(0.004, 0.008, 0.006, M.steel, 0, 0.0, -0.14, g); // front sight
  box(0.016, 0.008, 0.006, M.steel, 0, 0.0, 0.02, g); // rear sight
  return { group: g, mag, muzzle: new THREE.Vector3(0, -0.02, -0.16), hip: new THREE.Vector3(0.13, -0.13, -0.38), ads: new THREE.Vector3(0, -0.003, -0.33), kick: 0.05 };
}

function sniper() {
  const g = new THREE.Group();
  box(0.05, 0.07, 0.3, M.steel, 0, -0.06, 0.0, g); // receiver
  box(0.06, 0.07, 0.42, M.tan, 0, -0.08, -0.2, g); // stock fore
  box(0.05, 0.09, 0.26, M.tan, 0, -0.08, 0.27, g); // butt
  cyl(0.012, 0.5, M.steel, 0, -0.05, -0.62, g); // barrel
  const mag = box(0.03, 0.06, 0.07, M.polymer, 0, -0.13, -0.03, g);
  const scope = cyl(0.022, 0.3, M.steel, 0, 0.0, -0.05, g, 16);
  cyl(0.028, 0.06, M.steel, 0, 0.0, -0.22, g, 16);
  cyl(0.026, 0.05, M.steel, 0, 0.0, 0.1, g, 16);
  box(0.02, 0.03, 0.03, M.steel, 0, -0.03, -0.1, g);
  box(0.02, 0.03, 0.03, M.steel, 0, -0.03, 0.02, g);
  const bolt = box(0.012, 0.012, 0.05, M.steel, 0.035, -0.045, 0.06, g);
  void scope;
  return { group: g, mag, bolt, muzzle: new THREE.Vector3(0, -0.05, -0.88), hip: new THREE.Vector3(0.15, -0.15, -0.44), ads: new THREE.Vector3(0, 0, -0.3), kick: 0.06 };
}

function arms(parent, model) {
  // right hand on grip, left hand on handguard, forearms angled toward camera
  const right = new THREE.Group();
  box(0.05, 0.05, 0.09, M.glove, 0, 0, 0, right);
  box(0.07, 0.07, 0.3, M.sleeve, 0.02, -0.03, 0.18, right);
  right.position.set(0.0, -0.11, 0.1);
  right.rotation.set(0.25, -0.15, 0);
  parent.add(right);
  if (model !== 'pistol') {
    const left = new THREE.Group();
    box(0.05, 0.05, 0.09, M.glove, 0, 0, 0, left);
    box(0.07, 0.07, 0.34, M.sleeve, -0.03, -0.04, 0.2, left);
    left.position.set(-0.015, -0.09, model === 'sniper' ? -0.3 : -0.28);
    left.rotation.set(0.35, 0.45, 0);
    parent.add(left);
  } else {
    const left = new THREE.Group();
    box(0.05, 0.05, 0.08, M.glove, 0, 0, 0, left);
    box(0.07, 0.07, 0.3, M.sleeve, -0.04, -0.04, 0.18, left);
    left.position.set(-0.03, -0.12, 0.08);
    left.rotation.set(0.25, 0.4, 0);
    parent.add(left);
  }
}

export class ViewModel {
  constructor(aspect) {
    this.scene = new THREE.Scene();
    this.camera = new THREE.PerspectiveCamera(58, aspect, 0.01, 10);
    this.scene.add(new THREE.HemisphereLight(0xaabbdd, 0x4a3a30, 1.4));
    this.sun = new THREE.DirectionalLight(0xffc08a, 2.2);
    this.sun.position.set(0.4, 0.8, 1.0);
    this.scene.add(this.sun);
    this.models = {};
    for (const [k, fn] of Object.entries({ rifle, pistol, sniper })) {
      const m = fn();
      const holder = new THREE.Group();
      holder.add(m.group);
      arms(m.group, k);
      holder.visible = false;
      this.scene.add(holder);
      const flash = new THREE.Sprite(new THREE.SpriteMaterial({ map: muzzleTexture(), blending: THREE.AdditiveBlending, depthWrite: false, transparent: true }));
      flash.position.copy(m.muzzle);
      flash.visible = false;
      m.group.add(flash);
      m.flash = flash;
      m.holder = holder;
      m.magHome = m.mag.position.clone();
      this.models[k] = m;
    }
    this.current = null;
    this.kick = 0;
    this.kickRot = 0;
    this.swayX = 0;
    this.swayY = 0;
    this.bob = 0;
    this.flashT = 0;
    this.lower = 1; // 1 = fully lowered (switching)
  }

  setModel(name) {
    for (const [k, m] of Object.entries(this.models)) m.holder.visible = k === name;
    this.current = this.models[name];
  }

  fire() {
    if (!this.current) return;
    this.kick = 1;
    this.flashT = 0.04;
    const f = this.current.flash;
    f.visible = true;
    const s = 0.12 + Math.random() * 0.08;
    f.scale.set(s, s, s);
    f.material.rotation = Math.random() * Math.PI * 2;
  }

  // state: {ads 0..1, moving 0..1, sprint 0..1, reload 0..1 (progress) or -1, boltT, lookDX, lookDY, dt, time, hidden}
  update(s) {
    const m = this.current;
    if (!m) return;
    const dt = s.dt;
    m.holder.visible = !s.hidden;
    this.kick = Math.max(0, this.kick - dt * 9);
    this.swayX += (-s.lookDX * 0.00025 - this.swayX) * Math.min(1, dt * 10);
    this.swayY += (s.lookDY * 0.00025 - this.swayY) * Math.min(1, dt * 10);
    this.bob += dt * (s.sprint ? 13 : 9) * s.moving;
    const target = this.lower > 0 ? 1 : 0;
    void target;

    const pos = new THREE.Vector3().lerpVectors(m.hip, m.ads, s.ads);
    const bobAmp = (1 - s.ads * 0.85) * s.moving;
    pos.x += Math.sin(this.bob) * 0.012 * bobAmp + this.swayX * (1 - s.ads * 0.7);
    pos.y += Math.abs(Math.cos(this.bob)) * 0.01 * bobAmp + this.swayY * (1 - s.ads * 0.7);
    pos.z += this.kick * m.kick;
    pos.y -= this.lower * 0.35;
    const rot = new THREE.Euler(this.kick * 0.09 * (1 - s.ads * 0.5), 0, 0);
    if (s.sprint) { pos.x += 0.03; pos.y -= 0.04; rot.y = 0.55; rot.x = -0.2; rot.z = 0.15; }
    if (s.reload >= 0) {
      const r = s.reload;
      const dip = Math.sin(Math.min(1, r) * Math.PI);
      pos.y -= dip * 0.07;
      rot.z += dip * 0.6;
      rot.x += dip * 0.25;
      // magazine drops out and comes back
      const out = r < 0.25 ? r / 0.25 : r < 0.55 ? 1 : r < 0.7 ? 1 - (r - 0.55) / 0.15 : 0;
      m.mag.position.copy(m.magHome);
      m.mag.position.y -= out * 0.25;
      m.mag.position.z += out * 0.05;
      m.mag.visible = !(r > 0.25 && r < 0.5);
    } else {
      m.mag.position.copy(m.magHome);
      m.mag.visible = true;
    }
    if (s.boltT > 0 && m.bolt) {
      const b = Math.sin(Math.min(1, s.boltT) * Math.PI);
      rot.z += b * 0.25;
      m.bolt.position.z = 0.06 + b * 0.06;
    }
    m.holder.position.copy(pos);
    m.holder.rotation.copy(rot);

    if (this.flashT > 0) {
      this.flashT -= dt;
      if (this.flashT <= 0) m.flash.visible = false;
    }
  }
}
