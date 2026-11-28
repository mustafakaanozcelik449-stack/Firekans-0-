import * as THREE from 'https://frekans0.local/vendor/three.module.js';

function makeCanvas(w, h) {
  const c = document.createElement('canvas');
  c.width = w;
  c.height = h;
  return c;
}

// Sobel filter: converts a grayscale height canvas into a crisp RGB tangent-space Normal Map
function heightToNormalTexture(heightCanvas, strength = 2.6, repeatX = 1, repeatY = 1) {
  const w = heightCanvas.width;
  const h = heightCanvas.height;
  const hctx = heightCanvas.getContext('2d');
  const src = hctx.getImageData(0, 0, w, h).data;

  const outCanvas = makeCanvas(w, h);
  const octx = outCanvas.getContext('2d');
  const dst = octx.createImageData(w, h);
  const d = dst.data;

  const sample = (x, y) => {
    const wx = ((x % w) + w) % w;
    const wy = ((y % h) + h) % h;
    return src[(wy * w + wx) * 4] / 255;
  };

  for (let y = 0; y < h; y++) {
    for (let x = 0; x < w; x++) {
      const tl = sample(x - 1, y - 1);
      const t = sample(x, y - 1);
      const tr = sample(x + 1, y - 1);
      const l = sample(x - 1, y);
      const r = sample(x + 1, y);
      const bl = sample(x - 1, y + 1);
      const b = sample(x, y + 1);
      const br = sample(x + 1, y + 1);

      const dx = (tr + 2 * r + br) - (tl + 2 * l + bl);
      const dy = (bl + 2 * b + br) - (tl + 2 * t + tr);

      let nx = -dx * strength;
      let ny = -dy * strength;
      let nz = 1.0;
      const len = Math.hypot(nx, ny, nz) || 1;
      nx /= len;
      ny /= len;
      nz /= len;

      const idx = (y * w + x) * 4;
      d[idx] = Math.round((nx * 0.5 + 0.5) * 255);
      d[idx + 1] = Math.round((ny * 0.5 + 0.5) * 255);
      d[idx + 2] = Math.round((nz * 0.5 + 0.5) * 255);
      d[idx + 3] = 255;
    }
  }

  octx.putImageData(dst, 0, 0);
  const tex = new THREE.CanvasTexture(outCanvas);
  tex.wrapS = THREE.RepeatWrapping;
  tex.wrapT = THREE.RepeatWrapping;
  tex.repeat.set(repeatX, repeatY);
  return tex;
}

