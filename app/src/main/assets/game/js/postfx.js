import * as THREE from 'https://frekans0.local/vendor/three.module.js';

export function createBunkerEnvironment(renderer) {
  const pmrem = new THREE.PMREMGenerator(renderer);
  pmrem.compileEquirectangularShader();

  const envScene = new THREE.Scene();
  envScene.background = new THREE.Color(0x0b1218);

  // Subtle industrial reflection panels so wet floors, pipes, glass & metal gleam naturally
  const panelGeo = new THREE.PlaneGeometry(8, 8);
  const panels = [
    { pos: [0, 6, 0], rot: [Math.PI / 2, 0, 0], color: 0x4b6a80, intensity: 2.3 },
    { pos: [0, -6, 0], rot: [-Math.PI / 2, 0, 0], color: 0x1a252e, intensity: 0.9 },
    { pos: [8, 1, 0], rot: [0, -Math.PI / 2, 0], color: 0x387862, intensity: 1.85 },
    { pos: [-8, 1, 0], rot: [0, Math.PI / 2, 0], color: 0x6b5232, intensity: 1.5 },
    { pos: [0, 1, 8], rot: [0, Math.PI, 0], color: 0x355b78, intensity: 1.65 },
    { pos: [0, 1, -8], rot: [0, 0, 0], color: 0x2f4659, intensity: 1.4 },
  ];

  panels.forEach((p) => {
    const mat = new THREE.MeshBasicMaterial({
      color: new THREE.Color(p.color).multiplyScalar(p.intensity),
      side: THREE.DoubleSide,
    });
    const m = new THREE.Mesh(panelGeo, mat);
    m.position.set(...p.pos);
    m.rotation.set(...p.rot);
    envScene.add(m);
  });

  const envRT = pmrem.fromScene(envScene, 0.04);
  pmrem.dispose();
  panelGeo.dispose();
  return envRT;
}

const FULLSCREEN_VERT = `
  varying vec2 vUv;
  void main() {
    vUv = uv;
    gl_Position = vec4(position.xy, 0.0, 1.0);
  }
`;

const BRIGHT_EXTRACT_FRAG = `
  uniform sampler2D tDiffuse;
  uniform float uThreshold;
  varying vec2 vUv;
  void main() {
    vec4 col = texture2D(tDiffuse, vUv);
    float lum = dot(col.rgb, vec3(0.2126, 0.7152, 0.0722));
    float contrib = max(0.0, lum - uThreshold);
    float soft = contrib / (lum + 0.0001);
    gl_FragColor = vec4(col.rgb * soft, 1.0);
  }
`;

const BLUR_FRAG = `
  uniform sampler2D tDiffuse;
  uniform vec2 uDirection;
  uniform vec2 uResolution;
  varying vec2 vUv;
  void main() {
    vec2 off1 = vec2(1.3846153846) * uDirection / uResolution;
    vec2 off2 = vec2(3.2307692308) * uDirection / uResolution;
    vec3 sum = texture2D(tDiffuse, vUv).rgb * 0.2270270270;
    sum += texture2D(tDiffuse, vUv + off1).rgb * 0.3162162162;
    sum += texture2D(tDiffuse, vUv - off1).rgb * 0.3162162162;
    sum += texture2D(tDiffuse, vUv + off2).rgb * 0.0702702703;
    sum += texture2D(tDiffuse, vUv - off2).rgb * 0.0702702703;
    gl_FragColor = vec4(sum, 1.0);
  }
`;

