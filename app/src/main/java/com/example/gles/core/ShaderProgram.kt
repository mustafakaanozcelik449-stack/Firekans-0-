package com.example.gles.core

import android.opengl.GLES30
import android.util.Log

private const val TAG = "ShaderProgram"

class ShaderProgram(
  private val vertexSrc: String,
  private val fragmentSrc: String,
) {
  var programId: Int = 0
    private set
  private val uniformCache = HashMap<String, Int>(32)

  private fun ensureCompiled(): Int {
    if (programId != 0 && GLES30.glIsProgram(programId)) {
      return programId
    }
    programId = 0
    uniformCache.clear()

    val vs = compileShader(GLES30.GL_VERTEX_SHADER, vertexSrc)
    val fs = compileShader(GLES30.GL_FRAGMENT_SHADER, fragmentSrc)
    val pid = GLES30.glCreateProgram()
    if (pid == 0) {
      GLES30.glDeleteShader(vs)
      GLES30.glDeleteShader(fs)
      throw IllegalStateException("glCreateProgram returned 0 (no active OpenGL context)")
    }
    GLES30.glAttachShader(pid, vs)
    GLES30.glAttachShader(pid, fs)
    GLES30.glLinkProgram(pid)

    val linkStatus = IntArray(1)
    GLES30.glGetProgramiv(pid, GLES30.GL_LINK_STATUS, linkStatus, 0)
    GLES30.glDeleteShader(vs)
    GLES30.glDeleteShader(fs)
    if (linkStatus[0] == 0) {
      val info = GLES30.glGetProgramInfoLog(pid)
      GLES30.glDeleteProgram(pid)
      Log.e(TAG, "Program link error: $info")
      throw IllegalStateException("Shader link failed: $info")
    }
    programId = pid
    return pid
  }

  private fun compileShader(type: Int, src: String): Int {
    val id = GLES30.glCreateShader(type)
    if (id == 0) {
      throw IllegalStateException("glCreateShader($type) returned 0 (no active OpenGL context)")
    }
    GLES30.glShaderSource(id, src)
    GLES30.glCompileShader(id)
    val status = IntArray(1)
    GLES30.glGetShaderiv(id, GLES30.GL_COMPILE_STATUS, status, 0)
    if (status[0] == 0) {
      val info = GLES30.glGetShaderInfoLog(id)
      GLES30.glDeleteShader(id)
      Log.e(TAG, "Shader compile error ($type): $info")
      throw IllegalStateException("Shader compile failed: $info")
    }
    return id
  }

  fun invalidateGl() {
    programId = 0
    uniformCache.clear()
  }

  fun use() {
    val pid = ensureCompiled()
    GLES30.glUseProgram(pid)
  }

  fun loc(name: String): Int {
    val pid = ensureCompiled()
    return uniformCache.getOrPut(name) { GLES30.glGetUniformLocation(pid, name) }
  }

  fun setMat4(name: String, mat: FloatArray) {
    val l = loc(name)
    if (l >= 0) GLES30.glUniformMatrix4fv(l, 1, false, mat, 0)
  }

  fun setInt(name: String, v: Int) {
    val l = loc(name)
    if (l >= 0) GLES30.glUniform1i(l, v)
  }

  fun setFloat(name: String, v: Float) {
    val l = loc(name)
    if (l >= 0) GLES30.glUniform1f(l, v)
  }

  fun setVec2(name: String, x: Float, y: Float) {
    val l = loc(name)
    if (l >= 0) GLES30.glUniform2f(l, x, y)
  }

  fun setVec3(name: String, x: Float, y: Float, z: Float) {
    val l = loc(name)
    if (l >= 0) GLES30.glUniform3f(l, x, y, z)
  }

  fun setVec3(name: String, c: Color3) {
    setVec3(name, c.r, c.g, c.b)
  }

  fun setVec4(name: String, x: Float, y: Float, z: Float, w: Float) {
    val l = loc(name)
    if (l >= 0) GLES30.glUniform4f(l, x, y, z, w)
  }

  fun dispose() {
    if (programId != 0) {
      GLES30.glDeleteProgram(programId)
      programId = 0
    }
    uniformCache.clear()
  }
}

