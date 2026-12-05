package com.example.gles.audio

import android.content.res.AssetManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Process
import android.os.SystemClock
import com.example.model.AudioQualityMode
import java.io.InputStream
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan
import kotlin.random.Random

/**
 * Pure Android native real-time PCM audio mixer and procedural SFX synthesizer.
 * Zero WebView dependency. Uses a single stereo AudioTrack (MODE_STREAM) so up to 40
 * concurrent 3D spatialized sound effects + bunker echo reverb + adaptive horror music
 * mix cleanly without hitting hardware AudioTrack instance limits.
 */
class NativeAudioEngine {

  companion object {
    const val SAMPLE_RATE = 44_100
    private const val CHUNK_FRAMES = 1024
    private const val MAX_VOICES = 40
    private const val TWO_PI = (2.0 * PI).toFloat()
  }

  private enum class ClipId {
    STEP_CONCRETE_0,
    STEP_CONCRETE_1,
    STEP_METAL_0,
    STEP_METAL_1,
    STEP_TILE_0,
    STEP_TILE_1,
    STEP_PUDDLE_0,
    STEP_PUDDLE_1,
    MONSTER_STEP_CONCRETE,
    MONSTER_STEP_METAL,
    MONSTER_STEP_PUDDLE,
    STALKER_SONAR_PATROL,
    STALKER_SONAR_ALERT,
    STALKER_CLAW_CONCRETE,
    STALKER_CLAW_METAL,
    STALKER_CLAW_TILE,
    CRAWLER_STEP,
    CRAWLER_HISS,
    HEAVY_STEP,
    ROAR_YANKI,
    ROAR_GOLGE,
    ROAR_SURUNGEN,
    ROAR_NOBETCI,
    SKINWALKER_MIMIC,
    BOUNCE_PUDDLE,
    BOUNCE_FLARE,
    BOUNCE_BATTERY,
    BOUNCE_PILL,
    BOUNCE_TASER,
    HEARTBEAT,
    BREATH_LIGHT,
    BREATH_HEAVY,
    RECOVERY_SIGH,
    ADRENALINE_RING,
    WATER_DRIP,
    FLUORESCENT_BUZZ,
    AMBIENT_CREAK,
    LOW_BATTERY_SPARK,
    ELECTRIC_SPARK,
    CLICK,
    PICKUP_GOOD,
    PICKUP_BAD,
    LOCKER_IN,
    LOCKER_OUT,
    RADIO_LOG,
    POWER_UP,
    SIREN_BLIP,
    DAMAGE_HIT,
    DOOR_OPEN,
    DOOR_CLOSE,
    DOOR_DENIED,
    DOOR_REACH,
    KEYCARD_OK,
    KEYCARD_FAIL,
    FLARE_IGNITE,
    TASER_ZAP,
    BONE_CRUNCH,
    CINEMATIC_BOOM,
    FUSE_SNAP,
    ESCAPE_HELI,
    ARRIVAL_APPROACH,
    ARRIVAL_BREACH,
    ARRIVAL_CRASH,
    SHOT_CARBINE,
    SHOT_EMP,
    SHOT_FLARE,
    SACRIFICE_BLAST,
    JUMPSCARE,
    MUSIC_KICK,
    MUSIC_ARP,
    HORROR_DRONE_LOW,
    HORROR_BOW_DREAD,
    HORROR_CHIME_EERIE,
    HORROR_TENSION_HIT,
    HORROR_CHASE_THUMP,
    HORROR_SCREECH,
    NPC_SQUELCH,
    NPC_VOICE_FEMALE,
    NPC_VOICE_INJURED,
    NPC_VOICE_SECURITY,
    NPC_VOICE_DEFAULT,
    DIALOGUE_TICK,
    CHAOS_TUNG_SAHUR,
    CHAOS_LULULU,
    CHAOS_BOOGEYMAN,
    CHAOS_BRAINROT_CHIME,
    CHAOS_DOKTOR_BEEP,
    CHAOS_SCP096_SCREAM,
    CHAOS_DIVA_CHORD,
    CHAOS_GAVEL_BANG,
    CHAOS_QUIZ_BELL,
  }

  private data class PlayCmd(
    val clipId: ClipId,
    val gainL: Float,
    val gainR: Float,
    val pitch: Float,
    val reverbSend: Float,
    val occluded: Boolean,
  )

  private class ActiveVoice {
    var active = false
    var samples: FloatArray? = null
    var pos = 0f
    var step = 1f
    var gainL = 0f
    var gainR = 0f
    var reverbSend = 0f
    var occluded = false
    var lpState = 0f
  }

  @Volatile private var assetManager: AssetManager? = null

  fun setAssetManager(assets: AssetManager?) {
    if (assets != null) {
      assetManager = assets
    }
  }

  private val clips: Map<ClipId, FloatArray> by lazy { loadAllClips(assetManager) }

  private fun loadAllClips(@Suppress("UNUSED_PARAMETER") assets: AssetManager?): Map<ClipId, FloatArray> {
    // Generate crisp 44.1kHz multi-layered acoustic foley directly instead of loading legacy 24kHz wavs.
    return ClipSynthesizer.buildAll(SAMPLE_RATE)
  }

  private fun decodePcm16Wav(stream: InputStream): FloatArray? {
    val bytes = stream.readBytes()
    if (bytes.size < 44) return null
    if (bytes[0] != 'R'.code.toByte() || bytes[1] != 'I'.code.toByte() ||
      bytes[2] != 'F'.code.toByte() || bytes[3] != 'F'.code.toByte()
    ) return null
    var pos = 12
    while (pos + 8 <= bytes.size) {
      val chunkSize = (bytes[pos + 4].toInt() and 0xFF) or
        ((bytes[pos + 5].toInt() and 0xFF) shl 8) or
        ((bytes[pos + 6].toInt() and 0xFF) shl 16) or
        ((bytes[pos + 7].toInt() and 0xFF) shl 24)
      val isData = bytes[pos] == 'd'.code.toByte() &&
        bytes[pos + 1] == 'a'.code.toByte() &&
        bytes[pos + 2] == 't'.code.toByte() &&
        bytes[pos + 3] == 'a'.code.toByte()
      pos += 8
      if (isData) {
        val byteLen = chunkSize.coerceIn(0, bytes.size - pos)
        val sampleCount = byteLen / 2
        val out = FloatArray(sampleCount)
        val inv = 1f / 32768f
        for (i in 0 until sampleCount) {
          val lo = bytes[pos + i * 2].toInt() and 0xFF
          val hi = bytes[pos + i * 2 + 1].toInt()
          val sample = (hi shl 8) or lo
          out[i] = sample * inv
        }
        return out
      }
      pos += chunkSize + (chunkSize and 1)
    }
    return null
  }

  private val pendingQueue = ConcurrentLinkedQueue<PlayCmd>()
  private var audioTrack: AudioTrack? = null
  private var mixerThread: Thread? = null
  @Volatile private var running = false
  @Volatile private var paused = false

  @Volatile var audioMode: AudioQualityMode = AudioQualityMode.FULL
    private set
  @Volatile var masterVolume: Float = 1.0f
    private set
  @Volatile var performanceMode: Boolean = false
    private set

  // 3D listener & tracked threat coordinates
  @Volatile private var listenerX = -15f
  @Volatile private var listenerY = 1.65f
  @Volatile private var listenerZ = -15f
  @Volatile private var listenerRightX = 1f
  @Volatile private var listenerRightZ = 0f
  @Volatile private var monsterX = 0f
  @Volatile private var monsterZ = 0f
  @Volatile private var stalkerX = 0f
  @Volatile private var stalkerZ = 0f

  // Adaptive music & ambience state
  @Volatile private var targetMusicIntensity = 0.1f
  @Volatile private var alarmActiveState = false
  private var musicIntensity = 0.1f
  private var musicBeatIndex = 0
  private var sirenActive = false
  private var nextSirenMs = 0L

  // Cooldown timestamps (ms)
  private var lastStepAt = 0L
  private var lastMonsterStepAt = 0L
  private var lastStalkerPulseAt = 0L
  private var lastStalkerStepAt = 0L
  private var lastCrawlerAt = 0L
  private var lastCrawlerStepAt = 0L
  private var lastHeavyStepAt = 0L
  private var lastHeartbeatAt = 0L
  private var lastBreathAt = 0L
  private var lastMusicBeatAt = 0L
  private var lastHorrorDroneAt = 0L
  private var lastHorrorChimeAt = 0L
  private var wasChaseMusic = false
  private var lastCreakAt = 0L
  private var lastDripAt = 0L
  private var lastBuzzAt = 0L
  private var lastSparkSfxAt = 0L

  fun canPlayAudio(): Boolean = audioMode != AudioQualityMode.MUTE && masterVolume > 0.01f

  fun canPlayDetail(): Boolean = !performanceMode && audioMode == AudioQualityMode.FULL && masterVolume > 0.01f

  fun setAudioSettings(
    audioMode: AudioQualityMode? = null,
    masterVolume: Float? = null,
    performanceMode: Boolean? = null,
  ) {
    if (audioMode != null) this.audioMode = audioMode
    if (masterVolume != null && masterVolume.isFinite()) {
      this.masterVolume = masterVolume.coerceIn(0f, 1f)
    }
    if (performanceMode != null) this.performanceMode = performanceMode
  }

  @Synchronized
  fun ensureStarted() {
    if (running) return

    val minBuf = AudioTrack.getMinBufferSize(
      SAMPLE_RATE,
      AudioFormat.CHANNEL_OUT_STEREO,
      AudioFormat.ENCODING_PCM_16BIT,
    ).coerceAtLeast(CHUNK_FRAMES * 4)

    val track = runCatching {
      AudioTrack.Builder()
        .setAudioAttributes(
          AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        )
        .setAudioFormat(
          AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(SAMPLE_RATE)
            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
            .build()
        )
        .setTransferMode(AudioTrack.MODE_STREAM)
        .setBufferSizeInBytes(minBuf)
        .build()
    }.getOrNull() ?: return

    audioTrack = track
    running = true
    paused = false
    runCatching { track.play() }

    mixerThread = Thread({ runMixerLoop(track) }, "FrekansAudioMixer").apply {
      isDaemon = true
      start()
    }
  }

  fun pause() {
    paused = true
    runCatching { audioTrack?.pause() }
  }

  fun resume() {
    paused = false
    runCatching { audioTrack?.play() }
  }

  @Synchronized
  fun dispose() {
    stopEmergencySiren()
    running = false
    mixerThread?.let { t ->
      runCatching { t.join(350L) }
    }
    mixerThread = null
    audioTrack?.let { tr ->
      runCatching {
        tr.pause()
        tr.flush()
        tr.stop()
        tr.release()
      }
    }
    audioTrack = null
    pendingQueue.clear()
  }

  // --- 3D Spatial Listener & Source Positioning ---

  fun updateListener(posX: Float, posY: Float, posZ: Float, fwdX: Float, fwdZ: Float) {
    listenerX = posX
    listenerY = posY
    listenerZ = posZ
    // forward cross up(0,1,0) -> right = (-fwdZ, 0, fwdX)
    val len = hypot(fwdX, fwdZ).coerceAtLeast(1e-4f)
    listenerRightX = -fwdZ / len
    listenerRightZ = fwdX / len
  }

  fun updateMonsterPosition(x: Float, y: Float, z: Float) {
    monsterX = x
    monsterZ = z
  }

  fun updateStalkerPosition(x: Float, y: Float, z: Float) {
    stalkerX = x
    stalkerZ = z
  }

  private fun computeSpatialGains(
    worldX: Float?,
    worldZ: Float?,
    baseGain: Float,
    refDist: Float = 2.8f,
    maxDist: Float = 30f,
    rolloff: Float = 1.25f,
  ): Pair<Float, Float> {
    if (worldX == null || worldZ == null) return baseGain to baseGain
    val dx = worldX - listenerX
    val dz = worldZ - listenerZ
    val dist = hypot(dx, dz)
    if (dist > maxDist) return 0f to 0f
    val atten = if (dist <= refDist) 1f else refDist / (refDist + rolloff * (dist - refDist))
    val pan = if (dist > 0.05f) {
      ((dx * listenerRightX + dz * listenerRightZ) / dist).coerceIn(-1f, 1f)
    } else {
      0f
    }
    val g = baseGain * atten
    // Equal-power-like stereo pan law
    val angle = (pan + 1f) * 0.25f * PI.toFloat()
    return (g * cos(angle) * 1.2f) to (g * sin(angle) * 1.2f)
  }

