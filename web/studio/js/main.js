// BLOXA Studio — entry point.
import { Doc, blankProject } from './doc.js';
import { CATALOG } from './catalog.js';
import { Editor, isTyping } from './editor.js';
import { Panel, displayName } from './panel.js';
import { makeZip } from './zip.js';
import { BlockEditor } from './blocks.js';
import { TEMPLATES } from './templates.js';
import { validateManifest, validateScene, loadPackageFromBuffer, loadPackageFromUrl } from '../../play/js/package.js';

const $ = (s) => document.querySelector(s);
const TOUCH = matchMedia('(pointer: coarse)').matches;
document.body.classList.toggle('touch', TOUCH);

// ---- Android app bridge (BLOXA Studio inside the BLOXA Android app) -------------------------------
const NATIVE = window.BloxaAndroid || null;
const nativePending = new Map();
let nativeReq = 0;
window.__bloxaNative = (id, res) => { const p = nativePending.get(id); if (p) { nativePending.delete(id); p(res); } };
function nativeCall(fn, ...args) {
  return new Promise((resolve) => { const id = ++nativeReq; nativePending.set(id, resolve); NATIVE[fn](id, ...args); });
}
function b64url(bytes) {
  let bin = '';
  for (let i = 0; i < bytes.length; i += 0x8000) bin += String.fromCharCode.apply(null, bytes.subarray(i, i + 0x8000));
  return btoa(bin).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}
const AUTOSAVE = 'bloxa.studio.project';

let doc = new Doc(blankProject());
let editor, panel, blocks;

// ---- toast ----------------------------------------------------------------------------------
let toastEl, toastT;
function toast(msg, err = false) {
  if (!toastEl) { toastEl = document.createElement('div'); document.body.append(toastEl); }
  toastEl.className = `toast${err ? ' err' : ''}`;
  toastEl.textContent = msg;
  toastEl.hidden = false;
  clearTimeout(toastT);
  toastT = setTimeout(() => { toastEl.hidden = true; }, err ? 5000 : 2600);
}

// ---- package build ------------------------------------------------------------------------
function buildPackage() {
  const manifest = doc.manifest();
  const scene = doc.toScene();
  validateManifest(manifest);
  validateScene(scene);
  if (!doc.objects.some((o) => o.type === 'spawn')) throw new Error('Taruh 🚩 Titik mulai dulu supaya pemain tahu harus muncul di mana.');
  if ((doc.p.looseBlocks || []).some((l) => l.do.length)) toast('Ada blok yang belum terpasang ke KETIKA — blok itu tidak ikut dijalankan.', true);
  const zip = makeZip([
    { name: 'manifest.json', data: JSON.stringify(manifest, null, 2) },
    { name: 'scenes/main.json', data: JSON.stringify(scene) },
  ]);
  return { manifest, scene, zip };
}

function slug(s) { return (s || 'game').toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, '').slice(0, 40) || 'game'; }

// ---- project lifecycle -------------------------------------------------------------------------
function setDoc(project, label) {
  doc = new Doc(project);
  editor.doc = doc;
  panel.doc = doc;
  doc.on(onDocChange);
  doc.on((kind) => { if (kind === 'world') editor.applySky(); editor.sync(); panel.render(); });
  doc.on(() => { if (!panel.typing) panel.render(); });
  doc.on(() => blocks.render());
  editor.applySky();
  editor.select(null);
  editor.sync();
  const spawn = doc.objects.find((o) => o.type === 'spawn');
  if (spawn) { editor.target.set(spawn.pos[0], 0, spawn.pos[2] - 4); editor.dist = 34; }
  panel.show(null);
  onDocChange();
  if (label) toast(label);
}

let saveT;
function onDocChange() {
  $('#gname').textContent = doc.p.name;
  $('#dirty').textContent = doc.dirty ? '● belum disimpan' : '';
  $('#undo').disabled = !doc.undoStack.length;
  $('#redo').disabled = !doc.redoStack.length;
  clearTimeout(saveT);
  saveT = setTimeout(() => {
    try { localStorage.setItem(AUTOSAVE, JSON.stringify(doc.p)); } catch { /* too big for local storage: skip autosave */ }
  }, 800);
  updateHint();
}

async function openBuffer(buf, label) {
  const pkg = await loadPackageFromBuffer(buf);
  setDoc(Doc.fromScene(pkg.scene, pkg.manifest), label || `${pkg.manifest.title} dibuka`);
}

