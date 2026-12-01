// BLOXA Studio 3D viewport: camera, picking, placing, moving (arrows / drag), resizing, rotating.
import * as THREE from '../../play/vendor/three.module.min.js';
import { createMaterialFactory } from '../../play/js/textures.js';
import { GeoAccumulator } from '../../play/js/world.js';
import { expandScene, sizeOf, signTexture } from '../../play/js/logic.js';
import { SKIES } from './catalog.js';
import { isPointType } from './doc.js';

const AXES = [new THREE.Vector3(1, 0, 0), new THREE.Vector3(0, 1, 0), new THREE.Vector3(0, 0, 1)];
const AXIS_COLORS = [0xff4d5e, 0x3ddc84, 0x4da3ff];
const BOX_TYPES = new Set(['block', 'hazard', 'door', 'mover', 'trampoline', 'stairs', 'checkpoint', 'finish', 'sign', 'spawn']);
const DEFAULT_MAT = { hazard: 'lava', door: 'wood', mover: 'metal', trampoline: 'paint', block: 'concrete', stairs: 'concrete' };

export class Editor {
  constructor(canvas, doc, cb) {
    this.canvas = canvas;
    this.doc = doc;
    this.cb = cb; // { onSelect(id), onToast(msg), onPlaced(obj, rule) }
    this.snap = 0.5;
    this.mode = 'move'; // move | size
    this.placing = null;
    this.selected = null;
    this.meshes = new Map();

    this.renderer = new THREE.WebGLRenderer({ canvas, antialias: true });
    this.renderer.setPixelRatio(Math.min(devicePixelRatio || 1, 2));
    this.renderer.outputColorSpace = THREE.SRGBColorSpace;
    this.renderer.toneMapping = THREE.ACESFilmicToneMapping;
    this.renderer.shadowMap.enabled = true;
    this.renderer.shadowMap.type = THREE.PCFSoftShadowMap;
    this.scene = new THREE.Scene();
    this.camera = new THREE.PerspectiveCamera(60, 1, 0.1, 2000);
    this.material = createMaterialFactory({ textureSize: 256, anisotropy: 4 });

    this.hemi = new THREE.HemisphereLight(0xffffff, 0x444444, 1);
    this.sun = new THREE.DirectionalLight(0xffffff, 2.5);
    this.sun.castShadow = true;
    this.sun.shadow.mapSize.set(2048, 2048);
    Object.assign(this.sun.shadow.camera, { left: -60, right: 60, top: 60, bottom: -60, near: 1, far: 400 });
    this.sun.shadow.bias = -0.0005;
    this.sun.shadow.normalBias = 0.04;
    this.scene.add(this.hemi, this.sun, this.sun.target);

    const grid = new THREE.GridHelper(240, 240, 0x6c7385, 0x3a4050);
    grid.material.transparent = true;
    grid.material.opacity = 0.35;
    grid.position.y = 0.002;
    this.scene.add(grid);
    this.ground = new THREE.Mesh(new THREE.PlaneGeometry(4000, 4000), new THREE.MeshBasicMaterial({ visible: false }));
    this.ground.rotation.x = -Math.PI / 2;
    this.scene.add(this.ground);

    this.root = new THREE.Group();
    this.scene.add(this.root);
    this.selBox = new THREE.LineSegments(new THREE.EdgesGeometry(new THREE.BoxGeometry(1, 1, 1)),
      new THREE.LineBasicMaterial({ color: 0x22d3ee, depthTest: false, transparent: true }));
    this.selBox.renderOrder = 998;
    this.selBox.visible = false;
    this.scene.add(this.selBox);
    this.buildGizmo();

    // orbit camera
    this.target = new THREE.Vector3(0, 0, 4);
    this.dist = 34;
    this.yaw = Math.PI * 0.2;
    this.pitch = 0.75;
    this.ray = new THREE.Raycaster();
    this.pointers = new Map();
    this.keys = new Set();
    this.bindInput();
    this.applySky();
    this.sync();
    doc.on((kind) => { if (kind === 'world') this.applySky(); this.sync(); });
    new ResizeObserver(() => this.resize()).observe(canvas.parentElement);
    this.resize();
    this.last = performance.now();
    const loop = (t) => { requestAnimationFrame(loop); this.frame(Math.min(0.05, Math.max(0, (t - this.last) / 1000))); this.last = Math.max(this.last, t); };
    requestAnimationFrame(loop);
  }

