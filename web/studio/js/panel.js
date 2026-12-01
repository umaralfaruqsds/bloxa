// Right-hand panel: object properties (Sifat), rules (Aturan) and world settings (Dunia).
import {
  TYPE_LABEL, TYPE_ICON, MATERIAL_LABEL, COLORS, EVENT_LABEL, ACTION_LABEL, SOUND_LABEL, SKIES, WEAPON_LABEL, ENEMY_LABEL,
} from './catalog.js';
import { EVENTS, ACTIONS, ACTION_OPTIONAL, SOUNDS } from '../../play/js/schema.js';
import { sizeOf } from '../../play/js/logic.js';
import { isBlockRule } from './blocks.js';
import { COND_LEFT_LABEL } from './catalog.js';

const B_ACTIONS = Object.keys(ACTION_LABEL).filter((k) => !['if', 'repeat', 'wait'].includes(k));
const OP_SIGN = { '>=': '≥', '>': '>', '==': '=', '!=': '≠', '<': '<', '<=': '≤' };

const SIZED = new Set(['block', 'stairs', 'hazard', 'door', 'mover', 'trampoline', 'checkpoint', 'finish', 'sign']);
const COLORED = new Set(['block', 'stairs', 'hazard', 'door', 'mover', 'trampoline', 'checkpoint', 'finish', 'light']);
const TEXTURED = new Set(['block', 'stairs', 'hazard', 'door', 'mover']);
const TOUCHABLE = new Set(['block', 'stairs', 'hazard', 'door', 'mover', 'trampoline', 'checkpoint', 'finish', 'coin', 'sign']);
const MATERIAL_ORDER = ['concrete', 'grass', 'brick', 'wood', 'metal', 'ice', 'lava', 'dirt', 'asphalt', 'container', 'roof', 'sandbag', 'paint', 'hazard', 'glass', 'water', 'lamp'];

function h(tag, attrs = {}, ...kids) {
  const el = document.createElement(tag);
  for (const [k, v] of Object.entries(attrs || {})) {
    if (v === undefined || v === null || v === false) continue;
    if (k === 'class') el.className = v;
    else if (k.startsWith('on')) el.addEventListener(k.slice(2), v);
    else if (k === 'value') el.value = v;
    else if (k === 'checked') el.checked = !!v;
    else el.setAttribute(k, v === true ? '' : v);
  }
  for (const c of kids.flat()) if (c !== null && c !== undefined && c !== false) el.append(c.nodeType ? c : document.createTextNode(String(c)));
  return el;
}

export function displayName(o) {
  if (!o) return '(hilang)';
  return o.name || `${TYPE_LABEL[o.type] || o.type} ${(o.id.match(/\d+$/) || [''])[0]}`.trim();
}

export class Panel {
  constructor(root, doc, editor, ui) {
    this.root = root;
    this.doc = doc;
    this.editor = editor;
    this.ui = ui; // { toast }
    this.tab = 'props';
    this.editing = null; // rule being edited (draft)
    this.filter = '';
    doc.on(() => { if (!this.typing) this.render(); });
  }

  show(id) {
    if (id !== this.id) { this.editing = null; this.tab = this.tab === 'rules' && id ? 'rules' : 'props'; }
    this.id = id;
    this.render();
  }

  render() {
    const ids = this.editor.selectedIds ? this.editor.selectedIds() : [];
    if (ids.length > 1) { this.root.replaceChildren(this.multiPanel(ids)); return; }
    const o = this.id ? this.doc.get(this.id) : null;
    this.root.replaceChildren(o ? this.objectPanel(o) : this.worldPanel());
  }

