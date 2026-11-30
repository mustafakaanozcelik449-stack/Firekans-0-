package com.example.gles.audio

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import com.example.model.AudioQualityMode
import java.util.Locale

/**
 * Pure Android Turkish Text-To-Speech speaker for scientists, security staff,
 * companion callouts, and command center radio lines.
 */
class NativeNpcSpeaker(context: Context) {

  private val appContext = context.applicationContext
  private var tts: TextToSpeech? = null
  @Volatile private var ready = false
  private var pendingSpeech: Pair<String, String>? = null

  @Volatile var audioMode: AudioQualityMode = AudioQualityMode.FULL
  @Volatile var masterVolume: Float = 1.0f

  fun ensureInitialized() {
    if (tts != null) return
    runCatching {
      tts = TextToSpeech(appContext) { status ->
        if (status == TextToSpeech.SUCCESS) {
          val engine = tts ?: return@TextToSpeech
          val tr = Locale("tr", "TR")
          val res = engine.setLanguage(tr)
          if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
            engine.setLanguage(Locale.getDefault())
          }
          ready = true
          pendingSpeech?.let { (speaker, line) ->
            pendingSpeech = null
            speak(speaker, line)
          }
        }
      }
    }
  }

  fun updateSettings(audioMode: AudioQualityMode, masterVolume: Float) {
    this.audioMode = audioMode
    this.masterVolume = masterVolume.coerceIn(0f, 1f)
    if (audioMode == AudioQualityMode.MUTE || this.masterVolume <= 0.01f) {
      stop()
    }
  }

  /**
   * Speaks a Turkish dialogue line with character-specific pitch and rate.
   * Returns true if native Android TTS was ready and queued the speech.
   */
  fun speak(speakerKey: String, rawText: String): Boolean {
    val clean = rawText.trim()
    if (clean.isEmpty()) return false
    if (audioMode == AudioQualityMode.MUTE || masterVolume <= 0.01f) {
      stop()
      return false
    }
    ensureInitialized()
    val engine = tts ?: return false
    if (!ready) {
      pendingSpeech = speakerKey to clean
      return false
    }
    val key = speakerKey.lowercase(Locale.ROOT)
    val (pitch, rate) = when {
      key.contains("selin") -> 1.18f to 1.00f
      key.contains("zeynep") || key.contains("deniz") -> 1.11f to 1.05f
      key.contains("murat") || key.contains("demir") -> 0.78f to 0.95f
      key.contains("kerem") -> 0.90f to 0.86f
      key.contains("command") || key.contains("komuta") -> 0.84f to 1.02f
      else -> 0.96f to 1.00f
    }
    val ok = runCatching {
      engine.setPitch(pitch)
      engine.setSpeechRate(rate)
      val params = Bundle().apply {
        putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, masterVolume.coerceIn(0.05f, 1.0f))
      }
      engine.speak(clean, TextToSpeech.QUEUE_FLUSH, params, "npc_${System.currentTimeMillis()}")
    }.isSuccess
    return ok
  }

  fun stop() {
    pendingSpeech = null
    runCatching { tts?.stop() }
  }

  fun shutdown() {
    pendingSpeech = null
    runCatching {
      tts?.stop()
      tts?.shutdown()
    }
    tts = null
    ready = false
  }
}
