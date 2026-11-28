import * as THREE from 'https://frekans0.local/vendor/three.module.js';
import {
  createDoorNormalTexture,
  createDoorTexture,
  createGraffitiTexture,
  createKeycardTexture,
  createLightHaloTexture,
  createNoteTexture,
  createProceduralTextures,
  createRoomSignTexture,
  createTerminalScreenTexture,
} from './textures.js';

export const CELL_SIZE = 2.8;
export const WALL_HEIGHT = 4.6;
export const GRID_CENTER_X = 10.5;
export const GRID_CENTER_Z = 10.0;

// 22x21 Spacious Quarantine Station with a massive 22m x 17m Starting Atrium Hall
export const STATION_GRID = [
  [1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1],
  [1, 2, 2, 2, 2, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1],
  [1, 2, 2, 1, 2, 0, 1, 0, 0, 1, 0, 1, 0, 0, 1, 0, 1, 0, 0, 0, 0, 1],
  [1, 2, 2, 2, 2, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1, 0, 0, 1],
  [1, 2, 2, 2, 2, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1],
  [1, 0, 0, 1, 0, 0, 1, 0, 0, 1, 0, 1, 0, 0, 1, 0, 1, 0, 0, 0, 0, 1],
  [1, 0, 0, 0, 0, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1],
  [1, 1, 1, 1, 0, 0, 1, 0, 1, 1, 1, 1, 0, 0, 1, 1, 1, 1, 0, 0, 1, 1],
  [1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1],
  [1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1],
  [1, 1, 1, 0, 0, 1, 1, 1, 1, 1, 0, 0, 1, 1, 1, 1, 1, 0, 0, 1, 1, 1],
  [1, 0, 0, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0, 1],
  [1, 0, 1, 0, 0, 1, 0, 1, 0, 1, 0, 0, 1, 0, 1, 0, 0, 1, 0, 0, 0, 1],
  [1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1],
  [1, 0, 1, 0, 0, 1, 0, 1, 0, 1, 0, 0, 1, 0, 1, 0, 0, 1, 0, 0, 0, 1],
  [1, 0, 0, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0, 1],
  [1, 1, 1, 0, 0, 1, 1, 1, 1, 1, 0, 0, 1, 1, 1, 1, 1, 0, 0, 1, 1, 1],
  [1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1],
  [1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 3, 3, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1],
  [1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 0, 0, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1],
  [1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1],
];

