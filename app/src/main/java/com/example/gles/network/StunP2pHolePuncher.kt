package com.example.gles.network

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.random.Random

data class StunEndpoint(
  val publicIp: String = "",
  val publicPort: Int = 0,
  val localIp: String = "",
  val localPort: Int = 0,
)

/**
 * Pure-Kotlin RFC 5389 STUN client + UDP Hole Punching P2P transport + 16kHz spatial voice.
 *
 * Uses Google's free, quota-less STUN servers (stun.l.google.com:19302) to discover the
 * phone's NAT-mapped public IP:port. Once Firebase Firestore exchanges endpoints between
 * phones, both devices punch a direct UDP tunnel so live gameplay updates and voice chat
 * flow directly phone-to-phone with ZERO Firestore quota usage.
 */
class StunP2pHolePuncher(
  private val myId: String,
  private val onDirectPacket: (peerId: String, packet: JSONObject) -> Unit,
  private val onTunnelChanged: (verifiedPeerIds: Set<String>) -> Unit,
) {
  companion object {
    private val STUN_SERVERS = listOf(
      "stun.l.google.com" to 19302,
      "stun1.l.google.com" to 19302,
    )
    private const val STUN_MAGIC_COOKIE = 0x2112A442
    private const val MAGIC_PUNCH = "FRK0_PN|"
    private const val MAGIC_PUNCH_ACK = "FRK0_PA|"
    private const val MAGIC_PKT = "FRK0_JS|"
    private const val MAGIC_VOICE = "FRK0_VC|"
    private const val VOICE_SR = 16_000
    private const val VOICE_FRAME_SAMPLES = 320
  }

  private data class PeerNet(
    val peerId: String,
    var publicAddr: InetAddress? = null,
    var publicPort: Int = 0,
    var localAddr: InetAddress? = null,
    var localPort: Int = 0,
    @Volatile var verifiedAddr: InetAddress? = null,
    @Volatile var verifiedPort: Int = 0,
    @Volatile var lastRecvMs: Long = 0L,
    @Volatile var x: Float = 0f,
    @Volatile var z: Float = 0f,
  )

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val peers = ConcurrentHashMap<String, PeerNet>()

  private var socket: DatagramSocket? = null
  @Volatile private var destroyed = false
  @Volatile private var endpoint = StunEndpoint()

  // Listener position for spatial remote voice attenuation
  @Volatile private var listenerX = 0f
  @Volatile private var listenerZ = 0f

  // Voice capture/playback
  @Volatile var micEnabled = false
    private set
  @Volatile var hasMicPermission = false
  @Volatile var micLevel = 0f
    private set
  private var voiceJob: Job? = null
  private var audioRecord: AudioRecord? = null
  private var voiceOutTrack: AudioTrack? = null

  fun start(
    micEnabled: Boolean,
    hasMicPermission: Boolean,
    onEndpointReady: (StunEndpoint) -> Unit,
  ) {
    this.hasMicPermission = hasMicPermission
    this.micEnabled = micEnabled && hasMicPermission

    scope.launch {
      val sock = runCatching { DatagramSocket(0).apply { soTimeout = 400 } }.getOrNull() ?: return@launch
      socket = sock
      val localIp = findLocalIpv4().orEmpty()
      val localPort = sock.localPort

      val mapped = queryStunMappedAddress(sock)
      endpoint = StunEndpoint(
        publicIp = mapped?.first.orEmpty(),
        publicPort = mapped?.second ?: 0,
        localIp = localIp,
        localPort = localPort,
      )
      onEndpointReady(endpoint)

      launch { runReceiveLoop(sock) }
      launch { runPunchAndKeepaliveLoop(sock) }
      if (this@StunP2pHolePuncher.micEnabled) {
        startVoiceLoop(sock)
      }
    }
  }

  fun updateVoiceSettings(enabled: Boolean, hasPermission: Boolean) {
    hasMicPermission = hasPermission
    micEnabled = enabled && hasPermission
    if (!micEnabled) {
      micLevel = 0f
      voiceJob?.cancel()
      voiceJob = null
      runCatching { audioRecord?.stop(); audioRecord?.release() }
      audioRecord = null
    } else if (voiceJob == null && !destroyed) {
      socket?.let { startVoiceLoop(it) }
    }
  }

  fun updateListenerPosition(x: Float, z: Float) {
    listenerX = x
    listenerZ = z
  }

  fun updatePeerPosition(peerId: String, x: Float, z: Float) {
    peers[peerId]?.let {
      it.x = x
      it.z = z
    }
  }

  fun registerPeerEndpoint(
    peerId: String,
    publicIp: String,
    publicPort: Int,
    localIp: String,
    localPort: Int,
  ) {
    if (peerId == myId || destroyed) return
    scope.launch {
      val pubAddr = if (publicIp.isNotBlank() && publicPort > 0) {
        runCatching { InetAddress.getByName(publicIp) }.getOrNull()
      } else null
      val locAddr = if (localIp.isNotBlank() && localPort > 0) {
        runCatching { InetAddress.getByName(localIp) }.getOrNull()
      } else null

      val existing = peers[peerId]
      if (existing != null) {
        if (pubAddr != null) {
          existing.publicAddr = pubAddr
          existing.publicPort = publicPort
        }
        if (locAddr != null) {
          existing.localAddr = locAddr
          existing.localPort = localPort
        }
      } else {
        peers[peerId] = PeerNet(
          peerId = peerId,
          publicAddr = pubAddr,
          publicPort = publicPort,
          localAddr = locAddr,
          localPort = localPort,
        )
      }
      val sock = socket ?: return@launch
      peers[peerId]?.let { sendPunchPair(sock, it) }
    }
  }

  fun removePeer(peerId: String) {
    peers.remove(peerId)
    notifyTunnelState()
  }

  fun hasVerifiedTunnel(peerId: String): Boolean {
    val p = peers[peerId] ?: return false
    val now = System.currentTimeMillis()
    return p.verifiedAddr != null && p.verifiedPort > 0 && (now - p.lastRecvMs) < 6000L
  }

  fun verifiedPeerCount(): Int {
    val now = System.currentTimeMillis()
    return peers.values.count { it.verifiedAddr != null && (now - it.lastRecvMs) < 6000L }
  }

  fun hasAnyVerifiedPeers(): Boolean = verifiedPeerCount() > 0

  fun allPeersHaveDirectTunnel(expectedPeerIds: Set<String>): Boolean {
    if (expectedPeerIds.isEmpty()) return false
    return expectedPeerIds.all { hasVerifiedTunnel(it) }
  }

  fun sendJsonToPeer(peerId: String, packet: JSONObject): Boolean {
    val sock = socket ?: return false
    val p = peers[peerId] ?: return false
    val addr = p.verifiedAddr ?: return false
    val port = p.verifiedPort
    if (port <= 0) return false
    val bytes = "$MAGIC_PKT$myId|$packet".toByteArray(Charsets.UTF_8)
    if (bytes.size > 60_000) return false
    return runCatching {
      sock.send(DatagramPacket(bytes, bytes.size, addr, port))
      true
    }.getOrDefault(false)
  }

  fun broadcastJsonToVerifiedPeers(packet: JSONObject): Int {
    val sock = socket ?: return 0
    val bytes = "$MAGIC_PKT$myId|$packet".toByteArray(Charsets.UTF_8)
    if (bytes.size > 60_000) return 0
    var sent = 0
    val now = System.currentTimeMillis()
    for (p in peers.values) {
      val addr = p.verifiedAddr ?: continue
      if (p.verifiedPort <= 0 || (now - p.lastRecvMs) > 6000L) continue
      if (runCatching { sock.send(DatagramPacket(bytes, bytes.size, addr, p.verifiedPort)) }.isSuccess) {
        sent++
      }
    }
    return sent
  }

  private fun queryStunMappedAddress(sock: DatagramSocket): Pair<String, Int>? {
    val txId = ByteArray(12).also { Random.nextBytes(it) }
    val req = ByteBuffer.allocate(20).order(ByteOrder.BIG_ENDIAN).apply {
      putShort(0x0001.toShort()) // Binding Request
      putShort(0.toShort()) // Message Length
      putInt(STUN_MAGIC_COOKIE)
      put(txId)
    }.array()

    val recvBuf = ByteArray(512)
    for ((host, port) in STUN_SERVERS) {
      val serverAddr = runCatching { InetAddress.getByName(host) }.getOrNull() ?: continue
      repeat(2) {
        runCatching {
          sock.send(DatagramPacket(req, req.size, serverAddr, port))
          val deadline = System.currentTimeMillis() + 900L
          while (System.currentTimeMillis() < deadline && !destroyed) {
            val pkt = DatagramPacket(recvBuf, recvBuf.size)
            sock.receive(pkt)
            val parsed = parseStunBindingResponse(pkt.data, pkt.length, txId)
            if (parsed != null) return parsed
          }
        }
      }
    }
    return null
  }

  private fun parseStunBindingResponse(data: ByteArray, length: Int, txId: ByteArray): Pair<String, Int>? {
    if (length < 20) return null
    val bb = ByteBuffer.wrap(data, 0, length).order(ByteOrder.BIG_ENDIAN)
    val msgType = bb.short.toInt() and 0xFFFF
    val msgLen = bb.short.toInt() and 0xFFFF
    val cookie = bb.int
    if (msgType != 0x0101 || cookie != STUN_MAGIC_COOKIE) return null
    val respTx = ByteArray(12)
    bb.get(respTx)
    if (!respTx.contentEquals(txId)) return null

    var fallbackMapped: Pair<String, Int>? = null
    val endOffset = minOf(length, 20 + msgLen)
    while (bb.position() + 4 <= endOffset) {
      val attrType = bb.short.toInt() and 0xFFFF
      val attrLen = bb.short.toInt() and 0xFFFF
      if (bb.position() + attrLen > endOffset) break
      val valStart = bb.position()

      if (attrType == 0x0020 && attrLen >= 8) {
        // XOR-MAPPED-ADDRESS
        bb.get() // reserved
        val family = bb.get().toInt() and 0xFF
        val xPort = bb.short.toInt() and 0xFFFF
        val port = xPort xor (STUN_MAGIC_COOKIE ushr 16)
        if (family == 0x01) {
          val xIp = bb.int
          val ipInt = xIp xor STUN_MAGIC_COOKIE
          val ipStr = formatIpv4(ipInt)
          return ipStr to port
        }
      } else if (attrType == 0x0001 && attrLen >= 8) {
        // MAPPED-ADDRESS fallback
        bb.get()
        val family = bb.get().toInt() and 0xFF
        val port = bb.short.toInt() and 0xFFFF
        if (family == 0x01) {
          val ipInt = bb.int
          fallbackMapped = formatIpv4(ipInt) to port
        }
      }
      val paddedLen = (attrLen + 3) and 3.inv()
      bb.position(minOf(endOffset, valStart + paddedLen))
    }
    return fallbackMapped
  }

  private fun formatIpv4(ip: Int): String =
    "${(ip ushr 24) and 0xFF}.${(ip ushr 16) and 0xFF}.${(ip ushr 8) and 0xFF}.${ip and 0xFF}"

  private fun sendPunchPair(sock: DatagramSocket, p: PeerNet) {
    val payload = "$MAGIC_PUNCH$myId".toByteArray(Charsets.UTF_8)
    p.localAddr?.let { addr ->
      if (p.localPort > 0) runCatching { sock.send(DatagramPacket(payload, payload.size, addr, p.localPort)) }
    }
    p.publicAddr?.let { addr ->
      if (p.publicPort > 0) runCatching { sock.send(DatagramPacket(payload, payload.size, addr, p.publicPort)) }
    }
  }

  private suspend fun runPunchAndKeepaliveLoop(sock: DatagramSocket) {
    while (!destroyed && scope.isActive) {
      val now = System.currentTimeMillis()
      var stateChanged = false
      for (p in peers.values) {
        val alive = p.verifiedAddr != null && (now - p.lastRecvMs) < 6000L
        if (!alive) {
          if (p.verifiedAddr != null) {
            p.verifiedAddr = null
            p.verifiedPort = 0
            stateChanged = true
          }
          sendPunchPair(sock, p)
        } else {
          // Keep NAT pinhole warm
          val ack = "$MAGIC_PUNCH_ACK$myId".toByteArray(Charsets.UTF_8)
          p.verifiedAddr?.let { addr ->
            runCatching { sock.send(DatagramPacket(ack, ack.size, addr, p.verifiedPort)) }
          }
        }
      }
      if (stateChanged) notifyTunnelState()
      delay(800L)
    }
  }

  private suspend fun runReceiveLoop(sock: DatagramSocket) {
    val buf = ByteArray(65_507)
    while (!destroyed && scope.isActive && !sock.isClosed) {
      val pkt = DatagramPacket(buf, buf.size)
      val ok = runCatching {
        sock.receive(pkt)
        true
      }.getOrDefault(false)
      if (!ok) continue

      val len = pkt.length
      if (len < 10) continue
      val headerPeek = String(pkt.data, 0, minOf(len, 64), Charsets.UTF_8)
      when {
        headerPeek.startsWith(MAGIC_PUNCH) -> {
          val peerId = String(pkt.data, MAGIC_PUNCH.length, len - MAGIC_PUNCH.length, Charsets.UTF_8).trim()
          markVerified(peerId, pkt.address, pkt.port)
          val ack = "$MAGIC_PUNCH_ACK$myId".toByteArray(Charsets.UTF_8)
          runCatching { sock.send(DatagramPacket(ack, ack.size, pkt.address, pkt.port)) }
        }
        headerPeek.startsWith(MAGIC_PUNCH_ACK) -> {
          val peerId = String(pkt.data, MAGIC_PUNCH_ACK.length, len - MAGIC_PUNCH_ACK.length, Charsets.UTF_8).trim()
          markVerified(peerId, pkt.address, pkt.port)
        }
        headerPeek.startsWith(MAGIC_PKT) -> {
          val body = String(pkt.data, MAGIC_PKT.length, len - MAGIC_PKT.length, Charsets.UTF_8)
          val sep = body.indexOf('|')
          if (sep > 0) {
            val peerId = body.substring(0, sep)
            val jsonStr = body.substring(sep + 1)
            markVerified(peerId, pkt.address, pkt.port)
            runCatching { onDirectPacket(peerId, JSONObject(jsonStr)) }
          }
        }
        headerPeek.startsWith(MAGIC_VOICE) -> {
          handleIncomingVoice(pkt.data, len, pkt.address, pkt.port)
        }
      }
    }
  }

  private fun markVerified(peerId: String, addr: InetAddress, port: Int) {
    if (peerId.isBlank() || peerId == myId) return
    val p = peers.getOrPut(peerId) { PeerNet(peerId) }
    val wasVerified = p.verifiedAddr != null
    p.verifiedAddr = addr
    p.verifiedPort = port
    p.lastRecvMs = System.currentTimeMillis()
    if (!wasVerified) notifyTunnelState()
  }

  private fun notifyTunnelState() {
    val now = System.currentTimeMillis()
    val ids =
      peers.values
        .filter { it.verifiedAddr != null && (now - it.lastRecvMs) < 6000L }
        .map { it.peerId }
        .toSet()
    onTunnelChanged(ids)
  }

  @SuppressLint("MissingPermission")
  private fun startVoiceLoop(sock: DatagramSocket) {
    if (voiceJob != null) return
    voiceJob = scope.launch {
      val minRec = AudioRecord.getMinBufferSize(
        VOICE_SR,
        AudioFormat.CHANNEL_IN_MONO,
        AudioFormat.ENCODING_PCM_16BIT,
      ).coerceAtLeast(VOICE_FRAME_SAMPLES * 4)

      val rec = runCatching {
        AudioRecord(
          MediaRecorder.AudioSource.VOICE_COMMUNICATION,
          VOICE_SR,
          AudioFormat.CHANNEL_IN_MONO,
          AudioFormat.ENCODING_PCM_16BIT,
          minRec,
        )
      }.getOrNull() ?: run {
        voiceJob = null
        return@launch
      }

      if (rec.state != AudioRecord.STATE_INITIALIZED) {
        rec.release()
        voiceJob = null
        return@launch
      }
      audioRecord = rec
      try {
        runCatching { rec.startRecording() }

        val samples = ShortArray(VOICE_FRAME_SAMPLES)
        val prefix = "$MAGIC_VOICE$myId|".toByteArray(Charsets.UTF_8)
        val outPacket = ByteArray(prefix.size + VOICE_FRAME_SAMPLES * 2)
        System.arraycopy(prefix, 0, outPacket, 0, prefix.size)

        while (!destroyed && isActive && micEnabled) {
          val read = runCatching { rec.read(samples, 0, samples.size) }.getOrDefault(-1)
          if (read <= 0) {
            if (destroyed) break
            continue
          }

          var sumSq = 0.0
          for (i in 0 until read) {
            val v = samples[i] / 32768.0
            sumSq += v * v
          }
          val rms = sqrt(sumSq / read).toFloat()
          micLevel = (rms * 4.5f).coerceIn(0f, 1f)
          if (rms < 0.012f) continue

          for (i in 0 until read) {
            val s = samples[i].toInt()
            outPacket[prefix.size + i * 2] = (s and 0xFF).toByteArraySafe()
            outPacket[prefix.size + i * 2 + 1] = ((s ushr 8) and 0xFF).toByteArraySafe()
          }
          val pktLen = prefix.size + read * 2
          val now = System.currentTimeMillis()
          for (p in peers.values) {
            val addr = p.verifiedAddr ?: continue
            if (p.verifiedPort <= 0 || (now - p.lastRecvMs) > 6000L) continue
            runCatching { sock.send(DatagramPacket(outPacket, pktLen, addr, p.verifiedPort)) }
          }
        }
      } finally {
        micLevel = 0f
        runCatching { rec.stop(); rec.release() }
        if (audioRecord === rec) audioRecord = null
        voiceJob = null
      }
    }
  }

  private fun Int.toByteArraySafe(): Byte = toByte()

  private fun handleIncomingVoice(data: ByteArray, len: Int, addr: InetAddress, port: Int) {
    val prefixLen = MAGIC_VOICE.length
    var pipeIdx = -1
    for (i in prefixLen until minOf(len, prefixLen + 64)) {
      if (data[i] == '|'.code.toByte()) {
        pipeIdx = i
        break
      }
    }
    if (pipeIdx <= prefixLen) return
    val peerId = String(data, prefixLen, pipeIdx - prefixLen, Charsets.UTF_8)
    markVerified(peerId, addr, port)

    val pcmBytes = len - (pipeIdx + 1)
    if (pcmBytes <= 2) return
    val p = peers[peerId]
    val dist = if (p != null) kotlin.math.hypot(p.x - listenerX, p.z - listenerZ) else 8f
    if (dist > 28f) return
    val gain = (1f - dist / 28f).coerceIn(0.05f, 1f)

    val track = ensureVoiceTrack() ?: return
    val sampleCount = pcmBytes / 2
    val outShorts = ShortArray(sampleCount)
    val base = pipeIdx + 1
    for (i in 0 until sampleCount) {
      val lo = data[base + i * 2].toInt() and 0xFF
      val hi = data[base + i * 2 + 1].toInt()
      val raw = ((hi shl 8) or lo).toShort().toFloat()
      outShorts[i] = (raw * gain).toInt().coerceIn(-32767, 32767).toShort()
    }
    runCatching { track.write(outShorts, 0, sampleCount, AudioTrack.WRITE_NON_BLOCKING) }
  }

  private fun ensureVoiceTrack(): AudioTrack? {
    voiceOutTrack?.let { return it }
    val minOut = AudioTrack.getMinBufferSize(
      VOICE_SR,
      AudioFormat.CHANNEL_OUT_MONO,
      AudioFormat.ENCODING_PCM_16BIT,
    ).coerceAtLeast(VOICE_FRAME_SAMPLES * 4)
    val track = runCatching {
      AudioTrack.Builder()
        .setAudioAttributes(
          AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        )
        .setAudioFormat(
          AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(VOICE_SR)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()
        )
        .setBufferSizeInBytes(minOut)
        .setTransferMode(AudioTrack.MODE_STREAM)
        .build()
    }.getOrNull() ?: return null
    if (track.state != AudioTrack.STATE_INITIALIZED) {
      track.release()
      return null
    }
    if (runCatching { track.play() }.isFailure) {
      runCatching { track.release() }
      return null
    }
    voiceOutTrack = track
    return track
  }

  private fun findLocalIpv4(): String? {
    val ifaces = runCatching { NetworkInterface.getNetworkInterfaces() }.getOrNull() ?: return null
    while (ifaces.hasMoreElements()) {
      val iface = ifaces.nextElement()
      if (!iface.isUp || iface.isLoopback) continue
      val addrs = iface.inetAddresses
      while (addrs.hasMoreElements()) {
        val a = addrs.nextElement()
        if (a is Inet4Address && !a.isLoopbackAddress) {
          val host = a.hostAddress
          if (!host.isNullOrBlank()) return host
        }
      }
    }
    return null
  }

  fun dispose() {
    destroyed = true
    micLevel = 0f
    voiceJob?.cancel()
    voiceJob = null
    runCatching { socket?.close() }
    socket = null
    peers.clear()
    runCatching { audioRecord?.stop(); audioRecord?.release() }
    audioRecord = null
    runCatching { voiceOutTrack?.stop(); voiceOutTrack?.release() }
    voiceOutTrack = null
    scope.cancel()
  }
}
