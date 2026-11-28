import * as THREE from 'https://frekans0.local/vendor/three.module.js';
import {
  findNextStepBFS,
  gridToWorld,
  hasLineOfSight,
  isSafeZoneCell,
  worldToGrid,
} from './map.js';
import { createMonsterSkinTexture } from './textures.js';

function reactToFlares(monster, flares, repel = true) {
  if (!flares || flares.length === 0) return false;
  for (const f of flares) {
    const d = Math.hypot(f.x - monster.x, f.z - monster.z);
    if (repel && d < 5.2) {
      // Sighted creatures flinch and back away from blinding flare light
      const ax = monster.x - f.x;
      const az = monster.z - f.z;
      const len = Math.hypot(ax, az) || 1;
      monster.state = 'FLARE_RECOIL';
      monster.targetX = monster.x + (ax / len) * 5.0;
      monster.targetZ = monster.z + (az / len) * 5.0;
      monster.stateTimer = 1.6;
      return true;
    } else if (!repel && d < 12.5 && monster.state !== 'CHASE') {
      // Blind/armored monsters investigate active flare hiss & heat
      monster.state = 'INVESTIGATE_SOUND';
      monster.targetX = f.x;
      monster.targetZ = f.z;
      monster.stateTimer = 3.5;
      return false;
    }
  }
  return false;
}

function stepToward(monster, speed, dt, doors, onMonsterDoor) {
  const curG = worldToGrid(monster.x, monster.z);
  const tgtG = worldToGrid(monster.targetX, monster.targetZ);
  const nextCell = findNextStepBFS(curG.gx, curG.gz, tgtG.gx, tgtG.gz, doors);
  const dest = nextCell
    ? gridToWorld(nextCell.gx, nextCell.gz)
    : { x: monster.targetX, z: monster.targetZ };

  // Monster pushes open unlocked doors or bangs on locked doors
  if (doors) {
    for (const d of doors) {
      if (d.openProgress < 0.72) {
        const distDoor = Math.hypot(d.x - monster.x, d.z - monster.z);
        if (distDoor < 2.2) {
          if (d.unlocked) {
            if (onMonsterDoor) onMonsterDoor(d, false);
          } else if (d.breachCooldown <= 0) {
            d.breachCooldown = 2.4;
            if (onMonsterDoor) onMonsterDoor(d, true);
            monster.stunTimer = Math.max(monster.stunTimer, 0.7);
            return;
          }
        }
      }
    }
  }

  const dx = dest.x - monster.x;
  const dz = dest.z - monster.z;
  const len = Math.hypot(dx, dz);
  if (len > 0.05) {
    const step = Math.min(len, speed * dt);
    monster.x += (dx / len) * step;
    monster.z += (dz / len) * step;
    monster.yaw = Math.atan2(dx, dz);
  }
}

export class YankiMonsterAI {
  constructor(scene, waypoints) {
    this.scene = scene;
    this.waypoints = waypoints;
    this.state = 'PATROL';
    this.waypointIndex = 0;
    this.name = 'YANKI-01';

    const start = waypoints[1] || gridToWorld(12, 3);
    this.x = start.x;
    this.z = start.z;
    this.yaw = 0;

    this.targetX = start.x;
    this.targetZ = start.z;
    this.stateTimer = 0;
    this.mimicCooldown = 12;
    this.attackCooldown = 0;
    this.stunTimer = 0;
    this.shockTimer = 0;
    this.activeTargetId = null;

    const veinTex = createMonsterSkinTexture('#ff1e1e');

    this.mesh = new THREE.Group();
    const darkSkinMat = new THREE.MeshStandardMaterial({
      color: 0x161013,
      roughness: 0.24,
      metalness: 0.45,
      envMapIntensity: 1.15,
      emissive: 0x6b0b0b,
      emissiveMap: veinTex,
      emissiveIntensity: 1.65,
    });
    const boneMat = new THREE.MeshStandardMaterial({
      color: 0xb2a89c,
      roughness: 0.55,
      metalness: 0.12,
    });
    const clawMat = new THREE.MeshStandardMaterial({
      color: 0x3b0c12,
      roughness: 0.25,
      metalness: 0.75,
    });

    const spine = new THREE.Mesh(new THREE.CylinderGeometry(0.2, 0.15, 1.55, 12), darkSkinMat);
    spine.position.y = 1.38;
    spine.rotation.x = 0.14;
    spine.castShadow = true;
    this.mesh.add(spine);

    for (let r = 0; r < 5; r++) {
      const rib = new THREE.Mesh(
        new THREE.TorusGeometry(0.25 - r * 0.022, 0.03, 8, 16, Math.PI * 1.45),
        boneMat
      );
      rib.position.set(0, 1.82 - r * 0.16, 0.06);
      rib.rotation.x = Math.PI / 2;
      rib.rotation.z = -Math.PI * 0.22;
      this.mesh.add(rib);
    }

    this.head = new THREE.Group();
    this.head.position.set(0, 2.34, 0.14);
    const skull = new THREE.Mesh(new THREE.SphereGeometry(0.26, 16, 16), boneMat);
    skull.scale.set(0.84, 1.28, 0.98);
    skull.castShadow = true;
    this.head.add(skull);

    this.jaw = new THREE.Mesh(new THREE.BoxGeometry(0.17, 0.2, 0.22), darkSkinMat);
    this.jaw.position.set(0, -0.2, 0.09);
    this.head.add(this.jaw);

    const eyeMat = new THREE.MeshBasicMaterial({ color: 0xff2a2a, toneMapped: false });
    const leftEye = new THREE.Mesh(new THREE.SphereGeometry(0.044, 10, 10), eyeMat);
    leftEye.position.set(-0.085, 0.04, 0.21);
    const rightEye = new THREE.Mesh(new THREE.SphereGeometry(0.044, 10, 10), eyeMat);
    rightEye.position.set(0.085, 0.04, 0.21);
    this.head.add(leftEye, rightEye);
    this.mesh.add(this.head);

    const armGeo = new THREE.CylinderGeometry(0.065, 0.032, 1.56, 10);
    const buildArm = (side) => {
      const grp = new THREE.Group();
      grp.position.set(side * 0.38, 1.86, 0.06);
      const limb = new THREE.Mesh(armGeo, darkSkinMat);
      limb.position.y = -0.72;
      limb.castShadow = true;
      grp.add(limb);
      for (let c = -1; c <= 1; c++) {
        const claw = new THREE.Mesh(new THREE.ConeGeometry(0.025, 0.28, 6), clawMat);
        claw.position.set(c * 0.035, -1.52, 0.08);
        claw.rotation.x = Math.PI * 0.85;
        grp.add(claw);
      }
      return grp;
    };
    this.leftArm = buildArm(-1);
    this.rightArm = buildArm(1);
    this.mesh.add(this.leftArm, this.rightArm);

    const legGeo = new THREE.CylinderGeometry(0.085, 0.052, 0.88, 10);
    this.leftLeg = new THREE.Mesh(legGeo, darkSkinMat);
    this.leftLeg.position.set(-0.16, 0.44, 0);
    this.rightLeg = new THREE.Mesh(legGeo, darkSkinMat);
    this.rightLeg.position.set(0.16, 0.44, 0);
    this.mesh.add(this.leftLeg, this.rightLeg);

    const mistCount = 36;
    const mistPos = new Float32Array(mistCount * 3);
    for (let i = 0; i < mistCount; i++) {
      const a = (i / mistCount) * Math.PI * 2;
      const r = 0.4 + Math.random() * 0.45;
      mistPos[i * 3] = Math.cos(a) * r;
      mistPos[i * 3 + 1] = 0.4 + Math.random() * 1.9;
      mistPos[i * 3 + 2] = Math.sin(a) * r;
    }
    const mistGeo = new THREE.BufferGeometry();
    mistGeo.setAttribute('position', new THREE.BufferAttribute(mistPos, 3));
    this.mist = new THREE.Points(
      mistGeo,
      new THREE.PointsMaterial({ color: 0xff2020, size: 0.075, transparent: true, opacity: 0.55 })
    );
    this.mesh.add(this.mist);

    this.auraLight = new THREE.PointLight(0xe53935, 1.5, 7.5);
    this.auraLight.position.set(0, 2.0, 0.4);
    this.mesh.add(this.auraLight);

    this.mesh.position.set(this.x, 0, this.z);
    scene.add(this.mesh);
  }