  // ---- world look -------------------------------------------------------------------
  applySky() {
    const p = this.doc.p;
    const env = p.customEnv || (SKIES[p.sky] || SKIES.siang).env;
    const horizon = new THREE.Color(env.sky?.horizon || '#bfe0ff');
    const zenith = new THREE.Color(env.sky?.zenith || '#3a6fd1');
    void zenith;
    this.scene.background = horizon.clone();
    this.scene.fog = new THREE.Fog(horizon, 70, 260);
    this.hemi.color.set(env.ambient?.sky || '#ffffff');
    this.hemi.groundColor.set(env.ambient?.ground || '#444444');
    this.hemi.intensity = (env.ambient?.intensity ?? 1) * 1.1;
    this.sun.color.set(env.sun?.color || '#ffffff');
    this.sun.intensity = Math.max(1.2, env.sun?.intensity ?? 2.5);
    this.sunDir = new THREE.Vector3(...(env.sun?.direction || [0.4, 0.8, 0.3])).normalize();
  }

  resize() {
    const r = this.canvas.parentElement.getBoundingClientRect();
    this.renderer.setSize(r.width, r.height, false);
    this.camera.aspect = r.width / Math.max(1, r.height);
    this.camera.updateProjectionMatrix();
  }

  // ---- meshes --------------------------------------------------------------------------
  box(size, material, color, opacity = 1) {
    const acc = new GeoAccumulator();
    const mat = this.material(material || 'concrete');
    acc.addBox({ pos: [0, 0, 0], size, color, material }, mat.userData.texScale);
    let m = mat;
    if (opacity < 1) { m = mat.clone(); m.transparent = true; m.opacity = opacity; m.depthWrite = false; }
    const mesh = new THREE.Mesh(acc.geometry(), m);
    mesh.castShadow = opacity >= 1;
    mesh.receiveShadow = true;
    return mesh;
  }

  solid(color, emissive = 0) {
    return new THREE.MeshStandardMaterial({ color, roughness: 0.6, emissive: emissive ? color : 0x000000, emissiveIntensity: emissive });
  }

