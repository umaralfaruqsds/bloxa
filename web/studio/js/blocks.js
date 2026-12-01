// Stage 3: visual block code. Stacks that start with a KETIKA hat are rules; blocks are the rule actions themselves
// (same data as the "Ketika… maka…" panel), so nothing here is a programming language — it is a drag-and-drop editor
// for the allow-listed vocabulary in play/js/schema.js.
import { EVENT_LABEL, ACTION_LABEL, SOUND_LABEL, TYPE_ICON, COND_LEFT_LABEL } from './catalog.js';
import { EVENTS, OPS, LIMITS, VAR_NAME, SOUNDS } from '../../play/js/schema.js';
import { displayName } from './panel.js';

const CATS = [
  { key: 'event', label: 'Ketika', color: '#f59e0b', items: ['start', 'touch', 'every', 'coins_at_least', 'score_at_least', 'enemies_cleared', 'timer_done', 'player_died'] },
  { key: 'game', label: 'Aksi', color: '#7b61ff', items: ['message', 'win', 'lose', 'kill', 'respawn', 'add_coins', 'add_score', 'start_timer', 'sound'] },
  { key: 'world', label: 'Dunia', color: '#0ea5c4', items: ['open', 'close', 'show', 'hide', 'move_by', 'teleport'] },
  { key: 'control', label: 'Kontrol', color: '#f97316', items: ['if', 'repeat', 'wait'] },
  { key: 'vars', label: 'Variabel', color: '#db2777', items: ['set_var', 'change_var'] },
];
const COLOR = {};
for (const c of CATS) for (const i of c.items) COLOR[i] = c.color;

const TOUCHABLE = new Set(['block', 'stairs', 'hazard', 'door', 'mover', 'trampoline', 'checkpoint', 'finish', 'coin', 'sign']);
const MOVABLE = new Set(['block', 'hazard', 'door', 'mover', 'trampoline', 'checkpoint', 'finish', 'coin', 'sign']);

function h(tag, attrs = {}, ...kids) {
  const el = document.createElement(tag);
  for (const [k, v] of Object.entries(attrs || {})) {
    if (v === undefined || v === null || v === false) continue;
    if (k === 'class') el.className = v;
    else if (k === 'style') el.style.cssText = v;
    else if (k.startsWith('on')) el.addEventListener(k.slice(2), v);
    else if (k === 'value') el.value = v;
    else el.setAttribute(k, v === true ? '' : v);
  }
  for (const c of kids.flat()) if (c !== null && c !== undefined && c !== false) el.append(c.nodeType ? c : document.createTextNode(String(c)));
  return el;
}
const clone = (x) => JSON.parse(JSON.stringify(x));

export class BlockEditor {
  constructor(root, getDoc, ui) {
    this.root = root;
    this.getDoc = getDoc;
    this.ui = ui; // { toast }
    this.cat = 'event';
    this.build();
  }

  get doc() { return this.getDoc(); }

  build() {
    this.palette = h('div', { class: 'bpal' });
    this.cats = h('div', { class: 'bcats' });
    this.ws = h('div', { class: 'bws' });
    this.inner = h('div', { class: 'bwsin' });
    this.ws.append(this.inner);
    this.root.replaceChildren(
      h('div', { class: 'bhead' },
        h('b', {}, '🧩 Blok kode'),
        h('span', { class: 'bhint' }, 'Seret blok dari kiri. Setiap tumpukan yang diawali blok KETIKA adalah satu aturan. Seret blok ke kiri untuk menghapus.'),
        h('span', { class: 'sp' }),
        h('button', { onclick: () => this.tidy(), title: 'Susun tumpukan rapi' }, '▦ Rapikan'),
        h('button', { class: 'primary', onclick: () => this.close() }, '✓ Selesai')),
      h('div', { class: 'bbody' }, h('div', { class: 'bside' }, this.cats, this.palette), this.ws));
    this.drawCats();
  }