const COMPOSITE_FRAG = `
  uniform sampler2D tScene;
  uniform sampler2D tBloom;
  uniform vec2 uTexelSize;
  uniform float uBloomStrength;
  uniform float uChromatic;
  uniform float uSharpen;
  uniform float uGrain;
  uniform float uVignette;
  uniform float uTime;
  uniform float uDamage;
  varying vec2 vUv;

  float hash12(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
  }

  vec3 acesFilm(vec3 x) {
    float a = 2.51;
    float b = 0.03;
    float c = 2.43;
    float d = 0.59;
    float e = 0.14;
    return clamp((x * (a * x + b)) / (x * (c * x + d) + e), 0.0, 1.0);
  }

  void main() {
    vec2 dir = vUv - vec2(0.5);
    float dist = length(dir);
    vec2 shift = dir * uChromatic * dist;

    vec3 center = texture2D(tScene, vUv).rgb;
    float r = uChromatic > 0.0001 ? texture2D(tScene, vUv + shift).r : center.r;
    float b = uChromatic > 0.0001 ? texture2D(tScene, vUv - shift).b : center.b;
    vec3 sceneCol = vec3(r, center.g, b);

    // 5-tap Contrast-Adaptive Sharpening for razor-sharp 2K/4K textures & rivets
    if (uSharpen > 0.005) {
      vec3 n = texture2D(tScene, vUv + vec2(0.0, uTexelSize.y)).rgb;
      vec3 s = texture2D(tScene, vUv - vec2(0.0, uTexelSize.y)).rgb;
      vec3 e = texture2D(tScene, vUv + vec2(uTexelSize.x, 0.0)).rgb;
      vec3 w = texture2D(tScene, vUv - vec2(uTexelSize.x, 0.0)).rgb;
      vec3 avg = (n + s + e + w) * 0.25;
      sceneCol = max(vec3(0.0), sceneCol + (center - avg) * uSharpen);
    }

    vec3 bloomCol = uBloomStrength > 0.005 ? texture2D(tBloom, vUv).rgb : vec3(0.0);
    vec3 col = sceneCol + bloomCol * uBloomStrength;

    // Cinematic horror color grade (cool cyan shadows, crisp specular highlights)
    col = acesFilm(col * 1.15);
    col = mix(col, col * vec3(0.94, 1.02, 1.06), 0.28);

    // Damage crimson edge tint
    col = mix(col, vec3(0.75, 0.05, 0.06), uDamage * smoothstep(0.18, 0.78, dist) * 0.65);

    // Subtle cinematic vignette
    float vig = smoothstep(0.95, 0.28, dist);
    col *= mix(1.0, vig, uVignette);

    // Micro film grain (prevents dark shadow banding)
    if (uGrain > 0.001) {
      float noise = (hash12(vUv * 512.0 + fract(uTime * 17.3)) - 0.5) * uGrain;
      col = clamp(col + noise, 0.0, 1.0);
    }

    // Linear -> sRGB gamma
    col = pow(col, vec3(1.0 / 2.2));
    gl_FragColor = vec4(col, 1.0);
  }
`;

export class HorrorPostProcessor {
  constructor(renderer, scene, camera) {
    this.renderer = renderer;
    this.scene = scene;
    this.camera = camera;
    this.enabled = true;
    this.bloomScale = 0.45;
    this.bloomPasses = 2;

    const w = Math.max(2, window.innerWidth);
    const h = Math.max(2, window.innerHeight);
    const dpr = renderer.getPixelRatio();
    const rw = Math.floor(w * dpr);
    const rh = Math.floor(h * dpr);

    try {
      const isWebGL2 = renderer.capabilities && renderer.capabilities.isWebGL2;
      const hasFloatRT =
        renderer.extensions &&
        (renderer.extensions.has('EXT_color_buffer_float') ||
          renderer.extensions.has('EXT_color_buffer_half_float'));
      const rtType = hasFloatRT ? THREE.HalfFloatType : THREE.UnsignedByteType;

      this.sceneRT = new THREE.WebGLRenderTarget(rw, rh, {
        type: rtType,
        minFilter: THREE.LinearFilter,
        magFilter: THREE.LinearFilter,
        samples: isWebGL2 && hasFloatRT ? 4 : 0,
      });

      const bw = Math.max(2, Math.floor(rw * this.bloomScale));
      const bh = Math.max(2, Math.floor(rh * this.bloomScale));
      const bloomOpts = {
        type: rtType,
        minFilter: THREE.LinearFilter,
        magFilter: THREE.LinearFilter,
      };
      this.bloomRT1 = new THREE.WebGLRenderTarget(bw, bh, bloomOpts);
      this.bloomRT2 = new THREE.WebGLRenderTarget(bw, bh, bloomOpts);

      this.quadScene = new THREE.Scene();
      this.quadCam = new THREE.OrthographicCamera(-1, 1, 1, -1, 0, 1);
      this.quadGeo = new THREE.PlaneGeometry(2, 2);

      this.extractMat = new THREE.ShaderMaterial({
        vertexShader: FULLSCREEN_VERT,
        fragmentShader: BRIGHT_EXTRACT_FRAG,
        uniforms: {
          tDiffuse: { value: null },
          uThreshold: { value: 0.62 },
        },
        depthTest: false,
        depthWrite: false,
      });

      this.blurMat = new THREE.ShaderMaterial({
        vertexShader: FULLSCREEN_VERT,
        fragmentShader: BLUR_FRAG,
        uniforms: {
          tDiffuse: { value: null },
          uDirection: { value: new THREE.Vector2(1, 0) },
          uResolution: { value: new THREE.Vector2(bw, bh) },
        },
        depthTest: false,
        depthWrite: false,
      });

      this.compMat = new THREE.ShaderMaterial({
        vertexShader: FULLSCREEN_VERT,
        fragmentShader: COMPOSITE_FRAG,
        uniforms: {
          tScene: { value: this.sceneRT.texture },
          tBloom: { value: this.bloomRT1.texture },
          uTexelSize: { value: new THREE.Vector2(1 / rw, 1 / rh) },
          uBloomStrength: { value: 0.72 },
          uChromatic: { value: 0.0035 },
          uSharpen: { value: 0.28 },
          uGrain: { value: 0.024 },
          uVignette: { value: 0.40 },
          uTime: { value: 0 },
          uDamage: { value: 0 },
        },
        depthTest: false,
        depthWrite: false,
      });

      this.quadMesh = new THREE.Mesh(this.quadGeo, this.extractMat);
      this.quadScene.add(this.quadMesh);
    } catch (_) {
      this.enabled = false;
    }
  }

