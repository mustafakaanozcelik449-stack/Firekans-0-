import * as THREE from 'https://frekans0.local/vendor/three.module.js';
import { createLightHaloTexture, createSparkSpriteTexture } from './textures.js';

export class HorrorEffectsManager {
  constructor(scene) {
    this.scene = scene;
    this.group = new THREE.Group();
    scene.add(this.group);

    this.sparkTex = createSparkSpriteTexture();
    this.smokeTex = createLightHaloTexture();

    this.particles = [];
    this.steamVents = [];
    this.sparkPoints = [];
    this.activeFlares = [];
    this.taserArcs = [];
    this.maxParticles = 140;
  }

  registerSteamVent(x, y, z, color = 0xc6e2ee) {
    this.steamVents.push({
      x,
      y,
      z,
      color,
      cooldown: Math.random() * 0.6,
    });
  }

  registerSparkSource(x, y, z, color = 0xffb347) {
    this.sparkPoints.push({
      x,
      y,
      z,
      color,
      cooldown: 1.5 + Math.random() * 3.5,
    });
  }

  emitSparks(x, y, z, color = 0xffb84d, count = 12, speedScale = 1.0) {
    for (let i = 0; i < count; i++) {
      if (this.particles.length >= this.maxParticles) {
        const oldest = this.particles.shift();
        this.group.remove(oldest.sprite);
        oldest.mat.dispose();
      }
      const mat = new THREE.SpriteMaterial({
        map: this.sparkTex,
        color,
        transparent: true,
        opacity: 1.0,
        depthWrite: false,
        blending: THREE.AdditiveBlending,
      });
      const sprite = new THREE.Sprite(mat);
      sprite.position.set(x, y, z);
      const sz = (0.09 + Math.random() * 0.11) * speedScale;
      sprite.scale.set(sz, sz, 1);
      this.group.add(sprite);

      const ang = Math.random() * Math.PI * 2;
      const spd = (1.1 + Math.random() * 2.8) * speedScale;
      this.particles.push({
        sprite,
        mat,
        vx: Math.cos(ang) * spd,
        vy: (1.0 + Math.random() * 2.4) * speedScale,
        vz: Math.sin(ang) * spd,
        gravity: 9.2,
        bounce: 0.42,
        life: 0.35 + Math.random() * 0.45,
        maxLife: 0.8,
        grow: 0,
      });
    }
  }

  emitSmoke(x, y, z, color = 0xb8d4e0, size = 0.55, vy = 0.65) {
    if (this.particles.length >= this.maxParticles) {
      const oldest = this.particles.shift();
      this.group.remove(oldest.sprite);
      oldest.mat.dispose();
    }
    const mat = new THREE.SpriteMaterial({
      map: this.smokeTex,
      color,
      transparent: true,
      opacity: 0.24,
      depthWrite: false,
    });
    const sprite = new THREE.Sprite(mat);
    sprite.position.set(x, y, z);
    sprite.scale.set(size * 0.5, size * 0.5, 1);
    this.group.add(sprite);

    const maxLife = 1.35 + Math.random() * 0.65;
    this.particles.push({
      sprite,
      mat,
      vx: (Math.random() - 0.5) * 0.28,
      vy,
      vz: (Math.random() - 0.5) * 0.28,
      gravity: -0.15,
      bounce: 0,
      life: maxLife,
      maxLife,
      grow: size * 0.9,
      baseAlpha: 0.24,
    });
  }

  throwFlare(origin, dir, checkCollisionFn) {
    const flareMesh = new THREE.Group();
    const tube = new THREE.Mesh(
      new THREE.CylinderGeometry(0.036, 0.036, 0.24, 10),
      new THREE.MeshStandardMaterial({
        color: 0xc62828,
        roughness: 0.35,
        metalness: 0.3,
      })
    );
    tube.rotation.z = Math.PI / 2;
    const tip = new THREE.Mesh(
      new THREE.SphereGeometry(0.055, 10, 10),
      new THREE.MeshBasicMaterial({ color: 0xff5a5a, toneMapped: false })
    );
    tip.position.x = 0.12;
    const light = new THREE.PointLight(0xff2e2e, 5.8, 16, 1.35);
    light.position.y = 0.12;
    flareMesh.add(tube, tip, light);
    flareMesh.position.copy(origin);
    this.group.add(flareMesh);

    const speed = 9.5;
    const flare = {
      mesh: flareMesh,
      light,
      tip,
      x: origin.x,
      y: Math.max(0.25, origin.y),
      z: origin.z,
      vx: dir.x * speed,
      vy: Math.max(1.2, dir.y * speed + 2.4),
      vz: dir.z * speed,
      life: 13.0,
      smokeCooldown: 0,
      checkCollisionFn,
    };
    this.activeFlares.push(flare);
    return flare;
  }

  triggerTaserArc(startVec, endVec) {
    const bolts = [];
    for (let b = 0; b < 3; b++) {
      const pts = [];
      const segments = 7;
      for (let i = 0; i <= segments; i++) {
        const t = i / segments;
        const p = new THREE.Vector3().lerpVectors(startVec, endVec, t);
        if (i > 0 && i < segments) {
          const jitter = 0.24;
          p.x += (Math.random() - 0.5) * jitter;
          p.y += (Math.random() - 0.5) * jitter;
          p.z += (Math.random() - 0.5) * jitter;
        }
        pts.push(p);
      }
      const geo = new THREE.BufferGeometry().setFromPoints(pts);
      const mat = new THREE.LineBasicMaterial({
        color: b === 0 ? 0xffffff : 0x00e5ff,
        transparent: true,
        opacity: 1.0,
      });
      const line = new THREE.Line(geo, mat);
      this.group.add(line);
      bolts.push({ line, geo, mat });
    }

    const mid = new THREE.Vector3().lerpVectors(startVec, endVec, 0.55);
    const flash = new THREE.PointLight(0x28f0ff, 9.0, 12, 1.4);
    flash.position.copy(mid);
    this.group.add(flash);

    this.emitSparks(endVec.x, endVec.y, endVec.z, 0x40e8ff, 18, 1.3);
    this.taserArcs.push({ bolts, flash, life: 0.24, maxLife: 0.24 });
  }