  applyTaserStun(duration = 4.5) {
    this.stunTimer = Math.max(this.stunTimer, duration);
    this.shockTimer = Math.max(this.shockTimer, duration);
    this.state = 'STUNNED';
  }

  updateHost(dt, players, alarmActive, onMimicTrigger, onPlayerHit, doors = null, flares = null, onMonsterDoor = null) {
    this.stateTimer = Math.max(0, this.stateTimer - dt);
    this.mimicCooldown = Math.max(0, this.mimicCooldown - dt);
    this.attackCooldown = Math.max(0, this.attackCooldown - dt);
    this.shockTimer = Math.max(0, this.shockTimer - dt);

    if (this.stunTimer > 0) {
      this.stunTimer = Math.max(0, this.stunTimer - dt);
      if (this.stunTimer <= 0 && this.state === 'STUNNED') this.state = 'PATROL';
      this.animateMesh(performance.now() * 0.001);
      return;
    }

    const alivePlayers = players.filter((p) => p.alive);
    if (alivePlayers.length === 0) return;

    const recoiling = reactToFlares(this, flares, true);

    let closestTarget = null;
    let closestDist = Infinity;

    if (!recoiling) {
      for (const p of alivePlayers) {
        const pGrid = worldToGrid(p.x, p.z);
        if (isSafeZoneCell(pGrid.gx, pGrid.gz)) continue;
        if (p.hiding && !p.flashlightOn && p.micLevel < 0.25) continue;

        const dist = Math.hypot(p.x - this.x, p.z - this.z);
        const los = dist < 20 && hasLineOfSight(this.x, this.z, p.x, p.z, doors);

        if (dist < 1.42 && los && this.attackCooldown <= 0) {
          this.attackCooldown = 3.2;
          this.stunTimer = 2.4;
          onPlayerHit(p.id, 'YANKI-01');
          this.state = 'PATROL';
          this.stateTimer = 0;
          return;
        }

        const detectRange = p.flashlightOn ? 17.5 : 8.0;
        if (los && dist < detectRange) {
          if (dist < closestDist) {
            closestDist = dist;
            closestTarget = p;
          }
          this.state = 'CHASE';
          this.targetX = p.x;
          this.targetZ = p.z;
          this.stateTimer = 5.4;
          this.activeTargetId = p.id;
        } else if (this.state !== 'CHASE') {
          const loudVoice = p.micLevel > 0.22 && dist < 18.0;
          const loudSprint = p.sprinting && dist < 13.5;
          if (loudVoice || loudSprint) {
            this.state = 'INVESTIGATE_SOUND';
            this.targetX = p.x;
            this.targetZ = p.z;
            this.stateTimer = 6.0;
          } else if (p.flashlightOn && dist < 12.0 && this.state === 'PATROL') {
            this.state = 'STALK_LIGHT';
            this.targetX = p.x;
            this.targetZ = p.z;
            this.stateTimer = 4.5;
          }
        }
      }
    }

    if (alarmActive && this.state === 'PATROL' && alivePlayers.length > 0) {
      const nonSafe = alivePlayers.find((p) => {
        const g = worldToGrid(p.x, p.z);
        return !isSafeZoneCell(g.gx, g.gz) && !p.hiding;
      });
      if (nonSafe) {
        this.state = 'INVESTIGATE_SOUND';
        this.targetX = nonSafe.x;
        this.targetZ = nonSafe.z;
        this.stateTimer = 5.0;
      }
    }

    if (this.state === 'PATROL' && this.mimicCooldown <= 0) {
      const lureCandidates = alivePlayers.filter((p) => {
        const d = Math.hypot(p.x - this.x, p.z - this.z);
        const pg = worldToGrid(p.x, p.z);
        return !isSafeZoneCell(pg.gx, pg.gz) && d > 5.0 && d < 22.0;
      });
      if (lureCandidates.length > 0) {
        const victim = lureCandidates[Math.floor(Math.random() * lureCandidates.length)];
        const deadOrOther =
          players.find((p) => !p.alive) || players.find((p) => p.id !== victim.id) || victim;
        this.state = 'MIMIC_LURE';
        this.stateTimer = 3.0;
        this.mimicCooldown = 16 + Math.random() * 9;
        onMimicTrigger(deadOrOther.name);
      }
    }

    if (this.state !== 'PATROL' && this.stateTimer <= 0) {
      this.state = 'PATROL';
    }

    if (this.state === 'PATROL') {
      const wp = this.waypoints[this.waypointIndex];
      this.targetX = wp.x;
      this.targetZ = wp.z;
      if (Math.hypot(this.targetX - this.x, this.targetZ - this.z) < 1.0) {
        this.waypointIndex = (this.waypointIndex + 1) % this.waypoints.length;
      }
    } else if (this.state === 'CHASE' && closestTarget) {
      this.targetX = closestTarget.x;
      this.targetZ = closestTarget.z;
    }

    if (this.state !== 'MIMIC_LURE') {
      const baseSpeed =
        this.state === 'CHASE'
          ? 4.2
          : this.state === 'FLARE_RECOIL'
          ? 3.8
          : this.state === 'INVESTIGATE_SOUND' || this.state === 'STALK_LIGHT'
          ? 3.35
          : 2.45;
      const speed = alarmActive ? baseSpeed * 1.12 : baseSpeed;
      stepToward(this, speed, dt, doors, onMonsterDoor);
    }

    this.animateMesh(performance.now() * 0.001);
  }

