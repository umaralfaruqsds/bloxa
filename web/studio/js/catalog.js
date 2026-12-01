// What creators can place, in what order the hotbar shows it, and friendly defaults.

export const CATALOG = [
  { type: 'block', icon: '⬛', label: 'Blok', props: { size: [2, 2, 2], material: 'concrete', color: '#c9c3b5' } },
  { type: 'block', key: 'floor', icon: '▭', label: 'Lantai', props: { size: [8, 0.5, 8], material: 'grass', color: '#ffffff' } },
  { type: 'block', key: 'wall', icon: '▮', label: 'Dinding', props: { size: [6, 3, 0.4], material: 'brick', color: '#ffffff' } },
  { type: 'stairs', icon: '🪜', label: 'Tangga', props: { size: [2, 2, 4], material: 'concrete', color: '#c9c3b5', rot: 0 } },
  { type: 'spawn', icon: '🚩', label: 'Mulai', props: { size: [1, 1, 1], yaw: 0 }, single: true },
  { type: 'checkpoint', icon: '💠', label: 'Checkpoint', props: {} },
  { type: 'finish', icon: '🏁', label: 'Finish', props: {}, rule: (id) => ({ when: { event: 'touch', target: id }, do: [{ action: 'win' }] }) },
  { type: 'coin', icon: '🪙', label: 'Koin', props: { value: 1 } },
  { type: 'hazard', icon: '🔥', label: 'Lava', props: { size: [4, 0.4, 4] }, rule: (id) => ({ when: { event: 'touch', target: id }, do: [{ action: 'kill' }] }) },
  { type: 'door', icon: '🚪', label: 'Pintu', props: { size: [2, 3, 0.3], color: '#8b5a2b', open: false } },
  { type: 'mover', icon: '↔️', label: 'Platform gerak', props: { size: [3, 0.4, 3], color: '#7b61ff', move: [4, 0, 0], speed: 2 } },
  { type: 'trampoline', icon: '🦘', label: 'Trampolin', props: { size: [2, 0.3, 2], color: '#22d3ee', power: 13 } },
  { type: 'enemy', icon: '🧍', label: 'Musuh', props: { enemy: 'rifleman', yaw: 180, static: false } },
  { type: 'weapon', icon: '🔫', label: 'Senjata', props: { weapon: 'bx4' } },
  { type: 'health', icon: '❤️', label: 'Nyawa', props: { amount: 50 } },
  { type: 'ammo', icon: '📦', label: 'Amunisi', props: { amount: 2 } },
  { type: 'light', icon: '💡', label: 'Lampu', props: { color: '#ffe6b0', intensity: 16, range: 16 } },
  { type: 'sign', icon: '🪧', label: 'Papan teks', props: { text: 'Halo!', size: [2.4, 1.2, 0.1], yaw: 0 } },
];

export const TYPE_LABEL = {
  block: 'Blok', stairs: 'Tangga', spawn: 'Titik mulai', checkpoint: 'Checkpoint', finish: 'Finish', coin: 'Koin', hazard: 'Lava',
  door: 'Pintu', mover: 'Platform gerak', trampoline: 'Trampolin', enemy: 'Musuh', weapon: 'Senjata', health: 'Kotak nyawa',
  ammo: 'Kotak amunisi', light: 'Lampu', sign: 'Papan teks',
};
export const TYPE_ICON = Object.fromEntries(CATALOG.filter((c) => !c.key).map((c) => [c.type, c.icon]));

export const MATERIAL_LABEL = {
  concrete: 'Beton', grass: 'Rumput', brick: 'Bata', wood: 'Kayu', metal: 'Logam', container: 'Peti kemas', roof: 'Seng',
  asphalt: 'Aspal', sandbag: 'Karung pasir', dirt: 'Tanah', ice: 'Es', lava: 'Lava', paint: 'Polos', hazard: 'Garis bahaya',
  glass: 'Kaca', water: 'Air', lamp: 'Lampu menyala',
};

export const COLORS = ['#ffffff', '#c9c3b5', '#8a8f94', '#2b2e33', '#e2552a', '#f5c542', '#3d7a4a', '#22d3ee', '#2f5d8c', '#7b61ff', '#c44f9a', '#8b5a2b'];

export const EVENT_LABEL = {
  start: 'game dimulai',
  touch: 'pemain menyentuh',
  coins_at_least: 'koin terkumpul paling sedikit',
  score_at_least: 'skor paling sedikit',
  enemies_cleared: 'semua musuh kalah',
  timer_done: 'waktu habis',
  player_died: 'pemain mati',
  every: 'setiap',
};

