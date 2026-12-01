// Stage 2: templates. Each template builds an ordinary Studio project (objects + rules), fully editable afterwards.
import { blankProject } from './doc.js';

class Builder {
  constructor(name, opts) {
    this.p = Object.assign(blankProject(), { name, objects: [], rules: [], variables: [] }, opts);
    this.n = 0;
  }
  add(type, pos, props = {}) {
    const id = `${props.key || type}${++this.n}`;
    delete props.key;
    this.p.objects.push({ id, type, pos, ...props });
    return id;
  }
  block(pos, size, material = 'concrete', color = '#ffffff', extra = {}) { return this.add('block', pos, { size, material, color, ...extra }); }
  rule(when, ...actions) { this.p.rules.push({ id: `r${++this.n}`, when, do: actions }); }
  done() { this.p.nextId = this.n + 1; return this.p; }
}

function parkour() {
  const b = new Builder('Parkour Lava', { goal: 'Capai garis finish', sky: 'siang', onDeath: 'respawn',
    description: 'Lompati balok di atas lava, naik platform bergerak, dan capai garis finish.' });
  b.block([0, -0.5, 8], [12, 1, 10], 'grass', '#ffffff', { name: 'Pulau mulai' });
  b.add('spawn', [0, 0.5, 11], { size: [1, 1, 1], yaw: 0 });
  b.add('sign', [0, 2, 5], { text: 'Hati-hati lava! Checkpoint menyimpan posisimu.', size: [3.4, 1.3, 0.1] });
  const lava = b.add('hazard', [0, -0.4, -22], { size: [40, 0.4, 50], name: 'Lautan lava' });
  b.rule({ event: 'touch', target: lava }, { action: 'kill' });
  const steps = [[0, 0.5, 1], [2.5, 1, -2.5], [-1, 1.5, -6], [-4, 2, -9.5]];
  steps.forEach(([x, y, z], i) => { b.block([x, y, z], [2, 1, 2], 'wood', '#ffffff'); if (i % 2) b.add('coin', [x, y + 1.5, z]); });
  b.add('checkpoint', [-4, 2.56, -9.5]);
  b.add('mover', [-4, 2, -14], { size: [2.5, 0.4, 2.5], move: [8, 0, 0], speed: 2 });
  b.block([6, 2, -18], [3, 1, 3], 'metal', '#c9c3b5');
  b.add('coin', [6, 3.5, -18]);
  b.add('trampoline', [3, 2.65, -21], { size: [2, 0.3, 2], power: 14 });
  b.block([0, 6, -26], [6, 1, 5], 'concrete', '#c9c3b5', { name: 'Puncak' });
  b.add('checkpoint', [-1.5, 6.56, -25]);
  const fin = b.add('finish', [1, 6.56, -27]);
  b.rule({ event: 'touch', target: fin }, { action: 'win', text: 'Parkour selesai dalam {waktu} detik!' });
  b.rule({ event: 'start' }, { action: 'message', text: 'Capai garis finish di puncak!', seconds: 3 });
  return b.done();
}

function koin() {
  const b = new Builder('Buru Koin', { goal: 'Kumpulkan 15 koin dalam 60 detik', sky: 'siang', onDeath: 'respawn',
    description: 'Kumpulkan semua koin sebelum waktu habis. Beberapa koin ada di atas balok — lompat!' });
  b.block([0, -0.5, 0], [44, 1, 44], 'grass', '#ffffff', { name: 'Lapangan' });
  b.add('spawn', [0, 0.5, 0], { size: [1, 1, 1], yaw: 0 });
  let seed = 7;
  const rnd = () => ((seed = (seed * 16807) % 2147483647) / 2147483647);
  for (let i = 0; i < 15; i++) {
    const a = (i / 15) * Math.PI * 2, r = 6 + rnd() * 12;
    const x = Math.round(Math.cos(a) * r * 2) / 2, z = Math.round(Math.sin(a) * r * 2) / 2;
    if (i % 3 === 0) { const h = 1 + Math.floor(rnd() * 3) * 0.5; b.block([x, h / 2, z], [2, h, 2], 'wood', '#ffffff'); b.add('coin', [x, h + 1, z]); }
    else b.add('coin', [x, 1, z]);
  }
  for (let i = 0; i < 6; i++) b.block([-18 + i * 7, 1.5, -20], [2, 3, 2], 'brick', '#ffffff');
  b.rule({ event: 'start' }, { action: 'start_timer', seconds: 60 }, { action: 'message', text: 'Kumpulkan 15 koin dalam 60 detik!', seconds: 3 });
  b.rule({ event: 'coins_at_least', count: 15 }, { action: 'win', text: 'Semua koin terkumpul dengan sisa {waktu} detik!' });
  b.rule({ event: 'timer_done' }, { action: 'lose', text: 'Waktu habis! Kamu mendapat {koin} koin.' });
  return b.done();
}

