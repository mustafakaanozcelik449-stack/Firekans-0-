package com.example.gles.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.util.Log
import android.util.LruCache
import com.example.model.AudioQualityMode
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.InlineDataPart
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.SpeechConfig
import com.google.firebase.ai.type.Voice
import com.google.firebase.ai.type.generationConfig
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tanh
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

private const val SPEAKER_TAG = "NativeNpcSpeaker"
private const val TTS_MODEL_NAME = "gemini-3.1-flash-tts-preview"
private const val NEURAL_TTS_TIMEOUT_MS = 10_000L

private data class DecodedSpeech(
  val sampleRate: Int,
  val samples: ShortArray,
)

private enum class CharacterVoiceProfile(
  val geminiVoice: String,
  val isRadio: Boolean,
  val fallbackPitch: Float,
  val fallbackRate: Float,
) {
  SELIN("Kore", isRadio = false, fallbackPitch = 1.03f, fallbackRate = 0.96f),
  ZEYNEP("Aoede", isRadio = false, fallbackPitch = 1.01f, fallbackRate = 0.99f),
  MURAT("Fenrir", isRadio = false, fallbackPitch = 0.93f, fallbackRate = 0.95f),
  KEREM("Orus", isRadio = false, fallbackPitch = 0.96f, fallbackRate = 0.92f),
  COMMAND("Charon", isRadio = true, fallbackPitch = 0.94f, fallbackRate = 0.98f),
  DEFAULT("Puck", isRadio = false, fallbackPitch = 0.98f, fallbackRate = 0.97f),
}

/**
 * Neural Turkish character speech engine powered by bundled asset WAVs + permanent on-device
 * Firebase AI Logic neural voice bank (`filesDir/neural_voices_v2`) + acoustic-filtered offline TTS fallback.
 */
class NativeNpcSpeaker(context: Context) {

  private val appContext = context.applicationContext
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val permanentDir = File(appContext.filesDir, "neural_voices_v2").apply { mkdirs() }
  private val legacyCacheDir = File(appContext.cacheDir, "neural_tts_v1")
  private val memoryCache = LruCache<String, DecodedSpeech>(48)
  private val modelsByVoice = HashMap<String, GenerativeModel>()
  private val modelLock = Any()

  private var fallbackTts: TextToSpeech? = null
  @Volatile private var fallbackReady = false
  @Volatile private var prewarmStarted = false

  private val utteranceCounter = AtomicLong(0L)
  private var activeJob: Job? = null
  private val audioTrackLock = Any()
  private var activeTrack: AudioTrack? = null
  private val trackStopped = AtomicBoolean(false)

  @Volatile var audioMode: AudioQualityMode = AudioQualityMode.FULL
  @Volatile var masterVolume: Float = 1.0f

  @OptIn(com.google.firebase.ai.type.PublicPreviewAPI::class)
  private fun getOrCreateModel(voiceName: String): GenerativeModel =
    synchronized(modelLock) {
      modelsByVoice.getOrPut(voiceName) {
        Firebase.ai.generativeModel(
          modelName = TTS_MODEL_NAME,
          generationConfig = generationConfig {
            responseModalities = listOf(ResponseModality.AUDIO)
            speechConfig = SpeechConfig(
              voice = Voice(voiceName),
              languageCode = "tr-TR",
            )
          },
        )
      }
    }

  fun ensureInitialized() {
    initFallbackTtsIfNeeded()
    if (!prewarmStarted) {
      prewarmStarted = true
      scope.launch {
        prewarmOpeningLines()
      }
    }
  }