  private fun enqueue(
    clipId: ClipId,
    gain: Float = 1f,
    pitch: Float = 1f,
    reverbSend: Float = 0.2f,
    worldX: Float? = null,
    worldZ: Float? = null,
    maxDist: Float = 30f,
    occluded: Boolean = false,
  ) {
    if (!canPlayAudio()) return
    ensureStarted()
    val (gL, gR) = computeSpatialGains(worldX, worldZ, gain, maxDist = maxDist)
    if (gL + gR < 0.004f) return
    if (pendingQueue.size > 64) return
    pendingQueue.offer(
      PlayCmd(
        clipId = clipId,
        gainL = gL,
        gainR = gR,
        pitch = pitch.coerceIn(0.45f, 2.0f),
        reverbSend = if (canPlayDetail()) reverbSend else 0f,
        occluded = occluded,
      )
    )
  }

  // --- Adaptive Music & Ambience ---

  fun updateAdaptiveMusic(nowMs: Long, closestThreatDist: Float, isChase: Boolean, alarmActive: Boolean) {
    alarmActiveState = alarmActive
    if (!canPlayAudio()) {
      targetMusicIntensity = 0f
      wasChaseMusic = false
      return
    }
    val detail = canPlayDetail()
    targetMusicIntensity = when {
      isChase || alarmActive -> 1.0f
      closestThreatDist < 16f -> max(0.32f, 1.0f - (closestThreatDist - 3.5f) / 14f)
      else -> 0.14f
    }

    val chasingNow = isChase || alarmActive
    if (chasingNow && !wasChaseMusic) {
      enqueue(ClipId.HORROR_TENSION_HIT, gain = 0.56f, pitch = 0.96f + Random.nextFloat() * 0.08f, reverbSend = 0.45f)
    }
    wasChaseMusic = chasingNow

    // Oppressive dark exploration drone bed (plays even during calm exploration)
    val droneIntervalMs = if (chasingNow) 1700L else 2300L
    if (nowMs - lastHorrorDroneAt >= droneIntervalMs) {
      lastHorrorDroneAt = nowMs
      val droneGain = if (chasingNow) 0.24f else if (closestThreatDist < 16f) 0.30f else 0.22f
      val dronePitch = if (musicBeatIndex % 2 == 0) 1.0f else 0.944f
      enqueue(ClipId.HORROR_DRONE_LOW, gain = droneGain, pitch = dronePitch, reverbSend = 0.42f)
    }

    // Distant haunted industrial chime during eerie quiet exploration
    if (!chasingNow && detail && nowMs - lastHorrorChimeAt >= 5800L) {
      lastHorrorChimeAt = nowMs
      if (Random.nextFloat() < 0.72f) {
        enqueue(ClipId.HORROR_CHIME_EERIE, gain = 0.18f, pitch = 0.88f + Random.nextFloat() * 0.24f, reverbSend = 0.65f)
      }
    }

    val beatMs = when {
      chasingNow -> 255L
      closestThreatDist < 16f -> 490L
      else -> 1100L
    }
    if (nowMs - lastMusicBeatAt >= beatMs) {
      lastMusicBeatAt = nowMs
      musicBeatIndex = (musicBeatIndex + 1) % 8
      if (chasingNow) {
        val thumpVol = 0.38f + musicIntensity * 0.24f
        val thumpPitch = if (musicBeatIndex % 4 == 0) 0.92f else 1.08f
        enqueue(ClipId.HORROR_CHASE_THUMP, gain = thumpVol, pitch = thumpPitch, reverbSend = 0.22f)
        if (musicBeatIndex == 0 || musicBeatIndex == 4) {
          enqueue(ClipId.HORROR_BOW_DREAD, gain = 0.28f, pitch = if (musicBeatIndex == 0) 1.0f else 1.059f, reverbSend = 0.42f)
        } else if (musicBeatIndex == 3 || musicBeatIndex == 7) {
          enqueue(ClipId.HORROR_SCREECH, gain = 0.20f, pitch = 0.95f + Random.nextFloat() * 0.14f, reverbSend = 0.48f)
        }
      } else if (closestThreatDist < 16f) {
        if (musicBeatIndex % 2 == 0) {
          enqueue(ClipId.HORROR_CHASE_THUMP, gain = 0.20f + musicIntensity * 0.24f, pitch = 0.78f, reverbSend = 0.25f)
        }
        if (musicBeatIndex == 0 || (closestThreatDist < 10f && musicBeatIndex == 4)) {
          enqueue(ClipId.HORROR_BOW_DREAD, gain = 0.18f + musicIntensity * 0.16f, pitch = 0.94f, reverbSend = 0.48f)
        }
      }
    }

    if (nowMs - lastCreakAt > 10_500L && Random.nextFloat() < 0.04f) {
      lastCreakAt = nowMs
      playAmbientCreak()
    }

    if (sirenActive && nowMs >= nextSirenMs) {
      nextSirenMs = nowMs + 2400L
      enqueue(ClipId.SIREN_BLIP, gain = if (performanceMode) 0.12f else 0.22f, reverbSend = 0.4f)
    }
  }

  fun startEmergencySiren() {
    if (sirenActive || !canPlayAudio()) return
    sirenActive = true
    nextSirenMs = SystemClock.elapsedRealtime()
  }

  fun stopEmergencySiren() {
    sirenActive = false
  }

  fun playAmbientCreak() {
    if (!canPlayDetail()) return
    enqueue(ClipId.AMBIENT_CREAK, gain = 0.22f, pitch = 0.86f + Random.nextFloat() * 0.28f, reverbSend = 0.45f)
  }

  fun playWaterDrip() {
    if (!canPlayDetail()) return
    val nowMs = SystemClock.elapsedRealtime()
    if (nowMs - lastDripAt < 2600L) return
    lastDripAt = nowMs
    enqueue(ClipId.WATER_DRIP, gain = 0.24f, pitch = 0.85f + Random.nextFloat() * 0.35f, reverbSend = 0.42f)
  }

  fun playFluorescentBuzz() {
    if (!canPlayDetail()) return
    val nowMs = SystemClock.elapsedRealtime()
    if (nowMs - lastBuzzAt < 3400L) return
    lastBuzzAt = nowMs
    enqueue(ClipId.FLUORESCENT_BUZZ, gain = 0.18f, pitch = 0.96f + Random.nextFloat() * 0.08f, reverbSend = 0.15f)
  }

  fun playLowBatterySpark() {
    if (!canPlayAudio()) return
    val nowMs = SystemClock.elapsedRealtime()
    if (nowMs - lastSparkSfxAt < 850L) return
    lastSparkSfxAt = nowMs
    enqueue(ClipId.LOW_BATTERY_SPARK, gain = 0.32f, pitch = 0.9f + Random.nextFloat() * 0.25f, reverbSend = 0.1f)
  }

  fun playElectricSpark() {
    if (!canPlayDetail()) return
    enqueue(ClipId.ELECTRIC_SPARK, gain = 0.28f, pitch = 0.9f + Random.nextFloat() * 0.2f, reverbSend = 0.25f)
  }

  // --- Monster 3D SFX ---

  fun playMonsterFootstep(
    dist: Float,
    isChasing: Boolean,
    surface: String = "CONCRETE",
    worldX: Float? = monsterX,
    worldZ: Float? = monsterZ,
  ) {
    if (!canPlayAudio()) return
    val nowMs = SystemClock.elapsedRealtime()
    val interval = if (isChasing) 300L else 590L
    if (dist > 25f || nowMs - lastMonsterStepAt < interval) return
    lastMonsterStepAt = nowMs

    val clip = when (surface) {
      "PUDDLE" -> ClipId.MONSTER_STEP_PUDDLE
      "METAL" -> ClipId.MONSTER_STEP_METAL
      else -> ClipId.MONSTER_STEP_CONCRETE
    }
    val gain = if (isChasing) 0.82f else 0.48f
    enqueue(clip, gain = gain, pitch = (if (isChasing) 1.08f else 0.92f) + (Random.nextFloat() - 0.5f) * 0.1f, reverbSend = 0.34f, worldX = worldX, worldZ = worldZ, maxDist = 26f)
  }

  fun playStalkerSonar(dist: Float, alert: Boolean, worldX: Float? = stalkerX, worldZ: Float? = stalkerZ) {
    if (!canPlayAudio()) return
    val nowMs = SystemClock.elapsedRealtime()
    val interval = if (alert) 500L else 1550L
    if (dist > 24f || nowMs - lastStalkerPulseAt < interval) return
    lastStalkerPulseAt = nowMs

    enqueue(
      clipId = if (alert) ClipId.STALKER_SONAR_ALERT else ClipId.STALKER_SONAR_PATROL,
      gain = if (alert) 0.62f else 0.38f,
      pitch = 0.96f + Random.nextFloat() * 0.08f,
      reverbSend = 0.38f,
      worldX = worldX,
      worldZ = worldZ,
      maxDist = 25f,
    )
  }

  fun playStalkerStep(
    dist: Float,
    isChasing: Boolean,
    surface: String = "CONCRETE",
    worldX: Float? = stalkerX,
    worldZ: Float? = stalkerZ,
  ) {
    if (!canPlayDetail()) return
    val nowMs = SystemClock.elapsedRealtime()
    val interval = if (isChasing) 240L else 480L
    if (dist > 22f || nowMs - lastStalkerStepAt < interval) return
    lastStalkerStepAt = nowMs

    val clip = when (surface) {
      "METAL" -> ClipId.STALKER_CLAW_METAL
      "TILE" -> ClipId.STALKER_CLAW_TILE
      else -> ClipId.STALKER_CLAW_CONCRETE
    }
    enqueue(clip, gain = if (isChasing) 0.52f else 0.30f, pitch = 0.94f + Random.nextFloat() * 0.12f, reverbSend = 0.25f, worldX = worldX, worldZ = worldZ, maxDist = 23f)
  }

  fun playCrawlerStep(dist: Float, isChasing: Boolean, worldX: Float? = null, worldZ: Float? = null) {
    if (!canPlayDetail()) return
    val nowMs = SystemClock.elapsedRealtime()
    val interval = if (isChasing) 150L else 340L
    if (dist > 20f || nowMs - lastCrawlerStepAt < interval) return
    lastCrawlerStepAt = nowMs

    val distAtten = ((20f - dist) / 20f).coerceIn(0.08f, 1f)
    val gain = if (worldX != null && worldZ != null) (if (isChasing) 0.54f else 0.30f) else distAtten * (if (isChasing) 0.50f else 0.26f)
    enqueue(ClipId.CRAWLER_STEP, gain = gain, pitch = 0.92f + Random.nextFloat() * 0.16f, reverbSend = 0.2f, worldX = worldX, worldZ = worldZ, maxDist = 21f)
  }

  fun playCrawlerHiss(dist: Float, isChasing: Boolean, worldX: Float? = null, worldZ: Float? = null) {
    if (!canPlayAudio()) return
    val nowMs = SystemClock.elapsedRealtime()
    val interval = if (isChasing) 240L else 760L
    if (dist > 22f || nowMs - lastCrawlerAt < interval) return
    lastCrawlerAt = nowMs

    val distAtten = ((22f - dist) / 22f).coerceIn(0.1f, 1f)
    val gain = if (worldX != null && worldZ != null) (if (isChasing) 0.56f else 0.32f) else distAtten * (if (isChasing) 0.52f else 0.28f)
    enqueue(ClipId.CRAWLER_HISS, gain = gain, pitch = if (isChasing) 1.15f else 0.95f, reverbSend = 0.28f, worldX = worldX, worldZ = worldZ, maxDist = 22f)
  }

  fun playHeavyStep(dist: Float, isChasing: Boolean, worldX: Float? = null, worldZ: Float? = null): Boolean {
    if (!canPlayAudio()) return false
    val nowMs = SystemClock.elapsedRealtime()
    val interval = if (isChasing) 440L else 820L
    if (dist > 24f || nowMs - lastHeavyStepAt < interval) return false
    lastHeavyStepAt = nowMs

    val distAtten = ((24f - dist) / 24f).coerceIn(0.1f, 1f)
    val gain = if (worldX != null && worldZ != null) (if (isChasing) 0.88f else 0.58f) else distAtten * (if (isChasing) 0.85f else 0.55f)
    enqueue(ClipId.HEAVY_STEP, gain = gain, pitch = 0.94f + Random.nextFloat() * 0.1f, reverbSend = 0.35f, worldX = worldX, worldZ = worldZ, maxDist = 24f)
    return !performanceMode && dist < 12f
  }