  build(o) {
    const g = new THREE.Group();
    const size = sizeOf(o);
    switch (o.type) {
      case 'block': case 'hazard': case 'door': case 'mover': case 'trampoline': {
        g.add(this.box(size, o.material || DEFAULT_MAT[o.type], o.color, o.type === 'door' && o.open ? 0.35 : o.solid === false ? 0.6 : 1));
        if (o.type === 'mover' && o.move) {
          const ghost = this.box(size, 'paint', '#7b61ff', 0.22);
          ghost.position.set(...o.move);
          ghost.userData.noPick = true;
          g.add(ghost);
          const line = new THREE.Line(new THREE.BufferGeometry().setFromPoints([new THREE.Vector3(), new THREE.Vector3(...o.move)]),
            new THREE.LineDashedMaterial({ color: 0x7b61ff, dashSize: 0.4, gapSize: 0.25 }));
          line.computeLineDistances();
          g.add(line);
        }
        break;
      }
      case 'stairs': {
        const s = expandScene({ objects: [{ ...o, pos: [0, 0, 0] }], rules: [] });
        for (const b of s.blocks) { const m = this.box(b.size, b.material, b.color); m.position.set(...b.pos); g.add(m); }
        break;
      }
      case 'spawn': {
        const body = new THREE.Mesh(new THREE.BoxGeometry(0.7, 1, 0.7), this.solid(0x22d3ee, 0.4));
        body.material.transparent = true; body.material.opacity = 0.75;
        g.add(body);
        const arrow = new THREE.Mesh(new THREE.ConeGeometry(0.25, 0.6, 12), this.solid(0x22d3ee, 0.6));
        arrow.rotation.x = -Math.PI / 2;
        arrow.position.set(0, 0, -0.75);
        const pivot = new THREE.Group(); pivot.add(arrow);
        pivot.rotation.y = -((o.yaw || 0) * Math.PI) / 180;
        g.add(pivot);
        break;
      }
      case 'checkpoint': g.add(new THREE.Mesh(new THREE.BoxGeometry(...size), this.solid(o.color || 0x22d3ee, 0.5))); break;
      case 'finish': {
        g.add(this.box(size, 'paint', o.color || '#f3f4f7'));
        for (const sx of [-1, 1]) {
          const post = new THREE.Mesh(new THREE.BoxGeometry(0.15, 3, 0.15), this.solid(0x2b2e33));
          post.position.set((sx * size[0]) / 2, 1.5, 0);
          g.add(post);
        }
        const banner = new THREE.Mesh(new THREE.PlaneGeometry(size[0], 0.6), new THREE.MeshBasicMaterial({ map: signTexture('FINISH'), side: THREE.DoubleSide }));
        banner.position.y = 2.7;
        g.add(banner);
        break;
      }
      case 'coin': {
        const c = new THREE.Mesh(new THREE.CylinderGeometry(0.32, 0.32, 0.07, 24), new THREE.MeshStandardMaterial({ color: 0xffcf3f, metalness: 0.35, roughness: 0.3, emissive: 0x7a5200, emissiveIntensity: 0.7 }));
        c.rotation.x = Math.PI / 2;
        g.add(c);
        break;
      }
      case 'sign': {
        const plane = new THREE.Mesh(new THREE.PlaneGeometry(size[0], size[1]), new THREE.MeshBasicMaterial({ map: signTexture(o.text || ''), side: THREE.DoubleSide }));
        plane.rotation.y = -((o.yaw || 0) * Math.PI) / 180;
        g.add(plane);
        break;
      }
      case 'enemy': {
        const red = this.solid(0xc0392b, 0.15), dark = this.solid(0x2b2e33);
        const legs = new THREE.Mesh(new THREE.BoxGeometry(0.42, 0.9, 0.24), dark); legs.position.y = 0.45;
        const torso = new THREE.Mesh(new THREE.BoxGeometry(0.5, 0.6, 0.3), red); torso.position.y = 1.2;
        const head = new THREE.Mesh(new THREE.BoxGeometry(0.26, 0.28, 0.26), dark); head.position.y = 1.65;
        const gun = new THREE.Mesh(new THREE.BoxGeometry(0.07, 0.08, 0.6), dark); gun.position.set(0.15, 1.3, -0.35);
        const body = new THREE.Group(); body.add(legs, torso, head, gun);
        body.rotation.y = -((o.yaw || 0) * Math.PI) / 180;
        g.add(body);
        break;
      }
      case 'weapon': { const m = new THREE.Mesh(new THREE.BoxGeometry(0.1, 0.12, 1.0), this.solid(0x8c7b5c)); m.position.y = 0.08; g.add(m); break; }
      case 'health': {
        const m = new THREE.Mesh(new THREE.BoxGeometry(0.45, 0.28, 0.32), this.solid(0xeeeeee)); m.position.y = 0.14; g.add(m);
        const c = new THREE.Mesh(new THREE.BoxGeometry(0.2, 0.02, 0.06), this.solid(0xcc2222)); c.position.y = 0.29; g.add(c);
        const c2 = c.clone(); c2.rotation.y = Math.PI / 2; g.add(c2);
        break;
      }
      case 'ammo': { const m = new THREE.Mesh(new THREE.BoxGeometry(0.5, 0.28, 0.3), this.solid(0x4a5534)); m.position.y = 0.14; g.add(m); break; }
      case 'light': {
        const m = new THREE.Mesh(new THREE.SphereGeometry(0.25, 16, 10), new THREE.MeshBasicMaterial({ color: o.color || '#ffe6b0' }));
        g.add(m);
        break;
      }
      default:
    }
    g.position.set(...o.pos);
    g.userData.id = o.id;
    g.traverse((c) => { c.userData.owner = o.id; if (c.isMesh && c.castShadow === false && !c.material.transparent) c.castShadow = true; });
    return g;
  }

  sync() {
    const seen = new Set();
    for (const o of this.doc.objects) {
      seen.add(o.id);
      const key = JSON.stringify(o);
      const cur = this.meshes.get(o.id);
      if (cur && cur.key === key) continue;
      if (cur) this.root.remove(cur.obj);
      const obj = this.build(o);
      this.root.add(obj);
      this.meshes.set(o.id, { key, obj });
    }
    for (const [id, m] of this.meshes) if (!seen.has(id)) { this.root.remove(m.obj); this.meshes.delete(id); }
    if (this.selected && !this.doc.get(this.selected)) this.select(null);
    this.updateSelection();
  }