export function createProceduralTextures() {
  // 1. 1024x1024 Industrial Epoxy Concrete Floor + Normal Map + Wet Puddle Roughness Map
  const S = 1024;
  const floorCanvas = makeCanvas(S, S);
  const fctx = floorCanvas.getContext('2d');
  const floorRoughCanvas = makeCanvas(S, S);
  const rctx = floorRoughCanvas.getContext('2d');
  const floorHeightCanvas = makeCanvas(S, S);
  const fhctx = floorHeightCanvas.getContext('2d');

  fctx.fillStyle = '#36414b';
  fctx.fillRect(0, 0, S, S);
  rctx.fillStyle = '#d4d4d4';
  rctx.fillRect(0, 0, S, S);
  fhctx.fillStyle = '#a0a0a0';
  fhctx.fillRect(0, 0, S, S);

  // Subtle concrete grain & aggregate
  for (let i = 0; i < 16000; i++) {
    const v = 42 + Math.floor(Math.random() * 38);
    const x = Math.random() * S;
    const y = Math.random() * S;
    const sz = 1 + Math.random() * 4;
    fctx.fillStyle = `rgb(${v},${v + 7},${v + 13})`;
    fctx.fillRect(x, y, sz, sz);
    const hv = 135 + Math.floor(Math.random() * 45);
    fhctx.fillStyle = `rgb(${hv},${hv},${hv})`;
    fhctx.fillRect(x, y, sz, sz);
  }

  // Realistic concrete fractures
  fhctx.strokeStyle = '#383838';
  fctx.strokeStyle = 'rgba(18, 24, 30, 0.55)';
  for (let c = 0; c < 18; c++) {
    let cx = Math.random() * S;
    let cy = Math.random() * S;
    fctx.lineWidth = 1.5;
    fhctx.lineWidth = 2.5;
    fctx.beginPath();
    fhctx.beginPath();
    fctx.moveTo(cx, cy);
    fhctx.moveTo(cx, cy);
    for (let s = 0; s < 6; s++) {
      cx += (Math.random() - 0.5) * 90;
      cy += (Math.random() - 0.5) * 90;
      fctx.lineTo(cx, cy);
      fhctx.lineTo(cx, cy);
    }
    fctx.stroke();
    fhctx.stroke();
  }

  // Glossy wet concrete puddles (super reflective with PMREM environment!)
  for (let p = 0; p < 9; p++) {
    const px = Math.random() * S;
    const py = Math.random() * S;
    const rad = 55 + Math.random() * 120;
    const g = fctx.createRadialGradient(px, py, 8, px, py, rad);
    g.addColorStop(0, 'rgba(15, 22, 29, 0.58)');
    g.addColorStop(1, 'rgba(15, 22, 29, 0)');
    fctx.fillStyle = g;
    fctx.beginPath();
    fctx.arc(px, py, rad, 0, Math.PI * 2);
    fctx.fill();

    const rg = rctx.createRadialGradient(px, py, 8, px, py, rad);
    rg.addColorStop(0, 'rgba(12, 12, 12, 0.96)');
    rg.addColorStop(1, 'rgba(210, 210, 210, 0)');
    rctx.fillStyle = rg;
    rctx.beginPath();
    rctx.arc(px, py, rad, 0, Math.PI * 2);
    rctx.fill();
  }

  // Deep recessed tile seams + yellow safety edging lines
  fctx.strokeStyle = 'rgba(12, 17, 22, 0.82)';
  fctx.lineWidth = 6;
  fhctx.strokeStyle = '#181818';
  fhctx.lineWidth = 8;
  for (let i = 0; i <= S; i += 256) {
    fctx.beginPath();
    fctx.moveTo(i, 0);
    fctx.lineTo(i, S);
    fctx.stroke();
    fctx.beginPath();
    fctx.moveTo(0, i);
    fctx.lineTo(S, i);
    fctx.stroke();

    fhctx.beginPath();
    fhctx.moveTo(i, 0);
    fhctx.lineTo(i, S);
    fhctx.stroke();
    fhctx.beginPath();
    fhctx.moveTo(0, i);
    fhctx.lineTo(S, i);
    fhctx.stroke();
  }

  const floorTex = new THREE.CanvasTexture(floorCanvas);
  floorTex.wrapS = THREE.RepeatWrapping;
  floorTex.wrapT = THREE.RepeatWrapping;
  floorTex.repeat.set(22, 21);
  floorTex.anisotropy = 16;
  floorTex.colorSpace = THREE.SRGBColorSpace;

  const floorRoughTex = new THREE.CanvasTexture(floorRoughCanvas);
  floorRoughTex.wrapS = THREE.RepeatWrapping;
  floorRoughTex.wrapT = THREE.RepeatWrapping;
  floorRoughTex.repeat.set(22, 21);
  floorRoughTex.anisotropy = 16;

  const floorNormalTex = heightToNormalTexture(floorHeightCanvas, 4.4, 22, 21);
  floorNormalTex.anisotropy = 16;

  // 2. 1024x1024 Riveted Industrial Bunker Wall + Normal Map + Roughness Map
  const wallCanvas = makeCanvas(S, S);
  const wctx = wallCanvas.getContext('2d');
  const wallHeightCanvas = makeCanvas(S, S);
  const whctx = wallHeightCanvas.getContext('2d');
  const wallRoughCanvas = makeCanvas(S, S);
  const wrctx = wallRoughCanvas.getContext('2d');

  wctx.fillStyle = '#52626e';
  wctx.fillRect(0, 0, S, 680);
  wctx.fillStyle = '#303b44';
  wctx.fillRect(0, 680, S, S - 680);

  whctx.fillStyle = '#909090';
  whctx.fillRect(0, 0, S, S);
  whctx.fillStyle = '#b4b4b4';
  whctx.fillRect(0, 680, S, S - 680);

  wrctx.fillStyle = '#b8b8b8';
  wrctx.fillRect(0, 0, S, 680);
  wrctx.fillStyle = '#686868'; // Metallic lower wainscot reflects light!
  wrctx.fillRect(0, 680, S, S - 680);

  // Vertical ribbed armor seams + rivets
  for (let x = 0; x < S; x += 128) {
    wctx.fillStyle = 'rgba(0,0,0,0.22)';
    wctx.fillRect(x, 0, 14, S);
    whctx.fillStyle = '#353535';
    whctx.fillRect(x, 0, 14, S);

    // Rivets along seams
    for (let y = 40; y < S; y += 84) {
      wctx.fillStyle = '#738491';
      wctx.beginPath();
      wctx.arc(x + 26, y, 5, 0, Math.PI * 2);
      wctx.fill();
      whctx.fillStyle = '#f0f0f0';
      whctx.beginPath();
      whctx.arc(x + 26, y, 5, 0, Math.PI * 2);
      whctx.fill();
    }
  }

  // Condensation streaks & rust patina
  for (let i = 0; i < 65; i++) {
    const rx = Math.random() * S;
    const ry = 360 + Math.random() * 500;
    const rh = 60 + Math.random() * 200;
    const grad = wctx.createLinearGradient(rx, ry, rx, ry + rh);
    grad.addColorStop(0, 'rgba(115, 52, 22, 0.32)');
    grad.addColorStop(1, 'rgba(115, 52, 22, 0)');
    wctx.fillStyle = grad;
    wctx.fillRect(rx, ry, 8 + Math.random() * 22, rh);
  }

  // Crisp Biohazard Caution Band
  wctx.fillStyle = '#c88c1e';
  wctx.fillRect(0, 646, S, 44);
  whctx.fillStyle = '#d4d4d4';
  whctx.fillRect(0, 646, S, 44);
  wctx.fillStyle = '#14191e';
  for (let x = -80; x < S + 80; x += 72) {
    wctx.beginPath();
    wctx.moveTo(x, 646);
    wctx.lineTo(x + 36, 646);
    wctx.lineTo(x + 12, 690);
    wctx.lineTo(x - 24, 690);
    wctx.closePath();
    wctx.fill();
  }

  // Subtle vertical brushed-metal micro-grain across upper and lower bunker armor
  for (let i = 0; i < 420; i++) {
    const bx = Math.random() * S;
    const by = Math.random() * S;
    wctx.fillStyle = Math.random() > 0.5 ? 'rgba(255,255,255,0.035)' : 'rgba(0,0,0,0.05)';
    wctx.fillRect(bx, by, 1.5, 22 + Math.random() * 55);
  }

  wctx.strokeStyle = 'rgba(10, 14, 18, 0.72)';
  wctx.lineWidth = 10;
  wctx.strokeRect(5, 5, S - 10, S - 10);

  const wallTex = new THREE.CanvasTexture(wallCanvas);
  wallTex.wrapS = THREE.RepeatWrapping;
  wallTex.wrapT = THREE.RepeatWrapping;
  wallTex.anisotropy = 16;
  wallTex.colorSpace = THREE.SRGBColorSpace;

  const wallRoughTex = new THREE.CanvasTexture(wallRoughCanvas);
  wallRoughTex.wrapS = THREE.RepeatWrapping;
  wallRoughTex.wrapT = THREE.RepeatWrapping;
  wallRoughTex.anisotropy = 16;

  const wallNormalTex = heightToNormalTexture(wallHeightCanvas, 4.1, 1, 1);
  wallNormalTex.anisotropy = 16;

  // 3. Industrial Coffered Ceiling + Normal Map
  const ceilCanvas = makeCanvas(512, 512);
  const cctx = ceilCanvas.getContext('2d');
  const ceilHeight = makeCanvas(512, 512);
  const chctx = ceilHeight.getContext('2d');
  cctx.fillStyle = '#1e272f';
  cctx.fillRect(0, 0, 512, 512);
  chctx.fillStyle = '#505050';
  chctx.fillRect(0, 0, 512, 512);
  cctx.strokeStyle = '#33404c';
  cctx.lineWidth = 16;
  cctx.strokeRect(12, 12, 488, 488);
  chctx.strokeStyle = '#e0e0e0';
  chctx.lineWidth = 16;
  chctx.strokeRect(12, 12, 488, 488);
  for (let y = 56; y < 512; y += 52) {
    cctx.fillStyle = '#27333d';
    cctx.fillRect(28, y, 456, 12);
    chctx.fillStyle = '#a0a0a0';
    chctx.fillRect(28, y, 456, 12);
  }
  const ceilTex = new THREE.CanvasTexture(ceilCanvas);
  ceilTex.wrapS = THREE.RepeatWrapping;
  ceilTex.wrapT = THREE.RepeatWrapping;
  ceilTex.repeat.set(22, 21);
  ceilTex.colorSpace = THREE.SRGBColorSpace;
  const ceilNormalTex = heightToNormalTexture(ceilHeight, 2.4, 22, 21);

  // 4. Soft Particle Sprite
  const pCanvas = makeCanvas(64, 64);
  const pctx = pCanvas.getContext('2d');
  const pg = pctx.createRadialGradient(32, 32, 2, 32, 32, 30);
  pg.addColorStop(0, 'rgba(235, 248, 240, 0.95)');
  pg.addColorStop(0.4, 'rgba(200, 225, 215, 0.35)');
  pg.addColorStop(1, 'rgba(0, 0, 0, 0)');
  pctx.fillStyle = pg;
  pctx.fillRect(0, 0, 64, 64);
  const dustTex = new THREE.CanvasTexture(pCanvas);

  // 5. Locker Door Texture + Normal Map
  const lCanvas = makeCanvas(256, 512);
  const lctx = lCanvas.getContext('2d');
  lctx.fillStyle = '#2f3d47';
  lctx.fillRect(0, 0, 256, 512);
  lctx.strokeStyle = '#182026';
  lctx.lineWidth = 10;
  lctx.strokeRect(5, 5, 246, 502);
  lctx.fillStyle = '#0e1419';
  for (let y = 65; y < 175; y += 18) {
    lctx.fillRect(48, y, 160, 8);
  }
  lctx.fillStyle = '#758b99';
  lctx.fillRect(204, 240, 18, 44);
  const lockerTex = new THREE.CanvasTexture(lCanvas);
  lockerTex.colorSpace = THREE.SRGBColorSpace;

  // 6. Biohazard / Blood Floor Decal
  const dCanvas = makeCanvas(256, 256);
  const dctx = dCanvas.getContext('2d');
  for (let i = 0; i < 18; i++) {
    const x = 64 + Math.random() * 128;
    const y = 64 + Math.random() * 128;
    const r = 10 + Math.random() * 34;
    const g = dctx.createRadialGradient(x, y, 2, x, y, r);
    g.addColorStop(0, 'rgba(115, 10, 15, 0.82)');
    g.addColorStop(1, 'rgba(65, 5, 8, 0)');
    dctx.fillStyle = g;
    dctx.beginPath();
    dctx.arc(x, y, r, 0, Math.PI * 2);
    dctx.fill();
  }
  const stainTex = new THREE.CanvasTexture(dCanvas);
  stainTex.colorSpace = THREE.SRGBColorSpace;

  return {
    floorTex,
    floorRoughTex,
    floorNormalTex,
    wallTex,
    wallNormalTex,
    wallRoughTex,
    ceilTex,
    ceilNormalTex,
    dustTex,
    lockerTex,
    stainTex,
    allTextures: [
      floorTex,
      floorRoughTex,
      floorNormalTex,
      wallTex,
      wallNormalTex,
      wallRoughTex,
      ceilTex,
      ceilNormalTex,
      lockerTex,
    ],
  };
}

