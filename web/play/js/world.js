// Builds a bloxa-scene into Three.js meshes + collision boxes + navigation grid.
import * as THREE from '../vendor/three.module.min.js';
import { createMaterialFactory } from './textures.js';

const FACES = [
  { n: [1, 0, 0], u: [0, 0, -1], v: [0, 1, 0] },
  { n: [-1, 0, 0], u: [0, 0, 1], v: [0, 1, 0] },
  { n: [0, 1, 0], u: [1, 0, 0], v: [0, 0, -1] },
  { n: [0, -1, 0], u: [1, 0, 0], v: [0, 0, 1] },
  { n: [0, 0, 1], u: [1, 0, 0], v: [0, 1, 0] },
  { n: [0, 0, -1], u: [-1, 0, 0], v: [0, 1, 0] },
];
const CORNERS = [[-1, -1], [1, -1], [1, 1], [-1, 1]];
const METALLIC = new Set(['container', 'metal', 'roof', 'hazard', 'glass', 'ice']);

class GeoAccumulator {
  constructor() { this.pos = []; this.nor = []; this.uv = []; this.col = []; this.idx = []; }
  addBox(b, texScale) {
    const [cx, cy, cz] = b.pos;
    const [w, h, d] = b.size;
    const half = [w / 2, h / 2, d / 2];
    const color = new THREE.Color(b.color || '#ffffff');
    const onGround = cy - h / 2 <= 0.02 && cy - h / 2 >= -0.02;
    for (const f of FACES) {
      if (f.n[1] === -1 && onGround) continue; // bottom face resting on the ground is never visible
      if (f.n[1] === -1 && b.material === 'asphalt') continue;
      const ax = (a) => Math.abs(a[0]) * half[0] + Math.abs(a[1]) * half[1] + Math.abs(a[2]) * half[2];
      const hn = ax(f.n), hu = ax(f.u), hv = ax(f.v);
      const base = this.pos.length / 3;
      for (const [su, sv] of CORNERS) {
        const x = cx + f.n[0] * hn + f.u[0] * hu * su + f.v[0] * hv * sv;
        const y = cy + f.n[1] * hn + f.u[1] * hu * su + f.v[1] * hv * sv;
        const z = cz + f.n[2] * hn + f.u[2] * hu * su + f.v[2] * hv * sv;
        this.pos.push(x, y, z);
        this.nor.push(...f.n);
        this.uv.push((x * f.u[0] + y * f.u[1] + z * f.u[2]) / texScale, (x * f.v[0] + y * f.v[1] + z * f.v[2]) / texScale);
        // fake ambient occlusion where vertical faces meet the ground
        let ao = 1;
        if (onGround && f.n[1] === 0 && y < 0.05) ao = 0.5;
        if (f.n[1] === 0 && y > 0.05 && h > 1.5) ao = Math.min(1, 0.82 + y * 0.06);
        this.col.push(color.r * ao, color.g * ao, color.b * ao);
      }
      this.idx.push(base, base + 1, base + 2, base, base + 2, base + 3);
    }
  }
  geometry() {
    const g = new THREE.BufferGeometry();
    g.setAttribute('position', new THREE.Float32BufferAttribute(this.pos, 3));
    g.setAttribute('normal', new THREE.Float32BufferAttribute(this.nor, 3));
    g.setAttribute('uv', new THREE.Float32BufferAttribute(this.uv, 2));
    g.setAttribute('color', new THREE.Float32BufferAttribute(this.col, 3));
    g.setIndex(this.idx);
    g.computeBoundingSphere();
    return g;
  }
}

export { GeoAccumulator };

export class World {
  constructor(scene3d, sceneData, quality) {
    this.data = sceneData;
    this.scene = scene3d;
    this.colliders = [];
    this.group = new THREE.Group();
    scene3d.add(this.group);
    const env = sceneData.environment || {};
    this.bounds = env.bounds || [-50, -50, 50, 50];
    this.shadows = !!quality.shadows;
    this.material = createMaterialFactory({ textureSize: quality.textureSize, anisotropy: quality.anisotropy });
    this.buildBlocks(quality);
    this.buildEnvironment(env, quality);
    this.buildNav();
  }