  // ---- selection + gizmo ----------------------------------------------------------------
  /** Selects an object (its whole group). additive = add/remove it to the current multi-selection. */
  select(id, additive = false) {
    this.multi = this.multi || new Set();
    if (!id) { this.multi.clear(); this.selected = null; }
    else {
      const o = this.doc.get(id);
      const members = o && o.group ? this.doc.objects.filter((x) => x.group === o.group).map((x) => x.id) : [id];
      if (additive) {
        const all = members.every((m) => this.multi.has(m));
        for (const m of members) { if (all) this.multi.delete(m); else this.multi.add(m); }
      } else this.multi = new Set(members);
      this.selected = this.multi.size ? (this.multi.has(id) ? id : [...this.multi][0]) : null;
    }
    this.updateSelection();
    this.cb.onSelect(this.selected);
  }

  selectMany(ids) {
    this.multi = new Set(ids.filter((id) => this.doc.get(id)));
    this.selected = this.multi.size ? [...this.multi][0] : null;
    this.updateSelection();
    this.cb.onSelect(this.selected);
  }

  selectedIds() {
    this.multi = this.multi || new Set();
    const ids = [...this.multi].filter((id) => this.doc.get(id));
    return ids.length ? ids : this.selected && this.doc.get(this.selected) ? [this.selected] : [];
  }

  /** Union bounds of several objects. */
  boundsOf(ids) {
    const box = new THREE.Box3();
    for (const id of ids) {
      const o = this.doc.get(id);
      if (!o) continue;
      const { center, size } = this.bounds(o);
      box.expandByPoint(center.clone().addScaledVector(size, 0.5));
      box.expandByPoint(center.clone().addScaledVector(size, -0.5));
    }
    return { center: box.getCenter(new THREE.Vector3()), size: box.getSize(new THREE.Vector3()) };
  }

  bounds(o) {
    const s = sizeOf(o);
    const c = new THREE.Vector3(...o.pos);
    if (isPointType(o.type)) {
      const h = o.type === 'enemy' ? 1.8 : 0.35;
      return { center: c.clone().setY(c.y + h / 2), size: new THREE.Vector3(o.type === 'enemy' ? 0.7 : 0.6, h, o.type === 'enemy' ? 0.7 : 1.0) };
    }
    if (o.type === 'light') return { center: c, size: new THREE.Vector3(0.6, 0.6, 0.6) };
    if (o.type === 'coin') return { center: c, size: new THREE.Vector3(0.8, 0.8, 0.8) };
    return { center: c, size: new THREE.Vector3(...s) };
  }

  updateSelection() {
    const o = this.selected ? this.doc.get(this.selected) : null;
    this.selBox.visible = !!o;
    this.gizmo.visible = !!o && !this.placing;
    if (!o) return;
    const ids = this.selectedIds();
    const many = ids.length > 1;
    const { center, size } = many ? this.boundsOf(ids) : this.bounds(o);
    this.selBox.material.color.set(many ? 0xf5c542 : 0x22d3ee);
    this.selBox.position.copy(center);
    this.selBox.scale.set(size.x + 0.04, size.y + 0.04, size.z + 0.04);
    this.gizmo.position.copy(center);
    const resizable = !many && BOX_TYPES.has(o.type) && o.type !== 'spawn';
    for (const h of this.handles) h.visible = this.mode === 'size' && resizable;
    for (const a of this.arrows) a.visible = this.mode === 'move' || !resizable;
    // put size handles on the faces
    for (const h of this.handles) {
      const ax = h.userData.axis, sign = h.userData.sign;
      h.position.set(0, 0, 0);
      h.position.setComponent(ax, (sign * size.getComponent(ax)) / 2);
    }
  }