function balap() {
  const b = new Builder('Balap Waktu', { goal: 'Capai finish sebelum waktu habis', sky: 'senja', onDeath: 'respawn',
    description: 'Lari secepat mungkin melewati lintasan berliku. Checkpoint menyimpan posisimu.' });
  const track = [[0, 0, 0, 6, 30], [-9, 0, -18, 24, 6], [-18, 0, -36, 6, 30], [-9, 0, -54, 24, 6], [0, 0, -72, 6, 30]];
  track.forEach(([x, , z, w, d]) => b.block([x, -0.5, z], [w, 1, d], 'asphalt', '#ffffff'));
  b.add('spawn', [0, 0.5, 12], { size: [1, 1, 1], yaw: 0 });
  b.add('checkpoint', [-18, 0.06, -24]);
  b.add('checkpoint', [-9, 0.06, -54]);
  b.add('hazard', [-9, -0.3, -36], { size: [10, 0.4, 20], name: 'Kolam lava' });
  b.block([0, 0.6, -6], [2, 1.2, 0.6], 'hazard', '#ffffff');
  b.block([-18, 0.6, -44], [2, 1.2, 0.6], 'hazard', '#ffffff');
  b.add('trampoline', [0, 0.15, -64], { size: [3, 0.3, 2], power: 10 });
  const fin = b.add('finish', [0, 0.06, -84]);
  b.p.rules.push({ id: 'r_lava', when: { event: 'touch', target: b.p.objects.find((o) => o.type === 'hazard').id }, do: [{ action: 'kill' }] });
  b.rule({ event: 'start' }, { action: 'message', text: '3… 2… 1… LARI!', seconds: 2 }, { action: 'start_timer', seconds: 75 }, { action: 'sound', sound: 'alarm' });
  b.rule({ event: 'touch', target: fin }, { action: 'win', text: 'Finish! Sisa waktu {waktu} detik.' });
  b.rule({ event: 'timer_done' }, { action: 'lose', text: 'Waktu habis! Coba lagi lebih cepat.' });
  return b.done();
}

function arena() {
  const b = new Builder('Arena Tembak', { goal: 'Lumpuhkan semua musuh', sky: 'senja', onDeath: 'lose', loadout: ['bx4', 'p9'],
    description: 'Arena tertutup penuh peti perlindungan. Kalahkan semua musuh untuk menang.' });
  b.block([0, -0.5, 0], [50, 1, 50], 'asphalt', '#ffffff', { name: 'Lantai arena' });
  for (const [x, z, w, d] of [[0, -25, 50, 1], [0, 25, 50, 1], [-25, 0, 1, 50], [25, 0, 1, 50]]) b.block([x, 2, z], [w, 4, d], 'concrete', '#c9c3b5');
  b.add('spawn', [0, 0.5, 20], { size: [1, 1, 1], yaw: 0 });
  for (const [x, z] of [[-6, 12], [7, 10], [-12, 2], [0, 0], [12, -2], [-7, -10], [6, -12], [-16, -16], [16, 15]]) b.block([x, 0.6, z], [1.2, 1.2, 1.2], 'wood', '#ffffff');
  for (const [x, z] of [[-10, 6], [10, 4], [0, -6]]) b.block([x, 0.5, z], [4, 1, 0.6], 'sandbag', '#ffffff');
  for (const [x, z, t] of [[-12, -18, 'rifleman'], [12, -18, 'rifleman'], [0, -20, 'gunner'], [-18, -4, 'gunner'], [18, -6, 'rifleman'], [0, -10, 'gunner']]) b.add('enemy', [x, 0, z], { enemy: t, yaw: 0 });
  b.add('health', [-20, 0, 20], { amount: 50 }); b.add('health', [20, 0, -20], { amount: 50 });
  b.add('ammo', [20, 0, 20], { amount: 2 }); b.add('ammo', [-20, 0, -20], { amount: 2 });
  b.add('light', [0, 6, 0], { color: '#ffe6b0', intensity: 30, range: 30 });
  b.rule({ event: 'start' }, { action: 'message', text: 'Bersihkan arena!', seconds: 2 });
  b.rule({ event: 'enemies_cleared' }, { action: 'win', text: 'Arena bersih dalam {waktu} detik!' });
  return b.done();
}

