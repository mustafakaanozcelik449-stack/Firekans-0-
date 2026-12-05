package com.example.gles.trailer

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Process
import java.lang.ref.SoftReference
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh
import kotlin.random.Random

/**
 * Studio-grade 78-second 44.1kHz stereo PCM16 cinematic soundtrack & physical-modeled SFX engine
 * for the Frekans-0 trailer. Locked frame-exact to the 8-act storyboard timeline for both
 * live OpenGL preview and offline MediaCodec AAC MP4 export.
 */
object TrailerSoundtrack {
  const val SAMPLE_RATE = 44_100
  const val CHANNELS = 2
  const val DURATION_SEC = 78.0f
  const val TOTAL_FRAMES = SAMPLE_RATE * 78 // 3,439,800 stereo frames
  private const val TWO_PI = (2.0 * PI).toFloat()

  @Volatile
  private var cachedPcmRef: SoftReference<ShortArray>? = null

  fun getOrSynthesize(onProgress: ((Float) -> Unit)? = null): ShortArray {
    cachedPcmRef?.get()?.let { existing ->
      onProgress?.invoke(1f)
      return existing
    }
    return synthesize(onProgress)
  }

  fun synthesize(onProgress: ((Float) -> Unit)? = null): ShortArray {
    cachedPcmRef?.get()?.let { existing ->
      onProgress?.invoke(1f)
      return existing
    }
    val bufL = FloatArray(TOTAL_FRAMES)
    val bufR = FloatArray(TOTAL_FRAMES)
    val canvas = StereoSynthCanvas(bufL, bufR, SAMPLE_RATE)

    // =========================================================================
    // ACT 1 (0..8s): Elevator Shaft Plunge, Cable Snap, Heavy Crash & Awakening
    // =========================================================================
    // Subterranean acoustic room drone + stressed elevator shaft steel groans
    canvas.addHorrorStrings(0.0f, 8.1f, freqHz = 36.71f, gain = 0.24f, pan = 0f, lpfHz = 220f, attack = 0.7f, release = 1.0f)
    canvas.addHorrorStrings(0.4f, 7.6f, freqHz = 55.00f, gain = 0.16f, pan = -0.2f, lpfHz = 340f, attack = 0.9f, release = 1.0f)
    canvas.addBandNoise(0.0f, 4.15f, centerHz = 260f, q = 0.65f, gain = 0.22f, pan = 0f, attack = 0.25f, release = 0.35f)
    // Elevator relay warning clicks + metallic shaft brake shriek
    canvas.addMetallicClank(0.55f, baseHz = 420f, gain = 0.18f, pan = -0.35f)
    canvas.addMetallicClank(1.85f, baseHz = 380f, gain = 0.22f, pan = 0.35f)

    // Steel hoist cable whip-snap (2.12s) -> whistling hydraulic drop -> massive impact crash (4.15s)
    canvas.addSnapCrack(2.12f, gain = 0.56f, pan = 0.14f)
    canvas.addBandNoise(2.16f, 1.95f, centerHz = 520f, q = 2.6f, gain = 0.18f, pan = 0f, attack = 0.2f, release = 0.2f)
    canvas.addSubBoom(4.15f, durSec = 2.6f, topHz = 112f, botHz = 24f, transientGain = 0.55f, subGain = 0.74f, pan = 0f)
    canvas.addMetallicClank(4.16f, baseHz = 245f, gain = 0.42f, pan = -0.25f)
    canvas.addBandNoise(4.15f, 1.35f, centerHz = 440f, q = 0.75f, gain = 0.40f, pan = 0.18f, attack = 0.004f, release = 1.15f)

    // Post-crash ear ring & distant water condensation drip in dark concrete hall
    canvas.addHorrorStrings(4.9f, 3.3f, freqHz = 146.83f, gain = 0.11f, pan = -0.32f, lpfHz = 580f, attack = 0.9f, release = 1.1f)
    canvas.addHorrorStrings(5.2f, 3.0f, freqHz = 155.56f, gain = 0.10f, pan = 0.32f, lpfHz = 600f, attack = 0.9f, release = 1.0f)
    canvas.addWaterDrip(6.22f, gain = 0.16f, pan = 0.52f)
    // First unlocked security door (door_ward) scanner chime + pneumatic release + hydraulic slide
    canvas.addHydraulicDoorOpen(6.40f, unlockedChime = true, gain = 0.58f, pan = 0.06f)

    onProgress?.invoke(0.14f)

    // =========================================================================
    // ACT 2 (8..17s): Quarantine Hallway, Heartbeat, Tactical UV Switch & Dread
    // =========================================================================
    canvas.addWhoosh(7.76f, 0.36f, startHz = 240f, endHz = 2100f, gain = 0.32f, pan = -0.35f)
    canvas.addSubBoom(8.0f, durSec = 0.75f, topHz = 86f, botHz = 30f, transientGain = 0.24f, subGain = 0.42f, pan = 0f)
    canvas.addHorrorStrings(8.0f, 9.0f, freqHz = 36.71f, gain = 0.20f, pan = 0f, lpfHz = 210f, attack = 0.4f, release = 0.8f)

    var hbT = 8.2f
    while (hbT < 16.6f) {
      canvas.addHeartbeat(hbT, gain = 0.46f)
      hbT += 0.94f
    }

    // Tactical boot steps while creeping down corridor
    canvas.addFootstep(9.10f, heavy = false, metal = false, gain = 0.26f, pan = -0.08f)
    canvas.addFootstep(10.05f, heavy = false, metal = false, gain = 0.28f, pan = 0.08f)
    canvas.addFootstep(11.02f, heavy = false, metal = false, gain = 0.28f, pan = -0.08f)

    // Act 2a->2b whip + crisp mechanical flashlight UV click (13.46s)
    canvas.addWhoosh(12.26f, 0.34f, startHz = 320f, endHz = 2500f, gain = 0.32f, pan = 0.35f)
    canvas.addSubBoom(12.50f, durSec = 0.50f, topHz = 90f, botHz = 32f, transientGain = 0.20f, subGain = 0.38f, pan = 0f)
    canvas.addSnapCrack(13.46f, gain = 0.28f, pan = 0.18f) // crisp switch click
    canvas.addBandNoise(13.50f, 2.8f, centerHz = 240f, q = 2.8f, gain = 0.07f, pan = 0.15f, attack = 0.08f, release = 0.4f)

    // Distant specimen tank glass bubble & bowing contrabass cluster
    canvas.addWaterDrip(10.85f, gain = 0.14f, pan = -0.48f)
    canvas.addHorrorStrings(11.6f, 5.4f, freqHz = 73.42f, gain = 0.22f, pan = -0.35f, lpfHz = 680f, attack = 1.6f, release = 0.35f)
    canvas.addHorrorStrings(12.0f, 5.0f, freqHz = 77.78f, gain = 0.20f, pan = 0.35f, lpfHz = 720f, attack = 1.6f, release = 0.35f)
    canvas.addHydraulicDoorOpen(12.18f, unlockedChime = true, gain = 0.44f, pan = 0.0f)
    canvas.addWhoosh(16.45f, 0.58f, startHz = 210f, endHz = 2900f, gain = 0.42f, pan = 0f)

    onProgress?.invoke(0.28f)

    // =========================================================================
    // ACT 3 (17..26s): YANKI-01 Reveal, Realistic Stalking Steps & Roar
    // =========================================================================
    canvas.addSubBoom(17.0f, durSec = 2.1f, topHz = 126f, botHz = 24f, transientGain = 0.52f, subGain = 0.72f, pan = 0f)
    canvas.addMetallicClank(17.02f, baseHz = 310f, gain = 0.28f, pan = -0.2f)

    // Heavy wet/concrete approaching steps panning right -> center
    for (i in 0 until 9) {
      val st = 17.8f + i * 0.76f
      val pan = (0.46f - i * 0.09f).coerceIn(-0.42f, 0.46f)
      val g = 0.24f + i * 0.032f
      canvas.addFootstep(st, heavy = (i >= 5), metal = (i % 3 == 2), gain = g, pan = pan)
    }

    // Mimic UHF radio interference burst (19.5s)
    canvas.addBandNoise(19.50f, 0.78f, centerHz = 1650f, q = 1.9f, gain = 0.26f, pan = -0.35f, attack = 0.03f, release = 0.38f)
    canvas.addSnapCrack(19.51f, gain = 0.24f, pan = -0.35f)

    // YANKI-01 deep wet vocal-tract roar (20.9s)
    canvas.addOrganicRoar(
      startSec = 20.9f,
      durSec = 2.4f,
      f0Start = 112f,
      f0End = 58f,
      formant1 = 390f,
      formant2 = 960f,
      gutturalHz = 29f,
      gain = 0.68f,
      pan = 0.1f,
    )
    canvas.addHorrorStrings(17.2f, 8.8f, freqHz = 43.65f, gain = 0.24f, pan = 0f, lpfHz = 380f, attack = 0.45f, release = 0.55f)
    canvas.addWhoosh(25.68f, 0.34f, startHz = 280f, endHz = 2700f, gain = 0.38f, pan = -0.25f)
    canvas.addHydraulicDoorOpen(25.85f, unlockedChime = false, gain = 0.38f, pan = 0.0f)

    onProgress?.invoke(0.42f)

    // =========================================================================
    // ACT 4 (26..36s): GOLGE-04 Bio-Sonar, SURUNGEN-07 & TAVAN-11 Insectoid Ambush
    // =========================================================================
    canvas.addSubBoom(26.0f, durSec = 0.65f, topHz = 108f, botHz = 28f, transientGain = 0.34f, subGain = 0.52f, pan = 0f)

    // GOLGE-04 acoustic bio-echolocation clicks + cave resonance (no toy sine slide!)
    canvas.addSonarPing(26.25f, gain = 0.38f, pan = -0.45f)
    canvas.addSonarPing(27.45f, gain = 0.42f, pan = 0.45f)
    canvas.addSonarPing(28.55f, gain = 0.46f, pan = 0.0f)

    // GOLGE-04 hollow rasping shriek (29.2s) + whip transition (30.72s)
    canvas.addOrganicRoar(
      startSec = 29.2f,
      durSec = 1.65f,
      f0Start = 390f,
      f0End = 195f,
      formant1 = 1150f,
      formant2 = 2250f,
      gutturalHz = 46f,
      gain = 0.52f,
      pan = -0.15f,
    )
    canvas.addWhoosh(30.70f, 0.32f, startHz = 360f, endHz = 3100f, gain = 0.40f, pan = 0.3f)
    canvas.addSubBoom(31.0f, durSec = 0.55f, topHz = 104f, botHz = 28f, transientGain = 0.32f, subGain = 0.50f, pan = 0f)

    // SURUNGEN-07 / TAVAN-11 rapid chitinous claw skittering & war drum pulse (31..36s)
    var pulseT = 31.0f
    var idx = 0
    while (pulseT < 36.0f) {
      val strong = idx % 2 == 0
      canvas.addSubBoom(pulseT, durSec = 0.24f, topHz = 96f, botHz = 30f, transientGain = 0.20f, subGain = if (strong) 0.54f else 0.36f, pan = 0f)
      canvas.addChitinClick(pulseT + 0.16f, gain = 0.24f, pan = if (idx % 2 == 0) -0.42f else 0.42f)
      canvas.addChitinClick(pulseT + 0.23f, gain = 0.18f, pan = if (idx % 2 == 0) -0.25f else 0.25f)
      pulseT += 0.44f
      idx++
    }
    // TAVAN-11 ceiling metal vent rattle (32.55s), overhead hiss, dive shriek (34.75s) & drop slam (35.22s)
    canvas.addWhoosh(32.52f, 0.28f, startHz = 420f, endHz = 2600f, gain = 0.32f, pan = 0.25f)
    canvas.addMetallicClank(32.58f, baseHz = 520f, gain = 0.36f, pan = -0.15f)
    canvas.addBandNoise(33.10f, 1.0f, centerHz = 3400f, q = 2.6f, gain = 0.26f, pan = 0.1f, attack = 0.04f, release = 0.72f)
    canvas.addOrganicRoar(
      startSec = 34.75f,
      durSec = 0.68f,
      f0Start = 440f,
      f0End = 170f,
      formant1 = 1280f,
      formant2 = 2500f,
      gutturalHz = 58f,
      gain = 0.48f,
      pan = 0f,
    )
    canvas.addSubBoom(35.22f, durSec = 0.62f, topHz = 116f, botHz = 26f, transientGain = 0.48f, subGain = 0.64f, pan = 0f)
    canvas.addWhoosh(35.56f, 0.46f, startHz = 240f, endHz = 3300f, gain = 0.44f, pan = 0f)

    onProgress?.invoke(0.58f)

    // =========================================================================
    // ACT 5 (36..50s): Breach Klaxons, NOBETCI-09 Armor, Carbine Fire & Riser
    // =========================================================================
    canvas.addSubBoom(36.0f, durSec = 1.25f, topHz = 120f, botHz = 25f, transientGain = 0.50f, subGain = 0.66f, pan = 0f)
    canvas.addHydraulicDoorOpen(35.92f, unlockedChime = false, gain = 0.56f, pan = 0.0f)
    var alarmT = 36.4f
    while (alarmT < 49.0f) {
      canvas.addIndustrialKlaxon(alarmT, durSec = 0.86f, gain = 0.24f, pan = -0.30f)
      alarmT += 2.0f
    }

    // NOBETCI-09 heavy hydraulic armor footsteps
    for (s in 0 until 5) {
      val st = 37.1f + s * 0.80f
      val pan = (s % 2 - 0.5f) * 0.42f
      canvas.addFootstep(st, heavy = true, metal = true, gain = 0.60f, pan = pan)
    }
    canvas.addOrganicRoar(
      startSec = 38.9f,
      durSec = 2.0f,
      f0Start = 84f,
      f0End = 42f,
      formant1 = 310f,
      formant2 = 760f,
      gutturalHz = 22f,
      gain = 0.66f,
      pan = 0f,
    )
    canvas.addWhoosh(40.92f, 0.30f, startHz = 340f, endHz = 3000f, gain = 0.40f, pan = -0.3f)
    canvas.addWhoosh(44.28f, 0.28f, startHz = 420f, endHz = 2900f, gain = 0.36f, pan = 0.35f)
    canvas.addWhoosh(47.28f, 0.26f, startHz = 380f, endHz = 3200f, gain = 0.38f, pan = -0.35f)

    // Murat Demir tactical carbine bursts + electric taser arc
    val shotTimes = floatArrayOf(41.1f, 41.35f, 42.3f, 42.55f, 43.7f, 43.95f, 44.2f, 45.2f)
    for ((si, st) in shotTimes.withIndex()) {
      val pan = if (si % 2 == 0) -0.24f else 0.16f
      canvas.addGunshot(st, gain = 0.56f, pan = pan)
    }
    // Electric Taser discharge (45.7s)
    canvas.addTaserArc(45.7f, durSec = 0.65f, gain = 0.42f, pan = 0.2f)

    // Escalating 150 BPM bunker war percussion (40.5..49.6s)
    var kT = 40.5f
    var ki = 0
    while (kT < 49.6f) {
      val accent = ki % 4 == 0
      canvas.addSubBoom(kT, durSec = 0.22f, topHz = 104f, botHz = 28f, transientGain = if (accent) 0.34f else 0.18f, subGain = if (accent) 0.56f else 0.38f, pan = 0f)
      if (ki % 2 == 1) {
        canvas.addMetallicClank(kT, baseHz = 460f, gain = 0.20f, pan = (ki % 3 - 1) * 0.32f)
      }
      kT += 0.40f
      ki++
    }

    // Tension orchestral riser into dramatic blackout gap (46.0..49.8s)
    canvas.addHorrorStrings(46.0f, 3.8f, freqHz = 110f, endFreqHz = 260f, gain = 0.26f, pan = -0.2f, lpfHz = 1200f, attack = 2.6f, release = 0.05f)
    canvas.addHorrorStrings(46.1f, 3.7f, freqHz = 116.5f, endFreqHz = 277f, gain = 0.24f, pan = 0.2f, lpfHz = 1250f, attack = 2.5f, release = 0.05f)
    canvas.addBandNoise(46.5f, 3.3f, centerHz = 2600f, q = 1.4f, gain = 0.28f, pan = 0f, attack = 2.4f, release = 0.04f)

    onProgress?.invoke(0.74f)

    // =========================================================================
    // ACT 6 (50..55s): Climactic Jumpscare Lunge -> CRT Power-Cut Blackout
    // =========================================================================
    canvas.addSubBoom(50.05f, durSec = 2.8f, topHz = 132f, botHz = 22f, transientGain = 0.64f, subGain = 0.82f, pan = 0f)
    canvas.addOrganicRoar(
      startSec = 50.10f,
      durSec = 2.45f,
      f0Start = 172f,
      f0End = 68f,
      formant1 = 620f,
      formant2 = 1650f,
      gutturalHz = 38f,
      gain = 0.72f,
      pan = 0f,
    )
    canvas.addHorrorStrings(50.15f, 2.0f, freqHz = 440f, endFreqHz = 311f, gain = 0.24f, pan = -0.3f, lpfHz = 1400f, attack = 0.02f, release = 1.6f)
    canvas.addHorrorStrings(50.15f, 2.0f, freqHz = 466f, endFreqHz = 329f, gain = 0.24f, pan = 0.3f, lpfHz = 1400f, attack = 0.02f, release = 1.6f)

    // CRT high-voltage relay snap + acoustic tinnitus fade
    canvas.addSnapCrack(53.20f, gain = 0.50f, pan = 0f)
    canvas.addSubBoom(53.20f, durSec = 0.28f, topHz = 180f, botHz = 24f, transientGain = 0.22f, subGain = 0.36f, pan = 0f)
    canvas.addOsc(53.25f, 1.60f, 2540f, 2490f, Wave.SINE, 0.065f, pan = 0f, attack = 0.05f, release = 1.3f)
    canvas.addWhoosh(54.72f, 0.28f, startHz = 280f, endHz = 3200f, gain = 0.42f, pan = 0f)

    // =========================================================================
    // ACT 7 (55..65.5s): Airlock Blast-Gate Opening, Sprint & Heli Prep
    // =========================================================================
    canvas.addSubBoom(55.0f, durSec = 1.8f, topHz = 114f, botHz = 25f, transientGain = 0.50f, subGain = 0.70f, pan = 0f)
    canvas.addAirlockPneumatic(55.04f, durSec = 2.65f, gain = 0.48f)

    var escT = 55.4f
    var escIdx = 0
    while (escT < 64.9f) {
      val accent = escIdx % 2 == 0
      canvas.addSubBoom(escT, durSec = 0.18f, topHz = 98f, botHz = 30f, transientGain = 0.16f, subGain = if (accent) 0.50f else 0.34f, pan = 0f)
      canvas.addFootstep(escT + 0.14f, heavy = false, metal = (escIdx % 4 == 2), gain = 0.30f, pan = if (escIdx % 2 == 0) -0.30f else 0.30f)
      escT += 0.38f
      escIdx++
    }

    var hAlarmT = 56.0f
    while (hAlarmT < 64.0f) {
      canvas.addIndustrialKlaxon(hAlarmT, durSec = 0.72f, gain = 0.18f, pan = -0.38f)
      hAlarmT += 2.1f
    }

    // Approaching pad helicopter rotor wash (58.2..64.6s)
    canvas.addHelicopterSlice(
      startSec = 58.2f,
      endSec = 64.6f,
      panStart = 0.25f,
      panEnd = 0.0f,
      gainStart = 0.18f,
      gainEnd = 0.52f,
      turbineStartHz = 128f,
      turbineEndHz = 265f,
    )

    // Covering carbine shots + helipad whip cut
    canvas.addGunshot(61.40f, gain = 0.52f, pan = -0.22f)
    canvas.addGunshot(62.20f, gain = 0.52f, pan = 0.20f)
    canvas.addWhoosh(64.25f, 0.38f, startHz = 260f, endHz = 3100f, gain = 0.44f, pan = 0f)

    // =========================================================================
    // ACT 7c (64.6..71.5s): Helicopter Turbine Spool-Up, Liftoff & Banking Away
    // =========================================================================
    canvas.addHelicopterSlice(
      startSec = 64.60f,
      endSec = 71.40f,
      panStart = 0.0f,
      panEnd = -0.62f,
      gainStart = 0.52f,
      gainEnd = 0.18f,
      turbineStartHz = 265f,
      turbineEndHz = 490f,
    )
    canvas.addSubBoom(66.30f, durSec = 2.0f, topHz = 86f, botHz = 30f, transientGain = 0.18f, subGain = 0.54f, pan = 0f)
    canvas.addWhoosh(68.20f, 2.8f, startHz = 200f, endHz = 1450f, gain = 0.36f, pan = -0.28f)
    canvas.addWhoosh(71.10f, 0.42f, startHz = 250f, endHz = 3200f, gain = 0.44f, pan = 0f)

    // =========================================================================
    // ACT 8 (71.5..78.0s): Title Card Slam & Dark Orchestral Resolve
    // =========================================================================
    canvas.addSubBoom(71.5f, durSec = 3.8f, topHz = 112f, botHz = 24f, transientGain = 0.52f, subGain = 0.78f, pan = 0f)
    canvas.addMetallicClank(71.52f, baseHz = 210f, gain = 0.32f, pan = 0f)
    canvas.addHorrorStrings(71.55f, 5.5f, freqHz = 73.42f, gain = 0.24f, pan = -0.25f, lpfHz = 480f, attack = 0.22f, release = 2.0f)
    canvas.addHorrorStrings(71.55f, 5.5f, freqHz = 110.00f, gain = 0.18f, pan = 0.25f, lpfHz = 620f, attack = 0.30f, release = 2.1f)
    canvas.addHorrorStrings(71.75f, 5.2f, freqHz = 174.61f, gain = 0.12f, pan = -0.35f, lpfHz = 740f, attack = 0.50f, release = 2.0f)
    canvas.addHeartbeat(73.4f, gain = 0.38f)
    canvas.addHeartbeat(75.3f, gain = 0.26f)

    onProgress?.invoke(0.86f)

    // Concrete bunker multi-tap damped hall reverb + mastering limiter + outro fade
    addBunkerReverb(bufL, bufR, SAMPLE_RATE)
    onProgress?.invoke(0.95f)

    val outPcm = ShortArray(TOTAL_FRAMES * CHANNELS)
    val fadeSamples = (SAMPLE_RATE * 0.38f).toInt()
    val fadeStart = TOTAL_FRAMES - fadeSamples
    for (i in 0 until TOTAL_FRAMES) {
      var l = bufL[i]
      var r = bufR[i]
      if (i >= fadeStart) {
        val k = (TOTAL_FRAMES - i).toFloat() / fadeSamples
        l *= k
        r *= k
      }
      val limL = tanh((l * 0.90f).toDouble()).toFloat()
      val limR = tanh((r * 0.90f).toDouble()).toFloat()
      outPcm[i * 2] = (limL.coerceIn(-0.99f, 0.99f) * 32767f).toInt().toShort()
      outPcm[i * 2 + 1] = (limR.coerceIn(-0.99f, 0.99f) * 32767f).toInt().toShort()
    }
    onProgress?.invoke(1.0f)
    cachedPcmRef = SoftReference(outPcm)
    return outPcm
  }