// ---- hint + tools ------------------------------------------------------------------------------
function updateHint() {
  const hint = $('#hint');
  if (TOUCH) {
    if (editor.placing) hint.innerHTML = `<b>Ketuk</b> dunia untuk menaruh ${editor.placing.label}`;
    else if (editor.selected) hint.innerHTML = '<b>Seret</b> benda terpilih atau panahnya · ketuk benda lain untuk memilihnya · mode <b>Ukuran</b>: seret kotak di sisi';
    else hint.innerHTML = '<b>Ketuk benda</b> di bawah lalu ketuk dunia · <b>1 jari</b>: putar kamera · <b>2 jari</b>: geser & zoom';
  } else if (editor.placing) hint.innerHTML = `<b>Klik</b> untuk menaruh ${editor.placing.label} · <b>Shift+klik</b> taruh banyak · <b>Esc</b> batal`;
  else if (editor.selected) hint.innerHTML = '<b>Geser</b> benda atau panahnya untuk memindah · <b>Ukuran</b>: tarik kotak di sisi · <b>Delete</b> hapus';
  else hint.innerHTML = '<b>Pilih benda</b> di bawah lalu klik di dunia · <b>Klik kanan + geser</b> putar kamera · <b>Scroll</b> zoom · <b>WASD</b> jalan';
  $('#placing').hidden = !editor.placing;
  $('#tools').hidden = !editor.selected || !!editor.placing;
  $('#tMove').classList.toggle('on', editor.mode === 'move');
  $('#tSize').classList.toggle('on', editor.mode === 'size');
  for (const b of document.querySelectorAll('.item')) b.classList.toggle('on', editor.placing && b.dataset.idx === String(CATALOG.indexOf(editor.placing)));
}

function setMode(m) { editor.mode = m; editor.updateSelection(); updateHint(); }

function rotateSelected() {
  const o = doc.get(editor.selected);
  if (!o) return;
  const patch = {};
  if (o.size && !['sign'].includes(o.type)) patch.size = [o.size[2], o.size[1], o.size[0]];
  if ('yaw' in o || ['sign', 'spawn', 'enemy'].includes(o.type)) patch.yaw = ((o.yaw || 0) + 90) % 360;
  if (o.type === 'stairs') { patch.rot = ((o.rot || 0) + 90) % 360; }
  if (o.type === 'mover' && o.move) patch.move = [-o.move[2], o.move[1], o.move[0]];
  doc.update(o.id, patch);
}

function deleteSelected() {
  const o = doc.get(editor.selected);
  if (!o) return;
  doc.remove(o.id);
  editor.select(null);
  toast(`${displayName(o)} dihapus — Ctrl+Z untuk mengembalikan`);
}

// ---- actions ------------------------------------------------------------------------------------
async function save() {
  try {
    const { zip } = buildPackage();
    if (NATIVE) {
      const res = await nativeCall('saveFile', b64url(zip), `${slug(doc.p.name)}.bloxa`);
      if (res.ok) { doc.markSaved(); onDocChange(); toast('File .bloxa disimpan'); } else toast(res.message, true);
      return;
    }
    const a = document.createElement('a');
    a.href = URL.createObjectURL(new Blob([zip], { type: 'application/zip' }));
    a.download = `${slug(doc.p.name)}.bloxa`;
    document.body.append(a);
    a.click();
    setTimeout(() => { URL.revokeObjectURL(a.href); a.remove(); }, 2000);
    doc.markSaved();
    onDocChange();
    toast(`Disimpan sebagai ${a.download} (folder Unduhan)`);
  } catch (e) { toast(e.message, true); }
}

function play() {
  let built;
  try { built = buildPackage(); } catch (e) { toast(e.message, true); return; }
  editor.cancelPlacing();
  const frame = document.createElement('iframe');
  frame.id = 'playFrame';
  frame.src = '../play/index.html?embed=1';
  frame.allow = 'autoplay; fullscreen';
  const onMsg = (e) => {
    if (e.origin !== location.origin || e.source !== frame.contentWindow) return;
    if (e.data?.type === 'bloxa-ready') {
      const buf = built.zip.buffer.slice(0);
      frame.contentWindow.postMessage({ type: 'bloxa-load', buffer: buf }, location.origin, [buf]);
    }
    if (e.data?.type === 'bloxa-exit') { removeEventListener('message', onMsg); frame.remove(); $('#viewport').focus(); }
  };
  addEventListener('message', onMsg);
  document.body.append(frame);
}

async function desktopApi() {
  if (NATIVE) return { android: true, signedIn: NATIVE.signedIn() };
  try {
    const r = await fetch('../api/info', { cache: 'no-store' });
    if (!r.ok) return null;
    return await r.json();
  } catch { return null; }
}