  // ---- several objects selected --------------------------------------------------------------
  multiPanel(ids) {
    const objs = ids.map((id) => this.doc.get(id)).filter(Boolean);
    const grouped = objs.length > 1 && objs.every((o) => o.group && o.group === objs[0].group);
    const colorable = objs.filter((o) => COLORED.has(o.type));
    const texturable = objs.filter((o) => TEXTURED.has(o.type));
    const nameIn = h('input', { type: 'text', maxlength: 30, placeholder: 'Nama, mis. Pohon, Mobil, Rumah', onfocus: () => { this.typing = true; }, onblur: () => { this.typing = false; } });
    const body = [
      h('p', { class: 'phint' }, 'Gabungkan benda-benda ini menjadi BENDA BUATANMU sendiri. Nanti muncul di baris bawah (⭐ Buatanku) dan bisa ditaruh berkali-kali, juga di game lain.'),
      this.row('Nama benda', nameIn),
      h('button', { class: 'primary', onclick: () => this.ui.savePrefab(objs, nameIn.value.trim() || 'Benda buatanku') }, '⭐ Simpan jadi benda buatan'),
      grouped
        ? h('button', { onclick: () => { this.doc.ungroup(ids); this.ui.toast('Kelompok dipisah — benda bisa digeser sendiri-sendiri'); } }, '✂ Pisahkan kelompok')
        : h('button', { onclick: () => { this.doc.groupIds(ids); this.ui.toast('Dikelompokkan — sekarang bergerak bersama'); } }, '🔗 Kelompokkan (bergerak bersama)'),
    ];
    if (colorable.length) {
      body.push(this.row('Warna semua', h('div', { class: 'swatches' }, ...COLORS.map((c) => h('button', { class: 'sw', style: `background:${c}`, title: c,
        onclick: () => this.doc.updateMany(Object.fromEntries(colorable.map((o) => [o.id, { color: c }]))) })))));
    }
    if (texturable.length) {
      body.push(this.row('Bahan semua', this.select([['', '— pilih —'], ...MATERIAL_ORDER.map((m) => [m, MATERIAL_LABEL[m] || m])], '',
        (v) => { if (v) this.doc.updateMany(Object.fromEntries(texturable.map((o) => [o.id, { material: v }]))); })));
    }
    return h('div', { class: 'pwrap' },
      h('div', { class: 'phead' }, h('span', { class: 'picon' }, grouped ? '🔗' : '☑'),
        h('div', {}, h('div', { class: 'ptitle' }, `${objs.length} benda dipilih`), h('div', { class: 'psub' }, grouped ? 'Satu kelompok' : 'Shift+klik (atau "Pilih banyak") untuk menambah/mengurangi'))),
      h('div', { class: 'pbody' }, ...body),
      h('div', { class: 'pactions' },
        h('button', { onclick: () => this.ui.duplicateSelection() }, '⧉ Duplikat'),
        h('button', { class: 'danger', onclick: () => this.ui.deleteSelection() }, '🗑 Hapus')));
  }

  blurred() {
    this.typing = false;
    setTimeout(() => { if (!this.typing) this.render(); }, 0);
  }

  // ---- inputs that commit on change (one undo step per edit) ----------------------------------
  num(value, onCommit, step = 0.5, min, max) {
    return h('input', { type: 'number', step, min, max, value: +(+value).toFixed(2),
      onfocus: () => { this.typing = true; }, onblur: () => this.blurred(),
      onchange: (e) => { const v = parseFloat(e.target.value); if (Number.isFinite(v)) onCommit(min !== undefined ? Math.max(min, v) : v); } });
  }
  text(value, onCommit, attrs = {}) {
    return h(attrs.multiline ? 'textarea' : 'input', { type: 'text', value: value || '', maxlength: attrs.max || 140, placeholder: attrs.placeholder,
      onfocus: () => { this.typing = true; }, onblur: (e) => { this.typing = false; onCommit(e.target.value); this.blurred(); },
      onkeydown: (e) => { if (e.key === 'Enter' && !attrs.multiline) e.target.blur(); } });
  }
  select(options, value, onChange) {
    return h('select', { onchange: (e) => onChange(e.target.value) },
      ...options.map(([v, label]) => h('option', { value: v, selected: String(v) === String(value) ? 'selected' : null }, label)));
  }
  row(label, ...controls) { return h('div', { class: 'prow' }, h('label', {}, label), h('div', { class: 'pctl' }, ...controls)); }
  vec3(label, v, onCommit, step = 0.5, min) {
    return this.row(label, ...[0, 1, 2].map((i) => {
      const inp = this.num(v[i], (x) => { const n = [...v]; n[i] = x; onCommit(n); }, step, min);
      inp.title = 'XYZ'[i];
      return inp;
    }));
  }
  check(label, value, onChange) {
    return h('label', { class: 'pcheck' }, h('input', { type: 'checkbox', checked: value, onchange: (e) => onChange(e.target.checked) }), label);
  }