// 512px Optical Tactical Flashlight Cookie (SpotLight.map) with hotspot, Fresnel outer ring & subtle lens dust
export function createFlashlightCookieTexture() {
  const S = 512;
  const c = makeCanvas(S, S);
  const ctx = c.getContext('2d');
  ctx.fillStyle = '#000000';
  ctx.fillRect(0, 0, S, S);

  // Main collimated LED core + smooth spill gradient
  const g = ctx.createRadialGradient(256, 256, 6, 256, 256, 248);
  g.addColorStop(0.0, 'rgba(255, 253, 248, 1.0)');
  g.addColorStop(0.18, 'rgba(255, 249, 236, 0.96)');
  g.addColorStop(0.36, 'rgba(255, 240, 214, 0.62)');
  g.addColorStop(0.54, 'rgba(220, 212, 198, 0.28)');
  g.addColorStop(0.68, 'rgba(255, 232, 192, 0.44)'); // Realistic reflector spill ring
  g.addColorStop(0.79, 'rgba(205, 198, 190, 0.22)');
  g.addColorStop(0.92, 'rgba(130, 130, 130, 0.06)');
  g.addColorStop(1.0, 'rgba(0, 0, 0, 0.0)');
  ctx.fillStyle = g;
  ctx.fillRect(0, 0, S, S);

  // Subtle organic lens glass smudges / micro-scratches for realism
  for (let i = 0; i < 42; i++) {
    const ang = Math.random() * Math.PI * 2;
    const rad = 25 + Math.random() * 175;
    const x = 256 + Math.cos(ang) * rad;
    const y = 256 + Math.sin(ang) * rad;
    const r = 6 + Math.random() * 18;
    const sg = ctx.createRadialGradient(x, y, 1, x, y, r);
    sg.addColorStop(0, 'rgba(18, 14, 10, 0.16)');
    sg.addColorStop(1, 'rgba(18, 14, 10, 0.0)');
    ctx.fillStyle = sg;
    ctx.beginPath();
    ctx.arc(x, y, r, 0, Math.PI * 2);
    ctx.fill();
  }

  const tex = new THREE.CanvasTexture(c);
  tex.colorSpace = THREE.SRGBColorSpace;
  return tex;
}