function harta() {
  const b = new Builder('Cari Harta', { goal: 'Temukan kunci dan buka ruang harta', sky: 'malam', onDeath: 'respawn',
    description: 'Jelajahi labirin malam hari, temukan kunci emas, lalu buka pintu ruang harta karun.' });
  b.block([0, -0.5, 0], [40, 1, 40], 'dirt', '#ffffff', { name: 'Tanah' });
  b.add('spawn', [-16, 0.5, 16], { size: [1, 1, 1], yaw: 90 });
  const walls = [[-10, 10, 0.6, 20], [0, 6, 20, 0.6], [6, -2, 0.6, 16], [-6, -6, 12, 0.6], [-14, -2, 0.6, 12], [12, 12, 0.6, 12], [2, 16, 12, 0.6]];
  walls.forEach(([x, z, w, d]) => b.block([x, 1.5, z], [w, 3, d], 'brick', '#ffffff'));
  for (const [x, z] of [[-16, 10], [12, 2], [-2, -14]]) b.add('light', [x, 2.6, z], { color: '#ffb347', intensity: 14, range: 12 });
  const key = b.add('coin', [14, 1, 16], { name: 'Kunci emas', value: 1 });
  void key;
  b.add('hazard', [0, -0.3, 0], { size: [4, 0.4, 4], name: 'Jebakan api' });
  b.p.rules.push({ id: 'r_jebakan', when: { event: 'touch', target: b.p.objects.find((o) => o.type === 'hazard').id }, do: [{ action: 'kill' }] });
  // treasure room in the north-west corner
  b.block([-14, 1.5, -12], [12, 3, 0.4], 'metal', '#8a8f94');
  b.block([-8.2, 1.5, -16], [0.4, 3, 8], 'metal', '#8a8f94');
  const door = b.add('door', [-11, 1.5, -12], { size: [3, 3, 0.4], color: '#c9a227', name: 'Pintu harta' });
  void door;
  const chest = b.add('finish', [-15, 0.06, -16], { size: [2, 0.12, 2], color: '#f5c542', name: 'Harta karun' });
  b.add('sign', [-6, 2, 14], { text: 'Cari KUNCI EMAS di labirin…', size: [3, 1.2, 0.1], yaw: 90 });
  b.rule({ event: 'start' }, { action: 'message', text: 'Temukan kunci emas!', seconds: 3 });
  b.rule({ event: 'coins_at_least', count: 1 }, { action: 'open', target: door }, { action: 'message', text: 'Pintu harta terbuka di barat laut!', seconds: 3 }, { action: 'sound', sound: 'alarm' });
  b.rule({ event: 'touch', target: chest }, { action: 'win', text: 'Kamu menemukan harta karun!' });
  return b.done();
}

