package com.example.gles.audio

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlin.math.roundToInt

/**
 * High-detail tactile vibration feedback engine for horror tension, footsteps by surface,
 * monster proximity pulses, grab struggles, door interactions, and cinematics.
 */
class NativeHapticEngine(context: Context) {

  private val vibrator: Vibrator? =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      val mgr = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
      mgr?.defaultVibrator
    } else {
      @Suppress("DEPRECATION")
      context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

  @Volatile var enabled: Boolean = true
  @Volatile var performanceMode: Boolean = false
  @Volatile var userIntensity: Float = 1.0f

  fun updateSettings(enabled: Boolean, userIntensity: Float, performanceMode: Boolean) {
    this.enabled = enabled
    this.userIntensity = userIntensity.coerceIn(0.25f, 1.5f)
    this.performanceMode = performanceMode
  }

  fun trigger(type: String, intensityScale: Float = 1.0f) {
    if (!enabled || performanceMode) return
    val vib = vibrator ?: return
    runCatching {
      if (!vib.hasVibrator()) return

      val uScale = userIntensity.coerceIn(0.25f, 1.5f)
      val eScale = intensityScale.coerceIn(0.15f, 1.4f)
      fun amp(base: Int): Int = (base * uScale * eScale).roundToInt().coerceIn(8, 255)

      if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
        @Suppress("DEPRECATION")
        vib.vibrate((24f * eScale).roundToInt().coerceIn(10, 80).toLong())
        return
      }

      val effect = runCatching {
        when (type) {
          "proximity_pulse" -> {
            if (eScale >= 0.52f) {
              VibrationEffect.createWaveform(longArrayOf(0, 32, 68, 24), intArrayOf(0, amp(190), 0, amp(135)), -1)
            } else {
              VibrationEffect.createOneShot(28, amp(140))
            }
          }
          "puddle_step" ->
            VibrationEffect.createWaveform(longArrayOf(0, 18, 28, 16), intArrayOf(0, amp(105), 0, amp(65)), -1)
          "metal_step" ->
            VibrationEffect.createWaveform(longArrayOf(0, 14, 20, 10), intArrayOf(0, amp(130), 0, amp(75)), -1)
          "tile_step" ->
            VibrationEffect.createOneShot(11, amp(68))
          "concrete_step" ->
            VibrationEffect.createOneShot(14, amp(72))
          "heavy_stomp" ->
            VibrationEffect.createWaveform(longArrayOf(0, 52, 28, 36), intArrayOf(0, amp(220), 0, amp(135)), -1)
          "crawler_skitter" ->
            VibrationEffect.createWaveform(longArrayOf(0, 10, 18, 10, 18, 10), intArrayOf(0, amp(65), 0, amp(75), 0, amp(85)), -1)
          "door_reach" ->
            VibrationEffect.createOneShot(18, amp(145))
          "door_swing" ->
            VibrationEffect.createWaveform(longArrayOf(0, 38, 28, 52), intArrayOf(0, amp(120), 0, amp(155)), -1)
          "door_locked" ->
            VibrationEffect.createWaveform(longArrayOf(0, 42, 34, 62), intArrayOf(0, amp(205), 0, amp(235)), -1)
          "taser_shock" ->
            VibrationEffect.createWaveform(longArrayOf(0, 24, 16, 24, 16, 38, 18, 55), intArrayOf(0, amp(230), 0, amp(195), 0, amp(245), 0, amp(255)), -1)
          "companion_shot" ->
            VibrationEffect.createOneShot(16, amp(115))
          "sacrifice_blast" ->
            VibrationEffect.createWaveform(longArrayOf(0, 90, 35, 180, 45, 95), intArrayOf(0, amp(200), 0, amp(255), 0, amp(140)), -1)
          "flare_bounce" ->
            VibrationEffect.createOneShot(18, amp(105))
          "low_battery_tick" ->
            VibrationEffect.createOneShot(12, amp(78))
          "grab_struggle" ->
            VibrationEffect.createWaveform(longArrayOf(0, 85, 35, 110, 32, 125, 40, 90), intArrayOf(0, amp(225), 0, amp(245), 0, amp(255), 0, amp(200)), -1)
          "grab_bite" ->
            VibrationEffect.createWaveform(longArrayOf(0, 155, 38, 255, 48, 135), intArrayOf(0, amp(255), 0, amp(255), 0, amp(195)), -1)
          "cutscene_rumble", "pod_crash" ->
            VibrationEffect.createWaveform(longArrayOf(0, 75, 28, 130, 36, 85), intArrayOf(0, amp(165), 0, amp(215), 0, amp(135)), -1)
          "cable_snap" ->
            VibrationEffect.createWaveform(longArrayOf(0, 26, 22, 48), intArrayOf(0, amp(210), 0, amp(165)), -1)
          "jumpscare" ->
            VibrationEffect.createWaveform(longArrayOf(0, 140, 50, 220), intArrayOf(0, amp(255), 0, amp(255)), -1)
          "heartbeat" ->
            VibrationEffect.createWaveform(longArrayOf(0, 36, 90, 26), intArrayOf(0, amp(135), 0, amp(92)), -1)
          "pickup" ->
            VibrationEffect.createOneShot(25, amp(155))
          else ->
            VibrationEffect.createOneShot(28, amp(125))
        }
      }.getOrElse {
        VibrationEffect.createOneShot(24L, VibrationEffect.DEFAULT_AMPLITUDE)
      }
      vib.vibrate(effect)
    }
  }
}