  // ---- object panel ----------------------------------------------------------------------------
  objectPanel(o) {
    const set = (patch) => this.doc.update(o.id, patch);
    const head = h('div', { class: 'phead' },
      h('span', { class: 'picon' }, TYPE_ICON[o.type] || '⬛'),
      h('div', {}, h('div', { class: 'ptitle' }, displayName(o)), h('div', { class: 'psub' }, TYPE_LABEL[o.type])));
    const rulesCount = this.rulesFor(o.id).length;
    const tabs = h('div', { class: 'tabs' },
      h('button', { class: this.tab === 'props' ? 'on' : '', onclick: () => { this.tab = 'props'; this.render(); } }, 'Sifat'),
      h('button', { class: this.tab === 'rules' ? 'on' : '', onclick: () => { this.tab = 'rules'; this.render(); } }, `Aturan${rulesCount ? ` (${rulesCount})` : ''}`));
    const body = this.tab === 'props' ? this.propsBody(o, set) : this.rulesBody(o);
    const actions = h('div', { class: 'pactions' },
      h('button', { onclick: () => this.editor.focus(o.id), title: 'Arahkan kamera (F)' }, '🎯 Fokus'),
      h('button', { onclick: () => { const c = this.doc.duplicate(o.id); if (c) this.editor.select(c.id); }, title: 'Ctrl+D' }, '⧉ Duplikat'),
      h('button', { class: 'danger', onclick: () => { this.doc.remove(o.id); this.editor.select(null); }, title: 'Delete' }, '🗑 Hapus'));
    return h('div', { class: 'pwrap' }, head, tabs, body, actions);
  }

