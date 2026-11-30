package com.example.gles.network

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import com.example.model.GameMode
import com.example.model.GamePhase
import com.example.model.PlayerSummary
import com.example.model.RoomRole
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.LinkedBlockingQueue
import kotlin.math.hypot
import kotlin.math.sqrt

data class NativeNetworkStatus(
  val role: RoomRole,
  val roomCode: String,
  val connected: Boolean,
  val message: String,
  val phase: GamePhase,
  val players: List<PlayerSummary>,
)

interface NativeNetworkCallbacks {
  fun onStatus(status: NativeNetworkStatus)
  fun onPacket(peerId: String, packet: JSONObject)
  fun onPeerLeft(peerId: String)
}

/**
 * Pure Android LAN / Hotspot P2P multiplayer + spatial voice chat manager.
 * - UDP Broadcast discovery on port 47701 (QUICK_MATCH & 4-digit JOIN_ROOM).
 * - Reliable TCP JSON framing for state snapshots, actions, and match events.
 * - Optional low-latency UDP 16kHz PCM voice packets when RECORD_AUDIO permission is granted.
 */
class NativeP2PMultiplayer(
  private val callbacks: NativeNetworkCallbacks,
) : MultiplayerTransport {
  companion object {
    private const val DISCOVERY_PORT = 47701
    private const val VOICE_PORT = 47702
    private const val VOICE_SR = 16_000
    private const val VOICE_FRAME_SAMPLES = 320
  }

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  override val myId: String = "p_${UUID.randomUUID().toString().take(8)}"

  @Volatile var role: RoomRole = RoomRole.SOLO
    private set
  @Volatile var roomCode: String = "YRL"
    private set
  @Volatile var phase: GamePhase = GamePhase.WAITING_LOBBY
    private set
  @Volatile private var playerName: String = "Operatör"
  @Volatile private var destroyed = false
  @Volatile private var maxPlayers = 4
  @Volatile private var isHubMode = false
  @Volatile private var precreatedHostRoom = false

  private var serverSocket: ServerSocket? = null
  private var tcpPort: Int = 0
  private var discoverySocket: DatagramSocket? = null
  private var voiceSocket: DatagramSocket? = null

  private class PeerConn(
    val id: String,
    val socket: Socket,
    val writer: BufferedWriter,
    val sendQueue: LinkedBlockingQueue<String> = LinkedBlockingQueue(256),
    @Volatile var remoteHost: InetAddress? = socket.inetAddress,
    @Volatile var x: Float = 0f,
    @Volatile var z: Float = 0f,
    @Volatile var occluded: Boolean = false,
  )

  private val peers = ConcurrentHashMap<String, PeerConn>()
  private val roster = ConcurrentHashMap<String, PlayerSummary>()
  private var hostConn: PeerConn? = null

  // Listener pos for spatial remote voice attenuation
  @Volatile private var listenerX = 0f
  @Volatile private var listenerZ = 0f

  // Voice recording & playback
  @Volatile var micEnabled: Boolean = false
    private set
  @Volatile var hasMicPermission: Boolean = false
  @Volatile override var micLevel: Float = 0f
    private set
  private var voiceJob: Job? = null
  private var audioRecord: AudioRecord? = null
  private var voiceOutTrack: AudioTrack? = null

  override fun start(
    mode: GameMode,
    requestedRoomCode: String,
    playerName: String,
    micEnabled: Boolean,
    hasMicPermission: Boolean,
    maxPlayers: Int,
    precreatedHostRoom: Boolean,
  ) {
    this.destroyed = false
    this.playerName = playerName.ifBlank { "Operatör" }
    this.hasMicPermission = hasMicPermission
    this.micEnabled = micEnabled && hasMicPermission && mode != GameMode.OFFLINE
    this.maxPlayers = maxPlayers.coerceIn(2, 24)
    this.precreatedHostRoom = precreatedHostRoom
    this.isHubMode = (mode == GameMode.ELEVATOR_HUB)

    if (mode == GameMode.OFFLINE) {
      role = RoomRole.SOLO
      roomCode = "YRL"
      phase = GamePhase.PLAYING
      roster.clear()
      roster[myId] = PlayerSummary(id = myId, name = this.playerName, isHost = true)
      emitStatus(true, "Çevrimdışı Karantina İstasyonu hazır.")
      return
    }

    scope.launch {
      startVoiceEngineIfNeeded()
      when (mode) {
        GameMode.CREATE_ROOM -> startHosting(requestedRoomCode.ifBlank { "1042" })
        GameMode.JOIN_ROOM -> startJoining(requestedRoomCode)
        GameMode.QUICK_MATCH -> startQuickMatch()
        GameMode.ELEVATOR_HUB -> {
          this@NativeP2PMultiplayer.maxPlayers = 24
          val found = probeLanForHost("HUB0", timeoutMs = 1200L)
          if (destroyed) return@launch
          if (found != null) connectToHost(found.first, found.second, found.third)
          else startHosting("HUB0", startPlaying = true)
        }
        GameMode.OFFLINE -> Unit
      }
    }
  }

  private fun startHosting(code: String, startPlaying: Boolean = precreatedHostRoom) {
    val srv = runCatching { ServerSocket(0) }.getOrNull()
    if (srv == null) {
      emitStatus(false, "Host TCP soketi açılamadı.")
      return
    }
    serverSocket = srv
    tcpPort = srv.localPort
    role = RoomRole.HOST
    roomCode = code
    phase = if (startPlaying) GamePhase.PLAYING else GamePhase.WAITING_LOBBY
    roster.clear()
    roster[myId] = PlayerSummary(id = myId, name = playerName, isHost = true)
    emitStatus(
      true,
      if (isHubMode) "Yerel Asansör İstasyonu (#$code) hazır."
      else "Telefonunuz yerel Host (#$code) olarak hazır.",
    )

    // Discovery responder thread
    scope.launch {
      runCatching {
        val ds = DatagramSocket(null).apply {
          reuseAddress = true
          broadcast = true
          bind(InetSocketAddress(DISCOVERY_PORT))
          soTimeout = 500
        }
        discoverySocket = ds
        val buf = ByteArray(1024)
        while (!destroyed && isActive) {
          val pkt = DatagramPacket(buf, buf.size)
          try {
            ds.receive(pkt)
            val msg = String(pkt.data, 0, pkt.length, Charsets.UTF_8).trim()
            if (msg.startsWith("FRK0_PROBE|")) {
              val reqCode = msg.substringAfter("FRK0_PROBE|").trim()
              val match = (reqCode == "ANY" && roomCode != "HUB0") || reqCode == roomCode
              val joinablePhase = phase == GamePhase.WAITING_LOBBY || isHubMode || precreatedHostRoom
              if (match) {
                val reply = JSONObject().apply {
                  put("type", "PROBE_REPLY")
                  put("code", roomCode)
                  put("open", joinablePhase && roster.size < maxPlayers)
                  put("count", roster.size)
                  put("tcpPort", tcpPort)
                  put("hostId", myId)
                }.toString().toByteArray(Charsets.UTF_8)
                ds.send(DatagramPacket(reply, reply.size, pkt.address, pkt.port))
              }
            }
          } catch (_: SocketTimeoutException) {
          }
        }
      }
    }

    // TCP accept loop
    scope.launch {
      while (!destroyed && isActive && !srv.isClosed) {
        val sock = runCatching { srv.accept() }.getOrNull() ?: break
        handleIncomingClientSocket(sock)
      }
    }
  }

  private fun handleIncomingClientSocket(sock: Socket) {
    scope.launch {
      runCatching {
        sock.tcpNoDelay = true
        val reader = BufferedReader(InputStreamReader(sock.getInputStream(), Charsets.UTF_8))
        val writer = BufferedWriter(OutputStreamWriter(sock.getOutputStream(), Charsets.UTF_8))
        val firstLine = reader.readLine() ?: run { sock.close(); return@launch }
        val hello = JSONObject(firstLine)
        if (hello.optString("type") != "HELLO") {
          sock.close()
          return@launch
        }
        val peerId = hello.optString("id").ifBlank { "c_${UUID.randomUUID().toString().take(6)}" }
        val peerName = hello.optString("name", "Operatör")
        val joinablePhase = phase == GamePhase.WAITING_LOBBY || isHubMode || precreatedHostRoom
        if (roster.size >= maxPlayers || !joinablePhase) {
          val rej = JSONObject().apply {
            put("type", "REJECT")
            put("reason", "Oda dolu veya oyun çoktan başladı.")
          }.toString()
          writer.write(rej)
          writer.newLine()
          writer.flush()
          sock.close()
          return@launch
        }

        val conn = PeerConn(peerId, sock, writer)
        peers[peerId] = conn
        roster[peerId] = PlayerSummary(id = peerId, name = peerName, isHost = false)
        startWriterLoop(conn)
        broadcastRoster()
        emitStatus(true, "$peerName odaya katıldı.")
        runReaderLoop(conn, reader)
      }
    }
  }

  private suspend fun startQuickMatch() {
    role = RoomRole.CLIENT
    roomCode = "OTO"
    phase = GamePhase.WAITING_LOBBY
    emitStatus(false, "Yerel ağda açık oda taranıyor...")

    val found = probeLanForHost("ANY", timeoutMs = 1600L)
    if (destroyed) return
    if (found != null) {
      connectToHost(found.first, found.second, found.third)
    } else {
      val autoCode = (1000 + (System.currentTimeMillis() % 8999)).toInt().toString()
      startHosting(autoCode)
    }
  }

  private suspend fun startJoining(targetCode: String) {
    role = RoomRole.CLIENT
    roomCode = targetCode
    phase = if (precreatedHostRoom) GamePhase.PLAYING else GamePhase.WAITING_LOBBY
    emitStatus(false, "#$targetCode kodlu Host aranıyor...")

    val found = probeLanForHost(targetCode, timeoutMs = 4500L)
    if (destroyed) return
    if (found == null) {
      emitStatus(false, "#$targetCode odası yerel ağda bulunamadı.")
      return
    }
    connectToHost(found.first, found.second, found.third)
  }

  private suspend fun probeLanForHost(targetCode: String, timeoutMs: Long): Triple<InetAddress, Int, String>? {
    return runCatching {
      val ds = DatagramSocket().apply {
        broadcast = true
        soTimeout = 350
      }
      val payload = "FRK0_PROBE|$targetCode".toByteArray(Charsets.UTF_8)
      val bcastAddrs = collectBroadcastAddresses()
      val deadline = System.currentTimeMillis() + timeoutMs
      val buf = ByteArray(1024)
      var result: Triple<InetAddress, Int, String>? = null

      while (System.currentTimeMillis() < deadline && !destroyed && result == null) {
        for (addr in bcastAddrs) {
          runCatching { ds.send(DatagramPacket(payload, payload.size, addr, DISCOVERY_PORT)) }
        }
        val recvPkt = DatagramPacket(buf, buf.size)
        try {
          ds.receive(recvPkt)
          val txt = String(recvPkt.data, 0, recvPkt.length, Charsets.UTF_8)
          val obj = JSONObject(txt)
          if (obj.optString("type") == "PROBE_REPLY" && obj.optBoolean("open", false)) {
            val code = obj.optString("code", targetCode)
            val port = obj.optInt("tcpPort", 0)
            if (port > 0) {
              result = Triple(recvPkt.address, port, code)
            }
          }
        } catch (_: SocketTimeoutException) {
        }
        if (result == null) delay(150L)
      }
      ds.close()
      result
    }.getOrNull()
  }

  private fun connectToHost(addr: InetAddress, port: Int, resolvedCode: String) {
    val sock = runCatching {
      Socket().apply {
        tcpNoDelay = true
        connect(InetSocketAddress(addr, port), 5000)
      }
    }.getOrNull()

    if (sock == null) {
      emitStatus(false, "Host bağlantısı kurulamadı.")
      return
    }

    role = RoomRole.CLIENT
    roomCode = resolvedCode
    val reader = BufferedReader(InputStreamReader(sock.getInputStream(), Charsets.UTF_8))
    val writer = BufferedWriter(OutputStreamWriter(sock.getOutputStream(), Charsets.UTF_8))
    val conn = PeerConn("HOST", sock, writer, remoteHost = addr)
    hostConn = conn
    peers["HOST"] = conn
    startWriterLoop(conn)

    val hello = JSONObject().apply {
      put("type", "HELLO")
      put("id", myId)
      put("name", playerName)
    }
    sendPacketToConn(conn, hello)
    emitStatus(true, "#$resolvedCode odasına bağlanıldı.")
    runReaderLoop(conn, reader)
  }

  private fun startWriterLoop(conn: PeerConn) {
    scope.launch {
      while (!destroyed && !conn.socket.isClosed) {
        val line = runCatching { conn.sendQueue.take() }.getOrNull() ?: break
        val ok = runCatching {
          conn.writer.write(line)
          conn.writer.newLine()
          conn.writer.flush()
        }.isSuccess
        if (!ok) break
      }
    }
  }

  private fun runReaderLoop(conn: PeerConn, reader: BufferedReader) {
    try {
      while (!destroyed && !conn.socket.isClosed) {
        val line = reader.readLine() ?: break
        if (line.isBlank()) continue
        val obj = runCatching { JSONObject(line) }.getOrNull() ?: continue
        handleIncomingPacket(conn, obj)
      }
    } finally {
      peers.remove(conn.id)
      roster.remove(conn.id)
      runCatching { conn.socket.close() }
      callbacks.onPeerLeft(conn.id)
      if (role == RoomRole.HOST) {
        broadcastRoster()
      } else if (conn === hostConn) {
        hostConn = null
        emitStatus(false, "Host bağlantısı koptu.")
      }
    }
  }

  private fun handleIncomingPacket(conn: PeerConn, pkt: JSONObject) {
    val type = pkt.optString("type")
    when (type) {
      "ROSTER" -> {
        val arr = pkt.optJSONArray("players") ?: JSONArray()
        roster.clear()
        for (i in 0 until arr.length()) {
          val p = arr.optJSONObject(i) ?: continue
          val pid = p.optString("id")
          roster[pid] = PlayerSummary(
            id = pid,
            name = p.optString("name", "Operatör"),
            isHost = p.optBoolean("isHost", false),
            alive = p.optBoolean("alive", true),
            sanity = p.optInt("sanity", 100),
            isSpeaking = p.optBoolean("isSpeaking", false),
          )
        }
        emitStatus(true, "Ekip güncellendi.")
      }
      "REJECT" -> {
        emitStatus(false, pkt.optString("reason", "Odaya girilemedi."))
      }
      "HUB_STATE", "ELEVATOR_UPDATE", "MONSTER_STATE", "PLAYER_HIT", "MIMIC_EVENT" -> {
        if (role == RoomRole.HOST) {
          val raw = pkt.toString()
          for (other in peers.values) {
            if (other !== conn) other.sendQueue.offer(raw)
          }
        }
        callbacks.onPacket(pkt.optString("id").ifBlank { conn.id }, pkt)
      }
      else -> callbacks.onPacket(conn.id, pkt)
    }
  }

  override fun broadcastRoster() {
    val list = roster.values.toList()
    val arr = JSONArray()
    for (p in list) {
      arr.put(
        JSONObject().apply {
          put("id", p.id)
          put("name", p.name)
          put("isHost", p.isHost)
          put("alive", p.alive)
          put("sanity", p.sanity)
          put("isSpeaking", p.isSpeaking)
        }
      )
    }
    broadcast(JSONObject().apply { put("type", "ROSTER"); put("players", arr) })
    emitStatus(
      true,
      if (isHubMode) "Asansör İstasyonu • ${list.size} operatör"
      else "Host aktif • ${list.size}/$maxPlayers oyuncu",
    )
  }

  fun updatePhase(newPhase: GamePhase, message: String) {
    phase = newPhase
    emitStatus(true, message)
  }

  fun updatePeerPosition(peerId: String, x: Float, z: Float, occluded: Boolean) {
    peers[peerId]?.let {
      it.x = x
      it.z = z
      it.occluded = occluded
    }
  }

  override fun updateListenerPosition(x: Float, z: Float) {
    listenerX = x
    listenerZ = z
  }

  fun broadcast(packet: JSONObject) {
    val json = packet.toString()
    for (c in peers.values) {
      c.sendQueue.offer(json)
    }
  }

  fun sendToHost(packet: JSONObject) {
    val h = hostConn ?: peers.values.firstOrNull() ?: return
    sendPacketToConn(h, packet)
  }

  private fun sendPacketToConn(conn: PeerConn, packet: JSONObject) {
    conn.sendQueue.offer(packet.toString())
  }

  fun rosterSnapshot(): List<PlayerSummary> = roster.values.toList()

  fun updateRosterVital(id: String, alive: Boolean, sanity: Int, isSpeaking: Boolean) {
    val cur = roster[id] ?: return
    roster[id] = cur.copy(alive = alive, sanity = sanity, isSpeaking = isSpeaking)
  }

  private fun emitStatus(connected: Boolean, message: String) {
    callbacks.onStatus(
      NativeNetworkStatus(
        role = role,
        roomCode = roomCode,
        connected = connected,
        message = message,
        phase = phase,
        players = roster.values.toList(),
      )
    )
  }

  // --- Optional UDP Voice Chat ---

  fun setMicEnabled(enabled: Boolean) {
    micEnabled = enabled && hasMicPermission && role != RoomRole.SOLO
    if (!micEnabled) micLevel = 0f
  }

  @SuppressLint("MissingPermission")
  private fun startVoiceEngineIfNeeded() {
    if (voiceJob != null || role == RoomRole.SOLO) return
    voiceJob = scope.launch {
      val vSock = runCatching {
        DatagramSocket(null).apply {
          reuseAddress = true
          bind(InetSocketAddress(VOICE_PORT))
          soTimeout = 100
        }
      }.getOrNull() ?: return@launch
      voiceSocket = vSock

      val outMin = AudioTrack.getMinBufferSize(
        VOICE_SR,
        AudioFormat.CHANNEL_OUT_MONO,
        AudioFormat.ENCODING_PCM_16BIT,
      ).coerceAtLeast(VOICE_FRAME_SAMPLES * 4)

      val outTrack = runCatching {
        AudioTrack.Builder()
          .setAudioAttributes(
            AudioAttributes.Builder()
              .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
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
          .setTransferMode(AudioTrack.MODE_STREAM)
          .setBufferSizeInBytes(outMin)
          .build().apply { play() }
      }.getOrNull()
      voiceOutTrack = outTrack

      // Receiver coroutine
      val recvJob = launch {
        val buf = ByteArray(1400)
        val pcmShorts = ShortArray(VOICE_FRAME_SAMPLES)
        while (!destroyed && isActive) {
          val pkt = DatagramPacket(buf, buf.size)
          try {
            vSock.receive(pkt)
            if (pkt.length < 16) continue
            // Header: "FRK0V|" + 8 char peerId + "|" + PCM16 LE samples
            val header = String(pkt.data, 0, 15, Charsets.UTF_8)
            if (!header.startsWith("FRK0V|")) continue
            val senderId = header.substring(6, 14)
            if (senderId == myId.take(8)) continue

            val peer = peers.values.firstOrNull { it.id.startsWith(senderId) }
            val dist = if (peer != null) hypot(peer.x - listenerX, peer.z - listenerZ) else 8f
            if (dist > 26f) continue
            val atten = (2.8f / (2.8f + 1.4f * (dist - 2.8f).coerceAtLeast(0f))) *
              (if (peer?.occluded == true) 0.45f else 1f)

            val pcmOffset = 15
            val sampleCount = ((pkt.length - pcmOffset) / 2).coerceAtMost(pcmShorts.size)
            for (i in 0 until sampleCount) {
              val lo = pkt.data[pcmOffset + i * 2].toInt() and 0xFF
              val hi = pkt.data[pcmOffset + i * 2 + 1].toInt() shl 8
              val raw = (hi or lo).toShort().toFloat()
              pcmShorts[i] = (raw * atten).toInt().coerceIn(-32767, 32767).toShort()
            }
            runCatching { outTrack?.write(pcmShorts, 0, sampleCount) }
          } catch (_: SocketTimeoutException) {
          }
        }
      }

      // Sender loop (if RECORD_AUDIO granted)
      if (hasMicPermission) {
        val inMin = AudioRecord.getMinBufferSize(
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
            inMin,
          )
        }.getOrNull()
        audioRecord = rec

        if (rec != null && rec.state == AudioRecord.STATE_INITIALIZED) {
          runCatching { rec.startRecording() }
          val readBuf = ShortArray(VOICE_FRAME_SAMPLES)
          val sendBuf = ByteArray(15 + VOICE_FRAME_SAMPLES * 2)
          val hdr = "FRK0V|${myId.take(8).padEnd(8, '_')}|".toByteArray(Charsets.UTF_8)
          System.arraycopy(hdr, 0, sendBuf, 0, 15)

          while (!destroyed && isActive) {
            val n = runCatching { rec.read(readBuf, 0, readBuf.size) }.getOrDefault(-1)
            if (n <= 0) {
              if (destroyed) break
              delay(15L)
              continue
            }
            if (!micEnabled) {
              micLevel = 0f
              delay(30L)
              continue
            }
            var sumSq = 0.0
            for (i in 0 until n) {
              val norm = readBuf[i] / 32768.0
              sumSq += norm * norm
              sendBuf[15 + i * 2] = (readBuf[i].toInt() and 0xFF).toByte()
              sendBuf[15 + i * 2 + 1] = ((readBuf[i].toInt() shr 8) and 0xFF).toByte()
            }
            val rms = sqrt(sumSq / n).toFloat()
            micLevel = (rms * 3.8f).coerceIn(0f, 1f)
            if (micLevel > 0.04f) {
              val len = 15 + n * 2
              for (p in peers.values) {
                val addr = p.remoteHost ?: continue
                runCatching { vSock.send(DatagramPacket(sendBuf, len, addr, VOICE_PORT)) }
              }
            }
          }
        }
      }

      recvJob.join()
    }
  }

  private fun collectBroadcastAddresses(): List<InetAddress> {
    val result = LinkedHashSet<InetAddress>()
    runCatching { result.add(InetAddress.getByName("255.255.255.255")) }
    runCatching {
      val ifaces = NetworkInterface.getNetworkInterfaces()
      while (ifaces.hasMoreElements()) {
        val ni = ifaces.nextElement()
        if (!ni.isUp || ni.isLoopback) continue
        for (ia in ni.interfaceAddresses) {
          if (ia.address is Inet4Address) {
            ia.broadcast?.let { result.add(it) }
          }
        }
      }
    }
    return result.toList()
  }

  override fun startMatchHost(seed: Int) {
    if (role != RoomRole.HOST) return
    phase = GamePhase.PLAYING
    broadcast(
      JSONObject().apply {
        put("type", "START_MATCH")
        put("seed", seed)
      }
    )
    emitStatus(true, "Operasyon başladı.")
  }

  override fun sendClientState(
    x: Float,
    z: Float,
    yaw: Float,
    crouching: Boolean,
    flashlightOn: Boolean,
    uvMode: Boolean,
    alive: Boolean,
    hiding: Boolean,
    sprinting: Boolean,
    sanity: Float,
    micLevel: Float,
  ) {
    sendToHost(
      JSONObject().apply {
        put("type", "CLIENT_STATE")
        put("id", myId)
        put("x", x.toDouble())
        put("z", z.toDouble())
        put("yaw", yaw.toDouble())
        put("crouching", crouching)
        put("flashlightOn", flashlightOn)
        put("uvMode", uvMode)
        put("alive", alive)
        put("hiding", hiding)
        put("sprinting", sprinting)
        put("sanity", sanity.toInt())
        put("micLevel", micLevel.toDouble())
      }
    )
  }

  override fun sendHostSnapshot(snapshot: JSONObject) {
    broadcast(
      JSONObject().apply {
        put("type", "HOST_SNAPSHOT")
        put("snapshot", snapshot)
      }
    )
  }

  override fun sendHubState(x: Float, z: Float, yaw: Float, elevatorId: String) {
    val pkt = JSONObject().apply {
      put("type", "HUB_STATE")
      put("id", myId)
      put("name", playerName)
      put("x", x.toDouble())
      put("z", z.toDouble())
      put("yaw", yaw.toDouble())
      put("elevatorId", elevatorId)
    }
    if (role == RoomRole.HOST) broadcast(pkt) else sendToHost(pkt)
  }

  override fun sendElevatorControl(
    elevId: String,
    phase: String,
    countdownEndsAtMs: Long,
    targetRoomCode: String,
    targetHostUid: String,
    targetSeed: Int,
    riderUids: List<String>,
  ) {
    val pkt = JSONObject().apply {
      put("type", "ELEVATOR_UPDATE")
      put("elevId", elevId)
      put("capacity", when (elevId) { "elev_1" -> 2; "elev_2" -> 4; "elev_3" -> 8; else -> 15 })
      put("controllerUid", if (phase == "IDLE") "" else myId)
      put("phase", phase)
      put("countdownEndsAtMs", countdownEndsAtMs)
      put("targetRoomCode", targetRoomCode)
      put("targetHostUid", targetHostUid)
      put("targetSeed", targetSeed)
      put("riderUids", JSONArray(riderUids))
    }
    if (role == RoomRole.HOST) broadcast(pkt) else sendToHost(pkt)
    callbacks.onPacket(myId, pkt)
  }

  override fun createElevatorMatchRoom(
    roomCode: String,
    seed: Int,
    maxPlayers: Int,
    onResult: (Boolean) -> Unit,
  ) {
    onResult(true)
  }

  override fun sendMonsterState(monsterName: String, x: Float, z: Float, yaw: Float, state: String) {
    val pkt = JSONObject().apply {
      put("type", "MONSTER_STATE")
      put("monsterName", monsterName)
      put("x", x.toDouble())
      put("z", z.toDouble())
      put("yaw", yaw.toDouble())
      put("state", state)
    }
    if (role == RoomRole.HOST) broadcast(pkt) else sendToHost(pkt)
  }

  override fun sendAction(action: JSONObject) {
    val pkt = JSONObject().apply {
      put("type", "ACTION")
      put("action", action)
    }
    if (role == RoomRole.HOST) broadcast(pkt) else sendToHost(pkt)
  }

  override fun sendFlareEvent(ox: Float, oy: Float, oz: Float, dx: Float, dy: Float, dz: Float) {
    val pkt = JSONObject().apply {
      put("type", "FLARE_EVENT")
      put("ox", ox.toDouble())
      put("oy", oy.toDouble())
      put("oz", oz.toDouble())
      put("dx", dx.toDouble())
      put("dy", dy.toDouble())
      put("dz", dz.toDouble())
    }
    if (role == RoomRole.HOST) broadcast(pkt) else sendToHost(pkt)
  }

  override fun sendPlayerHit(targetId: String, monsterName: String) {
    val pkt = JSONObject().apply {
      put("type", "PLAYER_HIT")
      put("targetId", targetId)
      put("monsterName", monsterName)
    }
    if (role == RoomRole.HOST) broadcast(pkt) else sendToHost(pkt)
  }

  override fun sendMimicEvent(speakerName: String, x: Float, z: Float) {
    val pkt = JSONObject().apply {
      put("type", "MIMIC_EVENT")
      put("speakerName", speakerName)
      put("x", x.toDouble())
      put("z", z.toDouble())
    }
    if (role == RoomRole.HOST) broadcast(pkt) else sendToHost(pkt)
  }

  override fun sendMatchOver(escaped: Boolean, reason: String) {
    if (role != RoomRole.HOST) return
    phase = GamePhase.GAME_OVER
    broadcast(
      JSONObject().apply {
        put("type", "MATCH_OVER")
        put("escaped", escaped)
        put("reason", reason)
      }
    )
  }

  override fun updateVoiceSettings(enabled: Boolean, hasPermission: Boolean) {
    hasMicPermission = hasPermission
    setMicEnabled(enabled)
  }

  override fun dispose() {
    destroy()
  }

  fun destroy() {
    destroyed = true
    micLevel = 0f
    voiceJob?.cancel()
    voiceJob = null
    runCatching { discoverySocket?.close() }
    discoverySocket = null
    runCatching { voiceSocket?.close() }
    voiceSocket = null
    runCatching { serverSocket?.close() }
    serverSocket = null
    for (p in peers.values) {
      runCatching { p.socket.close() }
    }
    peers.clear()
    roster.clear()
    hostConn = null
    runCatching { audioRecord?.stop(); audioRecord?.release() }
    audioRecord = null
    runCatching { voiceOutTrack?.stop(); voiceOutTrack?.release() }
    voiceOutTrack = null
    scope.cancel()
  }
}
