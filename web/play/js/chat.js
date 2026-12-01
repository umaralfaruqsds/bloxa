// Safe text chat UI for multiplayer rooms. Messages are sent through the BLOXA server (public.send_chat), which
// censors bad words, hides phone numbers/links and mutes players who keep swearing (1 h, then 4 h). Everything
// shown here is plain text (textContent) — never HTML. There is no voice chat.
const $ = (s) => document.querySelector(s);
const FADE_MS = 15000;
const REASONS = [
  ['harassment', 'Kata kasar / menghina'],
  ['personal_information', 'Minta data pribadi / ajak ketemuan'],
  ['inappropriate_content', 'Hal tidak pantas'],
  ['other', 'Lainnya'],
];
const TIP = '🛡️ Chat aman: jangan pernah kasih nama lengkap, alamat, sekolah, nomor HP, atau password. '
  + 'Ada yang bikin tidak nyaman? Klik namanya → Laporkan / Blokir, lalu bilang ke orang tua.';

export class ChatUI {
  constructor(game) {
    this.g = game;
    this.box = $('[data-chat]');
    this.log = $('[data-chatlog]');
    this.form = $('[data-chatform]');
    this.input = $('[data-chatinput]');
    this.btn = $('[data-chatbtn]');
    this.menu = $('[data-chatmenu]');
    this.available = false;
    this.isOpen = false;
    this.sending = false;
    this.form.addEventListener('submit', (e) => { e.preventDefault(); this.submit(); });
    this.input.addEventListener('keydown', (e) => {
      e.stopPropagation();
      if (e.key === 'Escape') { e.preventDefault(); this.close(); }
    });
    this.btn.addEventListener('click', (e) => { e.stopPropagation(); if (this.isOpen) this.close(); else this.open(); });
    this.btn.addEventListener('touchstart', (e) => e.stopPropagation(), { passive: true });
    setInterval(() => this.fade(), 1000);
  }

  setAvailable(on) {
    if (this.available === on) return;
    this.available = on;
    this.box.hidden = !on;
    this.btn.hidden = !on;
    if (!on) this.close();
  }

  open() {
    if (!this.available || this.isOpen || this.g.state !== 'playing') return;
    this.isOpen = true;
    this.g.chatting = true;
    this.g.input.enabled = false;
    this.g.input.keys.clear();
    if (document.pointerLockElement) document.exitPointerLock();
    this.box.classList.add('open');
    this.form.hidden = false;
    this.input.value = '';
    setTimeout(() => this.input.focus(), 0);
    if (!localStorage.getItem('bloxa.chat.tip')) { localStorage.setItem('bloxa.chat.tip', '1'); this.system(TIP); }
  }

  close() {
    this.hideMenu();
    if (!this.isOpen) return;
    this.isOpen = false;
    this.form.hidden = true;
    this.input.blur();
    this.box.classList.remove('open');
    this.g.chatting = false;
    if (this.g.state === 'playing') {
      this.g.input.enabled = true;
      if (!this.g.input.isTouch) this.g.input.lock();
    }
    this.fade();
  }

  async submit() {
    const text = this.input.value.replace(/\s+/g, ' ').trim();
    if (!text) { this.close(); return; }
    if (this.sending || !this.g.mp) return;
    this.sending = true;
    this.input.disabled = true;
    try {
      const r = await this.g.mp.sendChat(text.slice(0, 120));
      this.add({ id: r.id, k: this.g.mp.s.userId, name: this.g.mp.s.username || 'Aku', text: r.text, mine: true });
      if (r.warning) this.system(r.warning);
      this.input.value = '';
      this.close();
    } catch (e) {
      this.system(e.message || 'Pesan tidak terkirim.');
    } finally {
      this.sending = false;
      this.input.disabled = false;
      if (this.isOpen) this.input.focus();
    }
  }

  line(cls) {
    const el = document.createElement('div');
    el.className = `cline ${cls || ''}`;
    el.dataset.t = String(Date.now());
    this.log.append(el);
    while (this.log.children.length > 40) this.log.firstChild.remove();
    this.log.scrollTop = this.log.scrollHeight;
    return el;
  }

  add(msg) {
    if (typeof msg.text !== 'string' || !msg.text) return;
    const el = this.line(msg.mine ? 'mine' : '');
    el.dataset.k = msg.k || '';
    const name = document.createElement('button');
    name.type = 'button';
    name.className = 'cname';
    name.textContent = `${String(msg.name || 'Pemain').slice(0, 20)}:`;
    if (!msg.mine) name.addEventListener('click', (e) => { e.stopPropagation(); this.showMenu(msg, name); });
    const body = document.createElement('span');
    body.textContent = ` ${msg.text.slice(0, 200)}`;
    el.append(name, body);
  }

  system(text) {
    this.line('sys').textContent = text;
  }

  removeFrom(key) {
    for (const el of [...this.log.children]) if (el.dataset.k === key) el.remove();
  }

  hideMenu() { this.menu.hidden = true; this.menu.replaceChildren(); }

  showMenu(msg, anchor) {
    this.hideMenu();
    const r = anchor.getBoundingClientRect();
    this.menu.style.left = `${Math.round(r.left)}px`;
    this.menu.style.top = `${Math.round(r.bottom + 4)}px`;
    const title = document.createElement('div');
    title.className = 'cmtitle';
    title.textContent = String(msg.name || 'Pemain').slice(0, 20);
    const button = (label, fn) => {
      const b = document.createElement('button');
      b.type = 'button';
      b.textContent = label;
      b.addEventListener('click', (e) => { e.stopPropagation(); fn(); });
      return b;
    };
    const main = () => {
      this.menu.replaceChildren(title,
        button('🚩 Laporkan', reasons),
        button('🚫 Blokir', block),
        button('Batal', () => this.hideMenu()));
    };
    const reasons = () => {
      this.menu.replaceChildren(title, ...REASONS.map(([code, label]) => button(label, () => report(code))), button('Kembali', main));
    };
    const report = async (code) => {
      this.hideMenu();
      try {
        await this.g.mp.report(msg.id, code);
        this.system(`🚩 Terima kasih. Laporan tentang ${msg.name} dikirim ke admin BLOXA.`);
      } catch (e) { this.system(e.message || 'Laporan gagal dikirim.'); }
    };
    const block = async () => {
      this.hideMenu();
      try {
        await this.g.mp.block(msg.k);
        this.removeFrom(msg.k);
        this.system(`🚫 ${msg.name} diblokir. Pesannya tidak akan muncul lagi.`);
      } catch (e) { this.system(e.message || 'Gagal memblokir.'); }
    };
    main();
    this.menu.hidden = false;
  }

  fade() {
    const now = Date.now();
    for (const el of this.log.children) el.classList.toggle('old', now - Number(el.dataset.t) > FADE_MS);
  }
}