export function mulberry32(seed) {
  let a = seed >>> 0;
  return function () {
    let t = (a += 0x6d2b79f5);
    t = Math.imul(t ^ (t >>> 15), t | 1);
    t ^= t + Math.imul(t ^ (t >>> 7), t | 61);
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}

export function gridToWorld(gx, gz) {
  return {
    x: (gx - GRID_CENTER_X) * CELL_SIZE,
    z: (gz - GRID_CENTER_Z) * CELL_SIZE,
  };
}

export function worldToGrid(x, z) {
  return {
    gx: Math.round(x / CELL_SIZE + GRID_CENTER_X),
    gz: Math.round(z / CELL_SIZE + GRID_CENTER_Z),
  };
}

export function getRoomNameAt(gx, gz) {
  if (gx >= 1 && gx <= 8 && gz >= 1 && gz <= 6) return 'Ana Karantina Holü';
  if (gx >= 10 && gx <= 15 && gz >= 1 && gz <= 6) return 'Karantina Koğuşu';
  if (gx >= 17 && gx <= 20 && gz >= 1 && gz <= 6) return 'Morg';
  if (gz >= 8 && gz <= 9) return 'Merkez Koridor';
  if (gx >= 1 && gx <= 6 && gz >= 11 && gz <= 15) return 'Tıbbi Laboratuvar';
  if (gx >= 8 && gx <= 13 && gz >= 11 && gz <= 15) return 'Sunucu Salonu';
  if (gx >= 15 && gx <= 20 && gz >= 11 && gz <= 15) return 'Jeneratör Türbin Holü';
  if (gz >= 18) return 'Tahliye Hangarı';
  return 'Güney Tahliye Koridoru';
}

export function isWallCell(gx, gz, airlockOpen = false) {
  if (gz < 0 || gz >= STATION_GRID.length || gx < 0 || gx >= STATION_GRID[0].length) {
    return true;
  }
  const cell = STATION_GRID[gz][gx];
  if (cell === 1) return true;
  if (cell === 3 && !airlockOpen) return true;
  return false;
}

export function isSafeZoneCell(gx, gz) {
  if (gz < 0 || gz >= STATION_GRID.length || gx < 0 || gx >= STATION_GRID[0].length) {
    return false;
  }
  return STATION_GRID[gz][gx] === 2;
}

function testBoxCollision(lx, lz, radius, minX, maxX, minZ, maxZ) {
  const cx = Math.max(minX, Math.min(lx, maxX));
  const cz = Math.max(minZ, Math.min(lz, maxZ));
  const dx = lx - cx;
  const dz = lz - cz;
  return dx * dx + dz * dz < radius * radius;
}

export function checkCollision(x, z, radius, airlockOpen = false, doors = null) {
  const minGx = Math.floor((x - radius) / CELL_SIZE + GRID_CENTER_X);
  const maxGx = Math.ceil((x + radius) / CELL_SIZE + GRID_CENTER_X);
  const minGz = Math.floor((z - radius) / CELL_SIZE + GRID_CENTER_Z);
  const maxGz = Math.ceil((z + radius) / CELL_SIZE + GRID_CENTER_Z);

  for (let gz = minGz; gz <= maxGz; gz++) {
    for (let gx = minGx; gx <= maxGx; gx++) {
      if (!isWallCell(gx, gz, airlockOpen)) continue;
      const center = gridToWorld(gx, gz);
      const half = CELL_SIZE * 0.5;
      if (
        testBoxCollision(
          x,
          z,
          radius,
          center.x - half,
          center.x + half,
          center.z - half,
          center.z + half
        )
      ) {
        return true;
      }
    }
  }

  if (doors && doors.length > 0) {
    for (const d of doors) {
      const dx = x - d.x;
      const dz = z - d.z;
      if (dx * dx + dz * dz > 11.5) continue;
      const cos = Math.cos(-d.rotY);
      const sin = Math.sin(-d.rotY);
      const lx = dx * cos - dz * sin;
      const lz = dx * sin + dz * cos;
      // Steel frame bulkhead jambs on both sides are always solid
      if (testBoxCollision(lx, lz, radius, -2.8, -1.42, -0.32, 0.32)) return true;
      if (testBoxCollision(lx, lz, radius, 1.42, 2.8, -0.32, 0.32)) return true;
      // Hinged door leaves block center passage until swung wide open
      if (d.openProgress < 0.72 && testBoxCollision(lx, lz, radius, -1.42, 1.42, -0.15, 0.15)) {
        return true;
      }
    }
  }
  return false;
}

export function hasLineOfSight(x1, z1, x2, z2, doors = null) {
  const dist = Math.hypot(x2 - x1, z2 - z1);
  const steps = Math.max(2, Math.ceil(dist / 0.45));
  for (let i = 1; i < steps; i++) {
    const t = i / steps;
    const x = x1 + (x2 - x1) * t;
    const z = z1 + (z2 - z1) * t;
    const { gx, gz } = worldToGrid(x, z);
    if (isWallCell(gx, gz, false)) return false;
    if (doors && doors.length > 0) {
      for (const d of doors) {
        const dx = x - d.x;
        const dz = z - d.z;
        if (dx * dx + dz * dz > 10.5) continue;
        const cos = Math.cos(-d.rotY);
        const sin = Math.sin(-d.rotY);
        const lx = dx * cos - dz * sin;
        const lz = dx * sin + dz * cos;
        if (Math.abs(lz) < 0.32) {
          if (Math.abs(lx) >= 1.42 && Math.abs(lx) <= 2.8) return false;
          if (d.openProgress < 0.65 && Math.abs(lx) < 1.42) return false;
        }
      }
    }
  }
  return true;
}

export function findNextStepBFS(startGx, startGz, targetGx, targetGz, doors = null) {
  if (startGx === targetGx && startGz === targetGz) return { gx: targetGx, gz: targetGz };
  const rows = STATION_GRID.length;
  const cols = STATION_GRID[0].length;
  const visited = Array.from({ length: rows }, () => Array(cols).fill(false));
  const parent = Array.from({ length: rows }, () => Array(cols).fill(null));

  let lockedCells = null;
  if (doors && doors.length > 0) {
    lockedCells = new Set();
    for (const d of doors) {
      if (!d.unlocked && d.gridCells) {
        for (const [cgx, cgz] of d.gridCells) {
          lockedCells.add(`${cgx},${cgz}`);
        }
      }
    }
  }

  const queue = [{ gx: startGx, gz: startGz }];
  visited[startGz][startGx] = true;

  const dirs = [
    [1, 0],
    [-1, 0],
    [0, 1],
    [0, -1],
  ];

  let found = false;
  while (queue.length > 0) {
    const cur = queue.shift();
    if (cur.gx === targetGx && cur.gz === targetGz) {
      found = true;
      break;
    }
    for (const [dx, dz] of dirs) {
      const nx = cur.gx + dx;
      const nz = cur.gz + dz;
      if (nx < 0 || nx >= cols || nz < 0 || nz >= rows) continue;
      if (visited[nz][nx] || isWallCell(nx, nz, false)) continue;
      if (
        lockedCells &&
        !(nx === targetGx && nz === targetGz) &&
        lockedCells.has(`${nx},${nz}`)
      ) {
        continue;
      }
      visited[nz][nx] = true;
      parent[nz][nx] = cur;
      queue.push({ gx: nx, gz: nz });
    }
  }

  if (!found) return null;
  let step = { gx: targetGx, gz: targetGz };
  while (parent[step.gz][step.gx]) {
    const p = parent[step.gz][step.gx];
    if (p.gx === startGx && p.gz === startGz) return step;
    step = p;
  }
  return step;
}

export function buildQuarantineStation(scene, seed) {
  const rng = mulberry32(seed);
  const {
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
    allTextures,
  } = createProceduralTextures();

  const group = new THREE.Group();
  scene.add(group);

  // 1. PBR Wet Reflective Concrete Floor + Normal Map + Floor Decals
  const totalW = 22 * CELL_SIZE;
  const totalH = 21 * CELL_SIZE;
  const floorGeo = new THREE.PlaneGeometry(totalW, totalH);
  const floorMat = new THREE.MeshStandardMaterial({
    map: floorTex,
    normalMap: floorNormalTex,
    normalScale: new THREE.Vector2(1.45, 1.45),
    roughnessMap: floorRoughTex,
    roughness: 0.72,
    metalness: 0.30,
    envMapIntensity: 1.28,
  });
  const floor = new THREE.Mesh(floorGeo, floorMat);
  floor.rotation.x = -Math.PI / 2;
  floor.receiveShadow = true;
  group.add(floor);

  const stainGeo = new THREE.PlaneGeometry(2.4, 2.4);
  const stainMat = new THREE.MeshBasicMaterial({
    map: stainTex,
    transparent: true,
    opacity: 0.88,
    depthWrite: false,
  });
  [[11, 3], [19, 3], [8, 8], [3, 13], [10.5, 17]].forEach(([gx, gz]) => {
    const sp = gridToWorld(gx, gz);
    const decal = new THREE.Mesh(stainGeo, stainMat);
    decal.rotation.x = -Math.PI / 2;
    decal.rotation.z = rng() * Math.PI * 2;
    decal.position.set(sp.x, 0.015, sp.z);
    group.add(decal);
  });

  // Subtle wet condensation puddles catching flashlight & overhead reflections
  const puddleMat = new THREE.MeshStandardMaterial({
    color: 0x0b141a,
    roughness: 0.08,
    metalness: 0.72,
    envMapIntensity: 1.9,
    transparent: true,
    opacity: 0.58,
  });
  [[5.5, 3.8], [9.5, 8.5], [14.5, 8.6], [4.2, 13.5], [16.5, 13.8], [10.5, 16.5]].forEach(([gx, gz], idx) => {
    const pp = gridToWorld(gx, gz);
    const puddle = new THREE.Mesh(new THREE.CircleGeometry(1.1 + (idx % 3) * 0.35, 18), puddleMat);
    puddle.rotation.x = -Math.PI / 2;
    puddle.scale.set(1.3, 0.85, 1);
    puddle.rotation.z = idx * 1.1;
    puddle.position.set(pp.x, 0.01, pp.z);
    puddle.receiveShadow = true;
    group.add(puddle);
  });

  // 2. Coffered Steel Ceiling with Normal Map
  const ceilMat = new THREE.MeshStandardMaterial({
    map: ceilTex,
    normalMap: ceilNormalTex,
    normalScale: new THREE.Vector2(1.15, 1.15),
    roughness: 0.68,
    metalness: 0.45,
    envMapIntensity: 0.9,
  });
  const ceiling = new THREE.Mesh(floorGeo, ceilMat);
  ceiling.rotation.x = Math.PI / 2;
  ceiling.position.y = WALL_HEIGHT;
  group.add(ceiling);

  // 3. Riveted Bunker Walls & Double-Wide Blast Airlock Gate
  const wallGeo = new THREE.BoxGeometry(CELL_SIZE, WALL_HEIGHT, CELL_SIZE);
  const wallMat = new THREE.MeshStandardMaterial({
    map: wallTex,
    normalMap: wallNormalTex,
    normalScale: new THREE.Vector2(1.55, 1.55),
    roughnessMap: wallRoughTex,
    roughness: 0.70,
    metalness: 0.42,
    envMapIntensity: 0.98,
  });

  const airlockMeshes = [];
  let airlockPos = gridToWorld(10.5, 18);

  for (let gz = 0; gz < STATION_GRID.length; gz++) {
    for (let gx = 0; gx < STATION_GRID[gz].length; gx++) {
      const cell = STATION_GRID[gz][gx];
      const pos = gridToWorld(gx, gz);
      if (cell === 1) {
        const mesh = new THREE.Mesh(wallGeo, wallMat);
        mesh.position.set(pos.x, WALL_HEIGHT * 0.5, pos.z);
        mesh.castShadow = true;
        mesh.receiveShadow = true;
        group.add(mesh);
      } else if (cell === 3) {
        const doorGeo = new THREE.BoxGeometry(CELL_SIZE, WALL_HEIGHT, 0.5);
        const doorMat = new THREE.MeshStandardMaterial({
          color: 0x5c1f1f,
          roughness: 0.28,
          metalness: 0.85,
          emissive: 0x701414,
          emissiveIntensity: 1.15,
        });
        const doorMesh = new THREE.Mesh(doorGeo, doorMat);
        doorMesh.position.set(pos.x, WALL_HEIGHT * 0.5, pos.z);
        doorMesh.castShadow = true;
        group.add(doorMesh);
        airlockMeshes.push(doorMesh);
      }
    }
  }

  // 4. Vaulted Steel I-Beam Roof Trusses & Exposed Overhead Conduits across Atrium & Spine
  const beamMat = new THREE.MeshStandardMaterial({
    color: 0x394752,
    metalness: 0.85,
    roughness: 0.28,
    envMapIntensity: 1.15,
  });
  const trussGeo = new THREE.BoxGeometry(totalW - 6, 0.34, 0.32);
  [2, 4, 6, 8.5, 13, 17].forEach((gz) => {
    const p = gridToWorld(10.5, gz);
    const truss = new THREE.Mesh(trussGeo, beamMat);
    truss.position.set(0, WALL_HEIGHT - 0.17, p.z);
    truss.castShadow = true;
    truss.receiveShadow = true;
    group.add(truss);
  });

  const pipeGeo = new THREE.CylinderGeometry(0.11, 0.11, totalW - 6, 10);
  pipeGeo.rotateZ(Math.PI / 2);
  [-1, 1].forEach((offsetSign) => {
    const p8 = gridToWorld(10.5, 8.5);
    const pipe = new THREE.Mesh(pipeGeo, beamMat);
    pipe.position.set(0, WALL_HEIGHT - 0.45, p8.z + offsetSign * 0.9);
    pipe.castShadow = true;
    group.add(pipe);
  });

  // 5. Realistic Suspended Industrial Troffer Fixtures & Caged Wall Bulkhead Lamps
  const haloTex = createLightHaloTexture();
  const fixtureMetalMat = new THREE.MeshStandardMaterial({
    color: 0x1e262d,
    metalness: 0.86,
    roughness: 0.28,
  });
  const rodMat = new THREE.MeshStandardMaterial({
    color: 0x455460,
    metalness: 0.88,
    roughness: 0.25,
  });

  // Shared geometries for sleek suspended dual-tube troffers
  const canopyGeo = new THREE.BoxGeometry(0.28, 0.06, 0.92);
  const rodGeo = new THREE.CylinderGeometry(0.02, 0.02, 0.44, 6);
  const hoodSpineGeo = new THREE.BoxGeometry(1.66, 0.06, 0.44);
  const hoodSkirtGeo = new THREE.BoxGeometry(1.66, 0.14, 0.035);
  const endCapGeo = new THREE.BoxGeometry(0.07, 0.16, 0.46);
  const grilleBarGeo = new THREE.BoxGeometry(0.025, 0.025, 0.42);
  const tubeGeo = new THREE.CylinderGeometry(0.032, 0.032, 1.5, 10);
  tubeGeo.rotateZ(Math.PI / 2);

  const roomLights = [
    { gx: 4.5, gz: 3.5, color: 0x7effbe, intensity: 7.4, dist: 21, flicker: false, rotY: 0 }, // Ana Karantina Holü
    { gx: 7.5, gz: 4.0, color: 0x9ad8eb, intensity: 5.0, dist: 16, flicker: true, rotY: Math.PI / 2 },  // Hol Doğu Kemeri
    { gx: 12.5, gz: 3.0, color: 0xb0d8eb, intensity: 4.6, dist: 16, flicker: true, rotY: 0 }, // Karantina Koğuşu
    { gx: 18.8, gz: 3.5, color: 0x78c4ff, intensity: 4.8, dist: 15, flicker: false, rotY: Math.PI / 2 },// Morg
    { gx: 4.5, gz: 8.5, color: 0xd4e8f0, intensity: 4.2, dist: 15, flicker: true, rotY: 0 },  // Merkez Koridor Batı
    { gx: 11.0, gz: 8.5, color: 0xd4e8f0, intensity: 4.2, dist: 15, flicker: false, rotY: 0 },// Merkez Koridor Orta
    { gx: 17.5, gz: 8.5, color: 0xffb76b, intensity: 4.0, dist: 15, flicker: true, rotY: 0 }, // Merkez Koridor Doğu
    { gx: 3.5, gz: 13.0, color: 0x6effb2, intensity: 4.9, dist: 15, flicker: false, rotY: Math.PI / 2 },// Tıbbi Lab
    { gx: 10.5, gz: 13.0, color: 0x78dcff, intensity: 4.8, dist: 15, flicker: false, rotY: 0 },// Sunucu Salonu
    { gx: 17.5, gz: 13.0, color: 0xffb347, intensity: 5.2, dist: 16, flicker: false, rotY: Math.PI / 2 },// Jeneratör Türbin Holü
    { gx: 10.5, gz: 17.0, color: 0xff5e52, intensity: 5.0, dist: 15, flicker: true, rotY: 0 }, // Tahliye Kapısı Önü
    { gx: 10.5, gz: 19.0, color: 0x45ff94, intensity: 5.4, dist: 12, flicker: false, rotY: 0 },// Tahliye Hangarı
  ];

  const flickeringLights = [];

  roomLights.forEach((cfg, idx) => {
    const p = gridToWorld(cfg.gx, cfg.gz);

    const mountGroup = new THREE.Group();
    mountGroup.position.set(p.x, WALL_HEIGHT, p.z);
    mountGroup.rotation.y = cfg.rotY || 0;

    // Ceiling anchor canopy + dual suspension rods
    const canopy = new THREE.Mesh(canopyGeo, fixtureMetalMat);
    canopy.position.y = -0.03;
    const rodL = new THREE.Mesh(rodGeo, rodMat);
    rodL.position.set(-0.62, -0.22, 0);
    const rodR = new THREE.Mesh(rodGeo, rodMat);
    rodR.position.set(0.62, -0.22, 0);
    mountGroup.add(canopy, rodL, rodR);

    // Suspended hood assembly (broken/flickering fixtures hang slightly askew)
    const hoodGroup = new THREE.Group();
    hoodGroup.position.set(0, -0.44, 0);
    if (cfg.flicker) {
      hoodGroup.rotation.z = idx % 2 === 0 ? 0.068 : -0.058;
    }

    const spine = new THREE.Mesh(hoodSpineGeo, fixtureMetalMat);
    spine.position.y = 0.04;
    const skirtF = new THREE.Mesh(hoodSkirtGeo, fixtureMetalMat);
    skirtF.position.set(0, -0.02, 0.24);
    skirtF.rotation.x = -0.44;
    const skirtB = new THREE.Mesh(hoodSkirtGeo, fixtureMetalMat);
    skirtB.position.set(0, -0.02, -0.24);
    skirtB.rotation.x = 0.44;
    const capL = new THREE.Mesh(endCapGeo, fixtureMetalMat);
    capL.position.set(-0.80, -0.02, 0);
    const capR = new THREE.Mesh(endCapGeo, fixtureMetalMat);
    capR.position.set(0.80, -0.02, 0);
    hoodGroup.add(spine, skirtF, skirtB, capL, capR);

    // Protective metal cross-bars beneath tubes
    [-0.45, -0.15, 0.15, 0.45].forEach((bx) => {
      const bar = new THREE.Mesh(grilleBarGeo, rodMat);
      bar.position.set(bx, -0.085, 0);
      hoodGroup.add(bar);
    });

    // Twin fluorescent glass tubes inside reflector hood
    const tubeMatA = new THREE.MeshStandardMaterial({
      color: 0xffffff,
      emissive: cfg.color,
      emissiveIntensity: 2.1,
      roughness: 0.18,
      metalness: 0.05,
      toneMapped: false,
    });
    const tubeA = new THREE.Mesh(tubeGeo, tubeMatA);
    tubeA.position.set(0, -0.035, 0.09);

    const tubeMatB = cfg.flicker
      ? new THREE.MeshStandardMaterial({
          color: 0x3b444b,
          emissive: cfg.color,
          emissiveIntensity: 0.22,
          roughness: 0.35,
        })
      : tubeMatA;
    const tubeB = new THREE.Mesh(tubeGeo, tubeMatB);
    tubeB.position.set(0, -0.035, -0.09);
    hoodGroup.add(tubeA, tubeB);

    mountGroup.add(hoodGroup);
    group.add(mountGroup);

    // Compact optical glow sprite hugging the ceiling fixture (no floor-to-ceiling plastic cones!)
    const haloMat = new THREE.SpriteMaterial({
      map: haloTex,
      color: cfg.color,
      transparent: true,
      opacity: 0.42,
      depthWrite: false,
      blending: THREE.AdditiveBlending,
    });
    const halo = new THREE.Sprite(haloMat);
    halo.position.set(p.x, WALL_HEIGHT - 0.50, p.z);
    halo.scale.set(2.9, 1.25, 1);
    group.add(halo);

    // Physical PointLight casting specular reflections across wet floor & walls
    const pl = new THREE.PointLight(cfg.color, cfg.intensity, cfg.dist, 1.4);
    pl.position.set(p.x, WALL_HEIGHT - 0.62, p.z);
    group.add(pl);

    if (cfg.flicker) {
      flickeringLights.push({
        light: pl,
        tube: tubeA,
        halo,
        baseIntensity: cfg.intensity,
        phase: idx * 2.17,
      });
    }
  });

  // Soft Fresnel Volumetric Light Shafts beneath key non-broken ceiling fixtures
  const lightShafts = [];
  const shaftGeo = new THREE.CylinderGeometry(0.45, 1.35, 2.9, 18, 1, true);
  roomLights.forEach((cfg, idx) => {
    if (idx % 2 !== 0 && cfg.flicker) return;
    const p = gridToWorld(cfg.gx, cfg.gz);
    const shaftMat = new THREE.ShaderMaterial({
      uniforms: {
        uColor: { value: new THREE.Color(cfg.color) },
        uOpacity: { value: 0.042 },
      },
      vertexShader: `
        varying vec3 vNormalView;
        varying vec3 vViewPos;
        varying float vY;
        void main() {
          vY = clamp((position.y + 1.45) / 2.9, 0.0, 1.0);
          vNormalView = normalize(normalMatrix * normal);
          vec4 mvPos = modelViewMatrix * vec4(position, 1.0);
          vViewPos = mvPos.xyz;
          gl_Position = projectionMatrix * mvPos;
        }
      `,
      fragmentShader: `
        uniform vec3 uColor;
        uniform float uOpacity;
        varying vec3 vNormalView;
        varying vec3 vViewPos;
        varying float vY;
        void main() {
          float ndotv = abs(dot(normalize(vNormalView), normalize(-vViewPos)));
          float fresnel = pow(ndotv, 2.8);
          float topFade = smoothstep(1.0, 0.82, vY);
          float botFade = pow(vY, 1.4);
          gl_FragColor = vec4(uColor, uOpacity * fresnel * topFade * botFade);
        }
      `,
      transparent: true,
      depthWrite: false,
      side: THREE.DoubleSide,
      blending: THREE.AdditiveBlending,
    });
    const shaft = new THREE.Mesh(shaftGeo, shaftMat);
    shaft.position.set(p.x, WALL_HEIGHT - 1.98, p.z);
    group.add(shaft);
    lightShafts.push(shaft);
  });

  // Wall-Mounted Caged Emergency Bulkhead Sconces (at key halls, generator & blast gate)
  const bulkheadBaseGeo = new THREE.BoxGeometry(0.32, 0.46, 0.08);
  const bulkheadDomeGeo = new THREE.SphereGeometry(0.13, 12, 10);
  const bulkheadCageGeo = new THREE.TorusGeometry(0.14, 0.014, 6, 14);

  const bulkheads = [
    // Ana Karantina Holü North Wall
    { x: gridToWorld(4, 0).x, y: 2.65, z: gridToWorld(4, 0).z + CELL_SIZE * 0.5 + 0.04, rotY: 0, color: 0x39ff88, intensity: 2.6, flicker: false },
    // Karantina Koğuşu North Wall
    { x: gridToWorld(12, 0).x, y: 2.65, z: gridToWorld(12, 0).z + CELL_SIZE * 0.5 + 0.04, rotY: 0, color: 0xffb74d, intensity: 2.2, flicker: true },
    // Morg North Wall
    { x: gridToWorld(19, 0).x, y: 2.65, z: gridToWorld(19, 0).z + CELL_SIZE * 0.5 + 0.04, rotY: 0, color: 0x64b5f6, intensity: 2.3, flicker: false },
    // Merkez Koridor West Wall
    { x: gridToWorld(0, 8.5).x + CELL_SIZE * 0.5 + 0.04, y: 2.65, z: gridToWorld(0, 8.5).z, rotY: Math.PI / 2, color: 0xffa726, intensity: 2.5, flicker: false },
    // Jeneratör Holü East Wall
    { x: gridToWorld(21, 13).x - CELL_SIZE * 0.5 - 0.04, y: 2.65, z: gridToWorld(21, 13).z, rotY: -Math.PI / 2, color: 0xffb300, intensity: 2.8, flicker: false },
    // Twin Crimson Bulkhead Sconces flanking Tahliye Hangarı Blast Gate
    { x: gridToWorld(9, 18).x, y: 2.75, z: gridToWorld(9, 18).z - CELL_SIZE * 0.5 - 0.04, rotY: Math.PI, color: 0xff3b30, intensity: 3.0, flicker: true },
    { x: gridToWorld(12, 18).x, y: 2.75, z: gridToWorld(12, 18).z - CELL_SIZE * 0.5 - 0.04, rotY: Math.PI, color: 0xff3b30, intensity: 3.0, flicker: true },
  ];

  bulkheads.forEach((bh, idx) => {
    const sconce = new THREE.Group();
    sconce.position.set(bh.x, bh.y, bh.z);
    sconce.rotation.y = bh.rotY;

    const base = new THREE.Mesh(bulkheadBaseGeo, fixtureMetalMat);
    const domeMat = new THREE.MeshStandardMaterial({
      color: 0xffffff,
      emissive: bh.color,
      emissiveIntensity: 1.9,
      roughness: 0.22,
      toneMapped: false,
    });
    const dome = new THREE.Mesh(bulkheadDomeGeo, domeMat);
    dome.scale.set(0.85, 1.35, 0.55);
    dome.position.z = 0.05;

    const cageV = new THREE.Mesh(bulkheadCageGeo, rodMat);
    cageV.scale.set(0.9, 1.38, 1);
    cageV.position.z = 0.08;
    const cageH = new THREE.Mesh(bulkheadCageGeo, rodMat);
    cageH.rotation.x = Math.PI / 2;
    cageH.scale.set(0.9, 0.7, 1);
    cageH.position.z = 0.06;

    sconce.add(base, dome, cageV, cageH);
    group.add(sconce);

    const fwdX = Math.sin(bh.rotY);
    const fwdZ = Math.cos(bh.rotY);

    const bhHalo = new THREE.Sprite(
      new THREE.SpriteMaterial({
        map: haloTex,
        color: bh.color,
        transparent: true,
        opacity: 0.48,
        depthWrite: false,
        blending: THREE.AdditiveBlending,
      })
    );
    bhHalo.position.set(bh.x + fwdX * 0.16, bh.y, bh.z + fwdZ * 0.16);
    bhHalo.scale.set(1.15, 1.35, 1);
    group.add(bhHalo);

    const bhLight = new THREE.PointLight(bh.color, bh.intensity, 8.5, 1.6);
    bhLight.position.set(bh.x + fwdX * 0.35, bh.y, bh.z + fwdZ * 0.35);
    group.add(bhLight);

    if (bh.flicker) {
      flickeringLights.push({
        light: bhLight,
        tube: dome,
        halo: bhHalo,
        baseIntensity: bh.intensity,
        phase: idx * 3.1 + 1.4,
      });
    }
  });

  // Rotating Red Emergency Alarm Beacons with physical strobe housings
  const alarmBeacons = [];
  [[10.5, 8.5], [10.5, 17]].forEach(([gx, gz]) => {
    const p = gridToWorld(gx, gz);
    const housing = new THREE.Mesh(
      new THREE.CylinderGeometry(0.14, 0.18, 0.12, 12),
      fixtureMetalMat
    );
    housing.position.set(p.x, WALL_HEIGHT - 0.06, p.z);
    const beaconDome = new THREE.Mesh(
      new THREE.SphereGeometry(0.12, 10, 8),
      new THREE.MeshStandardMaterial({
        color: 0x3b0808,
        emissive: 0xff1e1e,
        emissiveIntensity: 0.35,
        roughness: 0.15,
      })
    );
    beaconDome.position.set(p.x, WALL_HEIGHT - 0.16, p.z);
    group.add(housing, beaconDome);

    const spot = new THREE.SpotLight(0xff2020, 0, 18, Math.PI / 4, 0.5);
    spot.position.set(p.x, WALL_HEIGHT - 0.3, p.z);
    const target = new THREE.Object3D();
    target.position.set(p.x + 5, 0.5, p.z);
    group.add(spot, target);
    spot.target = target;
    alarmBeacons.push({ spot, target, dome: beaconDome, cx: p.x, cz: p.z });
  });

  // 6. Overhead Illuminated Room Signage Plaques (toneMapped: false so they bloom softly!)
  const signs = [
    { gx: 9, gz: 3.5, title: 'KARANTİNA KOĞUŞU', accent: '#39ff88', rotY: -Math.PI / 2 },
    { gx: 16, gz: 3.5, title: 'MORG // -04°C', accent: '#70b8ff', rotY: -Math.PI / 2 },
    { gx: 3.5, gz: 10, title: 'TIBBİ LAB', accent: '#39ff88', rotY: 0 },
    { gx: 10.5, gz: 10, title: 'SUNUCU SALONU', accent: '#80d8ff', rotY: 0 },
    { gx: 17.5, gz: 10, title: 'JENERATÖR HOLÜ', accent: '#f5a623', rotY: 0 },
    { gx: 10.5, gz: 17.3, title: 'TAHLİYE HANGARI', accent: '#ff5252', rotY: Math.PI },
  ];
  signs.forEach((s) => {
    const sp = gridToWorld(s.gx, s.gz);
    const signMesh = new THREE.Mesh(
      new THREE.PlaneGeometry(1.9, 0.48),
      new THREE.MeshBasicMaterial({
        map: createRoomSignTexture(s.title, s.accent),
        side: THREE.DoubleSide,
        toneMapped: false,
      })
    );
    signMesh.position.set(sp.x, 3.45, sp.z);
    signMesh.rotation.y = s.rotY;
    group.add(signMesh);
  });

  // 7. Rich Props Across the Spacious Atrium & Rooms
  const steelMat = new THREE.MeshStandardMaterial({
    color: 0x5c6d7a,
    metalness: 0.85,
    roughness: 0.24,
    envMapIntensity: 1.2,
  });
  const sheetMat = new THREE.MeshStandardMaterial({ color: 0x919b96, roughness: 0.85 });

  // Atrium Security Command Desk & Dual CRT Monitors (2, 2.2)
  const secPos = gridToWorld(2, 2);
  const desk = new THREE.Mesh(new THREE.BoxGeometry(1.9, 0.9, 0.85), steelMat);
  desk.position.set(secPos.x, 0.45, secPos.z);
  desk.castShadow = true;
  desk.receiveShadow = true;
  const crt1 = new THREE.Mesh(
    new THREE.BoxGeometry(0.54, 0.4, 0.34),
    new THREE.MeshStandardMaterial({
      color: 0x162026,
      emissive: 0x22cc66,
      emissiveIntensity: 1.2,
    })
  );
  crt1.position.set(secPos.x - 0.38, 1.1, secPos.z);
  crt1.castShadow = true;
  const crt2 = crt1.clone();
  crt2.position.set(secPos.x + 0.38, 1.1, secPos.z);
  crt2.castShadow = true;
  group.add(desk, crt1, crt2);

  // Atrium Decontamination Archway Gate (gx=8.8, gz=3.5)
  const archPos = gridToWorld(8.6, 3.5);
  const archTop = new THREE.Mesh(new THREE.BoxGeometry(0.45, 0.36, 4.6), steelMat);
  archTop.position.set(archPos.x, 3.6, archPos.z);
  archTop.castShadow = true;
  group.add(archTop);

  // Karantina Koğuşu Hospital Beds
  [[12, 1], [15, 1]].forEach(([gx, gz]) => {
    const gp = gridToWorld(gx, gz);
    const bed = new THREE.Group();
    const frame = new THREE.Mesh(new THREE.BoxGeometry(1.8, 0.14, 0.85), steelMat);
    frame.position.y = 0.55;
    frame.castShadow = true;
    frame.receiveShadow = true;
    const mattress = new THREE.Mesh(new THREE.BoxGeometry(1.7, 0.16, 0.78), sheetMat);
    mattress.position.y = 0.7;
    mattress.castShadow = true;
    mattress.receiveShadow = true;
    bed.add(frame, mattress);
    bed.position.set(gp.x, 0, gp.z);
    bed.rotation.y = 0.2;
    group.add(bed);
  });

  // Morgue Steel Autopsy Table
  const morgPos = gridToWorld(19, 3);
  const autopsy = new THREE.Mesh(new THREE.BoxGeometry(2.0, 0.9, 0.95), steelMat);
  autopsy.position.set(morgPos.x, 0.45, morgPos.z);
  autopsy.castShadow = true;
  autopsy.receiveShadow = true;
  group.add(autopsy);

  // Tıbbi Lab Glowing Bio-Containment Tank with Floating Specimen Silhouette
  const tankPos = gridToWorld(1.5, 13);
  const tankGroup = new THREE.Group();
  tankGroup.position.set(tankPos.x - 0.65, 0, tankPos.z);
  const glass = new THREE.Mesh(
    new THREE.CylinderGeometry(0.46, 0.46, 2.7, 18),
    new THREE.MeshPhysicalMaterial({
      color: 0x2ecc71,
      emissive: 0x1e8449,
      emissiveIntensity: 1.0,
      transparent: true,
      opacity: 0.62,
      roughness: 0.12,
      metalness: 0.1,
    })
  );
  glass.position.y = 1.45;
  const specimen = new THREE.Mesh(
    new THREE.CapsuleGeometry(0.16, 0.9, 6, 12),
    new THREE.MeshStandardMaterial({ color: 0x0e2418, roughness: 0.7 })
  );
  specimen.position.y = 1.5;
  tankGroup.add(glass, specimen);
  group.add(tankGroup);

  // Sunucu Salonu Racks + Interactive Main Server Terminal (10, 13)
  const ledMeshes = [];
  [[8, 12], [13, 12]].forEach(([gx, gz], idx) => {
    const sp = gridToWorld(gx, gz);
    const rack = new THREE.Mesh(
      new THREE.BoxGeometry(0.85, 2.6, 0.85),
      new THREE.MeshStandardMaterial({
        color: 0x1e262d,
        metalness: 0.86,
        roughness: 0.26,
        envMapIntensity: 1.15,
      })
    );
    rack.position.set(sp.x, 1.3, sp.z);
    rack.castShadow = true;
    rack.receiveShadow = true;
    group.add(rack);
    const led = new THREE.Mesh(
      new THREE.BoxGeometry(0.52, 0.09, 0.05),
      new THREE.MeshBasicMaterial({
        color: idx === 0 ? 0x39ff88 : 0xe53935,
        toneMapped: false,
      })
    );
    led.position.set(sp.x, 1.95, sp.z + 0.44);
    group.add(led);
    ledMeshes.push(led);
  });

  const termCell = gridToWorld(10.5, 13);
  const termConsole = new THREE.Mesh(
    new THREE.BoxGeometry(1.45, 1.25, 0.68),
    new THREE.MeshStandardMaterial({
      color: 0x24303a,
      metalness: 0.82,
      roughness: 0.28,
      envMapIntensity: 1.1,
    })
  );
  termConsole.position.set(termCell.x, 0.625, termCell.z);
  termConsole.castShadow = true;
  termConsole.receiveShadow = true;
  const serverScreenMesh = new THREE.Mesh(
    new THREE.PlaneGeometry(1.25, 0.62),
    new THREE.MeshBasicMaterial({
      map: createTerminalScreenTexture(false),
      side: THREE.DoubleSide,
      toneMapped: false,
    })
  );
  serverScreenMesh.position.set(termCell.x, 1.56, termCell.z + 0.16);
  group.add(termConsole, serverScreenMesh);

  // Giant Generator Turbine
  const genPos = gridToWorld(16.5, 13);
  const turbine = new THREE.Mesh(new THREE.CylinderGeometry(0.68, 0.68, 2.0, 16), steelMat);
  turbine.rotation.z = Math.PI / 2;
  turbine.position.set(genPos.x, 1.05, genPos.z);
  turbine.castShadow = true;
  turbine.receiveShadow = true;
  group.add(turbine);

  // 8. Hinged Double-Leaf Armored Security Doors & Keycard Locks
  const doorNormalTex = createDoorNormalTexture();
  allTextures.push(doorNormalTex);
  const frameMetalMat = new THREE.MeshStandardMaterial({
    color: 0x222c34,
    metalness: 0.86,
    roughness: 0.28,
    envMapIntensity: 1.15,
  });

  const doorSpecs = [
    {
      id: 'door_ward',
      gx: 9,
      gz: 3.5,
      rotY: Math.PI / 2,
      reqKeycard: 0,
      unlocked: true,
      lockGroup: null,
      title: 'KARANTİNA KOĞUŞU',
      accent: '#39ff88',
      gridCells: [[9, 3], [9, 4]],
    },
    {
      id: 'door_morg_w',
      gx: 16,
      gz: 3.5,
      rotY: Math.PI / 2,
      reqKeycard: 1,
      unlocked: false,
      lockGroup: 'MORG_LV1',
      title: 'MORG // SVY-1',
      accent: '#29b6f6',
      gridCells: [[16, 3], [16, 4]],
    },
    {
      id: 'door_morg_s',
      gx: 18.5,
      gz: 7,
      rotY: 0,
      reqKeycard: 1,
      unlocked: false,
      lockGroup: 'MORG_LV1',
      title: 'MORG // SVY-1',
      accent: '#29b6f6',
      gridCells: [[18, 7], [19, 7]],
    },
    {
      id: 'door_medlab_n',
      gx: 3.5,
      gz: 10,
      rotY: 0,
      reqKeycard: 0,
      unlocked: true,
      lockGroup: null,
      title: 'TIBBİ LAB',
      accent: '#39ff88',
      gridCells: [[3, 10], [4, 10]],
    },
    {
      id: 'door_server_n',
      gx: 10.5,
      gz: 10,
      rotY: 0,
      reqKeycard: 0,
      unlocked: true,
      lockGroup: null,
      title: 'SUNUCU SALONU',
      accent: '#80d8ff',
      gridCells: [[10, 10], [11, 10]],
    },
    {
      id: 'door_gen_n',
      gx: 17.5,
      gz: 10,
      rotY: 0,
      reqKeycard: 2,
      unlocked: false,
      lockGroup: 'GEN_LV2',
      title: 'JENERATÖR // SVY-2',
      accent: '#ff5252',
      gridCells: [[17, 10], [18, 10]],
    },
    {
      id: 'door_gen_s',
      gx: 17.5,
      gz: 16,
      rotY: 0,
      reqKeycard: 2,
      unlocked: false,
      lockGroup: 'GEN_LV2',
      title: 'JENERATÖR // SVY-2',
      accent: '#ff5252',
      gridCells: [[17, 16], [18, 16]],
    },
  ];

  const doors = doorSpecs.map((spec) => {
    const dp = gridToWorld(spec.gx, spec.gz);
    const doorRoot = new THREE.Group();
    doorRoot.position.set(dp.x, 0, dp.z);
    doorRoot.rotation.y = spec.rotY;

    // Steel side bulkhead jambs & top lintel sealing the 5.6m doorway
    const jambGeo = new THREE.BoxGeometry(1.38, WALL_HEIGHT, 0.62);
    const jambL = new THREE.Mesh(jambGeo, frameMetalMat);
    jambL.position.set(-2.11, WALL_HEIGHT * 0.5, 0);
    jambL.castShadow = true;
    jambL.receiveShadow = true;
    const jambR = new THREE.Mesh(jambGeo, frameMetalMat);
    jambR.position.set(2.11, WALL_HEIGHT * 0.5, 0);
    jambR.castShadow = true;
    jambR.receiveShadow = true;
    const transom = new THREE.Mesh(
      new THREE.BoxGeometry(2.88, WALL_HEIGHT - 2.95, 0.62),
      frameMetalMat
    );
    transom.position.set(0, 2.95 + (WALL_HEIGHT - 2.95) * 0.5, 0);
    transom.castShadow = true;
    doorRoot.add(jambL, jambR, transom);

    // Keycard scanner panel + glowing LED on both sides of right jamb
    const ledHex = spec.unlocked ? 0x39ff88 : spec.reqKeycard === 1 ? 0x29b6f6 : 0xff3b30;
    const ledMat = new THREE.MeshBasicMaterial({ color: ledHex, toneMapped: false });
    [-0.33, 0.33].forEach((zOff) => {
      const readerBox = new THREE.Mesh(
        new THREE.BoxGeometry(0.18, 0.30, 0.05),
        frameMetalMat
      );
      readerBox.position.set(1.58, 1.38, zOff);
      const ledStrip = new THREE.Mesh(new THREE.BoxGeometry(0.12, 0.05, 0.06), ledMat);
      ledStrip.position.set(1.58, 1.48, zOff);
      doorRoot.add(readerBox, ledStrip);
    });

    // Twin hinged door leaves inside 2.84m central frame
    const leafTex = createDoorTexture(spec.title, spec.accent, spec.reqKeycard);
    allTextures.push(leafTex);
    const leafMat = new THREE.MeshStandardMaterial({
      map: leafTex,
      normalMap: doorNormalTex,
      normalScale: new THREE.Vector2(1.4, 1.4),
      roughness: 0.34,
      metalness: 0.78,
      envMapIntensity: 1.2,
    });
    const leafGeo = new THREE.BoxGeometry(1.41, 2.94, 0.14);

    const leftPivot = new THREE.Group();
    leftPivot.position.set(-1.42, 1.47, 0);
    const leftLeaf = new THREE.Mesh(leafGeo, leafMat);
    leftLeaf.position.set(0.705, 0, 0);
    leftLeaf.castShadow = true;
    leftLeaf.receiveShadow = true;
    leftPivot.add(leftLeaf);

    const rightPivot = new THREE.Group();
    rightPivot.position.set(1.42, 1.47, 0);
    const rightLeaf = new THREE.Mesh(leafGeo, leafMat);
    rightLeaf.position.set(-0.705, 0, 0);
    rightLeaf.castShadow = true;
    rightLeaf.receiveShadow = true;
    rightPivot.add(rightLeaf);

    doorRoot.add(leftPivot, rightPivot);
    group.add(doorRoot);

    return {
      id: spec.id,
      x: dp.x,
      z: dp.z,
      rotY: spec.rotY,
      reqKeycard: spec.reqKeycard,
      unlocked: spec.unlocked,
      lockGroup: spec.lockGroup,
      title: spec.title,
      gridCells: spec.gridCells,
      isOpen: false,
      openProgress: 0,
      breachCooldown: 0,
      leftPivot,
      rightPivot,
      ledMat,
    };
  });

  // 8b. Interactive Hinged Metal Lockers (hollow cabinet + swinging front door)
  const lockerMat = new THREE.MeshStandardMaterial({
    map: lockerTex,
    metalness: 0.72,
    roughness: 0.32,
    envMapIntensity: 1.1,
  });
  const lockerInteriorMat = new THREE.MeshStandardMaterial({
    color: 0x10161b,
    roughness: 0.78,
    metalness: 0.5,
  });
  const lockerCoords = [
    { gx: 10, gz: 5, rotY: 0 },
    { gx: 17, gz: 6, rotY: 0 },
    { gx: 4, gz: 15, rotY: -Math.PI / 2 },
    { gx: 13, gz: 15, rotY: Math.PI },
    { gx: 15, gz: 17, rotY: -Math.PI / 2 },
  ];
  const lockers = lockerCoords.map((cfg, idx) => {
    const p = gridToWorld(cfg.gx, cfg.gz);
    const lx = p.x + (cfg.rotY === -Math.PI / 2 ? 0.9 : 0);
    const lz = p.z + (cfg.rotY === 0 ? -0.9 : cfg.rotY === Math.PI ? 0.9 : 0);

    const lockerGrp = new THREE.Group();
    lockerGrp.position.set(lx, 0, lz);
    lockerGrp.rotation.y = cfg.rotY;

    const backWall = new THREE.Mesh(new THREE.BoxGeometry(0.90, 2.25, 0.06), lockerInteriorMat);
    backWall.position.set(0, 1.125, -0.38);
    const sideL = new THREE.Mesh(new THREE.BoxGeometry(0.06, 2.25, 0.82), lockerInteriorMat);
    sideL.position.set(-0.42, 1.125, 0);
    sideL.castShadow = true;
    const sideR = new THREE.Mesh(new THREE.BoxGeometry(0.06, 2.25, 0.82), lockerInteriorMat);
    sideR.position.set(0.42, 1.125, 0);
    sideR.castShadow = true;
    const topCap = new THREE.Mesh(new THREE.BoxGeometry(0.90, 0.06, 0.82), lockerInteriorMat);
    topCap.position.set(0, 2.22, 0);

    const doorPivot = new THREE.Group();
    doorPivot.position.set(-0.42, 1.12, 0.40);
    const frontDoor = new THREE.Mesh(new THREE.BoxGeometry(0.84, 2.18, 0.05), lockerMat);
    frontDoor.position.set(0.42, 0, 0);
    frontDoor.castShadow = true;
    frontDoor.receiveShadow = true;
    doorPivot.add(frontDoor);

    lockerGrp.add(backWall, sideL, sideR, topCap, doorPivot);
    group.add(lockerGrp);
    return {
      id: `locker_${idx}`,
      x: lx,
      z: lz,
      exitX: p.x,
      exitZ: p.z,
      yaw: cfg.rotY,
      doorPivot,
      openProgress: 0,
      swingTimer: 0,
    };
  });

  // 9. Interactive Lore Black-Box Audio Logs
  const loreSpecs = [
    {
      gx: 2,
      gz: 3,
      speaker: 'KOMUTA MERKEZİ',
      lines: [
        'Kayıt #01: Karantina İstasyonu ile tüm iletişim 72 saat önce kesildi.',
        'Operatör, Jeneratör’e 3 sigortayı tak, Sunucu’yu aç ve Tahliye şifresini bul.',
      ],
    },
    {
      gx: 13,
      gz: 2,
      speaker: 'DR. SELİN // KARANTİNA',
      lines: [
        'Kayıt #02: Yankı-01 sadece insan etini değil, ses frekanslarını da kopyalıyor...',
        'Telsizden arkadaşınızın sesini duyarsanız sakın koşarak yaklaşmayın!',
      ],
    },
    {
      gx: 19,
      gz: 4,
      speaker: 'GÜVENLİK ŞEFİ ARAS',
      lines: [
        'Kayıt #03: Alt katta Gölge-04 serbest kaldı! Tamamen kör ama her adımı duyuyor.',
        'Yanından geçerken mutlaka EĞİL ya da metal dolapların içine saklan!',
      ],
    },
    {
      gx: 3,
      gz: 12,
      speaker: 'DR. SELİN // SON MESAJ',
      lines: [
        'Kayıt #04: Tahliye kilidini sıfırladık. Sunucu salonundan gücü verdiğiniz an sirenler çalacak.',
        'Dev hangar kapısı açıldığında arkanıza bakmadan Tahliye Hangarı’na koşun!',
      ],
    },
  ];
  const loreItems = loreSpecs.map((spec, idx) => {
    const p = gridToWorld(spec.gx, spec.gz);
    const mesh = new THREE.Mesh(
      new THREE.BoxGeometry(0.38, 0.15, 0.26),
      new THREE.MeshStandardMaterial({
        color: 0x00e5ff,
        emissive: 0x00c8e8,
        emissiveIntensity: 1.5,
        metalness: 0.5,
      })
    );
    mesh.position.set(p.x, 0.96, p.z);
    group.add(mesh);
    return {
      id: `lore_${idx}`,
      speaker: spec.speaker,
      lines: spec.lines,
      x: p.x,
      z: p.z,
      collected: false,
      mesh,
    };
  });

  // 10. Floating Atmospheric Dust Motes
  const dustCount = 650;
  const dustPositions = new Float32Array(dustCount * 3);
  for (let i = 0; i < dustCount; i++) {
    dustPositions[i * 3] = (rng() - 0.5) * (totalW - 4);
    dustPositions[i * 3 + 1] = 0.3 + rng() * (WALL_HEIGHT - 0.8);
    dustPositions[i * 3 + 2] = (rng() - 0.5) * (totalH - 4);
  }
  const dustGeo = new THREE.BufferGeometry();
  dustGeo.setAttribute('position', new THREE.BufferAttribute(dustPositions, 3));
  const dustPoints = new THREE.Points(
    dustGeo,
    new THREE.PointsMaterial({
      map: dustTex,
      size: 0.11,
      transparent: true,
      opacity: 0.45,
      depthWrite: false,
      blending: THREE.AdditiveBlending,
    })
  );
  group.add(dustPoints);

  // 11. Main Fuse Panel in Jeneratör Türbin Holü (19, 13)
  const panelCell = gridToWorld(19, 13);
  const panelGroup = new THREE.Group();
  panelGroup.position.set(panelCell.x, 1.5, panelCell.z);
  const panelBox = new THREE.Mesh(
    new THREE.BoxGeometry(1.1, 1.55, 0.48),
    new THREE.MeshStandardMaterial({ color: 0x34444e, metalness: 0.82, roughness: 0.3 })
  );
  panelGroup.add(panelBox);

  const fuseSlotMeshes = [];
  for (let i = 0; i < 3; i++) {
    const slot = new THREE.Mesh(
      new THREE.BoxGeometry(0.2, 0.42, 0.16),
      new THREE.MeshStandardMaterial({
        color: 0x111111,
        emissive: 0xe53935,
        emissiveIntensity: 1.4,
      })
    );
    slot.position.set((i - 1) * 0.28, 0.12, 0.26);
    panelGroup.add(slot);
    fuseSlotMeshes.push(slot);
  }
  const panelLight = new THREE.PointLight(0xf5a623, 2.6, 8.5);
  panelLight.position.set(0, 0.6, 0.8);
  panelGroup.add(panelLight);
  group.add(panelGroup);

  // Randomize 4-digit Escape Code
  const exitCode = Array.from({ length: 4 }, () => Math.floor(rng() * 10)).join('');

  // Randomize 3 Fuses (all verified open cells)
  const fuseCandidates = [
    [10, 1],
    [13, 5],
    [19, 2],
    [3, 12],
    [5, 15],
    [8, 13],
    [16, 15],
    [19, 12],
  ];
  const shuffledFuses = [...fuseCandidates].sort(() => rng() - 0.5);
  const fuseItems = shuffledFuses.slice(0, 3).map(([gx, gz], idx) => {
    const p = gridToWorld(gx, gz);
    const mesh = new THREE.Group();
    const cyl = new THREE.Mesh(
      new THREE.CylinderGeometry(0.15, 0.15, 0.58, 14),
      new THREE.MeshStandardMaterial({
        color: 0xffb300,
        emissive: 0xff9800,
        emissiveIntensity: 1.5,
        metalness: 0.65,
        roughness: 0.25,
      })
    );
    cyl.rotation.z = Math.PI / 2;
    const glow = new THREE.PointLight(0xffb300, 1.9, 5.0);
    mesh.add(cyl, glow);
    mesh.position.set(p.x, 0.72, p.z);
    group.add(mesh);
    return {
      id: `fuse_${idx}`,
      type: 'FUSE',
      x: p.x,
      z: p.z,
      collected: false,
      mesh,
    };
  });

  // Randomize 4 Clue Notes (all verified open cells)
  const clueCandidates = [
    [12, 1],
    [18, 6],
    [1, 14],
    [11, 12],
    [15, 11],
    [19, 17],
  ];
  const shuffledClues = [...clueCandidates].sort(() => rng() - 0.5);
  const clueItems = Array.from({ length: 4 }, (_, slotIndex) => {
    const [gx, gz] = shuffledClues[slotIndex];
    const p = gridToWorld(gx, gz);
    const digit = exitCode[slotIndex];
    const noteMat = new THREE.MeshStandardMaterial({
      map: createNoteTexture(slotIndex, digit),
      emissive: 0x52462c,
      emissiveIntensity: 0.85,
      side: THREE.DoubleSide,
    });
    const mesh = new THREE.Mesh(new THREE.PlaneGeometry(0.76, 0.76), noteMat);
    mesh.position.set(p.x, 1.35, p.z);
    group.add(mesh);
    return {
      id: `clue_${slotIndex}`,
      type: 'CLUE',
      slotIndex,
      digit,
      x: p.x,
      z: p.z,
      discovered: false,
      mesh,
    };
  });

  // 11b. Keycards (Seviye-1 Mavi in Koğuş, Seviye-2 Kırmızı on Morg Autopsy Table)
  const keycard1Pos = gridToWorld(14.1, 4.4);
  const keycard2Pos = gridToWorld(19.0, 3.0);
  const keycardSpecs = [
    {
      id: 'keycard_1',
      level: 1,
      label: 'Seviye-1 Mavi Erişim Kartı',
      x: keycard1Pos.x,
      y: 0.36,
      z: keycard1Pos.z,
      color: 0x29b6f6,
      tex: createKeycardTexture(1, '#29b6f6'),
    },
    {
      id: 'keycard_2',
      level: 2,
      label: 'Seviye-2 Kırmızı Yetki Kartı',
      x: keycard2Pos.x,
      y: 0.96,
      z: keycard2Pos.z,
      color: 0xff5252,
      tex: createKeycardTexture(2, '#ff5252'),
    },
  ];
  const keycards = keycardSpecs.map((k) => {
    const cardGrp = new THREE.Group();
    const cardMesh = new THREE.Mesh(
      new THREE.BoxGeometry(0.32, 0.025, 0.2),
      new THREE.MeshStandardMaterial({
        map: k.tex,
        emissive: k.color,
        emissiveIntensity: 0.55,
        roughness: 0.25,
        metalness: 0.45,
      })
    );
    const cardGlow = new THREE.PointLight(k.color, 1.75, 4.8);
    cardGlow.position.y = 0.18;
    cardGrp.add(cardMesh, cardGlow);
    cardGrp.position.set(k.x, k.y, k.z);
    group.add(cardGrp);
    return {
      id: k.id,
      level: k.level,
      label: k.label,
      x: k.x,
      z: k.z,
      collected: false,
      mesh: cardGrp,
    };
  });

  // Supplies: Batteries, Medkits, Pills + Flares & Stun Baton Charge Cells
  const supplySpots = [
    { gx: 7, gz: 1, type: 'BATTERY' },
    { gx: 6.5, gz: 5, type: 'FLARE' },
    { gx: 11, gz: 4, type: 'TASER' },
    { gx: 17, gz: 1, type: 'PILL' },
    { gx: 18, gz: 5, type: 'FLARE' },
    { gx: 1, gz: 11, type: 'BATTERY' },
    { gx: 4, gz: 12, type: 'TASER' },
    { gx: 8, gz: 14, type: 'MEDKIT' },
    { gx: 13, gz: 17, type: 'BATTERY' },
    { gx: 4, gz: 17, type: 'PILL' },
    { gx: 15, gz: 13, type: 'FLARE' },
    { gx: 20, gz: 15, type: 'MEDKIT' },
  ];

  const supplyItems = supplySpots.map((s, idx) => {
    const p = gridToWorld(s.gx, s.gz);
    const isBatt = s.type === 'BATTERY';
    const isMed = s.type === 'MEDKIT';
    const isFlare = s.type === 'FLARE';
    const isTaser = s.type === 'TASER';
    const color = isBatt
      ? 0x39ff88
      : isMed
      ? 0xff5252
      : isFlare
      ? 0xff6e40
      : isTaser
      ? 0x00e5ff
      : 0x64b5f6;
    const emissive = isBatt
      ? 0x26b863
      : isMed
      ? 0xc62828
      : isFlare
      ? 0xd84315
      : isTaser
      ? 0x0091ea
      : 0x3888d4;
    const geo =
      isBatt || isFlare
        ? new THREE.CylinderGeometry(0.11, 0.11, 0.42, 12)
        : isTaser
        ? new THREE.CylinderGeometry(0.09, 0.14, 0.36, 6)
        : isMed
        ? new THREE.BoxGeometry(0.46, 0.26, 0.34)
        : new THREE.BoxGeometry(0.34, 0.28, 0.34);

    const mesh = new THREE.Mesh(
      geo,
      new THREE.MeshStandardMaterial({
        color,
        emissive,
        emissiveIntensity: 1.45,
        roughness: 0.24,
        metalness: isTaser ? 0.65 : 0.2,
      })
    );
    mesh.position.set(p.x, 0.62, p.z);
    group.add(mesh);
    return {
      id: `sup_${idx}`,
      type: s.type,
      x: p.x,
      z: p.z,
      collected: false,
      mesh,
    };
  });

  // 12. Wall Blood Graffiti & Phosphorescent UV Clues (revealed brightly by UV Flashlight Mode)
  const wallDecalSpecs = [
    { gx: 9, gz: 2, face: 'W', text: 'MAVİ KART →', sub: 'KOĞUŞ CESEDİNDE', uv: true },
    { gx: 16, gz: 2, face: 'W', text: 'MORG = SVY-1', sub: 'KIRMIZI KART İÇERİDE', uv: true },
    { gx: 10, gz: 14, face: 'N', text: 'FİŞEK AT!', sub: 'YANKIYI KÖR EDER', uv: true },
    { gx: 7, gz: 14, face: 'N', text: 'JENERATÖR ↑', sub: 'SVY-2 KIRMIZI KART', uv: true },
    { gx: 6, gz: 2, face: 'W', text: 'SES ÇIKARMA!', sub: 'GÖLGE-04 DİNLİYOR', uv: false },
    { gx: 14, gz: 5, face: 'E', text: 'KAÇIN!', sub: 'KARANTİNA KIRILDI', uv: false },
  ];
  const uvDecals = [];
  wallDecalSpecs.forEach((d) => {
    const wp = gridToWorld(d.gx, d.gz);
    const mat = new THREE.MeshBasicMaterial({
      map: createGraffitiTexture(d.text, d.sub, d.uv),
      transparent: true,
      opacity: d.uv ? 0.05 : 0.85,
      depthWrite: false,
      toneMapped: false,
    });
    const decal = new THREE.Mesh(new THREE.PlaneGeometry(2.1, 1.05), mat);
    const off = CELL_SIZE * 0.5 + 0.025;
    if (d.face === 'W') {
      decal.position.set(wp.x - off, 1.72, wp.z);
      decal.rotation.y = -Math.PI / 2;
    } else if (d.face === 'E') {
      decal.position.set(wp.x + off, 1.72, wp.z);
      decal.rotation.y = Math.PI / 2;
    } else if (d.face === 'N') {
      decal.position.set(wp.x, 1.72, wp.z - off);
      decal.rotation.y = Math.PI;
    } else {
      decal.position.set(wp.x, 1.72, wp.z + off);
      decal.rotation.y = 0;
    }
    group.add(decal);
    if (d.uv) {
      uvDecals.push({ mesh: decal, mat, x: decal.position.x, z: decal.position.z });
    }
  });

  // Steam Vents (Morgue Cryo & Generator Turbine) & Spark Junction Spots
  const steamVentCoords = [
    { ...gridToWorld(18.6, 2.2), y: 0.35, color: 0xbfe8ff },
    { ...gridToWorld(16.6, 13.4), y: 1.45, color: 0xe2eef5 },
    { ...gridToWorld(18.8, 12.2), y: 1.1, color: 0xf5d7b0 },
  ];
  const sparkCoords = [
    { ...gridToWorld(8.6, 4.4), y: 2.35, color: 0xffb84d },
    { ...gridToWorld(13.6, 8.6), y: 2.15, color: 0x40e8ff },
    { ...gridToWorld(18.5, 13.0), y: 1.65, color: 0xffa726 },
  ];

  // Friendly Living NPCs & Fallen Guard Coordinates
  const selinPos = gridToWorld(2.7, 4.3);
  const keremPos = gridToWorld(11.6, 5.2);
  const fallenPos = gridToWorld(14.3, 4.8);
  const npcSpecs = [
    {
      id: 'npc_selin',
      name: 'DR. SELİN KAYA',
      role: 'Baş Virolog',
      x: selinPos.x,
      z: selinPos.z,
      rotY: 0.9,
      coatColor: 0xdbe5ea,
      accentColor: 0x26a69a,
      badgeHex: 0x39ff88,
      seated: false,
      reward: { type: 'SANITY', amount: 18 },
      lines: [
        'Operatör! Yaşıyorsun! İstasyon 4 yaratığın istilası altında: Yankı-01, Gölge-04, Sürüngen-07 ve Nöbetçi-09.',
        'Önce yan odadaki Koğuş’tan Seviye-1 Mavi Kartı al, sonra Morg’da Kırmızı Kartı bulup Jeneratör’e ulaş!',
      ],
    },
    {
      id: 'npc_kerem',
      name: 'TEKNİSYEN KEREM',
      role: 'Sistem Mühendisi',
      x: keremPos.x,
      z: keremPos.z,
      rotY: -1.1,
      coatColor: 0x37474f,
      accentColor: 0xf5a623,
      badgeHex: 0xffb300,
      seated: true,
      reward: { type: 'FLARE', amount: 2 },
      lines: [
        'Ah... bacağım sıkıştı, sen devam et. Al bu 2 acil İşaret Fişeğini — fırlatınca yaratıklar ışıktan afallar!',
        'UV Fener modunu açmayı unutma; duvarlardaki gizli mor ipuçları kartların ve şifrenin yerini gösteriyor.',
      ],
    },
  ];

  const patrolWaypoints = [
    gridToWorld(11, 8),
    gridToWorld(12, 3),
    gridToWorld(17, 8),
    gridToWorld(10.5, 17),
    gridToWorld(3, 13),
    gridToWorld(9, 13),
  ];

  const stalkerWaypoints = [
    gridToWorld(10, 13),
    gridToWorld(3, 13),
    gridToWorld(4, 17),
    gridToWorld(15, 17),
    gridToWorld(12, 8),
  ];

  const crawlerWaypoints = [
    gridToWorld(11, 17),
    gridToWorld(4, 17),
    gridToWorld(3, 13),
    gridToWorld(10, 13),
    gridToWorld(15, 8),
    gridToWorld(18, 17),
  ];

  const enforcerWaypoints = [
    gridToWorld(15, 8),
    gridToWorld(6, 8),
    gridToWorld(12, 3),
    gridToWorld(12, 8),
    gridToWorld(10.5, 17),
    gridToWorld(17, 17),
  ];

  // Subtle Baked Ambient Occlusion contact shadows beneath heavy floor equipment
  const aoMat = new THREE.MeshBasicMaterial({
    map: haloTex,
    color: 0x020406,
    transparent: true,
    opacity: 0.62,
    depthWrite: false,
  });
  const aoSpots = [
    { x: secPos.x, z: secPos.z, w: 2.4, h: 1.4 },
    { x: morgPos.x, z: morgPos.z, w: 2.5, h: 1.4 },
    { x: termCell.x, z: termCell.z, w: 2.1, h: 1.2 },
    { x: genPos.x, z: genPos.z, w: 2.6, h: 1.7 },
    ...lockers.map((lk) => ({ x: lk.x, z: lk.z, w: 1.35, h: 1.35 })),
  ];
  aoSpots.forEach((s) => {
    const ao = new THREE.Mesh(new THREE.PlaneGeometry(s.w, s.h), aoMat);
    ao.rotation.x = -Math.PI / 2;
    ao.position.set(s.x, 0.008, s.z);
    group.add(ao);
  });

  return {
    group,
    exitCode,
    airlockMeshes,
    airlockPos,
    panelPos: { x: panelCell.x, z: panelCell.z },
    serverTerminalPos: { x: termCell.x, z: termCell.z },
    serverScreenMesh,
    alarmBeacons,
    fuseSlotMeshes,
    fuseItems,
    clueItems,
    supplyItems,
    keycards,
    doors,
    lockers,
    loreItems,
    uvDecals,
    steamVentCoords,
    sparkCoords,
    npcSpecs,
    fallenGuardPos: { x: fallenPos.x, z: fallenPos.z, rotY: 0.7 },
    flickeringLights,
    ledMeshes,
    dustPoints,
    turbine,
    puddleMat,
    lightShafts,
    textures: allTextures,
    patrolWaypoints,
    stalkerWaypoints,
    crawlerWaypoints,
    enforcerWaypoints,
    dispose() {
      scene.remove(group);
    },
  };
}
