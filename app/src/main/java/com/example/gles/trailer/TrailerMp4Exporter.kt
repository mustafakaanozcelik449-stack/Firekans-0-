package com.example.gles.trailer

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.view.Surface
import androidx.core.content.FileProvider
import com.example.model.GraphicsQualityPreset
import com.example.model.GraphicsSettings
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

enum class TrailerExportQuality(
  val width: Int,
  val height: Int,
  val fps: Int,
  val bitrate: Int,
  val label: String,
  val detail: String,
) {
  HD_720P(
    width = 1280,
    height = 720,
    fps = 30,
    bitrate = 6_000_000,
    label = "720p HD",
    detail = "1280×720 • 30 FPS • H.264 + AAC Stereo",
  ),
  FAST_540P(
    width = 960,
    height = 540,
    fps = 30,
    bitrate = 3_800_000,
    label = "540p Hızlı",
    detail = "960×540 • 30 FPS • H.264 + AAC Stereo",
  ),
}

data class TrailerExportProgress(
  val fraction: Float,
  val phaseLabel: String,
  val frameIndex: Int = 0,
  val totalFrames: Int = 30 * TrailerSoundtrack.DURATION_SEC.toInt(),
)

data class TrailerExportResult(
  val uri: Uri,
  val fileName: String,
  val displayLocation: String,
  val sizeBytes: Long,
  val width: Int,
  val height: Int,
  val durationSec: Int = TrailerSoundtrack.DURATION_SEC.toInt(),
)

class TrailerExportCancelledException : RuntimeException("Video oluşturma kullanıcı tarafından iptal edildi.")

/**
 * Programmatic offscreen 3D OpenGL ES + Hardware MediaCodec H.264/AAC MP4 generator.
 * Renders all frames (72s @ 30fps) without needing screen capture permissions or
 * broad storage permissions (uses Scoped MediaStore on API 29+ and FileProvider on API 24-28).
 */
object TrailerMp4Exporter {
  private const val EGL_RECORDABLE_ANDROID = 0x3142
  private const val VIDEO_MIME = MediaFormat.MIMETYPE_VIDEO_AVC
  private const val AUDIO_MIME = MediaFormat.MIMETYPE_AUDIO_AAC

  fun export(
    context: Context,
    quality: TrailerExportQuality,
    pcmAudio: ShortArray?,
    cancelFlag: AtomicBoolean,
    onProgress: (TrailerExportProgress) -> Unit,
  ): TrailerExportResult {
    val totalFrames = quality.fps * TrailerSoundtrack.DURATION_SEC.toInt()
    val workDir = File(context.cacheDir, "trailers").apply { mkdirs() }
    val videoTmp = File(workDir, "video_track_${System.currentTimeMillis()}.mp4")
    val audioTmp = File(workDir, "audio_track_${System.currentTimeMillis()}.mp4")
    val mergedTmp = File(workDir, "merged_trailer_${System.currentTimeMillis()}.mp4")

    try {
      // 1. Prepare stereo soundtrack PCM16 (reuse pre-synthesized if available)
      onProgress(TrailerExportProgress(0.02f, "Korku müziği ve efektler hazırlanıyor...", 0, totalFrames))
      val stereoPcm = pcmAudio ?: TrailerSoundtrack.synthesize { p ->
        if (cancelFlag.get()) throw TrailerExportCancelledException()
        onProgress(TrailerExportProgress(0.02f + p * 0.06f, "Korku müziği sentezleniyor...", 0, totalFrames))
      }
      if (cancelFlag.get()) throw TrailerExportCancelledException()

      // 2. Encode AAC stereo track
      onProgress(TrailerExportProgress(0.09f, "Stereo AAC ses kanalı kodlanıyor...", 0, totalFrames))
      encodeAudioToTempMp4(stereoPcm, audioTmp, cancelFlag)
      if (cancelFlag.get()) throw TrailerExportCancelledException()

      // 3. Render & encode 1800 OpenGL 3D frames into H.264
      encodeVideoFramesToTempMp4(
        context = context,
        quality = quality,
        outFile = videoTmp,
        cancelFlag = cancelFlag,
        onFrameProgress = { frameIdx ->
          val frac = 0.12f + 0.80f * (frameIdx.toFloat() / totalFrames)
          onProgress(
            TrailerExportProgress(
              fraction = frac.coerceIn(0.12f, 0.92f),
              phaseLabel = "3D Sahne İşleniyor: $frameIdx / $totalFrames kare",
              frameIndex = frameIdx,
              totalFrames = totalFrames,
            )
          )
        },
      )
      if (cancelFlag.get()) throw TrailerExportCancelledException()

      // 4. Mux Video + Audio into single MP4
      onProgress(TrailerExportProgress(0.94f, "Video ve ses MP4 dosyasında birleştiriliyor...", totalFrames, totalFrames))
      muxVideoAndAudio(videoTmp, audioTmp, mergedTmp)
      if (cancelFlag.get()) throw TrailerExportCancelledException()

      // 5. Save to Scoped MediaStore (API 29+) or App Movies + FileProvider (API 24-28)
      onProgress(TrailerExportProgress(0.98f, "MP4 dosyası kaydediliyor...", totalFrames, totalFrames))
      val result = publishMp4(context, mergedTmp, quality)
      onProgress(TrailerExportProgress(1.0f, "Tanıtım videosu hazır!", totalFrames, totalFrames))
      return result
    } finally {
      runCatching { videoTmp.delete() }
      runCatching { audioTmp.delete() }
      runCatching { mergedTmp.delete() }
    }
  }