  update(dt, tSec) {
    // Periodic cryo/boiler steam vents
    for (const v of this.steamVents) {
      v.cooldown -= dt;
      if (v.cooldown <= 0) {
        v.cooldown = 0.22 + Math.random() * 0.24;
        this.emitSmoke(
          v.x + (Math.random() - 0.5) * 0.2,
          v.y,
          v.z + (Math.random() - 0.5) * 0.2,
          v.color,
          0.62,
          0.75 + Math.random() * 0.45
        );
      }
    }

    // Periodic damaged cable sparks
    for (const s of this.sparkPoints) {
      s.cooldown -= dt;
      if (s.cooldown <= 0) {
        s.cooldown = 2.6 + Math.random() * 4.2;
        this.emitSparks(s.x, s.y, s.z, s.color, 7, 0.78);
      }
    }

    // Active chemical flares
    for (let i = this.activeFlares.length - 1; i >= 0; i--) {
      const f = this.activeFlares[i];
      f.life -= dt;
      if (f.life <= 0) {
        this.group.remove(f.mesh);
        this.activeFlares.splice(i, 1);
        continue;
      }

      if (f.y > 0.06 || Math.abs(f.vy) > 0.2) {
        f.vy -= 11.5 * dt;
        const nx = f.x + f.vx * dt;
        const nz = f.z + f.vz * dt;
        if (f.checkCollisionFn && f.checkCollisionFn(nx, f.z, 0.14)) {
          f.vx *= -0.42;
        } else {
          f.x = nx;
        }
        if (f.checkCollisionFn && f.checkCollisionFn(f.x, nz, 0.14)) {
          f.vz *= -0.42;
        } else {
          f.z = nz;
        }
        f.y += f.vy * dt;
        if (f.y <= 0.05) {
          f.y = 0.05;
          if (Math.abs(f.vy) > 1.2) {
            f.vy = -f.vy * 0.32;
            this.emitSparks(f.x, 0.08, f.z, 0xff5252, 6, 0.7);
          } else {
            f.vy = 0;
          }
          f.vx *= 0.65;
          f.vz *= 0.65;
        }
        f.mesh.rotation.y += dt * 4.5;
      } else {
        f.vx *= 0.9;
        f.vz *= 0.9;
      }

      f.mesh.position.set(f.x, f.y, f.z);
      const fade = Math.min(1, f.life / 2.0);
      const flicker = 0.78 + 0.28 * Math.sin(tSec * 36 + i * 2) + (Math.random() - 0.5) * 0.22;
      f.light.intensity = Math.max(0.2, 5.8 * fade * flicker);

      f.smokeCooldown -= dt;
      if (f.smokeCooldown <= 0) {
        f.smokeCooldown = 0.09;
        this.emitSmoke(f.x, f.y + 0.12, f.z, 0xff6e6e, 0.45, 0.95);
        if (Math.random() < 0.45) {
          this.emitSparks(f.x, f.y + 0.06, f.z, 0xff4444, 2, 0.55);
        }
      }
    }

    // Taser arc decay
    for (let i = this.taserArcs.length - 1; i >= 0; i--) {
      const a = this.taserArcs[i];
      a.life -= dt;
      if (a.life <= 0) {
        a.bolts.forEach((b) => {
          this.group.remove(b.line);
          b.geo.dispose();
          b.mat.dispose();
        });
        this.group.remove(a.flash);
        this.taserArcs.splice(i, 1);
      } else {
        const k = a.life / a.maxLife;
        a.bolts.forEach((b) => {
          b.mat.opacity = k;
        });
        a.flash.intensity = 9.0 * k;
      }
    }

    // Individual particles
    for (let i = this.particles.length - 1; i >= 0; i--) {
      const p = this.particles[i];
      p.life -= dt;
      if (p.life <= 0) {
        this.group.remove(p.sprite);
        p.mat.dispose();
        this.particles.splice(i, 1);
        continue;
      }
      p.vy -= p.gravity * dt;
      p.sprite.position.x += p.vx * dt;
      p.sprite.position.y += p.vy * dt;
      p.sprite.position.z += p.vz * dt;
      if (p.bounce > 0 && p.sprite.position.y < 0.03) {
        p.sprite.position.y = 0.03;
        p.vy = Math.abs(p.vy) * p.bounce;
        p.vx *= 0.75;
        p.vz *= 0.75;
      }
      const ratio = Math.max(0, p.life / p.maxLife);
      p.mat.opacity = (p.baseAlpha || 1.0) * ratio;
      if (p.grow > 0) {
        const s = p.sprite.scale.x + p.grow * dt;
        p.sprite.scale.set(s, s, 1);
      }
    }
  }

  dispose() {
    this.particles.forEach((p) => p.mat.dispose());
    this.taserArcs.forEach((a) =>
      a.bolts.forEach((b) => {
        b.geo.dispose();
        b.mat.dispose();
      })
    );
    this.particles = [];
    this.activeFlares = [];
    this.taserArcs = [];
    this.sparkTex.dispose();
    this.smokeTex.dispose();
    this.scene.remove(this.group);
  }
}
