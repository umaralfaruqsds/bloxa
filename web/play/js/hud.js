// DOM heads-up display.
const $ = (s) => document.querySelector(s);
const escapeText = (t) => String(t).replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));

const MODE = { auto: 'OTOMATIS', semi: 'SEMI', bolt: 'BOLT-ACTION' };
const DIRS = ['U', 'TL', 'T', 'TG', 'S', 'BD', 'B', 'BL'];

export class Hud {
  constructor() {
    this.root = $('#hud');
    this.el = {
      hp: $('[data-hp]'), hpbar: $('[data-hpbar]'), wname: $('[data-wname]'), count: $('[data-count]'), mode: $('[data-mode]'),
      objTitle: $('[data-obj-title]'), objLeft: $('[data-obj-left]'), objTime: $('[data-obj-time]'), feed: $('[data-feed]'),
      hit: $('[data-hit]'), xhair: $('[data-xhair]'), vignette: $('[data-vignette]'), dmg: $('[data-dmg]'), scope: $('[data-scope]'),
      prompt: $('[data-prompt]'), msg: $('[data-msg]'), compass: $('[data-compass]'), fps: $('[data-fps]'),
      useBtn: document.querySelector('[data-btn="use"]'),
      ammo: $('.ammo'), stats: $('[data-stats]'), banner: $('[data-banner]'), emotes: $('[data-emotes]'), net: $('[data-net]'),
    };
    this.hitT = 0;
    this.vig = 0;
    this.indicators = [];
    // compass strip: N..NW repeated 3x, 8 labels * 45deg, 30px per label => 15px per 22.5deg
    const labels = [];
    for (let k = 0; k < 3; k++) for (const d of DIRS) labels.push(`<span>${d}</span><span>·</span>`);
    this.el.compass.innerHTML = labels.join('');
  }

  show(v) { this.root.hidden = !v; }

  netStatus(text) {
    if (!text) { this.el.net.hidden = true; return; }
    if (this.el.net.textContent !== text) this.el.net.textContent = text;
    this.el.net.hidden = false;
  }

  emoteMenu(open) {
    this.emoteOpen = !!open;
    this.el.emotes.hidden = !open;
  }

  weapon(w) {
    this.el.ammo.hidden = !w;
    if (!w) return;
    this.el.wname.textContent = w.def.name;
    this.el.count.innerHTML = `${w.mag}<small> / ${w.reserve}</small>`;
    this.el.count.classList.toggle('low', w.mag <= Math.ceil(w.def.magazine * 0.25));
    this.el.mode.textContent = MODE[w.def.mode] || '';
  }

  objective(title, left, total) {
    this.el.objTitle.textContent = title;
    this.el.objLeft.textContent = total ? `Musuh tersisa: ${left}/${total}` : '';
  }

  /** Coins / score / countdown from rules; null hides an item. */
  stats({ coins, totalCoins, score, timer, vars = [] }) {
    const parts = [];
    for (const [name, value] of vars) parts.push(`${escapeText(name)}: ${+(+value).toFixed(2)}`);
    if (coins !== null) parts.push(`🪙 ${coins}${totalCoins ? ` / ${totalCoins}` : ''}`);
    if (score !== null) parts.push(`⭐ ${score}`);
    if (timer !== null) parts.push(`⏱ ${Math.ceil(timer)}`);
    const html = parts.map((p) => `<span>${p}</span>`).join('');
    if (html !== this.lastStats) { this.el.stats.innerHTML = html; this.lastStats = html; }
    this.el.stats.hidden = parts.length === 0;
  }

  /** Big message from a rule ("Pintu terbuka!"); null clears it. */
  banner(text, seconds = 3) {
    clearTimeout(this.bannerT);
    if (!text) { this.el.banner.hidden = true; return; }
    this.el.banner.textContent = text;
    this.el.banner.hidden = false;
    this.bannerT = setTimeout(() => { this.el.banner.hidden = true; }, seconds * 1000);
  }

  time(sec) {
    const m = Math.floor(sec / 60), s = Math.floor(sec % 60);
    this.el.objTime.textContent = `${m}:${String(s).padStart(2, '0')}`;
  }

  killfeed(text, headshot) {
    const d = document.createElement('div');
    d.textContent = text;
    if (headshot) d.className = 'hs';
    this.el.feed.prepend(d);
    setTimeout(() => d.remove(), 4000);
    while (this.el.feed.children.length > 5) this.el.feed.lastChild.remove();
  }

  hitmarker(kill, head) {
    this.hitT = kill ? 0.35 : 0.16;
    this.el.hit.classList.toggle('kill', !!kill);
    this.el.hit.style.transform = head ? 'scale(1.25)' : 'scale(1)';
  }

  damage(fromPos, player) {
    this.vig = Math.min(1, this.vig + 0.45);
    if (!fromPos) return;
    const i = document.createElement('i');
    this.el.dmg.appendChild(i);
    const ind = { el: i, from: fromPos.clone(), t: 1.2 };
    this.indicators.push(ind);
    this.placeIndicator(ind, player);
    requestAnimationFrame(() => { i.style.opacity = '1'; });
  }

  placeIndicator(ind, player) {
    const dx = ind.from.x - player.pos.x, dz = ind.from.z - player.pos.z;
    const ang = Math.atan2(-dx, -dz) - player.yaw; // 0 = in front
    ind.el.style.transform = `rotate(${-ang}rad)`;
  }

  prompt(text) {
    if (text) { this.el.prompt.textContent = text; this.el.prompt.hidden = false; } else this.el.prompt.hidden = true;
    if (this.el.useBtn) this.el.useBtn.hidden = !text;
  }

  message(text) {
    if (text) { this.el.msg.textContent = text; this.el.msg.hidden = false; } else this.el.msg.hidden = true;
  }

  update(dt, player, spreadPx, scoped, fps) {
    const hp = Math.ceil(player.health);
    this.el.hp.textContent = hp;
    this.el.hpbar.style.width = `${(player.health / player.maxHealth) * 100}%`;
    this.el.hpbar.classList.toggle('low', player.health < 35);
    const lowHp = 1 - player.health / player.maxHealth;
    this.vig = Math.max(lowHp > 0.6 ? (lowHp - 0.6) * 1.6 : 0, this.vig - dt * 1.2);
    this.el.vignette.style.opacity = this.vig.toFixed(3);

    this.hitT -= dt;
    this.el.hit.style.opacity = this.hitT > 0 ? '1' : '0';

    // crosshair spread
    const xs = this.el.xhair.children;
    const g = 4 + spreadPx;
    xs[0].style.top = `${-g - 9}px`; xs[1].style.top = `${g}px`;
    xs[2].style.left = `${-g - 9}px`; xs[3].style.left = `${g}px`;
    this.el.xhair.style.opacity = spreadPx < 0 || player.ads > 0.5 || player.sprinting ? '0' : '1';
    this.el.scope.hidden = !scoped;

    for (const ind of this.indicators) {
      ind.t -= dt;
      this.placeIndicator(ind, player);
      if (ind.t < 0.6) ind.el.style.opacity = '0';
      if (ind.t <= 0) ind.el.remove();
    }
    this.indicators = this.indicators.filter((i) => i.t > 0);

    // compass: yaw 0 faces north (-z); heading grows clockwise
    let heading = (-player.yaw * 180) / Math.PI;
    heading = ((heading % 360) + 360) % 360;
    const pxPerDeg = 60 / 45;
    this.el.compass.style.left = `${150 - 15 - (360 + heading) * pxPerDeg}px`;
    if (fps !== undefined) this.el.fps.textContent = `${fps} fps`;
  }
}