/**
 * Main OpenGL ES 3.0 Bunker Lit + Normal-Mapped + Tactical Flashlight + UV + Fog Shader.
 */
class BunkerWorldShader {
  val program = ShaderProgram(WORLD_VERT, WORLD_FRAG)

  fun setPointLights(
    positions: FloatArray,
    colors: FloatArray,
    ranges: FloatArray,
    count: Int,
  ) {
    val clamped = count.coerceIn(0, MAX_POINT_LIGHTS)
    program.setInt("uPointCount", clamped)
    if (clamped > 0) {
      val posLoc = program.loc("uPointPos")
      val colLoc = program.loc("uPointColor")
      val rngLoc = program.loc("uPointRange")
      if (posLoc >= 0) GLES30.glUniform3fv(posLoc, clamped, positions, 0)
      if (colLoc >= 0) GLES30.glUniform3fv(colLoc, clamped, colors, 0)
      if (rngLoc >= 0) GLES30.glUniform1fv(rngLoc, clamped, ranges, 0)
    }
  }

  fun setSkinning(enabled: Boolean, bones: FloatArray? = null, boneCount: Int = 0) {
    program.setInt("uSkinned", if (enabled) 1 else 0)
    if (enabled && bones != null && boneCount > 0) {
      var loc = program.loc("uBones")
      if (loc < 0) loc = program.loc("uBones[0]")
      if (loc >= 0) {
        GLES30.glUniformMatrix4fv(loc, boneCount.coerceIn(1, MAX_BONES), false, bones, 0)
      }
    }
  }

  fun dispose() = program.dispose()