export const ACTION_LABEL = {
  win: 'pemain menang', lose: 'pemain kalah', kill: 'pemain mati', respawn: 'kembali ke checkpoint',
  add_score: 'tambah skor', add_coins: 'tambah koin', open: 'buka', close: 'tutup',
  show: 'munculkan', hide: 'sembunyikan', message: 'tampilkan pesan', start_timer: 'mulai hitung mundur', sound: 'mainkan suara',
  set_var: 'atur variabel', change_var: 'ubah variabel', move_by: 'gerakkan', teleport: 'pindahkan pemain ke',
  wait: 'tunggu', repeat: 'ulangi', if: 'jika',
};
export const COND_LEFT_LABEL = { var: 'variabel', coins: 'koin', score: 'skor', health: 'nyawa', timer: 'sisa waktu' };

export const SOUND_LABEL = { coin: 'Koin', win: 'Menang', lose: 'Kalah', alarm: 'Alarm', jump: 'Lompat', click: 'Klik' };

export const SKIES = {
  siang: { label: 'Siang', env: { sky: { zenith: '#3a6fd1', horizon: '#bfe0ff', ground: '#3b4a2f' }, sun: { direction: [0.4, 0.8, 0.3], color: '#fff6e0', intensity: 2.6 },
    ambient: { sky: '#cfe4ff', ground: '#5b6b4a', intensity: 1.0 }, fog: { color: '#bfe0ff', density: 0.006 } } },
  senja: { label: 'Senja', env: { sky: { zenith: '#1d2c4f', horizon: '#e39a62', ground: '#2b2622' }, sun: { direction: [0.55, 0.32, 0.77], color: '#ffc08a', intensity: 3.0 },
    ambient: { sky: '#8ea4c9', ground: '#5a4636', intensity: 0.9 }, fog: { color: '#b88a72', density: 0.009 } } },
  malam: { label: 'Malam', env: { sky: { zenith: '#05070f', horizon: '#1c2440', ground: '#0b0d12' }, sun: { direction: [-0.3, 0.6, -0.4], color: '#9fb4ff', intensity: 0.7 },
    ambient: { sky: '#3a4a7a', ground: '#151820', intensity: 0.55 }, fog: { color: '#141a2c', density: 0.012 } } },
};

// Weapons / enemies a Studio game gets when it uses them (same tuning as the BLOXA FPS sample).
export const DEFAULT_WEAPONS = {
  bx4: { name: 'BX-4 Karabin', mode: 'auto', damage: 31, headshot: 2.4, rpm: 720, magazine: 30, reserve: 150, reload: 2.3, reload_empty: 2.9,
    spread: { hip: 3.2, ads: 0.12, move: 2.6 }, recoil: { vertical: 0.62, horizontal: 0.28 }, range: 220, falloff: { start: 35, end: 95, min: 0.65 },
    ads_fov: 50, ads_time: 0.2, model: 'rifle', sound: 'rifle' },
  p9: { name: 'P9 Pistol', mode: 'semi', damage: 26, headshot: 2.2, rpm: 420, magazine: 15, reserve: 60, reload: 1.5, reload_empty: 1.9,
    spread: { hip: 2.2, ads: 0.35, move: 1.8 }, recoil: { vertical: 1.1, horizontal: 0.45 }, range: 120, falloff: { start: 18, end: 50, min: 0.55 },
    ads_fov: 62, ads_time: 0.14, model: 'pistol', sound: 'pistol' },
  mr21: { name: 'MR-21 Senapan Runduk', mode: 'bolt', damage: 105, headshot: 3.0, rpm: 46, magazine: 5, reserve: 20, reload: 3.1, reload_empty: 3.6,
    spread: { hip: 6.5, ads: 0, move: 4 }, recoil: { vertical: 3.2, horizontal: 0.8 }, range: 400, falloff: { start: 300, end: 400, min: 0.9 },
    ads_fov: 16, ads_time: 0.3, scope: true, model: 'sniper', sound: 'sniper' },
};
export const WEAPON_LABEL = { bx4: 'Karabin', p9: 'Pistol', mr21: 'Senapan runduk' };
export const DEFAULT_ENEMIES = {
  rifleman: { name: 'Penembak', health: 100, damage: 9, rpm: 520, burst: [3, 6], spread: 4.6, reaction: 0.6, view: 70, fov: 115, walk: 1.6, run: 3.6, range: 20, outfit: '#4b5337', sound: 'rifle' },
  gunner: { name: 'Penyerbu', health: 90, damage: 6, rpm: 820, burst: [4, 8], spread: 7, reaction: 0.45, view: 45, fov: 120, walk: 1.8, run: 4.3, range: 9, outfit: '#3f4a57', sound: 'smg' },
  sniper: { name: 'Penembak Jitu', health: 80, damage: 55, rpm: 38, burst: [1, 1], spread: 0.9, reaction: 1.6, view: 80, fov: 70, walk: 1.4, run: 3, range: 60, outfit: '#33402c', sound: 'sniper', glint: true },
};
export const ENEMY_LABEL = { rifleman: 'Penembak', gunner: 'Penyerbu', sniper: 'Penembak jitu' };