  private enum class Wave { SINE, TRI, SAW, SQUARE }

  private class StereoSynthCanvas(
    private val bufL: FloatArray,
    private val bufR: FloatArray,
    private val sampleRate: Int,
  ) {
    private val rng = Random(40409)

    private fun envAt(t: Float, dur: Float, attack: Float, release: Float): Float {
      var e = 1f
      if (attack > 0.0001f && t < attack) {
        e = (t / attack).coerceIn(0f, 1f)
      }
      val rem = dur - t
      if (release > 0.0001f && rem < release) {
        e *= (rem / release).coerceIn(0f, 1f)
      }
      return e
    }

    fun addOsc(
      startSec: Float,
      durSec: Float,
      freqStart: Float,
      freqEnd: Float,
      wave: Wave,
      gain: Float,
      pan: Float = 0f,
      attack: Float = 0.01f,
      release: Float = 0.1f,
    ) {
      val s0 = (startSec * sampleRate).toInt().coerceIn(0, TOTAL_FRAMES - 1)
      val len = (durSec * sampleRate).toInt().coerceAtLeast(1)
      val s1 = min(TOTAL_FRAMES, s0 + len)
      val panClamped = pan.coerceIn(-1f, 1f)
      val gL = gain * sqrt((1f - panClamped) * 0.5f)
      val gR = gain * sqrt((1f + panClamped) * 0.5f)

      var phase = 0.0
      val invSr = 1.0 / sampleRate
      for (i in s0 until s1) {
        val localN = i - s0
        val u = localN.toFloat() / len
        val t = localN.toFloat() / sampleRate
        val f = freqStart + (freqEnd - freqStart) * u
        phase += f * invSr
        val frac = (phase - phase.toLong()).toFloat()
        val sample = when (wave) {
          Wave.SINE -> sin(frac * TWO_PI)
          Wave.TRI -> 1f - 4f * abs(frac - 0.5f)
          Wave.SAW -> 2f * frac - 1f
          Wave.SQUARE -> if (frac < 0.5f) 1f else -1f
        }
        val env = envAt(t, durSec, attack, release)
        val v = sample * env
        bufL[i] += v * gL
        bufR[i] += v * gR
      }
    }

    fun addBandNoise(
      startSec: Float,
      durSec: Float,
      centerHz: Float,
      q: Float,
      gain: Float,
      pan: Float = 0f,
      attack: Float = 0.005f,
      release: Float = 0.15f,
      endCenterHz: Float = centerHz,
    ) {
      val s0 = (startSec * sampleRate).toInt().coerceIn(0, TOTAL_FRAMES - 1)
      val len = (durSec * sampleRate).toInt().coerceAtLeast(1)
      val s1 = min(TOTAL_FRAMES, s0 + len)
      val panClamped = pan.coerceIn(-1f, 1f)
      val gL = gain * sqrt((1f - panClamped) * 0.5f)
      val gR = gain * sqrt((1f + panClamped) * 0.5f)

      var x1 = 0f; var x2 = 0f
      var y1 = 0f; var y2 = 0f
      val qSafe = q.coerceAtLeast(0.4f)
      val sweep = abs(endCenterHz - centerHz) > 1f
      var w0 = TWO_PI * centerHz / sampleRate
      var alpha = sin(w0) / (2f * qSafe)
      var cosW = cos(w0)
      var a0 = 1f + alpha
      var b0 = alpha / a0
      var b2 = -alpha / a0
      var a1 = (-2f * cosW) / a0
      var a2 = (1f - alpha) / a0

      for (i in s0 until s1) {
        val localN = i - s0
        val t = localN.toFloat() / sampleRate
        if (sweep && (localN and 7) == 0) {
          val u = localN.toFloat() / len
          val hz = (centerHz + (endCenterHz - centerHz) * u).coerceIn(40f, sampleRate * 0.44f)
          w0 = TWO_PI * hz / sampleRate
          alpha = sin(w0) / (2f * qSafe)
          cosW = cos(w0)
          a0 = 1f + alpha
          b0 = alpha / a0
          b2 = -alpha / a0
          a1 = (-2f * cosW) / a0
          a2 = (1f - alpha) / a0
        }
        val white = rng.nextFloat() * 2f - 1f
        val y = b0 * white + b2 * x2 - a1 * y1 - a2 * y2
        x2 = x1; x1 = white
        y2 = y1; y1 = y
        val v = y * envAt(t, durSec, attack, release)
        bufL[i] += v * gL
        bufR[i] += v * gR
      }
    }

    fun addSubBoom(
      startSec: Float,
      durSec: Float,
      topHz: Float,
      botHz: Float,
      transientGain: Float,
      subGain: Float,
      pan: Float = 0f,
    ) {
      addOsc(startSec, durSec, topHz, botHz, Wave.SINE, subGain, pan = pan, attack = 0.004f, release = durSec * 0.85f)
      addOsc(startSec, durSec * 0.45f, topHz * 1.9f, botHz * 1.8f, Wave.SINE, subGain * 0.34f, pan = pan, attack = 0.003f, release = durSec * 0.38f)
      if (transientGain > 0.01f) {
        addBandNoise(startSec, 0.24f, centerHz = 420f, q = 0.85f, gain = transientGain, pan = pan, attack = 0.002f, release = 0.20f, endCenterHz = 120f)
        addBandNoise(startSec, 0.045f, centerHz = 2200f, q = 0.9f, gain = transientGain * 0.55f, pan = pan, attack = 0.001f, release = 0.038f)
      }
    }

    fun addSnapCrack(startSec: Float, gain: Float, pan: Float = 0f) {
      addBandNoise(startSec, 0.028f, centerHz = 3600f, q = 1.1f, gain = gain, pan = pan, attack = 0.001f, release = 0.022f, endCenterHz = 1100f)
      addBandNoise(startSec + 0.004f, 0.14f, centerHz = 1200f, q = 1.6f, gain = gain * 0.48f, pan = pan, attack = 0.002f, release = 0.12f, endCenterHz = 420f)
    }

    fun addMetallicClank(startSec: Float, baseHz: Float, gain: Float, pan: Float = 0f) {
      // Inharmonic metallic modal resonances (clang ratios 1.0, 1.48, 2.13, 3.17)
      addBandNoise(startSec, 0.035f, centerHz = baseHz * 2.4f, q = 1.5f, gain = gain * 0.6f, pan = pan, attack = 0.001f, release = 0.03f)
      addOsc(startSec, 0.42f, baseHz, baseHz * 0.985f, Wave.SINE, gain * 0.55f, pan = pan, attack = 0.002f, release = 0.38f)
      addOsc(startSec, 0.32f, baseHz * 1.48f, baseHz * 1.46f, Wave.SINE, gain * 0.36f, pan = pan, attack = 0.002f, release = 0.28f)
      addOsc(startSec, 0.22f, baseHz * 2.71f, baseHz * 2.68f, Wave.SINE, gain * 0.24f, pan = pan, attack = 0.001f, release = 0.19f)
    }

    fun addWaterDrip(startSec: Float, gain: Float, pan: Float = 0f) {
      addBandNoise(startSec, 0.018f, centerHz = 2800f, q = 1.4f, gain = gain * 0.4f, pan = pan, attack = 0.001f, release = 0.014f)
      addOsc(startSec, 0.068f, 1240f, 2080f, Wave.SINE, gain * 0.72f, pan = pan, attack = 0.003f, release = 0.058f)
      addBandNoise(startSec + 0.03f, 0.18f, centerHz = 1100f, q = 2.0f, gain = gain * 0.22f, pan = pan, attack = 0.008f, release = 0.16f, endCenterHz = 680f)
    }

    fun addFootstep(startSec: Float, heavy: Boolean, metal: Boolean, gain: Float, pan: Float = 0f) {
      // Phase 1: Heel strike thump + stone/grit transient
      val thumpTop = if (heavy) 78f else 112f
      val thumpBot = if (heavy) 24f else 34f
      val bodyDur = if (heavy) 0.18f else 0.11f
      addOsc(startSec, bodyDur, thumpTop, thumpBot, Wave.SINE, gain * (if (heavy) 0.92f else 0.65f), pan = pan, attack = 0.003f, release = bodyDur * 0.85f)
      addBandNoise(
        startSec,
        durSec = if (heavy) 0.085f else 0.055f,
        centerHz = if (metal) 1750f else 980f,
        q = if (metal) 2.2f else 1.25f,
        gain = gain * 0.56f,
        pan = pan,
        attack = 0.002f,
        release = if (heavy) 0.075f else 0.048f,
        endCenterHz = if (metal) 920f else 420f,
      )
      if (metal) {
        addOsc(startSec + 0.004f, 0.21f, 315f, 290f, Wave.SINE, gain * 0.24f, pan = pan, attack = 0.002f, release = 0.19f)
        addOsc(startSec + 0.004f, 0.15f, 488f, 462f, Wave.SINE, gain * 0.16f, pan = pan, attack = 0.002f, release = 0.13f)
      }
      // Phase 2: Toe roll crunch + subtle boot scuff (+55ms)
      val toeStart = startSec + (if (heavy) 0.072f else 0.052f)
      addOsc(toeStart, 0.075f, 130f, 46f, Wave.SINE, gain * 0.38f, pan = pan, attack = 0.003f, release = 0.065f)
      addBandNoise(
        toeStart,
        durSec = 0.065f,
        centerHz = if (metal) 2100f else 1480f,
        q = 1.4f,
        gain = gain * 0.42f,
        pan = pan,
        attack = 0.003f,
        release = 0.055f,
        endCenterHz = 680f,
      )
    }

    fun addGunshot(startSec: Float, gain: Float, pan: Float = 0f) {
      // 1. Muzzle shockwave transient (ultra-short crack)
      addBandNoise(startSec, 0.022f, centerHz = 3400f, q = 0.8f, gain = gain * 1.05f, pan = pan, attack = 0.0008f, release = 0.018f, endCenterHz = 950f)
      // 2. Chamber propellant low chest punch
      addOsc(startSec, 0.11f, 235f, 42f, Wave.SINE, gain * 0.78f, pan = pan, attack = 0.0015f, release = 0.095f)
      addBandNoise(startSec, 0.09f, centerHz = 860f, q = 1.0f, gain = gain * 0.82f, pan = pan, attack = 0.001f, release = 0.08f, endCenterHz = 280f)
      // 3. Metallic bolt carrier action snap (+24ms)
      addBandNoise(startSec + 0.024f, 0.032f, centerHz = 3850f, q = 4.2f, gain = gain * 0.28f, pan = pan, attack = 0.001f, release = 0.028f)
      // 4. Concrete corridor gun-tail slapback
      addBandNoise(startSec + 0.045f, 0.34f, centerHz = 560f, q = 0.9f, gain = gain * 0.40f, pan = pan * 0.5f, attack = 0.015f, release = 0.30f, endCenterHz = 180f)
    }

    fun addTaserArc(startSec: Float, durSec: Float, gain: Float, pan: Float = 0f) {
      // Realistic high-voltage capacitor discharge crackle at 62Hz pulse arc rate
      var t = 0f
      while (t < durSec) {
        val env = (1f - t / durSec).coerceIn(0.15f, 1f)
        addBandNoise(startSec + t, 0.026f, centerHz = 3600f, q = 2.0f, gain = gain * env * 0.7f, pan = pan, attack = 0.001f, release = 0.022f)
        addOsc(startSec + t, 0.024f, 125f, 88f, Wave.SINE, gain * env * 0.45f, pan = pan, attack = 0.001f, release = 0.020f)
        t += 0.024f + rng.nextFloat() * 0.014f
      }
    }

    fun addSonarPing(startSec: Float, gain: Float, pan: Float = 0f) {
      // Organic echolocation click + eerie hollow metallic-aquatic formant resonance
      addBandNoise(startSec, 0.025f, centerHz = 2450f, q = 2.4f, gain = gain * 0.52f, pan = pan, attack = 0.001f, release = 0.020f)
      addOsc(startSec, 0.65f, 920f, 875f, Wave.SINE, gain * 0.46f, pan = pan, attack = 0.004f, release = 0.58f)
      addOsc(startSec, 0.48f, 1385f, 1340f, Wave.SINE, gain * 0.24f, pan = pan, attack = 0.003f, release = 0.42f)
      addBandNoise(startSec + 0.03f, 0.55f, centerHz = 960f, q = 5.5f, gain = gain * 0.24f, pan = pan, attack = 0.01f, release = 0.50f)
    }

    fun addChitinClick(startSec: Float, gain: Float, pan: Float = 0f) {
      addBandNoise(startSec, 0.022f, centerHz = 2900f, q = 3.2f, gain = gain, pan = pan, attack = 0.001f, release = 0.018f, endCenterHz = 1650f)
      addOsc(startSec, 0.018f, 440f, 190f, Wave.SINE, gain * 0.45f, pan = pan, attack = 0.001f, release = 0.015f)
    }

    fun addIndustrialKlaxon(startSec: Float, durSec: Float, gain: Float, pan: Float = 0f) {
      // Heavy PA diaphragm horn (bandlimited dual harmonics + throat resonance + speaker dust)
      val s0 = (startSec * sampleRate).toInt().coerceIn(0, TOTAL_FRAMES - 1)
      val len = (durSec * sampleRate).toInt().coerceAtLeast(1)
      val s1 = min(TOTAL_FRAMES, s0 + len)
      val panClamped = pan.coerceIn(-1f, 1f)
      val gL = gain * sqrt((1f - panClamped) * 0.5f)
      val gR = gain * sqrt((1f + panClamped) * 0.5f)

      var ph = 0.0
      var lp = 0f
      val invSr = 1.0 / sampleRate
      for (i in s0 until s1) {
        val localN = i - s0
        val u = localN.toFloat() / len
        val t = localN.toFloat() / sampleRate
        val f = 510f - 145f * (u * u)
        ph += f * invSr
        val p = (ph - ph.toLong()).toFloat() * TWO_PI
        val rawHorn = sin(p) * 0.55f + sin(p * 2f) * 0.28f + sin(p * 3f) * 0.14f
        val driven = tanh((rawHorn * 2.1f).toDouble()).toFloat()
        lp += (driven - lp) * 0.16f
        val env = envAt(t, durSec, 0.045f, durSec * 0.36f)
        val v = lp * env
        bufL[i] += v * gL
        bufR[i] += v * gR
      }
    }

    fun addHydraulicDoorOpen(startSec: Float, unlockedChime: Boolean = true, gain: Float = 0.54f, pan: Float = 0f) {
      if (unlockedChime) {
        // Clean tactical dual-pulse green scanner verification chirp
        addOsc(startSec, 0.065f, 920f, 920f, Wave.SINE, gain * 0.24f, pan = pan, attack = 0.004f, release = 0.032f)
        addOsc(startSec + 0.072f, 0.095f, 1380f, 1380f, Wave.SINE, gain * 0.26f, pan = pan, attack = 0.004f, release = 0.055f)
      }
      // Solenoid deadbolt snap & metallic latch release
      addSnapCrack(startSec + 0.035f, gain = gain * 0.38f, pan = pan)
      addMetallicClank(startSec + 0.055f, baseHz = 245f, gain = gain * 0.44f, pan = -0.18f + pan)
      // Pressurized pneumatic bleed hiss
      addBandNoise(startSec + 0.08f, 0.78f, centerHz = 3350f, q = 1.25f, gain = gain * 0.54f, pan = pan, attack = 0.014f, release = 0.58f, endCenterHz = 1020f)
      // Heavy motorized rail track drive
      addBandNoise(startSec + 0.11f, 1.04f, centerHz = 285f, q = 1.6f, gain = gain * 0.40f, pan = pan, attack = 0.04f, release = 0.42f, endCenterHz = 490f)
      addOsc(startSec + 0.11f, 1.04f, 68f, 112f, Wave.TRI, gain * 0.22f, pan = pan, attack = 0.06f, release = 0.36f)
      // End-stop damped bumper clunk
      addSubBoom(startSec + 1.18f, durSec = 0.32f, topHz = 96f, botHz = 28f, transientGain = 0.26f, subGain = gain * 0.48f, pan = pan)
      addMetallicClank(startSec + 1.18f, baseHz = 190f, gain = gain * 0.30f, pan = 0.18f + pan)
    }

    fun addAirlockPneumatic(startSec: Float, durSec: Float, gain: Float) {
      // Heavy locking bar unlatch clanks
      addMetallicClank(startSec, baseHz = 185f, gain = gain * 0.72f, pan = -0.25f)
      addMetallicClank(startSec + 0.14f, baseHz = 230f, gain = gain * 0.65f, pan = 0.25f)
      // Pressurized pneumatic bleed hiss sweeping down
      addBandNoise(startSec + 0.06f, 0.85f, centerHz = 3100f, q = 1.2f, gain = gain * 0.62f, pan = 0f, attack = 0.015f, release = 0.70f, endCenterHz = 1150f)
      // Heavy hydraulic actuator gear drive
      addHorrorStrings(startSec + 0.18f, durSec - 0.18f, freqHz = 54f, endFreqHz = 98f, gain = gain * 0.58f, pan = 0f, lpfHz = 360f, attack = 0.16f, release = 0.65f)
      // End-stop lock thud
      addSubBoom(startSec + durSec - 0.35f, durSec = 0.45f, topHz = 90f, botHz = 28f, transientGain = 0.25f, subGain = gain * 0.7f, pan = 0f)
    }

    fun addHorrorStrings(
      startSec: Float,
      durSec: Float,
      freqHz: Float,
      gain: Float,
      pan: Float = 0f,
      lpfHz: Float = 680f,
      attack: Float = 0.5f,
      release: Float = 0.8f,
      endFreqHz: Float = freqHz,
    ) {
      // 3-voice detuned virtual bowed string ensemble with smooth vibrato & warm lowpass
      val s0 = (startSec * sampleRate).toInt().coerceIn(0, TOTAL_FRAMES - 1)
      val len = (durSec * sampleRate).toInt().coerceAtLeast(1)
      val s1 = min(TOTAL_FRAMES, s0 + len)
      val panClamped = pan.coerceIn(-1f, 1f)
      val gL = gain * sqrt((1f - panClamped) * 0.5f)
      val gR = gain * sqrt((1f + panClamped) * 0.5f)

      var p1 = rng.nextDouble()
      var p2 = rng.nextDouble()
      var p3 = rng.nextDouble()
      val invSr = 1.0 / sampleRate
      val lpCoeff = (TWO_PI * lpfHz / sampleRate).coerceIn(0.015f, 0.45f)
      var lp1 = 0f
      var lp2 = 0f

      for (i in s0 until s1) {
        val localN = i - s0
        val u = localN.toFloat() / len
        val t = localN.toFloat() / sampleRate
        val fBase = freqHz + (endFreqHz - freqHz) * u
        val vib = sin(t * 4.4f * TWO_PI) * 0.0045f * fBase

        val f1 = fBase * 0.9955f + vib
        val f2 = fBase + vib * 0.85f
        val f3 = fBase * 1.0052f - vib * 0.7f

        p1 += f1 * invSr; p1 -= p1.toLong()
        p2 += f2 * invSr; p2 -= p2.toLong()
        p3 += f3 * invSr; p3 -= p3.toLong()

        // Band-limited bowed string waveshape (fundamental + 2nd + 3rd + soft rosiny air)
        val a1 = p1.toFloat() * TWO_PI
        val a2 = p2.toFloat() * TWO_PI
        val a3 = p3.toFloat() * TWO_PI
        val w1 = sin(a1) * 0.62f + sin(a1 * 2f) * 0.28f + sin(a1 * 3f) * 0.14f
        val w2 = sin(a2) * 0.62f + sin(a2 * 2f) * 0.28f + sin(a2 * 3f) * 0.14f
        val w3 = sin(a3) * 0.62f + sin(a3 * 2f) * 0.28f + sin(a3 * 3f) * 0.14f
        val air = (rng.nextFloat() * 2f - 1f) * 0.045f
        val raw = (w1 + w2 + w3) * 0.34f + air

        lp1 += (raw - lp1) * lpCoeff
        lp2 += (lp1 - lp2) * lpCoeff
        val env = envAt(t, durSec, attack, release)
        val v = lp2 * env
        bufL[i] += v * gL
        bufR[i] += v * gR
      }
    }

    fun addHeartbeat(startSec: Float, gain: Float) {
      addOsc(startSec, 0.15f, 64f, 28f, Wave.SINE, gain, pan = 0f, attack = 0.010f, release = 0.11f)
      addBandNoise(startSec, 0.06f, centerHz = 110f, q = 1.2f, gain = gain * 0.3f, pan = 0f, attack = 0.006f, release = 0.05f)
      addOsc(startSec + 0.19f, 0.14f, 54f, 25f, Wave.SINE, gain * 0.70f, pan = 0f, attack = 0.010f, release = 0.10f)
    }

    fun addWhoosh(
      startSec: Float,
      durSec: Float,
      startHz: Float,
      endHz: Float,
      gain: Float,
      pan: Float = 0f,
    ) {
      val s0 = (startSec * sampleRate).toInt().coerceIn(0, TOTAL_FRAMES - 1)
      val len = (durSec * sampleRate).toInt().coerceAtLeast(1)
      val s1 = min(TOTAL_FRAMES, s0 + len)
      var lp = 0f
      var bp = 0f
      for (i in s0 until s1) {
        val local = i - s0
        val u = local.toFloat() / len
        val t = local.toFloat() / sampleRate
        val panSweep = (pan * (1f - 2f * u)).coerceIn(-1f, 1f)
        val gL = gain * sqrt((1f - panSweep) * 0.5f)
        val gR = gain * sqrt((1f + panSweep) * 0.5f)
        val hz = startHz + (endHz - startHz) * (u * u)
        val f = min(0.82f, TWO_PI * hz / sampleRate)
        val white = rng.nextFloat() * 2f - 1f
        lp += f * bp
        val hp = white - lp - 0.58f * bp
        bp += f * hp
        val env = envAt(t, durSec, durSec * 0.65f, durSec * 0.24f)
        val v = bp * env
        bufL[i] += v * gL
        bufR[i] += v * gR
      }
    }

    fun addOrganicRoar(
      startSec: Float,
      durSec: Float,
      f0Start: Float,
      f0End: Float,
      formant1: Float,
      formant2: Float,
      gutturalHz: Float,
      gain: Float,
      pan: Float,
    ) {
      // Multi-formant glottal tract + sub-glottal chest rumble + wet throat clicks
      val s0 = (startSec * sampleRate).toInt().coerceIn(0, TOTAL_FRAMES - 1)
      val len = (durSec * sampleRate).toInt().coerceAtLeast(1)
      val s1 = min(TOTAL_FRAMES, s0 + len)
      val panClamped = pan.coerceIn(-1f, 1f)
      val gL = gain * sqrt((1f - panClamped) * 0.5f)
      val gR = gain * sqrt((1f + panClamped) * 0.5f)

      var glotPhase = 0.0
      var subPhase = 0.0
      val invSr = 1.0 / sampleRate

      // Dual vocal-tract resonant bandpass states
      var f1y1 = 0f; var f1y2 = 0f; var f1x1 = 0f; var f1x2 = 0f
      var f2y1 = 0f; var f2y2 = 0f; var f2x1 = 0f; var f2x2 = 0f

      val w1 = TWO_PI * formant1.coerceIn(120f, sampleRate * 0.42f) / sampleRate
      val a1 = sin(w1) / (2f * 3.2f)
      val cos1 = cos(w1)
      val d1 = 1f + a1
      val f1b0 = a1 / d1; val f1b2 = -a1 / d1; val f1a1 = (-2f * cos1) / d1; val f1a2 = (1f - a1) / d1

      val w2 = TWO_PI * formant2.coerceIn(220f, sampleRate * 0.42f) / sampleRate
      val a2 = sin(w2) / (2f * 3.8f)
      val cos2 = cos(w2)
      val d2 = 1f + a2
      val f2b0 = a2 / d2; val f2b2 = -a2 / d2; val f2a1 = (-2f * cos2) / d2; val f2a2 = (1f - a2) / d2

      var breathLp = 0f
      for (i in s0 until s1) {
        val local = i - s0
        val u = local.toFloat() / len
        val t = local.toFloat() / sampleRate
        val gutturalMod = sin(t * gutturalHz * TWO_PI)
        val f = (f0Start + (f0End - f0Start) * u) * (1f + 0.14f * gutturalMod)
        glotPhase += f * invSr
        subPhase += (f * 0.5f) * invSr
        val gp = (glotPhase - glotPhase.toLong()).toFloat() * TWO_PI
        val sp = (subPhase - subPhase.toLong()).toFloat() * TWO_PI

        // Natural glottal pulse (rich fundamental + 2nd + 3rd + grit impulse) + sub growl
        val glot = sin(gp) * 0.50f + sin(gp * 2f) * 0.34f + sin(gp * 3f) * 0.22f + sin(gp * 4f) * 0.14f
        val sub = sin(sp) * 0.48f
        val white = rng.nextFloat() * 2f - 1f
        breathLp += (white - breathLp) * 0.32f
        val excite = glot * (0.72f + 0.28f * abs(gutturalMod)) + breathLp * 0.52f

        val res1 = f1b0 * excite + f1b2 * f1x2 - f1a1 * f1y1 - f1a2 * f1y2
        f1x2 = f1x1; f1x1 = excite; f1y2 = f1y1; f1y1 = res1

        val res2 = f2b0 * excite + f2b2 * f2x2 - f2a1 * f2y1 - f2a2 * f2y2
        f2x2 = f2x1; f2x1 = excite; f2y2 = f2y1; f2y1 = res2

        val throat = res1 * 1.35f + res2 * 0.95f + sub * 0.55f + breathLp * 0.22f
        val env = envAt(t, durSec, 0.065f, durSec * 0.42f)
        val v = tanh((throat * 1.45f).toDouble()).toFloat() * env
        bufL[i] += v * gL
        bufR[i] += v * gR
      }
    }

    fun addHelicopterSlice(
      startSec: Float,
      endSec: Float,
      panStart: Float,
      panEnd: Float,
      gainStart: Float,
      gainEnd: Float,
      turbineStartHz: Float,
      turbineEndHz: Float,
    ) {
      val s0 = (startSec * sampleRate).toInt().coerceIn(0, TOTAL_FRAMES - 1)
      val durSec = (endSec - startSec).coerceAtLeast(0.1f)
      val len = (durSec * sampleRate).toInt().coerceAtLeast(1)
      val s1 = min(TOTAL_FRAMES, s0 + len)
      val invSr = 1.0 / sampleRate

      // Main 4-blade rotor (~16.4 Hz blade-pass slap) + tail rotor (~52 Hz) + turboshaft whine
      var bladePhase = 0.0
      var tailPhase = 0.0
      var turbPhase = 0.0
      var washLp = 0f
      var subLp = 0f

      for (i in s0 until s1) {
        val local = i - s0
        val u = local.toFloat() / len
        val t = local.toFloat() / sampleRate
        val panNow = (panStart + (panEnd - panStart) * u + sin(t * 2.1f) * 0.12f).coerceIn(-1f, 1f)
        val gNow = gainStart + (gainEnd - gainStart) * u
        val env = envAt(t, durSec, 0.35f, 0.45f)
        val gL = gNow * env * sqrt((1f - panNow) * 0.5f)
        val gR = gNow * env * sqrt((1f + panNow) * 0.5f)

        val bladePassHz = 15.8f + u * 2.4f
        bladePhase += bladePassHz * invSr
        val bp = (bladePhase - bladePhase.toLong()).toFloat()

        // Asymmetric blade-vortex interaction pressure thump (steep compression front, broad suction tail)
        val slapPulse = exp((-bp * 6.5f).toDouble()).toFloat() * sin(bp * TWO_PI * 1.8f)
        val rotorSub = sin(bp * TWO_PI) * 0.52f + sin(bp * TWO_PI * 2f) * 0.24f + slapPulse * 0.65f
        subLp += (rotorSub - subLp) * 0.085f

        // Air-shearing downwash turbulence modulated tightly by each passing blade
        val white = rng.nextFloat() * 2f - 1f
        washLp += (white - washLp) * (0.09f + 0.07f * slapPulse)
        val bladeChopNoise = washLp * (0.45f + 0.85f * exp((-bp * 5.2f).toDouble()).toFloat())

        // High-frequency tail rotor flutter & twin-turbine compressor whine
        tailPhase += (51.0 + u * 5.0) * invSr
        val tp = (tailPhase - tailPhase.toLong()).toFloat()
        val tailBuzz = sin(tp * TWO_PI) * 0.10f

        val turbHz = turbineStartHz + (turbineEndHz - turbineStartHz) * u
        turbPhase += turbHz * invSr
        val trp = (turbPhase - turbPhase.toLong()).toFloat()
        val turb = (sin(trp * TWO_PI) * 0.65f + sin(trp * TWO_PI * 2f) * 0.30f) * 0.13f

        val mixed = subLp * 0.92f + bladeChopNoise * 0.72f + tailBuzz + turb
        bufL[i] += mixed * gL
        bufR[i] += mixed * gR
      }
    }
  }