  applyNetworkState(x, z, yaw, state) {
    this.x += (x - this.x) * 0.35;
    this.z += (z - this.z) * 0.35;
    this.yaw = yaw;
    this.state = state;
    this.animateMesh(performance.now() * 0.001);
  }

  animateMesh(t) {
    this.mesh.position.set(this.x, 0, this.z);
    this.mesh.rotation.y = this.yaw;
    if (this.shockTimer > 0) {
      this.mesh.rotation.z = Math.sin(t * 48) * 0.16;
      this.head.rotation.z = Math.cos(t * 54) * 0.55;
      this.leftArm.rotation.x = -0.7 + Math.sin(t * 40) * 0.45;
      this.rightArm.rotation.x = -0.7 - Math.sin(t * 40) * 0.45;
      this.auraLight.color.setHex(0x00e5ff);
      this.auraLight.intensity = 3.2 * (0.5 + 0.5 * Math.sin(t * 50));
      return;
    }
    this.mesh.rotation.z = 0;
    this.auraLight.color.setHex(0xe53935);
    const chaseMult = this.state === 'CHASE' ? 2.8 : 1.0;
    this.head.rotation.z = Math.sin(t * 7.5 * chaseMult) * 0.28;
    this.head.rotation.x = Math.cos(t * 4.5) * 0.16;
    this.jaw.position.y = this.state === 'CHASE' ? -0.27 - Math.abs(Math.sin(t * 14)) * 0.09 : -0.2;
    this.leftArm.rotation.x =
      this.state === 'CHASE' ? -1.1 + Math.sin(t * 11) * 0.35 : Math.sin(t * 4.8) * 0.45;
    this.rightArm.rotation.x =
      this.state === 'CHASE' ? -1.1 - Math.sin(t * 11) * 0.35 : -Math.sin(t * 4.8) * 0.45;
    this.leftLeg.rotation.x = Math.sin(t * 5.6 * chaseMult) * 0.42;
    this.rightLeg.rotation.x = -Math.sin(t * 5.6 * chaseMult) * 0.42;
    this.mist.rotation.y = t * 1.8;
    this.auraLight.intensity = this.state === 'CHASE' ? 2.6 : 1.1;
  }

  dispose() {
    this.scene.remove(this.mesh);
  }
}