  open(focusRuleId) {
    this.root.hidden = false;
    this.ensureLayout();
    this.render();
    if (focusRuleId) {
      const el = this.inner.querySelector(`[data-stack="r:${focusRuleId}"]`);
      if (el) { this.ws.scrollTo({ left: Math.max(0, el.offsetLeft - 40), top: Math.max(0, el.offsetTop - 40) }); el.classList.add('flash'); setTimeout(() => el.classList.remove('flash'), 1200); }
    }
  }

  close() { this.root.hidden = true; this.onClose?.(); }

  // ---- model helpers ----------------------------------------------------------------------
  stacks() {
    const p = this.doc.p;
    p.looseBlocks = p.looseBlocks || [];
    return [
      ...p.rules.map((r) => ({ key: `r:${r.id}`, rule: r, ui: r.ui, list: r.do })),
      ...p.looseBlocks.map((l) => ({ key: `l:${l.id}`, loose: l, ui: l, list: l.do })),
    ];
  }

  ensureLayout() {
    let x = 30, y = 30, col = 0;
    for (const s of this.stacks()) {
      const ui = s.rule ? (s.rule.ui = s.rule.ui || null) : s.loose;
      if (s.rule && !s.rule.ui) {
        s.rule.ui = { x, y };
        y += 70 + this.estimate(s.list) * 46;
        if (y > 900) { col++; x = 30 + col * 660; y = 30; }
      }
      void ui;
    }
  }

  /** Approximate height of a block list in rows (~46px each), used for automatic layout. */
  estimate(list) {
    let n = 0;
    for (const a of list || []) {
      if (a.action === 'if') n += 2.4 + Math.max(1, this.estimate(a.then)) + Math.max(1, this.estimate(a.else));
      else if (a.action === 'repeat') n += 1.4 + Math.max(1, this.estimate(a.do));
      else n += 1;
    }
    return n;
  }

  /** Returns the array a seq ref points at: { stack: 'r:id' | 'l:id', path: [[index, 'then'|'else'|'do'], ...] } */
  seqOf(ref) {
    const s = this.stacks().find((x) => x.key === ref.stack);
    if (!s) return null;
    let list = s.list;
    for (const [i, branch] of ref.path) {
      const a = list[i];
      if (!a) return null;
      a[branch] = a[branch] || [];
      list = a[branch];
    }
    return list;
  }

  commit() {
    // validate limits softly; the strict check happens on save/play
    this.doc.changed('change');
    this.render();
  }

  // ---- palette ---------------------------------------------------------------------------------
  drawCats() {
    this.cats.replaceChildren(...CATS.map((c) => h('button', { class: `bcat${this.cat === c.key ? ' on' : ''}`, style: `--c:${c.color}`,
      onclick: () => { this.cat = c.key; this.drawCats(); this.drawPalette(); } }, h('i', { style: `background:${c.color}` }), c.label)));
    this.drawPalette();
  }

  drawPalette() {
    const c = CATS.find((x) => x.key === this.cat);
    const items = c.items.map((k) => {
      const isEvent = c.key === 'event';
      const el = h('div', { class: `blk pal${isEvent ? ' hat' : ''}${k === 'if' || k === 'repeat' ? ' cblk' : ''}`, style: `--c:${c.color}` },
        isEvent ? h('b', {}, 'KETIKA ') : null, isEvent ? EVENT_LABEL[k] : ACTION_LABEL[k],
        k === 'every' ? ' … detik' : '', k === 'repeat' ? ' … kali' : '', k === 'wait' ? ' … detik' : '');
      el.addEventListener('pointerdown', (e) => this.startDrag(e, isEvent ? { hat: this.defaultWhen(k) } : { blocks: [this.defaultAction(k)] }, el));
      return el;
    });
    const extra = [];
    if (c.key === 'vars') {
      const vars = this.doc.p.variables || [];
      extra.push(h('div', { class: 'bvars' },
        ...vars.map((v) => h('div', { class: 'bvar' }, h('span', {}, v.name), h('small', {}, `awal ${v.value || 0}`))),
        h('button', { class: 'addrule', onclick: () => this.newVariable() }, '+ Buat variabel')));
      if (!vars.length) extra.unshift(h('p', { class: 'phint' }, 'Buat variabel dulu (misal "Skor tim" atau "Gelombang"), lalu pakai blok di atas.'));
    }
    if (c.key === 'control') extra.push(h('p', { class: 'phint' }, 'JIKA memeriksa syarat (koin, skor, nyawa, waktu, variabel, atau menyentuh benda). ULANGI maksimal 100 kali. TUNGGU menjeda aturan ini saja.'));
    if (c.key === 'event') extra.push(h('p', { class: 'phint' }, 'Blok KETIKA memulai tumpukan baru. Taruh aksi di bawahnya.'));
    this.palette.replaceChildren(...items, ...extra);
  }