// Soft radial halo sprite texture for realistic ceiling troffers & wall bulkhead lamps
export function createLightHaloTexture() {
  const c = makeCanvas(128, 128);
  const ctx = c.getContext('2d');
  const g = ctx.createRadialGradient(64, 64, 2, 64, 64, 62);
  g.addColorStop(0.0, 'rgba(255, 255, 255, 0.92)');
  g.addColorStop(0.24, 'rgba(255, 255, 255, 0.45)');
  g.addColorStop(0.58, 'rgba(255, 255, 255, 0.12)');
  g.addColorStop(1.0, 'rgba(255, 255, 255, 0.0)');
  ctx.fillStyle = g;
  ctx.fillRect(0, 0, 128, 128);
  const tex = new THREE.CanvasTexture(c);
  tex.colorSpace = THREE.SRGBColorSpace;
  return tex;
}

export function createMonsterSkinTexture(veinColor = '#ff2222') {
  const c = makeCanvas(256, 256);
  const ctx = c.getContext('2d');
  ctx.fillStyle = '#000000';
  ctx.fillRect(0, 0, 256, 256);
  ctx.strokeStyle = veinColor;
  for (let i = 0; i < 24; i++) {
    let x = Math.random() * 256;
    let y = Math.random() * 256;
    ctx.lineWidth = 1 + Math.random() * 2.5;
    ctx.beginPath();
    ctx.moveTo(x, y);
    for (let s = 0; s < 5; s++) {
      x += (Math.random() - 0.5) * 60;
      y += (Math.random() - 0.5) * 60;
      ctx.lineTo(x, y);
    }
    ctx.stroke();
  }
  const tex = new THREE.CanvasTexture(c);
  tex.colorSpace = THREE.SRGBColorSpace;
  return tex;
}