  buildBlocks(quality) {
    const groups = new Map();
    for (const b of this.data.blocks) {
      const key = `${b.material}|${b.shadow === false ? 0 : 1}`;
      if (!groups.has(key)) groups.set(key, { material: b.material, shadow: b.shadow !== false, acc: new GeoAccumulator() });
      const mat = this.material(b.material);
      groups.get(key).acc.addBox(b, mat.userData.texScale);
      if (b.solid !== false) {
        const [x, y, z] = b.pos, [w, h, d] = b.size;
        this.colliders.push({
          min: [x - w / 2, y - h / 2, z - d / 2],
          max: [x + w / 2, y + h / 2, z + d / 2],
          material: b.material,
        });
      }
    }
    for (const g of groups.values()) {
      const mesh = new THREE.Mesh(g.acc.geometry(), this.material(g.material));
      mesh.castShadow = g.shadow && quality.shadows && g.material !== 'asphalt' && g.material !== 'paint';
      mesh.receiveShadow = quality.shadows;
      mesh.matrixAutoUpdate = false;
      this.group.add(mesh);
    }
  }

  buildEnvironment(env, quality) {
    const sky = env.sky || {};
    const zenith = new THREE.Color(sky.zenith || '#2a4a7a');
    const horizon = new THREE.Color(sky.horizon || '#c9b8a0');
    const groundC = new THREE.Color(sky.ground || '#333');
    const sun = env.sun || {};
    const sunDir = new THREE.Vector3(...(sun.direction || [0.4, 0.6, 0.5])).normalize();
    const sunColor = new THREE.Color(sun.color || '#ffffff');
    this.sunDir = sunDir;

    const skyMat = new THREE.ShaderMaterial({
      uniforms: { zenith: { value: zenith }, horizon: { value: horizon }, ground: { value: groundC }, sunDir: { value: sunDir }, sunColor: { value: sunColor } },
      vertexShader: `varying vec3 vDir; void main(){ vDir = normalize(position); vec4 p = projectionMatrix * modelViewMatrix * vec4(position,1.0); gl_Position = p.xyww; }`,
      fragmentShader: `uniform vec3 zenith; uniform vec3 horizon; uniform vec3 ground; uniform vec3 sunDir; uniform vec3 sunColor; varying vec3 vDir;
        void main(){
          vec3 d = normalize(vDir);
          float h = d.y;
          vec3 col = h > 0.0 ? mix(horizon, zenith, pow(clamp(h,0.0,1.0), 0.45)) : mix(horizon, ground, clamp(-h*6.0,0.0,1.0));
          float s = max(dot(d, sunDir), 0.0);
          col += sunColor * (pow(s, 900.0) * 30.0 + pow(s, 12.0) * 0.55 + pow(s, 3.0) * 0.12);
          float band = exp(-abs(h) * 18.0);
          col = mix(col, horizon * 1.1, band * 0.35);
          gl_FragColor = vec4(col, 1.0);
          #include <tonemapping_fragment>
          #include <colorspace_fragment>
        }`,
      side: THREE.BackSide,
      depthWrite: false,
      fog: false,
    });
    this.sky = new THREE.Mesh(new THREE.SphereGeometry(900, 32, 16), skyMat);
    this.sky.renderOrder = -1;
    this.scene.add(this.sky);

    const fog = env.fog || {};
    this.scene.fog = new THREE.FogExp2(new THREE.Color(fog.color || '#9aa'), fog.density ?? 0.01);
    this.scene.background = horizon.clone();

    const amb = env.ambient || {};
    const hemi = new THREE.HemisphereLight(new THREE.Color(amb.sky || '#aac'), new THREE.Color(amb.ground || '#443'), amb.intensity ?? 0.8);
    this.scene.add(hemi);

    const dir = new THREE.DirectionalLight(sunColor, sun.intensity ?? 2.5);
    const [bx0, bz0, bx1, bz1] = this.bounds;
    const cx = (bx0 + bx1) / 2, cz = (bz0 + bz1) / 2;
    const span = Math.max(bx1 - bx0, bz1 - bz0) * 0.75;
    dir.position.set(cx + sunDir.x * 120, sunDir.y * 120, cz + sunDir.z * 120);
    dir.target.position.set(cx, 0, cz);
    if (quality.shadows) {
      dir.castShadow = true;
      dir.shadow.mapSize.set(quality.shadowMap, quality.shadowMap);
      const c = dir.shadow.camera;
      c.left = -span; c.right = span; c.top = span; c.bottom = -span; c.near = 1; c.far = 320;
      dir.shadow.bias = -0.0004;
      dir.shadow.normalBias = 0.04;
    }
    this.scene.add(dir, dir.target);
    this.sunLight = dir;

    this.pointLights = [];
    if (quality.pointLights) {
      for (const l of (this.data.lights || []).slice(0, quality.pointLights)) {
        const pl = new THREE.PointLight(new THREE.Color(l.color || '#fff'), l.intensity ?? 10, l.range ?? 12, 2);
        pl.position.set(...l.pos);
        this.scene.add(pl);
        this.pointLights.push(pl);
      }
    }
  }

