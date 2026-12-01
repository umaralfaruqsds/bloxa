// Multiplayer rooms over Supabase Realtime (Phoenix protocol, vsn 1.0.0 JSON messages).
// Players in the same room see each other move and emote. Each player still plays their own copy of the game
// (coins, doors and enemies are local). Private channel: the server only lets active, signed-in accounts join rooms of
// published games (RLS on realtime.messages, migration 0014). Nothing here is a chat.
import * as THREE from '../vendor/three.module.min.js';
import { PlayerAvatar } from './avatar.js';

const SEND_HZ = 5;
const IDLE_KEEPALIVE = 2.5; // seconds between "still here" updates when standing still
const MAX_ROOMS = 50;

function nameTag(text) {
  const c = document.createElement('canvas');
  c.width = 256; c.height = 64;
  const g = c.getContext('2d');
  g.font = '600 30px Segoe UI, sans-serif';
  const w = Math.min(244, g.measureText(text).width + 28);
  g.fillStyle = 'rgba(10,11,15,0.65)';
  g.beginPath(); g.roundRect((256 - w) / 2, 8, w, 46, 14); g.fill();
  g.fillStyle = '#ffffff'; g.textAlign = 'center'; g.textBaseline = 'middle';
  g.fillText(text, 128, 32, 230);
  const t = new THREE.CanvasTexture(c);
  t.colorSpace = THREE.SRGBColorSpace;
  const s = new THREE.Sprite(new THREE.SpriteMaterial({ map: t, depthWrite: false, transparent: true }));
  s.scale.set(1.6, 0.4, 1);
  return s;
}

function colorsFor(key) {
  let h = 0;
  for (const ch of String(key)) h = (h * 31 + ch.charCodeAt(0)) >>> 0;
  const shirt = new THREE.Color().setHSL((h % 360) / 360, 0.6, 0.5);
  const pants = new THREE.Color().setHSL(((h >> 9) % 360) / 360, 0.35, 0.28);
  return { shirt: `#${shirt.getHexString()}`, pants: `#${pants.getHexString()}` };
}

export class Multiplayer {
  /** session: { supabaseUrl, publishableKey, accessToken, userId, username, gameId } */
  constructor(game, session, maxPlayers) {
    this.g = game;
    this.s = session;
    this.max = Math.max(2, Math.min(8, maxPlayers));
    this.room = 1;
    this.members = new Map(); // presence key -> { name }
    this.remotes = new Map(); // presence key -> remote player
    this.ref = 0;
    this.retries = 0;
    this.closing = false;
    this.sendT = 0;
    this.lastSent = '';
    this.lastSentAt = 0;
    this.status = 'menghubungkan…';
    this.blocked = new Set();   // people I blocked: their chat is hidden
    this.chatReady = false;
  }

  get topic() { return `realtime:game:${this.s.gameId}:${this.room}`; }
  get chatTopic() { return `realtime:chat:${this.s.gameId}:${this.room}`; }
  get joined() { return this.state === 'joined' && this.tracked; }

  start() {
    this.loadBlocked();
    this.connect();
    this.tokenTimer = setInterval(() => this.refreshToken(), 15 * 60 * 1000);
    this.onHide = () => this.stop();   // leave the room right away when the window closes
    window.addEventListener('pagehide', this.onHide);
  }

  stop() {
    this.closing = true;
    clearInterval(this.hb);
    clearInterval(this.tokenTimer);
    window.removeEventListener('pagehide', this.onHide);
    try { if (this.ws && this.ws.readyState === 1) this.push(this.topic, 'phx_leave', {}); } catch { /* ignore */ }
    try { this.ws?.close(); } catch { /* ignore */ }
    for (const key of [...this.remotes.keys()]) this.removeRemote(key);
    this.g.hud.netStatus(null);
    this.setChat(false);
  }

  connect() {
    const url = `${this.s.supabaseUrl.replace(/^http/, 'ws')}/realtime/v1/websocket?apikey=${encodeURIComponent(this.s.publishableKey)}&vsn=1.0.0`;
    let ws;
    try { ws = new WebSocket(url); } catch { this.fail('tidak bisa terhubung'); return; }
    this.ws = ws;
    ws.onopen = () => {
      this.retries = 0;
      this.join();
      clearInterval(this.hb);
      this.hb = setInterval(() => this.push('phoenix', 'heartbeat', {}, null), 25000);
    };
    ws.onmessage = (e) => { try { this.onMessage(JSON.parse(e.data)); } catch { /* ignore malformed frames */ } };
    ws.onclose = () => {
      clearInterval(this.hb);
      this.setChat(false);
      this.state = 'closed';
      if (!this.closing && !this.failed) this.reconnect();
    };
  }