  private fun initFallbackTtsIfNeeded() {
    if (fallbackTts != null) return
    runCatching {
      fallbackTts = TextToSpeech(appContext) { status ->
        if (status == TextToSpeech.SUCCESS) {
          val engine = fallbackTts ?: return@TextToSpeech
          val tr = Locale.forLanguageTag("tr-TR")
          val res = engine.setLanguage(tr)
          if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
            engine.setLanguage(Locale.getDefault())
          }
          // Pick best available local/network Turkish voice to minimize metallic synthesis
          runCatching {
            val bestTrVoice = engine.voices
              ?.filter { it.locale.language.equals("tr", ignoreCase = true) }
              ?.sortedWith(
                compareByDescending<android.speech.tts.Voice> { !it.isNetworkConnectionRequired }
                  .thenByDescending { it.quality },
              )
              ?.firstOrNull()
            if (bestTrVoice != null) {
              engine.voice = bestTrVoice
            }
          }
          fallbackReady = true
        }
      }
    }
  }

  private suspend fun prewarmOpeningLines() {
    if (runCatching { com.google.firebase.FirebaseApp.getApps(appContext).isEmpty() }.getOrDefault(true)) {
      return
    }
    val storyLines = listOf(
      "komuta" to "Karantina istasyonuna iniş başlatıldı. Şaft basıncı kritik.",
      "komuta" to "Kablo gerilimi koptu! Acil frenler devrede — tutun!",
      "selin" to "Operatör! Sonunda kendine geldin... Nefes al, benim adım Dr. Selin. İstasyon tam bir karantina çöküşünde!",
      "selin" to "Dört mutasyonlu varlık serbest: Ses taklitçisi Yankı-01, kör çığlıkçı Gölge-04, ışıktan kaçan Sürüngen-07 ve zırhlı Nöbetçi-09.",
      "selin" to "Hemen doğudaki Karantina Koğuşu’ndan Seviye-1 Mavi Kartı bul, ardından Morg’da Kırmızı Kartı alıp Jeneratör’e güç ver!",
      "selin" to "Seninle geliyorum Operatör! Biyo-işaret tabancam yaratıkları geri püskürtür.",
      "selin" to "Yanındayım, sigortaları ararken sırtını koruyacağım!",
      "selin" to "Kaç Operatör! Biyo-şarjı maksimuma çektim — onu burada ben oyalıyorum, kapıyı mutlaka aç!",
      "kerem" to "Öhö... Operatör, bacağım incindi ama şalterler hâlâ çalışıyor. İstersen seni kısa süre fişek tabancamla koruyabilirim.",
      "kerem" to "Al bu 2 İşaret Fişeğini ve yedek pili — özellikle yeşil Sürüngen-07 üzerine fişek atarsan panikleyip geri çekilir!",
      "kerem" to "Fenerindeki UV modunu açmayı unutma; duvarlardaki fosforlu yazılar kartların ve şifrenin yerini işaret ediyor.",
      "kerem" to "Ayağım aksasa da hâlâ ateş edebiliyorum — arkanda duracağım!",
      "kerem" to "Fişek hazır! Yaklaşan olursa gözünü kör ederim!",
      "kerem" to "Bacağım artık taşımıyor... Kaç Operatör! Son fişek paketini patlatıyorum, durma koş!",
      "murat" to "Tıbbi Laboratuvar’a sağ ulaşabilmene sevindim Operatör. Bütün devriye timim koridorlarda parçalandı.",
      "murat" to "Ağır zırhlı Nöbetçi-09 açık kapıları tek darbede itip geçebiliyor; kapıları kapatıp arkanda bırakmaya çalış.",
      "murat" to "Sana cephaneliğimden +2 Şok Bataryası ve 1 Acil İlaç Çantası veriyorum. Şimdi karabina ile koridoru temizlemene yardım edeceğim!",
      "murat" to "Karabina dolu! Önünü ben açıyorum Operatör, devam et!",
      "murat" to "Hedef menzilde! Şok mermisiyle yavaşlatıyorum!",
      "murat" to "Şarjör bitti ama bunu bırakmam! Çekil Operatör, tüm şok kapsüllerini ateşliyorum — tahliyeyi tamamla!",
      "zeynep" to "Sessiz ol Operatör... Sunucu kabloları koptu ama yedek kara kutu belleğinden şifre bloklarını kurtardım.",
      "zeynep" to "Jeneratör Holü’ne 3 sigortayı taktığın an ortadaki Ana Sunucu Terminali’ni başlatabilirsin. Ama sirenler hepsini çekecek!",
      "zeynep" to "Veri padimdeki şifre parçasını sana aktarıyorum. EMP bozucumu aldım, çıkışa kadar yolunu koruyacağım!",
      "zeynep" to "EMP bozucu aktif! Yaratıkların sinir ağını kesiyorum!",
      "zeynep" to "Frekans kilitlendi, atış yapıyorum — sakın durma!",
      "zeynep" to "EMP çekirdeği aşırı yüklendi! Geri çekil Operatör — dalgayı üstüme çekiyorum, kendini kurtar!",
      "onur" to "Silah odası kapısını kilitledim... Nöbetçi duvarı delecek gibi vuruyor!",
      "onur" to "Çantamdaki şok kartuşuyla yedek pili bıraktım. Kim bulursa... Sunucu odasını uyandırın.",
    )
    for ((speaker, line) in storyLines) {
      val profile = resolveProfile(speaker)
      val key = cacheKey(profile, line)
      if (loadFromCaches(key) != null) continue
      runCatching {
        synthesizeNeuralAndCache(profile, line, key)
      }
      delay(180L)
    }
  }

  fun updateSettings(audioMode: AudioQualityMode, masterVolume: Float) {
    this.audioMode = audioMode
    this.masterVolume = masterVolume.coerceIn(0f, 1f)
    if (audioMode == AudioQualityMode.MUTE || this.masterVolume <= 0.01f) {
      stop()
    } else {
      synchronized(audioTrackLock) {
        runCatching { activeTrack?.setVolume(effectiveVoiceVolume()) }
      }
    }
  }

  private fun effectiveVoiceVolume(): Float =
    (masterVolume * 1.0f).coerceIn(0.05f, 1.0f)

  /**
   * Speaks a Turkish dialogue line using Firebase AI Logic neural TTS (`gemini-3.1-flash-tts-preview`)
   * with immediate cache hit playback and graceful high-quality fallback when offline.
   */
  fun speak(speakerKey: String, rawText: String): Boolean {
    val clean = rawText.trim()
    if (clean.isEmpty()) return false
    if (audioMode == AudioQualityMode.MUTE || masterVolume <= 0.01f) {
      stop()
      return false
    }
    ensureInitialized()

    val profile = resolveProfile(speakerKey)
    val key = cacheKey(profile, clean)
    val myId = utteranceCounter.incrementAndGet()

    stopAudioOnly()

    val cached = loadFromCaches(key)
    if (cached != null) {
      activeJob = scope.launch {
        if (utteranceCounter.get() == myId) {
          playDecodedSpeech(cached, myId)
        }
      }
      return true
    }

    activeJob = scope.launch {
      val neural = try {
        synthesizeNeuralAndCache(profile, clean, key)
      } catch (ce: CancellationException) {
        throw ce
      } catch (e: TimeoutCancellationException) {
        Log.w(SPEAKER_TAG, "Neural TTS timed out; using fallback TTS", e)
        null
      } catch (e: Exception) {
        Log.w(SPEAKER_TAG, "Neural TTS failed (${e.javaClass.simpleName}); using fallback TTS", e)
        null
      }

      if (utteranceCounter.get() != myId) return@launch

      if (neural != null) {
        playDecodedSpeech(neural, myId)
      } else {
        speakWithFallbackTts(profile, clean, myId)
      }
    }
    return true
  }

  private suspend fun synthesizeNeuralAndCache(
    profile: CharacterVoiceProfile,
    text: String,
    cacheKey: String,
  ): DecodedSpeech? {
    val model = getOrCreateModel(profile.geminiVoice)
    val response = withTimeout(NEURAL_TTS_TIMEOUT_MS) {
      model.generateContent(text)
    }
    val audioPart = response.candidates
      .firstOrNull()
      ?.content
      ?.parts
      ?.filterIsInstance<InlineDataPart>()
      ?.firstOrNull()
      ?: return null

    val bytes = audioPart.inlineData
    if (bytes.size < 64) return null

    val decoded = decodeAudioPayload(bytes, audioPart.mimeType, profile.isRadio) ?: return null
    saveToCaches(cacheKey, decoded)
    return decoded
  }

  private fun decodeAudioPayload(
    bytes: ByteArray,
    mimeType: String,
    isRadio: Boolean,
  ): DecodedSpeech? {
    val parsed: DecodedSpeech = if (
      bytes.size >= 44 &&
      bytes[0] == 'R'.code.toByte() &&
      bytes[1] == 'I'.code.toByte() &&
      bytes[2] == 'F'.code.toByte() &&
      bytes[3] == 'F'.code.toByte()
    ) {
      parseWavBytes(bytes) ?: return null
    } else {
      val rate = extractRateFromMime(mimeType) ?: 24_000
      val count = bytes.size / 2
      if (count <= 0) return null
      val pcm = ShortArray(count)
      ByteBuffer.wrap(bytes, 0, count * 2)
        .order(ByteOrder.LITTLE_ENDIAN)
        .asShortBuffer()
        .get(pcm)
      DecodedSpeech(rate, pcm)
    }

    val processed = applyVocalPresenceAndEq(parsed.samples, parsed.sampleRate, isRadio)
    return DecodedSpeech(parsed.sampleRate, processed)
  }

  private fun extractRateFromMime(mimeType: String): Int? {
    val match = Regex("rate=(\\d+)").find(mimeType.lowercase(Locale.ROOT)) ?: return null
    return match.groupValues.getOrNull(1)?.toIntOrNull()?.coerceIn(8_000, 96_000)
  }

  private fun parseWavBytes(bytes: ByteArray): DecodedSpeech? {
    var sampleRate = 24_000
    var channels = 1
    var bitsPerSample = 16
    var pos = 12
    while (pos + 8 <= bytes.size) {
      val id = String(bytes, pos, 4, Charsets.US_ASCII)
      val size = (bytes[pos + 4].toInt() and 0xFF) or
        ((bytes[pos + 5].toInt() and 0xFF) shl 8) or
        ((bytes[pos + 6].toInt() and 0xFF) shl 16) or
        ((bytes[pos + 7].toInt() and 0xFF) shl 24)
      pos += 8
      if (id == "fmt " && size >= 16 && pos + 16 <= bytes.size) {
        val bb = ByteBuffer.wrap(bytes, pos, 16).order(ByteOrder.LITTLE_ENDIAN)
        bb.short // format
        channels = bb.short.toInt().coerceAtLeast(1)
        sampleRate = bb.int.coerceIn(8_000, 96_000)
        bb.int // byteRate
        bb.short // blockAlign
        bitsPerSample = bb.short.toInt().coerceAtLeast(8)
      } else if (id == "data") {
        if (bitsPerSample != 16) return null
        val byteLen = size.coerceIn(0, bytes.size - pos)
        val totalSamples = byteLen / 2
        val raw = ShortArray(totalSamples)
        ByteBuffer.wrap(bytes, pos, totalSamples * 2)
          .order(ByteOrder.LITTLE_ENDIAN)
          .asShortBuffer()
          .get(raw)
        val mono = if (channels == 1) {
          raw
        } else {
          val frames = totalSamples / channels
          ShortArray(frames) { f ->
            var sum = 0
            for (ch in 0 until channels) {
              sum += raw[f * channels + ch].toInt()
            }
            (sum / channels).coerceIn(-32767, 32767).toShort()
          }
        }
        return DecodedSpeech(sampleRate, mono)
      }
      pos += size + (size and 1)
    }
    return null
  }

  /**
   * Adds subtle realistic room presence for in-person NPCs or clean tactical UHF radio
   * bandpass + compression + squelch tail for command/headset comms.
   */
  private fun applyVocalPresenceAndEq(
    input: ShortArray,
    sampleRate: Int,
    isRadio: Boolean,
  ): ShortArray {
    val n = input.size
    val work = FloatArray(n)
    val inv = 1f / 32768f

    if (isRadio) {
      // Tactical UHF comms bandpass (300Hz HP + 3300Hz LP) + warm compression
      val twoPi = (2.0 * PI).toFloat()
      val hpW = twoPi * 290f / sampleRate
      val hpCos = cos(hpW)
      val hpAlpha = sin(hpW) / 1.414f
      val hpA0 = 1f + hpAlpha
      val hpB0 = ((1f + hpCos) * 0.5f) / hpA0
      val hpB1 = -(1f + hpCos) / hpA0
      val hpB2 = hpB0
      val hpA1 = (-2f * hpCos) / hpA0
      val hpA2 = (1f - hpAlpha) / hpA0

      val lpW = twoPi * 3350f / sampleRate
      val lpCos = cos(lpW)
      val lpAlpha = sin(lpW) / 1.414f
      val lpA0 = 1f + lpAlpha
      val lpB0 = ((1f - lpCos) * 0.5f) / lpA0
      val lpB1 = (1f - lpCos) / lpA0
      val lpB2 = lpB0
      val lpA1 = (-2f * lpCos) / lpA0
      val lpA2 = (1f - lpAlpha) / lpA0

      var hx1 = 0f; var hx2 = 0f; var hy1 = 0f; var hy2 = 0f
      var lx1 = 0f; var lx2 = 0f; var ly1 = 0f; var ly2 = 0f
      var seed = 0x51A7BEEFL
      for (i in 0 until n) {
        val s = input[i] * inv
        val hy = hpB0 * s + hpB1 * hx1 + hpB2 * hx2 - hpA1 * hy1 - hpA2 * hy2
        hx2 = hx1; hx1 = s; hy2 = hy1; hy1 = hy
        val ly = lpB0 * hy + lpB1 * lx1 + lpB2 * lx2 - lpA1 * ly1 - lpA2 * ly2
        lx2 = lx1; lx1 = hy; ly2 = ly1; ly1 = ly
        seed = (seed * 1664525L + 1013904223L) and 0xFFFFFFFFL
        val hiss = (((seed ushr 16).toInt() / 32768f) - 1f) * 0.0045f
        work[i] = tanh(((ly + hiss) * 1.42f).toDouble()).toFloat()
      }
    } else {
      // Natural warm bunker early reflection (very light ~7% wet so voice stays crystal clear)
      val d1 = (sampleRate * 0.011f).toInt().coerceAtLeast(1)
      val d2 = (sampleRate * 0.023f).toInt().coerceAtLeast(1)
      var peak = 0.01f
      for (i in 0 until n) {
        val dry = input[i] * inv
        val e1 = if (i >= d1) input[i - d1] * inv else 0f
        val e2 = if (i >= d2) input[i - d2] * inv else 0f
        val v = dry + (e1 * 0.055f + e2 * 0.032f)
        work[i] = v
        val a = kotlin.math.abs(v)
        if (a > peak) peak = a
      }
      val norm = min(1.18f, 0.92f / peak)
      for (i in 0 until n) {
        work[i] = tanh((work[i] * norm).toDouble()).toFloat()
      }
    }

    val out = ShortArray(n)
    val fade = min((sampleRate * 0.008f).toInt(), n / 8).coerceAtLeast(1)
    for (i in 0 until n) {
      var env = 1f
      if (i < fade) env = i.toFloat() / fade
      val rem = n - 1 - i
      if (rem < fade) env = min(env, rem.toFloat() / fade)
      out[i] = (work[i] * env * 32767f).toInt().coerceIn(-32767, 32767).toShort()
    }
    return out
  }

  private fun playDecodedSpeech(speech: DecodedSpeech, myId: Long) {
    val sr = speech.sampleRate.coerceIn(8_000, 96_000)
    val minBuf = AudioTrack.getMinBufferSize(
      sr,
      AudioFormat.CHANNEL_OUT_MONO,
      AudioFormat.ENCODING_PCM_16BIT,
    ).coerceAtLeast(2048)

    val track = runCatching {
      AudioTrack.Builder()
        .setAudioAttributes(
          AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build(),
        )
        .setAudioFormat(
          AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(sr)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build(),
        )
        .setTransferMode(AudioTrack.MODE_STREAM)
        .setBufferSizeInBytes(minBuf * 2)
        .build()
    }.getOrNull() ?: return

    trackStopped.set(false)
    synchronized(audioTrackLock) {
      activeTrack?.let { prev ->
        runCatching {
          prev.pause()
          prev.flush()
          prev.release()
        }
      }
      activeTrack = track
    }

    runCatching {
      track.setVolume(effectiveVoiceVolume())
      track.play()
      val samples = speech.samples
      var offset = 0
      val chunk = 1024
      while (offset < samples.size && !trackStopped.get() && utteranceCounter.get() == myId) {
        if (audioMode == AudioQualityMode.MUTE || masterVolume <= 0.01f) break
        val count = min(chunk, samples.size - offset)
        val written = track.write(samples, offset, count)
        if (written <= 0) break
        offset += written
      }
      if (!trackStopped.get() && utteranceCounter.get() == myId) {
        // Brief tail drain before stopping AudioTrack
        val tailMs = (minBuf * 500L / sr).coerceIn(40L, 180L)
        Thread.sleep(tailMs)
      }
    }

    synchronized(audioTrackLock) {
      if (activeTrack === track) {
        activeTrack = null
      }
    }
    runCatching {
      track.stop()
      track.release()
    }
  }

  private fun speakWithFallbackTts(profile: CharacterVoiceProfile, clean: String, myId: Long) {
    val engine = fallbackTts ?: return
    if (!fallbackReady) return

    // Render Android TTS to a temporary WAV and run our acoustic warmth + de-ess DSP so it
    // never plays harsh metallic raw TTS straight to the speaker.
    val tmpWav = File(appContext.cacheDir, "tts_fb_${myId}.wav")
    val synthesized = runCatching {
      engine.setPitch(profile.fallbackPitch)
      engine.setSpeechRate(profile.fallbackRate)
      val doneLatch = java.util.concurrent.CountDownLatch(1)
      var ok = false
      val uttId = "fb_${myId}"
      engine.setOnUtteranceProgressListener(object : android.speech.tts.UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) {}
        override fun onDone(utteranceId: String?) {
          if (utteranceId == uttId) {
            ok = true
            doneLatch.countDown()
          }
        }
        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) {
          if (utteranceId == uttId) doneLatch.countDown()
        }
        override fun onError(utteranceId: String?, errorCode: Int) {
          if (utteranceId == uttId) doneLatch.countDown()
        }
      })
      val params = Bundle()
      val req = engine.synthesizeToFile(clean, params, tmpWav, uttId)
      if (req == TextToSpeech.SUCCESS) {
        doneLatch.await(4_500L, java.util.concurrent.TimeUnit.MILLISECONDS)
        if (ok && tmpWav.exists() && tmpWav.length() > 128L) {
          val rawBytes = tmpWav.readBytes()
          val decoded = decodeAudioPayload(rawBytes, "audio/wav", profile.isRadio)
          if (decoded != null && utteranceCounter.get() == myId) {
            playDecodedSpeech(decoded, myId)
            return@runCatching true
          }
        }
      }
      false
    }.getOrDefault(false)
    runCatching { tmpWav.delete() }

    if (!synthesized && utteranceCounter.get() == myId) {
      runCatching {
        engine.setPitch(profile.fallbackPitch)
        engine.setSpeechRate(profile.fallbackRate)
        val params = Bundle().apply {
          putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, effectiveVoiceVolume())
        }
        engine.speak(clean, TextToSpeech.QUEUE_FLUSH, params, "npc_${myId}")
      }
    }
  }

  private fun resolveProfile(speakerKey: String): CharacterVoiceProfile {
    val key = speakerKey.lowercase(Locale.ROOT)
    return when {
      key.contains("selin") -> CharacterVoiceProfile.SELIN
      key.contains("zeynep") || key.contains("deniz") -> CharacterVoiceProfile.ZEYNEP
      key.contains("murat") || key.contains("demir") -> CharacterVoiceProfile.MURAT
      key.contains("kerem") -> CharacterVoiceProfile.KEREM
      key.contains("command") || key.contains("komuta") || key.contains("onur") || key.contains("radio") ->
        CharacterVoiceProfile.COMMAND
      else -> CharacterVoiceProfile.DEFAULT
    }
  }

  private fun cacheKey(profile: CharacterVoiceProfile, text: String): String {
    val raw = "${profile.geminiVoice}|${if (profile.isRadio) "R" else "N"}|$text"
    val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
    return digest.joinToString("") { "%02x".format(it) }.take(32)
  }

  private fun loadFromCaches(key: String): DecodedSpeech? {
    memoryCache.get(key)?.let { return it }

    // 1. Check bundled APK offline voice assets first (assets/voices/<key>.wav)
    val bundled = runCatching {
      appContext.assets.open("voices/$key.wav").use { stream ->
        val raw = stream.readBytes()
        parseWavBytes(raw)
      }
    }.getOrNull()
    if (bundled != null) {
      memoryCache.put(key, bundled)
      return bundled
    }

    // 2. Check permanent local filesDir voice bank (persists across cache clears)
    val file = File(permanentDir, "$key.pcm").takeIf { it.exists() && it.length() >= 8L }
      ?: File(legacyCacheDir, "$key.pcm").takeIf { it.exists() && it.length() >= 8L }
      ?: return null

    val loaded = runCatching {
      val bytes = file.readBytes()
      val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
      val sr = bb.int.coerceIn(8_000, 96_000)
      val count = (bytes.size - 4) / 2
      if (count <= 0) return@runCatching null
      val samples = ShortArray(count)
      bb.asShortBuffer().get(samples)
      DecodedSpeech(sr, samples)
    }.getOrNull() ?: return null
    memoryCache.put(key, loaded)
    return loaded
  }

  private fun saveToCaches(key: String, speech: DecodedSpeech) {
    memoryCache.put(key, speech)
    runCatching {
      val file = File(permanentDir, "$key.pcm")
      val out = ByteBuffer.allocate(4 + speech.samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
      out.putInt(speech.sampleRate)
      out.asShortBuffer().put(speech.samples)
      file.writeBytes(out.array())
    }
  }

  private fun stopAudioOnly() {
    trackStopped.set(true)
    activeJob?.cancel()
    activeJob = null
    synchronized(audioTrackLock) {
      activeTrack?.let { tr ->
        runCatching {
          tr.pause()
          tr.flush()
          tr.stop()
          tr.release()
        }
      }
      activeTrack = null
    }
    runCatching { fallbackTts?.stop() }
  }

  fun stop() {
    utteranceCounter.incrementAndGet()
    stopAudioOnly()
  }

  fun shutdown() {
    stop()
    runCatching { scope.cancel() }
    runCatching {
      fallbackTts?.stop()
      fallbackTts?.shutdown()
    }
    fallbackTts = null
    fallbackReady = false
  }
}