  companion object {
    const val MAX_POINT_LIGHTS = 10
    const val MAX_BONES = 60

    private const val WORLD_VERT = """#version 300 es
precision highp float;

layout(location = 0) in vec3 aPos;
layout(location = 1) in vec3 aNormal;
layout(location = 2) in vec2 aUv;
layout(location = 3) in vec4 aJoints;
layout(location = 4) in vec4 aWeights;

uniform mat4 uModel;
uniform mat4 uViewProj;
uniform vec2 uUvRepeat;
uniform int uSkinned;
uniform mat4 uBones[60];

out vec3 vWorldPos;
out vec3 vWorldNormal;
out vec2 vUv;

void main() {
  vec4 localPos = vec4(aPos, 1.0);
  vec3 localNormal = aNormal;
  if (uSkinned == 1) {
    float wSum = aWeights.x + aWeights.y + aWeights.z + aWeights.w;
    if (wSum > 0.001) {
      vec4 wn = aWeights / wSum;
      mat4 skinMat =
        wn.x * uBones[clamp(int(aJoints.x + 0.5), 0, 59)] +
        wn.y * uBones[clamp(int(aJoints.y + 0.5), 0, 59)] +
        wn.z * uBones[clamp(int(aJoints.z + 0.5), 0, 59)] +
        wn.w * uBones[clamp(int(aJoints.w + 0.5), 0, 59)];
      localPos = skinMat * localPos;
      localNormal = mat3(skinMat) * localNormal;
    }
  }
  vec4 wp = uModel * localPos;
  vWorldPos = wp.xyz;
  vWorldNormal = normalize(mat3(uModel) * localNormal);
  vUv = aUv * uUvRepeat;
  gl_Position = uViewProj * wp;
}
"""

    private const val WORLD_FRAG = """#version 300 es
precision highp float;

in vec3 vWorldPos;
in vec3 vWorldNormal;
in vec2 vUv;

uniform sampler2D uDiffuseMap;
uniform sampler2D uNormalMap;
uniform sampler2D uFlashCookieMap;

uniform int uHasDiffuse;
uniform int uHasNormal;
uniform int uHasFlashCookie;
uniform int uUnlit;
uniform int uQualityTier; // 0 = PERFORMANCE, 1 = LOW, 2 = MEDIUM+
uniform float uNormalStrength;
uniform float uHorrorSkin; // 0 = off, >0.5 = bio-gore / sinew / chitin detail

uniform vec4 uBaseColor;
uniform vec3 uEmissiveColor;
uniform float uEmissiveIntensity;
uniform float uMetallic;
uniform float uRoughness;
uniform float uUvClue;

uniform vec3 uCameraPos;
uniform vec3 uAmbientSky;
uniform vec3 uAmbientGround;
uniform vec3 uFogColor;
uniform float uFogDensity;
uniform float uExposure;

uniform vec3 uFlashPos;
uniform vec3 uFlashDir;
uniform vec3 uFlashRight;
uniform vec3 uFlashUp;
uniform vec3 uFlashColor;
uniform float uFlashIntensity;
uniform float uFlashCosInner;
uniform float uFlashCosOuter;
uniform float uFlashRange;
uniform int uFlashUvMode;

uniform int uPointCount;
uniform vec3 uPointPos[10];
uniform vec3 uPointColor[10];
uniform float uPointRange[10];

out vec4 fragColor;

vec3 perturbNormal(vec3 N, vec3 pos, vec2 uv) {
  vec3 mapN = texture(uNormalMap, uv).xyz * 2.0 - 1.0;
  mapN.xy *= uNormalStrength;
  vec3 dp1 = dFdx(pos);
  vec3 dp2 = dFdy(pos);
  vec2 duv1 = dFdx(uv);
  vec2 duv2 = dFdy(uv);
  vec3 dp2perp = cross(dp2, N);
  vec3 dp1perp = cross(N, dp1);
  vec3 T = dp2perp * duv1.x + dp1perp * duv2.x;
  vec3 B = dp2perp * duv1.y + dp1perp * duv2.y;
  float invmax = inversesqrt(max(dot(T, T), dot(B, B)) + 1e-6);
  mat3 TBN = mat3(T * invmax, B * invmax, N);
  return normalize(TBN * mapN);
}

float horrorField(vec3 p) {
  float a = sin(p.x * 19.0 + sin(p.y * 13.0) * 1.4) * cos(p.z * 17.0 + sin(p.x * 11.0));
  float b = sin((p.x + p.y) * 37.0) * cos((p.y - p.z) * 31.0);
  return a * 0.65 + b * 0.35;
}

float microDetail(vec3 p) {
  float n1 = sin(p.x * 53.0 + p.z * 47.0) * cos(p.y * 61.0 - p.x * 37.0);
  float n2 = sin((p.x - p.z) * 109.0) * cos((p.y + p.x) * 97.0);
  return n1 * 0.6 + n2 * 0.4;
}

vec3 perturbHorrorNormal(vec3 N, vec3 pos, float f, float strength) {
  vec3 grad = vec3(dFdx(f), dFdy(f), 0.0);
  vec3 dp1 = dFdx(pos);
  vec3 dp2 = dFdy(pos);
  vec3 bump = (dp1 * grad.x + dp2 * grad.y);
  return normalize(N - bump * (18.0 * strength));
}

vec3 acesToneMap(vec3 x) {
  float a = 2.51;
  float b = 0.03;
  float c = 2.43;
  float d = 0.59;
  float e = 0.14;
  return clamp((x * (a * x + b)) / (x * (c * x + d) + e), 0.0, 1.0);
}

vec3 ggxSpec(vec3 N, vec3 V, vec3 L, float ndotl, float rough, vec3 f0) {
  vec3 H = normalize(L + V);
  float ndoth = max(dot(N, H), 0.0);
  float vdoth = max(dot(V, H), 0.0);
  float r = clamp(rough, 0.05, 0.98);
  float r2 = r * r;
  float a2 = r2 * r2;
  float denom = ndoth * ndoth * (a2 - 1.0) + 1.0;
  float D = a2 / (3.14159265 * denom * denom + 1e-4);
  float om = clamp(1.0 - vdoth, 0.0, 1.0);
  float om2 = om * om;
  vec3 F = f0 + (vec3(1.0) - f0) * (om2 * om2 * om);
  float geom = 0.25 / max(ndotl + max(dot(N, V), 0.05) + 0.12, 0.18);
  return min(D * F * geom, vec3(4.5));
}

void main() {
  vec4 texCol = uHasDiffuse == 1 ? texture(uDiffuseMap, vUv) : vec4(1.0);
  vec4 albedo = texCol * uBaseColor;
  if (albedo.a < 0.03) discard;

  float cavityGrime = 1.0;
  float ridgeVeins = 0.0;
  float horrorSample = 0.0;
  float microGrain = (uQualityTier >= 1) ? microDetail(vWorldPos) : 0.0;
  if (uQualityTier >= 1 && uUnlit == 0) {
    albedo.rgb *= (1.0 + microGrain * 0.055);
  }
  if (uHorrorSkin > 0.5 && uQualityTier >= 1) {
    horrorSample = horrorField(vWorldPos * (uHorrorSkin > 1.5 ? 1.35 : 0.95));
    cavityGrime = mix(0.64, 1.12, smoothstep(-0.6, 0.7, horrorSample));
    ridgeVeins = smoothstep(0.50, 0.92, horrorSample);
    albedo.rgb *= cavityGrime;
  }

  vec3 viewVec = uCameraPos - vWorldPos;
  float distCam = length(viewVec);
  vec3 V = viewVec / max(distCam, 1e-4);

  vec3 totalLight = vec3(0.0);

  if (uUnlit == 1) {
    totalLight = albedo.rgb + uEmissiveColor * uEmissiveIntensity;
  } else {
    vec3 N = normalize(vWorldNormal);
    if (uHasNormal == 1 && uQualityTier >= 1) {
      N = perturbNormal(N, vWorldPos, vUv);
    }
    if (uHorrorSkin > 0.5 && uQualityTier >= 2) {
      N = perturbHorrorNormal(N, vWorldPos, horrorSample, uHorrorSkin > 1.5 ? 0.62 : 0.44);
    } else if (uQualityTier >= 2) {
      N = perturbHorrorNormal(N, vWorldPos, microGrain, 0.08);
    }

    // Hemisphere ambient + subtle metallic IBL bounce
    float hemi = N.y * 0.5 + 0.5;
    vec3 envBounce = mix(uAmbientGround, uAmbientSky, hemi);
    vec3 diffTint = albedo.rgb * (1.0 - uMetallic * 0.55);
    vec3 ambient = envBounce * diffTint;
    float ndotv = max(dot(N, V), 0.0);
    float fresnel = 0.0;
    if (uQualityTier >= 1) {
      float omv = clamp(1.0 - ndotv, 0.0, 1.0);
      fresnel = uHorrorSkin > 0.5 ? (omv * omv) : (omv * omv * omv);
    }
    vec3 f0 = mix(vec3(0.04), albedo.rgb, uMetallic);
    if (uQualityTier >= 1) {
      vec3 baseRim = mix(uAmbientSky * 1.25, uFlashColor * 0.18, clamp(uFlashIntensity * 0.12, 0.0, 1.0));
      vec3 rimCol = uHorrorSkin > 0.5 ? mix(baseRim, vec3(0.32, 0.04, 0.04), 0.48) : baseRim;
      ambient += rimCol * fresnel * (0.26 + uMetallic * 0.42 + (uHorrorSkin > 0.5 ? 0.36 : 0.0));
      vec3 R = reflect(-V, N);
      float skySpec = smoothstep(-0.2, 0.85, R.y);
      ambient += mix(uAmbientGround * 0.5, uAmbientSky * 1.4, skySpec) * f0 * (1.0 - uRoughness) * 0.45;
    }
    totalLight += ambient;

    float effRough = uHorrorSkin > 0.5
      ? mix(uRoughness, 0.15, ridgeVeins * 0.65)
      : clamp(uRoughness + microGrain * 0.04, 0.04, 0.98);

    // Tactical Flashlight Spotlight + Optical Cookie (squared distance early-out)
    float uvBoost = 0.0;
    if (uFlashIntensity > 0.005) {
      vec3 toSurf = vWorldPos - uFlashPos;
      float fDistSq = dot(toSurf, toSurf);
      float fRangeSq = uFlashRange * uFlashRange;
      if (fDistSq < fRangeSq) {
        float fDist = sqrt(fDistSq);
        vec3 Lf = toSurf / max(fDist, 1e-4);
        float cosTheta = dot(Lf, uFlashDir);
        float cone = smoothstep(uFlashCosOuter, uFlashCosInner, cosTheta);
        if (cone > 0.001) {
          float att = clamp(1.0 - (fDist / uFlashRange), 0.0, 1.0);
          att = att * att;
          float cookie = 1.0;
          if (uHasFlashCookie == 1) {
            float invSinCone = inversesqrt(max(1.0 - uFlashCosOuter * uFlashCosOuter, 1e-4));
            float projX = dot(Lf, uFlashRight) * invSinCone;
            float projY = dot(Lf, uFlashUp) * invSinCone;
            vec2 cuv = vec2(projX * 0.5 + 0.5, projY * 0.5 + 0.5);
            cookie = texture(uFlashCookieMap, clamp(cuv, 0.0, 1.0)).r;
          }
          vec3 L = -Lf;
          float ndotl = max(dot(N, L), 0.0);
          vec3 spec = (uQualityTier >= 1) ? ggxSpec(N, V, L, ndotl, effRough, f0) : vec3(0.0);
          float fPower = uFlashIntensity * cone * att * cookie;
          vec3 sss = (uQualityTier >= 1 && uHorrorSkin > 0.5)
            ? vec3(0.36, 0.035, 0.025) * pow(clamp(dot(N, L) + 0.34, 0.0, 1.0), 2.1) * (0.45 + 0.55 * fresnel)
            : vec3(0.0);
          totalLight += uFlashColor * fPower * (diffTint * ndotl + sss + spec * ndotl);
          if (uFlashUvMode == 1) {
            uvBoost = cone * att;
          }
        }
      }
    }

    // Dynamic Point Lights (squared distance early-out + tiered cap: 2 / 4 / 10)
    int maxLights = uQualityTier == 0 ? min(uPointCount, 2) : (uQualityTier == 1 ? min(uPointCount, 4) : min(uPointCount, 10));
    for (int i = 0; i < 10; i++) {
      if (i >= maxLights) break;
      vec3 toLight = uPointPos[i] - vWorldPos;
      float range = max(uPointRange[i], 0.1);
      float dSq = dot(toLight, toLight);
      if (dSq < range * range) {
        float d = sqrt(dSq);
        vec3 L = toLight / max(d, 1e-4);
        float att = clamp(1.0 - (d / range), 0.0, 1.0);
        att = att * att;
        float ndotl = max(dot(N, L), 0.0);
        if (uQualityTier >= 2) {
          vec3 spec = ggxSpec(N, V, L, ndotl, effRough, f0) * 0.72;
          totalLight += uPointColor[i] * att * (diffTint * ndotl + spec * ndotl + fresnel * 0.08 * albedo.rgb);
        } else {
          totalLight += uPointColor[i] * att * (diffTint * ndotl);
        }
      }
    }

    totalLight += uEmissiveColor * uEmissiveIntensity;

    // UV Phosphorescent Wall Clue illumination
    if (uUvClue > 0.5) {
      float alphaReveal = mix(0.06, 1.0, clamp(uvBoost * 2.4, 0.0, 1.0));
      albedo.a *= alphaReveal;
      totalLight += texCol.rgb * uvBoost * 2.2;
    }
  }

  // Exponential Squared Horror Fog (multiplied instead of pow)
  float fogArg = distCam * uFogDensity;
  float fogFactor = clamp(1.0 - exp(-(fogArg * fogArg)), 0.0, 1.0);
  vec3 litFogged = mix(totalLight, uFogColor, fogFactor);

  // Exposure + Tone Mapping + Gamma (fast Reinhard + sqrt gamma in Performance Mode)
  vec3 mapped;
  vec3 exposed = litFogged * uExposure;
  if (uQualityTier == 0) {
    mapped = exposed / (vec3(1.0) + exposed);
    mapped = sqrt(max(mapped, vec3(0.0)));
  } else {
    mapped = acesToneMap(exposed);
    mapped = pow(mapped, vec3(1.0 / 2.2));
  }
  fragColor = vec4(mapped, albedo.a);
}
"""
  }
}