  reconnect() {
    if (++this.retries > 6) { this.fail('koneksi terputus'); return; }
    this.status = 'menyambung ulang…';
    this.g.hud.netStatus(`👥 ${this.status}`);
    setTimeout(() => { if (!this.closing) this.connect(); }, Math.min(30000, 1000 * 2 ** this.retries));
  }

  push(topic, event, payload, joinRef = this.joinRef) {
    if (!this.ws || this.ws.readyState !== 1) return null;
    const ref = String(++this.ref);
    this.ws.send(JSON.stringify({ topic, event, payload, ref, join_ref: joinRef }));
    return ref;
  }

  join() {
    this.joinRef = String(++this.ref);
    this.state = 'joining';
    this.tracked = false;
    this.members.clear();
    this.ws.send(JSON.stringify({
      topic: this.topic,
      event: 'phx_join',
      payload: {
        config: { broadcast: { ack: false, self: false }, presence: { enabled: true, key: this.s.userId }, postgres_changes: [], private: true },
        access_token: this.s.accessToken,
      },
      ref: this.joinRef,
      join_ref: this.joinRef,
    }));
  }

  nextRoom() {
    this.push(this.topic, 'phx_leave', {});
    if (this.chatJoinRef) this.push(this.chatTopic, 'phx_leave', {}, this.chatJoinRef);
    this.setChat(false);
    for (const key of [...this.remotes.keys()]) this.removeRemote(key);
    if (++this.room > MAX_ROOMS) { this.fail('semua ruangan penuh'); return; }
    this.join();
  }

  track() {
    this.tracked = true;
    this.push(this.topic, 'presence', { type: 'presence', event: 'track', payload: { name: this.s.username || 'Pemain', t: Date.now() } });
    this.g.hud.killfeed(`👥 Masuk ruangan ${this.room}`, false);
  }

  onMessage(m) {
    if (m && m.topic === this.chatTopic) { this.onChatChannel(m); return; }
    if (!m || m.topic !== this.topic) return;
    switch (m.event) {
      case 'phx_reply':
        if (m.ref === this.joinRef) {
          if (m.payload && m.payload.status === 'ok') { this.state = 'joined'; this.joinChat(); }
          else this.fail(m.payload?.response?.reason ? 'akses ditolak' : 'tidak bisa masuk ruangan');
        }
        break;
      case 'presence_state':
        this.applyPresence(m.payload || {}, {});
        if (!this.tracked) {
          const others = [...this.members.keys()].filter((k) => k !== this.s.userId).length;
          if (others >= this.max) { this.nextRoom(); return; }
          this.track();
        }
        break;
      case 'presence_diff':
        this.applyPresence(m.payload?.joins || {}, m.payload?.leaves || {});
        break;
      case 'broadcast':
        if (m.payload && m.payload.event === 's' && m.payload.payload) this.onState(m.payload.payload);
        break;
      case 'system':
        if (m.payload && m.payload.status === 'error') this.fail('akses ditolak');
        break;
      case 'phx_error':
        if (!this.closing) { this.state = 'closed'; try { this.ws.close(); } catch { /* reconnects */ } }
        break;
      default:
    }
  }

  applyPresence(joins, leaves) {
    for (const [key, v] of Object.entries(joins)) {
      const meta = v && Array.isArray(v.metas) ? v.metas[v.metas.length - 1] : null;
      const name = (meta && typeof meta.name === 'string' ? meta.name : 'Pemain').slice(0, 20);
      const isNew = !this.members.has(key);
      this.members.set(key, { name });
      if (isNew && key !== this.s.userId && this.tracked) {
        this.g.hud.killfeed(`👋 ${name} bergabung`, false);
        this.lastSentAt = 0; // send my state right away so the newcomer sees me even if I stand still
      }
      const r = this.remotes.get(key);
      if (r && r.name !== name) { r.name = name; this.retag(r); }
    }
    for (const [key] of Object.entries(leaves)) {
      if (key === this.s.userId) continue;
      const m = this.members.get(key);
      this.members.delete(key);
      if (m) this.g.hud.killfeed(`${m.name} keluar`, false);
      this.removeRemote(key);
    }
  }

