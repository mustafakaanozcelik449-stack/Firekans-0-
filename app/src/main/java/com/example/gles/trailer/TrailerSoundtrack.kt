package com.example.gles.trailer

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Process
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

import java.lang.ref.SoftReference

/**
 * Deterministic 78-second stereo PCM16 soundtrack & SFX synthesizer for the Frekans-0 trailer.
 * Generates sample-exact audio at 44.1kHz stereo so both the live GL preview AudioTrack
 * and the offline MediaCodec AAC encoder stay 100% locked to the 8-act storyboard timeline.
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
    // ACT 1 (0..8s): Elevator Shaft Plunge, Cable Snap, Impact Boom & Awakening
    // =========================================================================
    // Deep bunker sub-bass drone
    canvas.addOsc(0.0f, 8.2f, 36.7f, 36.7f, Wave.SINE, 0.34f, pan = 0f, attack = 0.6f, release = 0.9f)
    canvas.addOsc(0.0f, 8.2f, 37.3f, 37.1f, Wave.SINE, 0.22f, pan = -0.25f, attack = 0.8f, release = 0.9f)
    canvas.addOsc(0.2f, 7.8f, 55.0f, 54.4f, Wave.TRI, 0.14f, pan = 0.2f, attack = 1.0f, release = 1.0f)

    // Shaft wind rumble & elevator warning radar pings
    canvas.addBandNoise(0.0f, 4.1f, 320f, 0.7f, 0.18f, pan = 0f, attack = 0.3f, release = 0.4f)
    canvas.addOsc(0.55f, 0.35f, 880f, 860f, Wave.SINE, 0.14f, pan = -0.35f, attack = 0.01f, release = 0.28f)
    canvas.addOsc(1.85f, 0.35f, 880f, 640f, Wave.SINE, 0.16f, pan = 0.35f, attack = 0.01f, release = 0.28f)

    // Cable snap (2.15s) -> terrifying descent whine -> crash boom (4.15s)
    canvas.addBandNoise(2.12f, 0.45f, 2100f, 2.2f, 0.36f, pan = 0.15f, attack = 0.005f, release = 0.38f)
    canvas.addOsc(2.15f, 1.95f, 180f, 620f, Wave.SAW, 0.14f, pan = 0f, attack = 0.15f, release = 0.2f)
    canvas.addOsc(4.15f, 2.6f, 118f, 26f, Wave.SINE, 0.68f, pan = 0f, attack = 0.006f, release = 2.1f)
    canvas.addBandNoise(4.15f, 1.4f, 480f, 0.8f, 0.45f, pan = 0f, attack = 0.005f, release = 1.25f)

    // Eerie high dissonance after crash
    canvas.addOsc(5.0f, 3.2f, 587.3f, 585.0f, Wave.SINE, 0.09f, pan = -0.4f, attack = 0.8f, release = 1.1f)
    canvas.addOsc(5.3f, 2.9f, 622.2f, 620.0f, Wave.SINE, 0.08f, pan = 0.4f, attack = 0.8f, release = 1.0f)
    canvas.addOsc(6.2f, 0.12f, 1480f, 2100f, Wave.SINE, 0.12f, pan = 0.55f, attack = 0.004f, release = 0.1f) // drip

    onProgress?.invoke(0.14f)

    // =========================================================================
    // ACT 2 (8..17s): Quarantine Investigation, Heartbeat & Bowed Dread
    // =========================================================================
    // Act 1->2 whip-pan whoosh & sub pulse (7.80..8.12s)
    canvas.addWhoosh(7.76f, 0.36f, startHz = 360f, endHz = 2400f, gain = 0.34f, pan = -0.35f)
    canvas.addOsc(8.0f, 0.45f, 88f, 34f, Wave.SINE, 0.38f, pan = 0f, attack = 0.005f, release = 0.35f)

    canvas.addOsc(8.0f, 9.2f, 36.7f, 36.7f, Wave.SINE, 0.30f, pan = 0f, attack = 0.4f, release = 0.6f)
    // Heartbeats (~64 BPM)
    var hbT = 8.2f
    while (hbT < 16.6f) {
      canvas.addHeartbeat(hbT, gain = 0.42f)
      hbT += 0.94f
    }
    // Act 2a->2b whip transition + UV click (12.25..12.60s)
    canvas.addWhoosh(12.26f, 0.34f, startHz = 420f, endHz = 2800f, gain = 0.36f, pan = 0.35f)
    canvas.addOsc(12.50f, 0.38f, 96f, 36f, Wave.SINE, 0.36f, pan = 0f, attack = 0.004f, release = 0.30f)

    // UV flashlight click + hum (13.45s synced to UV mode activation)
    canvas.addBandNoise(13.46f, 0.07f, 3600f, 3.0f, 0.34f, pan = 0.2f, attack = 0.002f, release = 0.05f)
    canvas.addOsc(13.50f, 3.2f, 180f, 182f, Wave.TRI, 0.08f, pan = 0.15f, attack = 0.08f, release = 0.5f)
    // Eerie bio-tank chimes
    canvas.addOsc(10.8f, 1.5f, 1046.5f, 1042f, Wave.SINE, 0.11f, pan = -0.5f, attack = 0.02f, release = 1.3f)
    canvas.addOsc(13.6f, 1.7f, 1108.7f, 1100f, Wave.SINE, 0.12f, pan = 0.45f, attack = 0.02f, release = 1.4f)
    // Rising minor-2nd dread cluster + Act 3 pre-riser
    canvas.addOsc(11.8f, 5.2f, 73.4f, 75.5f, Wave.SAW, 0.16f, pan = -0.35f, attack = 1.6f, release = 0.3f)
    canvas.addOsc(12.2f, 4.8f, 77.8f, 80.2f, Wave.SAW, 0.15f, pan = 0.35f, attack = 1.6f, release = 0.3f)
    canvas.addWhoosh(16.45f, 0.58f, startHz = 280f, endHz = 3200f, gain = 0.44f, pan = 0f)

    onProgress?.invoke(0.28f)

    // =========================================================================
    // ACT 3 (17..26s): YANKI-01 Reveal, Footsteps & Mimic Static
    // =========================================================================
    // Sharp Act-3 trailer slam + glitch tear (17.0s)
    canvas.addOsc(17.0f, 2.1f, 128f, 26f, Wave.SINE, 0.70f, pan = 0f, attack = 0.004f, release = 1.7f)
    canvas.addBandNoise(17.0f, 0.7f, 1050f, 1.2f, 0.44f, pan = 0f, attack = 0.004f, release = 0.6f)

    // Stalking footsteps approaching from corridor right -> center
    for (i in 0 until 9) {
      val st = 17.8f + i * 0.76f
      val pan = (0.45f - i * 0.08f).coerceIn(-0.4f, 0.45f)
      val g = 0.20f + i * 0.026f
      canvas.addBandNoise(st, 0.13f, 420f, 1.4f, g, pan = pan, attack = 0.004f, release = 0.11f)
      canvas.addOsc(st, 0.10f, 92f, 42f, Wave.SINE, g * 1.15f, pan = pan, attack = 0.003f, release = 0.08f)
    }

    // Mimic radio static burst (19.5s)
    canvas.addBandNoise(19.5f, 0.85f, 2400f, 2.8f, 0.28f, pan = -0.35f, attack = 0.04f, release = 0.4f)
    canvas.addOsc(19.55f, 0.75f, 520f, 340f, Wave.SAW, 0.14f, pan = -0.35f, attack = 0.04f, release = 0.35f)

    // YANKI-01 guttural roar (20.9s) + rush whip (25.7s)
    canvas.addRoar(20.9f, 2.4f, baseFreq = 132f, endFreq = 64f, modHz = 28f, gain = 0.58f, pan = 0.1f)
    canvas.addOsc(17.2f, 8.8f, 43.65f, 43.65f, Wave.SINE, 0.30f, pan = 0f, attack = 0.4f, release = 0.5f)
    canvas.addWhoosh(25.68f, 0.34f, startHz = 340f, endHz = 3000f, gain = 0.42f, pan = -0.25f)

    onProgress?.invoke(0.42f)

    // =========================================================================
    // ACT 4 (26..36s): GOLGE-04 Sonar & SURUNGEN-07 Chase Pulse
    // =========================================================================
    // Act 3->4 metallic shutter cut (26.0s)
    canvas.addOsc(26.0f, 0.5f, 110f, 32f, Wave.SINE, 0.48f, pan = 0f, attack = 0.003f, release = 0.4f)

    // GOLGE-04 sonar pings
    canvas.addOsc(26.25f, 1.15f, 1460f, 920f, Wave.SINE, 0.30f, pan = -0.45f, attack = 0.006f, release = 1.0f)
    canvas.addOsc(27.45f, 1.15f, 1520f, 960f, Wave.SINE, 0.34f, pan = 0.45f, attack = 0.006f, release = 1.0f)
    canvas.addOsc(28.55f, 0.90f, 1680f, 1040f, Wave.SINE, 0.36f, pan = 0.0f, attack = 0.005f, release = 0.8f)

    // GOLGE-04 shriek (29.2s) + whip transition to Crawler (30.72s)
    canvas.addRoar(29.2f, 1.7f, baseFreq = 640f, endFreq = 310f, modHz = 44f, gain = 0.46f, pan = -0.15f)
    canvas.addWhoosh(30.70f, 0.32f, startHz = 480f, endHz = 3400f, gain = 0.42f, pan = 0.3f)
    canvas.addOsc(31.0f, 0.45f, 105f, 30f, Wave.SINE, 0.50f, pan = 0f, attack = 0.003f, release = 0.35f)

    // SURUNGEN-07 fast skittering + hiss (31..36s)
    var pulseT = 31.0f
    var idx = 0
    while (pulseT < 36.0f) {
      val strong = idx % 2 == 0
      canvas.addOsc(pulseT, 0.22f, 98f, 34f, Wave.SINE, if (strong) 0.52f else 0.36f, pan = 0f, attack = 0.004f, release = 0.18f)
      canvas.addBandNoise(pulseT + 0.22f, 0.09f, 3100f, 1.8f, 0.20f, pan = if (idx % 2 == 0) -0.4f else 0.4f, attack = 0.003f, release = 0.07f)
      pulseT += 0.44f // ~136 BPM
      idx++
    }
    // Crawler hiss/screech + TAVAN-11 ceiling vent rattle (32.55s), dive screech (34.75s) & drop slam (35.22s) + Act 5 riser
    canvas.addWhoosh(32.52f, 0.28f, startHz = 520f, endHz = 2800f, gain = 0.34f, pan = 0.25f)
    canvas.addBandNoise(32.58f, 0.65f, 2400f, 3.2f, 0.30f, pan = -0.15f, attack = 0.01f, release = 0.48f)
    canvas.addBandNoise(33.10f, 1.0f, 3600f, 3.0f, 0.28f, pan = 0.1f, attack = 0.05f, release = 0.75f)
    canvas.addRoar(34.75f, 0.68f, baseFreq = 540f, endFreq = 210f, modHz = 56f, gain = 0.42f, pan = 0f)
    canvas.addOsc(35.22f, 0.52f, 118f, 28f, Wave.SINE, 0.64f, pan = 0f, attack = 0.004f, release = 0.42f)
    canvas.addBandNoise(35.22f, 0.34f, 680f, 1.3f, 0.40f, pan = 0f, attack = 0.004f, release = 0.28f)
    canvas.addWhoosh(35.56f, 0.46f, startHz = 260f, endHz = 3600f, gain = 0.46f, pan = 0f)

    onProgress?.invoke(0.58f)

    // =========================================================================
    // ACT 5 (36..50s): Alarm Klaxons, NOBETCI-09, Carbine Fire & Riser
    // =========================================================================
    // Hard Act 5 breach slam (36.0s)
    canvas.addOsc(36.0f, 1.2f, 124f, 28f, Wave.SINE, 0.66f, pan = 0f, attack = 0.004f, release = 1.0f)
    // Emergency bunker sirens every ~2s
    var alarmT = 36.4f
    while (alarmT < 49.0f) {
      canvas.addOsc(alarmT, 0.85f, 740f, 520f, Wave.SAW, 0.16f, pan = -0.35f, attack = 0.04f, release = 0.30f)
      canvas.addOsc(alarmT + 0.05f, 0.85f, 742f, 522f, Wave.SAW, 0.14f, pan = 0.35f, attack = 0.04f, release = 0.30f)
      alarmT += 2.0f
    }

    // NOBETCI-09 heavy armor footsteps (37.2..40.5s) + camera angle whip cut (40.95..41.25s)
    for (s in 0 until 5) {
      val st = 37.1f + s * 0.80f
      canvas.addOsc(st, 0.26f, 74f, 25f, Wave.SINE, 0.62f, pan = (s % 2 - 0.5f) * 0.4f, attack = 0.005f, release = 0.22f)
      canvas.addBandNoise(st, 0.18f, 320f, 1.2f, 0.32f, pan = 0f, attack = 0.004f, release = 0.15f)
    }
    canvas.addRoar(38.9f, 2.0f, baseFreq = 92f, endFreq = 48f, modHz = 22f, gain = 0.58f, pan = 0f)
    canvas.addWhoosh(40.92f, 0.30f, startHz = 400f, endHz = 3200f, gain = 0.42f, pan = -0.3f)
    canvas.addWhoosh(44.28f, 0.28f, startHz = 500f, endHz = 3100f, gain = 0.38f, pan = 0.35f)
    canvas.addWhoosh(47.28f, 0.26f, startHz = 480f, endHz = 3400f, gain = 0.40f, pan = -0.35f)

    // Murat Demir tactical carbine bursts + Taser discharge
    val shotTimes = floatArrayOf(41.1f, 41.35f, 42.3f, 42.55f, 43.7f, 43.95f, 44.2f, 45.2f)
    for ((si, st) in shotTimes.withIndex()) {
      val pan = if (si % 2 == 0) -0.25f else 0.15f
      canvas.addBandNoise(st, 0.24f, 1650f, 1.1f, 0.48f, pan = pan, attack = 0.002f, release = 0.20f)
      canvas.addOsc(st, 0.12f, 220f, 55f, Wave.SAW, 0.34f, pan = pan, attack = 0.002f, release = 0.10f)
    }
    // Electric Taser arc (45.7s)
    canvas.addOsc(45.7f, 0.65f, 240f, 120f, Wave.SQUARE, 0.26f, pan = 0.2f, attack = 0.005f, release = 0.45f)
    canvas.addBandNoise(45.7f, 0.65f, 4400f, 2.4f, 0.34f, pan = 0.2f, attack = 0.004f, release = 0.50f)

    // Escalating 150 BPM war percussion (40.5..49.6s)
    var kT = 40.5f
    var ki = 0
    while (kT < 49.6f) {
      val accent = ki % 4 == 0
      canvas.addOsc(kT, 0.20f, 108f, 30f, Wave.SINE, if (accent) 0.58f else 0.40f, pan = 0f, attack = 0.003f, release = 0.17f)
      if (ki % 2 == 1) {
        canvas.addBandNoise(kT, 0.11f, 2200f, 1.5f, 0.26f, pan = (ki % 3 - 1) * 0.3f, attack = 0.003f, release = 0.09f)
      }
      kT += 0.40f
      ki++
    }

    // Sweeping horror riser into dramatic silence gap (46.0..49.8s)
    canvas.addOsc(46.0f, 3.8f, 110f, 780f, Wave.SAW, 0.24f, pan = 0f, attack = 2.6f, release = 0.05f)
    canvas.addBandNoise(46.5f, 3.3f, 2900f, 1.6f, 0.30f, pan = 0f, attack = 2.4f, release = 0.04f)

    onProgress?.invoke(0.74f)

    // =========================================================================
    // ACT 6 (50..55s): Climactic Jumpscare Lunge -> Power-Cut Blackout
    // =========================================================================
    // 49.8s..50.08s eerie silence drop before impact
    canvas.addOsc(50.05f, 2.8f, 134f, 24f, Wave.SINE, 0.80f, pan = 0f, attack = 0.004f, release = 2.4f)
    canvas.addBandNoise(50.05f, 1.6f, 1850f, 0.9f, 0.58f, pan = 0f, attack = 0.004f, release = 1.4f)
    canvas.addRoar(50.10f, 2.5f, baseFreq = 185f, endFreq = 72f, modHz = 36f, gain = 0.65f, pan = 0f)
    canvas.addOsc(50.15f, 2.0f, 880f, 622f, Wave.SAW, 0.22f, pan = -0.3f, attack = 0.01f, release = 1.7f)
    canvas.addOsc(50.15f, 2.0f, 932f, 659f, Wave.SAW, 0.22f, pan = 0.3f, attack = 0.01f, release = 1.7f)

    // 53.2s..54.9s CRT power-off snap + tinnitus ear ring + glitch zap
    canvas.addOsc(53.2f, 0.16f, 260f, 24f, Wave.SAW, 0.44f, pan = 0f, attack = 0.002f, release = 0.12f)
    canvas.addBandNoise(53.2f, 0.12f, 4600f, 2.5f, 0.32f, pan = 0f, attack = 0.002f, release = 0.09f)
    canvas.addOsc(53.25f, 1.65f, 2650f, 2620f, Wave.SINE, 0.09f, pan = 0f, attack = 0.04f, release = 1.35f)
    canvas.addWhoosh(54.72f, 0.28f, startHz = 300f, endHz = 3600f, gain = 0.44f, pan = 0f)

    // =========================================================================
    // ACT 7 (55..65.5s): Airlock Blast-Gate Opening, Sprint & Helicopter Extraction
    // =========================================================================
    // Pneumatic airlock unlock chime + heavy blast door hydraulic rise (55.0..58.2s)
    canvas.addOsc(55.0f, 1.8f, 118f, 28f, Wave.SINE, 0.72f, pan = 0f, attack = 0.005f, release = 1.5f)
    canvas.addOsc(55.08f, 0.22f, 660f, 990f, Wave.SINE, 0.22f, pan = 0f, attack = 0.005f, release = 0.16f)
    canvas.addBandNoise(55.20f, 2.5f, 520f, 0.9f, 0.34f, pan = 0f, attack = 0.12f, release = 0.9f)
    canvas.addOsc(55.25f, 2.4f, 68f, 145f, Wave.SAW, 0.22f, pan = 0f, attack = 0.15f, release = 0.7f)

    // Sprint footsteps & driving 150 BPM escape pulse (55.4..64.8s)
    var escT = 55.4f
    var escIdx = 0
    while (escT < 64.9f) {
      val accent = escIdx % 2 == 0
      canvas.addOsc(escT, 0.18f, 104f, 32f, Wave.SINE, if (accent) 0.54f else 0.36f, pan = 0f, attack = 0.004f, release = 0.14f)
      canvas.addBandNoise(escT + 0.16f, 0.09f, 1800f, 1.3f, 0.20f, pan = if (escIdx % 2 == 0) -0.35f else 0.35f, attack = 0.004f, release = 0.07f)
      escT += 0.38f
      escIdx++
    }

    // Hangar evacuation sirens & rising helicopter rotor wash (58.0..65.5s)
    var hAlarmT = 56.0f
    while (hAlarmT < 64.0f) {
      canvas.addOsc(hAlarmT, 0.75f, 820f, 560f, Wave.SAW, 0.14f, pan = -0.4f, attack = 0.04f, release = 0.25f)
      hAlarmT += 2.1f
    }
    var rotorT = 58.2f
    while (rotorT < 65.4f) {
      val k = ((rotorT - 58.2f) / 7.2f).coerceIn(0f, 1f)
      val g = 0.14f + k * 0.28f
      canvas.addOsc(rotorT, 0.055f, 64f, 40f, Wave.TRI, g * 1.25f, pan = sin(rotorT * 2.2f) * 0.35f, attack = 0.003f, release = 0.045f)
      canvas.addBandNoise(rotorT, 0.048f, 420f + k * 340f, 1.1f, g * 0.85f, pan = sin(rotorT * 2.2f) * 0.35f, attack = 0.003f, release = 0.038f)
      rotorT += 0.072f
    }

    // Covering carbine shots in Act 7b (61.4s, 62.2s) + whip transition to Helipad (64.25s)
    canvas.addBandNoise(61.40f, 0.22f, 1720f, 1.2f, 0.44f, pan = -0.22f, attack = 0.002f, release = 0.18f)
    canvas.addOsc(61.40f, 0.12f, 210f, 52f, Wave.SAW, 0.30f, pan = -0.22f, attack = 0.002f, release = 0.09f)
    canvas.addBandNoise(62.20f, 0.22f, 1720f, 1.2f, 0.44f, pan = 0.20f, attack = 0.002f, release = 0.18f)
    canvas.addOsc(62.20f, 0.12f, 210f, 52f, Wave.SAW, 0.30f, pan = 0.20f, attack = 0.002f, release = 0.09f)
    canvas.addWhoosh(64.25f, 0.38f, startHz = 280f, endHz = 3400f, gain = 0.46f, pan = 0f)

    // =========================================================================
    // ACT 7c (64.6..71.5s): Helicopter Turbine Spool-Up, Liftoff & Banking Departure
    // =========================================================================
    // Twin-turbine jet whine spooling up from pad idle to climb thrust
    canvas.addOsc(64.60f, 6.80f, 155f, 440f, Wave.SAW, 0.14f, pan = -0.12f, attack = 0.45f, release = 1.6f)
    canvas.addOsc(64.60f, 6.80f, 310f, 880f, Wave.SINE, 0.09f, pan = 0.12f, attack = 0.60f, release = 1.6f)
    // Liftoff ground-effect bass surge (66.3s) + banking flyover air-rush (68.2..71.4s)
    canvas.addOsc(66.30f, 2.2f, 92f, 34f, Wave.SINE, 0.66f, pan = 0f, attack = 0.18f, release = 1.6f)
    canvas.addWhoosh(68.20f, 2.9f, startHz = 220f, endHz = 1650f, gain = 0.42f, pan = -0.25f)

    // Heavy 4-blade helicopter rotor chop panning across sky as chopper climbs away
    var flyRotorT = 65.40f
    while (flyRotorT < 71.45f) {
      val k = ((flyRotorT - 65.40f) / 6.05f).coerceIn(0f, 1f)
      val chopGain = if (k < 0.72f) 0.26f + k * 0.16f else 0.38f * (1f - (k - 0.72f) / 0.28f)
      val chopPan = (-0.15f - 0.40f * k) + sin(flyRotorT * 3.1f) * 0.18f
      canvas.addOsc(flyRotorT, 0.052f, 66f - k * 14f, 36f, Wave.TRI, chopGain * 1.25f, pan = chopPan, attack = 0.003f, release = 0.042f)
      canvas.addBandNoise(flyRotorT, 0.046f, 480f - k * 160f, 1.0f, chopGain * 0.90f, pan = chopPan, attack = 0.003f, release = 0.036f)
      flyRotorT += 0.062f
    }

    // Whip transition into Act 8 Logo Slam (71.15s)
    canvas.addWhoosh(71.10f, 0.42f, startHz = 280f, endHz = 3600f, gain = 0.48f, pan = 0f)

    // =========================================================================
    // ACT 8 (71.5..78.0s): Title Card Slam & Dark Harmonic Resolve
    // =========================================================================
    canvas.addOsc(71.5f, 3.8f, 114f, 26f, Wave.SINE, 0.76f, pan = 0f, attack = 0.006f, release = 3.4f)
    canvas.addBandNoise(71.5f, 1.1f, 650f, 0.8f, 0.38f, pan = 0f, attack = 0.004f, release = 0.95f)
    canvas.addOsc(71.55f, 5.4f, 73.4f, 73.4f, Wave.SINE, 0.24f, pan = -0.25f, attack = 0.2f, release = 2.0f)
    canvas.addOsc(71.55f, 5.4f, 110.0f, 110.0f, Wave.TRI, 0.15f, pan = 0.25f, attack = 0.3f, release = 2.1f)
    canvas.addOsc(71.7f, 5.2f, 174.6f, 173.8f, Wave.SINE, 0.10f, pan = -0.4f, attack = 0.5f, release = 2.0f)
    canvas.addHeartbeat(73.4f, gain = 0.36f)
    canvas.addHeartbeat(75.3f, gain = 0.26f)

    onProgress?.invoke(0.86f)

    // Bunker concrete multi-tap echo + soft-knee master limiter + click-free outro fade
    addBunkerReverb(bufL, bufR, SAMPLE_RATE)
    onProgress?.invoke(0.95f)

    val outPcm = ShortArray(TOTAL_FRAMES * CHANNELS)
    val fadeSamples = (SAMPLE_RATE * 0.35f).toInt()
    val fadeStart = TOTAL_FRAMES - fadeSamples
    for (i in 0 until TOTAL_FRAMES) {
      var l = bufL[i]
      var r = bufR[i]
      if (i >= fadeStart) {
        val k = (TOTAL_FRAMES - i).toFloat() / fadeSamples
        l *= k
        r *= k
      }
      val limL = tanh((l * 0.92f).toDouble()).toFloat()
      val limR = tanh((r * 0.92f).toDouble()).toFloat()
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
    ) {
      val s0 = (startSec * sampleRate).toInt().coerceIn(0, TOTAL_FRAMES - 1)
      val len = (durSec * sampleRate).toInt().coerceAtLeast(1)
      val s1 = min(TOTAL_FRAMES, s0 + len)
      val panClamped = pan.coerceIn(-1f, 1f)
      val gL = gain * sqrt((1f - panClamped) * 0.5f)
      val gR = gain * sqrt((1f + panClamped) * 0.5f)

      val w0 = TWO_PI * centerHz / sampleRate
      val alpha = sin(w0) / (2f * q.coerceAtLeast(0.4f))
      val cosW = cos(w0)
      val a0 = 1f + alpha
      val b0 = alpha / a0
      val b2 = -alpha / a0
      val a1 = (-2f * cosW) / a0
      val a2 = (1f - alpha) / a0

      var x1 = 0f; var x2 = 0f
      var y1 = 0f; var y2 = 0f
      for (i in s0 until s1) {
        val t = (i - s0).toFloat() / sampleRate
        val white = rng.nextFloat() * 2f - 1f
        val y = b0 * white + b2 * x2 - a1 * y1 - a2 * y2
        x2 = x1; x1 = white
        y2 = y1; y1 = y
        val v = y * envAt(t, durSec, attack, release)
        bufL[i] += v * gL
        bufR[i] += v * gR
      }
    }

    fun addHeartbeat(startSec: Float, gain: Float) {
      addOsc(startSec, 0.16f, 68f, 30f, Wave.SINE, gain, pan = 0f, attack = 0.008f, release = 0.12f)
      addOsc(startSec + 0.19f, 0.15f, 58f, 26f, Wave.SINE, gain * 0.72f, pan = 0f, attack = 0.008f, release = 0.11f)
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
        val f = min(0.85f, TWO_PI * hz / sampleRate)
        val white = rng.nextFloat() * 2f - 1f
        lp += f * bp
        val hp = white - lp - 0.55f * bp
        bp += f * hp
        val env = envAt(t, durSec, durSec * 0.65f, durSec * 0.22f)
        val v = bp * env
        bufL[i] += v * gL
        bufR[i] += v * gR
      }
    }

    fun addRoar(
      startSec: Float,
      durSec: Float,
      baseFreq: Float,
      endFreq: Float,
      modHz: Float,
      gain: Float,
      pan: Float,
    ) {
      val s0 = (startSec * sampleRate).toInt().coerceIn(0, TOTAL_FRAMES - 1)
      val len = (durSec * sampleRate).toInt().coerceAtLeast(1)
      val s1 = min(TOTAL_FRAMES, s0 + len)
      val panClamped = pan.coerceIn(-1f, 1f)
      val gL = gain * sqrt((1f - panClamped) * 0.5f)
      val gR = gain * sqrt((1f + panClamped) * 0.5f)

      var phase = 0.0
      var lp = 0f
      val invSr = 1.0 / sampleRate
      for (i in s0 until s1) {
        val local = i - s0
        val u = local.toFloat() / len
        val t = local.toFloat() / sampleRate
        val f = baseFreq + (endFreq - baseFreq) * u + sin(t * modHz * TWO_PI) * (baseFreq * 0.12f)
        phase += f * invSr
        val frac = (phase - phase.toLong()).toFloat()
        val raw = (2f * frac - 1f) * 0.65f + (rng.nextFloat() * 2f - 1f) * 0.35f
        lp += (raw - lp) * 0.22f
        val env = envAt(t, durSec, 0.09f, durSec * 0.45f)
        val v = tanh((lp * 1.8f).toDouble()).toFloat() * env
        bufL[i] += v * gL
        bufR[i] += v * gR
      }
    }
  }

  private fun addBunkerReverb(bufL: FloatArray, bufR: FloatArray, sampleRate: Int) {
    val d1 = (sampleRate * 0.043f).toInt()
    val d2 = (sampleRate * 0.079f).toInt()
    val d3 = (sampleRate * 0.127f).toInt()
    val d4 = (sampleRate * 0.181f).toInt()
    for (i in d4 until TOTAL_FRAMES) {
      val wetL = bufL[i - d1] * 0.16f + bufR[i - d2] * 0.12f + bufL[i - d3] * 0.09f + bufR[i - d4] * 0.06f
      val wetR = bufR[i - d1] * 0.16f + bufL[i - d2] * 0.12f + bufR[i - d3] * 0.09f + bufL[i - d4] * 0.06f
      bufL[i] += wetL * 0.55f
      bufR[i] += wetR * 0.55f
    }
  }
}

/**
 * Sample-accurate streaming AudioTrack player backed by the synthesized 60s stereo ShortArray.
 * Supports instant play, pause, mute, and scrubbing with zero allocation glitches.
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