export function createRoomSignTexture(title, accent = '#39ff88') {
  const c = makeCanvas(512, 128);
  const ctx = c.getContext('2d');
  ctx.fillStyle = '#0e1419';
  ctx.fillRect(0, 0, 512, 128);
  ctx.strokeStyle = accent;
  ctx.lineWidth = 6;
  ctx.strokeRect(6, 6, 500, 116);
  ctx.fillStyle = accent;
  ctx.font = 'bold 40px monospace';
  ctx.textAlign = 'center';
  ctx.textBaseline = 'middle';
  ctx.fillText(title, 256, 66);
  const tex = new THREE.CanvasTexture(c);
  tex.colorSpace = THREE.SRGBColorSpace;
  return tex;
}

export function createTerminalScreenTexture(active) {
  const c = makeCanvas(512, 256);
  const ctx = c.getContext('2d');
  ctx.fillStyle = '#071115';
  ctx.fillRect(0, 0, 512, 256);
  ctx.strokeStyle = active ? '#39ff88' : '#f5a623';
  ctx.lineWidth = 6;
  ctx.strokeRect(8, 8, 496, 240);
  ctx.fillStyle = active ? '#39ff88' : '#f5a623';
  ctx.font = 'bold 28px monospace';
  ctx.textAlign = 'center';
  ctx.fillText(active ? 'FREKANS-0 // SİSTEM ÇEVRİMİÇİ' : 'KARANTİNA SUNUCUSU // KİLİTLİ', 256, 92);
  ctx.font = '22px monospace';
  ctx.fillStyle = active ? '#b9ffd6' : '#ffd180';
  ctx.fillText(active ? 'TAHLİYE KİLİDİNE GÜÇ AKTARILDI' : '3 SİGORTA TAKILDIKTAN SONRA AÇIN', 256, 154);
  const tex = new THREE.CanvasTexture(c);
  tex.colorSpace = THREE.SRGBColorSpace;
  return tex;
}

