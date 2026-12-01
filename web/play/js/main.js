// BLOXA scene player (runtime bloxa-scene-v1) — entry point.
import * as THREE from '../vendor/three.module.min.js';
import { loadPackageFromUrl, loadPackageFromBuffer } from './package.js';
import { World } from './world.js';
import { Effects } from './fx.js';
import { GameAudio } from './audio.js';
import { Input } from './input.js';
import { Hud } from './hud.js';
import { ViewModel } from './viewmodel.js';
import { Player } from './player.js';
import { Enemies } from './enemies.js';
import { Logic, expandScene } from './logic.js';
import { PlayerAvatar, EMOTES } from './avatar.js';
import { Multiplayer } from './net.js';
import { ChatUI } from './chat.js';

const $ = (s) => document.querySelector(s);
const DEFAULT_PKG = 'games/operasi-pelabuhan.bloxa';
const QUALITY = {
  high: { shadows: true, shadowMap: 2048, pixelRatio: 2, textureSize: 512, anisotropy: 8, pointLights: 5 },
  medium: { shadows: true, shadowMap: 1024, pixelRatio: 1.25, textureSize: 256, anisotropy: 4, pointLights: 3 },
  low: { shadows: false, shadowMap: 512, pixelRatio: 0.85, textureSize: 128, anisotropy: 1, pointLights: 0 },
};

const settings = Object.assign(
  { difficulty: 'normal', quality: matchMedia('(pointer: coarse)').matches ? 'medium' : 'high', sens: 1, fov: 78, volume: 0.8 },
  JSON.parse(localStorage.getItem('bloxa.player.settings') || '{}'),
);
const saveSettings = () => localStorage.setItem('bloxa.player.settings', JSON.stringify(settings));

class Game {
  constructor(pkg) {
    this.pkg = pkg;
    this.data = expandScene(pkg.scene);
    this.canvas = $('#view');
    this.audio = new GameAudio();
    this.hud = new Hud();
    this.chat = new ChatUI(this);
    this.input = new Input(this.canvas, $('#touch'));
    this.state = 'menu';
    this.time = 0;
    this.shake = 0;
    this.fpsAcc = 0; this.fpsN = 0; this.fps = 0;
    this.baseFov = settings.fov;
    this.renderer = new THREE.WebGLRenderer({ canvas: this.canvas, antialias: !this.input.isTouch, powerPreference: 'high-performance' });
    this.renderer.toneMapping = THREE.ACESFilmicToneMapping;
    this.renderer.toneMappingExposure = 1.0;
    this.renderer.outputColorSpace = THREE.SRGBColorSpace;
    this.renderer.autoClear = false;
    this.renderer.shadowMap.type = THREE.PCFSoftShadowMap;
    this.camera = new THREE.PerspectiveCamera(this.baseFov, innerWidth / innerHeight, 0.05, 1200);
    this.camera.rotation.order = 'YXZ';
    this.viewmodel = new ViewModel(innerWidth / innerHeight);
    addEventListener('resize', () => this.resize());
    this.input.onLockChange = (locked) => { if (!locked && this.state === 'playing' && !this.chatting) this.pause(); };
    this.input.onPause = () => { if (this.state === 'playing') this.pause(); };
    // emote menu (G / 😀): number keys on desktop, taps on touch screens
    const em = $('[data-emotes]');
    em.replaceChildren(...EMOTES.map((e, i) => {
      const b = document.createElement('button');
      b.innerHTML = '<i></i><span></span><small></small>';
      b.querySelector('i').textContent = e.icon;
      b.querySelector('span').textContent = e.label;
      b.querySelector('small').textContent = this.input.isTouch ? '' : `tombol ${i + 1}`;
      b.addEventListener('click', () => this.setEmote(e.key));
      b.addEventListener('touchstart', (ev) => { ev.preventDefault(); ev.stopPropagation(); this.setEmote(e.key); }, { passive: false });
      return b;
    }));
    this.build();
    this.loop = this.loop.bind(this);
    this.last = performance.now();
    requestAnimationFrame(this.loop);
  }