  newVariable() {
    const name = (prompt('Nama variabel (huruf/angka, maks 24):', 'Skor tim') || '').trim();
    if (!name) return;
    if (!VAR_NAME.test(name)) { this.ui.toast('Nama variabel hanya huruf, angka, spasi dan _', true); return; }
    const vars = [...(this.doc.p.variables || [])];
    if (vars.some((v) => v.name === name)) { this.ui.toast('Variabel itu sudah ada', true); return; }
    if (vars.length >= LIMITS.variables) { this.ui.toast('Maksimal 50 variabel', true); return; }
    vars.push({ name, value: 0, show: true });
    this.doc.setVariables(vars);
    this.drawPalette();
    this.render();
    this.ui.toast(`Variabel "${name}" dibuat (tampil di layar saat main)`);
  }

  defaultWhen(event) {
    const w = { event };
    if (event === 'touch') { const o = this.doc.objects.find((x) => TOUCHABLE.has(x.type)); if (o) w.target = o.id; }
    if (event === 'coins_at_least' || event === 'score_at_least') w.count = 5;
    if (event === 'every') w.seconds = 2;
    return w;
  }

  defaultAction(k) {
    const firstOf = (pred) => (this.doc.objects.find(pred) || {}).id;
    const v0 = (this.doc.p.variables || [])[0]?.name;
    switch (k) {
      case 'message': return { action: k, text: 'Halo!' };
      case 'add_coins': case 'add_score': return { action: k, amount: 1 };
      case 'start_timer': return { action: k, seconds: 30 };
      case 'sound': return { action: k, sound: 'coin' };
      case 'open': case 'close': return { action: k, target: firstOf((o) => o.type === 'door') };
      case 'show': case 'hide': return { action: k, target: firstOf((o) => MOVABLE.has(o.type)) };
      case 'move_by': return { action: k, target: firstOf((o) => MOVABLE.has(o.type)), by: [0, 2, 0], seconds: 1 };
      case 'teleport': return { action: k, target: firstOf((o) => o.type === 'checkpoint' || o.type === 'spawn') || firstOf(() => true) };
      case 'if': return { action: k, cond: { kind: 'compare', left: 'coins', op: '>=', value: 5 }, then: [], else: [] };
      case 'repeat': return { action: k, times: 3, do: [] };
      case 'wait': return { action: k, seconds: 1 };
      case 'set_var': return { action: k, name: v0, value: 0 };
      case 'change_var': return { action: k, name: v0, amount: 1 };
      default: return { action: k };
    }
  }

  // ---- rendering -------------------------------------------------------------------------------------
  render() {
    if (this.root.hidden) return;
    const stacks = this.stacks();
    let maxX = 1200, maxY = 900;
    this.inner.replaceChildren(...stacks.map((s) => {
      const el = this.stackEl(s);
      const ui = s.rule ? s.rule.ui || { x: 30, y: 30 } : s.loose;
      el.style.left = `${ui.x}px`;
      el.style.top = `${ui.y}px`;
      maxX = Math.max(maxX, ui.x + 700); maxY = Math.max(maxY, ui.y + 700);
      return el;
    }));
    this.inner.style.width = `${maxX}px`;
    this.inner.style.height = `${maxY}px`;
    if (!stacks.length) this.inner.append(h('div', { class: 'bempty' }, 'Seret blok KETIKA dari kiri ke sini untuk membuat aturan pertama.'));
  }