  // ---- collision ------------------------------------------------------------------
  /** A single textured box mesh centred on its origin (for objects that move, hide or are edited). */
  makeBox(size, material, color, shadow = true) {
    const acc = new GeoAccumulator();
    const mat = this.material(material);
    acc.addBox({ pos: [0, 0, 0], size, color, material }, mat.userData.texScale);
    const m = new THREE.Mesh(acc.geometry(), mat);
    m.castShadow = shadow && this.shadows;
    m.receiveShadow = this.shadows;
    return m;
  }

  /** Movable/toggleable collider for objects (doors, movers...). Mutate min/max in place; set off=true to disable. */
  addCollider(min, max, material, obj) {
    const c = { min: [...min], max: [...max], material, obj, dynamic: true, off: false };
    this.colliders.push(c);
    return c;
  }

  overlaps(min, max, ignoreBelow = -Infinity) {
    const hits = [];
    for (const c of this.colliders) {
      if (c.off || c.max[1] <= ignoreBelow) continue;
      if (min[0] < c.max[0] && max[0] > c.min[0] && min[1] < c.max[1] && max[1] > c.min[1] && min[2] < c.max[2] && max[2] > c.min[2]) hits.push(c);
    }
    return hits;
  }

  // ray vs all colliders. dir must be normalised. returns {dist, point, normal, material}
  raycast(o, d, maxDist) {
    let best = maxDist, bestN = null, bestC = null;
    const inv = [1 / d.x, 1 / d.y, 1 / d.z];
    const oo = [o.x, o.y, o.z];
    for (const c of this.colliders) {
      if (c.off) continue;
      let tmin = 0, tmax = best, axis = -1, sign = 0;
      let ok = true;
      for (let a = 0; a < 3; a++) {
        let t1 = (c.min[a] - oo[a]) * inv[a];
        let t2 = (c.max[a] - oo[a]) * inv[a];
        let s = -1;
        if (t1 > t2) { const tt = t1; t1 = t2; t2 = tt; s = 1; }
        if (t1 > tmin) { tmin = t1; axis = a; sign = s; }
        if (t2 < tmax) tmax = t2;
        if (tmin > tmax) { ok = false; break; }
      }
      if (ok && axis >= 0 && tmin < best) {
        best = tmin;
        bestN = [0, 0, 0];
        bestN[axis] = sign;
        bestC = c;
      }
    }
    if (!bestC) return null;
    return {
      dist: best,
      point: new THREE.Vector3(o.x + d.x * best, o.y + d.y * best, o.z + d.z * best),
      normal: new THREE.Vector3(...bestN),
      material: bestC.material,
      metal: METALLIC.has(bestC.material),
    };
  }

  lineOfSight(a, b) {
    const d = new THREE.Vector3().subVectors(b, a);
    const len = d.length();
    if (len < 0.001) return true;
    d.divideScalar(len);
    return !this.raycast(a, d, len - 0.05);
  }

  // ---- navigation grid (ground level) ---------------------------------------------------
  buildNav() {
    const [x0, z0, x1, z1] = this.bounds;
    const cell = 1;
    const w = Math.ceil(x1 - x0), h = Math.ceil(z1 - z0);
    const grid = new Uint8Array(w * h);
    const r = 0.4;
    for (const c of this.colliders) {
      if (c.dynamic || c.min[1] > 1.7 || c.max[1] < 0.35) continue;
      const cx0 = Math.max(0, Math.floor((c.min[0] - r - x0) / cell));
      const cx1 = Math.min(w - 1, Math.floor((c.max[0] + r - x0) / cell));
      const cz0 = Math.max(0, Math.floor((c.min[2] - r - z0) / cell));
      const cz1 = Math.min(h - 1, Math.floor((c.max[2] + r - z0) / cell));
      for (let i = cx0; i <= cx1; i++) for (let j = cz0; j <= cz1; j++) {
        const px = x0 + (i + 0.5) * cell, pz = z0 + (j + 0.5) * cell;
        if (px > c.min[0] - r && px < c.max[0] + r && pz > c.min[2] - r && pz < c.max[2] + r) grid[j * w + i] = 1;
      }
    }
    for (let i = 0; i < w; i++) { grid[i] = 1; grid[(h - 1) * w + i] = 1; }
    for (let j = 0; j < h; j++) { grid[j * w] = 1; grid[j * w + w - 1] = 1; }
    this.nav = { grid, w, h, x0, z0, cell };
  }

  navCell(x, z) {
    const n = this.nav;
    return [Math.floor((x - n.x0) / n.cell), Math.floor((z - n.z0) / n.cell)];
  }