function bertahan() {
  const b = new Builder('Bertahan Hidup', { goal: 'Bertahan 60 detik', sky: 'senja', onDeath: 'lose',
    description: 'Dinding lava bergerak bolak-balik di pulau kecil. Bertahan selama 60 detik! (Contoh blok kode: ulangi, tunggu, gerakkan, variabel.)' });
  b.p.variables = [{ name: 'Detik bertahan', value: 0, show: true }];
  b.block([0, -0.5, 0], [24, 1, 24], 'concrete', '#c9c3b5', { name: 'Pulau' });
  b.add('hazard', [0, -1, 0], { size: [80, 0.4, 80], name: 'Lava bawah' });
  b.add('spawn', [0, 0.5, 8], { size: [1, 1, 1], yaw: 0 });
  const wallA = b.add('block', [-10, 1, -4], { size: [2, 2, 10], material: 'lava', color: '#ffffff', name: 'Dinding lava A' });
  const wallB = b.add('block', [10, 1, 5], { size: [2, 2, 10], material: 'lava', color: '#ffffff', name: 'Dinding lava B' });
  for (const [x, z] of [[-4, -8], [4, 8], [6, -6]]) b.block([x, 0.6, z], [1.2, 1.2, 1.2], 'wood', '#ffffff');
  const lavaFloor = b.p.objects.find((o) => o.name === 'Lava bawah').id;
  b.rule({ event: 'touch', target: lavaFloor }, { action: 'kill' });
  b.rule({ event: 'touch', target: wallA }, { action: 'kill' });
  b.rule({ event: 'touch', target: wallB }, { action: 'kill' });
  b.rule({ event: 'start' }, { action: 'start_timer', seconds: 60 }, { action: 'message', text: 'Bertahan 60 detik!', seconds: 3 });
  b.p.rules.push({ id: 'r_gerakA', when: { event: 'start' }, blocks: true, do: [
    { action: 'repeat', times: 20, do: [
      { action: 'move_by', target: wallA, by: [20, 0, 0], seconds: 2.5 }, { action: 'wait', seconds: 3 },
      { action: 'move_by', target: wallA, by: [-20, 0, 0], seconds: 2.5 }, { action: 'wait', seconds: 3 }] }] });
  b.p.rules.push({ id: 'r_gerakB', when: { event: 'start' }, blocks: true, do: [
    { action: 'wait', seconds: 1.5 },
    { action: 'repeat', times: 20, do: [
      { action: 'move_by', target: wallB, by: [-20, 0, 0], seconds: 2 }, { action: 'wait', seconds: 2.5 },
      { action: 'move_by', target: wallB, by: [20, 0, 0], seconds: 2 }, { action: 'wait', seconds: 2.5 }] }] });
  b.p.rules.push({ id: 'r_hitung', when: { event: 'every', seconds: 1 }, blocks: true, do: [
    { action: 'change_var', name: 'Detik bertahan', amount: 1 },
    { action: 'if', cond: { kind: 'compare', left: 'var', name: 'Detik bertahan', op: '==', value: 30 },
      then: [{ action: 'message', text: 'Setengah jalan! {Detik bertahan} detik.', seconds: 2 }], else: [] }] });
  b.rule({ event: 'timer_done' }, { action: 'win', text: 'Kamu bertahan {Detik bertahan} detik!' });
  return b.done();
}

export const TEMPLATES = [
  { key: 'kosong', icon: '🌱', title: 'Dunia kosong', desc: 'Lantai rumput + titik mulai', build: () => blankProject() },
  { key: 'parkour', icon: '🏃', title: 'Parkour', desc: 'Lompat balok di atas lava, checkpoint, finish', build: parkour },
  { key: 'koin', icon: '🪙', title: 'Buru Koin', desc: 'Kumpulkan 15 koin dalam 60 detik', build: koin },
  { key: 'balap', icon: '⏱️', title: 'Balap Waktu', desc: 'Lintasan berliku melawan waktu', build: balap },
  { key: 'arena', icon: '🔫', title: 'Arena Tembak', desc: 'Kalahkan semua musuh dengan senjata', build: arena },
  { key: 'harta', icon: '🗝️', title: 'Cari Harta', desc: 'Kunci emas membuka ruang harta', build: harta },
  { key: 'bertahan', icon: '🔥', title: 'Bertahan Hidup', desc: 'Dinding lava bergerak (contoh blok kode)', build: bertahan },
];