  stackEl(s) {
    const el = h('div', { class: `bstack${s.loose ? ' loose' : ''}`, 'data-stack': s.key });
    if (s.rule) {
      const hat = h('div', { class: 'blk hat', style: `--c:${COLOR[s.rule.when.event] || '#f59e0b'}` },
        h('b', {}, 'KETIKA'), ...this.whenControls(s.rule));
      hat.addEventListener('pointerdown', (e) => { if (!isControl(e.target)) this.startMoveStack(e, s, el); });
      el.append(hat);
    } else {
      const tag = h('div', { class: 'bloose' }, '⚠ belum terpasang — seret ke bawah blok KETIKA');
      tag.addEventListener('pointerdown', (e) => this.startMoveStack(e, s, el));
      el.append(tag);
    }
    el.append(this.seqEl(s.list, { stack: s.key, path: [] }));
    return el;
  }

  seqEl(list, ref) {
    const seq = h('div', { class: 'bseq' });
    seq._ref = ref;
    list.forEach((a, i) => seq.append(this.blockEl(a, ref, i)));
    if (!list.length) seq.append(h('div', { class: 'bdrop' }, 'taruh blok di sini'));
    return seq;
  }

  blockEl(a, ref, i) {
    const color = COLOR[a.action] || '#7b61ff';
    const body = h('div', { class: 'brow' }, ...this.actionControls(a));
    const el = h('div', { class: `blk${a.action === 'if' || a.action === 'repeat' ? ' cblk' : ''}`, style: `--c:${color}` }, body);
    el._pos = { ref, i };
    if (a.action === 'if') {
      el.append(h('div', { class: 'bslot' }, this.seqEl(a.then || (a.then = []), { stack: ref.stack, path: [...ref.path, [i, 'then']] })));
      el.append(h('div', { class: 'brow mid' }, 'lainnya'));
      el.append(h('div', { class: 'bslot' }, this.seqEl(a.else || (a.else = []), { stack: ref.stack, path: [...ref.path, [i, 'else']] })));
      el.append(h('div', { class: 'bfoot' }));
    }
    if (a.action === 'repeat') {
      el.append(h('div', { class: 'bslot' }, this.seqEl(a.do || (a.do = []), { stack: ref.stack, path: [...ref.path, [i, 'do']] })));
      el.append(h('div', { class: 'bfoot' }));
    }
    el.addEventListener('pointerdown', (e) => {
      if (isControl(e.target) || e.target.closest('.bslot')) return;
      e.stopPropagation();
      const list = this.seqOf(ref);
      this.doc.snapshot();
      const taken = list.splice(i, list.length - i); // the block and everything below it, like Scratch
      this.startDrag(e, { blocks: taken, from: ref }, el, true);
    });
    return el;
  }

  // ---- inline controls --------------------------------------------------------------------------------
  sel(options, value, onChange) {
    return h('select', { onchange: (e) => onChange(e.target.value) }, ...options.map(([v, l]) => h('option', { value: v, selected: String(v) === String(value) ? 'selected' : null }, l)));
  }
  numIn(value, onChange, step = 1, min, max) {
    return h('input', { type: 'number', step, min, max, value, class: 'bnum', onchange: (e) => { let v = parseFloat(e.target.value); if (!Number.isFinite(v)) return; if (min !== undefined) v = Math.max(min, v); if (max !== undefined) v = Math.min(max, v); onChange(v); } });
  }
  txtIn(value, onChange, ph) {
    return h('input', { type: 'text', value: value || '', maxlength: 140, placeholder: ph, class: 'btxt', onchange: (e) => onChange(e.target.value) });
  }
  objSel(value, filter, onChange) {
    const opts = this.doc.objects.filter(filter).map((o) => [o.id, `${TYPE_ICON[o.type] || ''} ${displayName(o)}`]);
    if (!opts.length) return h('span', { class: 'warn' }, '(belum ada benda)');
    return this.sel(value && opts.some(([id]) => id === value) ? opts : [['', '— pilih —'], ...opts], value || '', onChange);
  }
  varSel(value, onChange) {
    const vars = (this.doc.p.variables || []).map((v) => [v.name, v.name]);
    if (!vars.length) return h('span', { class: 'warn' }, '(buat variabel dulu)');
    return this.sel(value ? vars : [['', '— pilih —'], ...vars], value || '', onChange);
  }