  build() {
    const q = QUALITY[settings.quality] || QUALITY.high;
    this.renderer.setPixelRatio(Math.min(devicePixelRatio || 1, q.pixelRatio));
    this.renderer.shadowMap.enabled = q.shadows;
    this.resize();
    if (this.mp) { this.mp.stop(); this.mp = null; }
    if (this.scene) this.disposeScene();
    this.scene = new THREE.Scene();
    this.world = new World(this.scene, this.data, q);
    this.fx = new Effects(this.scene);
    this.player = new Player(this, this.data);
    this.enemies = new Enemies(this, this.data, settings.difficulty);
    this.totalEnemies = this.enemies.list.length;
    this.buildPickups();
    this.logic = new Logic(this, this.data);
    this.logicStarted = false;
    this.avatar = new PlayerAvatar(this.scene);
    // games without weapons (parkour, collect…) start in third person, shooters in first person
    this.camDist = this.player.inventory.length ? 0 : 6;
    this.camCur = this.camDist;
    this.emote = null;
    this.hud.emoteMenu(false);
    this.hud.objective(this.data.objective?.title || this.data.name || 'Main', this.enemies.alive, this.totalEnemies);
    this.hud.banner(null);
    this.elapsed = 0;
    this.viewmodel.sun.color.copy(this.world.sunLight.color);
    this.applyCamera(0);
  }

  disposeScene() {
    this.scene.traverse((o) => {
      if (o.geometry) o.geometry.dispose();
    });
  }

  buildPickups() {
    this.pickups = [];
    const crateMat = new THREE.MeshStandardMaterial({ color: 0x3f4a33, roughness: 0.8 });
    const medMat = new THREE.MeshStandardMaterial({ color: 0xe8e6e0, roughness: 0.6 });
    const crossMat = new THREE.MeshStandardMaterial({ color: 0xcc2222, roughness: 0.6, emissive: 0x330000 });
    const gunMat = new THREE.MeshStandardMaterial({ color: 0x8c7b5c, roughness: 0.8 });
    const steel = new THREE.MeshStandardMaterial({ color: 0x2b2e33, roughness: 0.4, metalness: 0.8 });
    for (const p of this.data.pickups || []) {
      const g = new THREE.Group();
      if (p.kind === 'ammo') {
        const b = new THREE.Mesh(new THREE.BoxGeometry(0.5, 0.28, 0.3), crateMat); b.position.y = 0.14; g.add(b);
        const l = new THREE.Mesh(new THREE.BoxGeometry(0.52, 0.05, 0.1), new THREE.MeshStandardMaterial({ color: 0xd4b13a })); l.position.y = 0.2; g.add(l);
      } else if (p.kind === 'health') {
        const b = new THREE.Mesh(new THREE.BoxGeometry(0.42, 0.26, 0.3), medMat); b.position.y = 0.13; g.add(b);
        const c1 = new THREE.Mesh(new THREE.BoxGeometry(0.16, 0.02, 0.05), crossMat); c1.position.y = 0.265; g.add(c1);
        const c2 = new THREE.Mesh(new THREE.BoxGeometry(0.05, 0.02, 0.16), crossMat); c2.position.y = 0.265; g.add(c2);
      } else {
        const b = new THREE.Mesh(new THREE.BoxGeometry(0.08, 0.1, 1.1), gunMat); b.position.y = 0.06; g.add(b);
        const s = new THREE.Mesh(new THREE.CylinderGeometry(0.03, 0.03, 0.3, 10), steel); s.rotation.x = Math.PI / 2; s.position.set(0, 0.14, -0.05); g.add(s);
        g.rotation.y = 0.6;
      }
      g.traverse((o) => { if (o.isMesh) { o.castShadow = true; o.receiveShadow = true; } });
      g.position.set(...p.pos);
      this.scene.add(g);
      this.pickups.push({ ...p, mesh: g, taken: false });
    }
  }

  resize() {
    const w = innerWidth, h = innerHeight;
    this.renderer.setSize(w, h, false);
    if (this.camera) { this.camera.aspect = w / h; this.camera.updateProjectionMatrix(); }
    if (this.viewmodel) { this.viewmodel.camera.aspect = w / h; this.viewmodel.camera.updateProjectionMatrix(); }
  }