export class GolgeStalkerAI {
  constructor(scene, waypoints) {
    this.scene = scene;
    this.waypoints = waypoints;
    this.state = 'PATROL';
    this.waypointIndex = 0;
    this.name = 'GÖLGE-04';

    const start = waypoints[0] || gridToWorld(10, 13);
    this.x = start.x;
    this.z = start.z;
    this.yaw = 0;
    this.targetX = start.x;
    this.targetZ = start.z;
    this.stateTimer = 0;
    this.attackCooldown = 0;
    this.stunTimer = 0;
    this.shockTimer = 0;

    const cyanVein = createMonsterSkinTexture('#00e5ff');
    this.mesh = new THREE.Group();
    const fleshMat = new THREE.MeshStandardMaterial({
      color: 0x18212b,
      roughness: 0.22,
      metalness: 0.46,
      envMapIntensity: 1.15,
      emissive: 0x005e70,
      emissiveMap: cyanVein,
      emissiveIntensity: 1.75,
    });
    const glowMat = new THREE.MeshBasicMaterial({ color: 0x00f0ff, toneMapped: false });

    const torso = new THREE.Mesh(new THREE.CylinderGeometry(0.18, 0.24, 1.15, 12), fleshMat);
    torso.position.y = 0.92;
    torso.rotation.x = 0.42;
    torso.castShadow = true;
    this.mesh.add(torso);

    this.head = new THREE.Group();
    this.head.position.set(0, 1.45, 0.28);
    const dome = new THREE.Mesh(new THREE.SphereGeometry(0.24, 14, 14), fleshMat);
    dome.scale.set(0.95, 0.86, 1.38);
    this.head.add(dome);

    for (let i = -3; i <= 3; i++) {
      const tendril = new THREE.Mesh(new THREE.CylinderGeometry(0.018, 0.006, 0.38, 6), glowMat);
      tendril.position.set(i * 0.048, 0.16, -0.05);
      tendril.rotation.z = -i * 0.18;
      tendril.rotation.x = -0.35;
      this.head.add(tendril);
    }
    this.mesh.add(this.head);

    this.auraLight = new THREE.PointLight(0x00e5ff, 1.35, 6.8);
    this.auraLight.position.set(0, 1.4, 0.35);
    this.mesh.add(this.auraLight);

    this.sonarRing = new THREE.Mesh(
      new THREE.RingGeometry(0.32, 0.42, 24),
      new THREE.MeshBasicMaterial({
        color: 0x00f0ff,
        transparent: true,
        opacity: 0.55,
        side: THREE.DoubleSide,
        toneMapped: false,
      })
    );
    this.sonarRing.rotation.x = -Math.PI / 2;
    this.sonarRing.position.y = 0.08;
    this.mesh.add(this.sonarRing);

    this.mesh.position.set(this.x, 0, this.z);
    scene.add(this.mesh);
  }

  applyTaserStun(duration = 4.5) {
    this.stunTimer = Math.max(this.stunTimer, duration);
    this.shockTimer = Math.max(this.shockTimer, duration);
    this.state = 'STUNNED';
  }

  updateHost(dt, players, alarmActive, onPlayerHit, doors = null, flares = null, onMonsterDoor = null) {
    this.stateTimer = Math.max(0, this.stateTimer - dt);
    this.attackCooldown = Math.max(0, this.attackCooldown - dt);
    this.shockTimer = Math.max(0, this.shockTimer - dt);

    if (this.stunTimer > 0) {
      this.stunTimer = Math.max(0, this.stunTimer - dt);
      if (this.stunTimer <= 0 && this.state === 'STUNNED') this.state = 'PATROL';
      this.animateMesh(performance.now() * 0.001);
      return;
    }

    const alivePlayers = players.filter((p) => p.alive);
    if (alivePlayers.length === 0) return;

    reactToFlares(this, flares, false);

    let closestTarget = null;
    let closestDist = Infinity;

    for (const p of alivePlayers) {
      const pg = worldToGrid(p.x, p.z);
      if (isSafeZoneCell(pg.gx, pg.gz)) continue;
      if (p.hiding && p.micLevel < 0.28) continue;

      const dist = Math.hypot(p.x - this.x, p.z - this.z);
      const los = hasLineOfSight(this.x, this.z, p.x, p.z, doors);
      if (dist < 1.38 && los && this.attackCooldown <= 0) {
        this.attackCooldown = 3.2;
        this.stunTimer = 2.6;
        onPlayerHit(p.id, 'GÖLGE-04');
        this.state = 'PATROL';
        return;
      }

      const heardNoise =
        (p.micLevel > 0.16 && dist < 19.0) ||
        (p.sprinting && dist < 16.0) ||
        (!p.crouching && dist < 5.5);

      if (heardNoise && dist < closestDist) {
        closestDist = dist;
        closestTarget = p;
        this.state = dist < 8.8 ? 'CHASE' : 'INVESTIGATE_SOUND';
        this.targetX = p.x;
        this.targetZ = p.z;
        this.stateTimer = 5.0;
      }
    }

    if (alarmActive && this.state === 'PATROL') {
      const nonSafe = alivePlayers.find(
        (p) => !isSafeZoneCell(worldToGrid(p.x, p.z).gx, worldToGrid(p.x, p.z).gz) && !p.hiding
      );
      if (nonSafe) {
        this.state = 'CHASE';
        this.targetX = nonSafe.x;
        this.targetZ = nonSafe.z;
        this.stateTimer = 4.5;
      }
    }

    if (this.state !== 'PATROL' && this.stateTimer <= 0) {
      this.state = 'PATROL';
    }

    if (this.state === 'PATROL') {
      const wp = this.waypoints[this.waypointIndex];
      this.targetX = wp.x;
      this.targetZ = wp.z;
      if (Math.hypot(this.targetX - this.x, this.targetZ - this.z) < 1.0) {
        this.waypointIndex = (this.waypointIndex + 1) % this.waypoints.length;
      }
    } else if (closestTarget) {
      this.targetX = closestTarget.x;
      this.targetZ = closestTarget.z;
    }

    const speed =
      this.state === 'CHASE' ? 4.4 : this.state === 'INVESTIGATE_SOUND' ? 3.45 : 2.2;
    stepToward(this, speed, dt, doors, onMonsterDoor);

    this.animateMesh(performance.now() * 0.001);
  }

  applyNetworkState(x, z, yaw, state) {
    this.x += (x - this.x) * 0.35;
    this.z += (z - this.z) * 0.35;
    this.yaw = yaw;
    this.state = state;
    this.animateMesh(performance.now() * 0.001);
  }

