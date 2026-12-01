// Keyboard + mouse (pointer lock) and touch controls (virtual stick + buttons).

export class Input {
  constructor(canvas, touchRoot) {
    this.canvas = canvas;
    this.keys = new Set();
    this.lookDX = 0;
    this.lookDY = 0;
    this.fire = false;
    this.aim = false;
    this.aimToggle = false;
    this.pressed = new Set(); // one-shot actions consumed by the game
    this.wheel = 0;
    this.moveX = 0; // touch stick -1..1
    this.moveY = 0;
    this.touchSprint = false;
    this.touchCrouch = false;
    this.locked = false;
    this.isTouch = matchMedia('(pointer: coarse)').matches || 'ontouchstart' in window;
    this.enabled = false;

    addEventListener('keydown', (e) => {
      if (!this.enabled) return;
      if (['Space', 'Tab', 'ControlLeft', 'KeyW', 'KeyS', 'KeyA', 'KeyD'].includes(e.code)) e.preventDefault();
      if (!this.keys.has(e.code)) this.pressed.add(e.code);
      this.keys.add(e.code);
    });
    addEventListener('keyup', (e) => this.keys.delete(e.code));
    addEventListener('blur', () => { this.keys.clear(); this.fire = false; this.aim = false; });
    document.addEventListener('pointerlockchange', () => {
      this.locked = document.pointerLockElement === canvas;
      if (!this.locked) { this.fire = false; this.aim = false; this.keys.clear(); }
      this.onLockChange?.(this.locked);
    });
    addEventListener('mousemove', (e) => {
      if (!this.locked) return;
      this.lookDX += e.movementX;
      this.lookDY += e.movementY;
    });
    canvas.addEventListener('mousedown', (e) => {
      if (!this.locked) return;
      if (e.button === 0) { this.fire = true; this.pressed.add('Fire'); }
      if (e.button === 2) this.aim = true;
    });
    addEventListener('mouseup', (e) => {
      if (e.button === 0) this.fire = false;
      if (e.button === 2) this.aim = false;
    });
    canvas.addEventListener('contextmenu', (e) => e.preventDefault());
    addEventListener('wheel', (e) => { if (this.locked) this.wheel += Math.sign(e.deltaY); }, { passive: true });

    if (this.isTouch) this.setupTouch(touchRoot);
  }

  lock() {
    if (this.isTouch) return;
    try {
      const p = this.canvas.requestPointerLock({ unadjustedMovement: true });
      if (p && p.catch) p.catch(() => { try { this.canvas.requestPointerLock(); } catch { /* ignore */ } });
    } catch {
      this.canvas.requestPointerLock();
    }
  }

  unlock() { if (document.pointerLockElement) document.exitPointerLock(); }

  down(code) { return this.keys.has(code); }

  take(code) {
    const had = this.pressed.has(code);
    this.pressed.delete(code);
    return had;
  }

  consumeLook() {
    const d = [this.lookDX, this.lookDY];
    this.lookDX = this.lookDY = 0;
    return d;
  }

  endFrame() { this.pressed.clear(); this.wheel = 0; }

  setupTouch(root) {
    root.hidden = false;
    document.body.classList.add('touchui');
    const stick = root.querySelector('[data-stick]');
    const knob = root.querySelector('[data-knob]');
    let stickId = null, sx = 0, sy = 0;
    const lookIds = new Map();
    const R = 56;

    const btn = (name, onDown, onUp) => {
      const el = root.querySelector(`[data-btn="${name}"]`);
      if (!el) return;
      el.addEventListener('touchstart', (e) => {
        e.preventDefault();
        e.stopPropagation();
        el.classList.add('on');
        onDown?.();
        // fire button also works as a look pad while held
        if (name === 'fire') for (const t of e.changedTouches) lookIds.set(t.identifier, [t.clientX, t.clientY]);
      }, { passive: false });
      const up = (e) => {
        e.preventDefault();
        el.classList.remove('on');
        onUp?.();
        for (const t of e.changedTouches) lookIds.delete(t.identifier);
      };
      el.addEventListener('touchend', up, { passive: false });
      el.addEventListener('touchcancel', up, { passive: false });
    };
    btn('fire', () => { this.fire = true; this.pressed.add('Fire'); }, () => { this.fire = false; });
    btn('aim', () => { this.aimToggle = !this.aimToggle; this.aim = this.aimToggle; });
    btn('reload', () => this.pressed.add('KeyR'));
    btn('jump', () => this.pressed.add('Space'));
    btn('crouch', () => { this.touchCrouch = !this.touchCrouch; });
    btn('switch', () => this.pressed.add('SwitchNext'));
    btn('use', () => this.pressed.add('KeyE'));
    btn('pause', () => this.onPause?.());
    btn('zoomin', () => this.pressed.add('ZoomIn'));
    btn('zoomout', () => this.pressed.add('ZoomOut'));
    btn('emote', () => this.pressed.add('EmoteMenu'));

    root.addEventListener('touchstart', (e) => {
      if (!this.enabled) return;
      for (const t of e.changedTouches) {
        if (t.clientX < innerWidth * 0.42 && stickId === null) {
          stickId = t.identifier; sx = t.clientX; sy = t.clientY;
          stick.style.left = `${sx - 70}px`; stick.style.top = `${sy - 70}px`; stick.classList.add('on');
        } else {
          lookIds.set(t.identifier, [t.clientX, t.clientY]);
        }
      }
      e.preventDefault();
    }, { passive: false });
    root.addEventListener('touchmove', (e) => {
      for (const t of e.changedTouches) {
        if (t.identifier === stickId) {
          let dx = t.clientX - sx, dy = t.clientY - sy;
          const l = Math.hypot(dx, dy);
          if (l > R) { dx = (dx / l) * R; dy = (dy / l) * R; }
          knob.style.transform = `translate(${dx}px, ${dy}px)`;
          this.moveX = dx / R; this.moveY = -dy / R;
          this.touchSprint = l > R * 1.25 && dy < 0;
        } else if (lookIds.has(t.identifier)) {
          const [px, py] = lookIds.get(t.identifier);
          this.lookDX += (t.clientX - px) * 2.2;
          this.lookDY += (t.clientY - py) * 2.2;
          lookIds.set(t.identifier, [t.clientX, t.clientY]);
        }
      }
      e.preventDefault();
    }, { passive: false });
    const end = (e) => {
      for (const t of e.changedTouches) {
        if (t.identifier === stickId) {
          stickId = null; this.moveX = this.moveY = 0; this.touchSprint = false;
          knob.style.transform = ''; stick.classList.remove('on');
        }
        lookIds.delete(t.identifier);
      }
    };
    root.addEventListener('touchend', end);
    root.addEventListener('touchcancel', end);
  }
}