export function createNoteTexture(slotIndex, digit) {
  const c = makeCanvas(256, 256);
  const ctx = c.getContext('2d');
  ctx.fillStyle = '#e6dbb9';
  ctx.fillRect(0, 0, 256, 256);

  ctx.strokeStyle = '#5c4b37';
  ctx.lineWidth = 10;
  ctx.strokeRect(5, 5, 246, 246);

  ctx.fillStyle = 'rgba(130, 18, 18, 0.25)';
  ctx.beginPath();
  ctx.arc(210, 46, 28, 0, Math.PI * 2);
  ctx.fill();

  ctx.fillStyle = '#1d1c1a';
  ctx.font = 'bold 24px monospace';
  ctx.textAlign = 'center';
  ctx.fillText('TAHLİYE NOTU', 128, 54);

  ctx.fillStyle = '#991c1c';
  ctx.font = 'bold 34px monospace';
  ctx.fillText(`${slotIndex + 1}. HANE`, 128, 112);

  ctx.fillStyle = '#0a0a0a';
  ctx.font = 'bold 94px monospace';
  ctx.fillText(String(digit), 128, 212);

  const tex = new THREE.CanvasTexture(c);
  tex.colorSpace = THREE.SRGBColorSpace;
  return tex;
}

export function createDoorTexture(title = 'GÜVENLİK KAPISI', accent = '#39ff88', lockLevel = 0) {
  const W = 512;
  const H = 1024;
  const c = makeCanvas(W, H);
  const ctx = c.getContext('2d');

  // Brushed dark gunmetal base
  ctx.fillStyle = '#2a343d';
  ctx.fillRect(0, 0, W, H);

  for (let i = 0; i < 600; i++) {
    ctx.fillStyle = Math.random() > 0.5 ? 'rgba(255,255,255,0.03)' : 'rgba(0,0,0,0.06)';
    ctx.fillRect(Math.random() * W, Math.random() * H, 1.5 + Math.random() * 2, 24 + Math.random() * 70);
  }

  // Heavy recessed outer bevel & structural cross-bracing
  ctx.strokeStyle = '#12181e';
  ctx.lineWidth = 22;
  ctx.strokeRect(11, 11, W - 22, H - 22);

  ctx.fillStyle = '#1e272f';
  ctx.fillRect(36, 48, W - 72, 340);
  ctx.fillRect(36, 460, W - 72, 390);
  ctx.strokeStyle = '#475866';
  ctx.lineWidth = 6;
  ctx.strokeRect(36, 48, W - 72, 340);
  ctx.strokeRect(36, 460, W - 72, 390);

  // Armored wire-mesh viewport window in upper panel
  ctx.fillStyle = '#091016';
  ctx.fillRect(108, 108, W - 216, 210);
  ctx.strokeStyle = '#5c6f7e';
  ctx.lineWidth = 12;
  ctx.strokeRect(108, 108, W - 216, 210);
  ctx.strokeStyle = 'rgba(130, 165, 185, 0.32)';
  ctx.lineWidth = 2;
  for (let x = 124; x < W - 114; x += 28) {
    ctx.beginPath();
    ctx.moveTo(x, 114);
    ctx.lineTo(x, 312);
    ctx.stroke();
  }
  for (let y = 126; y < 312; y += 28) {
    ctx.beginPath();
    ctx.moveTo(114, y);
    ctx.lineTo(W - 114, y);
    ctx.stroke();
  }

  // Accent security band & stencil label
  ctx.fillStyle = '#11171c';
  ctx.fillRect(36, 398, W - 72, 52);
  ctx.fillStyle = accent;
  ctx.fillRect(36, 398, 18, 52);
  ctx.font = 'bold 24px monospace';
  ctx.textAlign = 'center';
  ctx.textBaseline = 'middle';
  ctx.fillText(lockLevel > 0 ? `SVY-${lockLevel} // KİLİTLİ` : title.slice(0, 18), W * 0.52, 424);

  // Hazard stripe kickplate at bottom
  ctx.fillStyle = '#c88c1e';
  ctx.fillRect(24, H - 150, W - 48, 86);
  ctx.fillStyle = '#14191e';
  for (let x = -60; x < W + 60; x += 64) {
    ctx.beginPath();
    ctx.moveTo(x, H - 150);
    ctx.lineTo(x + 32, H - 150);
    ctx.lineTo(x + 4, H - 64);
    ctx.lineTo(x - 28, H - 64);
    ctx.closePath();
    ctx.fill();
  }

  // Bolts & grime
  for (let y = 32; y < H - 24; y += 92) {
    [24, W - 24].forEach((bx) => {
      ctx.fillStyle = '#6c7e8c';
      ctx.beginPath();
      ctx.arc(bx, y, 7, 0, Math.PI * 2);
      ctx.fill();
    });
  }

  // Scratch marks
  ctx.strokeStyle = 'rgba(200, 215, 225, 0.16)';
  ctx.lineWidth = 2;
  for (let i = 0; i < 9; i++) {
    const sy = 500 + i * 26;
    ctx.beginPath();
    ctx.moveTo(110 + Math.random() * 40, sy);
    ctx.lineTo(290 + Math.random() * 110, sy + (Math.random() - 0.5) * 18);
    ctx.stroke();
  }

  const tex = new THREE.CanvasTexture(c);
  tex.anisotropy = 16;
  tex.colorSpace = THREE.SRGBColorSpace;
  return tex;
}