  fun playMonsterRoar(monsterKey: String = "YANKI", worldX: Float? = null, worldZ: Float? = null) {
    val clip = when (monsterKey) {
      "GOLGE" -> ClipId.ROAR_GOLGE
      "SURUNGEN" -> ClipId.ROAR_SURUNGEN
      "NOBETCI" -> ClipId.ROAR_NOBETCI
      else -> ClipId.ROAR_YANKI
    }
    enqueue(clip, gain = 0.88f, pitch = 0.96f + Random.nextFloat() * 0.08f, reverbSend = 0.45f, worldX = worldX, worldZ = worldZ, maxDist = 32f)
  }

  fun playSkinwalkerMimic(worldX: Float? = monsterX, worldZ: Float? = monsterZ) {
    enqueue(ClipId.SKINWALKER_MIMIC, gain = 0.72f, pitch = 0.94f + Random.nextFloat() * 0.1f, reverbSend = 0.42f, worldX = worldX, worldZ = worldZ, maxDist = 28f, occluded = true)
  }

  fun playJumpscare() {
    enqueue(ClipId.JUMPSCARE, gain = 0.95f, reverbSend = 0.3f)
  }

  fun playBoneCrunch() {
    enqueue(ClipId.BONE_CRUNCH, gain = 0.90f, reverbSend = 0.25f)
  }

  // --- Player Locomotion, Items & Physiology ---

  fun playFootstep(sprinting: Boolean, crouching: Boolean, exhausted: Boolean = false, surface: String = "CONCRETE"): Boolean {
    val nowMs = SystemClock.elapsedRealtime()
    val interval = when {
      sprinting -> 275L
      crouching -> 650L
      exhausted -> 540L
      else -> 435L
    }
    if (nowMs - lastStepAt < interval) return false
    lastStepAt = nowMs
    if (!canPlayAudio()) return true

    val variant = Random.nextBoolean()
    val clip = when (surface) {
      "PUDDLE" -> if (variant) ClipId.STEP_PUDDLE_0 else ClipId.STEP_PUDDLE_1
      "METAL" -> if (variant) ClipId.STEP_METAL_0 else ClipId.STEP_METAL_1
      "TILE" -> if (variant) ClipId.STEP_TILE_0 else ClipId.STEP_TILE_1
      else -> if (variant) ClipId.STEP_CONCRETE_0 else ClipId.STEP_CONCRETE_1
    }
    val volMult = when {
      crouching -> 0.36f
      sprinting -> 1.15f
      else -> 0.78f
    }
    val pitchJitter = (0.92f + Random.nextFloat() * 0.16f) * (if (sprinting) 1.07f else if (crouching) 0.9f else 1f)
    enqueue(clip, gain = volMult, pitch = pitchJitter, reverbSend = 0.22f)
    return true
  }

  fun playObjectBounce(kind: String, intensity: Float = 1.0f, surface: String = "CONCRETE", worldX: Float? = null, worldZ: Float? = null) {
    if (!canPlayAudio()) return
    val amp = intensity.coerceIn(0.25f, 1.25f)
    val jit = 0.94f + Random.nextFloat() * 0.12f
    val surfPitch = when (surface) {
      "METAL" -> 1.18f
      "TILE" -> 1.08f
      else -> 1.0f
    }
    val clip = when {
      surface == "PUDDLE" -> ClipId.BOUNCE_PUDDLE
      kind == "FLARE" -> ClipId.BOUNCE_FLARE
      kind == "BATTERY" -> ClipId.BOUNCE_BATTERY
      kind == "PILL" -> ClipId.BOUNCE_PILL
      else -> ClipId.BOUNCE_TASER
    }
    enqueue(clip, gain = 0.65f * amp, pitch = jit * surfPitch, reverbSend = 0.28f, worldX = worldX, worldZ = worldZ, maxDist = 20f)
  }

  fun playHeartbeat(distance: Float, exhausted: Boolean = false) {
    if (!canPlayAudio()) return
    val nowMs = SystemClock.elapsedRealtime()
    val rate = if (exhausted) 430L else (distance * 70f).toLong().coerceIn(290L, 1020L)
    if (nowMs - lastHeartbeatAt < rate) return
    lastHeartbeatAt = nowMs

    val vol = if (exhausted) 0.58f else (0.72f - distance * 0.032f).coerceIn(0.18f, 0.72f)
    enqueue(ClipId.HEARTBEAT, gain = vol, reverbSend = 0.05f)
  }

  fun playExhaustedBreath(heavy: Boolean = false, intensity: Float = 1.0f) {
    if (!canPlayAudio()) return
    val nowMs = SystemClock.elapsedRealtime()
    val cooldown = if (heavy) 820L else 1220L
    if (nowMs - lastBreathAt < cooldown) return
    lastBreathAt = nowMs

    val mult = intensity.coerceIn(0.5f, 1.35f)
    enqueue(
      clipId = if (heavy) ClipId.BREATH_HEAVY else ClipId.BREATH_LIGHT,
      gain = (if (heavy) 0.66f else 0.44f) * mult,
      pitch = 0.95f + Random.nextFloat() * 0.1f,
      reverbSend = 0.12f,
    )
  }

  fun playRecoverySigh() {
    if (!canPlayDetail()) return
    enqueue(ClipId.RECOVERY_SIGH, gain = 0.45f, reverbSend = 0.1f)
  }

  fun playAdrenalineRinging() {
    if (!canPlayDetail()) return
    enqueue(ClipId.ADRENALINE_RING, gain = 0.36f, reverbSend = 0.15f)
  }

  // --- Interactions, Doors, Weapons & Cinematics ---

  fun playClick(pitchScale: Float = 1.0f) {
    enqueue(ClipId.CLICK, gain = 0.48f, pitch = pitchScale, reverbSend = 0.08f)
  }

  fun playPickup(isGood: Boolean = true) {
    enqueue(if (isGood) ClipId.PICKUP_GOOD else ClipId.PICKUP_BAD, gain = 0.55f, reverbSend = 0.18f)
  }

  fun playLockerDoor(entering: Boolean) {
    enqueue(if (entering) ClipId.LOCKER_IN else ClipId.LOCKER_OUT, gain = 0.65f, reverbSend = 0.25f)
  }

  fun playRadioLog() {
    enqueue(ClipId.RADIO_LOG, gain = 0.54f, reverbSend = 0.15f)
  }

  fun playPowerUp() {
    enqueue(ClipId.POWER_UP, gain = 0.65f, reverbSend = 0.3f)
  }

  fun playDamageHit() {
    enqueue(ClipId.DAMAGE_HIT, gain = 0.85f, reverbSend = 0.25f)
  }

  fun playDoorSound(opening: Boolean = true, denied: Boolean = false, worldX: Float? = null, worldZ: Float? = null) {
    val clip = when {
      denied -> ClipId.DOOR_DENIED
      opening -> ClipId.DOOR_OPEN
      else -> ClipId.DOOR_CLOSE
    }
    enqueue(clip, gain = 0.70f, reverbSend = 0.36f, worldX = worldX, worldZ = worldZ, maxDist = 20f)
  }

  fun playDoorReachClick() {
    enqueue(ClipId.DOOR_REACH, gain = 0.45f, reverbSend = 0.12f)
  }

  fun playKeycardScan(success: Boolean = true) {
    enqueue(if (success) ClipId.KEYCARD_OK else ClipId.KEYCARD_FAIL, gain = 0.55f, reverbSend = 0.15f)
  }

  fun playFlareIgnite() {
    enqueue(ClipId.FLARE_IGNITE, gain = 0.72f, reverbSend = 0.24f)
  }

  fun playTaserZap() {
    enqueue(ClipId.TASER_ZAP, gain = 0.78f, reverbSend = 0.26f)
  }

  fun playCinematicBoom() {
    enqueue(ClipId.CINEMATIC_BOOM, gain = 0.85f, reverbSend = 0.45f)
  }

  fun playFuseSnap() {
    enqueue(ClipId.FUSE_SNAP, gain = 0.74f, reverbSend = 0.3f)
  }

  fun playEscapeHelicopter() {
    enqueue(ClipId.ESCAPE_HELI, gain = 0.80f, reverbSend = 0.4f)
  }

  fun playArrivalSequenceSfx(stage: String = "APPROACH") {
    val clip = when (stage.uppercase()) {
      "BREACH" -> ClipId.ARRIVAL_BREACH
      "CRASH" -> ClipId.ARRIVAL_CRASH
      else -> ClipId.ARRIVAL_APPROACH
    }
    enqueue(clip, gain = 0.86f, reverbSend = 0.42f)
  }

  fun playCompanionShot(weaponType: String = "TACTICAL_CARBINE", worldX: Float? = null, worldZ: Float? = null) {
    val clip = when (weaponType) {
      "EMP_DISRUPTOR" -> ClipId.SHOT_EMP
      "BIO_FLARE", "FLARE" -> ClipId.SHOT_FLARE
      else -> ClipId.SHOT_CARBINE
    }
    enqueue(clip, gain = 0.76f, pitch = 0.94f + Random.nextFloat() * 0.12f, reverbSend = 0.38f, worldX = worldX, worldZ = worldZ, maxDist = 28f)
  }

  fun playCompanionSacrifice(worldX: Float? = null, worldZ: Float? = null) {
    enqueue(ClipId.SACRIFICE_BLAST, gain = 0.92f, reverbSend = 0.48f, worldX = worldX, worldZ = worldZ, maxDist = 34f)
  }

  fun playNpcVoice(speakerKey: String = "npc_selin", lineIdx: Int = 0, hasNativeTts: Boolean = false) {
    if (!canPlayAudio()) return
    val key = speakerKey.lowercase()
    val isRadio = key.contains("murat") || key.contains("demir") || key.contains("deniz") || key.contains("zeynep") || key.contains("komuta") || key.contains("command")
    if (isRadio) {
      enqueue(ClipId.NPC_SQUELCH, gain = 0.22f, reverbSend = 0.06f)
    }
    if (!hasNativeTts) {
      val voiceClip = when {
        key.contains("selin") || key.contains("zeynep") || key.contains("deniz") -> ClipId.NPC_VOICE_FEMALE
        key.contains("kerem") -> ClipId.NPC_VOICE_INJURED
        key.contains("murat") || key.contains("demir") || key.contains("komuta") || key.contains("command") -> ClipId.NPC_VOICE_SECURITY
        else -> ClipId.NPC_VOICE_DEFAULT
      }
      enqueue(voiceClip, gain = 0.42f, pitch = 0.96f + (lineIdx % 3) * 0.04f, reverbSend = 0.14f)
    }
  }

  fun playDialogueTick(pitchScale: Float = 1.0f) {
    if (!canPlayDetail()) return
    enqueue(ClipId.DIALOGUE_TICK, gain = 0.18f, pitch = pitchScale, reverbSend = 0.05f)
  }

  fun playChaosSound(tag: String, worldX: Float? = null, worldZ: Float? = null) {
    if (!canPlayAudio()) return
    val (clip, gain) = when (tag) {
      "tung" -> ClipId.CHAOS_TUNG_SAHUR to 0.78f
      "lululu" -> ClipId.CHAOS_LULULU to 0.68f
      "ocu" -> ClipId.CHAOS_BOOGEYMAN to 0.76f
      "lirili" -> ClipId.CHAOS_BRAINROT_CHIME to 0.65f
      "doktor" -> ClipId.CHAOS_DOKTOR_BEEP to 0.72f
      "scp096" -> ClipId.CHAOS_SCP096_SCREAM to 0.85f
      "diva" -> ClipId.CHAOS_DIVA_CHORD to 0.70f
      "kongre" -> ClipId.CHAOS_GAVEL_BANG to 0.76f
      else -> ClipId.CHAOS_QUIZ_BELL to 0.72f
    }
    enqueue(
      clipId = clip,
      gain = gain,
      pitch = 0.94f + Random.nextFloat() * 0.14f,
      reverbSend = 0.34f,
      worldX = worldX,
      worldZ = worldZ,
      maxDist = 28f,
    )
  }

  // --- Real-Time Audio Mixer Thread ---