  animateMesh(t) {
    this.mesh.position.set(this.x, 0, this.z);
    this.mesh.rotation.y = this.yaw;
    if (this.shockTimer > 0) {
      this.mesh.rotation.z = Math.sin(t * 52) * 0.2;
      this.head.rotation.y = Math.cos(t * 44) * 0.7;
      this.auraLight.intensity = 3.5 * (0.5 + 0.5 * Math.cos(t * 48));
      return;
    }
    this.mesh.rotation.z = 0;
    this.head.rotation.y = Math.sin(t * 5.0) * 0.35;
    const pulse = 1 + ((t * (this.state === 'CHASE' ? 3.2 : 1.2)) % 1) * 2.6;
    this.sonarRing.scale.set(pulse, pulse, 1);
    this.sonarRing.material.opacity = Math.max(0.05, 0.55 - (pulse - 1) * 0.2);
    this.auraLight.intensity = this.state === 'CHASE' ? 2.4 : 1.15;
  }

  dispose() {
    this.scene.remove(this.mesh);
  }
}

// 3rd Monster: SÜRÜNGEN-07 (Fast quadrupedal bioluminescent acid crawler)
export class SurungenAI {
  constructor(scene, waypoints) {
    this.scene = scene;
    this.waypoints = waypoints;
    this.state = 'PATROL';
    this.waypointIndex = 0;
    this.name = 'SÜRÜNGEN-07';

    const start = waypoints[0] || gridToWorld(11, 17);
    this.x = start.x;
    this.z = start.z;
    this.yaw = 0;
    this.targetX = start.x;
    this.targetZ = start.z;
    this.stateTimer = 0;
    this.attackCooldown = 0;
    this.stunTimer = 0;
    this.shockTimer = 0;

    const acidTex = createMonsterSkinTexture('#76ff03');
    this.mesh = new THREE.Group();
    const chitinMat = new THREE.MeshStandardMaterial({
      color: 0x101c14,
      roughness: 0.26,
      metalness: 0.55,
      emissive: 0x1e5c10,
      emissiveMap: acidTex,
      emissiveIntensity: 1.8,
    });
    const eyeMat = new THREE.MeshBasicMaterial({ color: 0x8cff26, toneMapped: false });

    this.body = new THREE.Mesh(new THREE.BoxGeometry(0.46, 0.28, 1.05), chitinMat);
    this.body.position.set(0, 0.48, 0);
    this.body.castShadow = true;
    this.mesh.add(this.body);

    for (let s = 0; s < 4; s++) {
      const spine = new THREE.Mesh(new THREE.ConeGeometry(0.045, 0.24, 5), chitinMat);
      spine.position.set(0, 0.68, 0.35 - s * 0.24);
      spine.rotation.x = -0.35;
      this.mesh.add(spine);
    }

    this.head = new THREE.Group();
    this.head.position.set(0, 0.55, 0.62);
    const skull = new THREE.Mesh(new THREE.BoxGeometry(0.32, 0.22, 0.36), chitinMat);
    this.head.add(skull);
    [[-0.09, 0.05], [0.09, 0.05], [-0.05, -0.02], [0.05, -0.02]].forEach(([ex, ey]) => {
      const eye = new THREE.Mesh(new THREE.SphereGeometry(0.028, 6, 6), eyeMat);
      eye.position.set(ex, ey, 0.18);
      this.head.add(eye);
    });
    this.mesh.add(this.head);

    this.legs = [];
    const legGeo = new THREE.CylinderGeometry(0.032, 0.02, 0.68, 6);
    [[-0.34, 0.36], [0.34, 0.36], [-0.34, -0.36], [0.34, -0.36]].forEach(([lx, lz]) => {
      const pivot = new THREE.Group();
      pivot.position.set(lx * 0.72, 0.45, lz);
      const leg = new THREE.Mesh(legGeo, chitinMat);
      leg.position.set(lx > 0 ? 0.14 : -0.14, -0.22, 0);
      leg.rotation.z = lx > 0 ? -0.55 : 0.55;
      leg.castShadow = true;
      pivot.add(leg);
      this.mesh.add(pivot);
      this.legs.push(pivot);
    });

    this.auraLight = new THREE.PointLight(0x76ff03, 1.3, 6.2);
    this.auraLight.position.set(0, 0.7, 0.5);
    this.mesh.add(this.auraLight);

    this.mesh.position.set(this.x, 0, this.z);
    scene.add(this.mesh);
  }

  applyTaserStun(duration = 4.8) {
    this.stunTimer = Math.max(this.stunTimer, duration);
    this.shockTimer = Math.max(this.shockTimer, duration);
    this.state = 'STUNNED';
  }

