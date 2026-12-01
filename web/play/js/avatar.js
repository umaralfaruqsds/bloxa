// The player's own blocky character (visible in third-person camera) with walk animation and emotes.
import * as THREE from '../vendor/three.module.min.js';

export const EMOTES = [
  { key: 'wave', label: 'Lambai', icon: '👋' },
  { key: 'dance', label: 'Joget', icon: '🕺' },
  { key: 'clap', label: 'Tepuk tangan', icon: '👏' },
  { key: 'cheer', label: 'Hore', icon: '🙌' },
  { key: 'sit', label: 'Duduk', icon: '🪑' },
];

function part(parent, w, h, d, mat, x, y, z) {
  const m = new THREE.Mesh(new THREE.BoxGeometry(w, h, d), mat);
  m.position.set(x, y, z);
  m.castShadow = true;
  parent.add(m);
  return m;
}

export class PlayerAvatar {
  constructor(scene, colors = {}) {
    const mat = (c) => new THREE.MeshStandardMaterial({ color: c, roughness: 0.75 });
    const skin = mat(colors.skin || '#e0ac69');
    const shirt = mat(colors.shirt || '#7b61ff');
    const pants = mat(colors.pants || '#2f3542');
    const shoes = mat('#1b1d22');
    this.root = new THREE.Group();
    this.body = new THREE.Group();
    this.root.add(this.body);
    // hips pivot at 0.9 m
    this.legL = new THREE.Group(); this.legL.position.set(-0.13, 0.9, 0); this.body.add(this.legL);
    this.legR = new THREE.Group(); this.legR.position.set(0.13, 0.9, 0); this.body.add(this.legR);
    for (const leg of [this.legL, this.legR]) { part(leg, 0.24, 0.8, 0.26, pants, 0, -0.4, 0); part(leg, 0.25, 0.12, 0.32, shoes, 0, -0.84, -0.03); }
    this.torso = new THREE.Group(); this.torso.position.set(0, 0.9, 0); this.body.add(this.torso);
    part(this.torso, 0.52, 0.62, 0.3, shirt, 0, 0.31, 0);
    this.head = new THREE.Group(); this.head.position.set(0, 0.62, 0); this.torso.add(this.head);
    part(this.head, 0.36, 0.36, 0.36, skin, 0, 0.2, 0);
    const eye = mat('#1b1d22');
    part(this.head, 0.05, 0.07, 0.02, eye, -0.08, 0.24, -0.185);
    part(this.head, 0.05, 0.07, 0.02, eye, 0.08, 0.24, -0.185);
    part(this.head, 0.14, 0.03, 0.02, eye, 0, 0.13, -0.185);
    // arms pivot at the shoulders
    this.armL = new THREE.Group(); this.armL.position.set(-0.36, 0.58, 0); this.torso.add(this.armL);
    this.armR = new THREE.Group(); this.armR.position.set(0.36, 0.58, 0); this.torso.add(this.armR);
    for (const arm of [this.armL, this.armR]) { part(arm, 0.2, 0.6, 0.22, shirt, 0, -0.26, 0); part(arm, 0.18, 0.14, 0.2, skin, 0, -0.62, 0); }
    this.root.visible = false;
    scene.add(this.root);
    this.walk = 0;
    this.t = 0;
  }

  /** s: { pos, yaw, speed, onGround, crouch (0..1), emote, visible, dead } */
  update(dt, s) {
    this.root.visible = s.visible;
    if (!s.visible) return;
    this.t += dt;
    this.root.position.copy(s.pos);
    this.root.rotation.y = s.yaw;
    const reset = (g) => g.rotation.set(0, 0, 0);
    [this.legL, this.legR, this.armL, this.armR, this.torso, this.head, this.body].forEach(reset);
    this.body.position.set(0, 0, 0);
    if (s.dead) { this.body.rotation.x = 1.4; this.body.position.y = -0.1; return; }
    const moving = s.speed > 0.4 && s.onGround;
    if (moving) this.walk += dt * (4 + s.speed * 1.6);
    const sw = moving ? Math.sin(this.walk) * Math.min(1, s.speed / 4) * 0.8 : 0;
    this.legL.rotation.x = sw; this.legR.rotation.x = -sw;
    this.armL.rotation.x = -sw * 0.8; this.armR.rotation.x = sw * 0.8;
    if (!s.onGround) { this.legL.rotation.x = -0.5; this.legR.rotation.x = 0.3; this.armL.rotation.z = -0.5; this.armR.rotation.z = 0.5; }
    if (!moving) this.torso.position.y = 0.9 + Math.sin(this.t * 2) * 0.01;
    if (s.crouch > 0.1) { this.body.position.y = -0.35 * s.crouch; this.legL.rotation.x -= 0.9 * s.crouch; this.legR.rotation.x -= 0.9 * s.crouch; }
    const t = this.t;
    switch (s.emote) {
      case 'wave': this.armR.rotation.z = 2.7; this.armR.rotation.x = Math.sin(t * 9) * 0.35; this.head.rotation.z = -0.1; break;
      case 'dance':
        this.body.position.y = Math.abs(Math.sin(t * 6)) * 0.12;
        this.body.rotation.y = Math.sin(t * 3) * 0.5;
        this.armL.rotation.z = -1.2 - Math.sin(t * 6) * 0.9; this.armR.rotation.z = 1.2 - Math.sin(t * 6) * 0.9;
        this.legL.rotation.x = Math.sin(t * 6) * 0.4; this.legR.rotation.x = -Math.sin(t * 6) * 0.4;
        break;
      case 'clap': {
        const c = Math.abs(Math.sin(t * 8)) * 0.45;
        this.armL.rotation.x = -1.35; this.armR.rotation.x = -1.35;
        this.armL.rotation.z = -0.15 + c; this.armR.rotation.z = 0.15 - c;
        break;
      }
      case 'cheer':
        this.armL.rotation.z = -2.6 + Math.sin(t * 8) * 0.2; this.armR.rotation.z = 2.6 - Math.sin(t * 8) * 0.2;
        this.body.position.y = Math.abs(Math.sin(t * 5)) * 0.25;
        break;
      case 'sit':
        this.body.position.y = -0.45;
        this.legL.rotation.x = -1.5; this.legR.rotation.x = -1.5;
        this.armL.rotation.x = -0.5; this.armR.rotation.x = -0.5;
        break;
      default:
    }
  }
}