  // nearest hit among world and enemies
  traceShot(o, d, range) {
    const wHit = this.world.raycast(o, d, range);
    const eHit = this.enemies.raycast(o, d, wHit ? wHit.dist : range);
    if (eHit) return { enemy: eHit.enemy, part: eHit.part, dist: eHit.dist, point: eHit.point };
    return { hit: wHit };
  }

  start() {
    this.audio.init();
    this.audio.setVolume(settings.volume);
    this.state = 'playing';
    this.input.enabled = true;
    this.hud.show(true);
    $('#menu').hidden = true;
    this.input.lock();
    if (!this.logicStarted) { this.logicStarted = true; this.logic.start(); this.startMultiplayer(); }
  }

  /** Signed-in session from the host app (Desktop loopback api/session, or the Android BloxaHost bridge). */
  async hostSession() {
    if (EMBED) return null; // Studio test play stays offline
    if (window.BloxaHost && typeof window.BloxaHost.session === 'function') {
      try { const s = JSON.parse(window.BloxaHost.session() || 'null'); return s && s.accessToken ? s : null; } catch { return null; }
    }
    const id = GAME_ID();
    if (!id) return null;
    try {
      const r = await fetch(`../api/session?game=${encodeURIComponent(id)}`, { cache: 'no-store' });
      if (!r.ok) return null;
      const s = await r.json();
      return s && s.accessToken ? s : null;
    } catch { return null; }
  }

  async startMultiplayer() {
    const max = this.pkg.manifest.max_players || 1;
    if (max < 2 || this.mp) return;
    const s = await this.hostSession();
    if (!s) { this.hud.netStatus(max > 1 && !EMBED ? '👥 main sendiri (multiplayer butuh aplikasi BLOXA & akun)' : null); return; }
    s.gameId = s.gameId || GAME_ID();
    if (!/^[0-9a-f-]{36}$/.test(s.gameId || '')) { this.hud.netStatus('👥 main sendiri'); return; }
    this.mp = new Multiplayer(this, s, max);
    this.mp.start();
  }

  pause() {
    if (this.state !== 'playing') return;
    this.chat.close();
    this.state = 'paused';
    this.input.enabled = false;
    showMenu('pause', this);
  }

  resume() {
    this.state = 'playing';
    this.input.enabled = true;
    $('#menu').hidden = true;
    this.input.lock();
    this.last = performance.now();
  }

  restart() {
    this.build();
    this.start();
  }

  onEnemyKilled() {
    const left = this.enemies.alive;
    this.hud.objective(this.data.objective?.title || this.data.name || 'Main', left, this.totalEnemies);
    if (left === 0) {
      this.logic.fire('enemies_cleared');
      if (this.data.objective?.type === 'eliminate_all') setTimeout(() => this.finish(true), 1200);
    }
  }

  onPlayerDeath() {
    this.logic.fire('player_died');
    if (this.state !== 'playing') return;
    if (this.data.player.on_death === 'respawn') setTimeout(() => this.respawnPlayer(), 1100);
    else setTimeout(() => this.finish(false), 1800);
  }

  killPlayer() {
    if (!this.player.dead) this.player.die();
  }

  respawnPlayer() {
    if (this.state === 'ended') return;
    this.player.respawn(this.logic.respawnPoint());
  }

  finish(won, text) {
    if (this.state !== 'playing' && this.state !== 'paused') return;
    this.state = 'ended';
    this.input.enabled = false;
    this.input.unlock();
    this.audio.sfx(won ? 'win' : 'lose');
    this.records = won ? this.saveRecords() : null;
    showMenu(won ? 'win' : 'lose', this, text);
  }

