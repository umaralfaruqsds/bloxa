// Procedural PBR-ish texture presets for block materials (albedo + normal map), generated on a canvas.
import * as THREE from '../vendor/three.module.min.js';

function rng(seed) {
  let s = seed >>> 0 || 1;
  return () => ((s = (s * 1664525 + 1013904223) >>> 0) / 4294967296);
}

// tileable value noise
function makeNoise(seed) {
  const r = rng(seed);
  const P = 256;
  const g = new Float32Array(P * P);
  for (let i = 0; i < g.length; i++) g[i] = r();
  const smooth = (t) => t * t * (3 - 2 * t);
  return (x, y, period) => {
    const xi = Math.floor(x), yi = Math.floor(y);
    const xf = smooth(x - xi), yf = smooth(y - yi);
    const m = (v) => ((v % period) + period) % period;
    const a = g[m(xi) * P + m(yi)], b = g[m(xi + 1) * P + m(yi)];
    const c = g[m(xi) * P + m(yi + 1)], d = g[m(xi + 1) * P + m(yi + 1)];
    return a + (b - a) * xf + (c - a) * yf + (a - b - c + d) * xf * yf;
  };
}

function fbm(noise, u, v, base, oct) {
  let sum = 0, amp = 0.5, f = base;
  for (let o = 0; o < oct; o++) { sum += amp * noise(u * f, v * f, f); f *= 2; amp *= 0.5; }
  return sum;
}

const clamp = (v, a = 0, b = 255) => (v < a ? a : v > b ? b : v);

// generator(u,v) -> [r,g,b,height]
function build(size, gen, normalStrength) {
  const albedo = document.createElement('canvas');
  albedo.width = albedo.height = size;
  const actx = albedo.getContext('2d');
  const aimg = actx.createImageData(size, size);
  const height = new Float32Array(size * size);
  for (let y = 0; y < size; y++) {
    for (let x = 0; x < size; x++) {
      const [r, g, b, h] = gen(x / size, y / size, x, y);
      const i = (y * size + x) * 4;
      aimg.data[i] = clamp(r); aimg.data[i + 1] = clamp(g); aimg.data[i + 2] = clamp(b); aimg.data[i + 3] = 255;
      height[y * size + x] = h;
    }
  }
  actx.putImageData(aimg, 0, 0);
  let normal = null;
  if (normalStrength > 0) {
    normal = document.createElement('canvas');
    normal.width = normal.height = size;
    const nctx = normal.getContext('2d');
    const nimg = nctx.createImageData(size, size);
    const H = (x, y) => height[((y + size) % size) * size + ((x + size) % size)];
    for (let y = 0; y < size; y++) {
      for (let x = 0; x < size; x++) {
        const dx = (H(x + 1, y) - H(x - 1, y)) * normalStrength;
        const dy = (H(x, y + 1) - H(x, y - 1)) * normalStrength;
        let nx = -dx, ny = dy, nz = 1;
        const l = Math.hypot(nx, ny, nz);
        nx /= l; ny /= l; nz /= l;
        const i = (y * size + x) * 4;
        nimg.data[i] = (nx * 0.5 + 0.5) * 255;
        nimg.data[i + 1] = (ny * 0.5 + 0.5) * 255;
        nimg.data[i + 2] = (nz * 0.5 + 0.5) * 255;
        nimg.data[i + 3] = 255;
      }
    }
    nctx.putImageData(nimg, 0, 0);
  }
  return { albedo, normal };
}