  propsBody(o, set) {
    const out = [];
    out.push(this.row('Nama', this.text(o.name, (v) => { if ((v || '') !== (o.name || '')) set({ name: v.trim() }); }, { placeholder: displayName(o), max: 40 })));
    if (COLORED.has(o.type)) {
      const sw = h('div', { class: 'swatches' }, ...COLORS.map((c) => h('button', { class: `sw${(o.color || '').toLowerCase() === c ? ' on' : ''}`, style: `background:${c}`, title: c, onclick: () => set({ color: c }) })),
        h('input', { type: 'color', value: /^#[0-9a-f]{6}$/i.test(o.color || '') ? o.color : '#ffffff', onchange: (e) => set({ color: e.target.value }), title: 'Warna lain' }));
      out.push(this.row('Warna', sw));
    }
    if (TEXTURED.has(o.type)) {
      const def = o.type === 'hazard' ? 'lava' : o.type === 'door' ? 'wood' : o.type === 'mover' ? 'metal' : 'concrete';
      out.push(this.row('Bahan', this.select(MATERIAL_ORDER.map((m) => [m, MATERIAL_LABEL[m] || m]), o.material || def, (v) => set({ material: v }))));
    }
    out.push(this.vec3('Posisi', o.pos, (v) => set({ pos: v })));
    if (SIZED.has(o.type)) out.push(this.vec3('Ukuran', sizeOf(o), (v) => set({ size: v.map((x) => Math.max(0.1, x)) }), 0.5, 0.1));
    const yawSel = (label, key = 'yaw') => this.row(label, this.select([[0, 'Utara ↑'], [90, 'Timur →'], [180, 'Selatan ↓'], [270, 'Barat ←']], ((o[key] || 0) % 360 + 360) % 360, (v) => set({ [key]: +v })));
    switch (o.type) {
      case 'block':
        out.push(this.check('Bisa ditembus (hantu)', o.solid === false, (v) => set({ solid: v ? false : undefined })));
        out.push(this.check('Tersembunyi saat game mulai', !!o.hidden, (v) => set({ hidden: v || undefined })));
        break;
      case 'stairs': out.push(yawSel('Naik ke arah', 'rot')); break;
      case 'door': out.push(this.check('Terbuka saat game mulai', !!o.open, (v) => set({ open: v }))); break;
      case 'mover':
        out.push(this.vec3('Gerak sejauh', o.move || [4, 0, 0], (v) => set({ move: v })));
        out.push(this.row('Kecepatan', this.num(o.speed ?? 2, (v) => set({ speed: v }), 0.5, 0.2, 30), h('span', { class: 'unit' }, 'm/detik')));
        break;
      case 'trampoline': out.push(this.row('Kekuatan', this.num(o.power ?? 13, (v) => set({ power: v }), 1, 4, 40))); break;
      case 'coin': out.push(this.row('Nilai', this.num(o.value ?? 1, (v) => set({ value: Math.round(v) }), 1, 1, 1000))); break;
      case 'sign':
        out.push(this.row('Tulisan', this.text(o.text, (v) => { if (v !== o.text) set({ text: v.slice(0, 140) }); }, { multiline: true })));
        out.push(yawSel('Menghadap'));
        break;
      case 'spawn': out.push(yawSel('Pemain menghadap')); break;
      case 'enemy':
        out.push(this.row('Jenis', this.select(Object.entries(ENEMY_LABEL), o.enemy || 'rifleman', (v) => set({ enemy: v }))));
        out.push(yawSel('Menghadap'));
        out.push(this.check('Diam di tempat (penjaga)', !!o.static, (v) => set({ static: v || undefined })));
        break;
      case 'weapon': out.push(this.row('Senjata', this.select(Object.entries(WEAPON_LABEL), o.weapon || 'bx4', (v) => set({ weapon: v })))); break;
      case 'health': out.push(this.row('Tambah nyawa', this.num(o.amount ?? 50, (v) => set({ amount: Math.round(v) }), 5, 5, 100))); break;
      case 'ammo': out.push(this.row('Magasin', this.num(o.amount ?? 2, (v) => set({ amount: Math.round(v) }), 1, 1, 10))); break;
      case 'light':
        out.push(this.row('Terang', this.num(o.intensity ?? 16, (v) => set({ intensity: v }), 2, 1, 200)));
        out.push(this.row('Jangkauan', this.num(o.range ?? 16, (v) => set({ range: v }), 1, 2, 80), h('span', { class: 'unit' }, 'm')));
        break;
      default:
    }
    const hint = {
      coin: 'Koin otomatis terkumpul saat disentuh. Pakai aturan "koin terkumpul paling sedikit" untuk membuka sesuatu.',
      checkpoint: 'Saat pemain mati, ia kembali ke checkpoint terakhir yang disentuh.',
      hazard: 'Lava sudah punya aturan otomatis: menyentuh = mati. Bisa diubah di tab Aturan.',
      finish: 'Finish sudah punya aturan otomatis: menyentuh = menang.',
      door: 'Buka pintu dengan aturan, misalnya: KETIKA koin ≥ 5 MAKA buka pintu.',
      spawn: 'Tempat pemain muncul. Hanya ada satu.',
      trampoline: 'Pemain terlempar ke atas saat mendarat di sini.',
    }[o.type];
    if (hint) out.push(h('p', { class: 'phint' }, hint));
    return h('div', { class: 'pbody' }, ...out);
  }

  // ---- rules ---------------------------------------------------------------------------------
  rulesFor(id) {
    return this.doc.rules.filter((r) => r.when.target === id || r.do.some((a) => a.target === id));
  }

  sentence(r) {
    const name = (id) => displayName(this.doc.get(id));
    let w = EVENT_LABEL[r.when.event] || r.when.event;
    if (r.when.target) w += ` ${name(r.when.target)}`;
    if (r.when.count !== undefined) w += ` ${r.when.count}`;
    if (r.when.event === 'every') w += ` ${r.when.seconds} detik`;
    const cond = (c) => (!c ? '?' : c.kind === 'touching' ? `menyentuh ${name(c.target)}` : `${c.left === 'var' ? c.name : COND_LEFT_LABEL[c.left]} ${OP_SIGN[c.op] || c.op} ${c.value}`);
    const act = (a) => {
      if (a.action === 'if') return `jika ${cond(a.cond)} { ${(a.then || []).map(act).join(', ') || '…'} }${(a.else || []).length ? ` lainnya { ${a.else.map(act).join(', ')} }` : ''}`;
      if (a.action === 'repeat') return `ulangi ${a.times}× { ${(a.do || []).map(act).join(', ') || '…'} }`;
      if (a.action === 'wait') return `tunggu ${a.seconds} detik`;
      if (a.action === 'set_var') return `atur ${a.name} = ${a.value}`;
      if (a.action === 'change_var') return `ubah ${a.name} ${a.amount >= 0 ? '+' : ''}${a.amount}`;
      if (a.action === 'move_by') return `gerakkan ${name(a.target)} (${(a.by || []).join(', ')})`;
      let s = ACTION_LABEL[a.action] || a.action;
      if (a.target) s += ` ${name(a.target)}`;
      if (a.amount !== undefined) s += ` ${a.amount}`;
      if (a.seconds !== undefined && a.action === 'start_timer') s += ` ${a.seconds} detik`;
      if (a.text) s += ` “${a.text}”`;
      if (a.sound) s += ` ${SOUND_LABEL[a.sound] || a.sound}`;
      return s;
    };
    return h('div', { class: 'rtext' }, h('b', {}, 'KETIKA '), w, h('br'), h('b', {}, 'MAKA '), r.do.map(act).join(', ') || '(belum ada aksi)');
  }

  ruleCards(rules, newRule) {
    const out = [];
    for (const r of rules) {
      if (this.editing && this.editing.id === r.id) { out.push(this.ruleEditor()); continue; }
      if (isBlockRule(r)) {
        out.push(h('div', { class: 'rule', title: 'Aturan ini memakai blok kontrol' }, this.sentence(r),
          h('button', { class: 'openblk', onclick: () => this.ui.openBlocks(r.id) }, '🧩 Buka di Blok kode')));
        continue;
      }
      out.push(h('div', { class: 'rule', onclick: () => { this.editing = JSON.parse(JSON.stringify(r)); this.render(); }, title: 'Klik untuk mengubah' }, this.sentence(r)));
    }
    if (this.editing && !rules.some((r) => r.id === this.editing.id)) out.push(this.ruleEditor());
    else if (!this.editing) out.push(h('button', { class: 'addrule', onclick: () => { this.editing = newRule(); this.render(); } }, '+ Tambah aturan'));
    return out;
  }

  rulesBody(o) {
    const touchable = TOUCHABLE.has(o.type);
    const rules = this.rulesFor(o.id);
    const newRule = () => ({
      id: this.doc.newRuleId(),
      when: touchable ? { event: 'touch', target: o.id } : { event: 'start' },
      do: [o.type === 'door' ? { action: 'open', target: o.id } : { action: 'message', text: 'Halo!' }],
    });
    return h('div', { class: 'pbody' },
      h('p', { class: 'phint' }, 'Aturan membuat game hidup tanpa coding: pilih KETIKA sesuatu terjadi, lalu MAKA apa yang terjadi.'),
      ...this.ruleCards(rules, newRule));
  }

  objectOptions(filter) {
    return this.doc.objects.filter(filter).map((x) => [x.id, `${TYPE_ICON[x.type] || ''} ${displayName(x)}`]);
  }

  ruleEditor() {
    const r = this.editing;
    const redraw = () => this.render();
    const allObjects = (t) => this.objectOptions((x) => (t ? t.includes(x.type) : TOUCHABLE.has(x.type)));
    const whenParams = [];
    for (const p of EVENTS[r.when.event] || []) {
      if (p === 'target') {
        const opts = allObjects();
        if (!r.when.target && opts.length) r.when.target = opts[0][0];
        whenParams.push(this.select(opts, r.when.target, (v) => { r.when.target = v; }));
      }
      if (p === 'count') {
        if (r.when.count === undefined) r.when.count = 5;
        whenParams.push(this.num(r.when.count, (v) => { r.when.count = Math.max(0, Math.round(v)); }, 1, 0));
      }
      if (p === 'seconds') {
        if (r.when.seconds === undefined) r.when.seconds = 2;
        whenParams.push(this.num(r.when.seconds, (v) => { r.when.seconds = Math.max(0.5, v); }, 0.5, 0.5, 3600), h('span', { class: 'unit' }, 'detik'));
      }
    }
    const eventSel = this.select(Object.entries(EVENT_LABEL), r.when.event, (v) => {
      r.when = { event: v };
      redraw();
    });
    const actionRows = r.do.map((a, i) => {
      const params = [];
      const need = [...(ACTIONS[a.action] || []), ...(ACTION_OPTIONAL[a.action] || [])];
      for (const p of need) {
        if (p === 'target') {
          const types = a.action === 'open' || a.action === 'close' ? ['door'] : a.action === 'move_by' ? ['block', 'hazard', 'door', 'mover', 'trampoline', 'checkpoint', 'finish', 'coin', 'sign'] : null;
          const opts = types ? allObjects(types) : this.objectOptions(() => true).filter(([id]) => this.doc.get(id).type !== 'spawn');
          if (!opts.length) { params.push(h('span', { class: 'warn' }, types ? 'Belum ada pintu' : 'Belum ada benda')); continue; }
          if (!a.target || !opts.some(([id]) => id === a.target)) a.target = opts[0][0];
          params.push(this.select(opts, a.target, (v) => { a.target = v; }));
        }
        if (p === 'amount') { if (a.amount === undefined) a.amount = 10; params.push(this.num(a.amount, (v) => { a.amount = v; }, 1)); }
        if (p === 'text') {
          const optional = (ACTION_OPTIONAL[a.action] || []).includes('text');
          if (a.text === undefined && !optional) a.text = 'Halo!';
          params.push(h('input', { type: 'text', maxlength: 140, value: a.text || '', placeholder: optional ? 'Pesan (opsional)' : 'Tulis pesan…',
            oninput: (e) => { a.text = e.target.value || (optional ? undefined : ''); } }));
        }
        if (p === 'seconds') {
          const optional = (ACTION_OPTIONAL[a.action] || []).includes('seconds');
          if (a.seconds === undefined && !optional) a.seconds = 30;
          params.push(this.num(a.seconds ?? 3, (v) => { a.seconds = Math.max(1, v); }, 1, 1, 3600), h('span', { class: 'unit' }, 'detik'));
        }
        if (p === 'sound') { if (!a.sound) a.sound = 'coin'; params.push(this.select(SOUNDS.map((s) => [s, SOUND_LABEL[s]]), a.sound, (v) => { a.sound = v; })); }
        if (p === 'name') {
          const vars = (this.doc.p.variables || []).map((v) => [v.name, v.name]);
          if (!vars.length) { params.push(h('span', { class: 'warn' }, 'Buat variabel di panel Dunia')); continue; }
          if (!a.name || !vars.some(([n]) => n === a.name)) a.name = vars[0][0];
          params.push(this.select(vars, a.name, (v) => { a.name = v; }));
        }
        if (p === 'value') { if (a.value === undefined) a.value = 0; params.push(h('span', { class: 'unit' }, '='), this.num(a.value, (v) => { a.value = v; }, 1)); }
        if (p === 'by') {
          if (!a.by) a.by = [0, 2, 0];
          params.push(...[0, 1, 2].map((i) => { const inp = this.num(a.by[i], (v) => { a.by[i] = v; }, 0.5, -200, 200); inp.title = 'XYZ'[i]; return inp; }));
          if (a.seconds === undefined) a.seconds = 1;
        }
      }
      return h('div', { class: 'arow' },
        this.select(B_ACTIONS.map((k) => [k, ACTION_LABEL[k]]), a.action, (v) => { r.do[i] = { action: v }; redraw(); }),
        ...params,
        r.do.length > 1 ? h('button', { class: 'x', title: 'Hapus aksi', onclick: () => { r.do.splice(i, 1); redraw(); } }, '✕') : null);
    });
    const save = () => {
      for (const a of r.do) if (a.action === 'message' && !a.text) { this.ui.toast('Pesan belum diisi', true); return; }
      if ((EVENTS[r.when.event] || []).includes('target') && !r.when.target) { this.ui.toast('Pilih bendanya dulu', true); return; }
      for (const a of r.do) if ((ACTIONS[a.action] || []).includes('target') && !a.target) { this.ui.toast('Ada aksi yang belum memilih benda', true); return; }
      this.doc.setRule(r);
      this.editing = null;
      this.render();
      this.ui.toast('Aturan disimpan');
    };
    const exists = this.doc.rules.some((x) => x.id === r.id);
    return h('div', { class: 'rule editing' },
      h('div', { class: 'rlabel' }, 'KETIKA'),
      h('div', { class: 'arow' }, eventSel, ...whenParams),
      h('div', { class: 'rlabel' }, 'MAKA'),
      ...actionRows,
      r.do.length < 10 ? h('button', { class: 'addact', onclick: () => { r.do.push({ action: 'message', text: 'Halo!' }); redraw(); } }, '+ aksi lain') : null,
      h('div', { class: 'rbtns' },
        h('button', { class: 'primary', onclick: save }, 'Simpan'),
        h('button', { onclick: () => { this.editing = null; redraw(); } }, 'Batal'),
        exists ? h('button', { class: 'danger', onclick: () => { this.doc.removeRule(r.id); this.editing = null; redraw(); } }, 'Hapus') : null));
  }

  variablesEditor() {
    const vars = this.doc.p.variables || [];
    const save = (list) => this.doc.setVariables(list);
    const rows = vars.map((v, i) => h('div', { class: 'varrow' },
      h('input', { type: 'text', value: v.name, maxlength: 24, title: 'Nama', onfocus: () => { this.typing = true; },
        onblur: (e) => { this.typing = false; const n = e.target.value.trim(); if (n && n !== v.name && /^[A-Za-z0-9_][A-Za-z0-9_ ]{0,23}$/.test(n) && !vars.some((x) => x.name === n)) this.renameVar(v.name, n); else this.blurred(); } }),
      this.num(v.value || 0, (x) => { const l = vars.map((y) => ({ ...y })); l[i].value = x; save(l); }, 1),
      h('label', { class: 'pcheck', title: 'Tampilkan di layar' }, h('input', { type: 'checkbox', checked: !!v.show, onchange: (e) => { const l = vars.map((y) => ({ ...y })); l[i].show = e.target.checked; save(l); } }), '👁'),
      h('button', { class: 'x', title: 'Hapus variabel', onclick: () => save(vars.filter((_, j) => j !== i)) }, '✕')));
    return h('div', { class: 'vars' }, ...rows,
      h('button', { class: 'addrule', onclick: () => {
        let n = 1; while (vars.some((v) => v.name === `Variabel ${n}`)) n++;
        save([...vars, { name: `Variabel ${n}`, value: 0, show: true }]);
      } }, '+ Variabel baru'));
  }

  renameVar(from, to) {
    this.doc.snapshot();
    const p = this.doc.p;
    p.variables = p.variables.map((v) => (v.name === from ? { ...v, name: to } : v));
    const walk = (list) => (list || []).forEach((a) => {
      if (a.name === from) a.name = to;
      if (a.cond && a.cond.name === from) a.cond.name = to;
      if (typeof a.text === 'string') a.text = a.text.split(`{${from}}`).join(`{${to}}`);
      walk(a.then); walk(a.else); walk(a.do);
    });
    for (const r of p.rules) walk(r.do);
    for (const l of p.looseBlocks || []) walk(l.do);
    this.doc.changed('change');
  }

  // ---- world panel ------------------------------------------------------------------------------
  worldPanel() {
    const p = this.doc.p;
    const skyOpts = Object.entries(SKIES).map(([k, v]) => [k, v.label]);
    if (p.customEnv) skyOpts.unshift(['custom', 'Bawaan game ini']);
    const weapons = h('div', { class: 'checks' }, ...Object.entries(WEAPON_LABEL).map(([id, label]) =>
      this.check(label, (p.loadout || []).includes(id), (v) => {
        const set = new Set(p.loadout || []);
        if (v) set.add(id); else set.delete(id);
        this.doc.setWorld({ loadout: [...set] });
      })));
    const globalRules = this.doc.rules.filter((r) => !r.when.target);
    const newGlobal = () => ({ id: this.doc.newRuleId(), when: { event: 'start' }, do: [{ action: 'message', text: 'Selamat bermain!' }] });

    const list = h('div', { class: 'olist' });
    const q = this.filter.toLowerCase();
    const items = this.doc.objects.filter((o) => !q || displayName(o).toLowerCase().includes(q) || (TYPE_LABEL[o.type] || '').toLowerCase().includes(q));
    for (const o of items.slice(0, 300)) {
      list.append(h('button', { class: 'oitem', onclick: () => { this.editor.select(o.id); this.editor.focus(o.id); } },
        h('span', {}, TYPE_ICON[o.type] || '⬛'), displayName(o)));
    }
    if (items.length > 300) list.append(h('p', { class: 'phint' }, `…dan ${items.length - 300} lainnya. Ketik di kotak cari.`));

    return h('div', { class: 'pwrap' },
      h('div', { class: 'phead' }, h('span', { class: 'picon' }, '🌍'), h('div', {}, h('div', { class: 'ptitle' }, 'Dunia'), h('div', { class: 'psub' }, 'Klik benda di dunia untuk mengubahnya'))),
      h('div', { class: 'pbody' },
        this.row('Nama game', this.text(p.name, (v) => { if (v.trim() && v.trim() !== p.name) this.doc.setWorld({ name: v.trim().slice(0, 60) }); }, { max: 60 })),
        this.row('Deskripsi', this.text(p.description, (v) => { if (v !== p.description) this.doc.setWorld({ description: v.slice(0, 600) }); }, { multiline: true, max: 600, placeholder: 'Ceritakan gamemu…' })),
        this.row('Tujuan', this.text(p.goal, (v) => { if (v !== p.goal) this.doc.setWorld({ goal: v.slice(0, 60) }); }, { max: 60, placeholder: 'mis. Capai garis finish' })),
        this.row('Langit', this.select(skyOpts, p.customEnv && p.sky === 'custom' ? 'custom' : p.sky, (v) => this.doc.setWorld(v === 'custom' ? { sky: 'custom' } : { sky: v, customEnv: null }))),
        this.row('Saat mati', this.select([['respawn', 'Kembali ke checkpoint'], ['lose', 'Kalah (game selesai)']], p.onDeath, (v) => this.doc.setWorld({ onDeath: v }))),
        this.row('Pemain', this.select([[1, '1 — main sendiri'], ...[2, 3, 4, 5, 6, 7, 8].map((n) => [n, `sampai ${n} pemain (multiplayer)`])], p.maxPlayers || 1,
          (v) => this.doc.setWorld({ maxPlayers: +v }))),
        (p.maxPlayers || 1) > 1 ? h('p', { class: 'phint' }, 'Multiplayer: setelah game terbit, pemain di ruangan yang sama saling melihat (karakter, nama, emote). Tiap pemain tetap punya koin & musuh sendiri.') : null,
        this.row('Senjata awal', weapons),
        h('h4', {}, 'Variabel'),
        h('p', { class: 'phint' }, 'Angka yang bisa diubah aturan/blok, misal "Gelombang" atau "Kunci". Centang 👁 supaya terlihat di layar saat main. Pakai {nama} di pesan.'),
        this.variablesEditor(),
        h('h4', {}, 'Aturan umum'),
        h('p', { class: 'phint' }, 'Aturan yang tidak terikat satu benda, misalnya saat game mulai atau saat waktu habis.'),
        ...this.ruleCards(globalRules, newGlobal),
        h('h4', {}, `Benda di dunia (${this.doc.objects.length})`),
        h('input', { type: 'search', placeholder: 'Cari benda…', value: this.filter, oninput: (e) => { this.filter = e.target.value; const pos = e.target.selectionStart; this.render(); const s = this.root.querySelector('input[type=search]'); s.focus(); s.setSelectionRange(pos, pos); } }),
        list));
  }
}