  /** Local best time per game + badges (kept on this device). */
  saveRecords() {
    const key = `bloxa.record.${this.pkg.manifest.title}`;
    const best = parseFloat(localStorage.getItem(key) || 'Infinity');
    const newBest = this.elapsed < best;
    if (newBest) localStorage.setItem(key, String(this.elapsed));
    const badges = JSON.parse(localStorage.getItem('bloxa.badges') || '[]');
    const earned = [];
    const award = (id, label) => { if (!badges.includes(id)) { badges.push(id); earned.push(label); } };
    award('first_win', '🥇 Menang pertama');
    if (this.player.deaths === 0) award(`flawless:${this.pkg.manifest.title}`, `🛡️ Tanpa mati — ${this.pkg.manifest.title}`);
    if (this.logic.totalCoins && this.logic.coins >= this.logic.totalCoins) award(`coins:${this.pkg.manifest.title}`, `🪙 Kolektor — ${this.pkg.manifest.title}`);
    if (this.player.stats.heads >= 5) award('sharpshooter', '🎯 Jago tembak (5 tembakan kepala)');
    if (this.elapsed < 60) award('speedy', '⚡ Kilat (menang di bawah 1 menit)');
    localStorage.setItem('bloxa.badges', JSON.stringify(badges));
    return { best: newBest ? this.elapsed : best, newBest, earned };
  }

  updatePickups() {
    const pl = this.player;
    let prompt = null;
    for (const p of this.pickups) {
      if (p.taken) continue;
      const d = Math.hypot(p.pos[0] - pl.pos.x, p.pos[2] - pl.pos.z);
      const dy = Math.abs(p.pos[1] - pl.pos.y);
      if (d > 1.4 || dy > 1.2) continue;
      if (p.kind === 'health') {
        if (pl.health >= pl.maxHealth) continue;
        pl.health = Math.min(pl.maxHealth, pl.health + (p.amount || 50));
        this.take(p, `+${p.amount || 50} nyawa`);
      } else if (p.kind === 'ammo') {
        let any = false;
        for (const w of pl.inventory) {
          const max = w.def.reserve * 2;
          if (w.reserve < max) { w.reserve = Math.min(max, w.reserve + w.def.magazine * (p.amount || 2)); any = true; }
        }
        if (!any) continue;
        this.take(p, 'Amunisi diambil');
        if (pl.weapon) this.hud.weapon(pl.weapon);
      } else if (p.kind === 'weapon') {
        const def = this.data.weapons[p.weapon];
        prompt = this.input.isTouch ? `Ketuk AMBIL untuk ${def.name}` : `Tekan E untuk mengambil ${def.name}`;
        if (this.input.take('KeyE')) {
          pl.give(p.weapon);
          this.take(p, `${def.name} diambil`);
          pl.equip(pl.inventory.findIndex((w) => w.id === p.weapon));
          prompt = null;
        }
      }
    }
    this.hud.prompt(prompt);
  }

  take(p, text) {
    p.taken = true;
    p.mesh.visible = false;
    this.audio.pickup();
    this.hud.killfeed(text, false);
  }