/**
 * Offscreen HDR-ish Render Target + Fullscreen Post-Process Shader
 * (Resolution Scaling + Vignette + Chromatic Aberration + Film Grain + Bloom Tint).
 */
class PostProcessPipeline {
  private var fboId = 0
  private var colorTexId = 0
  private var depthRboId = 0
  private var width = 0
  private var height = 0
  private var quad: GpuMesh? = null
  private val shader = ShaderProgram(POST_VERT, POST_FRAG)
  var isTargetReady: Boolean = false
    private set

  fun invalidateGl() {
    fboId = 0
    colorTexId = 0
    depthRboId = 0
    width = 0
    height = 0
    isTargetReady = false
    quad = null
    shader.invalidateGl()
  }

  fun ensureTarget(targetW: Int, targetH: Int): Boolean {
    val maxTexArr = IntArray(1)
    val maxRbArr = IntArray(1)
    GLES30.glGetIntegerv(GLES30.GL_MAX_TEXTURE_SIZE, maxTexArr, 0)
    GLES30.glGetIntegerv(GLES30.GL_MAX_RENDERBUFFER_SIZE, maxRbArr, 0)
    val maxDim = listOf(maxTexArr[0], maxRbArr[0], 2560).filter { it >= 64 }.minOrNull() ?: 2048

    val w = targetW.coerceIn(64, maxDim)
    val h = targetH.coerceIn(64, maxDim)
    if (w == width && h == height && fboId != 0 && isTargetReady) return true

    releaseTarget()
    width = w
    height = h

    if (buildFramebuffer(w, h, GLES30.GL_DEPTH_COMPONENT24)) {
      isTargetReady = true
      if (quad == null) {
        quad = MeshBuilders.createScreenQuad()
      }
      return true
    }

    releaseTarget()
    if (buildFramebuffer(w, h, GLES30.GL_DEPTH_COMPONENT16)) {
      isTargetReady = true
      if (quad == null) {
        quad = MeshBuilders.createScreenQuad()
      }
      return true
    }

    releaseTarget()
    isTargetReady = false
    GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
    return false
  }