async function upload() {
  let built;
  try { built = buildPackage(); } catch (e) { toast(e.message, true); return; }
  const info = await desktopApi();
  if (!info) {
    toast('Unggah langsung hanya bisa dari aplikasi BLOXA (Desktop atau Android) (menu Create → Buka BLOXA Studio). Atau Simpan, lalu unggah file .bloxa lewat menu Create.', true);
    return;
  }
  if (!info.signedIn) { toast('Masuk ke akun BLOXA di aplikasi dulu.', true); return; }
  const m = document.createElement('div');
  m.className = 'modal';
  const existing = doc.p.gameId || info.gameId;
  m.innerHTML = `<div class="card"><h2>Unggah ke BLOXA</h2>
    <p>${existing ? 'Versi baru akan dikirim untuk game ini.' : 'Game baru akan dibuat di akunmu.'} Moderator akan memeriksanya dulu sebelum tampil di Discover.</p>
    <p><b></b></p>
    <div class="row"><button class="primary" id="mUp">⬆ Unggah sekarang</button><button id="mCancel">Batal</button></div></div>`;
  m.querySelector('b').textContent = `“${built.manifest.title}” · ${doc.objects.length} benda · ${doc.rules.length} aturan`;
  document.body.append(m);
  m.querySelector('#mCancel').onclick = () => m.remove();
  m.querySelector('#mUp').onclick = async (ev) => {
    ev.target.disabled = true;
    ev.target.textContent = 'Mengunggah…';
    try {
      if (NATIVE) {
        const res = await nativeCall('upload', b64url(built.zip), built.manifest.title, (doc.p.description || '').slice(0, 900), existing || '');
        if (!res.ok) throw new Error(res.message || 'Unggah gagal');
        doc.p.gameId = res.gameId;
        onDocChange();
        m.remove();
        toast(`Terkirim! Versi ${res.version} menunggu review moderator.`);
        return;
      }
      const r = await fetch('../api/upload', {
        method: 'POST',
        headers: {
          'Content-Type': 'application/zip',
          'X-Bloxa-Title': encodeURIComponent(built.manifest.title),
          'X-Bloxa-Description': encodeURIComponent((doc.p.description || '').slice(0, 900)),
          ...(existing ? { 'X-Bloxa-Game': existing } : {}),
        },
        body: built.zip,
      });
      const res = await r.json().catch(() => ({}));
      if (!r.ok) throw new Error(res.message || `Gagal (${r.status})`);
      doc.p.gameId = res.gameId;
      onDocChange();
      m.remove();
      toast(`Terkirim! Versi ${res.version} menunggu review moderator.`);
    } catch (e) {
      ev.target.disabled = false;
      ev.target.textContent = '⬆ Unggah sekarang';
      toast(e.message, true);
    }
  };
}

// ---- boot -------------------------------------------------------------------------------------------
function buildDock() {
  const dock = $('#dock');
  CATALOG.forEach((entry, i) => {
    const b = document.createElement('button');
    b.className = 'item';
    b.dataset.idx = i;
    b.title = `Taruh ${entry.label}`;
    b.innerHTML = `<i></i><span></span>`;
    b.querySelector('i').textContent = entry.icon;
    b.querySelector('span').textContent = entry.label;
    b.onclick = () => {
      if (editor.placing === entry) editor.cancelPlacing();
      else { editor.select(null); editor.startPlacing(entry); }
      updateHint();
      $('#viewport').focus();
    };
    dock.append(b);
  });
}

function bindKeys() {
  addEventListener('keydown', (e) => {
    if ($('#playFrame')) return;
    const ctrl = e.ctrlKey || e.metaKey;
    if (!$('#blocks').hidden) {
      if (isTyping()) return;
      if (e.code === 'Escape') { blocks.close(); return; }
      if (ctrl && e.code === 'KeyZ') { e.preventDefault(); if (e.shiftKey) doc.redo(); else doc.undo(); return; }
      if (ctrl && e.code === 'KeyY') { e.preventDefault(); doc.redo(); return; }
      if (ctrl && e.code === 'KeyS') { e.preventDefault(); save(); return; }
      if (e.code === 'F5') { e.preventDefault(); play(); }
      return;
    }
    if (ctrl && e.code === 'KeyS') { e.preventDefault(); save(); return; }
    if (e.code === 'F5') { e.preventDefault(); play(); return; }
    if (isTyping()) return;
    if (ctrl && e.code === 'KeyZ') { e.preventDefault(); if (e.shiftKey) doc.redo(); else doc.undo(); return; }
    if (ctrl && e.code === 'KeyY') { e.preventDefault(); doc.redo(); return; }
    if (ctrl && e.code === 'KeyD') { e.preventDefault(); const c = doc.duplicate(editor.selected); if (c) editor.select(c.id); return; }
    if (e.code === 'Delete' || e.code === 'Backspace') { e.preventDefault(); deleteSelected(); return; }
    if (e.code === 'Escape') { if (editor.placing) editor.cancelPlacing(); else editor.select(null); updateHint(); return; }
    if (e.code === 'KeyF') editor.focus();
    if (e.code === 'KeyG') setMode('move');
    if (e.code === 'KeyT') setMode('size');
    if (e.code === 'KeyR') rotateSelected();
  });
}