  updateHost(dt, players, alarmActive, onPlayerHit, doors = null, flares = null, onMonsterDoor = null) {
    this.stateTimer = Math.max(0, this.stateTimer - dt);
    this.attackCooldown = Math.max(0, this.attackCooldown - dt);
    this.shockTimer = Math.max(0, this.shockTimer - dt);

    if (this.stunTimer > 0) {
      this.stunTimer = Math.max(0, this.stunTimer - dt);
      if (this.stunTimer <= 0 && this.state === 'STUNNED') this.state = 'PATROL';
      this.animateMesh(performance.now() * 0.001);
      return;
    }

    const alivePlayers = players.filter((p) => p.alive);
    if (alivePlayers.length === 0) return;

    const recoiling = reactToFlares(this, flares, true);

    let closestTarget = null;
    let closestDist = Infinity;
    if (!recoiling) {
      for (const p of alivePlayers) {
        const pg = worldToGrid(p.x, p.z);
        if (isSafeZoneCell(pg.gx, pg.gz)) continue;
        if (p.hiding && !p.flashlightOn) continue;

        const dist = Math.hypot(p.x - this.x, p.z - this.z);
        const los = dist < 16 && hasLineOfSight(this.x, this.z, p.x, p.z, doors);
        if (dist < 1.32 && los && this.attackCooldown <= 0) {
          this.attackCooldown = 2.6;
          this.stunTimer = 2.0;
          onPlayerHit(p.id, 'SÜRÜNGEN-07');
          this.state = 'PATROL';
          return;
        }
        const detectRange = p.flashlightOn ? 14.5 : 8.5;
        if (los && dist < detectRange && dist < closestDist) {
          closestDist = dist;
          closestTarget = p;
          this.state = 'CHASE';
          this.targetX = p.x;
          this.targetZ = p.z;
          this.stateTimer = 4.6;
        }
      }
    }

    if (alarmActive && this.state === 'PATROL') {
      const nonSafe = alivePlayers.find(
        (p) => !isSafeZoneCell(worldToGrid(p.x, p.z).gx, worldToGrid(p.x, p.z).gz) && !p.hiding
      );
      if (nonSafe) {
        this.state = 'CHASE';
        this.targetX = nonSafe.x;
        this.targetZ = nonSafe.z;
        this.stateTimer = 4.0;
      }
    }

    if (this.state !== 'PATROL' && this.stateTimer <= 0) this.state = 'PATROL';
    if (this.state === 'PATROL') {
      const wp = this.waypoints[this.waypointIndex];
      this.targetX = wp.x;
      this.targetZ = wp.z;
      if (Math.hypot(this.targetX - this.x, this.targetZ - this.z) < 1.0) {
        this.waypointIndex = (this.waypointIndex + 1) % this.waypoints.length;
      }
    } else if (closestTarget) {
      this.targetX = closestTarget.x;
      this.targetZ = closestTarget.z;
    }

    const speed =
      this.state === 'CHASE' ? 4.8 : this.state === 'FLARE_RECOIL' ? 4.4 : 2.95;
    stepToward(this, speed, dt, doors, onMonsterDoor);
    this.animateMesh(performance.now() * 0.001);
  }

  applyNetworkState(x, z, yaw, state) {
    this.x += (x - this.x) * 0.35;
    this.z += (z - this.z) * 0.35;
    this.yaw = yaw;
    this.state = state;
    this.animateMesh(performance.now() * 0.001);
  }

  animateMesh(t) {
    this.mesh.position.set(this.x, 0, this.z);
    this.mesh.rotation.y = this.yaw;
    if (this.shockTimer > 0) {
      this.mesh.rotation.z = Math.sin(t * 58) * 0.25;
      this.auraLight.color.setHex(0x00e5ff);
      this.auraLight.intensity = 3.2;
      return;
    }
    this.mesh.rotation.z = 0;
    this.auraLight.color.setHex(0x76ff03);
    const spd = this.state === 'CHASE' ? 18 : 9;
    this.legs.forEach((leg, i) => {
      leg.rotation.x = Math.sin(t * spd + i * Math.PI * 0.5) * 0.45;
    });
    this.head.rotation.z = Math.sin(t * 10) * 0.2;
    this.auraLight.intensity = this.state === 'CHASE' ? 2.4 : 1.1;
  }

  dispose() {
    this.scene.remove(this.mesh);
  }
}

// 4th Monster: NÖBETÇİ-09 (Heavy armored mutated security enforcer with cracked amber visor)
export class NobetciAI {
  constructor(scene, waypoints) {
    this.scene = scene;
    this.waypoints = waypoints;
    this.state = 'PATROL';
    this.waypointIndex = 0;
    this.name = 'NÖBETÇİ-09';

    const start = waypoints[0] || gridToWorld(15, 8);
    this.x = start.x;
    this.z = start.z;
    this.yaw = 0;
    this.targetX = start.x;
    this.targetZ = start.z;
    this.stateTimer = 0;
    this.attackCooldown = 0;
    this.stunTimer = 0;
    this.shockTimer = 0;

    this.mesh = new THREE.Group();
    const armorMat = new THREE.MeshStandardMaterial({
      color: 0x202930,
      metalness: 0.85,
      roughness: 0.28,
      envMapIntensity: 1.2,
    });
    const fleshMat = new THREE.MeshStandardMaterial({
      color: 0x3b1818,
      roughness: 0.45,
      emissive: 0x6b2200,
      emissiveIntensity: 0.9,
    });
    const visorMat = new THREE.MeshBasicMaterial({ color: 0xffab00, toneMapped: false });

    const chest = new THREE.Mesh(new THREE.BoxGeometry(0.82, 1.02, 0.52), armorMat);
    chest.position.y = 1.48;
    chest.castShadow = true;
    this.mesh.add(chest);

    const pauldronL = new THREE.Mesh(new THREE.SphereGeometry(0.24, 10, 10), armorMat);
    pauldronL.position.set(-0.5, 1.88, 0);
    const pauldronR = pauldronL.clone();
    pauldronR.position.x = 0.5;
    this.mesh.add(pauldronL, pauldronR);

    this.head = new THREE.Group();
    this.head.position.set(0, 2.22, 0.04);
    const helmet = new THREE.Mesh(new THREE.CylinderGeometry(0.22, 0.24, 0.38, 12), armorMat);
    const visor = new THREE.Mesh(new THREE.BoxGeometry(0.32, 0.08, 0.14), visorMat);
    visor.position.set(0, 0.03, 0.18);
    this.head.add(helmet, visor);
    this.mesh.add(this.head);

    this.rightArm = new THREE.Group();
    this.rightArm.position.set(0.52, 1.78, 0.04);
    const rArm = new THREE.Mesh(new THREE.CylinderGeometry(0.1, 0.09, 0.95, 10), fleshMat);
    rArm.position.y = -0.45;
    const pipe = new THREE.Mesh(new THREE.CylinderGeometry(0.045, 0.055, 1.35, 8), armorMat);
    pipe.position.set(0, -0.88, 0.42);
    pipe.rotation.x = Math.PI / 2.3;
    this.rightArm.add(rArm, pipe);
    this.mesh.add(this.rightArm);

    this.leftArm = new THREE.Mesh(new THREE.CylinderGeometry(0.1, 0.09, 0.92, 10), armorMat);
    this.leftArm.position.set(-0.52, 1.32, 0);
    this.mesh.add(this.leftArm);

    const legGeo = new THREE.CylinderGeometry(0.14, 0.11, 0.95, 10);
    this.leftLeg = new THREE.Mesh(legGeo, armorMat);
    this.leftLeg.position.set(-0.22, 0.48, 0);
    this.rightLeg = new THREE.Mesh(legGeo, armorMat);
    this.rightLeg.position.set(0.22, 0.48, 0);
    this.mesh.add(this.leftLeg, this.rightLeg);

    this.auraLight = new THREE.PointLight(0xffab00, 1.6, 8.0);
    this.auraLight.position.set(0, 2.2, 0.45);
    this.mesh.add(this.auraLight);

    this.mesh.position.set(this.x, 0, this.z);
    scene.add(this.mesh);
  }