  private fun buildFramebuffer(w: Int, h: Int, depthFormat: Int): Boolean {
    val fbos = IntArray(1)
    val texs = IntArray(1)
    val rbos = IntArray(1)
    GLES30.glGenFramebuffers(1, fbos, 0)
    GLES30.glGenTextures(1, texs, 0)
    GLES30.glGenRenderbuffers(1, rbos, 0)
    fboId = fbos[0]
    colorTexId = texs[0]
    depthRboId = rbos[0]
    if (fboId == 0 || colorTexId == 0 || depthRboId == 0) {
      return false
    }

    GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, colorTexId)
    GLES30.glTexImage2D(
      GLES30.GL_TEXTURE_2D,
      0,
      GLES30.GL_RGBA8,
      w,
      h,
      0,
      GLES30.GL_RGBA,
      GLES30.GL_UNSIGNED_BYTE,
      null,
    )
    GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
    GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
    GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
    GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)

    GLES30.glBindRenderbuffer(GLES30.GL_RENDERBUFFER, depthRboId)
    GLES30.glRenderbufferStorage(GLES30.GL_RENDERBUFFER, depthFormat, w, h)

    GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fboId)
    GLES30.glFramebufferTexture2D(
      GLES30.GL_FRAMEBUFFER,
      GLES30.GL_COLOR_ATTACHMENT0,
      GLES30.GL_TEXTURE_2D,
      colorTexId,
      0,
    )
    GLES30.glFramebufferRenderbuffer(
      GLES30.GL_FRAMEBUFFER,
      GLES30.GL_DEPTH_ATTACHMENT,
      GLES30.GL_RENDERBUFFER,
      depthRboId,
    )
    val status = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER)
    GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
    if (status != GLES30.GL_FRAMEBUFFER_COMPLETE) {
      Log.w(TAG, "PostProcess FBO incomplete (status=$status, depth=$depthFormat, ${w}x${h})")
      return false
    }
    return true
  }

  fun bindForScenePass() {
    if (isTargetReady && fboId != 0) {
      GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fboId)
      GLES30.glViewport(0, 0, width, height)
    } else {
      GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
    }
  }

  fun renderToScreen(
    screenW: Int,
    screenH: Int,
    timeSec: Float,
    bloomStrength: Float,
    chromaticAmount: Float,
    grainAmount: Float,
    vignetteStrength: Float,
    damageFlash: Float,
  ) {
    if (!isTargetReady || fboId == 0 || colorTexId == 0) return
    GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
    GLES30.glViewport(0, 0, screenW, screenH)
    GLES30.glDisable(GLES30.GL_DEPTH_TEST)

    shader.use()
    GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
    GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, colorTexId)
    shader.setInt("uScreenTex", 0)
    shader.setVec2("uTexelSize", 1f / width.coerceAtLeast(1), 1f / height.coerceAtLeast(1))
    shader.setFloat("uTime", timeSec)
    shader.setFloat("uBloom", bloomStrength)
    shader.setFloat("uChromatic", chromaticAmount)
    shader.setFloat("uGrain", grainAmount)
    shader.setFloat("uVignette", vignetteStrength)
    shader.setFloat("uDamageFlash", damageFlash)
    quad?.draw()

    GLES30.glEnable(GLES30.GL_DEPTH_TEST)
  }

  fun releaseTarget() {
    if (fboId != 0) GLES30.glDeleteFramebuffers(1, intArrayOf(fboId), 0)
    if (colorTexId != 0) GLES30.glDeleteTextures(1, intArrayOf(colorTexId), 0)
    if (depthRboId != 0) GLES30.glDeleteRenderbuffers(1, intArrayOf(depthRboId), 0)
    fboId = 0
    colorTexId = 0
    depthRboId = 0
    width = 0
    height = 0
    isTargetReady = false
  }

  fun dispose() {
    releaseTarget()
    quad?.dispose()
    quad = null
    shader.dispose()
  }

  companion object {
    private const val POST_VERT = """#version 300 es
precision highp float;
layout(location = 0) in vec3 aPos;
layout(location = 2) in vec2 aUv;
out vec2 vUv;
void main() {
  vUv = aUv;
  gl_Position = vec4(aPos.xy, 0.0, 1.0);
}
"""

    private const val POST_FRAG = """#version 300 es
precision highp float;
in vec2 vUv;
uniform sampler2D uScreenTex;
uniform vec2 uTexelSize;
uniform float uTime;
uniform float uBloom;
uniform float uChromatic;
uniform float uGrain;
uniform float uVignette;
uniform float uDamageFlash;
out vec4 fragColor;

float hash(vec2 p) {
  return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453123);
}

void main() {
  if (uBloom <= 0.01 && uChromatic <= 0.0001 && uGrain <= 0.001 && uDamageFlash <= 0.01 && uVignette <= 0.01) {
    fragColor = vec4(texture(uScreenTex, vUv).rgb, 1.0);
    return;
  }

  vec2 centered = vUv - 0.5;
  float dist = length(centered);

  vec3 col;
  vec3 centerCol = texture(uScreenTex, vUv).rgb;
  if (uChromatic > 0.0001) {
    vec2 shift = centered * uChromatic * (0.45 + dist);
    col.r = texture(uScreenTex, clamp(vUv + shift, 0.0, 1.0)).r;
    col.g = centerCol.g;
    col.b = texture(uScreenTex, clamp(vUv - shift, 0.0, 1.0)).b;

    // Subtle micro-clarity unsharp sharpen pass (clamped to avoid ringing)
    vec2 sp = uTexelSize * 1.15;
    vec3 nAvg = (
      texture(uScreenTex, clamp(vUv + vec2(sp.x, 0.0), 0.0, 1.0)).rgb +
      texture(uScreenTex, clamp(vUv - vec2(sp.x, 0.0), 0.0, 1.0)).rgb +
      texture(uScreenTex, clamp(vUv + vec2(0.0, sp.y), 0.0, 1.0)).rgb +
      texture(uScreenTex, clamp(vUv - vec2(0.0, sp.y), 0.0, 1.0)).rgb
    ) * 0.25;
    vec3 detail = clamp(col - nAvg, vec3(-0.14), vec3(0.14));
    col = clamp(col + detail * 0.26, 0.0, 1.0);
  } else {
    col = centerCol;
  }

  if (uBloom > 0.01) {
    vec2 off1 = uTexelSize * 1.9;
    vec3 ring1 = (
      texture(uScreenTex, clamp(vUv + vec2(off1.x, 0.0), 0.0, 1.0)).rgb +
      texture(uScreenTex, clamp(vUv - vec2(off1.x, 0.0), 0.0, 1.0)).rgb +
      texture(uScreenTex, clamp(vUv + vec2(0.0, off1.y), 0.0, 1.0)).rgb +
      texture(uScreenTex, clamp(vUv - vec2(0.0, off1.y), 0.0, 1.0)).rgb
    ) * 0.25;
    vec3 blur = ring1;
    if (uBloom > 0.25) {
      vec2 off2 = uTexelSize * 3.8;
      vec3 ring2 = (
        texture(uScreenTex, clamp(vUv + vec2(off2.x, off2.y), 0.0, 1.0)).rgb +
        texture(uScreenTex, clamp(vUv + vec2(-off2.x, off2.y), 0.0, 1.0)).rgb +
        texture(uScreenTex, clamp(vUv + vec2(off2.x, -off2.y), 0.0, 1.0)).rgb +
        texture(uScreenTex, clamp(vUv - vec2(off2.x, off2.y), 0.0, 1.0)).rgb
      ) * 0.25;
      blur = ring1 * 0.62 + ring2 * 0.38;
    }
    vec3 bright = max(blur - vec3(0.52), vec3(0.0));
    col += bright * uBloom * 0.88;
  }

  // Survival-horror split-tone grade (cool desaturated steel shadows + warm amber/crimson highlights)
  float luma = dot(col, vec3(0.299, 0.587, 0.114));
  vec3 coldShadow = mix(vec3(luma) * vec3(0.84, 0.96, 1.05), col, 0.80);
  vec3 warmHigh = mix(col, col * vec3(1.04, 1.01, 0.96), smoothstep(0.50, 0.95, luma));
  col = mix(coldShadow, warmHigh, smoothstep(0.08, 0.62, luma));

  float vig = smoothstep(0.88, 0.22, dist);
  col *= mix(1.0, vig, clamp(uVignette, 0.0, 1.0));

  if (uDamageFlash > 0.01) {
    col = mix(col, vec3(0.72, 0.03, 0.03), clamp(uDamageFlash * (0.4 + dist), 0.0, 0.85));
  }

  if (uGrain > 0.001) {
    float n = hash(vUv * 512.0 + vec2(uTime * 37.0, uTime * 19.0)) - 0.5;
    col += vec3(n * uGrain);
  }

  fragColor = vec4(clamp(col, 0.0, 1.0), 1.0);
}
"""
  }
}