const PRESETS = {
  asphalt: { scale: 4, rough: 0.92, metal: 0, normal: 3, gen(n, r) {
    return (u, v) => {
      const f = fbm(n, u, v, 8, 5);
      const big = fbm(n, u + 3.1, v + 7.7, 2, 3);
      const speck = r() < 0.04 ? 30 : r() < 0.05 ? -18 : 0;
      const c = 46 + f * 34 + big * 16 + speck;
      return [c, c, c + 3, f + speck * 0.004];
    };
  } },
  concrete: { scale: 3, rough: 0.88, metal: 0, normal: 2.5, gen(n, r) {
    return (u, v) => {
      const f = fbm(n, u, v, 6, 5);
      const stain = fbm(n, u + 9, v + 2, 2, 3);
      const seam = (u < 0.006 || v < 0.006) ? 1 : 0;
      const pore = r() < 0.02 ? -25 : 0;
      const c = 150 + f * 40 - stain * 45 - seam * 55 + pore;
      return [c, c - 2, c - 7, f * 0.6 - seam * 1.5 + pore * 0.01];
    };
  } },
  container: { scale: 2.44, rough: 0.62, metal: 0.35, normal: 18, gen(n) {
    return (u, v) => {
      const k = (u * 10) % 1;
      const corr = k < 0.18 ? k / 0.18 : k < 0.5 ? 1 : k < 0.68 ? 1 - (k - 0.5) / 0.18 : 0; // trapezoid profile
      const streak = fbm(n, u * 6, v * 0.6, 4, 4);
      const rust = Math.max(0, fbm(n, u + 4, v + 1, 3, 4) - 0.52) * 3.2;
      const frame = (v < 0.03 || v > 0.97) ? 1 : 0;
      const shade = 205 - streak * 55 - corr * 10 - frame * 40;
      return [shade - rust * 40 + rust * 10, shade - rust * 70, shade - rust * 95, corr * 0.12 + streak * 0.01 - frame * 0.05];
    };
  } },
  roof: { scale: 2, rough: 0.55, metal: 0.55, normal: 16, gen(n) {
    return (u, v) => {
      const k = (u * 8) % 1;
      const corr = 0.5 + 0.5 * Math.sin(k * Math.PI * 2);
      const dirt = fbm(n, u * 3, v * 3, 4, 4);
      const c = 200 - dirt * 70 - corr * 12;
      return [c, c, c, corr * 0.09];
    };
  } },
  metal: { scale: 1.5, rough: 0.48, metal: 0.65, normal: 2, gen(n, r) {
    return (u, v) => {
      const brush = fbm(n, u * 1, v * 30, 2, 4);
      const scratch = r() < 0.0025 ? 40 : 0;
      const dirt = fbm(n, u + 2, v + 5, 3, 4);
      const c = 190 + brush * 30 - dirt * 50 + scratch;
      return [c, c, c, brush * 0.2 + scratch * 0.005];
    };
  } },
  wood: { scale: 1.2, rough: 0.8, metal: 0, normal: 6, gen(n) {
    return (u, v) => {
      const plank = Math.floor(v * 5);
      const pv = (v * 5) % 1;
      const gap = pv < 0.05 ? 1 : 0;
      const border = (u < 0.07 || u > 0.93) ? 1 : 0;
      const grain = fbm(n, u * 1.5 + plank * 3.7, v * 24, 2, 4);
      const tint = (plank % 2) * 10;
      const c = 1 - gap * 0.55 - border * 0.12;
      return [(168 + grain * 50 - tint) * c, (125 + grain * 38 - tint) * c, (78 + grain * 24 - tint) * c, -gap * 0.4 + border * 0.2 + grain * 0.06];
    };
  } },
  sandbag: { scale: 1.2, rough: 0.96, metal: 0, normal: 10, gen(n) {
    return (u, v) => {
      const row = Math.floor(v * 4);
      const bu = (u * 2 + (row % 2) * 0.5) % 1;
      const bv = (v * 4) % 1;
      const dx = (bu - 0.5) / 0.5, dy = (bv - 0.5) / 0.5;
      const bump = Math.max(0, 1 - dx * dx * 0.9 - dy * dy * 1.2);
      const weave = fbm(n, u * 20, v * 20, 4, 2);
      const c = 120 + bump * 70 + weave * 25;
      return [c * 1.05, c * 0.93, c * 0.7, bump * 0.6 + weave * 0.03];
    };
  } },
  brick: { scale: 1.6, rough: 0.9, metal: 0, normal: 7, gen(n, r) {
    const tints = Array.from({ length: 64 }, () => r() * 40 - 20);
    return (u, v) => {
      const row = Math.floor(v * 8);
      const bu = u * 4 + (row % 2) * 0.5;
      const col = Math.floor(bu);
      const mortar = ((v * 8) % 1 < 0.1 || bu % 1 < 0.05) ? 1 : 0;
      const t = tints[(row * 7 + col) & 63];
      const f = fbm(n, u * 2, v * 2, 8, 3);
      if (mortar) { const m = 165 + f * 30; return [m, m - 4, m - 12, -0.4]; }
      return [150 + t + f * 40, 72 + t * 0.5 + f * 22, 52 + f * 18, f * 0.15];
    };
  } },
  dirt: { scale: 6, rough: 1, metal: 0, normal: 2, gen(n) {
    return (u, v) => { const f = fbm(n, u, v, 6, 5); const c = 120 + f * 60; return [c, c * 0.9, c * 0.75, f]; };
  } },
  grass: { scale: 3, rough: 0.95, metal: 0, normal: 3, gen(n, r) {
    return (u, v) => {
      const f = fbm(n, u, v, 8, 5);
      const blade = r() < 0.08 ? 25 : 0;
      return [55 + f * 40, 110 + f * 60 + blade, 40 + f * 25, f + blade * 0.01];
    };
  } },
  ice: { scale: 3, rough: 0.12, metal: 0.1, normal: 1.5, gen(n) {
    return (u, v) => {
      const f = fbm(n, u, v, 4, 5);
      const crack = Math.abs(fbm(n, u + 7, v + 3, 3, 4) - 0.5) < 0.012 ? 40 : 0;
      return [190 + f * 30 + crack, 220 + f * 25 + crack, 240, f * 0.3];
    };
  } },
  lava: { scale: 3, rough: 0.6, metal: 0, normal: 4, gen(n) {
    return (u, v) => {
      const f = fbm(n, u, v, 4, 5);
      const hot = Math.pow(Math.max(0, 1 - Math.abs(f - 0.5) * 4), 2);
      return [120 + hot * 135, 25 + hot * 150, 10 + hot * 30, -hot];
    };
  } },
  paint: { scale: 1, rough: 0.7, metal: 0, normal: 0, gen(n) {
    return (u, v) => { const f = fbm(n, u, v, 8, 4); const c = 225 - (f > 0.55 ? 90 : 0) * (f - 0.55) * 4; return [c, c, c, 0]; };
  } },
  hazard: { scale: 1, rough: 0.6, metal: 0, normal: 0, gen() {
    return (u, v) => (((u + v) * 4) % 1 < 0.5 ? [230, 180, 30, 0] : [25, 25, 25, 0]);
  } },
};