  setQuality({ bloomScale = 0.45, bloomPasses = 2, width = window.innerWidth, height = window.innerHeight } = {}) {
    this.bloomScale = Math.max(0.2, Math.min(0.75, bloomScale));
    this.bloomPasses = Math.max(1, Math.min(3, bloomPasses));
    this.setSize(width, height);
  }

  setSize(width, height) {
    if (!this.enabled) return;
    const dpr = this.renderer.getPixelRatio();
    const rw = Math.max(2, Math.floor(width * dpr));
    const rh = Math.max(2, Math.floor(height * dpr));
    const bw = Math.max(2, Math.floor(rw * this.bloomScale));
    const bh = Math.max(2, Math.floor(rh * this.bloomScale));
    this.sceneRT.setSize(rw, rh);
    this.bloomRT1.setSize(bw, bh);
    this.bloomRT2.setSize(bw, bh);
    this.blurMat.uniforms.uResolution.value.set(bw, bh);
    this.compMat.uniforms.uTexelSize.value.set(1 / rw, 1 / rh);
  }

  render(
    timeSec,
    {
      chromatic = 0.0035,
      damage = 0,
      vignette = 0.42,
      bloom = 0.72,
      sharpen = 0.28,
      grain = 0.024,
    } = {}
  ) {
    if (!this.enabled) {
      this.renderer.setRenderTarget(null);
      this.renderer.render(this.scene, this.camera);
      return;
    }

    // 1. Render main 3D scene to HDR MSAA target
    this.renderer.setRenderTarget(this.sceneRT);
    this.renderer.render(this.scene, this.camera);

    // 2. Skip bloom extraction/blur passes cleanly when bloom is disabled
    if (bloom > 0.005) {
      this.quadMesh.material = this.extractMat;
      this.extractMat.uniforms.tDiffuse.value = this.sceneRT.texture;
      this.renderer.setRenderTarget(this.bloomRT1);
      this.renderer.render(this.quadScene, this.quadCam);

      this.quadMesh.material = this.blurMat;
      for (let i = 0; i < this.bloomPasses; i++) {
        this.blurMat.uniforms.tDiffuse.value = this.bloomRT1.texture;
        this.blurMat.uniforms.uDirection.value.set(1.5 + i, 0);
        this.renderer.setRenderTarget(this.bloomRT2);
        this.renderer.render(this.quadScene, this.quadCam);

        this.blurMat.uniforms.tDiffuse.value = this.bloomRT2.texture;
        this.blurMat.uniforms.uDirection.value.set(0, 1.5 + i);
        this.renderer.setRenderTarget(this.bloomRT1);
        this.renderer.render(this.quadScene, this.quadCam);
      }
    }

    // 4. Composite final frame to screen
    this.quadMesh.material = this.compMat;
    this.compMat.uniforms.tScene.value = this.sceneRT.texture;
    this.compMat.uniforms.tBloom.value = this.bloomRT1.texture;
    this.compMat.uniforms.uTime.value = timeSec;
    this.compMat.uniforms.uChromatic.value = chromatic;
    this.compMat.uniforms.uDamage.value = damage;
    this.compMat.uniforms.uVignette.value = vignette;
    this.compMat.uniforms.uBloomStrength.value = bloom;
    this.compMat.uniforms.uSharpen.value = sharpen;
    this.compMat.uniforms.uGrain.value = grain;

    this.renderer.setRenderTarget(null);
    this.renderer.render(this.quadScene, this.quadCam);
  }

  dispose() {
    if (!this.enabled) return;
    this.sceneRT.dispose();
    this.bloomRT1.dispose();
    this.bloomRT2.dispose();
    this.quadGeo.dispose();
    this.extractMat.dispose();
    this.blurMat.dispose();
    this.compMat.dispose();
  }
}