  onState(p) {
    const key = typeof p.k === 'string' ? p.k : null;
    if (!key || key === this.s.userId || !this.members.has(key)) return;
    if (!Array.isArray(p.p) || p.p.length !== 3 || !p.p.every((v) => Number.isFinite(v) && Math.abs(v) < 5000)) return;
    let r = this.remotes.get(key);
    if (!r) {
      const avatar = new PlayerAvatar(this.g.scene, colorsFor(key));
      const pos = new THREE.Vector3(...p.p);
      r = { key, avatar, name: this.members.get(key).name, from: pos.clone(), to: pos.clone(), pos: pos.clone(), yaw: +p.y || 0, yawTo: +p.y || 0, t: 1, seen: performance.now() };
      this.retag(r);
      this.remotes.set(key, r);
    }
    r.from.copy(r.pos);
    r.to.set(p.p[0], p.p[1], p.p[2]);
    r.t = 0;
    r.recvAt = performance.now();
    r.yawTo = Number.isFinite(p.y) ? p.y : r.yawTo;
    r.speed = Number.isFinite(p.v) ? Math.min(20, p.v) : 0;
    r.onGround = p.g !== 0;
    r.crouch = Number.isFinite(p.c) ? Math.max(0, Math.min(1, p.c)) : 0;
    r.emote = typeof p.e === 'string' && p.e.length < 12 ? p.e : null;
    r.dead = p.d === 1;
    r.seen = performance.now();
  }

  retag(r) {
    if (r.tag) this.g.scene.remove(r.tag);
    r.tag = nameTag(r.name);
    this.g.scene.add(r.tag);
  }

  removeRemote(key) {
    const r = this.remotes.get(key);
    if (!r) return;
    this.g.scene.remove(r.avatar.root);
    if (r.tag) this.g.scene.remove(r.tag);
    this.remotes.delete(key);
  }

  async refreshToken() {
    try {
      const s = await this.g.hostSession();
      if (s && s.accessToken && s.accessToken !== this.s.accessToken) {
        this.s.accessToken = s.accessToken;
        this.push(this.topic, 'access_token', { access_token: s.accessToken });
      }
    } catch { /* keep the old token; the channel closes if it expires */ }
  }

  // ---- safe chat (server-filtered; players can only READ the chat topic) ----
  joinChat() {
    this.chatJoinRef = String(++this.ref);
    this.ws.send(JSON.stringify({
      topic: this.chatTopic,
      event: 'phx_join',
      payload: { config: { broadcast: { ack: false, self: false }, presence: { enabled: false }, postgres_changes: [], private: true },
        access_token: this.s.accessToken },
      ref: this.chatJoinRef,
      join_ref: this.chatJoinRef,
    }));
  }

  setChat(on) {
    this.chatReady = on;
    this.g.chat?.setAvailable(on);
  }

  onChatChannel(m) {
    if (m.event === 'phx_reply' && m.ref === this.chatJoinRef) { this.setChat(!!(m.payload && m.payload.status === 'ok')); return; }
    if (m.event === 'phx_error' || m.event === 'phx_close') { this.setChat(false); return; }
    if (m.event !== 'broadcast' || !m.payload || m.payload.event !== 'chat') return;
    const p = m.payload.payload;
    if (!p || typeof p.k !== 'string' || typeof p.text !== 'string' || p.text.length > 200) return;
    if (p.k === this.s.userId || this.blocked.has(p.k)) return;
    this.g.chat?.add({ id: typeof p.id === 'string' ? p.id : null, k: p.k, name: typeof p.name === 'string' ? p.name : 'Pemain', text: p.text });
  }

