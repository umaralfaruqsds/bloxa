// Synthesised sound (no audio files needed): gunshots, reloads, footsteps, impacts, ambience. Spatial via WebAudio.

const SHOT = {
  rifle: { dur: 0.16, cut: 3800, q: 0.7, thump: 95, gain: 0.9, tail: 0.55 },
  smg: { dur: 0.1, cut: 4600, q: 0.8, thump: 120, gain: 0.7, tail: 0.4 },
  pistol: { dur: 0.11, cut: 3000, q: 0.9, thump: 140, gain: 0.7, tail: 0.45 },
  sniper: { dur: 0.32, cut: 2600, q: 0.6, thump: 62, gain: 1.15, tail: 0.9 },
};

export class GameAudio {
  constructor() {
    this.ctx = null;
    this.volume = 0.8;
  }

  init() {
    if (this.ctx) { this.ctx.resume(); return; }
    const AC = window.AudioContext || window.webkitAudioContext;
    if (!AC) return;
    const ctx = (this.ctx = new AC());
    this.master = ctx.createGain();
    this.master.gain.value = this.volume;
    const comp = ctx.createDynamicsCompressor();
    comp.threshold.value = -14; comp.ratio.value = 6; comp.attack.value = 0.002; comp.release.value = 0.2;
    this.master.connect(comp).connect(ctx.destination);

    // white noise buffer
    const len = ctx.sampleRate * 2;
    this.noise = ctx.createBuffer(1, len, ctx.sampleRate);
    const d = this.noise.getChannelData(0);
    for (let i = 0; i < len; i++) d[i] = Math.random() * 2 - 1;

    // outdoor reverb / echo off containers
    this.reverb = ctx.createConvolver();
    const irLen = Math.floor(ctx.sampleRate * 2.2);
    const ir = ctx.createBuffer(2, irLen, ctx.sampleRate);
    for (let ch = 0; ch < 2; ch++) {
      const c = ir.getChannelData(ch);
      for (let i = 0; i < irLen; i++) {
        const t = i / ctx.sampleRate;
        const slap = (Math.abs(t - 0.09 - ch * 0.013) < 0.004 ? 0.6 : 0) + (Math.abs(t - 0.23 - ch * 0.02) < 0.005 ? 0.35 : 0);
        c[i] = (Math.random() * 2 - 1) * (Math.exp(-t * 3.2) * 0.45 + slap);
      }
    }
    this.reverb.buffer = ir;
    this.reverbGain = ctx.createGain();
    this.reverbGain.gain.value = 0.32;
    this.reverb.connect(this.reverbGain).connect(this.master);
    this.startAmbience();
  }

  setVolume(v) {
    this.volume = v;
    if (this.master) this.master.gain.value = v;
  }

  get ready() { return !!this.ctx && this.ctx.state === 'running'; }

  updateListener(cam) {
    if (!this.ctx) return;
    const L = this.ctx.listener;
    const p = cam.position;
    const f = cam.getWorldDirection(this._f || (this._f = cam.position.clone()));
    const t = this.ctx.currentTime;
    if (L.positionX) {
      L.positionX.setTargetAtTime(p.x, t, 0.01); L.positionY.setTargetAtTime(p.y, t, 0.01); L.positionZ.setTargetAtTime(p.z, t, 0.01);
      L.forwardX.setTargetAtTime(f.x, t, 0.01); L.forwardY.setTargetAtTime(f.y, t, 0.01); L.forwardZ.setTargetAtTime(f.z, t, 0.01);
      L.upX.value = 0; L.upY.value = 1; L.upZ.value = 0;
    } else {
      L.setPosition(p.x, p.y, p.z);
      L.setOrientation(f.x, f.y, f.z, 0, 1, 0);
    }
    this.listenerPos = p;
  }

  // output node: spatial if pos given (with distance muffling), else direct
  out(pos, wet = 0.5) {
    const ctx = this.ctx;
    const g = ctx.createGain();
    let head = g;
    if (pos) {
      const pan = ctx.createPanner();
      pan.panningModel = 'HRTF';
      pan.distanceModel = 'inverse';
      pan.refDistance = 4;
      pan.rolloffFactor = 0.9;
      pan.maxDistance = 400;
      if (pan.positionX) { pan.positionX.value = pos.x; pan.positionY.value = pos.y; pan.positionZ.value = pos.z; } else pan.setPosition(pos.x, pos.y, pos.z);
      const lp = ctx.createBiquadFilter();
      lp.type = 'lowpass';
      const dist = this.listenerPos ? this.listenerPos.distanceTo(pos) : 10;
      lp.frequency.value = Math.max(700, 16000 * Math.exp(-dist / 35));
      g.connect(lp).connect(pan).connect(this.master);
      const send = ctx.createGain();
      send.gain.value = wet * Math.min(1.5, 0.6 + dist / 40);
      lp.connect(send).connect(this.reverb);
    } else {
      g.connect(this.master);
      const send = ctx.createGain();
      send.gain.value = wet;
      g.connect(send).connect(this.reverb);
    }
    return head;
  }