  buildGizmo() {
    this.gizmo = new THREE.Group();
    this.gizmo.renderOrder = 999;
    this.arrows = [];
    this.handles = [];
    const mk = (geo, color) => {
      const m = new THREE.Mesh(geo, new THREE.MeshBasicMaterial({ color, depthTest: false, transparent: true }));
      m.renderOrder = 999;
      return m;
    };
    AXES.forEach((axis, i) => {
      const arrow = new THREE.Group();
      // shafts start away from the centre so clicking the middle of an object drags the object itself
      const shaft = mk(new THREE.CylinderGeometry(0.035, 0.035, 0.9, 8), AXIS_COLORS[i]);
      shaft.position.y = 0.75;
      const tip = mk(new THREE.ConeGeometry(0.12, 0.32, 14), AXIS_COLORS[i]);
      tip.position.y = 1.35;
      const hit = mk(new THREE.CylinderGeometry(0.11, 0.11, 1.25, 8), AXIS_COLORS[i]);
      hit.material.opacity = 0; hit.position.y = 0.95;
      arrow.add(shaft, tip, hit);
      if (i === 0) arrow.rotation.z = -Math.PI / 2;
      if (i === 2) arrow.rotation.x = Math.PI / 2;
      arrow.traverse((c) => { c.userData.gizmo = { kind: 'move', axis: i }; });
      this.gizmoScaleGroup = this.gizmoScaleGroup || new THREE.Group();
      this.arrows.push(arrow);
      this.gizmo.add(arrow);
    });
    AXES.forEach((axis, i) => {
      for (const sign of [-1, 1]) {
        const h = mk(new THREE.BoxGeometry(0.26, 0.26, 0.26), AXIS_COLORS[i]);
        h.userData = { axis: i, sign, gizmo: { kind: 'size', axis: i, sign } };
        this.handles.push(h);
        this.gizmo.add(h);
      }
    });
    this.gizmo.visible = false;
    this.scene.add(this.gizmo);
  }

  // ---- input -------------------------------------------------------------------------------
  ndc(e) {
    const r = this.canvas.getBoundingClientRect();
    return new THREE.Vector2(((e.clientX - r.left) / r.width) * 2 - 1, -((e.clientY - r.top) / r.height) * 2 + 1);
  }

  pick(e) {
    this.ray.setFromCamera(this.ndc(e), this.camera);
    if (this.gizmo.visible) {
      const gh = this.ray.intersectObject(this.gizmo, true).find((h) => h.object.visible && h.object.parent.visible !== false && h.object.userData.gizmo);
      if (gh) return { gizmo: gh.object.userData.gizmo, point: gh.point };
    }
    const hits = this.ray.intersectObjects(this.root.children, true).filter((h) => !h.object.userData.noPick && h.object.visible);
    if (hits.length) {
      const h = hits[0];
      const n = h.face ? h.face.normal.clone().transformDirection(h.object.matrixWorld) : new THREE.Vector3(0, 1, 0);
      return { id: h.object.userData.owner, point: h.point, normal: n };
    }
    const gh = this.ray.intersectObject(this.ground);
    if (gh.length) return { ground: true, point: gh[0].point, normal: new THREE.Vector3(0, 1, 0) };
    return null;
  }

  snapV(v) { const s = this.altSnap ? 0.05 : this.snap; return Math.round(v / s) * s; }

  /** Where a new object of this catalog entry lands for a pick result. */
  placementFor(entry, hit) {
    const size = entry.props.size || [1, 1, 1];
    const point = isPointType(entry.type);
    const p = hit.point.clone();
    const n = hit.normal;
    let pos;
    if (Math.abs(n.y) > 0.7 && n.y > 0) {
      const y = p.y;
      pos = [this.snapV(p.x), point ? y : y + (entry.type === 'coin' || entry.type === 'light' ? 1 : size[1] / 2), this.snapV(p.z)];
      if (entry.type === 'checkpoint' || entry.type === 'finish') pos[1] = y + 0.06;
      if (entry.type === 'sign') pos[1] = y + 1.6;
    } else {
      const c = p.clone().addScaledVector(n, point ? 0.4 : Math.max(size[0], size[2]) / 2);
      pos = [this.snapV(c.x), point ? Math.max(0, this.snapV(c.y)) : this.snapV(c.y), this.snapV(c.z)];
    }
    return pos;
  }