  /** PostgREST call as the signed-in player; throws an Error with the server's friendly message. */
  async rest(path, body) {
    const r = await fetch(`${this.s.supabaseUrl}/rest/v1/${path}`, {
      method: body === undefined ? 'GET' : 'POST',
      headers: { apikey: this.s.publishableKey, Authorization: `Bearer ${this.s.accessToken}`, 'Content-Type': 'application/json' },
      body: body === undefined ? undefined : JSON.stringify(body),
    }).catch(() => null);
    if (!r) throw new Error('Tidak ada koneksi internet.');
    const data = await r.json().catch(() => null);
    if (!r.ok) {
      const friendly = data && typeof data.details === 'string' && data.details ? data.details
        : r.status === 401 ? 'Sesi habis. Keluar lalu masuk lagi ke game.' : 'Gagal. Coba lagi.';
      throw new Error(friendly);
    }
    return data;
  }

  sendChat(text) {
    return this.rest('rpc/send_chat', { p_game_id: this.s.gameId, p_room: this.room, p_text: text });
  }

  async report(messageId, reason) {
    if (!messageId) throw new Error('Pesan ini tidak bisa dilaporkan.');
    await this.rest('rpc/report_chat_message', { p_message_id: messageId, p_reason: reason });
  }

  async block(userId) {
    await this.rest('rpc/block_user', { p_user_id: userId });
    this.blocked.add(userId);
  }

  async loadBlocked() {
    try {
      const rows = await this.rest('blocked_users?select=blocked_id');
      if (Array.isArray(rows)) for (const r of rows) if (r && typeof r.blocked_id === 'string') this.blocked.add(r.blocked_id);
    } catch { /* chat still works; blocked people just are not pre-hidden */ }
  }

  fail(reason) {
    if (this.failed) return;
    this.failed = true;
    this.closing = true;
    clearInterval(this.hb);
    try { this.ws?.close(); } catch { /* ignore */ }
    for (const key of [...this.remotes.keys()]) this.removeRemote(key);
    this.setChat(false);
    this.g.hud.netStatus(`👥 offline (${reason})`);
  }

  update(dt) {
    const now = performance.now();
    // send my state a few times a second (and a slow keep-alive while standing still)
    this.sendT -= dt;
    if (this.joined && this.sendT <= 0) {
      this.sendT = 1 / SEND_HZ;
      const pl = this.g.player;
      const st = {
        k: this.s.userId,
        p: [pl.pos.x, pl.pos.y, pl.pos.z].map((v) => Math.round(v * 100) / 100),
        y: Math.round(pl.yaw * 1000) / 1000,
        v: Math.round((pl.speed || 0) * 10) / 10,
        g: pl.onGround ? 1 : 0,
        c: Math.round(Math.max(0, (1.8 - pl.height) / 0.65) * 10) / 10,
        e: this.g.emote || '',
        d: pl.dead ? 1 : 0,
      };
      const sig = JSON.stringify(st);
      if (sig !== this.lastSent || now - this.lastSentAt > IDLE_KEEPALIVE * 1000) {
        this.push(this.topic, 'broadcast', { type: 'broadcast', event: 's', payload: st });
        this.lastSent = sig;
        this.lastSentAt = now;
      }
    }
    // draw everyone else, smoothly between updates
    for (const r of this.remotes.values()) {
      if (now - r.seen > 15000) { this.removeRemote(r.key); continue; }
      // glide from the last drawn spot to the newest one over one send interval (real time, so slow frames still keep up)
      r.t = Math.min(1, (now - (r.recvAt || now)) / (1000 / SEND_HZ));
      r.pos.lerpVectors(r.from, r.to, r.t);
      let dy = r.yawTo - r.yaw;
      while (dy > Math.PI) dy -= Math.PI * 2;
      while (dy < -Math.PI) dy += Math.PI * 2;
      r.yaw += dy * Math.min(1, dt * 12);
      r.avatar.update(dt, { pos: r.pos, yaw: r.yaw, speed: r.speed || 0, onGround: r.onGround !== false, crouch: r.crouch || 0, emote: r.emote, visible: true, dead: r.dead });
      r.tag.position.set(r.pos.x, r.pos.y + 2.25 - (r.crouch || 0) * 0.35, r.pos.z);
    }
    const n = this.joined ? Math.max(1, this.members.size) : 0;
    this.status = this.joined ? `${n}/${this.max} di ruangan ${this.room}` : this.failed ? this.status : 'menghubungkan…';
    if (!this.failed) this.g.hud.netStatus(`👥 ${this.status}`);
  }
}