  noiseBurst(dest, t, dur, type, freq, q, gain, attack = 0.001) {
    const ctx = this.ctx;
    const src = ctx.createBufferSource();
    src.buffer = this.noise;
    src.playbackRate.value = 0.8 + Math.random() * 0.4;
    const f = ctx.createBiquadFilter();
    f.type = type; f.frequency.value = freq; f.Q.value = q;
    const g = ctx.createGain();
    g.gain.setValueAtTime(0.0001, t);
    g.gain.exponentialRampToValueAtTime(gain, t + attack);
    g.gain.exponentialRampToValueAtTime(0.0001, t + dur);
    src.connect(f).connect(g).connect(dest);
    src.start(t, Math.random() * 1.5);
    src.stop(t + dur + 0.05);
  }

  tone(dest, t, dur, f0, f1, gain, type = 'sine') {
    const ctx = this.ctx;
    const o = ctx.createOscillator();
    o.type = type;
    o.frequency.setValueAtTime(f0, t);
    o.frequency.exponentialRampToValueAtTime(Math.max(20, f1), t + dur);
    const g = ctx.createGain();
    g.gain.setValueAtTime(0.0001, t);
    g.gain.exponentialRampToValueAtTime(gain, t + 0.004);
    g.gain.exponentialRampToValueAtTime(0.0001, t + dur);
    o.connect(g).connect(dest);
    o.start(t);
    o.stop(t + dur + 0.05);
  }

  shot(kind, pos = null, gainMul = 1) {
    if (!this.ready) return;
    const p = SHOT[kind] || SHOT.rifle;
    const t = this.ctx.currentTime;
    const out = this.out(pos, p.tail);
    const g = p.gain * gainMul * (0.9 + Math.random() * 0.2);
    this.noiseBurst(out, t, p.dur, 'lowpass', p.cut, p.q, g);
    this.noiseBurst(out, t, p.dur * 0.35, 'highpass', 5000, 0.5, g * 0.55);
    this.tone(out, t, p.dur * 1.4, p.thump * 1.8, p.thump * 0.5, g * 0.9);
    this.noiseBurst(out, t + 0.01, p.dur * 3.5, 'lowpass', 900, 0.5, g * 0.22, 0.01); // body/boom
  }

  click(gain = 0.25, freq = 2400) {
    if (!this.ready) return;
    const t = this.ctx.currentTime;
    this.noiseBurst(this.out(null, 0.05), t, 0.035, 'bandpass', freq, 3, gain);
  }

  reloadSeq(total, empty) {
    if (!this.ready) return;
    const t = this.ctx.currentTime;
    const o = this.out(null, 0.05);
    this.noiseBurst(o, t + total * 0.18, 0.05, 'bandpass', 1800, 4, 0.3); // mag out
    this.noiseBurst(o, t + total * 0.62, 0.06, 'bandpass', 1300, 4, 0.38); // mag in
    this.noiseBurst(o, t + total * 0.66, 0.03, 'bandpass', 3200, 5, 0.25);
    if (empty) {
      this.noiseBurst(o, t + total * 0.84, 0.05, 'bandpass', 2200, 3, 0.35); // bolt back
      this.noiseBurst(o, t + total * 0.9, 0.05, 'bandpass', 2800, 3, 0.4); // bolt forward
    }
  }

  bolt() {
    if (!this.ready) return;
    const t = this.ctx.currentTime;
    const o = this.out(null, 0.05);
    this.noiseBurst(o, t + 0.25, 0.06, 'bandpass', 2000, 3, 0.35);
    this.noiseBurst(o, t + 0.5, 0.06, 'bandpass', 2700, 3, 0.4);
  }

  footstep(pos, gain = 0.18) {
    if (!this.ready) return;
    const t = this.ctx.currentTime;
    const o = this.out(pos, 0.08);
    this.noiseBurst(o, t, 0.09, 'lowpass', 600 + Math.random() * 300, 1, gain);
    this.noiseBurst(o, t + 0.01, 0.04, 'bandpass', 2500, 1.5, gain * 0.25);
  }