  edit(fn) { this.doc.snapshot(); fn(); this.commit(); }

  whenControls(r) {
    const w = r.when;
    const out = [this.sel(Object.entries(EVENT_LABEL), w.event, (v) => this.edit(() => { r.when = this.defaultWhen(v); }))];
    for (const p of EVENTS[w.event] || []) {
      if (p === 'target') out.push(this.objSel(w.target, (o) => TOUCHABLE.has(o.type), (v) => this.edit(() => { w.target = v; })));
      if (p === 'count') out.push(this.numIn(w.count ?? 5, (v) => this.edit(() => { w.count = Math.round(v); }), 1, 0, 100000));
      if (p === 'seconds') out.push(this.numIn(w.seconds ?? 2, (v) => this.edit(() => { w.seconds = v; }), 0.5, 0.5, 3600), h('span', {}, 'detik'));
    }
    return out;
  }

  actionControls(a) {
    const L = (t) => h('span', { class: 'blabel' }, t);
    const set = (k) => (v) => this.edit(() => { a[k] = v; });
    switch (a.action) {
      case 'message': return [L('tampilkan pesan'), this.txtIn(a.text, set('text'), 'pesan… pakai {koin} {skor} {waktu}'), this.numIn(a.seconds ?? 3, set('seconds'), 1, 1, 60), L('dtk')];
      case 'win': case 'lose': return [L(ACTION_LABEL[a.action]), this.txtIn(a.text, (v) => this.edit(() => { if (v) a.text = v; else delete a.text; }), 'pesan (opsional)')];
      case 'kill': case 'respawn': return [L(ACTION_LABEL[a.action])];
      case 'add_coins': case 'add_score': return [L(ACTION_LABEL[a.action]), this.numIn(a.amount ?? 1, set('amount'))];
      case 'start_timer': return [L('mulai hitung mundur'), this.numIn(a.seconds ?? 30, set('seconds'), 1, 1, 3600), L('detik')];
      case 'sound': return [L('mainkan suara'), this.sel(SOUNDS.map((s) => [s, SOUND_LABEL[s]]), a.sound, set('sound'))];
      case 'open': case 'close': return [L(ACTION_LABEL[a.action]), this.objSel(a.target, (o) => o.type === 'door', set('target'))];
      case 'show': case 'hide': return [L(ACTION_LABEL[a.action]), this.objSel(a.target, (o) => MOVABLE.has(o.type), set('target'))];
      case 'move_by': {
        const by = a.by || [0, 2, 0];
        const ax = (i, label) => [L(label), this.numIn(by[i], (v) => this.edit(() => { a.by = [...by]; a.by[i] = v; }), 0.5, -200, 200)];
        return [L('gerakkan'), this.objSel(a.target, (o) => MOVABLE.has(o.type), set('target')), ...ax(0, 'x'), ...ax(1, 'y'), ...ax(2, 'z'), L('dalam'), this.numIn(a.seconds ?? 1, set('seconds'), 0.5, 0, 600), L('dtk')];
      }
      case 'teleport': return [L('pindahkan pemain ke'), this.objSel(a.target, () => true, set('target'))];
      case 'wait': return [L('tunggu'), this.numIn(a.seconds ?? 1, set('seconds'), 0.5, 0.1, 600), L('detik')];
      case 'repeat': return [L('ulangi'), this.numIn(a.times ?? 3, (v) => this.edit(() => { a.times = Math.round(v); }), 1, 1, LIMITS.repeat), L('kali')];
      case 'set_var': return [L('atur'), this.varSel(a.name, set('name')), L('menjadi'), this.numIn(a.value ?? 0, set('value'))];
      case 'change_var': return [L('ubah'), this.varSel(a.name, set('name')), L('sebanyak'), this.numIn(a.amount ?? 1, set('amount'))];
      case 'if': return [L('jika'), ...this.condControls(a)];
      default: return [L(a.action)];
    }
  }