  private fun encodeAudioToTempMp4(
    pcmStereo: ShortArray,
    outFile: File,
    cancelFlag: AtomicBoolean,
  ) {
    val sampleRate = TrailerSoundtrack.SAMPLE_RATE
    val channels = TrailerSoundtrack.CHANNELS
    val format = MediaFormat.createAudioFormat(AUDIO_MIME, sampleRate, channels).apply {
      setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
      setInteger(MediaFormat.KEY_BIT_RATE, 128_000)
      setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16_384)
    }

    val encoder = MediaCodec.createEncoderByType(AUDIO_MIME)
    val muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    var trackIndex = -1
    var muxerStarted = false

    try {
      encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
      encoder.start()

      val bufferInfo = MediaCodec.BufferInfo()
      val totalSamples = pcmStereo.size
      var sampleCursor = 0
      var framesWritten = 0L
      var inputDone = false
      var outputDone = false
      val chunkSamples = 2048 // 1024 stereo frames * 2 channels = 4096 bytes

      while (!outputDone) {
        if (cancelFlag.get()) throw TrailerExportCancelledException()

        if (!inputDone) {
          val inIdx = encoder.dequeueInputBuffer(10_000L)
          if (inIdx >= 0) {
            val inBuf = encoder.getInputBuffer(inIdx)!!
            inBuf.clear()
            if (sampleCursor >= totalSamples) {
              val ptsUs = (framesWritten * 1_000_000L) / sampleRate
              encoder.queueInputBuffer(inIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
              inputDone = true
            } else {
              val maxShorts = inBuf.remaining() / 2
              val count = minOf(chunkSamples, totalSamples - sampleCursor, maxShorts)
              val shortView = inBuf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
              shortView.put(pcmStereo, sampleCursor, count)
              val ptsUs = (framesWritten * 1_000_000L) / sampleRate
              encoder.queueInputBuffer(inIdx, 0, count * 2, ptsUs, 0)
              sampleCursor += count
              framesWritten += count / channels
            }
          }
        }

        val outIdx = encoder.dequeueOutputBuffer(bufferInfo, 10_000L)
        when {
          outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
            if (!muxerStarted) {
              trackIndex = muxer.addTrack(encoder.outputFormat)
              muxer.start()
              muxerStarted = true
            }
          }
          outIdx >= 0 -> {
            val encoded = encoder.getOutputBuffer(outIdx)!!
            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
              bufferInfo.size = 0
            }
            if (bufferInfo.size > 0 && muxerStarted) {
              encoded.position(bufferInfo.offset)
              encoded.limit(bufferInfo.offset + bufferInfo.size)
              muxer.writeSampleData(trackIndex, encoded, bufferInfo)
            }
            encoder.releaseOutputBuffer(outIdx, false)
            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
              outputDone = true
            }
          }
        }
      }
    } finally {
      runCatching { encoder.stop() }
      runCatching { encoder.release() }
      if (muxerStarted) runCatching { muxer.stop() }
      runCatching { muxer.release() }
    }
  }

  private fun encodeVideoFramesToTempMp4(
    context: Context,
    quality: TrailerExportQuality,
    outFile: File,
    cancelFlag: AtomicBoolean,
    onFrameProgress: (Int) -> Unit,
  ) {
    val width = quality.width
    val height = quality.height
    val fps = quality.fps
    val totalFrames = fps * TrailerSoundtrack.DURATION_SEC.toInt()

    val videoFormat = MediaFormat.createVideoFormat(VIDEO_MIME, width, height).apply {
      setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
      setInteger(MediaFormat.KEY_BIT_RATE, quality.bitrate)
      setInteger(MediaFormat.KEY_FRAME_RATE, fps)
      setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
    }

    val encoder = MediaCodec.createEncoderByType(VIDEO_MIME)
    val muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    var inputSurface: Surface? = null
    var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    var sceneEngine: TrailerSceneEngine? = null
    var trackIndex = -1
    var muxerStarted = false

    try {
      encoder.configure(videoFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
      inputSurface = encoder.createInputSurface()
      encoder.start()

      // Set up offscreen EGL14 context targeting the MediaCodec input Surface
      eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
      if (eglDisplay == EGL14.EGL_NO_DISPLAY) {
        throw IllegalStateException("EGL14 display oluşturulamadı")
      }
      val vers = IntArray(2)
      if (!EGL14.eglInitialize(eglDisplay, vers, 0, vers, 1)) {
        throw IllegalStateException("EGL14 başlatılamadı")
      }

      val (cfg, clientVersion) = chooseOffscreenEglConfig(eglDisplay)
      val ctxAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, clientVersion, EGL14.EGL_NONE)
      eglContext = EGL14.eglCreateContext(eglDisplay, cfg, EGL14.EGL_NO_CONTEXT, ctxAttribs, 0)
      if (eglContext == EGL14.EGL_NO_CONTEXT) {
        throw IllegalStateException("EGLContext oluşturulamadı (ES$clientVersion)")
      }

      val surfAttribs = intArrayOf(EGL14.EGL_NONE)
      eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, cfg, inputSurface, surfAttribs, 0)
      if (eglSurface == EGL14.EGL_NO_SURFACE) {
        throw IllegalStateException("EGL encoder surface oluşturulamadı")
      }

      if (!EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) {
        throw IllegalStateException("eglMakeCurrent başarısız")
      }

      val renderGraphics = GraphicsSettings.forPreset(
        preset = if (quality == TrailerExportQuality.HD_720P) GraphicsQualityPreset.HIGH else GraphicsQualityPreset.MEDIUM,
        showFps = false,
      ).copy(resolutionScale = 1.0f)

      val engine = TrailerSceneEngine(context, renderGraphics)
      engine.initGl()
      sceneEngine = engine

      val bufferInfo = MediaCodec.BufferInfo()
      val dt = 1f / fps

      fun drainEncoder(endOfStream: Boolean) {
        if (endOfStream) {
          encoder.signalEndOfInputStream()
        }
        val timeout = if (endOfStream) 10_000L else 0L
        while (true) {
          val outIdx = encoder.dequeueOutputBuffer(bufferInfo, timeout)
          if (outIdx == MediaCodec.INFO_TRY_AGAIN_LATER) {
            if (!endOfStream) break
          } else if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
            if (!muxerStarted) {
              trackIndex = muxer.addTrack(encoder.outputFormat)
              muxer.start()
              muxerStarted = true
            }
          } else if (outIdx >= 0) {
            val encoded = encoder.getOutputBuffer(outIdx)!!
            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
              bufferInfo.size = 0
            }
            if (bufferInfo.size > 0 && muxerStarted) {
              encoded.position(bufferInfo.offset)
              encoded.limit(bufferInfo.offset + bufferInfo.size)
              muxer.writeSampleData(trackIndex, encoded, bufferInfo)
            }
            encoder.releaseOutputBuffer(outIdx, false)
            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
              break
            }
          }
        }
      }

      for (frame in 0 until totalFrames) {
        if (cancelFlag.get()) throw TrailerExportCancelledException()
        drainEncoder(endOfStream = false)

        val timeSec = frame * dt
        engine.renderFrameAt(timeSec, dt, width, height)
        val ptsNs = (frame.toLong() * 1_000_000_000L) / fps
        EGLExt.eglPresentationTimeANDROID(eglDisplay, eglSurface, ptsNs)
        EGL14.eglSwapBuffers(eglDisplay, eglSurface)

        if (frame % 15 == 0 || frame == totalFrames - 1) {
          onFrameProgress(frame + 1)
        }
      }

      drainEncoder(endOfStream = true)
    } finally {
      if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
        EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
      }
      runCatching { sceneEngine?.dispose() }
      if (eglSurface != EGL14.EGL_NO_SURFACE) runCatching { EGL14.eglDestroySurface(eglDisplay, eglSurface) }
      if (eglContext != EGL14.EGL_NO_CONTEXT) runCatching { EGL14.eglDestroyContext(eglDisplay, eglContext) }
      if (eglDisplay != EGL14.EGL_NO_DISPLAY) runCatching { EGL14.eglTerminate(eglDisplay) }
      runCatching { inputSurface?.release() }
      runCatching { encoder.stop() }
      runCatching { encoder.release() }
      if (muxerStarted) runCatching { muxer.stop() }
      runCatching { muxer.release() }
    }
  }

  private fun chooseOffscreenEglConfig(display: EGLDisplay): Pair<EGLConfig, Int> {
    val candidates = listOf(
      Pair(
        intArrayOf(
          EGL14.EGL_RED_SIZE, 8,
          EGL14.EGL_GREEN_SIZE, 8,
          EGL14.EGL_BLUE_SIZE, 8,
          EGL14.EGL_ALPHA_SIZE, 8,
          EGL14.EGL_DEPTH_SIZE, 24,
          EGL14.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR,
          EGL_RECORDABLE_ANDROID, 1,
          EGL14.EGL_NONE,
        ),
        3,
      ),
      Pair(
        intArrayOf(
          EGL14.EGL_RED_SIZE, 8,
          EGL14.EGL_GREEN_SIZE, 8,
          EGL14.EGL_BLUE_SIZE, 8,
          EGL14.EGL_ALPHA_SIZE, 8,
          EGL14.EGL_DEPTH_SIZE, 16,
          EGL14.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR,
          EGL_RECORDABLE_ANDROID, 1,
          EGL14.EGL_NONE,
        ),
        3,
      ),
      Pair(
        intArrayOf(
          EGL14.EGL_RED_SIZE, 8,
          EGL14.EGL_GREEN_SIZE, 8,
          EGL14.EGL_BLUE_SIZE, 8,
          EGL14.EGL_ALPHA_SIZE, 8,
          EGL14.EGL_DEPTH_SIZE, 16,
          EGL14.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR,
          EGL14.EGL_NONE,
        ),
        3,
      ),
      Pair(
        intArrayOf(
          EGL14.EGL_RED_SIZE, 8,
          EGL14.EGL_GREEN_SIZE, 8,
          EGL14.EGL_BLUE_SIZE, 8,
          EGL14.EGL_ALPHA_SIZE, 8,
          EGL14.EGL_DEPTH_SIZE, 16,
          EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
          EGL14.EGL_NONE,
        ),
        3,
      ),
    )

    val configs = arrayOfNulls<EGLConfig>(1)
    val numConfigs = IntArray(1)
    for ((attrs, ver) in candidates) {
      if (EGL14.eglChooseConfig(display, attrs, 0, configs, 0, 1, numConfigs, 0) &&
        numConfigs[0] > 0 && configs[0] != null
      ) {
        return configs[0]!! to ver
      }
    }
    throw IllegalStateException("Uygun OpenGL ES offscreen video yüzeyi seçilemedi")
  }

  private fun muxVideoAndAudio(
    videoFile: File,
    audioFile: File,
    outFile: File,
  ) {
    val videoEx = MediaExtractor()
    val audioEx = MediaExtractor()
    val muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    var started = false

    try {
      videoEx.setDataSource(videoFile.absolutePath)
      audioEx.setDataSource(audioFile.absolutePath)

      val vSrcIdx = findTrack(videoEx, "video/")
      val aSrcIdx = findTrack(audioEx, "audio/")
      if (vSrcIdx < 0) throw IllegalStateException("Video kanalı bulunamadı")

      videoEx.selectTrack(vSrcIdx)
      val vOutIdx = muxer.addTrack(videoEx.getTrackFormat(vSrcIdx))
      var aOutIdx = -1
      if (aSrcIdx >= 0) {
        audioEx.selectTrack(aSrcIdx)
        aOutIdx = muxer.addTrack(audioEx.getTrackFormat(aSrcIdx))
      }

      muxer.start()
      started = true

      val buf = ByteBuffer.allocateDirect(512 * 1024)
      val info = MediaCodec.BufferInfo()

      fun copyExtractorTrack(ex: MediaExtractor, outTrack: Int) {
        while (true) {
          buf.clear()
          val sampleSize = ex.readSampleData(buf, 0)
          if (sampleSize < 0) break
          info.offset = 0
          info.size = sampleSize
          info.presentationTimeUs = ex.sampleTime
          @Suppress("DEPRECATION")
          info.flags = ex.sampleFlags
          muxer.writeSampleData(outTrack, buf, info)
          ex.advance()
        }
      }

      copyExtractorTrack(videoEx, vOutIdx)
      if (aOutIdx >= 0) {
        copyExtractorTrack(audioEx, aOutIdx)
      }
    } finally {
      if (started) runCatching { muxer.stop() }
      runCatching { muxer.release() }
      runCatching { videoEx.release() }
      runCatching { audioEx.release() }
    }
  }

  private fun findTrack(ex: MediaExtractor, prefix: String): Int {
    for (i in 0 until ex.trackCount) {
      val mime = ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME) ?: continue
      if (mime.startsWith(prefix)) return i
    }
    return -1
  }

  private fun publishMp4(
    context: Context,
    sourceFile: File,
    quality: TrailerExportQuality,
  ): TrailerExportResult {
    val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
    val fileName = "Frekans0_Tanitim_${quality.width}p_$stamp.mp4"
    val sizeBytes = sourceFile.length()

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      val values = ContentValues().apply {
        put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
        put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
        put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/Frekans-0")
        put(MediaStore.Video.Media.IS_PENDING, 1)
      }
      val resolver = context.contentResolver
      val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
        ?: throw IllegalStateException("MediaStore video kaydı açılamadı")
      try {
        resolver.openOutputStream(uri)?.use { out ->
          sourceFile.inputStream().use { inp -> inp.copyTo(out) }
        } ?: throw IllegalStateException("MediaStore çıkış akışı açılamadı")
        values.clear()
        values.put(MediaStore.Video.Media.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        return TrailerExportResult(
          uri = uri,
          fileName = fileName,
          displayLocation = "Movies/Frekans-0/$fileName",
          sizeBytes = sizeBytes,
          width = quality.width,
          height = quality.height,
        )
      } catch (t: Throwable) {
        runCatching { resolver.delete(uri, null, null) }
        throw t
      }
    } else {
      val moviesDir = File(
        context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: context.filesDir,
        "Frekans-0",
      ).apply { mkdirs() }
      val destFile = File(moviesDir, fileName)
      sourceFile.copyTo(destFile, overwrite = true)
      val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", destFile)
      return TrailerExportResult(
        uri = uri,
        fileName = fileName,
        displayLocation = destFile.absolutePath,
        sizeBytes = destFile.length(),
        width = quality.width,
        height = quality.height,
      )
    }
  }
}