  applyCamera(dt) {
    const pl = this.player;
    const cam = this.camera;
    const eye = pl.eye();
    // head bob
    if (pl.onGround && pl.speed > 0.5 && !pl.dead) {
      this.bobT = (this.bobT || 0) + dt * (pl.sprinting ? 12 : 8.5);
      const amp = (pl.sprinting ? 0.05 : 0.028) * (1 - pl.ads * 0.8);
      eye.y += Math.abs(Math.sin(this.bobT)) * amp;
      eye.x += Math.cos(this.bobT) * amp * 0.5 * Math.cos(pl.yaw);
      eye.z -= Math.cos(this.bobT) * amp * 0.5 * Math.sin(pl.yaw);
    }
    if (pl.dead) eye.y = pl.pos.y + 0.35;
    cam.position.copy(eye);
    let pitch = pl.pitch, yaw = pl.yaw;
    const w = pl.weapon ? pl.weapon.def : { ads_fov: this.baseFov };
    if (w.scope && pl.ads > 0.9) {
      const steady = this.input.down('ShiftLeft') ? 0.25 : 1;
      pitch += Math.sin(this.time * 0.9) * 0.004 * steady;
      yaw += Math.sin(this.time * 0.6 + 1) * 0.005 * steady;
    }
    this.shake = Math.max(0, this.shake - dt * 4);
    const sh = this.shake * 0.006;
    cam.rotation.set(pitch + (Math.random() - 0.5) * sh, yaw + (Math.random() - 0.5) * sh, pl.dead ? 0.6 : 0);
    const targetFov = this.baseFov + (w.ads_fov - this.baseFov) * easeInOut(pl.ads);
    const sprintFov = pl.sprinting ? 5 : 0;
    if (Math.abs(cam.fov - (targetFov + sprintFov)) > 0.01) {
      cam.fov += (targetFov + sprintFov - cam.fov) * Math.min(1, dt * 18 || 1);
      cam.updateProjectionMatrix();
    }
    // third-person camera (zoom with I / O, mouse wheel without weapons, pinch buttons on touch)
    const want = pl.ads > 0.3 ? 0 : Math.max(this.camDist, this.emote ? 4 : 0);
    this.camCur += (want - this.camCur) * Math.min(1, dt * 10 || 1);
    if (this.camCur > 0.3 && !pl.dead) {
      const dir = new THREE.Vector3(-Math.sin(yaw) * Math.cos(pitch), Math.sin(pitch), -Math.cos(yaw) * Math.cos(pitch));
      const back = dir.clone().negate();
      const from = eye.clone().add(new THREE.Vector3(0, 0.25, 0));
      let d = this.camCur;
      const hit = this.world.raycast(from, back, d + 0.3);
      if (hit) d = Math.max(0.2, hit.dist - 0.3); // never look through walls
      cam.position.copy(from).addScaledVector(back, d);
      // a little above and looking slightly down, so the character sits in the lower-middle of the screen
      const lift = Math.min(1.2, d * 0.14);
      if (!this.world.raycast(cam.position, new THREE.Vector3(0, 1, 0), lift + 0.2)) cam.position.y += lift;
      cam.rotation.x -= Math.min(0.16, d * 0.03);
    }
    this.world.sky.position.copy(cam.position);
  }

  setEmote(key) {
    this.emote = key;
    this.emoteStart = this.time;
    this.hud.emoteMenu(false);
  }