  private fun addBunkerReverb(bufL: FloatArray, bufR: FloatArray, sampleRate: Int) {
    // Damped concrete early-reflection + feedback diffuse bunker tail
    val d1 = (sampleRate * 0.037f).toInt()
    val d2 = (sampleRate * 0.068f).toInt()
    val d3 = (sampleRate * 0.113f).toInt()
    val d4 = (sampleRate * 0.173f).toInt()
    val revL = FloatArray(d4 + 1)
    val revR = FloatArray(d4 + 1)
    var lpL = 0f
    var lpR = 0f
    var w = 0
    val ringSize = revL.size

    for (i in d4 until TOTAL_FRAMES) {
      val i1 = (w - d1 + ringSize) % ringSize
      val i2 = (w - d2 + ringSize) % ringSize
      val i3 = (w - d3 + ringSize) % ringSize
      val i4 = (w - d4 + ringSize) % ringSize

      val wetL = (bufL[i - d1] * 0.14f + bufR[i - d2] * 0.11f + revL[i3] * 0.24f + revR[i4] * 0.18f)
      val wetR = (bufR[i - d1] * 0.14f + bufL[i - d2] * 0.11f + revR[i3] * 0.24f + revL[i4] * 0.18f)

      // Dark concrete absorption lowpass (~2.1 kHz)
      lpL = lpL * 0.62f + wetL * 0.38f
      lpR = lpR * 0.62f + wetR * 0.38f

      revL[w] = (bufL[i] * 0.28f + lpR * 0.44f).coerceIn(-1.4f, 1.4f)
      revR[w] = (bufR[i] * 0.28f + lpL * 0.44f).coerceIn(-1.4f, 1.4f)
      w = (w + 1) % ringSize

      bufL[i] += lpL * 0.56f
      bufR[i] += lpR * 0.56f
    }
  }
}