export function createMaterialFactory({ textureSize = 256, anisotropy = 4 } = {}) {
  const cache = new Map();
  return function material(name) {
    if (cache.has(name)) return cache.get(name);
    let mat;
    if (name === 'lamp') {
      mat = new THREE.MeshStandardMaterial({ color: 0x222222, emissive: 0xffe6b0, emissiveIntensity: 4, vertexColors: false });
    } else if (name === 'glass') {
      mat = new THREE.MeshStandardMaterial({ color: 0x1b2633, roughness: 0.08, metalness: 0.9, vertexColors: true });
    } else if (name === 'water') {
      mat = new THREE.MeshStandardMaterial({ color: 0x1b3440, roughness: 0.15, metalness: 0.6, vertexColors: true });
    } else {
      const p = PRESETS[name] || PRESETS.concrete;
      const seed = [...name].reduce((a, c) => a * 31 + c.charCodeAt(0), 7);
      const { albedo, normal } = build(textureSize, p.gen(makeNoise(seed), rng(seed + 1)), p.normal);
      const map = new THREE.CanvasTexture(albedo);
      map.colorSpace = THREE.SRGBColorSpace;
      map.wrapS = map.wrapT = THREE.RepeatWrapping;
      map.anisotropy = anisotropy;
      const opts = { map, roughness: p.rough, metalness: p.metal, vertexColors: true };
      if (normal) {
        const nm = new THREE.CanvasTexture(normal);
        nm.wrapS = nm.wrapT = THREE.RepeatWrapping;
        nm.anisotropy = anisotropy;
        opts.normalMap = nm;
        opts.normalScale = new THREE.Vector2(1, 1);
      }
      if (name === 'lava') { opts.emissive = new THREE.Color(0xffffff); opts.emissiveMap = map; opts.emissiveIntensity = 0.9; }
      mat = new THREE.MeshStandardMaterial(opts);
      mat.userData.texScale = p.scale;
    }
    mat.userData.texScale = mat.userData.texScale || 2;
    cache.set(name, mat);
    return mat;
  };
}

// small sprite textures used by FX
export function radialTexture(inner, outer, size = 64) {
  const c = document.createElement('canvas');
  c.width = c.height = size;
  const g = c.getContext('2d');
  const grad = g.createRadialGradient(size / 2, size / 2, 0, size / 2, size / 2, size / 2);
  grad.addColorStop(0, inner);
  grad.addColorStop(1, outer);
  g.fillStyle = grad;
  g.fillRect(0, 0, size, size);
  const t = new THREE.CanvasTexture(c);
  t.colorSpace = THREE.SRGBColorSpace;
  return t;
}

export function muzzleTexture() {
  const s = 128;
  const c = document.createElement('canvas');
  c.width = c.height = s;
  const g = c.getContext('2d');
  g.translate(s / 2, s / 2);
  const grad = g.createRadialGradient(0, 0, 0, 0, 0, s / 2);
  grad.addColorStop(0, 'rgba(255,250,220,1)');
  grad.addColorStop(0.25, 'rgba(255,200,90,0.9)');
  grad.addColorStop(1, 'rgba(255,120,20,0)');
  g.fillStyle = grad;
  for (let i = 0; i < 7; i++) {
    g.rotate((Math.PI * 2) / 7);
    g.beginPath();
    g.moveTo(-6, 0); g.lineTo(0, -s / 2 * (0.6 + (i % 3) * 0.15)); g.lineTo(6, 0);
    g.fill();
  }
  g.beginPath(); g.arc(0, 0, s * 0.18, 0, Math.PI * 2); g.fill();
  const t = new THREE.CanvasTexture(c);
  t.colorSpace = THREE.SRGBColorSpace;
  return t;
}

export function bulletHoleTexture() {
  const s = 64;
  const c = document.createElement('canvas');
  c.width = c.height = s;
  const g = c.getContext('2d');
  const grad = g.createRadialGradient(s / 2, s / 2, 0, s / 2, s / 2, s / 2);
  grad.addColorStop(0, 'rgba(10,10,10,1)');
  grad.addColorStop(0.28, 'rgba(25,22,20,0.95)');
  grad.addColorStop(0.45, 'rgba(60,55,50,0.5)');
  grad.addColorStop(1, 'rgba(80,75,70,0)');
  g.fillStyle = grad;
  g.fillRect(0, 0, s, s);
  const t = new THREE.CanvasTexture(c);
  t.colorSpace = THREE.SRGBColorSpace;
  return t;
}