  impact(pos, metal = false) {
    if (!this.ready) return;
    const t = this.ctx.currentTime;
    const o = this.out(pos, 0.2);
    if (metal) this.tone(o, t, 0.12, 2400 + Math.random() * 1200, 1800, 0.12, 'triangle');
    this.noiseBurst(o, t, 0.06, 'bandpass', metal ? 3500 : 1400, 1.2, 0.3);
  }

  whiz(pos) {
    if (!this.ready) return;
    const t = this.ctx.currentTime;
    const o = this.out(pos, 0.1);
    this.noiseBurst(o, t, 0.12, 'bandpass', 3800 + Math.random() * 1500, 2.5, 0.5, 0.02);
  }

  hitmarker(head) {
    if (!this.ready) return;
    const t = this.ctx.currentTime;
    const o = this.out(null, 0);
    this.tone(o, t, 0.05, head ? 2600 : 1700, head ? 2400 : 1500, 0.12, 'square');
    if (head) this.tone(o, t + 0.03, 0.18, 3800, 3600, 0.06, 'sine');
  }

  kill() {
    if (!this.ready) return;
    const t = this.ctx.currentTime;
    const o = this.out(null, 0);
    this.tone(o, t, 0.09, 900, 880, 0.1, 'triangle');
    this.tone(o, t + 0.07, 0.14, 1350, 1320, 0.09, 'triangle');
  }

  hurt() {
    if (!this.ready) return;
    const t = this.ctx.currentTime;
    const o = this.out(null, 0.1);
    this.tone(o, t, 0.25, 120, 50, 0.5);
    this.noiseBurst(o, t, 0.12, 'lowpass', 700, 1, 0.4);
  }

  heartbeat() {
    if (!this.ready) return;
    const t = this.ctx.currentTime;
    const o = this.out(null, 0);
    this.tone(o, t, 0.12, 70, 45, 0.35);
    this.tone(o, t + 0.2, 0.12, 65, 40, 0.25);
  }

  pickup() {
    if (!this.ready) return;
    const t = this.ctx.currentTime;
    const o = this.out(null, 0.05);
    this.noiseBurst(o, t, 0.05, 'bandpass', 1600, 3, 0.3);
    this.noiseBurst(o, t + 0.08, 0.06, 'bandpass', 2300, 3, 0.3);
  }

  /** Short UI/game sounds used by rules: coin, win, lose, alarm, jump, click. */
  sfx(kind) {
    if (!this.ready) return;
    const t = this.ctx.currentTime;
    const o = this.out(null, 0.08);
    const seq = (notes, step, type = 'triangle', gain = 0.12, dur = 0.16) =>
      notes.forEach((f, i) => this.tone(o, t + i * step, dur, f, f * 0.995, gain, type));
    switch (kind) {
      case 'coin': seq([988, 1319], 0.07, 'square', 0.07, 0.12); break;
      case 'win': seq([523, 659, 784, 1047], 0.12, 'triangle', 0.14, 0.3); break;
      case 'lose': seq([392, 330, 262], 0.18, 'sawtooth', 0.07, 0.35); break;
      case 'alarm': for (let i = 0; i < 4; i++) this.tone(o, t + i * 0.25, 0.2, 880, 660, 0.08, 'square'); break;
      case 'jump': this.tone(o, t, 0.2, 300, 900, 0.1, 'sine'); break;
      default: this.click(0.25, 2600);
    }
  }

  startAmbience() {
    const ctx = this.ctx;
    const src = ctx.createBufferSource();
    src.buffer = this.noise;
    src.loop = true;
    const lp = ctx.createBiquadFilter();
    lp.type = 'lowpass'; lp.frequency.value = 380; lp.Q.value = 0.4;
    const g = ctx.createGain();
    g.gain.value = 0.05;
    const lfo = ctx.createOscillator();
    lfo.frequency.value = 0.07;
    const lfoGain = ctx.createGain();
    lfoGain.gain.value = 0.035;
    lfo.connect(lfoGain).connect(g.gain);
    src.connect(lp).connect(g).connect(this.master);
    src.start(); lfo.start();
    // low harbour hum
    const hum = ctx.createOscillator();
    hum.type = 'sawtooth'; hum.frequency.value = 48;
    const hlp = ctx.createBiquadFilter();
    hlp.type = 'lowpass'; hlp.frequency.value = 120;
    const hg = ctx.createGain(); hg.gain.value = 0.012;
    hum.connect(hlp).connect(hg).connect(this.master);
    hum.start();
  }
}