  applyTaserStun(duration = 4.2) {
    this.stunTimer = Math.max(this.stunTimer, duration);
    this.shockTimer = Math.max(this.shockTimer, duration);
    this.state = 'STUNNED';
  }

  updateHost(dt, players, alarmActive, onPlayerHit, doors = null, flares = null, onMonsterDoor = null) {
    this.stateTimer = Math.max(0, this.stateTimer - dt);
    this.attackCooldown = Math.max(0, this.attackCooldown - dt);
    this.shockTimer = Math.max(0, this.shockTimer - dt);

    if (this.stunTimer > 0) {
      this.stunTimer = Math.max(0, this.stunTimer - dt);
      if (this.stunTimer <= 0 && this.state === 'STUNNED') this.state = 'PATROL';
      this.animateMesh(performance.now() * 0.001);
      return;
    }

    const alivePlayers = players.filter((p) => p.alive);
    if (alivePlayers.length === 0) return;

    reactToFlares(this, flares, false);

    let closestTarget = null;
    let closestDist = Infinity;
    for (const p of alivePlayers) {
      const pg = worldToGrid(p.x, p.z);
      if (isSafeZoneCell(pg.gx, pg.gz)) continue;
      if (p.hiding && !p.flashlightOn) continue;

      const dist = Math.hypot(p.x - this.x, p.z - this.z);
      const los = dist < 17 && hasLineOfSight(this.x, this.z, p.x, p.z, doors);
      if (dist < 1.55 && los && this.attackCooldown <= 0) {
        this.attackCooldown = 3.5;
        this.stunTimer = 2.6;
        onPlayerHit(p.id, 'NÖBETÇİ-09');
        this.state = 'PATROL';
        return;
      }

      if ((los && dist < (p.flashlightOn ? 15.5 : 7.5)) || (p.sprinting && dist < 12.0)) {
        if (dist < closestDist) {
          closestDist = dist;
          closestTarget = p;
        }
        this.state = 'CHASE';
        this.targetX = p.x;
        this.targetZ = p.z;
        this.stateTimer = 5.2;
      }
    }

    if (alarmActive && this.state === 'PATROL') {
      const nonSafe = alivePlayers.find(
        (p) => !isSafeZoneCell(worldToGrid(p.x, p.z).gx, worldToGrid(p.x, p.z).gz) && !p.hiding
      );
      if (nonSafe) {
        this.state = 'INVESTIGATE_SOUND';
        this.targetX = nonSafe.x;
        this.targetZ = nonSafe.z;
        this.stateTimer = 5.0;
      }
    }

    if (this.state !== 'PATROL' && this.stateTimer <= 0) this.state = 'PATROL';
    if (this.state === 'PATROL') {
      const wp = this.waypoints[this.waypointIndex];
      this.targetX = wp.x;
      this.targetZ = wp.z;
      if (Math.hypot(this.targetX - this.x, this.targetZ - this.z) < 1.0) {
        this.waypointIndex = (this.waypointIndex + 1) % this.waypoints.length;
      }
    } else if (closestTarget) {
      this.targetX = closestTarget.x;
      this.targetZ = closestTarget.z;
    }

    const speed = this.state === 'CHASE' ? 3.55 : this.state === 'INVESTIGATE_SOUND' ? 2.75 : 2.05;
    stepToward(this, speed, dt, doors, onMonsterDoor);
    this.animateMesh(performance.now() * 0.001);
  }

  applyNetworkState(x, z, yaw, state) {
    this.x += (x - this.x) * 0.35;
    this.z += (z - this.z) * 0.35;
    this.yaw = yaw;
    this.state = state;
    this.animateMesh(performance.now() * 0.001);
  }

  animateMesh(t) {
    this.mesh.position.set(this.x, 0, this.z);
    this.mesh.rotation.y = this.yaw;
    if (this.shockTimer > 0) {
      this.mesh.rotation.z = Math.sin(t * 42) * 0.14;
      this.auraLight.color.setHex(0x00e5ff);
      this.auraLight.intensity = 3.4;
      return;
    }
    this.mesh.rotation.z = 0;
    this.auraLight.color.setHex(0xffab00);
    const spd = this.state === 'CHASE' ? 7.5 : 4.2;
    this.leftLeg.rotation.x = Math.sin(t * spd) * 0.35;
    this.rightLeg.rotation.x = -Math.sin(t * spd) * 0.35;
    this.rightArm.rotation.x = this.state === 'CHASE' ? -0.45 + Math.sin(t * spd) * 0.35 : Math.sin(t * spd) * 0.15;
    this.leftArm.rotation.x = -Math.sin(t * spd) * 0.25;
    this.auraLight.intensity = this.state === 'CHASE' ? 2.6 : 1.3;
  }

  dispose() {
    this.scene.remove(this.mesh);
  }
}

