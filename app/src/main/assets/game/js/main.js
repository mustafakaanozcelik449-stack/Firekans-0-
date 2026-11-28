import * as THREE from 'https://frekans0.local/vendor/three.module.js';
import { SoundAndVoiceEngine } from './audio.js';
import {
  CELL_SIZE,
  STATION_GRID,
  buildQuarantineStation,
  checkCollision,
  getRoomNameAt,
  gridToWorld,
  hasLineOfSight,
  isSafeZoneCell,
  worldToGrid,
} from './map.js';
import {
  GolgeStalkerAI,
  NobetciAI,
  StationNpc,
  SurungenAI,
  YankiMonsterAI,
  buildFallenGuardProp,
} from './monster.js';
import { P2PNetworkManager } from './network.js';
import { HorrorEffectsManager } from './particles.js';
import { createBunkerEnvironment, HorrorPostProcessor } from './postfx.js';
import { createFlashlightCookieTexture, createTerminalScreenTexture } from './textures.js';

const bridge = window.AndroidBridge || null;

const dom = {
  landscapeStage: document.getElementById('landscape-stage'),
  hudLayer: document.getElementById('hud-layer'),
  timer: document.getElementById('hud-timer'),
  fuses: document.getElementById('hud-fuses'),
  code: document.getElementById('hud-code'),
  hudCards: document.getElementById('hud-cards'),
  fpsBadge: document.getElementById('fps-badge'),
  missionBanner: document.getElementById('mission-banner'),
  threatAlert: document.getElementById('threat-alert'),
  subtitle: document.getElementById('subtitle-banner'),
  subtitleSpeaker: document.getElementById('subtitle-speaker'),
  subtitleText: document.getElementById('subtitle-text'),
  interactPrompt: document.getElementById('interact-prompt'),
  barHealth: document.getElementById('bar-health'),
  valHealth: document.getElementById('val-health'),
  barSanity: document.getElementById('bar-sanity'),
  valSanity: document.getElementById('val-sanity'),
  barStamina: document.getElementById('bar-stamina'),
  valStamina: document.getElementById('val-stamina'),
  barBattery: document.getElementById('bar-battery'),
  valBattery: document.getElementById('val-battery'),
  barMic: document.getElementById('bar-mic'),
  valMic: document.getElementById('val-mic'),
  micRow: document.getElementById('mic-meter-row'),
  leftZone: document.getElementById('left-touch-zone'),
  joyBase: document.getElementById('joystick-base'),
  joyKnob: document.getElementById('joystick-knob'),
  rightLookZone: document.getElementById('right-look-zone'),
  btnSprint: document.getElementById('btn-sprint'),
  btnInteract: document.getElementById('btn-interact'),
  btnInteractLabel: document.getElementById('btn-interact-label'),
  btnFlashlight: document.getElementById('btn-flashlight'),
  btnInventory: document.getElementById('btn-inventory'),
  valBag: document.getElementById('val-bag'),
  btnUv: document.getElementById('btn-uv'),
  btnFlare: document.getElementById('btn-flare'),
  valFlares: document.getElementById('val-flares'),
  btnTaser: document.getElementById('btn-taser'),
  valTaser: document.getElementById('val-taser'),
  btnCrouch: document.getElementById('btn-crouch'),
  lockerOverlay: document.getElementById('locker-overlay'),
  vignette: document.getElementById('vhs-vignette'),
  glitchFlash: document.getElementById('glitch-flash'),
  inventoryModal: document.getElementById('inventory-modal'),
  invVitalsMini: document.getElementById('inv-vitals-mini'),
  invTabBag: document.getElementById('inv-tab-bag'),
  invTabMap: document.getElementById('inv-tab-map'),
  invTabIntel: document.getElementById('inv-tab-intel'),
  invCloseBtn: document.getElementById('inv-close-btn'),
  invPanelBag: document.getElementById('inv-panel-bag'),
  invPanelMap: document.getElementById('inv-panel-map'),
  invPanelIntel: document.getElementById('inv-panel-intel'),
  invSlotsGrid: document.getElementById('inv-slots-grid'),
  invFusePill: document.getElementById('inv-fuse-pill'),
  invCard1Pill: document.getElementById('inv-card1-pill'),
  invCard2Pill: document.getElementById('inv-card2-pill'),
  invMapCanvas: document.getElementById('inv-map-canvas'),
  invCodeSummary: document.getElementById('inv-code-summary'),
  invLoreList: document.getElementById('inv-lore-list'),
  invBestiaryList: document.getElementById('inv-bestiary-list'),
};

class FrekansGameEngine {
  constructor() {
    this.sound = new SoundAndVoiceEngine();
    this.network = null;
    this.scene = null;
    this.camera = null;
    this.renderer = null;
    this.postfx = null;
    this.envRT = null;
    this.world = null;
    this.effects = null;
    this.monster = null;
    this.stalker = null;
    this.crawler = null;
    this.enforcer = null;
    this.npcs = [];
    this.taserCooldown = 0;
    this.orientationMode = 'AUTO';
    this.virtualLandscape = false;
    this.orientationGraceElapsed = false;
    this.inventoryOpen = false;
    this.inventoryTab = 'bag';
    this.lastMapDrawAt = 0;

    this.running = false;
    this.phase = 'WAITING_LOBBY';
    this.mode = 'OFFLINE';
    this.role = 'SOLO';
    this.sensitivity = 1.0;

    this.player = this.createInitialPlayer(0, 0);

    this.seed = 12345;
    this.fusesInstalled = 0;
    this.serverBooted = false;
    this.alarmActive = false;
    this.discoveredDigits = ['?', '?', '?', '?'];
    this.airlockOpen = false;
    this.keypadOpen = false;
    this.elapsedSeconds = 0;
    this.startTimeMs = 0;
    this.lastFrameMs = 0;
    this.lastSyncAt = 0;
    this.lastTelemetryAt = 0;
    this.lastAutoSaveAt = 0;

    this.subtitleQueue = [];
    this.subtitleTimeout = null;
    this.currentInteractAction = null;
    this.walkBobPhase = 0;
    this.cameraShake = 0;
    this.stepImpact = 0;
    this.stepSide = 1;
    this.damageFlash = 0;
    this.cameraRoll = 0;
    this.currentFov = 75;
    this.handYawLag = -Math.PI / 2;
    this.handPitchLag = 0;
    this.lastExhaustWarnAt = 0;
    this.lastCreakAt = 0;
    this.lastRenderAt = 0;
    this.fpsFrames = 0;
    this.fpsSampleAt = 0;
    this.currentFps = 60;
    this.graphics = {
      preset: 'ULTRA',
      resolutionScale: 1.5,
      shadowResolution: 2048,
      anisotropy: 16,
      bloomEnabled: true,
      volumetricBeamEnabled: true,
      reflectionsEnabled: true,
      sharpenAndChromaticEnabled: true,
      filmGrainEnabled: true,
      exposure: 1.34,
      maxFps: 60,
      showFpsCounter: true,
    };

    this.remotePlayers = new Map();
    this.joy = { active: false, touchId: null, centerX: 0, centerY: 0, dx: 0, dy: 0 };
    this.look = { active: false, touchId: null, lastX: 0, lastY: 0 };
    this.resetAchRunTracker();

    this.initThree();
    this.bindTouchControls();
    setTimeout(() => {
      this.orientationGraceElapsed = true;
      this.syncViewportOrientation();
    }, 420);
  }

  createInitialPlayer(x, z) {
    return {
      x,
      y: 1.68,
      z,
      yaw: -Math.PI / 2,
      pitch: 0,
      health: 100,
      sanity: 100,
      stamina: 100,
      battery: 100,
      batteries: 1,
      medkits: 0,
      pills: 1,
      flashlightOn: true,
      uvMode: false,
      crouching: false,
      sprinting: false,
      sprintToggled: false,
      exhausted: false,
      adrenalineTimer: 0,
      hiding: false,
      activeLocker: null,
      fusesCarried: 0,
      flares: 2,
      taserCharges: 2,
      keycards: [],
      alive: true,
    };
  }

  resetAchRunTracker() {
    this.achTracker = {
      pendingDeltas: {},
      pendingFlags: new Set(),
      walkMetersAcc: 0,
      sprintMetersAcc: 0,
      crouchSecAcc: 0,
      uvSecAcc: 0,
      playSecAcc: 0,
      sanityGainAcc: 0,
      lastSanity: 100,
      wasInChase: false,
      wasCloseCall: false,
      blindStealthTimer: 0,
      mimicSurviveTimer: 0,
      runMetersTotal: 0,
      runDamageTaken: false,
      runSprinted: false,
      runFlared: false,
      runTasered: false,
      runBatteryUsed: false,
      runMedkitUsed: false,
      runLockerUsed: false,
      runKeypadFails: 0,
      runDoorsUnlockedLevels: new Set(),
      runNpcsTalked: new Set(),
      runUvNotesRead: new Set(),
      lastFlushAt: 0,
    };
  }

  trackAchDelta(key, amount = 1) {
    if (!this.achTracker || amount <= 0) return;
    this.achTracker.pendingDeltas[key] = (this.achTracker.pendingDeltas[key] || 0) + amount;
  }

  trackAchFlag(flag) {
    if (!this.achTracker || !flag) return;
    this.achTracker.pendingFlags.add(flag);
  }

  flushAchMetrics(force = false) {
    if (!this.achTracker || !bridge || !bridge.onAchievementMetrics) return;
    const now = performance.now();
    if (!force && now - this.achTracker.lastFlushAt < 2500) return;
    const deltas = this.achTracker.pendingDeltas;
    const flags = Array.from(this.achTracker.pendingFlags);
    if (Object.keys(deltas).length === 0 && flags.length === 0) return;
    this.achTracker.lastFlushAt = now;
    this.achTracker.pendingDeltas = {};
    this.achTracker.pendingFlags.clear();
    try {
      bridge.onAchievementMetrics(JSON.stringify({ deltas, flags }));
    } catch (_) {}
  }

  initThree() {
    try {
      const root = document.getElementById('webgl-root');
      this.scene = new THREE.Scene();
      this.scene.background = new THREE.Color(0x091017);
      this.scene.fog = new THREE.FogExp2(0x091017, 0.036);

      const vp = this.getLogicalViewport();
      this.camera = new THREE.PerspectiveCamera(
        75,
        vp.width / vp.height,
        0.08,
        65
      );

      try {
        this.renderer = new THREE.WebGLRenderer({
          antialias: true,
          powerPreference: 'high-performance',
          failIfMajorPerformanceCaveat: false,
        });
      } catch (_) {
        this.renderer = new THREE.WebGLRenderer({
          antialias: false,
          failIfMajorPerformanceCaveat: false,
        });
      }

      this.renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, 2.0));
      this.renderer.setSize(vp.width, vp.height, false);
      this.renderer.shadowMap.enabled = true;
      this.renderer.shadowMap.type = THREE.PCFSoftShadowMap;
      this.renderer.toneMapping = THREE.ACESFilmicToneMapping;
      this.renderer.toneMappingExposure = 1.32;
      root.appendChild(this.renderer.domElement);

      // Procedural PMREM Specular Bunker Environment (wet floors & brushed metal gleam)
      try {
        this.envRT = createBunkerEnvironment(this.renderer);
        this.scene.environment = this.envRT.texture;
        this.scene.environmentIntensity = 0.62;
      } catch (_) {}

      const hemiLight = new THREE.HemisphereLight(0x7497b5, 0x1b232b, 0.85);
      this.scene.add(hemiLight);

      this.ambient = new THREE.AmbientLight(0x364654, 0.38);
      this.scene.add(this.ambient);

      // High-Res 2048px Shadow-Casting Hand-Offset Tactical Flashlight with Collimated Lens Cookie
      const flashCookie = createFlashlightCookieTexture();
      this.flashlight = new THREE.SpotLight(0xfff5e4, 21.0, 42, Math.PI / 4.2, 0.72, 1.15);
      this.flashlight.map = flashCookie;
      this.flashlight.castShadow = true;
      this.flashlight.shadow.mapSize.set(2048, 2048);
      this.flashlight.shadow.camera.near = 0.22;
      this.flashlight.shadow.camera.far = 36;
      this.flashlight.shadow.bias = -0.00035;
      this.flashlight.shadow.normalBias = 0.02;
      this.flashlight.shadow.radius = 2.4;
      this.flashTarget = new THREE.Object3D();
      this.scene.add(this.flashlight);
      this.scene.add(this.flashTarget);
      this.flashlight.target = this.flashTarget;

      // Close lens spill + dynamic ray-marched wall bounce fill light
      this.flashSpill = new THREE.PointLight(0xfff0d4, 1.65, 6.2, 1.5);
      this.scene.add(this.flashSpill);
      this.flashBounce = new THREE.PointLight(0xffebd0, 0, 11.5, 1.4);
      this.scene.add(this.flashBounce);

      // Detailed Tactical Flashlight + Gloved Forearm Viewmodel + Fresnel Volumetric Beam
      this.handGroup = new THREE.Group();
      const gloveMat = new THREE.MeshStandardMaterial({ color: 0x1c2228, roughness: 0.78 });
      const metalMat = new THREE.MeshStandardMaterial({
        color: 0x2b353f,
        metalness: 0.92,
        roughness: 0.22,
        envMapIntensity: 1.25,
      });

      const sleeve = new THREE.Mesh(new THREE.CylinderGeometry(0.036, 0.044, 0.24, 10), gloveMat);
      sleeve.rotation.x = Math.PI / 2;
      sleeve.position.set(0.02, -0.02, 0.12);

      const body = new THREE.Mesh(new THREE.CylinderGeometry(0.03, 0.034, 0.22, 12), metalMat);
      body.rotation.x = Math.PI / 2;

      const bezel = new THREE.Mesh(new THREE.CylinderGeometry(0.042, 0.032, 0.05, 12), metalMat);
      bezel.rotation.x = Math.PI / 2;
      bezel.position.z = -0.11;

      const lens = new THREE.Mesh(
        new THREE.CircleGeometry(0.034, 14),
        new THREE.MeshBasicMaterial({ color: 0xfff5de, toneMapped: false })
      );
      lens.position.z = -0.136;
      lens.rotation.y = Math.PI;

      // Fresnel-attenuated volumetric dust beam (zero hard polygon cone edge!)
      const beamLen = 4.4;
      const beamGeo = new THREE.ConeGeometry(0.95, beamLen, 24, 1, true);
      beamGeo.translate(0, -beamLen * 0.5, 0);
      beamGeo.rotateX(Math.PI / 2);
      this.flashBeamMat = new THREE.ShaderMaterial({
        uniforms: {
          uColor: { value: new THREE.Color(0xfff1d6) },
          uOpacity: { value: 0.16 },
        },
        vertexShader: `
          varying vec3 vNormalView;
          varying vec3 vViewPos;
          varying float vBeamDist;
          void main() {
            vBeamDist = clamp(-position.z / 4.4, 0.0, 1.0);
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
          varying float vBeamDist;
          void main() {
            float ndotv = abs(dot(normalize(vNormalView), normalize(-vViewPos)));
            float fresnel = pow(ndotv, 2.5);
            float nearFade = smoothstep(0.0, 0.09, vBeamDist);
            float farFade = pow(1.0 - vBeamDist, 1.9);
            float alpha = uOpacity * fresnel * nearFade * farFade;
            gl_FragColor = vec4(uColor, alpha);
          }
        `,
        transparent: true,
        depthWrite: false,
        side: THREE.DoubleSide,
        blending: THREE.AdditiveBlending,
      });
      this.flashBeam = new THREE.Mesh(beamGeo, this.flashBeamMat);
      this.flashBeam.position.z = -0.145;

      this.handLens = lens;
      this.handGroup.add(sleeve, body, bezel, lens, this.flashBeam);
      this.camera.add(this.handGroup);
      this.scene.add(this.camera);

      // HDR Bloom + Chromatic Aberration + Film Grain Post-Processing Pipeline
      this.postfx = new HorrorPostProcessor(this.renderer, this.scene, this.camera);

      try {
        if (screen.orientation && screen.orientation.lock) {
          screen.orientation.lock('landscape').catch(() => {});
        }
      } catch (_) {}

      window.addEventListener('resize', () => this.syncViewportOrientation());
      window.addEventListener('orientationchange', () => {
        setTimeout(() => this.syncViewportOrientation(), 120);
      });
      this.syncViewportOrientation();