export function createDoorNormalTexture() {
  const W = 256;
  const H = 512;
  const hc = makeCanvas(W, H);
  const ctx = hc.getContext('2d');
  ctx.fillStyle = '#808080';
  ctx.fillRect(0, 0, W, H);
  ctx.strokeStyle = '#303030';
  ctx.lineWidth = 12;
  ctx.strokeRect(6, 6, W - 12, H - 12);
  ctx.fillStyle = '#525252';
  ctx.fillRect(18, 24, W - 36, 170);
  ctx.fillRect(18, 230, W - 36, 195);
  ctx.fillStyle = '#d8d8d8';
  for (let y = 16; y < H - 12; y += 46) {
    [12, W - 12].forEach((bx) => {
      ctx.beginPath();
      ctx.arc(bx, y, 4, 0, Math.PI * 2);
      ctx.fill();
    });
  }
  const tex = heightToNormalTexture(hc, 3.6, 1, 1);
  tex.anisotropy = 16;
  return tex;
}

export function createKeycardTexture(level = 1, accent = '#29b6f6') {
  const c = makeCanvas(256, 160);
  const ctx = c.getContext('2d');
  ctx.fillStyle = '#0f1720';
  ctx.fillRect(0, 0, 256, 160);
  ctx.fillStyle = accent;
  ctx.fillRect(0, 0, 256, 36);
  ctx.fillRect(0, 128, 256, 14);

  // Gold chip
  ctx.fillStyle = '#f5c542';
  ctx.fillRect(24, 58, 42, 32);
  ctx.strokeStyle = '#8b6d16';
  ctx.lineWidth = 2;
  ctx.strokeRect(24, 58, 42, 32);

  ctx.fillStyle = '#091016';
  ctx.font = 'bold 20px monospace';
  ctx.textAlign = 'left';
  ctx.fillText(`FREKANS-0 // SVY-${level}`, 14, 24);

  ctx.fillStyle = '#e6ecef';
  ctx.font = 'bold 24px monospace';
  ctx.fillText(level === 1 ? 'MAVİ ERİŞİM' : 'KIRMIZI YETKİ', 78, 80);
  ctx.fillStyle = accent;
  ctx.font = 'bold 16px monospace';
  ctx.fillText(level === 1 ? 'MORG SEKTÖRÜ' : 'JENERATÖR ÇEKİRDEĞİ', 78, 108);

  const tex = new THREE.CanvasTexture(c);
  tex.colorSpace = THREE.SRGBColorSpace;
  return tex;
}