  loop(now) {
    requestAnimationFrame(this.loop);
    // rAF timestamps can be earlier than a performance.now() taken in a preceding task: never let dt go negative
    const dt = Math.max(0, Math.min(0.05, (now - this.last) / 1000));
    this.last = Math.max(this.last, now);
    this.fpsAcc += dt; this.fpsN++;
    if (this.fpsAcc > 0.5) { this.fps = Math.round(this.fpsN / this.fpsAcc); this.fpsAcc = 0; this.fpsN = 0; }

    // pointer lock can be refused (e.g. resuming too quickly after Esc): fall back to the pause menu
    if (this.state === 'playing' && !this.input.isTouch && !this.input.locked && !this.chatting) {
      this.unlockedFor = (this.unlockedFor || 0) + dt;
      if (this.unlockedFor > 0.8) { this.unlockedFor = 0; this.pause(); }
    } else this.unlockedFor = 0;

    if (this.state === 'playing') {
      this.time += dt;
      this.elapsed += dt;
      this.logic.pre(dt);
      const inp = this.input;
      if (inp.take('KeyI') || inp.take('ZoomIn')) this.camDist = Math.max(0, this.camDist - 2);
      if (inp.take('KeyO') || inp.take('ZoomOut')) this.camDist = Math.min(14, this.camDist + 2);
      if (!this.player.inventory.length && inp.wheel) { this.camDist = Math.max(0, Math.min(14, this.camDist + inp.wheel * 1.5)); inp.wheel = 0; }
      if (inp.take('KeyG') || inp.take('EmoteMenu')) this.hud.emoteMenu(!this.hud.emoteOpen);
      if ((inp.take('Enter') || inp.take('KeyT')) && this.chat.available) this.chat.open();
      if (this.hud.emoteOpen) {
        EMOTES.forEach((em, i) => { if (inp.take(`Digit${i + 1}`)) this.setEmote(em.key); });
        if (inp.take('Escape')) this.hud.emoteMenu(false);
      }
      for (const em of EMOTES) if (inp.take(`Emote:${em.key}`)) this.setEmote(em.key);
      this.player.update(dt, this.input, settings.sens);
      // moving or jumping ends an emote (after a short moment so the key press itself doesn't cancel it)
      if (this.emote && this.time - this.emoteStart > 0.3 && ((this.player.speed || 0) > 0.6 || !this.player.onGround)) this.emote = null;
      this.enemies.update(dt);
      this.updatePickups();
      this.logic.post(dt);
      if (this.mp) this.mp.update(dt);
      this.input.endFrame();
      this.applyCamera(dt);
      const pl = this.player;
      this.avatar.update(dt, { pos: pl.pos, yaw: pl.yaw, speed: pl.speed || 0, onGround: pl.onGround, crouch: (1.8 - pl.height) / 0.65,
        emote: this.emote, visible: this.camCur > 0.6, dead: pl.dead });
      const lowHp = pl.health / pl.maxHealth < 0.3 && !pl.dead;
      this.heartT = (this.heartT || 0) - dt;
      if (lowHp && this.heartT <= 0) { this.audio.heartbeat(); this.heartT = 0.9; }
      // crosshair spread in pixels
      const def = pl.weapon ? pl.weapon.def : null;
      const sp = (def && def.spread) || {};
      const moving = Math.min(1, (pl.speed || 0) / pl.move.walk);
      const spreadDeg = (sp.hip ?? 3) + moving * (sp.move ?? 2) + pl.bloom + (pl.onGround ? 0 : 4);
      const px = (Math.tan((spreadDeg * Math.PI) / 360) / Math.tan((this.camera.fov * Math.PI) / 360)) * (innerHeight / 2);
      this.hud.update(dt, pl, def ? px : -1, !!(def && def.scope && pl.ads > 0.9), this.fps);
      this.hud.time(this.elapsed);
      const reloadP = pl.reloadT >= 0 ? pl.reloadT / pl.reloadDur : -1;
      this.viewmodel.update({
        dt, ads: easeInOut(pl.ads), moving: pl.onGround ? Math.min(1, (pl.speed || 0) / 4) : 0, sprint: pl.sprinting,
        reload: reloadP, boltT: pl.boltT, lookDX: pl.lastLook?.[0] || 0, lookDY: pl.lastLook?.[1] || 0,
        hidden: !def || (def.scope && pl.ads > 0.9) || pl.dead || this.camCur > 0.3,
      });
      const wpn = pl.weapon;
      this.hud.message(pl.dead ? (this.data.player.on_death === 'respawn' ? 'Kamu jatuh! Kembali ke checkpoint…' : null)
        : wpn && wpn.mag === 0 && wpn.reserve === 0 ? 'Amunisi habis — ganti senjata' : wpn && pl.reloadT >= 0 ? 'Mengisi ulang…' : null);
    } else {
      // attract mode: slow orbit over the map behind the menu
      this.time += dt;
      const t = this.time * 0.05;
      const [x0, z0, x1, z1] = this.world.bounds;
      const cx = (x0 + x1) / 2, cz = (z0 + z1) / 2, r = Math.max(x1 - x0, z1 - z0) * 0.62;
      if (this.state === 'menu') {
        this.camera.position.set(cx + Math.sin(t) * r, 26, cz + Math.cos(t) * r);
        this.camera.lookAt(cx, 0, cz);
        this.world.sky.position.copy(this.camera.position);
      }
      this.viewmodel.update({ dt, ads: 0, moving: 0, sprint: false, reload: -1, boltT: 0, lookDX: 0, lookDY: 0, hidden: this.state === 'menu' });
    }
    this.fx.update(dt);
    if (this.audio.ctx) this.audio.updateListener(this.camera);

    const r = this.renderer;
    r.clear();
    r.render(this.scene, this.camera);
    if (this.state !== 'menu') {
      r.clearDepth();
      r.render(this.viewmodel.scene, this.viewmodel.camera);
    }
  }
}

const easeInOut = (t) => t * t * (3 - 2 * t);
// the game id comes from the package URL games/<uuid>.bloxa (Desktop/Android players), if any
const GAME_ID = () => { const m = /games\/([0-9a-f-]{36})\.bloxa$/.exec(new URLSearchParams(location.search).get('pkg') || ''); return m ? m[1] : null; };