  private fun runMixerLoop(track: AudioTrack) {
    runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO) }
    runCatching { clips.size }

    var consecutiveWriteErrors = 0
    val voices = Array(MAX_VOICES) { ActiveVoice() }
    val mixL = FloatArray(CHUNK_FRAMES)
    val mixR = FloatArray(CHUNK_FRAMES)
    val revIn = FloatArray(CHUNK_FRAMES)
    val outPcm = ShortArray(CHUNK_FRAMES * 2)

    // 4-tap bunker concrete FDN / Schroeder delay buffer (~110 ms max)
    val delayLen = (SAMPLE_RATE * 0.12f).toInt()
    val revBufL = FloatArray(delayLen)
    val revBufR = FloatArray(delayLen)
    var revWrite = 0
    val tap1 = (SAMPLE_RATE * 0.029f).toInt()
    val tap2 = (SAMPLE_RATE * 0.047f).toInt()
    val tap3 = (SAMPLE_RATE * 0.073f).toInt()
    val tap4 = (SAMPLE_RATE * 0.109f).toInt()
    var revLpL = 0f
    var revLpR = 0f

    // Continuous ambience oscillator phases
    var humPhase1 = 0f
    var humPhase2 = 0f
    var padPhase1 = 0f
    var padPhase2 = 0f
    var humLp = 0f
    var ventBp1 = 0f
    var ventBp2 = 0f
    var padBp1 = 0f
    var padBp2 = 0f
    var noiseSeed = 0x12345678L

    var smoothedAmbGain = 0f
    var smoothedPadGain = 0f

    while (running) {
      if (paused) {
        try { Thread.sleep(25L) } catch (_: InterruptedException) {}
        continue
      }

      // Drain queued play commands into free or oldest voice slots
      while (true) {
        val cmd = pendingQueue.poll() ?: break
        val buf = clips[cmd.clipId] ?: continue
        var slot = voices.firstOrNull { !it.active }
        if (slot == null) {
          // Steal furthest-progressed voice so newest sounds never drop
          slot = voices.maxByOrNull { it.pos } ?: voices[0]
        }
        slot.active = true
        slot.samples = buf
        slot.pos = 0f
        slot.step = cmd.pitch
        slot.gainL = cmd.gainL
        slot.gainR = cmd.gainR
        slot.reverbSend = cmd.reverbSend
        slot.occluded = cmd.occluded
        slot.lpState = 0f
      }

      val mode = audioMode
      val muted = mode == AudioQualityMode.MUTE || masterVolume <= 0.01f
      val detail = !performanceMode && mode == AudioQualityMode.FULL && !muted
      val effectiveMaster = if (muted) 0f else masterVolume * (if (performanceMode) 1.05f else 1.45f)

      musicIntensity += (targetMusicIntensity - musicIntensity) * 0.04f
      val targetAmb = if (muted) 0f else if (detail) 1f else 0.55f
      val targetPad = if (muted) 0f else if (detail) musicIntensity else musicIntensity * 0.65f
      smoothedAmbGain += (targetAmb - smoothedAmbGain) * 0.05f
      smoothedPadGain += (targetPad - smoothedPadGain) * 0.05f

      mixL.fill(0f)
      mixR.fill(0f)
      revIn.fill(0f)

      // 1. Mix active one-shot voices
      if (!muted) {
        for (v in voices) {
          if (!v.active) continue
          val s = v.samples ?: run {
            v.active = false
            continue
          }
          val len = s.size
          var p = v.pos
          val step = v.step
          val gL = v.gainL
          val gR = v.gainR
          val rSend = v.reverbSend
          var lp = v.lpState
          val occ = v.occluded

          for (i in 0 until CHUNK_FRAMES) {
            val idx = p.toInt()
            if (idx >= len - 1) {
              v.active = false
              break
            }
            val frac = p - idx
            var sample = s[idx] + (s[idx + 1] - s[idx]) * frac
            if (occ) {
              lp = lp * 0.82f + sample * 0.18f
              sample = lp
            }
            mixL[i] += sample * gL
            mixR[i] += sample * gR
            if (rSend > 0f && detail) {
              revIn[i] += sample * (gL + gR) * 0.5f * rSend
            }
            p += step
          }
          v.pos = p
          v.lpState = lp
        }
      }

      // 2. Continuous Bunker Ambience (sub-HVAC room tone + subtle air duct + warm bowed contrabass tension)
      if (!muted && smoothedAmbGain > 0.002f) {
        val inc1 = TWO_PI * 46f / SAMPLE_RATE
        val inc2 = TWO_PI * 69.2f / SAMPLE_RATE
        val pInc1 = TWO_PI * 73.42f / SAMPLE_RATE
        val pInc2 = TWO_PI * 77.78f / SAMPLE_RATE
        val humAlpha = (TWO_PI * 135f / SAMPLE_RATE).coerceIn(0.01f, 0.25f)
        val ventAlpha = (TWO_PI * 310f / SAMPLE_RATE).coerceIn(0.02f, 0.18f)
        val padAlpha = (TWO_PI * 380f / SAMPLE_RATE).coerceIn(0.02f, 0.22f)

        for (i in 0 until CHUNK_FRAMES) {
          noiseSeed = (noiseSeed * 1664525L + 1013904223L) and 0xFFFFFFFFL
          val white = ((noiseSeed ushr 16).toInt() / 32768f) - 1f

          // Smooth bandlimited machinery hum (no aliasing sawtooth buzz)
          val h1 = sin(humPhase1) * 0.65f + sin(humPhase1 * 2f) * 0.25f
          val h2 = sin(humPhase2) * 0.55f + sin(humPhase2 * 2f) * 0.18f
          humLp += ((h1 * 0.58f + h2 * 0.42f) - humLp) * humAlpha
          humPhase1 = (humPhase1 + inc1).let { if (it >= TWO_PI) it - TWO_PI else it }
          humPhase2 = (humPhase2 + inc2).let { if (it >= TWO_PI) it - TWO_PI else it }

          // Soft stereo ventilation air rush
          ventBp1 += ventAlpha * (white - ventBp1 - ventBp2 * 0.85f)
          ventBp2 += ventAlpha * ventBp1

          // Bowed contrabass tension cluster (fundamental + 2nd + 3rd harmonic filtered warm)
          val str1 = sin(padPhase1) * 0.62f + sin(padPhase1 * 2f) * 0.28f + sin(padPhase1 * 3f) * 0.12f
          val str2 = sin(padPhase2) * 0.62f + sin(padPhase2 * 2f) * 0.28f + sin(padPhase2 * 3f) * 0.12f
          padPhase1 = (padPhase1 + pInc1).let { if (it >= TWO_PI) it - TWO_PI else it }
          padPhase2 = (padPhase2 + pInc2).let { if (it >= TWO_PI) it - TWO_PI else it }
          padBp1 += padAlpha * (((str1 + str2) * 0.5f) - padBp1 - padBp2 * 0.78f)
          padBp2 += padAlpha * padBp1

          val ambL = humLp * 0.14f * smoothedAmbGain +
            (ventBp2 * 0.048f + ventBp1 * 0.016f) * smoothedAmbGain +
            padBp2 * (0.14f * smoothedPadGain)
          val ambR = humLp * 0.14f * smoothedAmbGain +
            (ventBp2 * 0.048f - ventBp1 * 0.016f) * smoothedAmbGain +
            padBp2 * (0.14f * smoothedPadGain)

          mixL[i] += ambL
          mixR[i] += ambR
        }
      }

      // 3. Stereo Damped Concrete Reverb + Soft-Knee Compressor -> PCM16
      val revDamp = (TWO_PI * 2400f / SAMPLE_RATE).coerceIn(0.12f, 0.65f)
      val revKeep = 1f - revDamp
      for (i in 0 until CHUNK_FRAMES) {
        var l = mixL[i]
        var r = mixR[i]

        if (detail) {
          val t1 = (revWrite - tap1 + delayLen) % delayLen
          val t2 = (revWrite - tap2 + delayLen) % delayLen
          val t3 = (revWrite - tap3 + delayLen) % delayLen
          val t4 = (revWrite - tap4 + delayLen) % delayLen

          val wetL = (revBufL[t1] + revBufR[t2] * 0.80f + revBufL[t3] * 0.62f + revBufR[t4] * 0.44f) * 0.34f
          val wetR = (revBufR[t1] + revBufL[t2] * 0.80f + revBufR[t3] * 0.62f + revBufL[t4] * 0.44f) * 0.34f

          revLpL = revLpL * revKeep + wetL * revDamp
          revLpR = revLpR * revKeep + wetR * revDamp

          revBufL[revWrite] = (revIn[i] + revLpR * 0.46f).coerceIn(-1.5f, 1.5f)
          revBufR[revWrite] = (revIn[i] + revLpL * 0.46f).coerceIn(-1.5f, 1.5f)
          revWrite = (revWrite + 1) % delayLen

          l += revLpL * 0.44f
          r += revLpR * 0.44f
        }

        // Apply master volume + smooth soft-knee saturation (prevents speaker clipping)
        l *= effectiveMaster
        r *= effectiveMaster
        val outL = softLimit(l)
        val outR = softLimit(r)
        outPcm[i * 2] = (outL * 32767f).toInt().coerceIn(-32767, 32767).toShort()
        outPcm[i * 2 + 1] = (outR * 32767f).toInt().coerceIn(-32767, 32767).toShort()
      }

      val written = runCatching { track.write(outPcm, 0, outPcm.size) }.getOrDefault(-1)
      if (written < 0) {
        consecutiveWriteErrors++
        if (consecutiveWriteErrors > 12) break
        runCatching { track.play() }
        try { Thread.sleep(10L) } catch (_: InterruptedException) {}
      } else {
        consecutiveWriteErrors = 0
      }
    }
  }

  private fun softLimit(x: Float): Float {
    val ax = abs(x)
    return if (ax <= 0.75f) x else {
      val excess = ax - 0.75f
      val comp = 0.75f + excess / (1f + excess * 4f)
      if (x >= 0f) comp else -comp
    }
  }

  // --- Offline Procedural Clip Synthesizer (runs once at audio startup in ~15 ms) ---

  private object ClipSynthesizer {
    private enum class OscType { SINE, TRIANGLE, SAWTOOTH, SQUARE }

    private class SynthCanvas(val sr: Int, durationSec: Float) {
      val buf = FloatArray((sr * durationSec).toInt().coerceAtLeast(64))

      fun addTone(
        startSec: Float,
        durSec: Float,
        type: OscType,
        freqStart: Float,
        freqEnd: Float,
        ampStart: Float,
        ampEnd: Float = 0.001f,
        attackSec: Float = 0.008f,
        expFreq: Boolean = true,
        bandpassFreq: Float = 0f,
        bandpassQ: Float = 1.5f,
      ) {
        val s0 = (startSec * sr).toInt().coerceIn(0, buf.size)
        val len = (durSec * sr).toInt().coerceAtLeast(1)
        val s1 = (s0 + len).coerceAtMost(buf.size)
        val att = (attackSec * sr).toInt().coerceAtLeast(1)
        val temp = FloatArray(s1 - s0)
        var phase = 0f
        for (i in temp.indices) {
          val u = i.toFloat() / len
          val freq = if (expFreq && freqStart > 1f && freqEnd > 1f) {
            freqStart * (freqEnd / freqStart).pow(u)
          } else {
            freqStart + (freqEnd - freqStart) * u
          }
          phase += freq / sr
          phase -= phase.toInt()
          val raw = when (type) {
            OscType.SINE -> sin(phase * TWO_PI)
            OscType.TRIANGLE -> 1f - 4f * abs(phase - 0.5f)
            OscType.SAWTOOTH -> 2f * phase - 1f
            OscType.SQUARE -> if (phase < 0.5f) 1f else -1f
          }
          val env = if (i < att) {
            val a = i.toFloat() / att
            a * ampStart
          } else {
            val du = (i - att).toFloat() / max(1, len - att)
            ampStart * (max(0.001f, ampEnd) / max(0.001f, ampStart)).pow(du)
          }
          temp[i] = raw * env
        }
        if (bandpassFreq > 0f) {
          applyBiquadBandpass(temp, sr, bandpassFreq, bandpassFreq, bandpassQ)
        }
        for (i in temp.indices) buf[s0 + i] += temp[i]
      }

      fun addNoise(
        startSec: Float,
        durSec: Float,
        ampStart: Float,
        ampPeak: Float = ampStart,
        ampEnd: Float = 0.001f,
        attackSec: Float = 0.01f,
        freqStart: Float = 1200f,
        freqEnd: Float = freqStart,
        q: Float = 1.6f,
        highpass: Boolean = false,
      ) {
        val s0 = (startSec * sr).toInt().coerceIn(0, buf.size)
        val len = (durSec * sr).toInt().coerceAtLeast(1)
        val s1 = (s0 + len).coerceAtMost(buf.size)
        val att = (attackSec * sr).toInt().coerceAtLeast(1)
        val temp = FloatArray(s1 - s0)
        val rng = Random(startSec.toBits() xor durSec.toBits() xor freqStart.toBits())
        for (i in temp.indices) {
          temp[i] = rng.nextFloat() * 2f - 1f
        }
        if (highpass) {
          applyBiquadHighpass(temp, sr, freqStart)
        } else {
          applyBiquadBandpass(temp, sr, freqStart, freqEnd, q)
        }
        for (i in temp.indices) {
          val env = if (i < att) {
            val a = i.toFloat() / att
            ampStart + (ampPeak - ampStart) * a
          } else {
            val du = (i - att).toFloat() / max(1, len - att)
            ampPeak * (max(0.001f, ampEnd) / max(0.001f, ampPeak)).pow(du)
          }
          buf[s0 + i] += temp[i] * env
        }
      }

      private fun applyBiquadBandpass(data: FloatArray, sr: Int, f0: Float, f1: Float, q: Float) {
        var x1 = 0f; var x2 = 0f; var y1 = 0f; var y2 = 0f
        val n = data.size.coerceAtLeast(1)
        for (i in data.indices) {
          val u = i.toFloat() / n
          val f = (f0 * (max(20f, f1) / max(20f, f0)).pow(u)).coerceIn(30f, sr * 0.45f)
          val w0 = TWO_PI * f / sr
          val alpha = sin(w0) / (2f * q.coerceAtLeast(0.4f))
          val b0 = alpha
          val b1 = 0f
          val b2 = -alpha
          val a0 = 1f + alpha
          val a1 = -2f * cos(w0)
          val a2 = 1f - alpha

          val x0 = data[i]
          val y0 = (b0 * x0 + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2) / a0
          x2 = x1; x1 = x0; y2 = y1; y1 = y0
          data[i] = y0 * 1.45f
        }
      }

      private fun applyBiquadHighpass(data: FloatArray, sr: Int, freq: Float) {
        val f = freq.coerceIn(40f, sr * 0.45f)
        val w0 = TWO_PI * f / sr
        val alpha = sin(w0) / 1.414f
        val cosW = cos(w0)
        val b0 = (1f + cosW) * 0.5f
        val b1 = -(1f + cosW)
        val b2 = (1f + cosW) * 0.5f
        val a0 = 1f + alpha
        val a1 = -2f * cosW
        val a2 = 1f - alpha

        var x1 = 0f; var x2 = 0f; var y1 = 0f; var y2 = 0f
        for (i in data.indices) {
          val x0 = data[i]
          val y0 = (b0 * x0 + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2) / a0
          x2 = x1; x1 = x0; y2 = y1; y1 = y0
          data[i] = y0
        }
      }

      fun addFormantRoar(
        durSec: Float,
        f0Start: Float,
        f0End: Float,
        formant1: Float,
        formant2: Float,
        gutturalHz: Float,
        amp: Float,
      ) {
        val len = (durSec * sr).toInt().coerceIn(32, buf.size)
        val temp = FloatArray(len)
        val rng = Random(f0Start.toBits() xor formant1.toBits())
        var gPh = 0.0
        var sPh = 0.0
        var bLp = 0f
        for (i in 0 until len) {
          val u = i.toFloat() / len
          val t = i.toFloat() / sr
          val gut = sin(t * gutturalHz * TWO_PI)
          val f = (f0Start + (f0End - f0Start) * u) * (1f + 0.13f * gut)
          gPh += f.toDouble() / sr
          sPh += (f * 0.5).toDouble() / sr
          val gp = (gPh - gPh.toLong()).toFloat() * TWO_PI
          val sp = (sPh - sPh.toLong()).toFloat() * TWO_PI
          val glot = sin(gp) * 0.50f + sin(gp * 2f) * 0.34f + sin(gp * 3f) * 0.22f + sin(gp * 4f) * 0.14f
          val sub = sin(sp) * 0.45f
          val white = rng.nextFloat() * 2f - 1f
          bLp += (white - bLp) * 0.32f
          temp[i] = glot * (0.72f + 0.28f * abs(gut)) + sub * 0.5f + bLp * 0.48f
        }
        val r1 = temp.copyOf()
        val r2 = temp.copyOf()
        applyBiquadBandpass(r1, sr, formant1, formant1 * 0.88f, 3.0f)
        applyBiquadBandpass(r2, sr, formant2, formant2 * 0.85f, 3.6f)
        val att = (0.045f * sr).toInt().coerceAtLeast(1)
        for (i in 0 until len) {
          val u = i.toFloat() / len
          val env = if (i < att) i.toFloat() / att else (1f - u).pow(0.8f)
          val mixed = r1[i] * 1.15f + r2[i] * 0.85f + temp[i] * 0.18f
          buf[i] += kotlin.math.tanh((mixed * 1.45f).toDouble()).toFloat() * env * amp
        }
      }

      fun addBowedString(
        startSec: Float,
        durSec: Float,
        freqStart: Float,
        freqEnd: Float,
        lpfHz: Float,
        amp: Float,
        attackSec: Float = 0.28f,
      ) {
        val s0 = (startSec * sr).toInt().coerceIn(0, buf.size)
        val len = (durSec * sr).toInt().coerceAtLeast(1)
        val s1 = (s0 + len).coerceAtMost(buf.size)
        val att = (attackSec * sr).toInt().coerceAtLeast(1)
        val rng = Random(freqStart.toBits() xor lpfHz.toBits())
        var p1 = 0.0; var p2 = 0.31; var p3 = 0.67
        var lp1 = 0f; var lp2 = 0f
        val alpha = (TWO_PI * lpfHz / sr).coerceIn(0.015f, 0.42f)
        for (i in 0 until (s1 - s0)) {
          val u = i.toFloat() / len
          val t = i.toFloat() / sr
          val f = freqStart + (freqEnd - freqStart) * u
          val vib = sin(t * 4.5f * TWO_PI) * 0.0042f * f
          p1 += (f * 0.9955f + vib) / sr; p1 -= p1.toLong()
          p2 += (f + vib) / sr; p2 -= p2.toLong()
          p3 += (f * 1.0052f - vib * 0.7f) / sr; p3 -= p3.toLong()
          val a1 = p1.toFloat() * TWO_PI
          val a2 = p2.toFloat() * TWO_PI
          val a3 = p3.toFloat() * TWO_PI
          val raw = ((sin(a1) * 0.62f + sin(a1 * 2f) * 0.28f + sin(a1 * 3f) * 0.14f) +
            (sin(a2) * 0.62f + sin(a2 * 2f) * 0.28f + sin(a2 * 3f) * 0.14f) +
            (sin(a3) * 0.62f + sin(a3 * 2f) * 0.28f + sin(a3 * 3f) * 0.14f)) * 0.34f +
            (rng.nextFloat() * 2f - 1f) * 0.035f
          lp1 += (raw - lp1) * alpha
          lp2 += (lp1 - lp2) * alpha
          val env = if (i < att) (i.toFloat() / att) else (1f - u).coerceIn(0f, 1f)
          buf[s0 + i] += lp2 * env * amp
        }
      }

      fun addDualPhaseStep(
        heelBodyTopHz: Float,
        heelBodyBotHz: Float,
        gritHz: Float,
        toeHz: Float,
        metalRingHz: Float,
        gain: Float,
      ) {
        // Phase 1: Heel strike low chest thump + floor grit impulse
        addTone(0f, 0.11f, OscType.SINE, heelBodyTopHz, heelBodyBotHz, gain * 0.72f, 0.002f, 0.003f)
        addNoise(0f, 0.048f, 0.05f, gain * 0.42f, 0.002f, 0.002f, gritHz, gritHz * 0.48f, 1.35f)
        if (metalRingHz > 0f) {
          addTone(0.004f, 0.20f, OscType.SINE, metalRingHz, metalRingHz * 0.92f, gain * 0.24f, 0.002f, 0.002f)
          addTone(0.004f, 0.15f, OscType.SINE, metalRingHz * 1.56f, metalRingHz * 1.48f, gain * 0.15f, 0.002f, 0.002f)
        }
        // Phase 2: Toe roll shift (+48ms)
        addTone(0.048f, 0.072f, OscType.SINE, heelBodyTopHz * 1.15f, heelBodyBotHz * 1.25f, gain * 0.36f, 0.002f, 0.003f)
        addNoise(0.048f, 0.055f, 0.04f, gain * 0.32f, 0.002f, 0.003f, toeHz, toeHz * 0.55f, 1.45f)
      }
    }

    fun buildAll(sr: Int): Map<ClipId, FloatArray> {
      val map = HashMap<ClipId, FloatArray>(96)

      // Realistic Dual-Phase Human Footsteps (Concrete, Metal Grate, Tile, Wet Puddle)
      map[ClipId.STEP_CONCRETE_0] = SynthCanvas(sr, 0.16f).apply {
        addDualPhaseStep(98f, 30f, gritHz = 1120f, toeHz = 1480f, metalRingHz = 0f, gain = 0.62f)
      }.buf
      map[ClipId.STEP_CONCRETE_1] = SynthCanvas(sr, 0.16f).apply {
        addDualPhaseStep(91f, 28f, gritHz = 1240f, toeHz = 1560f, metalRingHz = 0f, gain = 0.60f)
      }.buf

      map[ClipId.STEP_METAL_0] = SynthCanvas(sr, 0.26f).apply {
        addDualPhaseStep(122f, 36f, gritHz = 2150f, toeHz = 2500f, metalRingHz = 328f, gain = 0.56f)
      }.buf
      map[ClipId.STEP_METAL_1] = SynthCanvas(sr, 0.26f).apply {
        addDualPhaseStep(128f, 38f, gritHz = 2320f, toeHz = 2640f, metalRingHz = 352f, gain = 0.56f)
      }.buf

      map[ClipId.STEP_TILE_0] = SynthCanvas(sr, 0.14f).apply {
        addDualPhaseStep(144f, 40f, gritHz = 1650f, toeHz = 1920f, metalRingHz = 0f, gain = 0.52f)
      }.buf
      map[ClipId.STEP_TILE_1] = SynthCanvas(sr, 0.14f).apply {
        addDualPhaseStep(152f, 42f, gritHz = 1760f, toeHz = 2040f, metalRingHz = 0f, gain = 0.52f)
      }.buf

      map[ClipId.STEP_PUDDLE_0] = SynthCanvas(sr, 0.28f).apply {
        addDualPhaseStep(118f, 36f, gritHz = 1080f, toeHz = 620f, metalRingHz = 0f, gain = 0.50f)
        addNoise(0.015f, 0.22f, 0.04f, 0.44f, 0.002f, 0.018f, 1650f, 420f, 1.5f)
        addTone(0.075f, 0.036f, OscType.SINE, 1620f, 2240f, 0.08f, 0.002f, 0.003f)
        addTone(0.145f, 0.034f, OscType.SINE, 1980f, 2650f, 0.07f, 0.002f, 0.003f)
      }.buf
      map[ClipId.STEP_PUDDLE_1] = SynthCanvas(sr, 0.28f).apply {
        addDualPhaseStep(126f, 38f, gritHz = 1190f, toeHz = 660f, metalRingHz = 0f, gain = 0.50f)
        addNoise(0.012f, 0.22f, 0.04f, 0.44f, 0.002f, 0.018f, 1780f, 460f, 1.5f)
        addTone(0.068f, 0.036f, OscType.SINE, 1740f, 2380f, 0.08f, 0.002f, 0.003f)
        addTone(0.132f, 0.034f, OscType.SINE, 2100f, 2820f, 0.07f, 0.002f, 0.003f)
      }.buf

      // Heavy Monster & Armor Footsteps
      map[ClipId.MONSTER_STEP_CONCRETE] = SynthCanvas(sr, 0.28f).apply {
        addDualPhaseStep(82f, 22f, gritHz = 960f, toeHz = 1280f, metalRingHz = 0f, gain = 0.82f)
        addTone(0f, 0.22f, OscType.SINE, 66f, 21f, 0.62f, 0.002f, 0.005f)
      }.buf
      map[ClipId.MONSTER_STEP_METAL] = SynthCanvas(sr, 0.28f).apply {
        addDualPhaseStep(92f, 24f, gritHz = 1850f, toeHz = 2200f, metalRingHz = 250f, gain = 0.78f)
        addTone(0f, 0.22f, OscType.SINE, 72f, 23f, 0.56f, 0.002f, 0.005f)
      }.buf
      map[ClipId.MONSTER_STEP_PUDDLE] = SynthCanvas(sr, 0.28f).apply {
        addDualPhaseStep(86f, 23f, gritHz = 980f, toeHz = 460f, metalRingHz = 0f, gain = 0.74f)
        addNoise(0.015f, 0.22f, 0.06f, 0.50f, 0.002f, 0.014f, 1280f, 360f, 1.6f)
      }.buf

      // Stalker acoustic bio-echolocation & sharp talons
      map[ClipId.STALKER_SONAR_PATROL] = SynthCanvas(sr, 0.34f).apply {
        addNoise(0f, 0.022f, 0.1f, 0.42f, 0.002f, 0.001f, 2200f, 1200f, 2.2f)
        addTone(0f, 0.30f, OscType.SINE, 890f, 820f, 0.38f, 0.002f, 0.004f)
        addTone(0f, 0.22f, OscType.SINE, 1340f, 1260f, 0.18f, 0.002f, 0.004f)
      }.buf
      map[ClipId.STALKER_SONAR_ALERT] = SynthCanvas(sr, 0.34f).apply {
        addNoise(0f, 0.025f, 0.1f, 0.48f, 0.002f, 0.001f, 3100f, 1650f, 2.0f)
        addTone(0f, 0.30f, OscType.SINE, 1280f, 1140f, 0.42f, 0.002f, 0.004f)
        addTone(0f, 0.24f, OscType.SINE, 1920f, 1740f, 0.24f, 0.002f, 0.004f)
      }.buf
      map[ClipId.STALKER_CLAW_CONCRETE] = SynthCanvas(sr, 0.14f).apply {
        addNoise(0f, 0.028f, 0.06f, 0.36f, 0.002f, 0.002f, 1900f, 920f, 2.4f)
        addNoise(0.055f, 0.028f, 0.06f, 0.32f, 0.002f, 0.002f, 2150f, 1080f, 2.4f)
        addTone(0f, 0.04f, OscType.SINE, 480f, 160f, 0.22f, 0.002f, 0.002f)
      }.buf
      map[ClipId.STALKER_CLAW_METAL] = SynthCanvas(sr, 0.15f).apply {
        addNoise(0f, 0.028f, 0.06f, 0.38f, 0.002f, 0.002f, 2800f, 1600f, 3.0f)
        addTone(0f, 0.12f, OscType.SINE, 940f, 890f, 0.20f, 0.002f, 0.002f)
        addNoise(0.055f, 0.028f, 0.06f, 0.34f, 0.002f, 0.002f, 3100f, 1750f, 3.0f)
      }.buf
      map[ClipId.STALKER_CLAW_TILE] = SynthCanvas(sr, 0.14f).apply {
        addNoise(0f, 0.026f, 0.06f, 0.36f, 0.002f, 0.002f, 2400f, 1280f, 2.6f)
        addNoise(0.052f, 0.026f, 0.06f, 0.32f, 0.002f, 0.002f, 2600f, 1420f, 2.6f)
      }.buf

      // TAVAN-11 / SURUNGEN-07 Chitinous Claw Skitter & Wet Hiss
      map[ClipId.CRAWLER_STEP] = SynthCanvas(sr, 0.15f).apply {
        addNoise(0f, 0.026f, 0.05f, 0.38f, 0.002f, 0.002f, 2450f, 1380f, 2.8f)
        addTone(0f, 0.02f, OscType.SINE, 420f, 180f, 0.20f, 0.002f, 0.001f)
        addNoise(0.042f, 0.026f, 0.05f, 0.34f, 0.002f, 0.002f, 2780f, 1550f, 2.8f)
        addNoise(0.086f, 0.026f, 0.05f, 0.28f, 0.002f, 0.002f, 3100f, 1720f, 2.8f)
      }.buf
      map[ClipId.CRAWLER_HISS] = SynthCanvas(sr, 0.16f).apply {
        addNoise(0f, 0.14f, 0.05f, 0.44f, 0.002f, 0.006f, 3200f, 1950f, 2.0f)
        addNoise(0.01f, 0.06f, 0.04f, 0.24f, 0.002f, 0.004f, 4800f, 3400f, 1.8f)
      }.buf

      // NOBETCI-09 Armored Hydraulic Step
      map[ClipId.HEAVY_STEP] = SynthCanvas(sr, 0.36f).apply {
        addDualPhaseStep(70f, 21f, gritHz = 1180f, toeHz = 1520f, metalRingHz = 210f, gain = 0.88f)
        addNoise(0f, 0.09f, 0.03f, 0.22f, 0.002f, 0.006f, 1450f, 680f, 2.5f)
      }.buf

      // Organic Glottal-Tract Monster Roars (zero buzzy raw sawtooth)
      map[ClipId.ROAR_YANKI] = SynthCanvas(sr, 0.74f).apply {
        addFormantRoar(0.70f, f0Start = 112f, f0End = 56f, formant1 = 380f, formant2 = 960f, gutturalHz = 29f, amp = 0.72f)
        addTone(0f, 0.42f, OscType.SINE, 72f, 36f, 0.34f, 0.002f, 0.02f)
      }.buf
      map[ClipId.ROAR_GOLGE] = SynthCanvas(sr, 0.64f).apply {
        addFormantRoar(0.60f, f0Start = 390f, f0End = 195f, formant1 = 1150f, formant2 = 2250f, gutturalHz = 46f, amp = 0.62f)
      }.buf
      map[ClipId.ROAR_SURUNGEN] = SynthCanvas(sr, 0.56f).apply {
        addFormantRoar(0.52f, f0Start = 440f, f0End = 175f, formant1 = 1280f, formant2 = 2500f, gutturalHz = 56f, amp = 0.60f)
        addNoise(0f, 0.36f, 0.04f, 0.30f, 0.002f, 0.015f, 3200f, 1800f, 1.8f)
      }.buf
      map[ClipId.ROAR_NOBETCI] = SynthCanvas(sr, 0.82f).apply {
        addFormantRoar(0.76f, f0Start = 84f, f0End = 42f, formant1 = 310f, formant2 = 760f, gutturalHz = 22f, amp = 0.76f)
        addTone(0f, 0.48f, OscType.SINE, 58f, 28f, 0.40f, 0.002f, 0.02f)
      }.buf

      // Skinwalker Uncanny Mimicry
      map[ClipId.SKINWALKER_MIMIC] = SynthCanvas(sr, 1.05f).apply {
        addFormantRoar(0.28f, 260f, 220f, 650f, 1450f, 16f, 0.48f)
        addNoise(0.32f, 0.18f, 0.03f, 0.22f, 0.002f, 0.02f, 1400f, 900f, 2.2f)
        addTone(0.52f, 0.34f, OscType.SINE, 290f, 210f, 0.36f, 0.002f, 0.03f, bandpassFreq = 1100f, bandpassQ = 2.0f)
      }.buf

      // Physical Object Bounces
      map[ClipId.BOUNCE_PUDDLE] = SynthCanvas(sr, 0.20f).apply {
        addNoise(0f, 0.16f, 0.04f, 0.42f, 0.002f, 0.008f, 1380f, 440f, 1.9f)
        addTone(0.05f, 0.03f, OscType.SINE, 1680f, 2240f, 0.09f, 0.002f, 0.002f)
      }.buf
      map[ClipId.BOUNCE_FLARE] = SynthCanvas(sr, 0.16f).apply {
        addTone(0f, 0.11f, OscType.SINE, 480f, 440f, 0.26f, 0.002f, 0.003f)
        addTone(0f, 0.09f, OscType.SINE, 890f, 820f, 0.18f, 0.002f, 0.003f)
        addNoise(0f, 0.04f, 0.05f, 0.32f, 0.002f, 0.002f, 2200f, 1400f, 2.0f)
      }.buf
      map[ClipId.BOUNCE_BATTERY] = SynthCanvas(sr, 0.16f).apply {
        addTone(0f, 0.08f, OscType.SINE, 1320f, 1260f, 0.28f, 0.002f, 0.002f)
        addTone(0.045f, 0.08f, OscType.SINE, 980f, 920f, 0.24f, 0.002f, 0.002f)
        addNoise(0f, 0.03f, 0.04f, 0.28f, 0.002f, 0.002f, 2600f, 1800f, 2.4f)
      }.buf
      map[ClipId.BOUNCE_PILL] = SynthCanvas(sr, 0.18f).apply {
        addTone(0f, 0.06f, OscType.SINE, 680f, 340f, 0.24f, 0.002f, 0.003f)
        addNoise(0.02f, 0.024f, 0.03f, 0.22f, 0.002f, 0.002f, 2600f, 2200f, 3.8f)
        addNoise(0.06f, 0.024f, 0.03f, 0.20f, 0.002f, 0.002f, 2900f, 2500f, 3.8f)
        addNoise(0.10f, 0.024f, 0.03f, 0.16f, 0.002f, 0.002f, 3200f, 2800f, 3.8f)
      }.buf
      map[ClipId.BOUNCE_TASER] = SynthCanvas(sr, 0.13f).apply {
        addNoise(0f, 0.035f, 0.06f, 0.34f, 0.002f, 0.002f, 2800f, 1400f, 2.2f)
        addTone(0.01f, 0.07f, OscType.SINE, 640f, 210f, 0.26f, 0.002f, 0.003f)
      }.buf

      // Natural Physiological Heartbeat & Breathing
      map[ClipId.HEARTBEAT] = SynthCanvas(sr, 0.34f).apply {
        addTone(0f, 0.14f, OscType.SINE, 62f, 26f, 0.78f, 0.002f, 0.008f)
        addNoise(0f, 0.05f, 0.04f, 0.24f, 0.002f, 0.005f, 110f, 80f, 1.2f)
        addTone(0.14f, 0.14f, OscType.SINE, 52f, 24f, 0.62f, 0.002f, 0.008f)
      }.buf
      map[ClipId.BREATH_LIGHT] = SynthCanvas(sr, 0.68f).apply {
        addNoise(0f, 0.24f, 0.004f, 0.20f, 0.002f, 0.065f, 860f, 620f, 1.8f)
        addNoise(0.28f, 0.36f, 0.004f, 0.26f, 0.002f, 0.07f, 540f, 380f, 1.4f)
      }.buf
      map[ClipId.BREATH_HEAVY] = SynthCanvas(sr, 0.80f).apply {
        addNoise(0f, 0.24f, 0.005f, 0.34f, 0.002f, 0.055f, 940f, 650f, 1.8f)
        addNoise(0.26f, 0.36f, 0.005f, 0.44f, 0.002f, 0.06f, 580f, 400f, 1.5f)
        addNoise(0.56f, 0.20f, 0.005f, 0.24f, 0.002f, 0.04f, 760f, 520f, 2.0f)
      }.buf
      map[ClipId.RECOVERY_SIGH] = SynthCanvas(sr, 0.58f).apply {
        addNoise(0f, 0.54f, 0.005f, 0.34f, 0.002f, 0.09f, 620f, 300f, 1.3f)
      }.buf
      map[ClipId.ADRENALINE_RING] = SynthCanvas(sr, 1.65f).apply {
        addTone(0f, 1.60f, OscType.SINE, 2650f, 2480f, 0.16f, 0.001f, 0.08f, expFreq = false)
      }.buf

      // Ambient Foley Details
      map[ClipId.WATER_DRIP] = SynthCanvas(sr, 0.14f).apply {
        addNoise(0f, 0.015f, 0.04f, 0.18f, 0.002f, 0.001f, 2800f, 2200f, 1.6f)
        addTone(0f, 0.068f, OscType.SINE, 1180f, 1980f, 0.26f, 0.002f, 0.003f)
      }.buf
      map[ClipId.FLUORESCENT_BUZZ] = SynthCanvas(sr, 0.26f).apply {
        addTone(0f, 0.25f, OscType.SINE, 100f, 100f, 0.12f, 0.002f, 0.025f, expFreq = false)
        addTone(0f, 0.25f, OscType.SINE, 200f, 200f, 0.08f, 0.002f, 0.025f, expFreq = false)
        addNoise(0f, 0.24f, 0.02f, 0.09f, 0.002f, 0.02f, 1800f, 1600f, 2.2f)
      }.buf
      map[ClipId.AMBIENT_CREAK] = SynthCanvas(sr, 1.05f).apply {
        addBowedString(0f, 0.98f, 142f, 94f, lpfHz = 420f, amp = 0.26f, attackSec = 0.24f)
        addNoise(0.1f, 0.70f, 0.02f, 0.12f, 0.002f, 0.18f, 520f, 340f, 3.2f)
      }.buf
      map[ClipId.LOW_BATTERY_SPARK] = SynthCanvas(sr, 0.08f).apply {
        addNoise(0f, 0.06f, 0.06f, 0.36f, 0.002f, 0.002f, 3200f, 1800f, 1.5f)
      }.buf
      map[ClipId.ELECTRIC_SPARK] = SynthCanvas(sr, 0.13f).apply {
        addNoise(0f, 0.10f, 0.06f, 0.40f, 0.002f, 0.003f, 3600f, 2100f, 1.8f)
        addTone(0f, 0.05f, OscType.SINE, 180f, 90f, 0.20f, 0.002f, 0.002f)
      }.buf

      // Tactile Hardware UI, Lockers, Pneumatic Doors & Electronics
      map[ClipId.CLICK] = SynthCanvas(sr, 0.045f).apply {
        addNoise(0f, 0.022f, 0.08f, 0.34f, 0.002f, 0.001f, 2800f, 1400f, 2.2f)
        addTone(0f, 0.028f, OscType.SINE, 520f, 190f, 0.26f, 0.002f, 0.002f)
      }.buf
      map[ClipId.PICKUP_GOOD] = SynthCanvas(sr, 0.18f).apply {
        addNoise(0f, 0.045f, 0.06f, 0.30f, 0.002f, 0.002f, 1900f, 1100f, 1.8f)
        addTone(0f, 0.065f, OscType.SINE, 260f, 110f, 0.32f, 0.002f, 0.003f)
        addTone(0.055f, 0.10f, OscType.SINE, 680f, 1020f, 0.22f, 0.002f, 0.004f)
      }.buf
      map[ClipId.PICKUP_BAD] = SynthCanvas(sr, 0.20f).apply {
        addTone(0f, 0.16f, OscType.SINE, 195f, 118f, 0.36f, 0.002f, 0.005f)
        addNoise(0f, 0.08f, 0.04f, 0.20f, 0.002f, 0.004f, 920f, 520f, 2.0f)
      }.buf
      map[ClipId.LOCKER_IN] = SynthCanvas(sr, 0.24f).apply {
        addNoise(0f, 0.07f, 0.06f, 0.34f, 0.002f, 0.003f, 1200f, 520f, 1.8f)
        addTone(0f, 0.19f, OscType.SINE, 175f, 58f, 0.56f, 0.002f, 0.005f)
        addTone(0.08f, 0.12f, OscType.SINE, 320f, 285f, 0.22f, 0.002f, 0.003f)
      }.buf
      map[ClipId.LOCKER_OUT] = SynthCanvas(sr, 0.24f).apply {
        addNoise(0f, 0.07f, 0.06f, 0.34f, 0.002f, 0.003f, 1450f, 680f, 1.8f)
        addTone(0f, 0.19f, OscType.SINE, 215f, 82f, 0.54f, 0.002f, 0.005f)
        addTone(0.03f, 0.13f, OscType.SINE, 390f, 345f, 0.22f, 0.002f, 0.003f)
      }.buf
      map[ClipId.RADIO_LOG] = SynthCanvas(sr, 0.18f).apply {
        addNoise(0f, 0.045f, 0.05f, 0.28f, 0.002f, 0.002f, 2200f, 1650f, 1.8f)
        addTone(0.01f, 0.055f, OscType.SINE, 940f, 940f, 0.22f, 0.002f, 0.003f)
        addTone(0.08f, 0.065f, OscType.SINE, 1280f, 1280f, 0.20f, 0.002f, 0.003f)
      }.buf
      map[ClipId.POWER_UP] = SynthCanvas(sr, 0.80f).apply {
        addBowedString(0f, 0.74f, 68f, 195f, lpfHz = 620f, amp = 0.42f, attackSec = 0.12f)
        addNoise(0f, 0.45f, 0.04f, 0.28f, 0.002f, 0.08f, 480f, 1400f, 1.4f)
      }.buf
      map[ClipId.SIREN_BLIP] = SynthCanvas(sr, 0.82f).apply {
        addBowedString(0f, 0.78f, 480f, 340f, lpfHz = 1150f, amp = 0.26f, attackSec = 0.04f)
      }.buf
      map[ClipId.DAMAGE_HIT] = SynthCanvas(sr, 0.36f).apply {
        addTone(0f, 0.26f, OscType.SINE, 118f, 26f, 0.78f, 0.002f, 0.004f)
        addNoise(0f, 0.14f, 0.08f, 0.62f, 0.002f, 0.004f, 1600f, 480f, 1.2f)
        addTone(0.02f, 0.16f, OscType.SINE, 260f, 88f, 0.34f, 0.002f, 0.004f)
      }.buf

      // Heavy Pneumatic Bi-Parting Blast Doors
      map[ClipId.DOOR_OPEN] = SynthCanvas(sr, 0.44f).apply {
        addTone(0f, 0.08f, OscType.SINE, 180f, 75f, 0.46f, 0.002f, 0.003f)
        addNoise(0.01f, 0.26f, 0.04f, 0.36f, 0.002f, 0.012f, 2400f, 920f, 1.3f)
        addTone(0.06f, 0.32f, OscType.SINE, 72f, 108f, 0.34f, 0.002f, 0.04f)
      }.buf
      map[ClipId.DOOR_CLOSE] = SynthCanvas(sr, 0.42f).apply {
        addNoise(0f, 0.22f, 0.04f, 0.34f, 0.002f, 0.010f, 1400f, 520f, 1.4f)
        addTone(0.24f, 0.16f, OscType.SINE, 130f, 28f, 0.68f, 0.002f, 0.004f)
        addNoise(0.24f, 0.06f, 0.06f, 0.40f, 0.002f, 0.002f, 1800f, 800f, 1.8f)
      }.buf
      map[ClipId.DOOR_DENIED] = SynthCanvas(sr, 0.22f).apply {
        addNoise(0f, 0.04f, 0.05f, 0.26f, 0.002f, 0.002f, 1800f, 900f, 2.0f)
        addTone(0f, 0.08f, OscType.SINE, 175f, 165f, 0.32f, 0.002f, 0.004f)
        addTone(0.09f, 0.09f, OscType.SINE, 130f, 120f, 0.32f, 0.002f, 0.004f)
      }.buf
      map[ClipId.DOOR_REACH] = SynthCanvas(sr, 0.12f).apply {
        addNoise(0f, 0.04f, 0.05f, 0.28f, 0.002f, 0.002f, 1600f, 880f, 2.0f)
        addTone(0f, 0.06f, OscType.SINE, 340f, 180f, 0.28f, 0.002f, 0.003f)
      }.buf
      map[ClipId.KEYCARD_OK] = SynthCanvas(sr, 0.26f).apply {
        addNoise(0f, 0.025f, 0.04f, 0.20f, 0.002f, 0.002f, 2600f, 1800f, 2.0f)
        addTone(0.02f, 0.07f, OscType.SINE, 784f, 784f, 0.28f, 0.002f, 0.004f)
        addTone(0.09f, 0.09f, OscType.SINE, 1174.66f, 1174.66f, 0.28f, 0.002f, 0.004f)
      }.buf
      map[ClipId.KEYCARD_FAIL] = SynthCanvas(sr, 0.20f).apply {
        addTone(0f, 0.075f, OscType.SINE, 185f, 178f, 0.30f, 0.002f, 0.004f)
        addTone(0.085f, 0.085f, OscType.SINE, 145f, 138f, 0.30f, 0.002f, 0.004f)
      }.buf
      map[ClipId.FLARE_IGNITE] = SynthCanvas(sr, 0.62f).apply {
        addNoise(0f, 0.04f, 0.08f, 0.45f, 0.002f, 0.002f, 3400f, 1600f, 1.5f)
        addNoise(0.02f, 0.56f, 0.03f, 0.54f, 0.002f, 0.045f, 2600f, 1150f, 1.1f)
        addTone(0f, 0.14f, OscType.SINE, 260f, 72f, 0.42f, 0.002f, 0.004f)
      }.buf
      map[ClipId.TASER_ZAP] = SynthCanvas(sr, 0.34f).apply {
        var tt = 0f
        while (tt < 0.28f) {
          addNoise(tt, 0.024f, 0.08f, 0.48f, 0.002f, 0.001f, 3800f, 1900f, 1.6f)
          addTone(tt, 0.022f, OscType.SINE, 135f, 85f, 0.28f, 0.002f, 0.001f)
          tt += 0.026f
        }
      }.buf
      map[ClipId.BONE_CRUNCH] = SynthCanvas(sr, 0.30f).apply {
        addTone(0f, 0.24f, OscType.SINE, 132f, 26f, 0.72f, 0.002f, 0.005f)
        addNoise(0f, 0.11f, 0.09f, 0.66f, 0.002f, 0.004f, 2100f, 1250f, 1.7f)
        addNoise(0.085f, 0.11f, 0.09f, 0.60f, 0.002f, 0.004f, 1520f, 920f, 1.8f)
      }.buf
      map[ClipId.CINEMATIC_BOOM] = SynthCanvas(sr, 1.25f).apply {
        addTone(0f, 1.15f, OscType.SINE, 106f, 22f, 0.84f, 0.002f, 0.012f)
        addNoise(0f, 0.28f, 0.08f, 0.50f, 0.002f, 0.006f, 520f, 140f, 0.9f)
      }.buf
      map[ClipId.FUSE_SNAP] = SynthCanvas(sr, 0.72f).apply {
        addNoise(0f, 0.05f, 0.08f, 0.48f, 0.002f, 0.002f, 2600f, 1200f, 1.8f)
        addTone(0f, 0.15f, OscType.SINE, 240f, 44f, 0.62f, 0.002f, 0.004f)
        addBowedString(0.06f, 0.58f, 58f, 118f, lpfHz = 360f, amp = 0.34f, attackSec = 0.10f)
      }.buf

      // Realistic Helicopter Turbine + 4-Blade Asymmetric Rotor Wash (Escape Finale)
      map[ClipId.ESCAPE_HELI] = SynthCanvas(sr, 5.5f).apply {
        addBowedString(0f, 5.3f, 155f, 390f, lpfHz = 820f, amp = 0.22f, attackSec = 1.2f)
        var rt = 0f
        while (rt < 5.35f) {
          val k = (rt / 5.35f).coerceIn(0f, 1f)
          val g = if (k < 0.74f) 0.28f + k * 0.20f else 0.42f * (1f - (k - 0.74f) / 0.26f)
          addTone(rt, 0.054f, OscType.SINE, 62f - k * 10f, 26f, g * 1.1f, 0.002f, 0.004f)
          addNoise(rt, 0.048f, 0.05f, g * 0.82f, 0.002f, 0.004f, 460f - k * 130f, 220f, 0.95f)
          rt += 0.062f
        }
        addBowedString(0.5f, 4.6f, 110.0f, 110.0f, lpfHz = 480f, amp = 0.22f, attackSec = 1.4f)
        addBowedString(0.6f, 4.5f, 164.81f, 164.81f, lpfHz = 620f, amp = 0.18f, attackSec = 1.5f)
      }.buf

      // Elevator Arrival Diorama SFX
      map[ClipId.ARRIVAL_APPROACH] = SynthCanvas(sr, 2.05f).apply {
        addBowedString(0f, 1.95f, 58f, 84f, lpfHz = 280f, amp = 0.42f, attackSec = 0.35f)
        addNoise(0f, 1.90f, 0.04f, 0.24f, 0.004f, 0.25f, 280f, 420f, 0.8f)
        for (i in 0 until 8) {
          addTone(i * 0.24f, 0.12f, OscType.SINE, 78f, 30f, 0.28f, 0.002f, 0.006f)
        }
      }.buf
      map[ClipId.ARRIVAL_BREACH] = SynthCanvas(sr, 0.92f).apply {
        addNoise(0f, 0.05f, 0.1f, 0.72f, 0.002f, 0.001f, 3400f, 1200f, 1.1f)
        addNoise(0.03f, 0.24f, 0.08f, 0.52f, 0.002f, 0.004f, 1800f, 700f, 1.4f)
        addTone(0.02f, 0.32f, OscType.SINE, 320f, 290f, 0.34f, 0.002f, 0.004f)
        addTone(0.28f, 0.45f, OscType.SINE, 240f, 195f, 0.28f, 0.002f, 0.01f)
      }.buf
      map[ClipId.ARRIVAL_CRASH] = SynthCanvas(sr, 1.05f).apply {
        addTone(0f, 0.95f, OscType.SINE, 118f, 22f, 0.88f, 0.002f, 0.006f)
        addNoise(0f, 0.55f, 0.10f, 0.70f, 0.002f, 0.006f, 1400f, 260f, 0.9f)
        addTone(0.01f, 0.38f, OscType.SINE, 235f, 215f, 0.28f, 0.002f, 0.003f)
      }.buf

      // Realistic Firearm Acoustics (Cracking Propellant + Chamber + Corridor Slapback)
      map[ClipId.SHOT_CARBINE] = SynthCanvas(sr, 0.28f).apply {
        addNoise(0f, 0.022f, 0.1f, 0.92f, 0.002f, 0.001f, 3400f, 1100f, 0.9f)
        addTone(0f, 0.10f, OscType.SINE, 235f, 42f, 0.68f, 0.002f, 0.002f)
        addNoise(0f, 0.08f, 0.08f, 0.66f, 0.002f, 0.002f, 920f, 320f, 1.0f)
        addNoise(0.024f, 0.028f, 0.04f, 0.24f, 0.002f, 0.001f, 3900f, 3200f, 4.0f)
        addNoise(0.04f, 0.22f, 0.04f, 0.34f, 0.002f, 0.012f, 540f, 190f, 0.9f)
      }.buf
      map[ClipId.SHOT_EMP] = SynthCanvas(sr, 0.26f).apply {
        addNoise(0f, 0.04f, 0.08f, 0.52f, 0.002f, 0.002f, 3200f, 1200f, 1.5f)
        addTone(0f, 0.20f, OscType.SINE, 720f, 220f, 0.42f, 0.002f, 0.004f)
        addTone(0f, 0.20f, OscType.SINE, 280f, 88f, 0.46f, 0.002f, 0.004f)
      }.buf
      map[ClipId.SHOT_FLARE] = SynthCanvas(sr, 0.30f).apply {
        addTone(0f, 0.13f, OscType.SINE, 320f, 68f, 0.54f, 0.002f, 0.004f)
        addNoise(0.015f, 0.24f, 0.05f, 0.38f, 0.002f, 0.008f, 2200f, 1250f, 1.3f)
      }.buf
      map[ClipId.SACRIFICE_BLAST] = SynthCanvas(sr, 1.65f).apply {
        addBowedString(0f, 0.58f, 180f, 720f, lpfHz = 1400f, amp = 0.40f, attackSec = 0.45f)
        addTone(0.54f, 0.98f, OscType.SINE, 128f, 22f, 0.88f, 0.002f, 0.010f)
        addNoise(0.54f, 0.58f, 0.10f, 0.68f, 0.002f, 0.010f, 1600f, 320f, 1.0f)
      }.buf

      // Visceral Jumpscare (sub chest drop + dissonant orchestral screech + organic roar)
      map[ClipId.JUMPSCARE] = SynthCanvas(sr, 0.72f).apply {
        addFormantRoar(0.66f, 165f, 72f, 580f, 1680f, 40f, 0.72f)
        addTone(0f, 0.52f, OscType.SINE, 124f, 24f, 0.64f, 0.002f, 0.004f)
        addBowedString(0.01f, 0.55f, 440f, 311f, lpfHz = 1600f, amp = 0.28f, attackSec = 0.02f)
      }.buf

      // Warm Acoustic Horror Score Cues
      map[ClipId.MUSIC_KICK] = SynthCanvas(sr, 0.24f).apply {
        addTone(0f, 0.20f, OscType.SINE, 94f, 24f, 0.72f, 0.002f, 0.004f)
        addNoise(0f, 0.035f, 0.04f, 0.24f, 0.002f, 0.002f, 650f, 220f, 1.2f)
      }.buf
      map[ClipId.MUSIC_ARP] = SynthCanvas(sr, 0.26f).apply {
        addBowedString(0f, 0.24f, 146.83f, 138.59f, lpfHz = 420f, amp = 0.34f, attackSec = 0.015f)
      }.buf
      map[ClipId.HORROR_DRONE_LOW] = SynthCanvas(sr, 2.40f).apply {
        addBowedString(0f, 2.35f, 36.71f, 35.9f, lpfHz = 180f, amp = 0.42f, attackSec = 0.65f)
        addBowedString(0f, 2.35f, 55.0f, 54.4f, lpfHz = 240f, amp = 0.28f, attackSec = 0.55f)
      }.buf
      map[ClipId.HORROR_BOW_DREAD] = SynthCanvas(sr, 1.90f).apply {
        addBowedString(0f, 1.85f, 146.83f, 144.2f, lpfHz = 560f, amp = 0.32f, attackSec = 0.45f)
        addBowedString(0f, 1.85f, 155.56f, 158.1f, lpfHz = 620f, amp = 0.28f, attackSec = 0.48f)
      }.buf
      map[ClipId.HORROR_CHIME_EERIE] = SynthCanvas(sr, 1.60f).apply {
        addTone(0f, 1.45f, OscType.SINE, 622.25f, 616f, 0.22f, 0.002f, 0.010f, expFreq = false)
        addTone(0f, 1.20f, OscType.SINE, 934.0f, 924f, 0.10f, 0.002f, 0.010f, expFreq = false)
      }.buf
      map[ClipId.HORROR_TENSION_HIT] = SynthCanvas(sr, 0.90f).apply {
        addTone(0f, 0.78f, OscType.SINE, 78f, 22f, 0.84f, 0.002f, 0.006f)
        addBowedString(0f, 0.80f, 196f, 207f, lpfHz = 950f, amp = 0.30f, attackSec = 0.015f)
        addNoise(0f, 0.40f, 0.06f, 0.40f, 0.002f, 0.008f, 1850f, 620f, 1.4f)
      }.buf
      map[ClipId.HORROR_CHASE_THUMP] = SynthCanvas(sr, 0.26f).apply {
        addTone(0f, 0.24f, OscType.SINE, 96f, 23f, 0.86f, 0.002f, 0.004f)
        addNoise(0f, 0.06f, 0.06f, 0.36f, 0.002f, 0.002f, 1450f, 620f, 1.4f)
      }.buf
      map[ClipId.HORROR_SCREECH] = SynthCanvas(sr, 0.58f).apply {
        addBowedString(0f, 0.54f, 520f, 740f, lpfHz = 1450f, amp = 0.30f, attackSec = 0.04f)
        addBowedString(0f, 0.54f, 552f, 784f, lpfHz = 1520f, amp = 0.26f, attackSec = 0.04f)
      }.buf

      // Crisp Short Radio PTT Mic Click (clean & subtle so it never sounds robotic)
      map[ClipId.NPC_SQUELCH] = SynthCanvas(sr, 0.032f).apply {
        addNoise(0f, 0.024f, 0.06f, 0.26f, 0.002f, 0.002f, 2400f, 1400f, 2.2f)
        addTone(0f, 0.018f, OscType.SINE, 480f, 260f, 0.16f, 0.002f, 0.001f)
      }.buf
      fun buildNpcVoice(basePitch: Float, formFreq: Float, injured: Boolean): FloatArray {
        val sylls = if (injured) floatArrayOf(1.0f, 0.9f, 0.84f, 0.92f) else floatArrayOf(1.0f, 1.14f, 0.96f, 1.08f, 0.91f)
        val stepT = if (injured) 0.14f else 0.105f
        val dur = if (injured) 0.11f else 0.085f
        return SynthCanvas(sr, 0.72f).apply {
          sylls.forEachIndexed { idx, mult ->
            val t0 = 0.03f + idx * stepT
            val f = basePitch * mult
            addTone(t0, dur, OscType.SINE, f, f * 0.94f, 0.26f, 0.002f, 0.018f, bandpassFreq = formFreq, bandpassQ = 2.0f)
          }
        }.buf
      }
      map[ClipId.NPC_VOICE_FEMALE] = buildNpcVoice(215f, 920f, false)
      map[ClipId.NPC_VOICE_INJURED] = buildNpcVoice(132f, 620f, true)
      map[ClipId.NPC_VOICE_SECURITY] = buildNpcVoice(108f, 620f, false)
      map[ClipId.NPC_VOICE_DEFAULT] = buildNpcVoice(165f, 680f, false)
      map[ClipId.DIALOGUE_TICK] = SynthCanvas(sr, 0.03f).apply {
        addNoise(0f, 0.018f, 0.04f, 0.20f, 0.002f, 0.002f, 1800f, 1200f, 2.4f)
      }.buf

      // Absurd Chaos Mode SFX
      map[ClipId.CHAOS_TUNG_SAHUR] = SynthCanvas(sr, 0.48f).apply {
        addTone(0.00f, 0.11f, OscType.TRIANGLE, 290f, 130f, 0.65f, 0.004f, 0.003f)
        addTone(0.14f, 0.11f, OscType.TRIANGLE, 320f, 140f, 0.68f, 0.004f, 0.003f)
        addTone(0.28f, 0.15f, OscType.TRIANGLE, 380f, 110f, 0.78f, 0.004f, 0.003f)
      }.buf
      map[ClipId.CHAOS_LULULU] = SynthCanvas(sr, 0.44f).apply {
        addTone(0.00f, 0.13f, OscType.SINE, 480f, 820f, 0.45f, 0.01f, 0.006f)
        addTone(0.14f, 0.13f, OscType.SINE, 520f, 940f, 0.48f, 0.01f, 0.006f)
        addTone(0.28f, 0.15f, OscType.SINE, 620f, 1080f, 0.52f, 0.005f, 0.006f)
      }.buf
      map[ClipId.CHAOS_BOOGEYMAN] = SynthCanvas(sr, 0.38f).apply {
        addFormantRoar(0.36f, 190f, 440f, 820f, 1750f, 34f, 0.54f)
      }.buf
      map[ClipId.CHAOS_BRAINROT_CHIME] = SynthCanvas(sr, 0.46f).apply {
        addTone(0.00f, 0.14f, OscType.SINE, 523f, 523f, 0.42f, 0.01f, 0.005f, expFreq = false)
        addTone(0.12f, 0.14f, OscType.SINE, 659f, 659f, 0.42f, 0.01f, 0.005f, expFreq = false)
        addTone(0.24f, 0.20f, OscType.SINE, 784f, 1046f, 0.45f, 0.004f, 0.005f)
      }.buf
      map[ClipId.CHAOS_DOKTOR_BEEP] = SynthCanvas(sr, 0.34f).apply {
        addTone(0.00f, 0.12f, OscType.SINE, 880f, 880f, 0.30f, 0.01f, 0.004f, expFreq = false)
        addTone(0.16f, 0.14f, OscType.SINE, 1174f, 1174f, 0.32f, 0.005f, 0.004f, expFreq = false)
      }.buf
      map[ClipId.CHAOS_SCP096_SCREAM] = SynthCanvas(sr, 0.72f).apply {
        addFormantRoar(0.68f, 340f, 920f, 1150f, 2400f, 48f, 0.68f)
      }.buf
      map[ClipId.CHAOS_DIVA_CHORD] = SynthCanvas(sr, 0.52f).apply {
        for (f in floatArrayOf(440f, 554.37f, 659.25f, 880f)) {
          addTone(0f, 0.48f, OscType.TRIANGLE, f, f * 1.01f, 0.24f, 0.003f, 0.015f, expFreq = false)
        }
      }.buf
      map[ClipId.CHAOS_GAVEL_BANG] = SynthCanvas(sr, 0.32f).apply {
        addTone(0.00f, 0.12f, OscType.SINE, 240f, 75f, 0.72f, 0.004f, 0.003f)
        addTone(0.15f, 0.14f, OscType.SINE, 260f, 80f, 0.75f, 0.004f, 0.003f)
      }.buf
      map[ClipId.CHAOS_QUIZ_BELL] = SynthCanvas(sr, 0.38f).apply {
        addTone(0.00f, 0.16f, OscType.SINE, 660f, 660f, 0.45f, 0.005f, 0.004f, expFreq = false)
        addTone(0.14f, 0.22f, OscType.SINE, 990f, 990f, 0.48f, 0.003f, 0.004f, expFreq = false)
      }.buf

      return map
    }
  }
}