  startPlacing(entry) {
    this.cancelPlacing();
    this.placing = entry;
    if (entry.prefab) {
      // ghost = all parts; its origin is the bottom centre, offset so placementFor's centre maps onto it
      this.ghost = new THREE.Group();
      const inner = new THREE.Group();
      for (const part of entry.prefab.parts) inner.add(this.build({ ...part, id: '__ghost' }));
      inner.position.y = -entry.prefab.size[1] / 2;
      this.ghost.add(inner);
    } else {
    const o = { id: '__ghost', type: entry.type, pos: [0, -100, 0], ...JSON.parse(JSON.stringify(entry.props)) };
    this.ghost = this.build(o);
    }
    this.ghost.traverse((c) => {
      c.userData.noPick = true;
      if (c.isMesh) { c.material = c.material.clone(); c.material.transparent = true; c.material.opacity = 0.55; c.material.depthWrite = false; c.castShadow = false; }
    });
    this.scene.add(this.ghost);
    this.gizmo.visible = false;
    this.canvas.style.cursor = 'copy';
  }

  cancelPlacing() {
    if (this.ghost) this.scene.remove(this.ghost);
    this.ghost = null;
    this.placing = null;
    this.canvas.style.cursor = '';
    this.updateSelection();
  }

  bindInput() {
    const c = this.canvas;
    c.addEventListener('contextmenu', (e) => e.preventDefault());
    c.addEventListener('pointerdown', (e) => this.onDown(e));
    c.addEventListener('pointermove', (e) => this.onMove(e));
    c.addEventListener('pointerup', (e) => this.onUp(e));
    c.addEventListener('pointercancel', (e) => this.onUp(e));
    c.addEventListener('wheel', (e) => { e.preventDefault(); this.dist = Math.max(3, Math.min(400, this.dist * Math.pow(1.0015, e.deltaY))); }, { passive: false });
    addEventListener('keydown', (e) => { if (!isTyping()) { this.keys.add(e.code); this.altSnap = e.altKey; } });
    addEventListener('keyup', (e) => { this.keys.delete(e.code); this.altSnap = e.altKey; });
    addEventListener('blur', () => this.keys.clear());
  }

  onDown(e) {
    this.canvas.setPointerCapture(e.pointerId);
    this.pointers.set(e.pointerId, { x: e.clientX, y: e.clientY, sx: e.clientX, sy: e.clientY, button: e.button });
    if (this.pointers.size === 2) { this.drag = { kind: 'pinch' }; return; }
    if (e.button === 2 || (e.button === 0 && e.altKey)) { this.drag = { kind: e.shiftKey ? 'pan' : 'orbit' }; return; }
    if (e.button === 1) { this.drag = { kind: 'pan' }; return; }
    if (this.placing) { this.drag = { kind: 'place' }; return; }
    const hit = this.pick(e);
    if (hit && hit.gizmo) { this.beginGizmo(hit, e); return; }
    if (hit && hit.id) {
      this.multi = this.multi || new Set();
      const additive = e.shiftKey || this.multiAdd;
      if (additive) { this.drag = { kind: 'orbit-or-click', additive: true }; return; } // toggles on release
      // touch: the first tap only selects (a one-finger drag on an unselected object turns the camera instead)
      if (e.pointerType === 'touch' && !this.multi.has(hit.id)) { this.drag = { kind: 'orbit-or-click' }; return; } // a tap selects on release
      if (!this.multi.has(hit.id)) this.select(hit.id);
      const o = this.doc.get(hit.id);
      // dragging the body moves it (and everything selected with it) on the horizontal plane;
      // the main floor is too big to drag by accident
      const big = this.selectedIds().length === 1 && sizeOf(o)[0] * sizeOf(o)[2] > 600;
      const ids = this.selectedIds();
      this.drag = big ? { kind: 'orbit-or-click' } : { kind: 'body', id: hit.id, start: [...o.pos], plane: new THREE.Plane(new THREE.Vector3(0, 1, 0), -hit.point.y), from: hit.point.clone(), moved: false,
        starts: new Map(ids.map((id) => [id, [...this.doc.get(id).pos]])) };
      return;
    }
    this.drag = { kind: 'orbit-or-click' };
  }