// ---------------- menus ----------------
function setupSettings(onQualityChange) {
  const diff = $('#diff'), quality = $('#quality'), sens = $('#sens'), fov = $('#fov'), vol = $('#vol');
  diff.value = settings.difficulty; quality.value = settings.quality; sens.value = settings.sens; fov.value = settings.fov; vol.value = settings.volume;
  diff.onchange = () => { settings.difficulty = diff.value; saveSettings(); };
  quality.onchange = () => { settings.quality = quality.value; saveSettings(); onQualityChange?.(); };
  sens.oninput = () => { settings.sens = +sens.value; saveSettings(); };
  fov.oninput = () => { settings.fov = +fov.value; saveSettings(); if (game) { game.baseFov = settings.fov; } };
  vol.oninput = () => { settings.volume = +vol.value; saveSettings(); game?.audio.setVolume(settings.volume); };
}

let game = null;

function showMenu(kind, g, customText) {
  const menu = $('#menu');
  menu.hidden = false;
  const startBtn = $('#start');
  const stats = $('[data-menu-stats]');
  const title = $('[data-menu-title]');
  const desc = $('[data-menu-desc]');
  $('[data-keys]').hidden = g.input.isTouch || kind !== 'pause';
  stats.hidden = true;
  if (kind === 'pause') {
    title.textContent = 'Jeda';
    desc.textContent = g.data.objective?.brief || '';
    startBtn.textContent = 'Lanjutkan';
    startBtn.onclick = () => g.resume();
    addRestart(g);
  } else {
    const won = kind === 'win';
    const shooter = g.totalEnemies > 0;
    title.textContent = won ? (shooter ? 'Misi Berhasil' : 'Kamu Menang!') : (shooter ? 'Kamu Gugur' : 'Kamu Kalah');
    desc.textContent = customText || (won ? (shooter ? 'Area sudah bersih. Kerja bagus!' : 'Selamat, kamu berhasil menyelesaikan game ini.')
      : (shooter ? 'Musuh masih bertahan. Gunakan perlindungan dan coba lagi.' : 'Jangan menyerah, coba lagi!'));
    const s = g.player.stats;
    const acc = s.shots ? Math.round((s.hits / s.shots) * 100) : 0;
    const m = Math.floor(g.elapsed / 60), sec = Math.floor(g.elapsed % 60);
    const rows = [['Waktu', `${m}:${String(sec).padStart(2, '0')}`]];
    if (shooter) rows.push(['Musuh dilumpuhkan', `${g.totalEnemies - g.enemies.alive}/${g.totalEnemies}`], ['Akurasi', `${acc}%`], ['Tembakan kepala', `${s.heads}`]);
    if (g.logic.usesCoins) rows.push(['Koin', g.logic.totalCoins ? `${g.logic.coins}/${g.logic.totalCoins}` : `${g.logic.coins}`]);
    if (g.logic.usesScore) rows.push(['Skor', `${g.logic.score}`]);
    if (won && g.records) {
      const b = g.records.best;
      rows.push([g.records.newBest ? '🏆 Rekor baru!' : 'Rekor terbaik', `${Math.floor(b / 60)}:${String(Math.floor(b % 60)).padStart(2, '0')}`]);
      for (const e of g.records.earned) rows.push(['Lencana baru', e]);
    }
    stats.innerHTML = rows.map(([k, v]) => `<div class="stat"><span>${k}</span><b>${escapeHtml(v)}</b></div>`).join('');
    stats.hidden = false;
    startBtn.textContent = 'Main lagi';
    startBtn.onclick = () => { removeRestart(); g.restart(); };
    removeRestart();
  }
}

function addRestart(g) {
  if ($('#restart')) return;
  const b = document.createElement('button');
  b.id = 'restart';
  b.textContent = 'Ulang dari awal';
  b.onclick = () => { removeRestart(); g.restart(); };
  $('#start').after(b);
}
function removeRestart() { $('#restart')?.remove(); }