  condControls(a) {
    const c = a.cond || (a.cond = { kind: 'compare', left: 'coins', op: '>=', value: 5 });
    const leftOpts = [...Object.entries(COND_LEFT_LABEL), ['touching', 'pemain menyentuh']];
    const leftVal = c.kind === 'touching' ? 'touching' : c.left;
    const out = [this.sel(leftOpts, leftVal, (v) => this.edit(() => {
      a.cond = v === 'touching' ? { kind: 'touching', target: (this.doc.objects.find((o) => TOUCHABLE.has(o.type)) || {}).id }
        : { kind: 'compare', left: v, op: '>=', value: c.value ?? 5, ...(v === 'var' ? { name: (this.doc.p.variables || [])[0]?.name } : {}) };
    }))];
    if (c.kind === 'touching') { out.push(this.objSel(c.target, (o) => TOUCHABLE.has(o.type), (v) => this.edit(() => { c.target = v; }))); return out; }
    if (c.left === 'var') out.push(this.varSel(c.name, (v) => this.edit(() => { c.name = v; })));
    out.push(this.sel(OPS.map((o) => [o, { '>=': '≥', '>': '>', '==': '=', '!=': '≠', '<': '<', '<=': '≤' }[o]]), c.op, (v) => this.edit(() => { c.op = v; })));
    out.push(this.numIn(c.value ?? 0, (v) => this.edit(() => { c.value = v; })));
    return out;
  }

  // ---- drag & drop ----------------------------------------------------------------------------------------
  startMoveStack(e, s, el) {
    if (e.button !== 0) return;
    e.preventDefault();
    const start = { x: e.clientX, y: e.clientY };
    const ui = s.rule ? s.rule.ui : s.loose;
    const orig = { x: ui.x, y: ui.y };
    let moved = false;
    const move = (ev) => {
      const dx = ev.clientX - start.x, dy = ev.clientY - start.y;
      if (!moved && Math.hypot(dx, dy) < 3) return;
      if (!moved) { this.doc.snapshot(); moved = true; }
      el.style.left = `${Math.max(0, orig.x + dx)}px`;
      el.style.top = `${Math.max(0, orig.y + dy)}px`;
      this.paletteHot(ev);
    };
    const up = (ev) => {
      removeEventListener('pointermove', move);
      removeEventListener('pointerup', up);
      this.palette.classList.remove('trash');
      if (!moved) return;
      if (this.overPalette(ev)) {
        const p = this.doc.p;
        if (s.rule) p.rules = p.rules.filter((r) => r !== s.rule); else p.looseBlocks = p.looseBlocks.filter((l) => l !== s.loose);
        this.ui.toast('Tumpukan dihapus — Ctrl+Z untuk mengembalikan');
      } else {
        ui.x = Math.max(0, Math.round(orig.x + ev.clientX - start.x));
        ui.y = Math.max(0, Math.round(orig.y + ev.clientY - start.y));
      }
      this.commit();
    };
    addEventListener('pointermove', move);
    addEventListener('pointerup', up);
  }