// Friendly Living Survivor NPCs (Dr. Selin Kaya & Teknisyen Kerem)
export class StationNpc {
  constructor(group, cfg) {
    this.id = cfg.id;
    this.name = cfg.name;
    this.role = cfg.role;
    this.x = cfg.x;
    this.z = cfg.z;
    this.baseYaw = cfg.rotY || 0;
    this.seated = !!cfg.seated;
    this.reward = cfg.reward || null;
    this.talked = false;
    this.lines = cfg.lines || [];

    this.root = new THREE.Group();
    this.root.position.set(this.x, 0, this.z);
    this.root.rotation.y = this.baseYaw;

    const suitMat = new THREE.MeshStandardMaterial({
      color: cfg.coatColor || 0xcfd8dc,
      roughness: 0.72,
      metalness: 0.08,
    });
    const vestMat = new THREE.MeshStandardMaterial({
      color: cfg.accentColor || 0x26a69a,
      roughness: 0.55,
      metalness: 0.18,
    });
    const skinMat = new THREE.MeshStandardMaterial({ color: 0xc9a084, roughness: 0.65 });
    const darkMat = new THREE.MeshStandardMaterial({ color: 0x1b242c, roughness: 0.5 });

    const yBase = this.seated ? -0.48 : 0;

    if (!this.seated) {
      const legGeo = new THREE.CylinderGeometry(0.08, 0.065, 0.85, 8);
      const lLeg = new THREE.Mesh(legGeo, darkMat);
      lLeg.position.set(-0.11, 0.425, 0);
      const rLeg = new THREE.Mesh(legGeo, darkMat);
      rLeg.position.set(0.11, 0.425, 0);
      this.root.add(lLeg, rLeg);
    } else {
      const leg = new THREE.Mesh(new THREE.BoxGeometry(0.36, 0.16, 0.62), darkMat);
      leg.position.set(0, 0.12, 0.25);
      this.root.add(leg);
    }

    this.torso = new THREE.Group();
    this.torso.position.set(0, 1.2 + yBase, 0);
    const coat = new THREE.Mesh(new THREE.CylinderGeometry(0.22, 0.26, 0.78, 12), suitMat);
    coat.castShadow = true;
    const badge = new THREE.Mesh(
      new THREE.BoxGeometry(0.12, 0.08, 0.02),
      new THREE.MeshBasicMaterial({ color: cfg.badgeHex || 0x39ff88, toneMapped: false })
    );
    badge.position.set(0.1, 0.16, 0.23);
    const vest = new THREE.Mesh(new THREE.CylinderGeometry(0.235, 0.235, 0.36, 12), vestMat);
    vest.position.y = 0.08;
    this.torso.add(coat, vest, badge);
    this.root.add(this.torso);

    this.head = new THREE.Group();
    this.head.position.set(0, 1.74 + yBase, 0);
    const headMesh = new THREE.Mesh(new THREE.SphereGeometry(0.17, 14, 14), skinMat);
    headMesh.castShadow = true;
    const mask = new THREE.Mesh(new THREE.BoxGeometry(0.18, 0.11, 0.12), vestMat);
    mask.position.set(0, -0.05, 0.13);
    const cap = new THREE.Mesh(new THREE.SphereGeometry(0.176, 12, 10, 0, Math.PI * 2, 0, Math.PI * 0.55), darkMat);
    cap.position.y = 0.02;
    this.head.add(headMesh, mask, cap);
    this.root.add(this.head);

    const statusLight = new THREE.PointLight(cfg.badgeHex || 0x39ff88, 1.35, 5.2);
    statusLight.position.set(0, 1.65 + yBase, 0.45);
    this.root.add(statusLight);

    group.add(this.root);
  }

  update(tSec, playerX, playerZ) {
    this.torso.scale.set(1, 1 + Math.sin(tSec * 2.4) * 0.015, 1);
    const dx = playerX - this.x;
    const dz = playerZ - this.z;
    const dist = Math.hypot(dx, dz);
    if (dist < 8.5) {
      const worldAngle = Math.atan2(dx, dz);
      let rel = (worldAngle - this.baseYaw) % (Math.PI * 2);
      if (rel > Math.PI) rel -= Math.PI * 2;
      if (rel < -Math.PI) rel += Math.PI * 2;
      const clamped = Math.max(-0.95, Math.min(0.95, rel));
      this.head.rotation.y += (clamped - this.head.rotation.y) * 0.12;
      this.head.rotation.x = this.seated ? -0.22 : 0;
    } else {
      this.head.rotation.y = Math.sin(tSec * 0.9) * 0.25;
    }
  }
}

export function buildFallenGuardProp(x, z, rotY = 0.4) {
  const grp = new THREE.Group();
  grp.position.set(x, 0, z);
  grp.rotation.y = rotY;
  const armorMat = new THREE.MeshStandardMaterial({ color: 0x1d2730, roughness: 0.42, metalness: 0.65 });
  const fabricMat = new THREE.MeshStandardMaterial({ color: 0x2a3540, roughness: 0.85 });

  const torso = new THREE.Mesh(new THREE.BoxGeometry(0.46, 0.26, 0.72), armorMat);
  torso.position.set(0, 0.14, 0);
  torso.castShadow = true;
  const legs = new THREE.Mesh(new THREE.BoxGeometry(0.38, 0.2, 0.76), fabricMat);
  legs.position.set(0.05, 0.1, -0.68);
  const helmet = new THREE.Mesh(new THREE.SphereGeometry(0.17, 10, 10), armorMat);
  helmet.position.set(0, 0.19, 0.45);
  const deadVisor = new THREE.Mesh(
    new THREE.BoxGeometry(0.22, 0.06, 0.08),
    new THREE.MeshBasicMaterial({ color: 0x224466 })
  );
  deadVisor.position.set(0, 0.22, 0.57);
  grp.add(torso, legs, helmet, deadVisor);
  return grp;
}