function showError(msg) {
  const e = $('#err');
  e.textContent = msg;
  e.hidden = false;
}

function presentPackage(pkg) {
  const s = pkg.scene;
  $('[data-menu-title]').textContent = pkg.manifest.title;
  document.title = `${pkg.manifest.title} — BLOXA`;
  $('[data-menu-desc]').textContent = s.description || '';
  const chips = [];
  if (s.genre) chips.push(s.genre.toUpperCase());
  const nEnemies = (s.enemies || []).length + (s.objects || []).filter((o) => o.type === 'enemy').length;
  if (nEnemies) chips.push(`${nEnemies} musuh`);
  if (Object.keys(s.weapons || {}).length) chips.push(`${Object.keys(s.weapons).length} senjata`);
  const nCoins = (s.objects || []).filter((o) => o.type === 'coin').length;
  if (nCoins) chips.push(`${nCoins} koin`);
  if ((s.rules || []).length) chips.push(`${s.rules.length} aturan`);
  chips.push('1 pemain');
  $('[data-menu-chips]').innerHTML = chips.map((c) => `<span class="chip">${escapeHtml(c)}</span>`).join('');
  $('[data-keys]').hidden = matchMedia('(pointer: coarse)').matches;
}

function escapeHtml(s) {
  return String(s).replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
}

async function boot(loader) {
  const startBtn = $('#start');
  startBtn.disabled = true;
  $('#err').hidden = true;
  try {
    const pkg = await loader();
    presentPackage(pkg);
    if (game) location.reload(); // simple + safe: one game per page
    game = new Game(pkg);
    window.__bloxa = game;
    startBtn.textContent = 'Main';
    startBtn.disabled = false;
    startBtn.onclick = () => game.start();
  } catch (err) {
    console.error(err);
    $('[data-menu-title]').textContent = 'Paket tidak bisa dibuka';
    $('[data-menu-desc]').textContent = '';
    showError(err.message || String(err));
  }
}

setupSettings(() => { if (game && game.state !== 'playing') { game.build(); } });
$('#openFile').onclick = () => $('#file').click();
$('#file').onchange = async (e) => {
  const f = e.target.files[0];
  if (!f) return;
  if (game) { // reload the page with the file is not possible; rebuild in place instead
    const buf = await f.arrayBuffer();
    try {
      const pkg = await loadPackageFromBuffer(buf);
      presentPackage(pkg);
      game.pkg = pkg; game.data = expandScene(pkg.scene); game.build();
    } catch (err) { showError(err.message); }
    return;
  }
  boot(async () => loadPackageFromBuffer(await f.arrayBuffer()));
};

// Embedded in BLOXA Studio ("Coba main"): the package arrives by postMessage from the same origin.
const EMBED = new URLSearchParams(location.search).get('embed') === '1';
function backToStudio() { parent.postMessage({ type: 'bloxa-exit' }, location.origin); }
if (EMBED) {
  $('#openFile').hidden = true;
  const back = document.createElement('button');
  back.id = 'backStudio';
  back.textContent = 'Kembali ke Studio';
  back.onclick = () => { game?.input.unlock(); backToStudio(); };
  $('#start').after(back);
  addEventListener('keydown', (e) => { if (e.code === 'F2') backToStudio(); });
}

if (!window.WebGLRenderingContext) {
  showError('Browser ini tidak mendukung WebGL.');
} else if (EMBED) {
  addEventListener('message', (e) => {
    if (e.origin !== location.origin || !e.data || e.data.type !== 'bloxa-load' || !(e.data.buffer instanceof ArrayBuffer)) return;
    boot(() => loadPackageFromBuffer(e.data.buffer));
  });
  parent.postMessage({ type: 'bloxa-ready' }, location.origin);
} else {
  const pkgUrl = new URLSearchParams(location.search).get('pkg') || DEFAULT_PKG;
  if (!/^[A-Za-z0-9_./-]+\.bloxa$/.test(pkgUrl) || pkgUrl.includes('..') || pkgUrl.startsWith('/')) showError('Alamat paket tidak valid.');
  else boot(() => loadPackageFromUrl(pkgUrl));
}