function narrow() { return innerWidth <= 1000; }

async function boot() {
  editor = new Editor($('#viewport'), doc, {
    onSelect: (id) => { panel?.show(id); updateHint(); if (id && narrow()) $('#panel').classList.add('open'); },
    onPlaced: (o, rule) => { if (rule) toast(`${displayName(o)} ditaruh — aturan otomatis ditambahkan (lihat tab Aturan)`); },
  });
  blocks = new BlockEditor($('#blocks'), () => doc, { toast });
  blocks.onClose = () => { panel.render(); $('#viewport').focus(); };
  panel = new Panel($('#panel'), doc, editor, { toast, openBlocks: (rid) => blocks.open(rid) });
  doc.on(onDocChange);
  doc.on(() => blocks.render());
  $('#blocksBtn').onclick = () => blocks.open();
  $('#panelBtn').onclick = () => $('#panel').classList.toggle('open');
  $('#placing').onclick = () => { editor.cancelPlacing(); updateHint(); };
  if (TOUCH) editor.touchScale = 1.5;
  buildDock();
  bindKeys();
  $('#undo').onclick = () => doc.undo();
  $('#redo').onclick = () => doc.redo();
  $('#save').onclick = save;
  $('#play').onclick = play;
  $('#upload').onclick = upload;
  $('#open').onclick = () => $('#file').click();
  $('#new').onclick = () => {
    $('#wTitle').textContent = 'Game baru — pilih template';
    $('#wClose').hidden = false;
    $('#wResume').hidden = true;
    $('#welcome').hidden = false;
  };
  $('#wClose').onclick = () => { $('#welcome').hidden = true; };
  const grid = $('#tplGrid');
  grid.classList.add('three');
  for (const t of TEMPLATES) {
    const b = document.createElement('button');
    b.innerHTML = '<b></b><span></span>';
    b.querySelector('b').textContent = `${t.icon} ${t.title}`;
    b.querySelector('span').textContent = t.desc;
    b.onclick = () => {
      if (doc.dirty && !$('#wClose').hidden && !confirm('Ganti dengan game baru dari template? Simpan dulu kalau masih perlu game yang sekarang.')) return;
      setDoc(t.build(), `${t.title} siap — ubah sesukamu, lalu ▶ Coba main`);
      $('#welcome').hidden = true;
    };
    grid.append(b);
  }
  $('#file').onchange = async (e) => {
    const f = e.target.files[0];
    e.target.value = '';
    if (!f) return;
    try { await openBuffer(await f.arrayBuffer()); $('#welcome').hidden = true; } catch (err) { toast(err.message, true); }
  };
  $('#tMove').onclick = () => setMode('move');
  $('#tSize').onclick = () => setMode('size');
  $('#tRot').onclick = rotateSelected;
  $('#tDup').onclick = () => { const c = doc.duplicate(editor.selected); if (c) editor.select(c.id); };
  $('#tDel').onclick = deleteSelected;
  panel.show(null);

  // what to open: ?pkg= (from Desktop "Edit di Studio"), otherwise the welcome screen
  const params = new URLSearchParams(location.search);
  const pkg = params.get('pkg');
  if (pkg && /^[A-Za-z0-9_./-]+\.bloxa$/.test(pkg) && !pkg.includes('..') && !pkg.startsWith('/')) {
    try {
      const loaded = await loadPackageFromUrl(pkg);
      const project = Doc.fromScene(loaded.scene, loaded.manifest);
      project.gameId = params.get('game') || null;
      setDoc(project, `${loaded.manifest.title} dibuka`);
      return;
    } catch (e) { toast(e.message, true); }
  }
  const w = $('#welcome');
  w.hidden = false;
  let saved = null;
  try { saved = JSON.parse(localStorage.getItem(AUTOSAVE) || 'null'); } catch { saved = null; }
  if (saved && Array.isArray(saved.objects)) {
    $('#wResume').hidden = false;
    $('#wResumeName').textContent = `${saved.name || 'Game'} · ${saved.objects.length} benda`;
    $('#wResume').onclick = () => { setDoc(saved, 'Proyek terakhir dibuka'); w.hidden = true; };
  }
  if (params.get('new') === '1') {
    const project = blankProject();
    const gid = params.get('game');
    if (gid && /^[0-9a-f-]{36}$/.test(gid)) project.gameId = gid;
    if (params.get('name')) project.name = params.get('name').slice(0, 60);
    w.hidden = true;
    setDoc(project, 'Dunia kosong siap — pilih benda di bawah');
  }
  $('#wOpen').onclick = () => $('#file').click();
}

boot();