export function createGraffitiTexture(mainText, subText = '', isUv = false) {
  const c = makeCanvas(512, 256);
  const ctx = c.getContext('2d');
  ctx.clearRect(0, 0, 512, 256);

  if (isUv) {
    ctx.strokeStyle = 'rgba(130, 255, 210, 0.9)';
    ctx.lineWidth = 4;
    ctx.strokeRect(16, 16, 480, 224);
    ctx.fillStyle = '#a8ffe0';
    ctx.font = 'bold 42px monospace';
    ctx.textAlign = 'center';
    ctx.fillText(mainText, 256, 112);
    if (subText) {
      ctx.fillStyle = '#c89eff';
      ctx.font = 'bold 28px monospace';
      ctx.fillText(subText, 256, 178);
    }
  } else {
    // Dried blood streaks + frantic warning text
    for (let i = 0; i < 8; i++) {
      const gx = 60 + Math.random() * 390;
      ctx.fillStyle = 'rgba(120, 12, 16, 0.48)';
      ctx.fillRect(gx, 40, 6 + Math.random() * 10, 80 + Math.random() * 110);
    }
    ctx.fillStyle = 'rgba(165, 18, 22, 0.92)';
    ctx.font = 'bold 44px monospace';
    ctx.textAlign = 'center';
    ctx.fillText(mainText, 256, 116);
    if (subText) {
      ctx.fillStyle = 'rgba(210, 45, 45, 0.85)';
      ctx.font = 'bold 26px monospace';
      ctx.fillText(subText, 256, 176);
    }
  }

  const tex = new THREE.CanvasTexture(c);
  tex.colorSpace = THREE.SRGBColorSpace;
  return tex;
}

export function createSparkSpriteTexture() {
  const c = makeCanvas(64, 64);
  const ctx = c.getContext('2d');
  const g = ctx.createRadialGradient(32, 32, 1, 32, 32, 30);
  g.addColorStop(0.0, 'rgba(255, 255, 240, 1.0)');
  g.addColorStop(0.3, 'rgba(255, 215, 120, 0.85)');
  g.addColorStop(0.7, 'rgba(255, 120, 30, 0.25)');
  g.addColorStop(1.0, 'rgba(0, 0, 0, 0.0)');
  ctx.fillStyle = g;
  ctx.fillRect(0, 0, 64, 64);
  const tex = new THREE.CanvasTexture(c);
  tex.colorSpace = THREE.SRGBColorSpace;
  return tex;
}