  /** payload: { hat: when } | { blocks: [...], from?: ref }. fromWorkspace=true means blocks were already removed (snapshot taken). */
  startDrag(e, payload, srcEl, fromWorkspace = false) {
    if (e.button !== 0) return;
    e.preventDefault();
    if (!fromWorkspace) this.doc.snapshot();
    const ghost = srcEl.cloneNode(true);
    ghost.classList.add('bghost');
    ghost.querySelectorAll('input,select').forEach((x) => { x.disabled = true; });
    document.body.append(ghost);
    const r = srcEl.getBoundingClientRect();
    const off = { x: e.clientX - r.left, y: e.clientY - r.top };
    const place = (ev) => { ghost.style.left = `${ev.clientX - off.x}px`; ghost.style.top = `${ev.clientY - off.y}px`; };
    place(e);
    if (fromWorkspace) this.render(); // show the gap left by the dragged blocks
    let target = null;
    const move = (ev) => {
      place(ev);
      this.paletteHot(ev);
      target = payload.hat ? null : this.findDrop(ev);
      this.showIndicator(target);
    };
    const up = (ev) => {
      removeEventListener('pointermove', move);
      removeEventListener('pointerup', up);
      ghost.remove();
      this.showIndicator(null);
      this.palette.classList.remove('trash');
      const wsr = this.ws.getBoundingClientRect();
      const inWs = ev.clientX > wsr.left && ev.clientX < wsr.right && ev.clientY > wsr.top && ev.clientY < wsr.bottom;
      const at = { x: Math.max(0, Math.round(ev.clientX - wsr.left + this.ws.scrollLeft - off.x)), y: Math.max(0, Math.round(ev.clientY - wsr.top + this.ws.scrollTop - off.y)) };
      const p = this.doc.p;
      if (this.overPalette(ev) || !inWs) {
        if (fromWorkspace) this.ui.toast('Blok dihapus — Ctrl+Z untuk mengembalikan');
      } else if (payload.hat) {
        if (p.rules.length >= LIMITS.rules) this.ui.toast('Maksimal 300 aturan', true);
        else p.rules.push({ id: this.doc.newRuleId(), when: payload.hat, do: [], blocks: true, ui: at });
      } else if (target) {
        const list = this.seqOf(target.ref);
        list.splice(target.index, 0, ...payload.blocks);
        const s = this.stacks().find((x) => x.key === target.ref.stack);
        if (s && s.rule) s.rule.blocks = true;
      } else {
        p.looseBlocks = p.looseBlocks || [];
        p.looseBlocks.push({ id: `l${Date.now().toString(36)}`, x: at.x, y: at.y, do: payload.blocks });
      }
      // empty rules are kept while editing so a fresh KETIKA can receive blocks
      this.commit();
    };
    addEventListener('pointermove', move);
    addEventListener('pointerup', up);
  }

  findDrop(ev) {
    let best = null;
    for (const seq of this.inner.querySelectorAll('.bseq')) {
      const r = seq.getBoundingClientRect();
      if (ev.clientX < r.left - 24 || ev.clientX > r.right + 60 || ev.clientY < r.top - 22 || ev.clientY > r.bottom + 22) continue;
      const kids = [...seq.children].filter((c) => c.classList.contains('blk'));
      let index = kids.length;
      for (let i = 0; i < kids.length; i++) {
        const kr = kids[i].getBoundingClientRect();
        const firstRow = kids[i].querySelector('.brow') || kids[i];
        const mid = kids[i].classList.contains('cblk') ? firstRow.getBoundingClientRect().top + firstRow.getBoundingClientRect().height / 2 : kr.top + kr.height / 2;
        if (ev.clientY < mid) { index = i; break; }
      }
      const depth = seq._ref.path.length;
      // prefer the innermost sequence under the pointer
      if (!best || depth > best.depth) best = { ref: seq._ref, index, seq, depth };
    }
    return best;
  }

  showIndicator(t) {
    this.inner.querySelectorAll('.bins').forEach((x) => x.remove());
    if (!t) return;
    const kids = [...t.seq.children].filter((c) => c.classList.contains('blk'));
    const line = h('div', { class: 'bins' });
    if (t.index < kids.length) t.seq.insertBefore(line, kids[t.index]); else t.seq.append(line);
  }

  overPalette(ev) {
    const r = this.root.querySelector('.bside').getBoundingClientRect();
    return ev.clientX >= r.left && ev.clientX <= r.right && ev.clientY >= r.top && ev.clientY <= r.bottom;
  }
  paletteHot(ev) { this.palette.classList.toggle('trash', this.overPalette(ev)); }

  tidy() {
    this.doc.snapshot();
    let x = 30, y = 30, col = 0;
    for (const s of this.stacks()) {
      const ui = s.rule ? (s.rule.ui = s.rule.ui || {}) : s.loose;
      ui.x = x; ui.y = y;
      y += 70 + this.estimate(s.list) * 46;
      if (y > 1000) { col++; x = 30 + col * 660; y = 30; }
    }
    this.commit();
  }
}

function isControl(t) { return t.closest('input,select,button,textarea'); }

/** True when a rule uses control blocks (only the block editor can edit it fully). */
export function isBlockRule(r) {
  const walk = (l) => (l || []).some((a) => a.action === 'if' || a.action === 'repeat' || a.action === 'wait' || walk(a.then) || walk(a.else) || walk(a.do));
  return !!r.blocks && walk(r.do) || walk(r.do);
}

export { clone };