  beginGizmo(hit, e) {
    const o = this.doc.get(this.selected);
    const g = hit.gizmo;
    const axis = AXES[g.axis].clone();
    const camDir = new THREE.Vector3();
    this.camera.getWorldDirection(camDir);
    const n = axis.clone().cross(camDir).cross(axis).normalize();
    if (n.lengthSq() < 1e-6) n.copy(camDir);
    const plane = new THREE.Plane().setFromNormalAndCoplanarPoint(n, this.gizmo.position);
    this.ray.setFromCamera(this.ndc(e), this.camera);
    const from = new THREE.Vector3();
    this.ray.ray.intersectPlane(plane, from);
    const ids = this.selectedIds();
    this.drag = { kind: g.kind, axis: g.axis, sign: g.sign, plane, from, start: [...o.pos], startSize: [...sizeOf(o)], id: o.id, moved: false,
      starts: new Map(ids.map((id) => [id, [...this.doc.get(id).pos]])) };
  }

  onMove(e) {
    const p = this.pointers.get(e.pointerId);
    if (this.placing && this.ghost && !p) {
      const hit = this.pick(e);
      if (hit && !hit.gizmo) {
        const pos = this.placementFor(this.placing, hit);
        this.ghost.position.set(...pos);
        this.ghostPos = pos;
      }
    }
    if (!p) return;
    const dx = e.clientX - p.x, dy = e.clientY - p.y;
    p.x = e.clientX; p.y = e.clientY;
    const d = this.drag;
    if (!d) return;
    if (d.kind === 'pinch') {
      const pts = [...this.pointers.values()];
      if (pts.length < 2) return;
      const dist = Math.hypot(pts[0].x - pts[1].x, pts[0].y - pts[1].y);
      if (this.pinchDist) this.dist = Math.max(3, Math.min(400, this.dist * (this.pinchDist / dist)));
      this.pinchDist = dist;
      this.pan(dx / 2, dy / 2);
      return;
    }
    const far = Math.hypot(e.clientX - p.sx, e.clientY - p.sy) > 4;
    if (d.kind === 'orbit-or-click' && far) d.kind = 'orbit';
    if (d.kind === 'orbit') { this.yaw -= dx * 0.006; this.pitch = Math.max(0.05, Math.min(1.5, this.pitch + dy * 0.005)); return; }
    if (d.kind === 'pan') { this.pan(dx, dy); return; }
    if (d.kind === 'place' && this.ghost) {
      const hit = this.pick(e);
      if (hit && !hit.gizmo) { this.ghostPos = this.placementFor(this.placing, hit); this.ghost.position.set(...this.ghostPos); }
      return;
    }
    if (d.kind === 'body' && far) {
      this.ray.setFromCamera(this.ndc(e), this.camera);
      const pt = new THREE.Vector3();
      if (!this.ray.ray.intersectPlane(d.plane, pt)) return;
      const nx = this.snapV(d.start[0] + pt.x - d.from.x), nz = this.snapV(d.start[2] + pt.z - d.from.z);
      const ddx = nx - d.start[0], ddz = nz - d.start[2];
      if (!d.moved) { this.doc.snapshot(); d.moved = true; }
      const patches = {};
      for (const [id, st] of d.starts) patches[id] = { pos: [+(st[0] + ddx).toFixed(3), st[1], +(st[2] + ddz).toFixed(3)] };
      this.doc.updateMany(patches, false);
      return;
    }
    if (d.kind === 'move' || d.kind === 'size') {
      this.ray.setFromCamera(this.ndc(e), this.camera);
      const pt = new THREE.Vector3();
      if (!this.ray.ray.intersectPlane(d.plane, pt)) return;
      const delta = pt.sub(d.from).dot(AXES[d.axis]);
      if (!d.moved) { this.doc.snapshot(); d.moved = true; }
      if (d.kind === 'move') {
        const moved = this.snapV(d.start[d.axis] + delta) - d.start[d.axis];
        const patches = {};
        for (const [id, st] of d.starts) { const pos = [...st]; pos[d.axis] = +(st[d.axis] + moved).toFixed(3); patches[id] = { pos }; }
        this.doc.updateMany(patches, false);
      } else {
        const size = [...d.startSize];
        const grow = this.snapV(delta * d.sign);
        size[d.axis] = Math.max(0.25, Math.min(400, d.startSize[d.axis] + grow));
        const pos = [...d.start];
        pos[d.axis] = d.start[d.axis] + (d.sign * (size[d.axis] - d.startSize[d.axis])) / 2;
        this.doc.update(d.id, { size, pos }, false);
      }
    }
  }