      if (bridge) bridge.onEngineReady();
    } catch (err) {
      if (bridge && bridge.onEngineError) {
        bridge.onEngineError(`WebGL başlatılamadı: ${err.message || err}`);
      }
    }
  }

  getLogicalViewport() {
    const w = Math.max(2, window.innerWidth || 640);
    const h = Math.max(2, window.innerHeight || 360);
    return this.virtualLandscape ? { width: h, height: w } : { width: w, height: h };
  }

  toLogicalFromCenter(clientX, clientY, centerX, centerY) {
    const sx = clientX - centerX;
    const sy = clientY - centerY;
    return this.virtualLandscape ? { rx: sy, ry: -sx } : { rx: sx, ry: sy };
  }

  toLogicalDelta(dx, dy) {
    return this.virtualLandscape ? { dx: dy, dy: -dx } : { dx, dy };
  }

  setOrientationMode(mode) {
    this.orientationMode = mode || 'AUTO';
    this.syncViewportOrientation();
  }

  syncViewportOrientation() {
    const w = Math.max(2, window.innerWidth || 640);
    const h = Math.max(2, window.innerHeight || 360);
    const isPortrait = h > w + 8;
    const shouldRotate =
      this.orientationMode === 'VIRTUAL_LANDSCAPE_90'
        ? isPortrait
        : this.orientationMode === 'AUTO' && this.orientationGraceElapsed && isPortrait;

    this.virtualLandscape = shouldRotate;
    if (dom.landscapeStage) {
      dom.landscapeStage.classList.toggle('virtual-landscape', shouldRotate);
      if (shouldRotate) {
        dom.landscapeStage.style.width = `${h}px`;
        dom.landscapeStage.style.height = `${w}px`;
      } else {
        dom.landscapeStage.style.width = '100%';
        dom.landscapeStage.style.height = '100%';
      }
    }
    const vp = this.getLogicalViewport();
    if (this.camera) {
      this.camera.aspect = vp.width / vp.height;
      this.camera.updateProjectionMatrix();
    }
    if (this.renderer) {
      this.setGraphics(this.graphics);
    }
  }

  bindTouchControls() {
    const updateJoystickFromTouch = (clientX, clientY) => {
      const maxR = 44;
      const mapped = this.toLogicalFromCenter(clientX, clientY, this.joy.centerX, this.joy.centerY);
      let rx = mapped.rx;
      let ry = mapped.ry;
      const dist = Math.hypot(rx, ry);

      if (dist < 6) {
        this.joy.dx = 0;
        this.joy.dy = 0;
        dom.joyKnob.style.transform = 'translate(0px, 0px)';
        return;
      }

      const clamped = Math.min(maxR, dist);
      rx = (rx / dist) * clamped;
      ry = (ry / dist) * clamped;
      this.joy.dx = rx / maxR;
      this.joy.dy = ry / maxR;
      this.player.sprinting = dist > maxR * 1.15 && !this.player.crouching && !this.player.exhausted;
      dom.joyKnob.style.transform = `translate(${rx}px, ${ry}px)`;
    };

    dom.leftZone.addEventListener('touchstart', (e) => {
      if (!this.running || this.phase !== 'PLAYING') return;
      this.sound.ensureContext();
      for (const t of e.changedTouches) {
        if (!this.joy.active) {
          const rect = dom.joyBase.getBoundingClientRect();
          this.joy.centerX = rect.left + rect.width * 0.5;
          this.joy.centerY = rect.top + rect.height * 0.5;
          this.joy.active = true;
          this.joy.touchId = t.identifier;
          updateJoystickFromTouch(t.clientX, t.clientY);
        }
      }
    });

    dom.leftZone.addEventListener('touchmove', (e) => {
      if (!this.joy.active) return;
      e.preventDefault();
      for (const t of e.changedTouches) {
        if (t.identifier === this.joy.touchId) {
          updateJoystickFromTouch(t.clientX, t.clientY);
        }
      }
    });

    const endJoy = (e) => {
      for (const t of e.changedTouches) {
        if (t.identifier === this.joy.touchId) {
          this.joy.active = false;
          this.joy.touchId = null;
          this.joy.dx = 0;
          this.joy.dy = 0;
          this.player.sprinting = false;
          dom.joyKnob.style.transform = 'translate(0px, 0px)';
        }
      }
    };
    dom.leftZone.addEventListener('touchend', endJoy);
    dom.leftZone.addEventListener('touchcancel', endJoy);

    dom.rightLookZone.addEventListener('touchstart', (e) => {
      if (!this.running || this.phase !== 'PLAYING') return;
      this.sound.ensureContext();
      for (const t of e.changedTouches) {
        if (!this.look.active) {
          this.look.active = true;
          this.look.touchId = t.identifier;
          this.look.lastX = t.clientX;
          this.look.lastY = t.clientY;
        }
      }
    });

    dom.rightLookZone.addEventListener('touchmove', (e) => {
      if (!this.look.active) return;
      e.preventDefault();
      for (const t of e.changedTouches) {
        if (t.identifier === this.look.touchId) {
          const rawDx = t.clientX - this.look.lastX;
          const rawDy = t.clientY - this.look.lastY;
          this.look.lastX = t.clientX;
          this.look.lastY = t.clientY;
          const { dx, dy } = this.toLogicalDelta(rawDx, rawDy);
          const sens = 0.0048 * this.sensitivity;
          this.player.yaw -= dx * sens;
          this.player.pitch = Math.max(-1.25, Math.min(1.25, this.player.pitch - dy * sens));
        }
      }
    });

    const endLook = (e) => {
      for (const t of e.changedTouches) {
        if (t.identifier === this.look.touchId) {
          this.look.active = false;
          this.look.touchId = null;
        }
      }
    };
    dom.rightLookZone.addEventListener('touchend', endLook);
    dom.rightLookZone.addEventListener('touchcancel', endLook);

    const isolateBtn = (el, handler) => {
      el.addEventListener('touchstart', (e) => {
        e.stopPropagation();
      });
      el.addEventListener('click', (e) => {
        e.stopPropagation();
        handler();
      });
    };

    isolateBtn(dom.btnSprint, () => {
      if (!this.player.alive || this.player.hiding) return;
      if (this.player.exhausted) {
        this.player.sprintToggled = false;
        dom.btnSprint.classList.remove('active');
        this.sound.playClick(210);
        this.queueSubtitle('YORGUNLUK', 'Nefesin kesildi! Dinlenmeden tekrar koşamazsın.');
        return;
      }
      this.player.sprintToggled = !this.player.sprintToggled;
      if (this.player.sprintToggled && this.player.crouching) {
        this.player.crouching = false;
        dom.btnCrouch.classList.remove('active');
      }
      dom.btnSprint.classList.toggle('active', this.player.sprintToggled);
      this.sound.playClick(520);
    });

    isolateBtn(dom.btnFlashlight, () => {
      if (!this.player.alive) return;
      this.sound.playClick(640);
      if (this.player.battery <= 0) {
        this.player.flashlightOn = false;
        this.queueSubtitle('SİSTEM', 'El fenerinin pili tükendi! Yedek pil bulmalısın.');
      } else {
        this.player.flashlightOn = !this.player.flashlightOn;
        this.trackAchDelta('flashlightToggles', 1);
      }
      dom.btnFlashlight.classList.toggle('active', this.player.flashlightOn);
    });

    if (dom.btnUv) {
      isolateBtn(dom.btnUv, () => {
        if (!this.player.alive) return;
        this.player.uvMode = !this.player.uvMode;
        if (this.player.uvMode && !this.player.flashlightOn && this.player.battery > 0) {
          this.player.flashlightOn = true;
          dom.btnFlashlight.classList.add('active');
        }
        dom.btnUv.classList.toggle('active', this.player.uvMode);
        dom.btnFlashlight.classList.toggle('uv-on', this.player.uvMode);
        this.sound.playClick(this.player.uvMode ? 880 : 540);
        if (this.player.uvMode) {
          this.queueSubtitle('UV FENER', 'Morötesi mod aktif! Duvarlardaki gizli ipuçlarını tara.');
        }
      });
    }

    if (dom.btnFlare) {
      isolateBtn(dom.btnFlare, () => this.useFlare());
    }

    if (dom.btnTaser) {
      isolateBtn(dom.btnTaser, () => this.useTaser());
    }

    if (dom.btnInventory) {
      isolateBtn(dom.btnInventory, () => this.toggleInventory());
    }
    if (dom.invCloseBtn) {
      dom.invCloseBtn.addEventListener('click', (e) => {
        e.stopPropagation();
        this.toggleInventory(false);
      });
    }
    if (dom.invTabBag) dom.invTabBag.addEventListener('click', () => this.setInventoryTab('bag'));
    if (dom.invTabMap) dom.invTabMap.addEventListener('click', () => this.setInventoryTab('map'));
    if (dom.invTabIntel) dom.invTabIntel.addEventListener('click', () => this.setInventoryTab('intel'));

    window.addEventListener('keydown', (e) => {
      if (!this.running || this.phase !== 'PLAYING') return;
      const k = e.key.toLowerCase();
      if (k === 'i' || k === 'tab') {
        e.preventDefault();
        this.toggleInventory();
      } else if (k === 'escape' && this.inventoryOpen) {
        this.toggleInventory(false);
      } else if (k === 'f') {
        this.useFlare();
      } else if (k === 'q') {
        this.useTaser();
      } else if (k === 'u' && dom.btnUv) {
        dom.btnUv.click();
      }
    });

    isolateBtn(dom.btnCrouch, () => {
      if (!this.player.alive || this.player.hiding) return;
      this.player.crouching = !this.player.crouching;
      if (this.player.crouching) {
        this.player.sprinting = false;
        this.player.sprintToggled = false;
        dom.btnSprint.classList.remove('active');
      }
      dom.btnCrouch.classList.toggle('active', this.player.crouching);
      this.sound.playClick(420);
    });

    isolateBtn(dom.btnInteract, () => {
      if (!this.player.alive || !this.currentInteractAction) return;
      this.currentInteractAction();
    });
  }

  useFlare() {
    if (!this.running || this.phase !== 'PLAYING' || !this.player.alive || this.player.hiding) return;
    if (this.player.flares <= 0) {
      this.sound.playClick(190);
      this.queueSubtitle('EKİPMAN', 'İşaret fişeğin kalmadı! Odalarda yenilerini bul.');
      return;
    }
    this.player.flares--;
    if (this.achTracker) this.achTracker.runFlared = true;
    this.trackAchDelta('flaresFired', 1);
    const nearbyCrawlerDist = this.crawler
      ? Math.hypot(this.crawler.x - this.player.x, this.crawler.z - this.player.z)
      : 99;
    const nearbyAnyDist = Math.min(
      nearbyCrawlerDist,
      this.monster ? Math.hypot(this.monster.x - this.player.x, this.monster.z - this.player.z) : 99,
      this.stalker ? Math.hypot(this.stalker.x - this.player.x, this.stalker.z - this.player.z) : 99,
      this.enforcer ? Math.hypot(this.enforcer.x - this.player.x, this.enforcer.z - this.player.z) : 99
    );
    if (nearbyAnyDist < 8.5) {
      this.trackAchDelta('flaresRepelled', 1);
    }
    if (nearbyCrawlerDist < 8.5) {
      this.trackAchFlag('flag_repel_crawler_close');
    }
    this.sound.playFlareIgnite();
    if (bridge) bridge.triggerHaptic('pickup');

    const aimDir = new THREE.Vector3(0, 0, -1).applyEuler(
      new THREE.Euler(this.player.pitch, this.player.yaw, 0, 'YXZ')
    );
    const origin = new THREE.Vector3(
      this.player.x + aimDir.x * 0.45,
      this.player.y - 0.15,
      this.player.z + aimDir.z * 0.45
    );
    if (this.effects) {
      this.effects.throwFlare(origin, aimDir, (x, z, r) =>
        checkCollision(x, z, r, this.airlockOpen, this.world ? this.world.doors : null)
      );
    }
    if (this.network && this.role === 'CLIENT') {
      this.network.sendToHost({
        type: 'ACTION',
        action: 'THROW_FLARE',
        targetId: 'flare',
        origin: { x: origin.x, y: origin.y, z: origin.z },
        dir: { x: aimDir.x, y: aimDir.y, z: aimDir.z },
      });
    } else if (this.network && this.role === 'HOST') {
      this.network.broadcast({
        type: 'FLARE_EVENT',
        senderId: this.network.getMyId(),
        origin: { x: origin.x, y: origin.y, z: origin.z },
        dir: { x: aimDir.x, y: aimDir.y, z: aimDir.z },
      });
    }
    this.updateToolHud();
    this.flushAchMetrics(true);
    this.queueSubtitle('İŞARET FİŞEĞİ', 'Fişek fırlatıldı! Işık yaratıkları geri iter veya oyalar.');
  }

  useTaser() {
    if (!this.running || this.phase !== 'PLAYING' || !this.player.alive || this.player.hiding) return;
    if (this.taserCooldown > 0) return;
    if (this.player.taserCharges <= 0) {
      this.sound.playClick(190);
      this.queueSubtitle('ŞOK CİHAZI', 'Şok bataryası boş! Mavi yüksek voltaj hücresi bul.');
      return;
    }
    this.player.taserCharges--;
    this.taserCooldown = 1.1;
    if (this.achTracker) this.achTracker.runTasered = true;
    this.trackAchDelta('tasersFired', 1);
    this.sound.playTaserZap();
    this.cameraShake = Math.max(this.cameraShake, 0.28);
    if (bridge) bridge.triggerHaptic('jumpscare');

    const aimDir = new THREE.Vector3(0, 0, -1).applyEuler(
      new THREE.Euler(this.player.pitch, this.player.yaw, 0, 'YXZ')
    );
    const rightVec = new THREE.Vector3(1, 0, 0).applyEuler(
      new THREE.Euler(0, this.player.yaw, 0, 'YXZ')
    );
    const startVec = new THREE.Vector3(
      this.player.x + rightVec.x * 0.22 + aimDir.x * 0.35,
      this.player.y - 0.18 + aimDir.y * 0.35,
      this.player.z + rightVec.z * 0.22 + aimDir.z * 0.35
    );

    const targets = [this.monster, this.stalker, this.crawler, this.enforcer].filter(Boolean);
    let struck = null;
    let bestDist = 4.6;
    for (const m of targets) {
      const dx = m.x - this.player.x;
      const dz = m.z - this.player.z;
      const d = Math.hypot(dx, dz);
      if (d > bestDist) continue;
      const dot = (dx / (d || 1)) * aimDir.x + (dz / (d || 1)) * aimDir.z;
      if (dot > 0.32 || d < 1.9) {
        bestDist = d;
        struck = m;
      }
    }

    const endVec = struck
      ? new THREE.Vector3(struck.x, 1.35, struck.z)
      : startVec.clone().addScaledVector(aimDir, 2.8);

    if (this.effects) {
      this.effects.triggerTaserArc(startVec, endVec);
    }

    if (struck && struck.applyTaserStun) {
      struck.applyTaserStun(4.8);
      this.trackAchDelta('monstersStunned', 1);
      if (struck === this.enforcer && bestDist < 5.0) {
        this.trackAchFlag('flag_stun_sentry_close');
      }
      this.queueSubtitle('YÜKSEK VOLTAJ', `${struck.name} 4.8 saniye felç edildi — hemen kaç!`);
      if (this.network && this.role === 'CLIENT') {
        const key =
          struck === this.monster
            ? 'monster'
            : struck === this.stalker
            ? 'stalker'
            : struck === this.crawler
            ? 'crawler'
            : 'enforcer';
        this.network.sendToHost({ type: 'ACTION', action: 'TASER_HIT', targetId: key });
      }
    }
    this.flushAchMetrics(true);
    this.updateToolHud();
  }

  updateToolHud() {
    if (dom.valFlares) dom.valFlares.textContent = String(this.player.flares);
    if (dom.valTaser) dom.valTaser.textContent = String(this.player.taserCharges);
    if (dom.valBag) {
      const totalBag =
        (this.player.batteries || 0) + (this.player.medkits || 0) + (this.player.pills || 0);
      dom.valBag.textContent = String(totalBag);
    }
    if (dom.btnFlare) dom.btnFlare.classList.toggle('empty', this.player.flares <= 0);
    if (dom.btnTaser) dom.btnTaser.classList.toggle('empty', this.player.taserCharges <= 0);
    if (dom.hudCards) {
      const cards = [];
      if (this.player.keycards.includes(1)) cards.push('SVY-1');
      if (this.player.keycards.includes(2)) cards.push('SVY-2');
      dom.hudCards.textContent = `KART: ${cards.length ? cards.join('+') : 'YOK'}`;
    }
    if (this.inventoryOpen) {
      this.renderInventoryModal();
    }
  }

  toggleInventory(forceState) {
    const next = typeof forceState === 'boolean' ? forceState : !this.inventoryOpen;
    this.inventoryOpen = next;
    if (dom.btnInventory) dom.btnInventory.classList.toggle('active', next);
    if (dom.inventoryModal) dom.inventoryModal.classList.toggle('hidden', !next);
    this.sound.playClick(next ? 700 : 480);
    if (next) {
      this.joy.active = false;
      this.joy.dx = 0;
      this.joy.dy = 0;
      if (dom.joyKnob) dom.joyKnob.style.transform = 'translate(0px, 0px)';
      this.trackAchDelta('inventoryOpens', 1);
      this.renderInventoryModal();
      this.flushAchMetrics(true);
    }
  }

  setInventoryTab(tab) {
    this.inventoryTab = tab;
    if (dom.invTabBag) dom.invTabBag.classList.toggle('active', tab === 'bag');
    if (dom.invTabMap) dom.invTabMap.classList.toggle('active', tab === 'map');
    if (dom.invTabIntel) dom.invTabIntel.classList.toggle('active', tab === 'intel');
    if (dom.invPanelBag) dom.invPanelBag.classList.toggle('hidden', tab !== 'bag');
    if (dom.invPanelMap) dom.invPanelMap.classList.toggle('hidden', tab !== 'map');
    if (dom.invPanelIntel) dom.invPanelIntel.classList.toggle('hidden', tab !== 'intel');
    this.sound.playClick(600);
    if (tab === 'map') {
      this.trackAchDelta('mapViews', 1);
      this.flushAchMetrics(true);
    }
    this.renderInventoryModal();
  }

  useInventoryConsumable(type) {
    if (!this.player || !this.player.alive) return;
    if (type === 'BATTERY') {
      if (this.player.batteries <= 0 || this.player.battery >= 99) return;
      this.player.batteries--;
      this.player.battery = Math.min(100, this.player.battery + 45);
      if (this.achTracker) this.achTracker.runBatteryUsed = true;
      this.trackAchDelta('batteriesUsed', 1);
      this.sound.playPickup(true);
      this.queueSubtitle('ÇANTA', 'Yedek pil takıldı (+%45 Fener).');
    } else if (type === 'MEDKIT') {
      if (this.player.medkits <= 0 || this.player.health >= 99) return;
      this.player.medkits--;
      this.player.health = Math.min(100, this.player.health + 50);
      if (this.achTracker) this.achTracker.runMedkitUsed = true;
      this.trackAchDelta('medkitsUsed', 1);
      this.sound.playPickup(true);
      this.queueSubtitle('ÇANTA', 'Acil tıbbi kit uygulandı (+%50 Can).');
    } else if (type === 'PILL') {
      if (this.player.pills <= 0 || this.player.sanity >= 99) return;
      this.player.pills--;
      this.player.sanity = Math.min(100, this.player.sanity + 40);
      this.trackAchDelta('pillsUsed', 1);
      this.trackAchDelta('sanityRecovered', 40);
      this.sound.playPickup(true);
      this.queueSubtitle('ÇANTA', 'Sakinleştirici alındı (+%40 Akıl Sağlığı).');
    } else if (type === 'UV') {
      if (dom.btnUv) dom.btnUv.click();
    } else if (type === 'FLARE') {
      this.toggleInventory(false);
      this.useFlare();
      return;
    } else if (type === 'TASER') {
      this.toggleInventory(false);
      this.useTaser();
      return;
    }
    if (bridge) bridge.triggerHaptic('pickup');
    this.flushAchMetrics(true);
    this.saveNow(true);
    this.updateToolHud();
  }

  renderInventoryModal() {
    if (!this.inventoryOpen || !this.player) return;
    if (dom.invVitalsMini) {
      dom.invVitalsMini.textContent =
        `CAN %${Math.round(this.player.health)} • AKIL %${Math.round(this.player.sanity)} • PİL %${Math.round(this.player.battery)}`;
    }

    if (this.inventoryTab === 'bag' && dom.invSlotsGrid) {
      const slots = [
        {
          id: 'BATTERY',
          name: 'Yedek Pil',
          qty: `${this.player.batteries || 0}/5`,
          desc: 'Fener bataryasını anında +%45 doldurur.',
          btn: 'PİL TAK',
          ready: (this.player.batteries || 0) > 0 && this.player.battery < 99,
          empty: (this.player.batteries || 0) <= 0,
        },
        {
          id: 'MEDKIT',
          name: 'İlaç Çantası',
          qty: `${this.player.medkits || 0}/4`,
          desc: 'Ciddi yaraları sarar ve +%50 Can verir.',
          btn: 'İYİLEŞ',
          ready: (this.player.medkits || 0) > 0 && this.player.health < 99,
          empty: (this.player.medkits || 0) <= 0,
        },
        {
          id: 'PILL',
          name: 'Sakinleştirici',
          qty: `${this.player.pills || 0}/4`,
          desc: 'Halüsinasyonları bastırır (+%40 Akıl).',
          btn: 'HAP AL',
          ready: (this.player.pills || 0) > 0 && this.player.sanity < 99,
          empty: (this.player.pills || 0) <= 0,
        },
        {
          id: 'FLARE',
          name: 'İşaret Fişeği',
          qty: `${this.player.flares}`,
          desc: 'Yaratıkları kör edip geri püskürtür.',
          btn: 'FIRLAT',
          ready: this.player.flares > 0,
          empty: this.player.flares <= 0,
        },
        {
          id: 'TASER',
          name: 'Yüksek Voltaj Şok',
          qty: `${this.player.taserCharges}`,
          desc: 'Yakındaki canavarı 4.8 sn felç eder.',
          btn: 'ATEŞLE',
          ready: this.player.taserCharges > 0,
          empty: this.player.taserCharges <= 0,
        },
        {
          id: 'UV',
          name: 'UV Fener Modülü',
          qty: this.player.uvMode ? 'AÇIK' : 'HAZIR',
          desc: 'Duvarlardaki fosforlu gizli şifreleri okur.',
          btn: this.player.uvMode ? 'NORMAL' : 'UV AÇ',
          ready: true,
          empty: false,
        },
      ];

      dom.invSlotsGrid.innerHTML = '';
      slots.forEach((slot) => {
        const card = document.createElement('div');
        card.className = `inv-slot ${slot.empty ? 'empty' : 'ready'}`;
        card.innerHTML = `
          <div class="inv-slot-top">
            <span class="inv-slot-name">${slot.name}</span>
            <span class="inv-slot-qty">${slot.qty}</span>
          </div>
          <div class="inv-slot-desc">${slot.desc}</div>
        `;
        const btn = document.createElement('button');
        btn.type = 'button';
        btn.className = 'inv-use-btn';
        btn.textContent = slot.btn;
        btn.disabled = !slot.ready;
        btn.addEventListener('click', () => this.useInventoryConsumable(slot.id));
        card.appendChild(btn);
        dom.invSlotsGrid.appendChild(card);
      });

      if (dom.invFusePill) {
        dom.invFusePill.textContent = `SİGORTA: ${this.player.fusesCarried} ÇANTADA • ${this.fusesInstalled}/3 TAKILI`;
        dom.invFusePill.classList.toggle('has-fuse', this.player.fusesCarried > 0 || this.fusesInstalled > 0);
      }
      if (dom.invCard1Pill) {
        const has1 = this.player.keycards.includes(1);
        dom.invCard1Pill.textContent = `SVY-1 MAVİ KART: ${has1 ? 'MEVCUT (Morg)' : 'YOK (Koğuş)'}`;
        dom.invCard1Pill.classList.toggle('has-card1', has1);
      }
      if (dom.invCard2Pill) {
        const has2 = this.player.keycards.includes(2);
        dom.invCard2Pill.textContent = `SVY-2 KIRMIZI KART: ${has2 ? 'MEVCUT (Jeneratör)' : 'YOK (Morg)'}`;
        dom.invCard2Pill.classList.toggle('has-card2', has2);
      }
    } else if (this.inventoryTab === 'map') {
      this.renderStationMap();
    } else if (this.inventoryTab === 'intel') {
      if (dom.invCodeSummary) {
        dom.invCodeSummary.textContent = `TAHLİYE ŞİFRESİ: ${this.discoveredDigits.join(' - ')}`;
      }
      if (dom.invLoreList) {
        const collectedLore = (this.world && this.world.loreItems ? this.world.loreItems : []).filter(
          (l) => l.collected
        );
        dom.invLoreList.innerHTML = '';
        if (collectedLore.length === 0) {
          dom.invLoreList.innerHTML =
            '<div class="inv-info-row"><div class="inv-info-sub">Henüz Kara Kutu kaydı toplanmadı. Koridorlardaki mavi diskleri topla.</div></div>';
        } else {
          collectedLore.forEach((l) => {
            const row = document.createElement('div');
            row.className = 'inv-info-row';
            const preview = l.lines.join(' ');
            row.innerHTML = `<div class="inv-info-head"><span>${l.speaker}</span><span style="color:#39ff88">DİNLE</span></div><div class="inv-info-sub">${preview}</div>`;
            row.addEventListener('click', () => {
              this.sound.playRadioLog();
              this.queueStory(l.lines.map((txt) => ({ speaker: l.speaker, text: txt })));
            });
            dom.invLoreList.appendChild(row);
          });
        }
      }
      if (dom.invBestiaryList) {
        const threats = [
          {
            name: 'YANKI-01 (Skinwalker)',
            tag: 'SES TAKLİTÇİ',
            tip: 'Işığa ve sese duyarlıdır. Yaklaşınca telsizde sahte yardım çağrısı yapar.',
          },
          {
            name: 'GÖLGE-04 (Kör Çığlıkçı)',
            tag: 'SES AVCISI',
            tip: 'Tamamen kördür! Yanından EĞİLEREK geç veya dolaba saklan.',
          },
          {
            name: 'SÜRÜNGEN-07 (Crawler)',
            tag: 'HIZLI AVCI',
            tip: 'Çok hızlı sürünür ama IŞIKTAN KORKAR. Fişek atarak geri püskürt.',
          },
          {
            name: 'NÖBETÇİ-09 (Zırhlı Dev)',
            tag: 'KAPI KIRICI',
            tip: 'Açık kapıları itip geçebilir, yavaş ama ölümcüldür. Şok Cihazıyla 4.8 sn felç et!',
          },
        ];
        dom.invBestiaryList.innerHTML = threats
          .map(
            (t) =>
              `<div class="inv-info-row"><div class="inv-info-head"><span>${t.name}</span><span style="color:#f5a623">${t.tag}</span></div><div class="inv-info-sub">${t.tip}</div></div>`
          )
          .join('');
      }
    }
  }

  renderStationMap() {
    const canvas = dom.invMapCanvas;
    if (!canvas || !this.world) return;
    const ctx = canvas.getContext('2d');
    const w = canvas.width;
    const h = canvas.height;
    ctx.fillStyle = '#070b0f';
    ctx.fillRect(0, 0, w, h);

    const rows = STATION_GRID.length;
    const cols = STATION_GRID[0].length;
    const cellPx = Math.floor(Math.min((w - 24) / cols, (h - 20) / rows));
    const offX = Math.floor((w - cols * cellPx) * 0.5);
    const offY = Math.floor((h - rows * cellPx) * 0.5);

    for (let gz = 0; gz < rows; gz++) {
      for (let gx = 0; gx < cols; gx++) {
        const ch = STATION_GRID[gz][gx];
        if (ch === '#') {
          ctx.fillStyle = '#25323f';
          ctx.fillRect(offX + gx * cellPx, offY + gz * cellPx, cellPx - 0.5, cellPx - 0.5);
        } else {
          ctx.fillStyle = ch === 'E' ? '#173626' : '#0f161e';
          ctx.fillRect(offX + gx * cellPx, offY + gz * cellPx, cellPx, cellPx);
        }
      }
    }

    const toPx = (wx, wz) => {
      const g = worldToGrid(wx, wz);
      return {
        x: offX + (g.gx + 0.5) * cellPx,
        y: offY + (g.gz + 0.5) * cellPx,
      };
    };

    // Room labels
    ctx.font = 'bold 8px monospace';
    ctx.textAlign = 'center';
    ctx.fillStyle = 'rgba(180, 200, 215, 0.72)';
    const labels = [
      ['GİRİŞ', 4, 3],
      ['KOĞUŞ', 4, 9.5],
      ['MORG', 4, 15.5],
      ['REVİR', 10.5, 4.5],
      ['SUNUCU', 17, 3.5],
      ['JENERATÖR', 17, 13],
      ['TAHLİYE', 10.5, 16.5],
    ];
    labels.forEach(([txt, gx, gz]) => {
      ctx.fillText(txt, offX + (gx + 0.5) * cellPx, offY + (gz + 0.5) * cellPx);
    });

    // Doors
    (this.world.doors || []).forEach((d) => {
      const p = toPx(d.x, d.z);
      ctx.fillStyle = d.unlocked ? '#69f0ae' : d.reqKeycard === 1 ? '#4fc3f7' : '#ff5252';
      ctx.fillRect(p.x - 3.5, p.y - 3.5, 7, 7);
    });

    // Objectives (Panel, Server, Exit)
    const marks = [
      [this.world.panelPos, '#f5a623'],
      [this.world.serverTerminalPos, '#f5a623'],
      [this.world.airlockPos, '#f5a623'],
    ];
    marks.forEach(([pos, col]) => {
      if (!pos) return;
      const p = toPx(pos.x, pos.z);
      ctx.fillStyle = col;
      ctx.beginPath();
      ctx.arc(p.x, p.y, 4, 0, Math.PI * 2);
      ctx.fill();
    });

    // Living NPCs
    (this.npcs || []).forEach((npc) => {
      const p = toPx(npc.x, npc.z);
      ctx.fillStyle = '#00e5ff';
      ctx.beginPath();
      ctx.arc(p.x, p.y, 3.5, 0, Math.PI * 2);
      ctx.fill();
    });

    // Player dot & facing cone
    const pp = toPx(this.player.x, this.player.z);
    const fx = -Math.sin(this.player.yaw);
    const fz = -Math.cos(this.player.yaw);
    ctx.strokeStyle = 'rgba(57, 255, 136, 0.55)';
    ctx.lineWidth = 2;
    ctx.beginPath();
    ctx.moveTo(pp.x, pp.y);
    ctx.lineTo(pp.x + fx * 14, pp.y + fz * 14);
    ctx.stroke();

    ctx.fillStyle = '#39ff88';
    ctx.beginPath();
    ctx.arc(pp.x, pp.y, 4.5, 0, Math.PI * 2);
    ctx.fill();
  }

  async initSession(config) {
    this.destroySession();
    this.mode = config.mode;
    this.sensitivity = config.sensitivity || 1.0;
    if (config.orientationMode) {
      this.setOrientationMode(config.orientationMode);
    }
    if (config.graphics) {
      this.setGraphics(config.graphics);
    }

    let stream = null;
    if (config.mode !== 'OFFLINE') {
      stream = await this.sound.initMic(!!config.micEnabled);
      dom.micRow.classList.remove('hidden');
    } else {
      dom.micRow.classList.add('hidden');
    }

    this.network = new P2PNetworkManager({
      onStatus: (status) => {
        this.role = status.role;
        if (bridge) bridge.onSessionStatus(JSON.stringify(status));
      },
      onPacket: (peerId, pkt) => this.handleNetworkPacket(peerId, pkt),
      onRemoteStream: (peerId, name, remoteStream) => {
        this.sound.attachRemoteVoice(peerId, name, remoteStream);
      },
      onPeerLeft: (peerId) => {
        this.sound.detachRemoteVoice(peerId);
        const av = this.remotePlayers.get(peerId);
        if (av) {
          this.scene.remove(av.group);
          this.remotePlayers.delete(peerId);
        }
      },
    });

    try {
      await this.network.start(config, stream);
      if (config.mode === 'OFFLINE') {
        let saved = null;
        if (config.savedState) {
          try {
            saved = typeof config.savedState === 'string' ? JSON.parse(config.savedState) : config.savedState;
          } catch (_) {
            saved = null;
          }
        }
        this.seed = (saved && saved.seed) ? saved.seed : (Date.now() & 0xfffffff);
        this.beginMatch(this.seed, saved);
      }
    } catch (err) {
      if (bridge) {
        bridge.onSessionStatus(
          JSON.stringify({
            role: this.role,
            roomCode: config.roomCode || '---',
            connected: false,
            message: err.message || 'Bağlantı hatası',
            phase: 'WAITING_LOBBY',
            players: [],
          })
        );
      }
    }
  }

  hostStartMatch() {
    if (!this.network || this.network.role !== 'HOST') return;
    this.seed = Date.now() & 0xfffffff;
    this.network.phase = 'PLAYING';
    this.network.broadcast({ type: 'START_MATCH', seed: this.seed });
    this.network.emitStatus(true, 'Görev başladı!');
    this.beginMatch(this.seed, null);
  }

  beginMatch(seed, savedState = null) {
    this.seed = seed;
    this.phase = 'PLAYING';
    this.resetAchRunTracker();
    this.fusesInstalled = savedState ? Math.min(3, Math.max(0, savedState.fusesInstalled || 0)) : 0;
    this.serverBooted = !!(savedState && savedState.serverBooted);
    this.alarmActive = !!(savedState && savedState.alarmActive);
    this.discoveredDigits =
      savedState && Array.isArray(savedState.discoveredDigits) && savedState.discoveredDigits.length === 4
        ? savedState.discoveredDigits.map((d) => String(d))
        : ['?', '?', '?', '?'];
    this.airlockOpen = !!(savedState && savedState.airlockOpen);
    this.keypadOpen = false;
    const savedElapsed = savedState ? Math.max(0, Number(savedState.elapsedSeconds) || 0) : 0;
    this.elapsedSeconds = savedElapsed;
    this.startTimeMs = performance.now() - savedElapsed * 1000;
    this.lastFrameMs = performance.now();
    this.lastAutoSaveAt = performance.now();
    this.cameraShake = 0;
    this.stepImpact = 0;
    this.stepSide = 1;
    this.damageFlash = 0;
    this.cameraRoll = 0;
    this.lastExhaustWarnAt = 0;
    this.lastCreakAt = performance.now() + 8500;
    this.subtitleQueue = [];
    this.sound.stopEmergencySiren();

    if (this.world) this.world.dispose();
    if (this.effects) this.effects.dispose();
    this.world = buildQuarantineStation(this.scene, seed);
    this.effects = new HorrorEffectsManager(this.scene);
    if (this.world.steamVentCoords) {
      this.world.steamVentCoords.forEach((v) => this.effects.registerSteamVent(v.x, v.y, v.z, v.color));
    }
    if (this.world.sparkCoords) {
      this.world.sparkCoords.forEach((s) => this.effects.registerSparkSource(s.x, s.y, s.z, s.color));
    }
    if (this.world.fallenGuardPos) {
      const fg = this.world.fallenGuardPos;
      this.world.group.add(buildFallenGuardProp(fg.x, fg.z, fg.rotY));
    }
    this.npcs = (this.world.npcSpecs || []).map((cfg) => new StationNpc(this.world.group, cfg));
    this.applyWorldGraphics();
    this.updateFpsBadge();

    // Spawn inside the spacious 22m x 17m Ana Karantina Holü (4, 3) or restore checkpoint position
    const spawn = gridToWorld(4, 3);
    this.player = this.createInitialPlayer(spawn.x, spawn.z);

    if (savedState && savedState.player) {
      const sp = savedState.player;
      const sx = Number(sp.x);
      const sz = Number(sp.z);
      if (Number.isFinite(sx) && Number.isFinite(sz) && !checkCollision(sx, sz, 0.42, this.airlockOpen, this.world.doors)) {
        this.player.x = sx;
        this.player.z = sz;
      }
      if (Number.isFinite(sp.yaw)) this.player.yaw = sp.yaw;
      if (Number.isFinite(sp.pitch)) this.player.pitch = Math.max(-1.25, Math.min(1.25, sp.pitch));
      if (Number.isFinite(sp.health)) this.player.health = Math.max(10, Math.min(100, sp.health));
      if (Number.isFinite(sp.sanity)) this.player.sanity = Math.max(5, Math.min(100, sp.sanity));
      if (Number.isFinite(sp.stamina)) this.player.stamina = Math.max(0, Math.min(100, sp.stamina));
      if (Number.isFinite(sp.battery)) this.player.battery = Math.max(0, Math.min(100, sp.battery));
      this.player.flashlightOn = sp.flashlightOn !== undefined ? !!sp.flashlightOn : true;
      this.player.uvMode = !!sp.uvMode;
      this.player.crouching = !!sp.crouching;
      this.player.exhausted = !!sp.exhausted || this.player.stamina < 6;
      this.player.fusesCarried = Math.max(0, Number(sp.fusesCarried) || 0);
      this.player.flares = Number.isFinite(sp.flares) ? Math.max(0, sp.flares) : 2;
      this.player.taserCharges = Number.isFinite(sp.taserCharges) ? Math.max(0, sp.taserCharges) : 2;
      this.player.batteries = Number.isFinite(sp.batteries) ? Math.max(0, sp.batteries) : 1;
      this.player.medkits = Number.isFinite(sp.medkits) ? Math.max(0, sp.medkits) : 0;
      this.player.pills = Number.isFinite(sp.pills) ? Math.max(0, sp.pills) : 1;
      this.player.keycards = Array.isArray(sp.keycards) ? sp.keycards.map(Number) : [];
    }
    this.handYawLag = this.player.yaw;
    this.handPitchLag = this.player.pitch;

    if (savedState && this.world) {
      const fuseSet = new Set(savedState.collectedFuseIds || []);
      this.world.fuseItems.forEach((f) => {
        if (fuseSet.has(f.id)) {
          f.collected = true;
          f.mesh.visible = false;
        }
      });
      const supSet = new Set(savedState.collectedSupplyIds || []);
      this.world.supplyItems.forEach((s) => {
        if (supSet.has(s.id)) {
          s.collected = true;
          s.mesh.visible = false;
        }
      });
      const cardSet = new Set(savedState.collectedKeycardIds || []);
      (this.world.keycards || []).forEach((k) => {
        if (cardSet.has(k.id)) {
          k.collected = true;
          k.mesh.visible = false;
          if (!this.player.keycards.includes(k.level)) this.player.keycards.push(k.level);
        }
      });
      const unlockedSet = new Set(savedState.unlockedDoorIds || []);
      const openSet = new Set(savedState.openDoorIds || []);
      (this.world.doors || []).forEach((d) => {
        if (unlockedSet.has(d.id)) {
          d.unlocked = true;
          d.ledMat.color.setHex(0x39ff88);
        }
        if (openSet.has(d.id)) {
          d.isOpen = true;
          d.openProgress = 1;
          d.leftPivot.rotation.y = -1.62;
          d.rightPivot.rotation.y = 1.62;
        }
      });
      const npcSet = new Set(savedState.talkedNpcIds || []);
      this.npcs.forEach((n) => {
        if (npcSet.has(n.id)) n.talked = true;
      });
      const loreSet = new Set(savedState.collectedLoreIds || []);
      this.world.loreItems.forEach((l) => {
        if (loreSet.has(l.id)) {
          l.collected = true;
          l.mesh.visible = false;
        }
      });
      const clueSet = new Set(savedState.discoveredClueIds || []);
      this.world.clueItems.forEach((c) => {
        if (clueSet.has(c.id)) {
          c.discovered = true;
          this.discoveredDigits[c.slotIndex] = c.digit;
        }
      });
      this.updateFusePanelVisuals();
      if (this.serverBooted && this.world.serverScreenMesh) {
        this.world.serverScreenMesh.material.map = createTerminalScreenTexture(true);
        this.world.serverScreenMesh.material.needsUpdate = true;
      }
      if (this.airlockOpen && this.world.airlockMeshes) {
        this.world.airlockMeshes.forEach((m) => { m.visible = false; });
      }
      if (this.alarmActive) {
        this.sound.startEmergencySiren();
      }
    }

    if (this.monster) this.monster.dispose();
    this.monster = new YankiMonsterAI(this.scene, this.world.patrolWaypoints);

    if (this.stalker) this.stalker.dispose();
    this.stalker = new GolgeStalkerAI(this.scene, this.world.stalkerWaypoints);

    if (this.crawler) this.crawler.dispose();
    this.crawler = new SurungenAI(this.scene, this.world.crawlerWaypoints);

    if (this.enforcer) this.enforcer.dispose();
    this.enforcer = new NobetciAI(this.scene, this.world.enforcerWaypoints);

    // Ensure monsters don't spawn right on top of a loaded player checkpoint
    if (savedState) {
      const pickSafePoint = (pts) =>
        pts.reduce((best, pt) => {
          const dBest = Math.hypot(best.x - this.player.x, best.z - this.player.z);
          const dPt = Math.hypot(pt.x - this.player.x, pt.z - this.player.z);
          return dPt > dBest ? pt : best;
        }, pts[0]);
      [
        [this.monster, this.world.patrolWaypoints],
        [this.stalker, this.world.stalkerWaypoints],
        [this.crawler, this.world.crawlerWaypoints],
        [this.enforcer, this.world.enforcerWaypoints],
      ].forEach(([m, wps]) => {
        if (m && Math.hypot(m.x - this.player.x, m.z - this.player.z) < 9.0) {
          const farPt = pickSafePoint(wps);
          m.x = farPt.x;
          m.z = farPt.z;
        }
      });
    }

    dom.btnFlashlight.classList.toggle('active', this.player.flashlightOn);
    dom.btnFlashlight.classList.toggle('uv-on', this.player.uvMode);
    if (dom.btnUv) dom.btnUv.classList.toggle('active', this.player.uvMode);
    dom.btnCrouch.classList.toggle('active', this.player.crouching);
    dom.btnSprint.classList.remove('active');
    dom.lockerOverlay.classList.add('hidden');
    dom.hudLayer.classList.remove('hidden');
    this.updateToolHud();

    if (savedState) {
      this.queueSubtitle(
        'KAYIT YÜKLENDİ',
        `Kaldığın yerden devam ediyorsun (${this.fusesInstalled}/3 Sigorta).`
      );
    } else {
      this.queueStory([
        {
          speaker: 'KOMUTA MERKEZİ',
          text: 'İstasyonda 4 yaratık serbest: Yankı-01, Gölge-04, Sürüngen-07 ve Nöbetçi-09! Önce yanındaki Dr. Selin ile konuş.',
        },
        {
          speaker: 'KOMUTA MERKEZİ',
          text: 'Morg ve Jeneratör kapıları anahtar kartı gerektirir. Fişek, Şok Cihazı ve UV Feneri hayatta kalmak için kullan!',
        },
      ]);
    }

    this.running = true;
    requestAnimationFrame((t) => this.loop(t));
  }

  buildSavePayload() {
    if (!this.world || !this.player || !this.player.alive || this.mode !== 'OFFLINE') return null;
    const pGrid = worldToGrid(this.player.x, this.player.z);
    const px = this.player.hiding && this.player.activeLocker ? this.player.activeLocker.exitX : this.player.x;
    const pz = this.player.hiding && this.player.activeLocker ? this.player.activeLocker.exitZ : this.player.z;
    return {
      version: 3,
      seed: this.seed,
      savedAtMs: Date.now(),
      elapsedSeconds: this.elapsedSeconds,
      roomName: getRoomNameAt(pGrid.gx, pGrid.gz),
      fusesInstalled: this.fusesInstalled,
      serverBooted: this.serverBooted,
      alarmActive: this.alarmActive,
      airlockOpen: this.airlockOpen,
      discoveredDigits: this.discoveredDigits,
      collectedFuseIds: this.world.fuseItems.filter((f) => f.collected).map((f) => f.id),
      collectedSupplyIds: this.world.supplyItems.filter((s) => s.collected).map((s) => s.id),
      collectedKeycardIds: (this.world.keycards || []).filter((k) => k.collected).map((k) => k.id),
      unlockedDoorIds: (this.world.doors || []).filter((d) => d.unlocked).map((d) => d.id),
      openDoorIds: (this.world.doors || []).filter((d) => d.isOpen).map((d) => d.id),
      talkedNpcIds: this.npcs.filter((n) => n.talked).map((n) => n.id),
      collectedLoreIds: this.world.loreItems.filter((l) => l.collected).map((l) => l.id),
      discoveredClueIds: this.world.clueItems.filter((c) => c.discovered).map((c) => c.id),
      player: {
        x: px,
        z: pz,
        yaw: this.player.yaw,
        pitch: this.player.pitch,
        health: Math.round(this.player.health),
        sanity: Math.round(this.player.sanity),
        stamina: Math.round(this.player.stamina),
        battery: Math.round(this.player.battery),
        batteries: this.player.batteries,
        medkits: this.player.medkits,
        pills: this.player.pills,
        flashlightOn: this.player.flashlightOn,
        uvMode: this.player.uvMode,
        crouching: this.player.crouching,
        exhausted: this.player.exhausted,
        fusesCarried: this.player.fusesCarried,
        flares: this.player.flares,
        taserCharges: this.player.taserCharges,
        keycards: this.player.keycards,
      },
    };
  }

  saveNow(silent = false) {
    if (this.mode !== 'OFFLINE' || this.phase !== 'PLAYING' || !this.player.alive) return false;
    const payload = this.buildSavePayload();
    if (!payload) return false;
    if (bridge && bridge.onSaveState) {
      bridge.onSaveState(JSON.stringify(payload));
    }
    if (!silent) {
      this.sound.playClick(740);
      if (bridge) bridge.triggerHaptic('pickup');
      this.queueSubtitle('KAYIT SİSTEMİ', `İlerleme kaydedildi (${payload.roomName}).`);
    }
    return true;
  }

  handleNetworkPacket(peerId, pkt) {
    if (pkt.type === 'START_MATCH') {
      this.network.phase = 'PLAYING';
      this.network.emitStatus(true, 'İstasyona giriş yapılıyor...');
      this.beginMatch(pkt.seed);
      return;
    }

    if (pkt.type === 'CLIENT_STATE' && this.role === 'HOST') {
      let av = this.remotePlayers.get(peerId);
      if (!av) {
        av = this.createRemoteAvatar(pkt.name || 'Oyuncu');
        this.remotePlayers.set(peerId, av);
      }
      av.data = { ...pkt, id: peerId };
      return;
    }

    if (pkt.type === 'HOST_SNAPSHOT' && this.role === 'CLIENT') {
      if (this.monster && pkt.monster) {
        this.monster.applyNetworkState(pkt.monster.x, pkt.monster.z, pkt.monster.yaw, pkt.monster.state);
      }
      if (this.stalker && pkt.stalker) {
        this.stalker.applyNetworkState(pkt.stalker.x, pkt.stalker.z, pkt.stalker.yaw, pkt.stalker.state);
      }
      if (this.crawler && pkt.crawler) {
        this.crawler.applyNetworkState(pkt.crawler.x, pkt.crawler.z, pkt.crawler.yaw, pkt.crawler.state);
      }
      if (this.enforcer && pkt.enforcer) {
        this.enforcer.applyNetworkState(pkt.enforcer.x, pkt.enforcer.z, pkt.enforcer.yaw, pkt.enforcer.state);
      }
      this.fusesInstalled = pkt.fusesInstalled;
      if (pkt.serverBooted && !this.serverBooted) {
        this.onServerActivatedEffects();
      }
      this.discoveredDigits = pkt.discoveredDigits;
      this.airlockOpen = pkt.airlockOpen;
      if (this.world) {
        this.world.fuseItems.forEach((f, idx) => {
          if (pkt.fusesCollected[idx] && !f.collected) {
            f.collected = true;
            f.mesh.visible = false;
          }
        });
        this.world.supplyItems.forEach((s, idx) => {
          if (pkt.suppliesCollected[idx] && !s.collected) {
            s.collected = true;
            s.mesh.visible = false;
          }
        });
        if (this.world.keycards && Array.isArray(pkt.keycardsCollected)) {
          let cardUpdated = false;
          this.world.keycards.forEach((k, idx) => {
            if (pkt.keycardsCollected[idx] && !k.collected) {
              k.collected = true;
              k.mesh.visible = false;
              if (!this.player.keycards.includes(k.level)) {
                this.player.keycards.push(k.level);
                cardUpdated = true;
              }
            }
          });
          if (cardUpdated) this.updateToolHud();
        }
        if (this.world.doors && Array.isArray(pkt.doors)) {
          this.world.doors.forEach((d, idx) => {
            const sd = pkt.doors[idx];
            if (!sd) return;
            if (sd.unlocked && !d.unlocked) {
              d.unlocked = true;
              d.ledMat.color.setHex(0x39ff88);
            }
            if (sd.isOpen !== d.isOpen) {
              d.isOpen = !!sd.isOpen;
              this.sound.playDoorSound(d.isOpen, false);
            }
          });
        }
        this.updateFusePanelVisuals();
        if (this.airlockOpen && this.world.airlockMeshes) {
          this.world.airlockMeshes.forEach((m) => { m.visible = false; });
        }
      }
      const myId = this.network.getMyId();
      for (const rp of pkt.players) {
        if (rp.id === myId) {
          if (!rp.alive && this.player.alive) {
            this.onLocalEliminated();
          }
          continue;
        }
        let av = this.remotePlayers.get(rp.id);
        if (!av) {
          av = this.createRemoteAvatar(rp.name);
          this.remotePlayers.set(rp.id, av);
        }
        av.data = rp;
      }
      return;
    }

    if (pkt.type === 'ACTION' && this.role === 'HOST') {
      this.processActionOnHost(pkt.action, pkt.targetId, pkt);
      return;
    }

    if (pkt.type === 'FLARE_EVENT' && this.role === 'CLIENT') {
      if (pkt.senderId !== this.network.getMyId() && this.effects && pkt.origin && pkt.dir) {
        this.effects.throwFlare(
          new THREE.Vector3(pkt.origin.x, pkt.origin.y, pkt.origin.z),
          new THREE.Vector3(pkt.dir.x, pkt.dir.y, pkt.dir.z),
          (x, z, r) => checkCollision(x, z, r, this.airlockOpen, this.world ? this.world.doors : null)
        );
      }
      return;
    }

    if (pkt.type === 'PLAYER_HIT' && pkt.targetId === this.network.getMyId()) {
      this.applyLocalHit(pkt.attacker);
      return;
    }

    if (pkt.type === 'MIMIC_EVENT') {
      const speaker = this.sound.playSkinwalkerMimic(pkt.speakerName);
      this.queueSubtitle('YANKI-01 TAKLİT', `(${speaker} sesiyle): "...yardım edin... buradayım..."`);
      return;
    }

    if (pkt.type === 'MATCH_OVER') {
      this.endMatch(pkt.escaped, pkt.reason, pkt.survivorsCount, pkt.totalPlayers);
    }
  }

  createRemoteAvatar(name) {
    const group = new THREE.Group();
    const suit = new THREE.Mesh(
      new THREE.CylinderGeometry(0.26, 0.28, 1.45, 10),
      new THREE.MeshStandardMaterial({ color: 0x2d4a3e, roughness: 0.65 })
    );
    suit.position.y = 0.75;
    const head = new THREE.Mesh(
      new THREE.SphereGeometry(0.2, 10, 10),
      new THREE.MeshStandardMaterial({ color: 0x9fb0b8 })
    );
    head.position.y = 1.65;
    const visor = new THREE.Mesh(
      new THREE.BoxGeometry(0.22, 0.08, 0.08),
      new THREE.MeshBasicMaterial({ color: 0x39ff88, toneMapped: false })
    );
    visor.position.set(0, 1.66, 0.17);

    const spot = new THREE.SpotLight(0xffe7b8, 4.5, 18, Math.PI / 5.0, 0.55);
    spot.position.set(0, 1.4, 0.25);
    const tgt = new THREE.Object3D();
    tgt.position.set(0, 1.2, 6);
    group.add(suit, head, visor, spot, tgt);
    spot.target = tgt;
    this.scene.add(group);
    return {
      group,
      spot,
      data: { x: 0, z: 0, yaw: 0, flashlightOn: true, alive: true, hiding: false, name },
    };
  }

  processActionOnHost(action, targetId, pkt = null) {
    if (!this.world) return;
    if (action === 'PICK_FUSE') {
      const f = this.world.fuseItems.find((item) => item.id === targetId && !item.collected);
      if (f) {
        f.collected = true;
        f.mesh.visible = false;
      }
    } else if (action === 'INSTALL_FUSE') {
      if (this.fusesInstalled < 3) {
        this.fusesInstalled++;
        this.updateFusePanelVisuals();
      }
    } else if (action === 'BOOT_SERVER') {
      if (this.fusesInstalled >= 3 && !this.serverBooted) {
        this.onServerActivatedEffects();
      }
    } else if (action === 'PICK_SUPPLY') {
      const s = this.world.supplyItems.find((item) => item.id === targetId && !item.collected);
      if (s) {
        s.collected = true;
        s.mesh.visible = false;
      }
    } else if (action === 'PICK_KEYCARD') {
      const k = (this.world.keycards || []).find((item) => item.id === targetId && !item.collected);
      if (k) {
        k.collected = true;
        k.mesh.visible = false;
        if (!this.player.keycards.includes(k.level)) {
          this.player.keycards.push(k.level);
          this.updateToolHud();
        }
      }
    } else if (action === 'DOOR_TOGGLE') {
      const d = (this.world.doors || []).find((item) => item.id === targetId && item.unlocked);
      if (d) {
        d.isOpen = !d.isOpen;
        this.sound.playDoorSound(d.isOpen, false);
      }
    } else if (action === 'DOOR_UNLOCK') {
      const d = (this.world.doors || []).find((item) => item.id === targetId);
      if (d) {
        this.world.doors.forEach((other) => {
          if (other.id === d.id || (d.lockGroup && other.lockGroup === d.lockGroup)) {
            other.unlocked = true;
            other.ledMat.color.setHex(0x39ff88);
          }
        });
        d.isOpen = true;
        this.sound.playKeycardScan(true);
        this.sound.playDoorSound(true, false);
      }
    } else if (action === 'THROW_FLARE' && pkt && pkt.origin && pkt.dir) {
      if (this.effects) {
        this.effects.throwFlare(
          new THREE.Vector3(pkt.origin.x, pkt.origin.y, pkt.origin.z),
          new THREE.Vector3(pkt.dir.x, pkt.dir.y, pkt.dir.z),
          (x, z, r) => checkCollision(x, z, r, this.airlockOpen, this.world ? this.world.doors : null)
        );
      }
      if (this.network) {
        this.network.broadcast({
          type: 'FLARE_EVENT',
          senderId: pkt.senderId || '',
          origin: pkt.origin,
          dir: pkt.dir,
        });
      }
    } else if (action === 'TASER_HIT') {
      const map = {
        monster: this.monster,
        stalker: this.stalker,
        crawler: this.crawler,
        enforcer: this.enforcer,
      };
      const struck = map[targetId];
      if (struck && struck.applyTaserStun) {
        struck.applyTaserStun(4.8);
      }
    } else if (action === 'READ_CLUE') {
      const c = this.world.clueItems.find((item) => item.id === targetId);
      if (c) {
        c.discovered = true;
        this.discoveredDigits[c.slotIndex] = c.digit;
      }
    } else if (action === 'TRY_CODE') {
      if (targetId === this.world.exitCode && this.fusesInstalled >= 3 && this.serverBooted) {
        this.airlockOpen = true;
        if (this.world.airlockMeshes) {
          this.world.airlockMeshes.forEach((m) => { m.visible = false; });
        }
      }
    } else if (action === 'ESCAPED' && this.airlockOpen && this.phase === 'PLAYING') {
      const survivors = 1 + Array.from(this.remotePlayers.values()).filter((a) => a.data.alive).length;
      const total = 1 + this.remotePlayers.size;
      const reason = 'Ekip Karantina İstasyonu tahliye kapısını aşıp yüzeye ulaştı!';
      if (this.network) {
        this.network.broadcast({
          type: 'MATCH_OVER',
          escaped: true,
          reason,
          survivorsCount: survivors,
          totalPlayers: total,
        });
      }
      this.endMatch(true, reason, survivors, total);
    }
  }

  onServerActivatedEffects() {
    this.serverBooted = true;
    this.alarmActive = true;
    this.trackAchDelta('serverBoots', 1);
    this.flushAchMetrics(true);
    this.sound.playPowerUp();
    this.sound.startEmergencySiren();
    this.cameraShake = Math.max(this.cameraShake, 0.35);
    if (this.world && this.world.serverScreenMesh) {
      this.world.serverScreenMesh.material.map = createTerminalScreenTexture(true);
      this.world.serverScreenMesh.material.needsUpdate = true;
    }
    this.queueStory([
      {
        speaker: 'SİSTEM UYARISI',
        text: 'SUNUCU ÇEVRİMİÇİ! Tahliye Kilidi enerjilendi — acil durum sirenleri devrede!',
      },
      {
        speaker: 'KOMUTA MERKEZİ',
        text: 'Dikkat! Sirenler Yankı-01 ve Gölge-04’ü harekete geçirdi. Şifreyi girip kaçın!',
      },
    ]);
  }

  updateFusePanelVisuals() {
    if (!this.world) return;
    this.world.fuseSlotMeshes.forEach((slot, idx) => {
      slot.material.emissive.setHex(idx < this.fusesInstalled ? 0x39ff88 : 0xe53935);
    });
  }

  applyLocalHit(attackerName) {
    if (!this.player.alive) return;
    if (this.player.hiding) this.exitLocker();
    if (this.achTracker) this.achTracker.runDamageTaken = true;

    this.player.health = Math.max(0, this.player.health - 40);
    this.player.sanity = Math.max(0, this.player.sanity - 18);
    this.player.adrenalineTimer = 2.4;
    this.cameraShake = 0.72;
    this.damageFlash = 1.0;
    this.sound.playDamageHit();
    if (bridge) bridge.triggerHaptic('jumpscare');

    dom.glitchFlash.style.opacity = '1';
    setTimeout(() => { dom.glitchFlash.style.opacity = '0'; }, 340);

    if (this.player.health <= 0) {
      this.onLocalEliminated(attackerName);
    } else {
      this.queueSubtitle(
        'KRİTİK HASAR',
        `${attackerName} saldırdı! (${Math.round(this.player.health)}% Can) — Adrenalinle hemen kaç!`
      );
    }
  }

  onLocalEliminated(attackerName = 'Yankı-01') {
    this.player.alive = false;
    this.player.health = 0;
    this.player.flashlightOn = false;
    if (this.player.hiding) this.exitLocker();
    this.sound.playJumpscare();
    if (bridge) bridge.triggerHaptic('jumpscare');
    dom.glitchFlash.style.opacity = '1';
    setTimeout(() => { dom.glitchFlash.style.opacity = '0'; }, 450);
    this.queueSubtitle('SİNYAL KAYBI', `${attackerName} tarafından yakalandın!`);
  }

  enterLocker(locker) {
    locker.swingTimer = 0.65;
    if (this.achTracker) {
      this.achTracker.runLockerUsed = true;
      const nearest = Math.min(
        this.monster ? Math.hypot(this.monster.x - this.player.x, this.monster.z - this.player.z) : 99,
        this.stalker ? Math.hypot(this.stalker.x - this.player.x, this.stalker.z - this.player.z) : 99,
        this.crawler ? Math.hypot(this.crawler.x - this.player.x, this.crawler.z - this.player.z) : 99,
        this.enforcer ? Math.hypot(this.enforcer.x - this.player.x, this.enforcer.z - this.player.z) : 99
      );
      if (nearest < 6.0) this.trackAchFlag('flag_locker_close_escape');
    }
    this.trackAchDelta('lockerHides', 1);
    this.flushAchMetrics(true);
    this.player.hiding = true;
    this.player.activeLocker = locker;
    this.player.x = locker.x;
    this.player.z = locker.z;
    this.player.yaw = locker.yaw;
    this.player.crouching = false;
    this.player.sprinting = false;
    this.player.sprintToggled = false;
    dom.btnSprint.classList.remove('active');
    dom.btnCrouch.classList.remove('active');
    dom.lockerOverlay.classList.remove('hidden');
    this.sound.playLockerDoor(true);
    this.queueSubtitle('GİZLENME', 'Dolaba saklandın. Feneri kapatırsan yaratıklar seni görmez!');
  }

  exitLocker() {
    if (this.player.activeLocker) {
      this.player.activeLocker.swingTimer = 0.65;
      this.player.x = this.player.activeLocker.exitX;
      this.player.z = this.player.activeLocker.exitZ;
    }
    this.player.hiding = false;
    this.player.activeLocker = null;
    dom.lockerOverlay.classList.add('hidden');
    this.sound.playLockerDoor(false);
  }

  submitKeypadCode(code) {
    this.keypadOpen = false;
    if (!this.world) return;
    if (this.fusesInstalled < 3) {
      this.sound.playClick(190);
      this.queueSubtitle('SİSTEM', 'Önce Jeneratör Holü’ne 3 sigortayı takmalısın!');
      return;
    }
    if (!this.serverBooted) {
      this.sound.playClick(190);
      this.queueSubtitle('SİSTEM', 'Önce Sunucu Salonu’ndaki ana terminali açmalısın!');
      return;
    }
    if (code === this.world.exitCode) {
      this.sound.playPickup(true);
      this.sound.playPowerUp();
      this.airlockOpen = true;
      this.cameraShake = 0.45;
      if (this.world.airlockMeshes) {
        this.world.airlockMeshes.forEach((m) => { m.visible = false; });
      }
      if (this.role === 'CLIENT') {
        this.network.sendToHost({ type: 'ACTION', action: 'TRY_CODE', targetId: code });
      }
      this.saveNow(true);
      this.queueSubtitle('TAHLİYE AÇILDI', 'DEV HANGAR KAPISI AÇILDI! Yaratıklar peşinde — hemen koş!');
    } else {
      if (this.achTracker) this.achTracker.runKeypadFails++;
      this.sound.playClick(160);
      this.player.sanity = Math.max(0, this.player.sanity - 10);
      this.cameraShake = 0.25;
      this.queueSubtitle('HATALI ŞİFRE', 'Yanlış kod! Alarm sesi yaratıkların dikkatini çekti!');
    }
  }

  closeKeypad() {
    this.keypadOpen = false;
  }

  setMicEnabled(enabled) {
    this.sound.setMicEnabled(enabled);
  }

  setSensitivity(val) {
    this.sensitivity = val;
  }

  setGraphics(gfx) {
    if (!gfx || !this.renderer) return;
    this.graphics = { ...this.graphics, ...gfx };
    const g = this.graphics;

    // 1. Resolution Supersampling (scales cleanly up to 4K UHD pixel budget!)
    const vp = this.getLogicalViewport();
    const w = vp.width;
    const h = vp.height;
    const baseDpr = window.devicePixelRatio || 1;
    const scale = Math.max(0.65, Math.min(2.5, Number(g.resolutionScale) || 1.5));
    let targetDpr = baseDpr * scale;
    const maxPixels4K = 3840 * 2160;
    if (w * h * targetDpr * targetDpr > maxPixels4K) {
      targetDpr = Math.sqrt(maxPixels4K / (w * h));
    }
    const maxTex = (this.renderer.capabilities && this.renderer.capabilities.maxTextureSize) || 4096;
    const maxDprByTex = Math.min((maxTex - 64) / w, (maxTex - 64) / h);
    targetDpr = Math.max(0.6, Math.min(3.5, Math.min(targetDpr, maxDprByTex)));

    this.renderer.setPixelRatio(targetDpr);
    this.renderer.setSize(w, h, false);
    this.renderer.toneMappingExposure = Math.max(0.85, Math.min(1.75, Number(g.exposure) || 1.34));

    if (this.postfx) {
      const isExtreme = g.preset === 'EXTREME_4K' || scale >= 2.2;
      const isUltra = g.preset === 'ULTRA' || scale >= 1.45;
      this.postfx.setQuality({
        bloomScale: isExtreme ? 0.65 : isUltra ? 0.48 : 0.35,
        bloomPasses: isExtreme ? 3 : isUltra ? 2 : 1,
        width: w,
        height: h,
      });
    }

    // 2. Shadow Map Resolution (0 .. 4096px 4K shadows)
    const reqShadow = Number(g.shadowResolution);
    if (!Number.isFinite(reqShadow) || reqShadow <= 0) {
      this.renderer.shadowMap.enabled = false;
      if (this.flashlight) this.flashlight.castShadow = false;
    } else {
      const clampedShadow = Math.min(maxTex, Math.max(512, reqShadow));
      this.renderer.shadowMap.enabled = true;
      if (this.flashlight) {
        this.flashlight.castShadow = true;
        if (this.flashlight.shadow.mapSize.x !== clampedShadow) {
          this.flashlight.shadow.mapSize.set(clampedShadow, clampedShadow);
          if (this.flashlight.shadow.map) {
            this.flashlight.shadow.map.dispose();
            this.flashlight.shadow.map = null;
          }
          this.flashlight.shadow.needsUpdate = true;
        }
        this.flashlight.shadow.radius = clampedShadow >= 4096 ? 2.8 : clampedShadow >= 2048 ? 2.4 : 1.7;
      }
    }

    // 3. Reflections & Volumetric Beam
    if (this.scene) {
      this.scene.environmentIntensity = g.reflectionsEnabled
        ? (g.preset === 'EXTREME_4K' ? 0.78 : 0.62)
        : 0.0;
    }

    this.applyWorldGraphics();
    this.updateFpsBadge();
  }

  applyWorldGraphics() {
    if (!this.world || !this.renderer) return;
    const g = this.graphics;
    const maxAniso = (this.renderer.capabilities && this.renderer.capabilities.getMaxAnisotropy)
      ? this.renderer.capabilities.getMaxAnisotropy()
      : 16;
    const af = Math.max(1, Math.min(maxAniso, Number(g.anisotropy) || 16));
    if (this.world.textures) {
      this.world.textures.forEach((tex) => {
        tex.anisotropy = af;
        tex.needsUpdate = true;
      });
    }
    if (this.world.puddleMat) {
      this.world.puddleMat.envMapIntensity = g.reflectionsEnabled
        ? (g.preset === 'EXTREME_4K' ? 2.25 : 1.85)
        : 0.15;
      this.world.puddleMat.roughness = g.reflectionsEnabled ? 0.06 : 0.45;
      this.world.puddleMat.needsUpdate = true;
    }
    if (this.world.lightShafts) {
      this.world.lightShafts.forEach((shaft) => {
        shaft.visible = !!g.volumetricBeamEnabled;
      });
    }
  }

  updateFpsBadge() {
    if (!dom.fpsBadge) return;
    const g = this.graphics;
    if (!g.showFpsCounter || this.phase !== 'PLAYING') {
      dom.fpsBadge.classList.add('hidden');
      return;
    }
    const vp = this.getLogicalViewport();
    const dpr = this.renderer ? this.renderer.getPixelRatio() : 1;
    const rw = Math.round(vp.width * dpr);
    const rh = Math.round(vp.height * dpr);
    const tag = rw >= 3400 || g.preset === 'EXTREME_4K'
      ? '4K'
      : rw >= 2400
      ? 'QHD'
      : rw >= 1800
      ? 'FHD+'
      : 'HD';
    const rotTag = this.virtualLandscape ? ' • 90°' : '';
    dom.fpsBadge.textContent = `${this.currentFps} FPS • ${rw}×${rh} (${tag})${rotTag}`;
    dom.fpsBadge.classList.remove('hidden');
  }

  queueStory(items) {
    this.subtitleQueue.push(...items);
    if (!this.subtitleTimeout) {
      this.advanceSubtitle();
    }
  }

  queueSubtitle(speaker, text) {
    this.subtitleQueue = [{ speaker, text }];
    clearTimeout(this.subtitleTimeout);
    this.subtitleTimeout = null;
    this.advanceSubtitle();
  }

  advanceSubtitle() {
    if (this.subtitleQueue.length === 0) {
      dom.subtitle.classList.add('hidden');
      this.subtitleTimeout = null;
      return;
    }
    const next = this.subtitleQueue.shift();
    dom.subtitleSpeaker.textContent = next.speaker;
    dom.subtitleText.textContent = next.text;
    dom.subtitle.classList.remove('hidden');
    clearTimeout(this.subtitleTimeout);
    this.subtitleTimeout = setTimeout(() => this.advanceSubtitle(), 4200);
  }

  loop(nowMs) {
    if (!this.running) return;
    const maxFps = (this.graphics && this.graphics.maxFps) || 60;
    if (maxFps < 110 && this.lastRenderAt > 0) {
      const minFrameMs = 1000 / maxFps;
      if (nowMs - this.lastRenderAt < minFrameMs * 0.92) {
        requestAnimationFrame((t) => this.loop(t));
        return;
      }
    }
    this.lastRenderAt = nowMs;
    this.fpsFrames++;
    if (this.fpsSampleAt === 0) this.fpsSampleAt = nowMs;
    if (nowMs - this.fpsSampleAt >= 600) {
      this.currentFps = Math.max(1, Math.round((this.fpsFrames * 1000) / (nowMs - this.fpsSampleAt)));
      this.fpsFrames = 0;
      this.fpsSampleAt = nowMs;
      this.updateFpsBadge();
    }

    const dt = Math.min(0.05, (nowMs - this.lastFrameMs) / 1000);
    this.lastFrameMs = nowMs;
    this.elapsedSeconds = Math.floor((nowMs - this.startTimeMs) / 1000);

    const micLevel = this.sound.sampleMicLevel();

    let movingMag = 0;
    let activeSprint = false;

    if (this.player.alive && !this.keypadOpen && !this.player.hiding) {
      this.player.adrenalineTimer = Math.max(0, this.player.adrenalineTimer - dt);
      const isMovingInput = Math.abs(this.joy.dx) > 0.1 || Math.abs(this.joy.dy) > 0.1;

      if (this.player.exhausted && this.player.stamina >= 34) {
        this.player.exhausted = false;
      }

      const wantsSprint =
        (this.player.sprinting || this.player.sprintToggled) &&
        !this.player.crouching &&
        !this.player.exhausted;
      activeSprint = wantsSprint && this.player.stamina > 0.5 && isMovingInput;

      if (activeSprint) {
        this.player.stamina = Math.max(0, this.player.stamina - 25 * dt);
        if (this.player.stamina <= 0) {
          this.player.exhausted = true;
          this.player.sprinting = false;
          this.player.sprintToggled = false;
          activeSprint = false;
          dom.btnSprint.classList.remove('active');
          this.sound.playExhaustedBreath(true);
          if (nowMs - this.lastExhaustWarnAt > 5000) {
            this.lastExhaustWarnAt = nowMs;
            this.queueSubtitle('YORGUNLUK', 'Nefesin kesildi! Dinlenmeden tekrar koşamazsın.');
          }
        }
      } else {
        const regenRate = this.player.crouching
          ? 18.5
          : isMovingInput
          ? (this.player.exhausted ? 10.5 : 13.5)
          : 17.5;
        this.player.stamina = Math.min(100, this.player.stamina + regenRate * dt);
      }

      if (this.player.exhausted || (this.player.stamina < 24 && activeSprint)) {
        this.sound.playExhaustedBreath(this.player.exhausted);
      }

      const adrenalineMult = this.player.adrenalineTimer > 0 ? 1.28 : 1.0;
      const moveSpeed =
        (this.player.crouching
          ? 2.0
          : activeSprint
          ? 4.95
          : this.player.exhausted
          ? 2.45
          : 3.35) * adrenalineMult;

      const forwardX = -Math.sin(this.player.yaw);
      const forwardZ = -Math.cos(this.player.yaw);
      const rightX = Math.cos(this.player.yaw);
      const rightZ = -Math.sin(this.player.yaw);

      const moveF = -this.joy.dy;
      const moveR = this.joy.dx;
      const vx = (forwardX * moveF + rightX * moveR) * moveSpeed * dt;
      const vz = (forwardZ * moveF + rightZ * moveR) * moveSpeed * dt;

      const radius = 0.42;
      const doors = this.world ? this.world.doors : null;
      if (!checkCollision(this.player.x + vx, this.player.z, radius, this.airlockOpen, doors)) {
        this.player.x += vx;
      }
      if (!checkCollision(this.player.x, this.player.z + vz, radius, this.airlockOpen, doors)) {
        this.player.z += vz;
      }
      movingMag = Math.hypot(vx, vz);
      if (movingMag > 0.008) {
        this.walkBobPhase += dt * (activeSprint ? 15.0 : this.player.exhausted ? 7.8 : 9.6);
        const stepped = this.sound.playFootstep(
          activeSprint,
          this.player.crouching,
          this.player.exhausted
        );
        if (stepped) {
          this.stepImpact = activeSprint ? 0.022 : this.player.crouching ? 0.004 : 0.011;
          this.stepSide = -this.stepSide;
        }
      }

      const targetRoll = -this.joy.dx * 0.032 + this.stepSide * this.stepImpact * 0.35;
      this.cameraRoll += (targetRoll - this.cameraRoll) * 0.16;

      const targetY = this.player.crouching ? 1.05 : 1.68;
      this.player.y += (targetY - this.player.y) * 0.2;
    } else {
      this.player.stamina = Math.min(100, this.player.stamina + 20 * dt);
      if (this.player.exhausted && this.player.stamina >= 34) this.player.exhausted = false;
      this.cameraRoll += (0 - this.cameraRoll) * 0.15;
    }

    this.taserCooldown = Math.max(0, this.taserCooldown - dt);

    const pGrid = worldToGrid(this.player.x, this.player.z);
    const inSafe = isSafeZoneCell(pGrid.gx, pGrid.gz);

    if (this.player.flashlightOn && this.player.alive) {
      this.player.battery = Math.max(0, this.player.battery - 0.62 * dt);
      if (this.player.battery <= 0) this.player.flashlightOn = false;
    }

    const yankiDist = this.monster
      ? Math.hypot(this.monster.x - this.player.x, this.monster.z - this.player.z)
      : 99;
    const golgeDist = this.stalker
      ? Math.hypot(this.stalker.x - this.player.x, this.stalker.z - this.player.z)
      : 99;
    const crawlerDist = this.crawler
      ? Math.hypot(this.crawler.x - this.player.x, this.crawler.z - this.player.z)
      : 99;
    const enforcerDist = this.enforcer
      ? Math.hypot(this.enforcer.x - this.player.x, this.enforcer.z - this.player.z)
      : 99;
    const closestThreatDist = Math.min(yankiDist, golgeDist, crawlerDist, enforcerDist);
    const isChase =
      (this.monster && this.monster.state === 'CHASE') ||
      (this.stalker && this.stalker.state === 'CHASE') ||
      (this.crawler && this.crawler.state === 'CHASE') ||
      (this.enforcer && this.enforcer.state === 'CHASE');

    if (this.player.alive) {
      if (inSafe) {
        this.player.sanity = Math.min(100, this.player.sanity + 5.0 * dt);
      } else {
        let drain = this.player.flashlightOn ? 0.24 : 0.75;
        if (closestThreatDist < 8.5) drain += 2.2;
        this.player.sanity = Math.max(0, this.player.sanity - drain * dt);
      }
      if (nowMs >= this.lastCreakAt) {
        this.sound.playAmbientCreak();
        this.lastCreakAt = nowMs + 11000 + Math.random() * 12000;
      }

      if (this.achTracker) {
        const t = this.achTracker;
        if (movingMag > 0.001) {
          t.walkMetersAcc += movingMag;
          t.runMetersTotal += movingMag;
          if (activeSprint) {
            t.sprintMetersAcc += movingMag;
            t.runSprinted = true;
          }
          if (t.walkMetersAcc >= 1) {
            const w = Math.floor(t.walkMetersAcc);
            t.walkMetersAcc -= w;
            this.trackAchDelta('metersWalked', w);
          }
          if (t.sprintMetersAcc >= 1) {
            const s = Math.floor(t.sprintMetersAcc);
            t.sprintMetersAcc -= s;
            this.trackAchDelta('metersSprinted', s);
          }
          if (t.runMetersTotal >= 800) {
            this.trackAchFlag('flag_marathon_single');
          }
        }
        if (this.player.crouching) {
          t.crouchSecAcc += dt;
          if (t.crouchSecAcc >= 1) {
            const c = Math.floor(t.crouchSecAcc);
            t.crouchSecAcc -= c;
            this.trackAchDelta('crouchSeconds', c);
          }
        }
        if (this.player.uvMode && this.player.flashlightOn) {
          t.uvSecAcc += dt;
          if (t.uvSecAcc >= 1) {
            const u = Math.floor(t.uvSecAcc);
            t.uvSecAcc -= u;
            this.trackAchDelta('uvSeconds', u);
          }
        }
        t.playSecAcc += dt;
        if (t.playSecAcc >= 60) {
          const m = Math.floor(t.playSecAcc / 60);
          t.playSecAcc -= m * 60;
          this.trackAchDelta('minutesPlayed', m);
        }
        const sanDiff = this.player.sanity - t.lastSanity;
        if (sanDiff > 0) {
          t.sanityGainAcc += sanDiff;
          if (t.sanityGainAcc >= 5) {
            const g = Math.floor(t.sanityGainAcc);
            t.sanityGainAcc -= g;
            this.trackAchDelta('sanityRecovered', g);
          }
        }
        t.lastSanity = this.player.sanity;

        if (closestThreatDist < 6.0) {
          t.wasCloseCall = true;
        } else if (closestThreatDist > 9.0 && t.wasCloseCall) {
          t.wasCloseCall = false;
          this.trackAchDelta('closeCalls', 1);
        }

        if (isChase) {
          t.wasInChase = true;
        } else if (t.wasInChase) {
          t.wasInChase = false;
          this.trackAchDelta('chasesEscaped', 1);
        }

        if (golgeDist < 8.5 && this.player.crouching) {
          t.blindStealthTimer += dt;
          if (t.blindStealthTimer >= 3.0) {
            this.trackAchFlag('flag_blind_stealth');
          }
        } else {
          t.blindStealthTimer = 0;
        }

        if (t.mimicSurviveTimer > 0) {
          t.mimicSurviveTimer -= dt;
          if (t.mimicSurviveTimer <= 0) {
            this.trackAchFlag('flag_mimic_survive');
          }
        }

        this.flushAchMetrics(false);
      }
    }

    if ((closestThreatDist < 13 || this.player.exhausted) && this.player.alive) {
      this.sound.playHeartbeat(closestThreatDist, this.player.exhausted);
      if (closestThreatDist < 5.5 && Math.random() < 0.08 && bridge) {
        bridge.triggerHaptic('heartbeat');
      }
    }

    this.sound.updateAdaptiveMusic(nowMs, closestThreatDist, isChase, this.alarmActive);
    if (this.monster) {
      this.sound.updateMonsterPosition(this.monster.x, 1.5, this.monster.z);
      this.sound.playMonsterFootstep(yankiDist, this.monster.state === 'CHASE');
    }
    if (this.stalker) {
      this.sound.updateStalkerPosition(this.stalker.x, 1.3, this.stalker.z);
      this.sound.playStalkerSonar(golgeDist, this.stalker.state !== 'PATROL');
    }
    if (this.crawler) {
      this.sound.playCrawlerHiss(crawlerDist, this.crawler.state === 'CHASE');
    }
    if (this.enforcer) {
      if (this.sound.playHeavyStep(enforcerDist, this.enforcer.state === 'CHASE')) {
        this.cameraShake = Math.max(this.cameraShake, 0.14);
      }
    }

    this.cameraShake = Math.max(0, this.cameraShake - dt * 1.6);
    this.stepImpact = Math.max(0, this.stepImpact - dt * 0.13);
    this.damageFlash = Math.max(0, this.damageFlash - dt * 1.8);
    const proxShake =
      closestThreatDist < 8.0 && isChase ? (8.0 - closestThreatDist) * 0.0045 : 0;
    const sanityFactor = 1 - this.player.sanity / 100;
    const totalShake = this.cameraShake * 0.048 + proxShake + (sanityFactor > 0.55 ? 0.008 * sanityFactor : 0);

    const headBobY = movingMag > 0.008
      ? Math.sin(this.walkBobPhase) * (activeSprint ? 0.042 : this.player.crouching ? 0.015 : 0.025)
      : Math.sin(nowMs * 0.0038) * (this.player.exhausted ? 0.012 : 0.004);
    const headBobX = movingMag > 0.008
      ? Math.cos(this.walkBobPhase * 0.5) * (activeSprint ? 0.026 : 0.016)
      : 0;
    const stepDipY = -this.stepImpact * 0.78;
    const stepJoltX = this.stepSide * this.stepImpact * 0.42;
    const stepPitchNod = -this.stepImpact * 0.25 + Math.sin(nowMs * 0.0046) * (this.player.exhausted ? 0.014 : 0.0022);
    const sx = (Math.random() - 0.5) * totalShake + stepJoltX;
    const sy = (Math.random() - 0.5) * totalShake + stepDipY;

    this.camera.position.set(
      this.player.x + sx + headBobX,
      this.player.y + headBobY + sy,
      this.player.z
    );
    this.camera.rotation.order = 'YXZ';
    this.camera.rotation.y = this.player.yaw;
    this.camera.rotation.x = this.player.pitch + stepPitchNod;
    this.camera.rotation.z = this.cameraRoll;

    const exhaustBreathFov = this.player.exhausted ? Math.sin(nowMs * 0.005) * 1.4 : 0;
    const targetFov = (this.player.hiding
      ? 62
      : activeSprint && movingMag > 0.008
      ? 83
      : isChase
      ? 80
      : 75 + sanityFactor * 6) + exhaustBreathFov;
    this.currentFov += (targetFov - this.currentFov) * 0.14;
    this.camera.fov = this.currentFov;
    this.camera.updateProjectionMatrix();

    // Smooth wrist inertia for tactical hand-held flashlight
    let yawDiff = (this.player.yaw - this.handYawLag) % (Math.PI * 2);
    if (yawDiff > Math.PI) yawDiff -= Math.PI * 2;
    if (yawDiff < -Math.PI) yawDiff += Math.PI * 2;
    this.handYawLag += yawDiff * Math.min(1, dt * 13);
    this.handPitchLag += (this.player.pitch - this.handPitchLag) * Math.min(1, dt * 13);

    let handDeltaYaw = (this.handYawLag - this.player.yaw) % (Math.PI * 2);
    if (handDeltaYaw > Math.PI) handDeltaYaw -= Math.PI * 2;
    if (handDeltaYaw < -Math.PI) handDeltaYaw += Math.PI * 2;
    handDeltaYaw = Math.max(-0.14, Math.min(0.14, handDeltaYaw));
    const handDeltaPitch = Math.max(-0.11, Math.min(0.11, this.handPitchLag - this.player.pitch));

    if (this.handGroup) {
      this.handGroup.visible = !this.player.hiding;
      const swayX = Math.cos(this.walkBobPhase * 0.5) * (activeSprint ? 0.018 : 0.01);
      const swayY = Math.sin(this.walkBobPhase) * (activeSprint ? 0.022 : 0.012) - this.stepImpact * 0.45;
      this.handGroup.position.set(0.24 + swayX, -0.20 + swayY, -0.35);
      this.handGroup.rotation.set(
        handDeltaPitch * 0.85 + Math.sin(nowMs * 0.004) * (this.player.exhausted ? 0.032 : 0.008),
        handDeltaYaw * 0.85,
        -handDeltaYaw * 0.45
      );
      this.handLens.material.color.setHex(
        !this.player.flashlightOn ? 0x22252a : this.player.uvMode ? 0xb388ff : 0xfff5de
      );
      if (this.flashBeam) {
        this.flashBeam.visible =
          this.player.flashlightOn &&
          this.player.alive &&
          (!this.graphics || this.graphics.volumetricBeamEnabled);
      }
    }

    const dirVec = new THREE.Vector3(0, 0, -1).applyEuler(this.camera.rotation);
    this.sound.updateListener(
      { x: this.player.x, y: this.player.y, z: this.player.z },
      dirVec,
      { x: 0, y: 1, z: 0 }
    );

    const aimEuler = new THREE.Euler(
      this.player.pitch + handDeltaPitch * 0.72 + stepPitchNod * 0.5,
      this.player.yaw + handDeltaYaw * 0.72,
      0,
      'YXZ'
    );
    const aimDir = new THREE.Vector3(0, 0, -1).applyEuler(aimEuler);

    if (this.player.flashlightOn && this.player.alive) {
      const lowBat = this.player.battery < 20;
      const sputter = lowBat && Math.random() < 0.16 ? 0.22 : 1.0;
      const isUv = !!this.player.uvMode;
      this.flashlight.color.setHex(isUv ? 0x8c52ff : 0xfff5e4);
      this.flashSpill.color.setHex(isUv ? 0x9b6bff : 0xfff0d4);
      this.flashBounce.color.setHex(isUv ? 0x7c4dff : 0xffebd0);
      this.flashlight.intensity = (isUv ? 15.0 : 21.0) * sputter;
      if (this.flashBeamMat) {
        this.flashBeamMat.uniforms.uColor.value.setHex(isUv ? 0x9b6bff : 0xfff1d6);
        this.flashBeamMat.uniforms.uOpacity.value = (isUv ? 0.20 : 0.16) * sputter;
      }

      const rightBasis = new THREE.Vector3(1, 0, 0).applyEuler(this.camera.rotation);
      const upBasis = new THREE.Vector3(0, 1, 0).applyEuler(this.camera.rotation);

      const barrelPos = this.camera.position
        .clone()
        .addScaledVector(rightBasis, 0.22)
        .addScaledVector(upBasis, -0.17)
        .addScaledVector(aimDir, 0.16);

      this.flashlight.position.copy(barrelPos);
      this.flashTarget.position.copy(barrelPos).addScaledVector(aimDir, 10.0);
      this.flashSpill.intensity = 1.65 * sputter;
      this.flashSpill.position.copy(barrelPos).addScaledVector(aimDir, 0.75);

      let hitDist = 5.2;
      const rayDoors = this.world ? this.world.doors : null;
      for (let d = 0.6; d <= 5.2; d += 0.4) {
        const rx = barrelPos.x + aimDir.x * d;
        const rz = barrelPos.z + aimDir.z * d;
        if (checkCollision(rx, rz, 0.14, this.airlockOpen, rayDoors)) {
          hitDist = Math.max(0.45, d - 0.35);
          break;
        }
      }
      this.flashBounce.position.copy(barrelPos).addScaledVector(aimDir, hitDist);
      const bouncePower = Math.max(0.95, Math.min(3.4, (6.0 - hitDist) * 0.62));
      this.flashBounce.intensity = bouncePower * sputter;
    } else {
      this.flashlight.intensity = 0;
      this.flashSpill.intensity = 0;
      this.flashBounce.intensity = 0;
    }

    if (this.world) {
      const tSec = nowMs * 0.001;
      // Animate hinged armored security doors
      if (this.world.doors) {
        this.world.doors.forEach((d) => {
          d.breachCooldown = Math.max(0, d.breachCooldown - dt);
          const targetOpen = d.isOpen ? 1 : 0;
          d.openProgress += (targetOpen - d.openProgress) * Math.min(1, dt * 6.5);
          d.leftPivot.rotation.y = -d.openProgress * 1.62;
          d.rightPivot.rotation.y = d.openProgress * 1.62;
        });
      }
      // Animate hinged metal locker doors
      if (this.world.lockers) {
        this.world.lockers.forEach((lk) => {
          lk.swingTimer = Math.max(0, lk.swingTimer - dt);
          const targetLk = lk.swingTimer > 0 ? 1 : 0;
          lk.openProgress += (targetLk - lk.openProgress) * Math.min(1, dt * 9.0);
          if (lk.doorPivot) {
            lk.doorPivot.rotation.y = -lk.openProgress * 1.55;
          }
        });
      }
      // Reveal UV wall graffiti brightly when UV flashlight shines nearby
      if (this.world.uvDecals) {
        const uvActive = this.player.flashlightOn && this.player.uvMode && this.player.alive;
        this.world.uvDecals.forEach((ud) => {
          let targetOp = 0.04;
          if (uvActive) {
            const dx = ud.x - this.player.x;
            const dz = ud.z - this.player.z;
            const d = Math.hypot(dx, dz);
            const dot = (dx / (d || 1)) * aimDir.x + (dz / (d || 1)) * aimDir.z;
            if (d < 10.5 && dot > 0.65) {
              targetOp = Math.min(0.96, ((10.5 - d) / 7.5) * 0.96);
            }
          }
          ud.mat.opacity += (targetOp - ud.mat.opacity) * Math.min(1, dt * 8.0);
        });
      }
      // Update living NPCs
      this.npcs.forEach((npc) => npc.update(tSec, this.player.x, this.player.z));

      this.world.flickeringLights.forEach((fl) => {
        const wave = Math.sin(tSec * 9.5 + fl.phase) + 0.5 * Math.sin(tSec * 23.0 + fl.phase * 1.7);
        const sputter = wave < -0.95 ? 0.14 : 0.72 + 0.28 * Math.max(-1, Math.min(1, wave));
        fl.light.intensity = fl.baseIntensity * sputter;
        if (fl.halo && fl.halo.material) {
          fl.halo.material.opacity = 0.42 * sputter;
        }
        if (fl.tube && fl.tube.material) {
          fl.tube.material.emissiveIntensity = 0.35 + 1.85 * sputter;
        }
      });
      if (this.alarmActive && this.world.alarmBeacons) {
        this.world.alarmBeacons.forEach((b, i) => {
          b.spot.intensity = 7.5;
          if (b.dome && b.dome.material) {
            b.dome.material.emissiveIntensity = 1.6 + 0.9 * Math.sin(tSec * 8 + i);
          }
          const ang = tSec * 4.2 + i * Math.PI;
          b.target.position.set(b.cx + Math.cos(ang) * 6, 0.5, b.cz + Math.sin(ang) * 6);
        });
      }
      if (this.world.turbine) {
        this.world.turbine.rotation.x += dt * (1.2 + this.fusesInstalled * 1.4);
      }
      if (this.world.dustPoints) this.world.dustPoints.rotation.y += dt * 0.015;
      this.world.fuseItems.forEach((f) => {
        if (!f.collected) f.mesh.rotation.y += dt * 1.5;
      });
      this.world.supplyItems.forEach((s) => {
        if (!s.collected) s.mesh.rotation.y += dt * 1.7;
      });
      (this.world.keycards || []).forEach((k) => {
        if (!k.collected) k.mesh.rotation.y += dt * 1.4;
      });
      this.world.loreItems.forEach((l) => {
        if (!l.collected) l.mesh.rotation.y += dt * 1.1;
      });
    }

    if (this.effects) {
      this.effects.update(dt, nowMs * 0.001);
    }

    this.evaluateInteractions();
    if (this.airlockOpen && this.player.alive) {
      const escPos = gridToWorld(10.5, 19);
      if (Math.hypot(this.player.x - escPos.x, this.player.z - escPos.z) < 2.1) {
        const survivors = 1 + Array.from(this.remotePlayers.values()).filter((a) => a.data.alive).length;
        const total = 1 + this.remotePlayers.size;
        if (this.role === 'HOST' || this.role === 'SOLO') {
          const reason = 'Karantina İstasyonu tahliye kapısı aşıldı!';
          if (this.network && this.role === 'HOST') {
            this.network.broadcast({
              type: 'MATCH_OVER',
              escaped: true,
              reason,
              survivorsCount: survivors,
              totalPlayers: total,
            });
          }
          this.endMatch(true, reason, survivors, total);
          return;
        } else if (this.role === 'CLIENT' && this.network) {
          this.network.sendToHost({ type: 'ACTION', action: 'ESCAPED', targetId: 'exit' });
        }
      }
    }

    if ((this.role === 'HOST' || this.role === 'SOLO') && (this.monster || this.stalker || this.crawler || this.enforcer)) {
      const allPlayers = [
        {
          id: this.network ? this.network.getMyId() : 'local',
          name: 'Sen',
          x: this.player.x,
          z: this.player.z,
          flashlightOn: this.player.flashlightOn,
          sprinting: activeSprint,
          crouching: this.player.crouching,
          hiding: this.player.hiding,
          micLevel,
          alive: this.player.alive,
        },
        ...Array.from(this.remotePlayers.entries()).map(([id, av]) => ({
          id,
          name: av.data.name,
          x: av.data.x,
          z: av.data.z,
          flashlightOn: av.data.flashlightOn,
          sprinting: av.data.sprinting,
          crouching: !!av.data.crouching,
          hiding: !!av.data.hiding,
          micLevel: av.data.micLevel || 0,
          alive: av.data.alive,
        })),
      ];

      const onHit = (caughtId, attackerName) => {
        const myId = this.network ? this.network.getMyId() : 'local';
        if (caughtId === myId) {
          this.applyLocalHit(attackerName);
        } else if (this.network) {
          this.network.broadcast({ type: 'PLAYER_HIT', targetId: caughtId, attacker: attackerName });
        }
        const anyAlive =
          this.player.alive ||
          Array.from(this.remotePlayers.values()).some((a) => a.data.alive);
        if (!anyAlive) {
          const reason = `Ekibin tamamı ${attackerName} tarafından susturuldu.`;
          if (this.network && this.role === 'HOST') {
            this.network.broadcast({
              type: 'MATCH_OVER',
              escaped: false,
              reason,
              survivorsCount: 0,
              totalPlayers: allPlayers.length,
            });
          }
          this.endMatch(false, reason, 0, allPlayers.length);
        }
      };

      const doors = this.world ? this.world.doors : null;
      const flares = this.effects ? this.effects.activeFlares : null;
      const onMonsterDoor = (door, locked) => {
        if (locked) {
          this.sound.playDoorSound(false, true);
          if (this.effects) {
            this.effects.emitSparks(door.x, 1.4, door.z, 0xff5252, 8, 0.9);
          }
        } else if (!door.isOpen) {
          door.isOpen = true;
          this.sound.playDoorSound(true, false);
        }
      };

      if (this.monster) {
        this.monster.updateHost(
          dt,
          allPlayers,
          this.alarmActive,
          (speakerName) => {
            const used = this.sound.playSkinwalkerMimic(speakerName);
            if (this.achTracker) this.achTracker.mimicSurviveTimer = 4.5;
            this.queueSubtitle(
              'YANKI-01 TAKLİT',
              `(${used} sesiyle): "...buraya gel... kapı kilitli..."`
            );
            if (this.network && this.role === 'HOST') {
              this.network.broadcast({ type: 'MIMIC_EVENT', speakerName: used });
            }
          },
          onHit,
          doors,
          flares,
          onMonsterDoor
        );
      }

      if (this.stalker) {
        this.stalker.updateHost(dt, allPlayers, this.alarmActive, onHit, doors, flares, onMonsterDoor);
      }
      if (this.crawler) {
        this.crawler.updateHost(dt, allPlayers, this.alarmActive, onHit, doors, flares, onMonsterDoor);
      }
      if (this.enforcer) {
        this.enforcer.updateHost(dt, allPlayers, this.alarmActive, onHit, doors, flares, onMonsterDoor);
      }
    }

    for (const [peerId, av] of this.remotePlayers.entries()) {
      av.group.visible = !!av.data.alive && !av.data.hiding;
      av.group.position.x += (av.data.x - av.group.position.x) * 0.3;
      av.group.position.z += (av.data.z - av.group.position.z) * 0.3;
      av.group.rotation.y = av.data.yaw || 0;
      av.spot.intensity = av.data.flashlightOn ? 4.5 : 0;

      const occluded = !hasLineOfSight(this.player.x, this.player.z, av.data.x, av.data.z);
      this.sound.updatePeerPosition(peerId, av.data.x, 1.6, av.data.z, occluded, av.data.alive);
    }

    if (this.network && this.role !== 'SOLO' && nowMs - this.lastSyncAt > 66) {
      this.lastSyncAt = nowMs;
      if (this.role === 'CLIENT') {
        this.network.sendToHost({
          type: 'CLIENT_STATE',
          name: this.network.playerName,
          x: this.player.x,
          z: this.player.z,
          yaw: this.player.yaw,
          flashlightOn: this.player.flashlightOn,
          sprinting: activeSprint,
          crouching: this.player.crouching,
          hiding: this.player.hiding,
          micLevel,
          alive: this.player.alive,
          sanity: Math.round(this.player.sanity),
        });
      } else if (this.role === 'HOST') {
        const playersSnapshot = [
          {
            id: this.network.getMyId(),
            name: this.network.playerName,
            x: this.player.x,
            z: this.player.z,
            yaw: this.player.yaw,
            flashlightOn: this.player.flashlightOn,
            hiding: this.player.hiding,
            alive: this.player.alive,
            sanity: Math.round(this.player.sanity),
          },
          ...Array.from(this.remotePlayers.entries()).map(([id, av]) => ({
            id,
            ...av.data,
          })),
        ];
        this.network.broadcast({
          type: 'HOST_SNAPSHOT',
          players: playersSnapshot,
          monster: this.monster
            ? { x: this.monster.x, z: this.monster.z, yaw: this.monster.yaw, state: this.monster.state }
            : null,
          stalker: this.stalker
            ? { x: this.stalker.x, z: this.stalker.z, yaw: this.stalker.yaw, state: this.stalker.state }
            : null,
          crawler: this.crawler
            ? { x: this.crawler.x, z: this.crawler.z, yaw: this.crawler.yaw, state: this.crawler.state }
            : null,
          enforcer: this.enforcer
            ? { x: this.enforcer.x, z: this.enforcer.z, yaw: this.enforcer.yaw, state: this.enforcer.state }
            : null,
          fusesInstalled: this.fusesInstalled,
          serverBooted: this.serverBooted,
          discoveredDigits: this.discoveredDigits,
          airlockOpen: this.airlockOpen,
          fusesCollected: this.world.fuseItems.map((f) => f.collected),
          suppliesCollected: this.world.supplyItems.map((s) => s.collected),
          keycardsCollected: (this.world.keycards || []).map((k) => k.collected),
          doors: (this.world.doors || []).map((d) => ({ unlocked: d.unlocked, isOpen: d.isOpen })),
        });
      }
    }

    if (this.inventoryOpen && this.inventoryTab === 'map' && nowMs - this.lastMapDrawAt > 150) {
      this.lastMapDrawAt = nowMs;
      this.renderStationMap();
    }

    if (nowMs - this.lastTelemetryAt > 180) {
      this.lastTelemetryAt = nowMs;
      this.updateHudDom(
        micLevel,
        inSafe,
        pGrid,
        closestThreatDist,
        yankiDist,
        golgeDist,
        crawlerDist,
        enforcerDist,
        isChase
      );
    }

    if (this.mode === 'OFFLINE' && nowMs - this.lastAutoSaveAt > 12000) {
      this.lastAutoSaveAt = nowMs;
      this.saveNow(true);
    }

    // HDR Bloom + 4K Contrast Sharpening + Chromatic Aberration + Film Grain Composite Render
    const gfx = this.graphics || {};
    const useChrom = gfx.sharpenAndChromaticEnabled !== false;
    const chromatic = useChrom
      ? (isChase ? 0.0085 : 0.0028 + sanityFactor * 0.0055 + this.damageFlash * 0.012)
      : 0.0;
    const sharpen = useChrom
      ? (gfx.preset === 'EXTREME_4K' ? 0.42 : gfx.preset === 'ULTRA' ? 0.32 : 0.22)
      : 0.0;
    const bloom = gfx.bloomEnabled === false
      ? 0.0
      : (isChase || this.alarmActive ? 0.88 : gfx.preset === 'EXTREME_4K' ? 0.80 : 0.70);
    const grain = gfx.filmGrainEnabled === false ? 0.0 : 0.024;
    const vignette = 0.36 + sanityFactor * 0.35 + (this.player.hiding ? 0.25 : 0) + (this.player.exhausted ? 0.12 : 0);
    if (this.postfx) {
      this.postfx.render(nowMs * 0.001, {
        chromatic,
        damage: this.damageFlash,
        vignette,
        bloom,
        sharpen,
        grain,
      });
    } else {
      this.renderer.render(this.scene, this.camera);
    }
    requestAnimationFrame((t) => this.loop(t));
  }

  evaluateInteractions() {
    if (!this.world || !this.player.alive) {
      dom.interactPrompt.classList.add('hidden');
      dom.btnInteract.classList.add('hidden');
      this.currentInteractAction = null;
      return;
    }

    if (this.player.hiding) {
      dom.interactPrompt.textContent = 'Metal Dolap (Gizleniyorsun)';
      dom.interactPrompt.classList.remove('hidden');
      dom.btnInteractLabel.textContent = 'DOLAPTAN ÇIK';
      dom.btnInteract.classList.remove('hidden');
      this.currentInteractAction = () => this.exitLocker();
      return;
    }

    const px = this.player.x;
    const pz = this.player.z;
    let label = '';
    let btnShort = 'AL';
    let action = null;

    for (const f of this.world.fuseItems) {
      if (!f.collected && Math.hypot(f.x - px, f.z - pz) < 2.3) {
        label = 'Yedek Sigortayı Al';
        btnShort = 'SİGORTA AL';
        action = () => {
          f.collected = true;
          f.mesh.visible = false;
          this.player.fusesCarried++;
          this.trackAchDelta('fusesPicked', 1);
          this.flushAchMetrics(true);
          this.sound.playPickup(true);
          if (bridge) bridge.triggerHaptic('pickup');
          if (this.role === 'CLIENT') {
            this.network.sendToHost({ type: 'ACTION', action: 'PICK_FUSE', targetId: f.id });
          }
          this.saveNow(true);
          this.queueSubtitle('OPERATÖR', 'Sigorta alındı! Jeneratör Holü’ndeki panoya tak.');
        };
        break;
      }
    }

    if (!action && Math.hypot(this.world.panelPos.x - px, this.world.panelPos.z - pz) < 2.8) {
      if (this.player.fusesCarried > 0 && this.fusesInstalled < 3) {
        label = `Sigortayı Panoya Tak (${this.fusesInstalled}/3)`;
        btnShort = 'SİGORTA TAK';
        action = () => {
          this.player.fusesCarried--;
          this.fusesInstalled = Math.min(3, this.fusesInstalled + 1);
          this.trackAchDelta('fusesInstalled', 1);
          this.flushAchMetrics(true);
          this.updateFusePanelVisuals();
          this.sound.playPowerUp();
          if (bridge) bridge.triggerHaptic('pickup');
          if (this.role === 'CLIENT') {
            this.network.sendToHost({ type: 'ACTION', action: 'INSTALL_FUSE', targetId: 'panel' });
          }
          this.saveNow(true);
          this.queueSubtitle(
            'JENERATÖR',
            this.fusesInstalled >= 3
              ? 'TÜM SİGORTALAR TAMAM! Şimdi Sunucu Salonu’na gidip ana terminali aç!'
              : `Sigorta takıldı (${this.fusesInstalled}/3). Jeneratör devri yükseliyor.`
          );
        };
      } else {
        label = `Sigorta Panosu (${this.fusesInstalled}/3 Takılı)`;
      }
    }

    if (!action && Math.hypot(this.world.serverTerminalPos.x - px, this.world.serverTerminalPos.z - pz) < 2.7) {
      if (!this.serverBooted && this.fusesInstalled >= 3) {
        label = 'Sunucu Ana Terminalini Başlat';
        btnShort = 'SUNUCUYU AÇ';
        action = () => {
          this.onServerActivatedEffects();
          if (this.role === 'CLIENT') {
            this.network.sendToHost({ type: 'ACTION', action: 'BOOT_SERVER', targetId: 'srv' });
          }
          this.saveNow(true);
        };
      } else {
        label = this.serverBooted ? 'Sunucu Çevrimiçi' : 'Sunucu Kilitli (Önce 3 Sigorta Tak)';
      }
    }

    if (!action) {
      for (const l of this.world.loreItems) {
        if (!l.collected && Math.hypot(l.x - px, l.z - pz) < 2.3) {
          label = `Kara Kutu Kaydını Dinle (${l.speaker})`;
          btnShort = 'KAYDI DİNLE';
          action = () => {
            l.collected = true;
            l.mesh.visible = false;
            this.trackAchDelta('blackboxesCollected', 1);
            this.flushAchMetrics(true);
            this.sound.playRadioLog();
            if (bridge) bridge.triggerHaptic('pickup');
            this.saveNow(true);
            this.queueStory(l.lines.map((txt) => ({ speaker: l.speaker, text: txt })));
          };
          break;
        }
      }
    }

    if (!action) {
      for (const c of this.world.clueItems) {
        if (Math.hypot(c.x - px, c.z - pz) < 2.4) {
          label = `Tahliye Notunu Oku (${c.slotIndex + 1}. Hane)`;
          btnShort = 'NOTU OKU';
          action = () => {
            const firstRead = !c.discovered;
            c.discovered = true;
            this.discoveredDigits[c.slotIndex] = c.digit;
            if (firstRead) {
              this.trackAchDelta('uvNotesRead', 1);
              if (this.achTracker) {
                this.achTracker.runUvNotesRead.add(c.id);
                if (this.achTracker.runUvNotesRead.size >= 4) {
                  this.trackAchFlag('flag_all_uv_notes_run');
                }
              }
              this.flushAchMetrics(true);
            }
            this.sound.playPickup(true);
            if (this.role === 'CLIENT') {
              this.network.sendToHost({ type: 'ACTION', action: 'READ_CLUE', targetId: c.id });
            }
            this.saveNow(true);
            this.queueSubtitle('NOT BULUNDU', `${c.slotIndex + 1}. Hane = ${c.digit}`);
          };
          break;
        }
      }
    }

    if (!action && this.world.keycards) {
      for (const k of this.world.keycards) {
        if (!k.collected && Math.hypot(k.x - px, k.z - pz) < 2.2) {
          label = `${k.label} Al`;
          btnShort = `KART-${k.level}`;
          action = () => {
            k.collected = true;
            k.mesh.visible = false;
            if (!this.player.keycards.includes(k.level)) this.player.keycards.push(k.level);
            this.trackAchDelta('keycardsPicked', 1);
            this.flushAchMetrics(true);
            this.updateToolHud();
            this.sound.playKeycardScan(true);
            if (bridge) bridge.triggerHaptic('pickup');
            if (this.role === 'CLIENT') {
              this.network.sendToHost({ type: 'ACTION', action: 'PICK_KEYCARD', targetId: k.id });
            }
            this.saveNow(true);
            this.queueSubtitle('ANAHTAR KARTI', `${k.label} envantere eklendi!`);
          };
          break;
        }
      }
    }

    if (!action && this.npcs) {
      for (const npc of this.npcs) {
        if (Math.hypot(npc.x - px, npc.z - pz) < 2.5) {
          label = `Konuş: ${npc.name}`;
          btnShort = 'KONUŞ';
          action = () => {
            this.sound.playNpcVoice(true);
            if (bridge) bridge.triggerHaptic('pickup');
            this.trackAchDelta('npcsTalked', 1);
            if (this.achTracker) {
              this.achTracker.runNpcsTalked.add(npc.id);
              if (this.achTracker.runNpcsTalked.size >= 2) {
                this.trackAchFlag('flag_both_npcs_run');
              }
            }
            const story = npc.lines.map((txt) => ({ speaker: npc.name, text: txt }));
            if (!npc.talked && npc.reward) {
              npc.talked = true;
              if (npc.reward.type === 'SANITY') {
                this.player.sanity = Math.min(100, this.player.sanity + npc.reward.amount);
                this.trackAchDelta('sanityRecovered', npc.reward.amount);
                story.push({ speaker: 'SAĞLIK', text: `Moral desteği (+%${npc.reward.amount} Akıl Sağlığı).` });
              } else if (npc.reward.type === 'FLARE') {
                this.player.flares += npc.reward.amount;
                this.updateToolHud();
                story.push({ speaker: 'EKİPMAN', text: `+${npc.reward.amount} İşaret Fişeği envantere eklendi!` });
              }
              this.saveNow(true);
            }
            this.flushAchMetrics(true);
            this.queueStory(story);
          };
          break;
        }
      }
    }

    if (!action) {
      for (const s of this.world.supplyItems) {
        if (!s.collected && Math.hypot(s.x - px, s.z - pz) < 2.2) {
          label =
            s.type === 'BATTERY'
              ? 'Yedek Pil (Çantaya / +%45)'
              : s.type === 'MEDKIT'
              ? 'Acil İlaç Çantası (Çantaya / +%50 Can)'
              : s.type === 'FLARE'
              ? 'İşaret Fişeği Kutusu (+2)'
              : s.type === 'TASER'
              ? 'Şok Bataryası (+2 Şarj)'
              : 'Sakinleştirici Hap (Çantaya / +%40 Akıl)';
          btnShort =
            s.type === 'BATTERY'
              ? 'PİL AL'
              : s.type === 'MEDKIT'
              ? 'İLAÇ AL'
              : s.type === 'FLARE'
              ? 'FİŞEK AL'
              : s.type === 'TASER'
              ? 'ŞOK AL'
              : 'HAP AL';
          action = () => {
            s.collected = true;
            s.mesh.visible = false;
            if (s.type === 'BATTERY') {
              if ((this.player.batteries || 0) < 5) {
                this.player.batteries = (this.player.batteries || 0) + 1;
                this.queueSubtitle('ÇANTA', 'Yedek Pil çantaya eklendi (ÇANTA tuşundan kullan).');
              } else {
                this.player.battery = Math.min(100, this.player.battery + 45);
                this.queueSubtitle('EKİPMAN', 'Çanta dolu — Fener pili anında yenilendi (+%45).');
              }
            } else if (s.type === 'MEDKIT') {
              if ((this.player.medkits || 0) < 4) {
                this.player.medkits = (this.player.medkits || 0) + 1;
                this.queueSubtitle('ÇANTA', 'Acil İlaç Çantası çantaya eklendi!');
              } else {
                this.player.health = Math.min(100, this.player.health + 50);
                this.queueSubtitle('SAĞLIK', 'Çanta dolu — Yaralar anında sarıldı (+%50 Can).');
              }
            } else if (s.type === 'FLARE') {
              this.player.flares += 2;
              this.queueSubtitle('EKİPMAN', '+2 İşaret Fişeği alındı!');
            } else if (s.type === 'TASER') {
              this.player.taserCharges += 2;
              this.queueSubtitle('EKİPMAN', 'Şok Cihazı şarj edildi (+2 Voltaj)!');
            } else {
              if ((this.player.pills || 0) < 4) {
                this.player.pills = (this.player.pills || 0) + 1;
                this.queueSubtitle('ÇANTA', 'Sakinleştirici Hap çantaya eklendi!');
              } else {
                this.player.sanity = Math.min(100, this.player.sanity + 40);
                this.queueSubtitle('SAĞLIK', 'Çanta dolu — Akıl sağlığı toparlandı (+%40).');
              }
            }
            this.updateToolHud();
            if ((this.player.batteries || 0) >= 3 && (this.player.medkits || 0) >= 2 && (this.player.pills || 0) >= 2) {
              this.trackAchFlag('flag_hoarder');
              this.flushAchMetrics(true);
            }
            this.sound.playPickup(true);
            if (bridge) bridge.triggerHaptic('pickup');
            if (this.role === 'CLIENT') {
              this.network.sendToHost({ type: 'ACTION', action: 'PICK_SUPPLY', targetId: s.id });
            }
            this.saveNow(true);
          };
          break;
        }
      }
    }

    if (!action && this.world.doors) {
      for (const d of this.world.doors) {
        if (Math.hypot(d.x - px, d.z - pz) < 2.65) {
          if (d.unlocked) {
            label = d.isOpen ? `${d.title} Kapısını Kapat` : `${d.title} Kapısını Aç`;
            btnShort = d.isOpen ? 'KAPA' : 'AÇ';
            action = () => {
              d.isOpen = !d.isOpen;
              this.trackAchDelta('doorsOpened', 1);
              this.flushAchMetrics(true);
              this.sound.playDoorSound(d.isOpen, false);
              if (bridge) bridge.triggerHaptic('pickup');
              if (this.role === 'CLIENT') {
                this.network.sendToHost({ type: 'ACTION', action: 'DOOR_TOGGLE', targetId: d.id });
              }
              this.saveNow(true);
            };
          } else if (this.player.keycards.includes(d.reqKeycard)) {
            label = `Seviye-${d.reqKeycard} Kartı Okut (${d.title})`;
            btnShort = 'KART OKUT';
            action = () => {
              this.world.doors.forEach((other) => {
                if (other.id === d.id || (d.lockGroup && other.lockGroup === d.lockGroup)) {
                  other.unlocked = true;
                  other.ledMat.color.setHex(0x39ff88);
                }
              });
              d.isOpen = true;
              this.trackAchDelta('doorsUnlocked', 1);
              this.trackAchDelta('doorsOpened', 1);
              if (this.achTracker && d.reqKeycard) {
                this.achTracker.runDoorsUnlockedLevels.add(d.reqKeycard);
                if (
                  this.achTracker.runDoorsUnlockedLevels.has(1) &&
                  this.achTracker.runDoorsUnlockedLevels.has(2)
                ) {
                  this.trackAchFlag('flag_both_keycards_run');
                }
              }
              this.flushAchMetrics(true);
              this.sound.playKeycardScan(true);
              this.sound.playDoorSound(true, false);
              if (bridge) bridge.triggerHaptic('pickup');
              if (this.role === 'CLIENT') {
                this.network.sendToHost({ type: 'ACTION', action: 'DOOR_UNLOCK', targetId: d.id });
              }
              this.saveNow(true);
              this.queueSubtitle('ERİŞİM VERİLDİ', `${d.title} kilidi Seviye-${d.reqKeycard} kartla açıldı!`);
            };
          } else {
            label = `Kilitli — Seviye-${d.reqKeycard} ${d.reqKeycard === 1 ? 'Mavi' : 'Kırmızı'} Kart Gerekli`;
            btnShort = 'KİLİTLİ';
            action = () => {
              this.sound.playKeycardScan(false);
              this.sound.playDoorSound(false, true);
              if (this.effects) {
                this.effects.emitSparks(d.x, 1.4, d.z, 0xff5252, 8, 0.8);
              }
              this.queueSubtitle(
                'YETKİSİZ ERİŞİM',
                `${d.title} için Seviye-${d.reqKeycard} ${d.reqKeycard === 1 ? 'Mavi (Koğuş)' : 'Kırmızı (Morg)'} Kart gerekiyor!`
              );
            };
          }
          break;
        }
      }
    }

    if (!action && !this.airlockOpen && this.world.airlockPos) {
      if (Math.hypot(this.world.airlockPos.x - px, this.world.airlockPos.z - pz) < 3.5) {
        label = 'Tahliye Hangar Şifresini Gir';
        btnShort = 'ŞİFRE GİR';
        action = () => {
          this.keypadOpen = true;
          this.sound.playClick(780);
        };
      }
    }

    if (!action) {
      for (const lk of this.world.lockers) {
        if (Math.hypot(lk.x - px, lk.z - pz) < 2.2) {
          label = 'Metal Dolaba Saklan';
          btnShort = 'SAKLAN';
          action = () => this.enterLocker(lk);
          break;
        }
      }
    }

    if (label) {
      dom.interactPrompt.textContent = label;
      dom.interactPrompt.classList.remove('hidden');
      if (action) {
        dom.btnInteractLabel.textContent = btnShort;
        dom.btnInteract.classList.remove('hidden');
      } else {
        dom.btnInteract.classList.add('hidden');
      }
      this.currentInteractAction = action;
    } else {
      dom.interactPrompt.classList.add('hidden');
      dom.btnInteract.classList.add('hidden');
      this.currentInteractAction = null;
    }
  }

  updateHudDom(micLevel, inSafe, pGrid, closestDist, yankiDist, golgeDist, crawlerDist, enforcerDist, isChase) {
    const mins = String(Math.floor(this.elapsedSeconds / 60)).padStart(2, '0');
    const secs = String(this.elapsedSeconds % 60).padStart(2, '0');
    dom.timer.textContent = `${mins}:${secs}`;
    dom.fuses.textContent = `SİGORTA: ${this.fusesInstalled}/3`;
    dom.code.textContent = `KOD: ${this.discoveredDigits.join('-')}`;
    this.updateToolHud();

    if (this.airlockOpen) {
      dom.missionBanner.textContent = 'GÖREV 4/4: TAHLİYE KAPISI AÇIK — HEMEN DIŞARI KOŞ!';
    } else if (this.serverBooted) {
      dom.missionBanner.textContent = 'GÖREV 3/4: 4 Haneli Kodu Bul & Tahliye Kapısını Aç';
    } else if (this.fusesInstalled >= 3) {
      dom.missionBanner.textContent = 'GÖREV 2/4: Sunucu Salonundaki Ana Terminali Aç';
    } else {
      dom.missionBanner.textContent = `GÖREV 1/4: Jeneratör İçin Sigortaları Tak (${this.fusesInstalled}/3)`;
    }

    const nearestName =
      yankiDist <= golgeDist && yankiDist <= crawlerDist && yankiDist <= enforcerDist
        ? 'YANKI-01'
        : golgeDist <= crawlerDist && golgeDist <= enforcerDist
        ? 'GÖLGE-04'
        : crawlerDist <= enforcerDist
        ? 'SÜRÜNGEN-07'
        : 'NÖBETÇİ-09';

    const stunnedMonster = [this.monster, this.stalker, this.crawler, this.enforcer].find(
      (m) => m && m.shockTimer > 0.1
    );
    if (stunnedMonster) {
      dom.threatAlert.textContent = `⚡ ${stunnedMonster.name.toUpperCase()} FELÇ (${stunnedMonster.shockTimer.toFixed(1)}sn) — KAÇ!`;
      dom.threatAlert.classList.remove('hidden');
    } else if (isChase) {
      dom.threatAlert.textContent = `⚠ ${nearestName} PEŞİNDE — FİŞEK/ŞOK KULLAN VEYA KAÇ!`;
      dom.threatAlert.classList.remove('hidden');
    } else if (closestDist < 11.5) {
      dom.threatAlert.textContent =
        nearestName === 'GÖLGE-04'
          ? '⚠ GÖLGE-04 SES ARIYOR — EĞİL!'
          : `⚠ ${nearestName} YAKINDA`;
      dom.threatAlert.classList.remove('hidden');
    } else {
      dom.threatAlert.classList.add('hidden');
    }

    const hp = Math.round(this.player.health);
    const san = Math.round(this.player.sanity);
    const stam = Math.round(this.player.stamina);
    const bat = Math.round(this.player.battery);

    dom.barHealth.style.width = `${hp}%`;
    dom.valHealth.textContent = `${hp}%`;
    dom.barSanity.style.width = `${san}%`;
    dom.barSanity.style.background = san < 35 ? '#e53935' : san < 65 ? '#f5a623' : '#39ff88';
    dom.valSanity.textContent = `${san}%`;
    dom.barStamina.style.width = `${stam}%`;
    dom.barStamina.classList.toggle('exhausted', !!this.player.exhausted);
    dom.btnSprint.classList.toggle('exhausted', !!this.player.exhausted);
    dom.valStamina.textContent = this.player.exhausted ? 'YORGUN' : `${stam}%`;
    dom.barBattery.style.width = `${bat}%`;
    dom.valBattery.textContent = `${bat}%`;

    const micPct = Math.round(micLevel * 100);
    dom.barMic.style.width = `${micPct}%`;
    dom.valMic.textContent = !this.sound.micEnabled ? 'KAPALI' : micPct > 22 ? 'YÜKSEK!' : 'DÜŞÜK';

    const dangerVignette = Math.max(1 - san / 100, (100 - hp) / 140);
    dom.vignette.style.opacity = String(0.45 + dangerVignette * 0.5);

    if (bridge) {
      bridge.onTelemetry(
        JSON.stringify({
          sanity: san,
          battery: bat,
          flashlightOn: this.player.flashlightOn,
          crouching: this.player.crouching,
          fusesCarried: this.player.fusesCarried,
          fusesInstalled: this.fusesInstalled,
          discoveredDigits: this.discoveredDigits,
          monsterDistance: closestDist,
          monsterState: this.monster ? this.monster.state : 'PATROL',
          micLevel,
          elapsedSeconds: this.elapsedSeconds,
          inSafeZone: inSafe,
          currentRoomName: getRoomNameAt(pGrid.gx, pGrid.gz),
          keypadOpen: this.keypadOpen,
          alive: this.player.alive,
        })
      );
    }
  }

  endMatch(escaped, reason, survivorsCount, totalPlayers) {
    this.running = false;
    this.phase = 'GAME_OVER';
    this.toggleInventory(false);
    this.sound.stopEmergencySiren();
    dom.lockerOverlay.classList.add('hidden');
    dom.hudLayer.classList.add('hidden');

    if (this.achTracker) {
      const t = this.achTracker;
      if (t.walkMetersAcc >= 1) {
        this.trackAchDelta('metersWalked', Math.floor(t.walkMetersAcc));
        t.walkMetersAcc = 0;
      }
      if (t.sprintMetersAcc >= 1) {
        this.trackAchDelta('metersSprinted', Math.floor(t.sprintMetersAcc));
        t.sprintMetersAcc = 0;
      }
      if (t.crouchSecAcc >= 1) {
        this.trackAchDelta('crouchSeconds', Math.floor(t.crouchSecAcc));
        t.crouchSecAcc = 0;
      }
      if (t.uvSecAcc >= 1) {
        this.trackAchDelta('uvSeconds', Math.floor(t.uvSecAcc));
        t.uvSecAcc = 0;
      }
      if (escaped) {
        if (!t.runDamageTaken && this.player.health >= 99) this.trackAchFlag('flag_no_damage_escape');
        if (this.player.health <= 15) this.trackAchFlag('flag_clutch_15hp_escape');
        if (this.player.health <= 5) this.trackAchFlag('flag_clutch_5hp_escape');
        if (this.player.sanity >= 85) this.trackAchFlag('flag_full_sanity_escape');
        if (this.player.sanity <= 20) this.trackAchFlag('flag_low_sanity_escape');
        if (!t.runSprinted) this.trackAchFlag('flag_no_sprint_escape');
        if (!t.runFlared) this.trackAchFlag('flag_no_flare_escape');
        if (!t.runTasered) this.trackAchFlag('flag_no_taser_escape');
        if (!t.runBatteryUsed) this.trackAchFlag('flag_no_battery_escape');
        if (!t.runMedkitUsed) this.trackAchFlag('flag_no_medkit_escape');
        if (!t.runLockerUsed) this.trackAchFlag('flag_no_locker_escape');
        if (!t.runFlared && !t.runBatteryUsed && !t.runMedkitUsed) this.trackAchFlag('flag_minimalist_run');
        if (this.player.battery <= 15) this.trackAchFlag('flag_low_battery_escape');
        if (this.player.battery <= 0.5) this.trackAchFlag('flag_zero_battery_escape');
        if (t.runKeypadFails >= 3) this.trackAchFlag('flag_keypad_3_fails');
        if (this.world && this.world.loreItems && this.world.loreItems.every((l) => l.collected)) {
          this.trackAchFlag('flag_all_blackbox_run');
        }
      }
      this.flushAchMetrics(true);
    }

    if (bridge) {
      bridge.onGameEnded(
        JSON.stringify({
          escaped,
          reason,
          elapsedSeconds: this.elapsedSeconds,
          fusesInstalled: this.fusesInstalled,
          survivorsCount,
          totalPlayers,
        })
      );
    }
  }

  destroySession() {
    this.running = false;
    this.phase = 'WAITING_LOBBY';
    this.inventoryOpen = false;
    if (dom.inventoryModal) dom.inventoryModal.classList.add('hidden');
    if (dom.btnInventory) dom.btnInventory.classList.remove('active');
    this.sound.stopEmergencySiren();
    clearTimeout(this.subtitleTimeout);
    this.subtitleTimeout = null;
    this.subtitleQueue = [];
    dom.lockerOverlay.classList.add('hidden');
    dom.hudLayer.classList.add('hidden');
    if (this.effects) {
      this.effects.dispose();
      this.effects = null;
    }
    if (this.world) {
      this.world.dispose();
      this.world = null;
    }
    if (this.monster) {
      this.monster.dispose();
      this.monster = null;
    }
    if (this.stalker) {
      this.stalker.dispose();
      this.stalker = null;
    }
    if (this.crawler) {
      this.crawler.dispose();
      this.crawler = null;
    }
    if (this.enforcer) {
      this.enforcer.dispose();
      this.enforcer = null;
    }
    this.npcs = [];
    for (const av of this.remotePlayers.values()) {
      this.scene.remove(av.group);
    }
    this.remotePlayers.clear();
    if (this.network) {
      this.network.destroy();
      this.network = null;
    }
    this.sound.dispose();
  }
}

window.FrekansApp = new FrekansGameEngine();