  walkable(i, j) {
    const n = this.nav;
    return i >= 0 && j >= 0 && i < n.w && j < n.h && n.grid[j * n.w + i] === 0;
  }

  cellCenter(i, j) {
    const n = this.nav;
    return new THREE.Vector3(n.x0 + (i + 0.5) * n.cell, 0, n.z0 + (j + 0.5) * n.cell);
  }

  nearestWalkable(x, z) {
    let [ci, cj] = this.navCell(x, z);
    if (this.walkable(ci, cj)) return [ci, cj];
    for (let rad = 1; rad < 12; rad++) {
      let best = null, bd = Infinity;
      for (let i = ci - rad; i <= ci + rad; i++) for (let j = cj - rad; j <= cj + rad; j++) {
        if (Math.max(Math.abs(i - ci), Math.abs(j - cj)) !== rad || !this.walkable(i, j)) continue;
        const dd = (i - ci) ** 2 + (j - cj) ** 2;
        if (dd < bd) { bd = dd; best = [i, j]; }
      }
      if (best) return best;
    }
    return null;
  }

  straightWalkable(a, b) {
    const dx = b.x - a.x, dz = b.z - a.z;
    const len = Math.hypot(dx, dz);
    const steps = Math.ceil(len / 0.3);
    for (let s = 1; s < steps; s++) {
      const t = s / steps;
      const [i, j] = this.navCell(a.x + dx * t, a.z + dz * t);
      if (!this.walkable(i, j)) return false;
    }
    return true;
  }

  findPath(from, to) {
    const s = this.nearestWalkable(from.x, from.z);
    const g = this.nearestWalkable(to.x, to.z);
    if (!s || !g) return null;
    const n = this.nav;
    const W = n.w;
    const start = s[1] * W + s[0], goal = g[1] * W + g[0];
    if (start === goal) return [this.cellCenter(g[0], g[1])];
    const gScore = new Float32Array(W * n.h).fill(Infinity);
    const came = new Int32Array(W * n.h).fill(-1);
    const closed = new Uint8Array(W * n.h);
    const heap = [];
    const push = (node, f) => {
      heap.push([f, node]);
      let i = heap.length - 1;
      while (i > 0) { const p = (i - 1) >> 1; if (heap[p][0] <= heap[i][0]) break; [heap[p], heap[i]] = [heap[i], heap[p]]; i = p; }
    };
    const pop = () => {
      const top = heap[0];
      const last = heap.pop();
      if (heap.length) {
        heap[0] = last;
        let i = 0;
        for (;;) {
          const l = 2 * i + 1, r = l + 1;
          let m = i;
          if (l < heap.length && heap[l][0] < heap[m][0]) m = l;
          if (r < heap.length && heap[r][0] < heap[m][0]) m = r;
          if (m === i) break;
          [heap[m], heap[i]] = [heap[i], heap[m]];
          i = m;
        }
      }
      return top[1];
    };
    const hfn = (node) => { const dx = Math.abs((node % W) - g[0]), dz = Math.abs(Math.floor(node / W) - g[1]); return Math.max(dx, dz) + 0.414 * Math.min(dx, dz); };
    gScore[start] = 0;
    push(start, hfn(start));
    let iter = 0;
    while (heap.length && iter++ < 12000) {
      const cur = pop();
      if (cur === goal) break;
      if (closed[cur]) continue;
      closed[cur] = 1;
      const ci = cur % W, cj = Math.floor(cur / W);
      for (let di = -1; di <= 1; di++) for (let dj = -1; dj <= 1; dj++) {
        if (!di && !dj) continue;
        const ni = ci + di, nj = cj + dj;
        if (!this.walkable(ni, nj)) continue;
        if (di && dj && (!this.walkable(ci + di, cj) || !this.walkable(ci, cj + dj))) continue;
        const nb = nj * W + ni;
        const ng = gScore[cur] + (di && dj ? 1.414 : 1);
        if (ng < gScore[nb]) { gScore[nb] = ng; came[nb] = cur; push(nb, ng + hfn(nb)); }
      }
    }
    if (came[goal] < 0) return null;
    const cells = [];
    for (let c = goal; c !== -1 && c !== start; c = came[c]) cells.push(this.cellCenter(c % W, Math.floor(c / W)));
    cells.reverse();
    // string pulling
    const out = [];
    let anchor = new THREE.Vector3(from.x, 0, from.z);
    let i = 0;
    while (i < cells.length) {
      let j = cells.length - 1;
      while (j > i && !this.straightWalkable(anchor, cells[j])) j--;
      out.push(cells[j]);
      anchor = cells[j];
      i = j + 1;
    }
    return out;
  }
}