  onUp(e) {
    const p = this.pointers.get(e.pointerId);
    this.pointers.delete(e.pointerId);
    this.pinchDist = null;
    const d = this.drag;
    if (this.pointers.size > 0) return;
    this.drag = null;
    if (!d || !p) return;
    if (d.kind === 'orbit-or-click') {
      const hit = this.pick(e);
      if (d.additive && hit && hit.id) this.select(hit.id, true);
      else this.select(hit && hit.id ? hit.id : null);
    }
    if (d.kind === 'place' && this.placing) {
      const hit = this.pick(e);
      if (hit && !hit.gizmo) {
        const entry = this.placing;
        const pos = this.placementFor(entry, hit);
        if (entry.prefab) {
          // custom object: bottom centre on the surface
          const base = [pos[0], +(pos[1] - entry.prefab.size[1] / 2).toFixed(3), pos[2]];
          const ids = this.doc.placePrefab(entry.prefab, base);
          this.cb.onPlaced(null, null, entry);
          if (!e.shiftKey) { this.cancelPlacing(); this.selectMany(ids); }
          if (d.moved) this.doc.changed('change');
          return;
        }
        const { object, rule } = this.doc.add(entry, pos);
        this.cb.onPlaced(object, rule);
        if (!e.shiftKey) { this.cancelPlacing(); this.select(object.id); }
      }
    }
    if (d.moved) this.doc.changed('change');
  }

  pan(dx, dy) {
    const k = this.dist * 0.0016;
    const right = new THREE.Vector3(Math.cos(this.yaw), 0, -Math.sin(this.yaw));
    const fwd = new THREE.Vector3(-Math.sin(this.yaw), 0, -Math.cos(this.yaw));
    this.target.addScaledVector(right, -dx * k).addScaledVector(fwd, dy * k);
  }

  focus(id) {
    const o = this.doc.get(id || this.selected);
    if (!o) return;
    const { center, size } = this.bounds(o);
    this.target.copy(center);
    this.dist = Math.max(6, Math.min(120, size.length() * 2.2));
  }

  frame(dt) {
    // keyboard fly (WASD / QE) when not typing
    const sp = this.dist * 0.9 * dt;
    const fwd = new THREE.Vector3(-Math.sin(this.yaw), 0, -Math.cos(this.yaw));
    const right = new THREE.Vector3(Math.cos(this.yaw), 0, -Math.sin(this.yaw));
    if (!this.keys.has('ControlLeft') && !this.keys.has('ControlRight')) {
      if (this.keys.has('KeyW')) this.target.addScaledVector(fwd, sp);
      if (this.keys.has('KeyS')) this.target.addScaledVector(fwd, -sp);
      if (this.keys.has('KeyD')) this.target.addScaledVector(right, sp);
      if (this.keys.has('KeyA')) this.target.addScaledVector(right, -sp);
      if (this.keys.has('KeyE')) this.target.y += sp;
      if (this.keys.has('KeyQ')) this.target.y -= sp;
    }
    const cp = Math.cos(this.pitch);
    this.camera.position.set(
      this.target.x + Math.sin(this.yaw) * cp * this.dist,
      this.target.y + Math.sin(this.pitch) * this.dist,
      this.target.z + Math.cos(this.yaw) * cp * this.dist,
    );
    this.camera.lookAt(this.target);
    this.sun.position.copy(this.target).addScaledVector(this.sunDir, 150);
    this.sun.target.position.copy(this.target);
    if (this.gizmo.visible) {
      const s = this.camera.position.distanceTo(this.gizmo.position) * 0.11 * (this.touchScale || 1);
      for (const a of this.arrows) a.scale.setScalar(s);
      for (const h of this.handles) h.scale.setScalar(s * 0.9);
    }
    for (const { obj } of this.meshes.values()) {
      const id = obj.userData.id;
      const o = this.doc.get(id);
      if (o && o.type === 'coin') obj.rotation.y += dt * 2;
    }
    this.renderer.render(this.scene, this.camera);
  }
}

export function isTyping() {
  const a = document.activeElement;
  return a && (a.tagName === 'INPUT' || a.tagName === 'TEXTAREA' || a.tagName === 'SELECT' || a.isContentEditable);
}