/**
 * Sample-accurate streaming AudioTrack player backed by the synthesized 78s stereo ShortArray.
 */
class TrailerAudioPlayer(
  private val pcmStereo: ShortArray,
  private val sampleRate: Int = TrailerSoundtrack.SAMPLE_RATE,
) {
  private val totalFrames = pcmStereo.size / 2
  private var track: AudioTrack? = null
  private var playThread: Thread? = null

  @Volatile private var running = false
  @Volatile private var playing = false
  @Volatile private var muted = false
  @Volatile private var cursorFrame = 0
  private val seekLock = Any()

  @Synchronized
  fun start() {
    if (running) return
    val minBuf = AudioTrack.getMinBufferSize(
      sampleRate,
      AudioFormat.CHANNEL_OUT_STEREO,
      AudioFormat.ENCODING_PCM_16BIT,
    ).coerceAtLeast(4096)

    val audioTrack = runCatching {
      AudioTrack.Builder()
        .setAudioAttributes(
          AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
        )
        .setAudioFormat(
          AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(sampleRate)
            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
            .build()
        )
        .setTransferMode(AudioTrack.MODE_STREAM)
        .setBufferSizeInBytes(minBuf * 2)
        .build()
    }.getOrNull() ?: return

    track = audioTrack
    running = true
    runCatching { audioTrack.play() }

    playThread = Thread({
      Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
      val chunkFrames = 1024
      val chunk = ShortArray(chunkFrames * 2)
      val silence = ShortArray(chunkFrames * 2)
      while (running) {
        if (!playing) {
          audioTrack.write(silence, 0, silence.size)
          continue
        }
        val framesToCopy: Int
        val startFrame: Int
        synchronized(seekLock) {
          startFrame = cursorFrame
          framesToCopy = min(chunkFrames, totalFrames - startFrame)
          if (framesToCopy > 0) {
            if (muted) {
              chunk.fill(0)
            } else {
              System.arraycopy(pcmStereo, startFrame * 2, chunk, 0, framesToCopy * 2)
            }
            cursorFrame += framesToCopy
            if (cursorFrame >= totalFrames) {
              cursorFrame = 0
            }
          } else {
            cursorFrame = 0
          }
        }
        if (framesToCopy > 0) {
          audioTrack.write(chunk, 0, framesToCopy * 2)
        } else {
          audioTrack.write(silence, 0, silence.size)
        }
      }
    }, "TrailerAudioPlayer").apply { start() }
  }

  fun setPlaying(active: Boolean) {
    playing = active
    if (!active) {
      runCatching { track?.flush() }
    }
  }

  fun setMuted(isMuted: Boolean) {
    muted = isMuted
  }

  fun seekToSec(sec: Float) {
    val frame = (sec.coerceIn(0f, TrailerSoundtrack.DURATION_SEC) * sampleRate)
      .toInt()
      .coerceIn(0, (totalFrames - 1).coerceAtLeast(0))
    synchronized(seekLock) {
      cursorFrame = frame
    }
    runCatching { track?.flush() }
  }

  fun currentCursorSec(): Float =
    (cursorFrame.toFloat() / sampleRate).coerceIn(0f, TrailerSoundtrack.DURATION_SEC)

  @Synchronized
  fun dispose() {
    running = false
    playing = false
    val t = playThread
    playThread = null
    runCatching { t?.join(300L) }
    runCatching { track?.stop() }
    runCatching { track?.release() }
    track = null
  }
}
