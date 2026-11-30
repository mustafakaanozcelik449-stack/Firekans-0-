package com.example.gles.network

import android.content.Context
import androidx.annotation.Keep
import com.example.R
import com.example.data.OperationType
import com.example.data.handleFirestoreError
import com.example.model.GameDifficulty
import com.example.model.GameMode
import com.example.model.GamePhase
import com.example.model.PlayerSummary
import com.example.model.RoomRole
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.ServerTimestamp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random

@Keep
@IgnoreExtraProperties
data class OnlineRoomDoc(
  @DocumentId val id: String = "",
  val hostUid: String = "",
  val roomCode: String = "",
  val mode: String = "QUICK_MATCH",
  val phase: String = "WAITING_LOBBY",
  val publicRoom: Boolean = true,
  val seed: Long = 424242L,
  val difficulty: String = "NORMAL",
  val memberUids: List<String> = emptyList(),
  val playerCount: Long = 1L,
  val maxPlayers: Long = 4L,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class RoomPlayerDoc(
  @DocumentId val id: String = "",
  val playerUid: String = "",
  val roomId: String = "",
  val name: String = "Operatör",
  val hostRole: Boolean = false,
  val x: Double = 0.0,
  val z: Double = 0.0,
  val yaw: Double = 0.0,
  val crouching: Boolean = false,
  val flashlightOn: Boolean = true,
  val uvMode: Boolean = false,
  val alive: Boolean = true,
  val hiding: Boolean = false,
  val sprinting: Boolean = false,
  val sanity: Long = 100L,
  val stunIp: String = "",
  val stunPort: Long = 0L,
  val lanIp: String = "",
  val lanPort: Long = 0L,
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class HubOccupantDoc(
  @DocumentId val id: String = "",
  val playerUid: String = "",
  val hubId: String = "hub_01",
  val name: String = "Operatör",
  val x: Double = 0.0,
  val z: Double = 6.5,
  val yaw: Double = 0.0,
  val elevatorId: String = "",
  val stunIp: String = "",
  val stunPort: Long = 0L,
  val lanIp: String = "",
  val lanPort: Long = 0L,
  val heartbeatMs: Long = 0L,
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class HubElevatorDoc(
  @DocumentId val id: String = "",
  val elevId: String = "",
  val hubId: String = "hub_01",
  val capacity: Long = 4L,
  val controllerUid: String = "",
  val phase: String = "IDLE",
  val countdownEndsAtMs: Long = 0L,
  val targetRoomCode: String = "",
  val targetHostUid: String = "",
  val targetSeed: Long = 0L,
  val riderUids: List<String> = emptyList(),
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

/**
 * Pure-Android internet multiplayer transport powered by:
 * 1) Firebase Firestore for authenticated room discovery, signaling & STUN endpoint exchange.
 * 2) Google STUN (stun.l.google.com:19302) + UDP Hole Punching for zero-quota direct phone-to-phone
 *    gameplay packets and 16kHz 3D spatial voice chat.
 * 3) Seamless automatic Firestore fallback if a strict carrier CGNAT blocks UDP hole punching.
 */
class FirebaseOnlineMultiplayer(
  private val db: FirebaseFirestore,
  private val callbacks: NativeNetworkCallbacks,
  private val difficulty: GameDifficulty = GameDifficulty.NORMAL,
  private val auth: FirebaseAuth = Firebase.auth,
) : MultiplayerTransport {

  constructor(
    context: Context,
    callbacks: NativeNetworkCallbacks,
    difficulty: GameDifficulty = GameDifficulty.NORMAL,
  ) : this(
    db =
      FirebaseFirestore.getInstance(
        context.applicationContext.getString(R.string.firestore_database_id)
      ),
    callbacks = callbacks,
    difficulty = difficulty,
  )

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  override val myId: String
    get() = auth.currentUser?.uid?.takeIf { it.isNotBlank() } ?: "unauthenticated"

  override val micLevel: Float
    get() = stunP2p?.micLevel ?: 0f

  @Volatile private var role: RoomRole = RoomRole.SOLO
  @Volatile private var roomCode: String = "OTO"
  @Volatile private var roomId: String = ""
  @Volatile private var hostUid: String = ""
  @Volatile private var phase: GamePhase = GamePhase.WAITING_LOBBY
  @Volatile private var playerName: String = "Operatör"
  @Volatile private var destroyed = false
  @Volatile private var matchStartedLocally = false
  @Volatile private var currentMicEnabled = false
  @Volatile private var currentHasMicPermission = false
  @Volatile private var maxPlayers = 4
  @Volatile private var isHubMode = false
  @Volatile private var precreatedHostRoom = false
  private val hubId = "hub_01"

  @Volatile private var myHubX = 0f
  @Volatile private var myHubZ = 6.5f
  @Volatile private var myHubYaw = 0f
  @Volatile private var myHubElevId = ""
  @Volatile private var lastWrittenElevId = ""
  @Volatile private var hubOccCreated = false

  @Volatile private var stunP2p: StunP2pHolePuncher? = null
  @Volatile private var lastStunEndpoint = StunEndpoint()

  private val roster = ConcurrentHashMap<String, PlayerSummary>()
  private val processedActionIds = ConcurrentHashMap.newKeySet<String>()

  private var roomListener: ListenerRegistration? = null
  private var playersListener: ListenerRegistration? = null
  private var worldListener: ListenerRegistration? = null
  private var actionsListener: ListenerRegistration? = null
  private var hubOccupantsListener: ListenerRegistration? = null
  private var hubElevatorsListener: ListenerRegistration? = null

  @Volatile private var lastClientWriteMs = 0L
  @Volatile private var lastHostWriteMs = 0L
  @Volatile private var lastClientUdpMs = 0L
  @Volatile private var lastHostUdpMs = 0L
  @Volatile private var lastHubWriteMs = 0L
  @Volatile private var lastHubUdpMs = 0L

  private fun requireUserId(): String =
    auth.currentUser?.uid?.takeIf { it.isNotBlank() }
      ?: throw IllegalStateException("Google hesabıyla giriş yapılmadan çevrimiçi eşleşme kurulamaz.")

  override fun start(
    mode: GameMode,
    requestedRoomCode: String,
    playerName: String,
    micEnabled: Boolean,
    hasMicPermission: Boolean,
    maxPlayers: Int,
    precreatedHostRoom: Boolean,
  ) {
    this.playerName = playerName.trim().ifBlank { "Operatör" }.take(24)
    this.currentMicEnabled = micEnabled
    this.currentHasMicPermission = hasMicPermission
    this.maxPlayers = maxPlayers.coerceIn(2, 15)
    this.precreatedHostRoom = precreatedHostRoom
    this.isHubMode = (mode == GameMode.ELEVATOR_HUB)

    if (mode == GameMode.OFFLINE) {
      role = RoomRole.SOLO
      roomCode = "YRL"
      phase = GamePhase.PLAYING
      emitStatus(true, "Çevrimdışı Karantina İstasyonu hazır.")
      return
    }

    val uid = auth.currentUser?.uid
    if (uid.isNullOrBlank()) {
      role = RoomRole.CLIENT
      roomCode = requestedRoomCode.ifBlank { "OTO" }
      phase = GamePhase.WAITING_LOBBY
      emitStatus(false, "İnternet eşleşmesi için Google ile giriş yapılması gerekiyor.")
      return
    }

    startStunHolePuncher(uid, micEnabled, hasMicPermission)

    scope.launch {
      try {
        upsertUserProfile(uid, this@FirebaseOnlineMultiplayer.playerName)
        when (mode) {
          GameMode.QUICK_MATCH -> startOnlineQuickMatch(uid)
          GameMode.CREATE_ROOM ->
            startOnlineHostRoom(
              uid = uid,
              rawCode = requestedRoomCode,
              publicRoom = false,
              roomMaxPlayers = this@FirebaseOnlineMultiplayer.maxPlayers,
              precreated = precreatedHostRoom,
            )
          GameMode.JOIN_ROOM -> joinOnlineRoomByCode(uid, requestedRoomCode)
          GameMode.ELEVATOR_HUB -> startOnlineElevatorHub(uid)
          GameMode.OFFLINE -> Unit
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        emitStatus(false, e.localizedMessage ?: "Çevrimiçi bağlantı kurulamadı.")
      }
    }
  }

  private fun startStunHolePuncher(uid: String, micEnabled: Boolean, hasMicPermission: Boolean) {
    stunP2p?.dispose()
    val puncher =
      StunP2pHolePuncher(
        myId = uid,
        onDirectPacket = { peerId, packet -> handleDirectUdpPacket(uid, peerId, packet) },
        onTunnelChanged = { _ -> emitRoomRosterStatus() },
      )
    stunP2p = puncher
    puncher.start(micEnabled = micEnabled, hasMicPermission = hasMicPermission) { ep ->
      lastStunEndpoint = ep
      if (!destroyed) {
        if (isHubMode) {
          scope.launch { updateOwnHubStunEndpoint(uid, ep) }
        } else if (roomId.isNotBlank()) {
          scope.launch { updateOwnStunEndpoint(uid, ep) }
        }
      }
    }
  }

  private fun handleDirectUdpPacket(uid: String, peerId: String, packet: JSONObject) {
    if (destroyed) return
    val actionId = packet.optString("actionId")
    if (actionId.isNotBlank() && !processedActionIds.add(actionId)) return

    when (packet.optString("type")) {
      "START_MATCH" -> {
        if (role == RoomRole.HOST || matchStartedLocally) return
        matchStartedLocally = true
        phase = GamePhase.PLAYING
        callbacks.onPacket(peerId, packet)
        emitStatus(true, "Operasyon başladı.")
        return
      }
      "HUB_STATE" -> {
        val x = packet.optDouble("x", 0.0).toFloat()
        val z = packet.optDouble("z", 6.5).toFloat()
        stunP2p?.updatePeerPosition(peerId, x, z)
      }
      "CLIENT_STATE" -> {
        val x = packet.optDouble("x", 0.0).toFloat()
        val z = packet.optDouble("z", 0.0).toFloat()
        val alive = packet.optBoolean("alive", true)
        val sanity = packet.optInt("sanity", 100)
        val speaking = packet.optDouble("micLevel", 0.0) > 0.08
        stunP2p?.updatePeerPosition(peerId, x, z)
        roster[peerId]?.let { cur ->
          roster[peerId] = cur.copy(alive = alive, sanity = sanity, isSpeaking = speaking)
        }
      }
      "HOST_SNAPSHOT" -> {
        val snap = packet.optJSONObject("snapshot")
        snap?.optJSONArray("players")?.let { pArr ->
          for (i in 0 until pArr.length()) {
            val po = pArr.optJSONObject(i) ?: continue
            val pid = po.optString("id")
            if (pid.isBlank() || pid == uid) continue
            val x = po.optDouble("x", 0.0).toFloat()
            val z = po.optDouble("z", 0.0).toFloat()
            val alive = po.optBoolean("alive", true)
            val sanity = po.optInt("sanity", 100)
            val speaking = po.optDouble("micLevel", 0.0) > 0.08
            stunP2p?.updatePeerPosition(pid, x, z)
            roster[pid]?.let { cur ->
              roster[pid] = cur.copy(alive = alive, sanity = sanity, isSpeaking = speaking)
            }
          }
        }
      }
    }
    callbacks.onPacket(peerId, packet)
  }

  private suspend fun upsertUserProfile(uid: String, displayName: String) {
    val path = "users/$uid"
    try {
      val docRef = db.collection("users").document(uid)
      val snap = docRef.get().await()
      if (!snap.exists()) {
        docRef.set(
          mapOf(
            "userId" to uid,
            "displayName" to displayName.take(32),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        ).await()
      } else {
        docRef.update(
          mapOf(
            "displayName" to displayName.take(32),
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        ).await()
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, path)
    }
  }

  private suspend fun startOnlineQuickMatch(uid: String) {
    role = RoomRole.CLIENT
    roomCode = "OTO"
    phase = GamePhase.WAITING_LOBBY
    emitStatus(false, "İnternet üzerinden açık istasyon odası aranıyor...")

    val roomsPath = "rooms"
    try {
      val querySnap =
        db.collection(roomsPath)
          .whereEqualTo("publicRoom", true)
          .whereEqualTo("phase", "WAITING_LOBBY")
          .limit(10)
          .get()
          .await()

      val candidates =
        querySnap.documents.mapNotNull { doc ->
          doc.toObject(OnlineRoomDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        }.filter { it.playerCount < it.maxPlayers && it.hostUid != uid }

      for (candidate in candidates) {
        if (destroyed) return
        val joined = tryJoinRoomTransaction(uid, candidate.id)
        if (joined != null) {
          onJoinedRoom(uid, joined)
          return
        }
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.LIST, roomsPath)
    }

    if (destroyed) return
    val autoCode = Random.nextInt(1000, 10000).toString()
    startOnlineHostRoom(uid, autoCode, publicRoom = true)
  }

  private suspend fun startOnlineHostRoom(
    uid: String,
    rawCode: String,
    publicRoom: Boolean,
    roomMaxPlayers: Int = 4,
    precreated: Boolean = false,
  ) {
    var cleanCode = rawCode.filter { it.isDigit() }.take(4)
    if (cleanCode.length != 4) cleanCode = Random.nextInt(1000, 10000).toString()

    if (precreated) {
      val targetId = "room_$cleanCode"
      val docRef = db.collection("rooms").document(targetId)
      val snap = runCatching { docRef.get().await() }.getOrNull()
      val existingRoom = snap?.toObject(OnlineRoomDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
      if (existingRoom != null && existingRoom.hostUid == uid) {
        onJoinedRoom(uid, existingRoom)
        return
      }
    }

    // Try up to 4 candidate room IDs in case a WAITING_LOBBY doc already exists with that 4-digit code
    var createdRoom: OnlineRoomDoc? = null
    val clampedCap = roomMaxPlayers.coerceIn(2, 15).toLong()
    for (attempt in 0 until 4) {
      val tryCode = if (attempt == 0) cleanCode else Random.nextInt(1000, 10000).toString()
      val candidateId = "room_$tryCode"
      val docRef = db.collection("rooms").document(candidateId)
      val path = "rooms/$candidateId"
      try {
        val existing = runCatching { docRef.get().await() }.getOrNull()
        if (existing != null && existing.exists()) {
          val curHost = existing.getString("hostUid")
          val curPhase = existing.getString("phase")
          if (curHost == uid || curPhase == "GAME_OVER") {
            runCatching { docRef.delete().await() }
          } else {
            continue
          }
        }
        val seed = Random.nextInt(100_000, 999_999)
        val payload =
          mapOf(
            "hostUid" to uid,
            "roomCode" to tryCode,
            "mode" to if (publicRoom) "QUICK_MATCH" else "CREATE_ROOM",
            "phase" to "WAITING_LOBBY",
            "publicRoom" to publicRoom,
            "seed" to seed.toLong(),
            "difficulty" to difficulty.name,
            "memberUids" to listOf(uid),
            "playerCount" to 1L,
            "maxPlayers" to clampedCap,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        docRef.set(payload).await()
        createdRoom =
          OnlineRoomDoc(
            id = candidateId,
            hostUid = uid,
            roomCode = tryCode,
            mode = if (publicRoom) "QUICK_MATCH" else "CREATE_ROOM",
            phase = "WAITING_LOBBY",
            publicRoom = publicRoom,
            seed = seed.toLong(),
            difficulty = difficulty.name,
            memberUids = listOf(uid),
            playerCount = 1L,
            maxPlayers = clampedCap,
          )
        break
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        handleFirestoreError(e, OperationType.CREATE, path)
      }
    }

    if (createdRoom == null) {
      emitStatus(false, "Çevrimiçi oda oluşturulamadı. Lütfen tekrar dene.")
      return
    }

    role = RoomRole.HOST
    hostUid = uid
    roomId = createdRoom.id
    roomCode = createdRoom.roomCode
    maxPlayers = createdRoom.maxPlayers.toInt().coerceIn(2, 15)
    phase = GamePhase.WAITING_LOBBY
    roster.clear()
    roster[uid] = PlayerSummary(id = uid, name = playerName, isHost = true)
    writeOwnPlayerDoc(uid, hostRole = true)
    attachRoomListeners(uid, createdRoom.id, isHost = true)
    emitStatus(
      true,
      if (publicRoom) "Açık çevrimiçi oda (#$roomCode) kuruldu. Oyuncular bekleniyor..."
      else "Çevrimiçi Host (#$roomCode) hazır. Arkadaşların her yerden katılabilir.",
    )
  }

  private suspend fun joinOnlineRoomByCode(uid: String, rawCode: String) {
    val cleanCode = rawCode.filter { it.isDigit() }.take(4)
    if (cleanCode.length != 4) {
      emitStatus(false, "Geçersiz 4 haneli oda kodu.")
      return
    }
    role = RoomRole.CLIENT
    roomCode = cleanCode
    phase = if (precreatedHostRoom) GamePhase.PLAYING else GamePhase.WAITING_LOBBY
    emitStatus(false, "#$cleanCode çevrimiçi odası aranıyor...")

    val targetRoomId = "room_$cleanCode"
    var joined: OnlineRoomDoc? = null
    for (attempt in 0 until 4) {
      if (destroyed) return
      joined = tryJoinRoomTransaction(uid, targetRoomId)
      if (joined != null) break
      kotlinx.coroutines.delay(280L)
    }
    if (joined == null) {
      emitStatus(false, "#$cleanCode kodlu açık çevrimiçi oda bulunamadı veya dolu.")
      return
    }
    onJoinedRoom(uid, joined)
  }

  private suspend fun tryJoinRoomTransaction(uid: String, targetRoomId: String): OnlineRoomDoc? {
    val path = "rooms/$targetRoomId"
    return try {
      val docRef = db.collection("rooms").document(targetRoomId)
      db.runTransaction { tx ->
        val snap = tx.get(docRef)
        if (!snap.exists()) return@runTransaction null
        val room =
          snap.toObject(OnlineRoomDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            ?: return@runTransaction null
        val joinable = room.phase == "WAITING_LOBBY" || room.mode == "ELEVATOR_BOARD"
        if (!joinable || room.playerCount >= room.maxPlayers) {
          return@runTransaction null
        }
        if (uid in room.memberUids) return@runTransaction room
        val updatedMembers = room.memberUids + uid
        tx.update(
          docRef,
          mapOf(
            "memberUids" to updatedMembers,
            "playerCount" to updatedMembers.size.toLong(),
            "updatedAt" to FieldValue.serverTimestamp(),
          ),
        )
        room.copy(memberUids = updatedMembers, playerCount = updatedMembers.size.toLong())
      }.await()
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      null
    }
  }

  private suspend fun onJoinedRoom(uid: String, room: OnlineRoomDoc) {
    role = if (room.hostUid == uid) RoomRole.HOST else RoomRole.CLIENT
    hostUid = room.hostUid
    roomId = room.id
    roomCode = room.roomCode
    maxPlayers = room.maxPlayers.toInt().coerceIn(2, 15)
    val boardPlaying = room.mode == "ELEVATOR_BOARD" || room.phase == "PLAYING"
    phase = if (boardPlaying) GamePhase.PLAYING else GamePhase.WAITING_LOBBY
    matchStartedLocally = boardPlaying
    roster.clear()
    roster[uid] = PlayerSummary(id = uid, name = playerName, isHost = role == RoomRole.HOST)
    writeOwnPlayerDoc(uid, hostRole = role == RoomRole.HOST)
    attachRoomListeners(uid, room.id, isHost = role == RoomRole.HOST)
    emitStatus(true, "Çevrimiçi #${room.roomCode} odasına bağlanıldı.")
  }

  private suspend fun updateOwnStunEndpoint(uid: String, ep: StunEndpoint) {
    if (roomId.isBlank() || destroyed) return
    val path = "rooms/$roomId/players/$uid"
    try {
      db.collection("rooms").document(roomId).collection("players").document(uid).update(
        mapOf(
          "stunIp" to ep.publicIp.take(64),
          "stunPort" to ep.publicPort.coerceIn(0, 65535).toLong(),
          "lanIp" to ep.localIp.take(64),
          "lanPort" to ep.localPort.coerceIn(0, 65535).toLong(),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).await()
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
      // Initial doc may not exist yet; writeOwnPlayerDoc will carry lastStunEndpoint.
    }
  }

  private suspend fun writeOwnPlayerDoc(
    uid: String,
    hostRole: Boolean,
    x: Float = 0f,
    z: Float = 0f,
    yaw: Float = 0f,
    crouching: Boolean = false,
    flashlightOn: Boolean = true,
    uvMode: Boolean = false,
    alive: Boolean = true,
    hiding: Boolean = false,
    sprinting: Boolean = false,
    sanity: Int = 100,
  ) {
    if (roomId.isBlank() || destroyed) return
    val ep = lastStunEndpoint
    val path = "rooms/$roomId/players/$uid"
    try {
      val ref = db.collection("rooms").document(roomId).collection("players").document(uid)
      val payload =
        mapOf(
          "playerUid" to uid,
          "roomId" to roomId,
          "name" to playerName.take(24),
          "hostRole" to hostRole,
          "x" to x.toDouble(),
          "z" to z.toDouble(),
          "yaw" to yaw.toDouble(),
          "crouching" to crouching,
          "flashlightOn" to flashlightOn,
          "uvMode" to uvMode,
          "alive" to alive,
          "hiding" to hiding,
          "sprinting" to sprinting,
          "sanity" to sanity.coerceIn(0, 100).toLong(),
          "stunIp" to ep.publicIp.take(64),
          "stunPort" to ep.publicPort.coerceIn(0, 65535).toLong(),
          "lanIp" to ep.localIp.take(64),
          "lanPort" to ep.localPort.coerceIn(0, 65535).toLong(),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ref.set(payload).await()
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      if (auth.currentUser?.uid == uid) {
        handleFirestoreError(e, OperationType.WRITE, path)
      }
    }
  }

  private fun attachRoomListeners(uid: String, targetRoomId: String, isHost: Boolean) {
    detachListeners()
    val roomRef = db.collection("rooms").document(targetRoomId)

    roomListener =
      roomRef.addSnapshotListener { snap, err ->
        if (err != null) {
          if (auth.currentUser?.uid == uid && !destroyed) {
            handleFirestoreError(err, OperationType.GET, "rooms/$targetRoomId")
          }
          return@addSnapshotListener
        }
        if (snap == null || !snap.exists()) {
          if (!destroyed) emitStatus(false, "Oda Host tarafından kapatıldı.")
          return@addSnapshotListener
        }
        val room =
          snap.toObject(OnlineRoomDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            ?: return@addSnapshotListener
        hostUid = room.hostUid
        val nextPhase =
          GamePhase.entries.firstOrNull { it.name == room.phase } ?: GamePhase.WAITING_LOBBY
        if (nextPhase == GamePhase.PLAYING && !matchStartedLocally && !isHost) {
          matchStartedLocally = true
          phase = GamePhase.PLAYING
          callbacks.onPacket(
            room.hostUid,
            JSONObject().apply {
              put("type", "START_MATCH")
              put("seed", room.seed.toInt())
            },
          )
          emitStatus(true, "Operasyon başladı.")
        }
      }

    playersListener =
      roomRef.collection("players").addSnapshotListener { qSnap, err ->
        if (err != null) {
          if (auth.currentUser?.uid == uid && !destroyed) {
            handleFirestoreError(err, OperationType.LIST, "rooms/$targetRoomId/players")
          }
          return@addSnapshotListener
        }
        if (qSnap == null || destroyed) return@addSnapshotListener
        val docs =
          qSnap.toObjects(
            RoomPlayerDoc::class.java,
            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
          )
        val seenIds = HashSet<String>()
        for (p in docs) {
          seenIds.add(p.playerUid)
          if (p.hostRole) hostUid = p.playerUid
          val existingSummary = roster[p.playerUid]
          val directTunnel = p.playerUid != uid && stunP2p?.hasVerifiedTunnel(p.playerUid) == true
          roster[p.playerUid] =
            PlayerSummary(
              id = p.playerUid,
              name = p.name,
              isHost = p.hostRole,
              alive = if (directTunnel && existingSummary != null) existingSummary.alive else p.alive,
              sanity = if (directTunnel && existingSummary != null) existingSummary.sanity else p.sanity.toInt(),
              isSpeaking = if (directTunnel && existingSummary != null) existingSummary.isSpeaking else false,
            )
          if (p.playerUid != uid) {
            stunP2p?.registerPeerEndpoint(
              peerId = p.playerUid,
              publicIp = p.stunIp,
              publicPort = p.stunPort.toInt(),
              localIp = p.lanIp,
              localPort = p.lanPort.toInt(),
            )
            if (!directTunnel) {
              stunP2p?.updatePeerPosition(p.playerUid, p.x.toFloat(), p.z.toFloat())
              callbacks.onPacket(
                p.playerUid,
                JSONObject().apply {
                  put("type", "CLIENT_STATE")
                  put("id", p.playerUid)
                  put("x", p.x)
                  put("z", p.z)
                  put("yaw", p.yaw)
                  put("crouching", p.crouching)
                  put("flashlightOn", p.flashlightOn)
                  put("uvMode", p.uvMode)
                  put("alive", p.alive)
                  put("hiding", p.hiding)
                  put("sprinting", p.sprinting)
                  put("sanity", p.sanity.toInt())
                  put("micLevel", 0.0)
                },
              )
            }
          }
        }
        val gone = roster.keys.filter { it !in seenIds && it != uid }
        for (id in gone) {
          roster.remove(id)
          stunP2p?.removePeer(id)
          callbacks.onPeerLeft(id)
        }
        emitRoomRosterStatus()
      }

    if (!isHost) {
      worldListener =
        roomRef.collection("sync").document("world").addSnapshotListener { snap, err ->
          if (err != null) {
            if (auth.currentUser?.uid == uid && !destroyed) {
              handleFirestoreError(err, OperationType.GET, "rooms/$targetRoomId/sync/world")
            }
            return@addSnapshotListener
          }
          if (snap == null || !snap.exists() || destroyed) return@addSnapshotListener
          val data = snap.data ?: return@addSnapshotListener
          val worldJson =
            JSONObject().apply {
              put("fusesInstalled", (data["fusesInstalled"] as? Number)?.toInt() ?: 0)
              put("serverBooted", data["serverBooted"] as? Boolean ?: false)
              put("airlockOpen", data["airlockOpen"] as? Boolean ?: false)
              val openArr = JSONArray()
              (data["openDoors"] as? List<*>)?.forEach { if (it is String) openArr.put(it) }
              put("openDoors", openArr)
              val unlockArr = JSONArray()
              (data["unlockedDoors"] as? List<*>)?.forEach { if (it is String) unlockArr.put(it) }
              put("unlockedDoors", unlockArr)
              val monArr = JSONArray()
              (data["monsters"] as? List<*>)?.forEach { item ->
                val m = item as? Map<*, *> ?: return@forEach
                monArr.put(
                  JSONObject().apply {
                    put("name", m["name"] as? String ?: "")
                    put("x", (m["x"] as? Number)?.toDouble() ?: 0.0)
                    put("z", (m["z"] as? Number)?.toDouble() ?: 0.0)
                    put("yaw", (m["yaw"] as? Number)?.toDouble() ?: 0.0)
                    put("state", m["state"] as? String ?: "PATROL")
                  }
                )
              }
              put("monsters", monArr)
              put("players", JSONArray())
            }
          callbacks.onPacket(
            "HOST",
            JSONObject().apply {
              put("type", "HOST_SNAPSHOT")
              put("snapshot", worldJson)
            },
          )
        }
    }

    actionsListener =
      roomRef.collection("actions").orderBy("createdAt").addSnapshotListener { qSnap, err ->
        if (err != null) {
          if (auth.currentUser?.uid == uid && !destroyed) {
            handleFirestoreError(err, OperationType.LIST, "rooms/$targetRoomId/actions")
          }
          return@addSnapshotListener
        }
        if (qSnap == null || destroyed) return@addSnapshotListener
        for (change in qSnap.documentChanges) {
          if (change.type != DocumentChange.Type.ADDED) continue
          val doc = change.document
          if (!processedActionIds.add(doc.id)) continue
          val senderUid = doc.getString("senderUid") ?: continue
          if (senderUid == uid) continue
          val kind = doc.getString("kind") ?: continue
          val value = doc.getString("value") ?: ""
          val payloadMap = doc.get("payload") as? Map<*, *>
          when (kind) {
            "FLARE_EVENT" -> {
              callbacks.onPacket(
                senderUid,
                JSONObject().apply {
                  put("type", "FLARE_EVENT")
                  put("ox", (payloadMap?.get("ox") as? Number)?.toDouble() ?: 0.0)
                  put("oy", (payloadMap?.get("oy") as? Number)?.toDouble() ?: 1.2)
                  put("oz", (payloadMap?.get("oz") as? Number)?.toDouble() ?: 0.0)
                  put("dx", (payloadMap?.get("dx") as? Number)?.toDouble() ?: 0.0)
                  put("dy", (payloadMap?.get("dy") as? Number)?.toDouble() ?: 0.0)
                  put("dz", (payloadMap?.get("dz") as? Number)?.toDouble() ?: 1.0)
                },
              )
            }
            "PLAYER_HIT" -> {
              callbacks.onPacket(
                senderUid,
                JSONObject().apply {
                  put("type", "PLAYER_HIT")
                  put("targetId", value)
                  put("monsterName", payloadMap?.get("monsterName") as? String ?: "YANKI-01")
                },
              )
            }
            "MIMIC_EVENT" -> {
              callbacks.onPacket(
                senderUid,
                JSONObject().apply {
                  put("type", "MIMIC_EVENT")
                  put("speakerName", value)
                  put("x", (payloadMap?.get("x") as? Number)?.toDouble() ?: 0.0)
                  put("z", (payloadMap?.get("z") as? Number)?.toDouble() ?: 0.0)
                },
              )
            }
            "MATCH_OVER" -> {
              callbacks.onPacket(
                senderUid,
                JSONObject().apply {
                  put("type", "MATCH_OVER")
                  put("escaped", payloadMap?.get("escaped") as? Boolean ?: false)
                  put("reason", value)
                },
              )
            }
            else -> {
              callbacks.onPacket(
                senderUid,
                JSONObject().apply {
                  put("type", "ACTION")
                  put(
                    "action",
                    JSONObject().apply {
                      put("kind", kind)
                      put("value", value)
                    },
                  )
                },
              )
            }
          }
        }
      }
  }

  override fun startMatchHost(seed: Int) {
    if (role != RoomRole.HOST || roomId.isBlank() || destroyed) return
    val uid = auth.currentUser?.uid ?: return
    matchStartedLocally = true
    phase = GamePhase.PLAYING
    stunP2p?.broadcastJsonToVerifiedPeers(
      JSONObject().apply {
        put("type", "START_MATCH")
        put("seed", seed)
      }
    )
    val path = "rooms/$roomId"
    scope.launch {
      try {
        db.collection("rooms").document(roomId).update(
          mapOf(
            "phase" to "PLAYING",
            "seed" to seed.toLong(),
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        ).await()
        emitStatus(true, "Operasyon başladı.")
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        if (auth.currentUser?.uid == uid) handleFirestoreError(e, OperationType.UPDATE, path)
      }
    }
  }

  private suspend fun startOnlineElevatorHub(uid: String) {
    role = RoomRole.CLIENT
    roomCode = "HUB"
    phase = GamePhase.PLAYING
    roster.clear()
    roster[uid] = PlayerSummary(id = uid, name = playerName, isHost = false)
    emitStatus(false, "Asansör İstasyonuna bağlanılıyor...")

    val hubRef = db.collection("hubs").document(hubId)
    try {
      val snap = hubRef.get().await()
      if (!snap.exists()) {
        hubRef.set(
          mapOf(
            "hubCode" to "HUB-01",
            "publicHub" to true,
            "maxOccupants" to 24L,
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        ).await()
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, "hubs/$hubId")
    }

    if (destroyed) return
    writeOwnHubOccupant(uid, myHubX, myHubZ, myHubYaw, myHubElevId, forceCreate = true)
    attachHubListeners(uid)
    emitHubRosterStatus()
  }

  private suspend fun updateOwnHubStunEndpoint(uid: String, ep: StunEndpoint) {
    if (!isHubMode || destroyed || !hubOccCreated) return
    val path = "hubs/$hubId/occupants/$uid"
    try {
      db.collection("hubs").document(hubId).collection("occupants").document(uid).update(
        mapOf(
          "stunIp" to ep.publicIp.take(64),
          "stunPort" to ep.publicPort.coerceIn(0, 65535).toLong(),
          "lanIp" to ep.localIp.take(64),
          "lanPort" to ep.localPort.coerceIn(0, 65535).toLong(),
          "heartbeatMs" to System.currentTimeMillis(),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).await()
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
    }
  }

  private suspend fun writeOwnHubOccupant(
    uid: String,
    x: Float,
    z: Float,
    yaw: Float,
    elevatorId: String,
    forceCreate: Boolean = false,
  ) {
    if (!isHubMode || destroyed) return
    val ep = lastStunEndpoint
    val safeElev = if (elevatorId in setOf("", "elev_1", "elev_2", "elev_3", "elev_4")) elevatorId else ""
    val path = "hubs/$hubId/occupants/$uid"
    val occRef = db.collection("hubs").document(hubId).collection("occupants").document(uid)
    try {
      if (forceCreate || !hubOccCreated) {
        occRef.set(
          mapOf(
            "playerUid" to uid,
            "hubId" to hubId,
            "name" to playerName.take(24),
            "x" to x.toDouble(),
            "z" to z.toDouble(),
            "yaw" to yaw.toDouble(),
            "elevatorId" to safeElev,
            "stunIp" to ep.publicIp.take(64),
            "stunPort" to ep.publicPort.coerceIn(0, 65535).toLong(),
            "lanIp" to ep.localIp.take(64),
            "lanPort" to ep.localPort.coerceIn(0, 65535).toLong(),
            "heartbeatMs" to System.currentTimeMillis(),
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        ).await()
        hubOccCreated = true
      } else {
        occRef.update(
          mapOf(
            "name" to playerName.take(24),
            "x" to x.toDouble(),
            "z" to z.toDouble(),
            "yaw" to yaw.toDouble(),
            "elevatorId" to safeElev,
            "stunIp" to ep.publicIp.take(64),
            "stunPort" to ep.publicPort.coerceIn(0, 65535).toLong(),
            "lanIp" to ep.localIp.take(64),
            "lanPort" to ep.localPort.coerceIn(0, 65535).toLong(),
            "heartbeatMs" to System.currentTimeMillis(),
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        ).await()
      }
      lastWrittenElevId = safeElev
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
      if (auth.currentUser?.uid == uid && !destroyed && forceCreate) {
        hubOccCreated = false
      }
    }
  }

  private fun attachHubListeners(uid: String) {
    detachListeners()
    val hubRef = db.collection("hubs").document(hubId)

    hubOccupantsListener =
      hubRef.collection("occupants").addSnapshotListener { qSnap, err ->
        if (err != null) {
          if (auth.currentUser?.uid == uid && !destroyed) {
            handleFirestoreError(err, OperationType.LIST, "hubs/$hubId/occupants")
          }
          return@addSnapshotListener
        }
        if (qSnap == null || destroyed) return@addSnapshotListener
        val docs = qSnap.toObjects(HubOccupantDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        val nowMs = System.currentTimeMillis()
        val seenIds = HashSet<String>()
        for (occ in docs) {
          val updatedMs = occ.updatedAt?.toDate()?.time
          val isStale = occ.playerUid != uid && updatedMs != null && (nowMs - updatedMs) > 60_000L
          if (isStale) continue
          seenIds.add(occ.playerUid)
          roster[occ.playerUid] = PlayerSummary(
            id = occ.playerUid,
            name = occ.name,
            isHost = false,
            alive = true,
            sanity = 100,
          )
          if (occ.playerUid != uid) {
            stunP2p?.registerPeerEndpoint(
              peerId = occ.playerUid,
              publicIp = occ.stunIp,
              publicPort = occ.stunPort.toInt(),
              localIp = occ.lanIp,
              localPort = occ.lanPort.toInt(),
            )
            val directTunnel = stunP2p?.hasVerifiedTunnel(occ.playerUid) == true
            stunP2p?.updatePeerPosition(occ.playerUid, occ.x.toFloat(), occ.z.toFloat())
            callbacks.onPacket(
              occ.playerUid,
              JSONObject().apply {
                put("type", "HUB_STATE")
                put("id", occ.playerUid)
                put("name", occ.name)
                if (!directTunnel) {
                  put("x", occ.x)
                  put("z", occ.z)
                  put("yaw", occ.yaw)
                }
                put("elevatorId", occ.elevatorId)
              },
            )
          }
        }
        val gone = roster.keys.filter { it !in seenIds && it != uid }
        for (id in gone) {
          roster.remove(id)
          stunP2p?.removePeer(id)
          callbacks.onPeerLeft(id)
        }
        emitHubRosterStatus()
      }

    hubElevatorsListener =
      hubRef.collection("elevators").addSnapshotListener { qSnap, err ->
        if (err != null) {
          if (auth.currentUser?.uid == uid && !destroyed) {
            handleFirestoreError(err, OperationType.LIST, "hubs/$hubId/elevators")
          }
          return@addSnapshotListener
        }
        if (qSnap == null || destroyed) return@addSnapshotListener
        val docs = qSnap.toObjects(HubElevatorDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        for (elev in docs) {
          val arr = JSONArray()
          elev.riderUids.forEach { arr.put(it) }
          callbacks.onPacket(
            elev.controllerUid.ifBlank { "HUB" },
            JSONObject().apply {
              put("type", "ELEVATOR_UPDATE")
              put("elevId", elev.elevId)
              put("capacity", elev.capacity.toInt())
              put("controllerUid", elev.controllerUid)
              put("phase", elev.phase)
              put("countdownEndsAtMs", elev.countdownEndsAtMs)
              put("targetRoomCode", elev.targetRoomCode)
              put("targetHostUid", elev.targetHostUid)
              put("targetSeed", elev.targetSeed.toInt())
              put("riderUids", arr)
            },
          )
        }
      }
  }

  private fun emitHubRosterStatus() {
    if (!isHubMode || destroyed) return
    val directCount = stunP2p?.verifiedPeerCount() ?: 0
    val msg =
      if (directCount > 0) "Asansör İstasyonu • ${roster.size} operatör • STUN P2P ($directCount)"
      else "Asansör İstasyonu • ${roster.size} operatör çevrimiçi"
    emitStatus(true, msg)
  }

  override fun sendHubState(x: Float, z: Float, yaw: Float, elevatorId: String) {
    if (!isHubMode || destroyed) return
    val uid = auth.currentUser?.uid ?: return
    val safeElev = if (elevatorId in setOf("", "elev_1", "elev_2", "elev_3", "elev_4")) elevatorId else ""
    myHubX = x
    myHubZ = z
    myHubYaw = yaw
    myHubElevId = safeElev

    val now = System.currentTimeMillis()
    val puncher = stunP2p
    if (puncher != null && puncher.hasAnyVerifiedPeers() && (now - lastHubUdpMs >= 65L || safeElev != lastWrittenElevId)) {
      lastHubUdpMs = now
      puncher.broadcastJsonToVerifiedPeers(
        JSONObject().apply {
          put("type", "HUB_STATE")
          put("id", uid)
          put("name", playerName)
          put("x", x.toDouble())
          put("z", z.toDouble())
          put("yaw", yaw.toDouble())
          put("elevatorId", safeElev)
        }
      )
    }

    val elevChanged = safeElev != lastWrittenElevId
    if (elevChanged || (now - lastHubWriteMs >= 1800L)) {
      lastHubWriteMs = now
      scope.launch {
        writeOwnHubOccupant(uid, x, z, yaw, safeElev, forceCreate = false)
      }
    }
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
    if (!isHubMode || destroyed) return
    if (elevId !in setOf("elev_1", "elev_2", "elev_3", "elev_4")) return
    val uid = auth.currentUser?.uid ?: return
    val cap = when (elevId) {
      "elev_1" -> 2L
      "elev_2" -> 4L
      "elev_3" -> 8L
      else -> 15L
    }
    val safePhase = if (phase in setOf("IDLE", "COUNTDOWN", "LAUNCHING")) phase else "IDLE"
    val cleanRiders = riderUids.take(15)
    val path = "hubs/$hubId/elevators/$elevId"
    val elevRef = db.collection("hubs").document(hubId).collection("elevators").document(elevId)

    scope.launch {
      try {
        db.runTransaction { tx ->
          val snap = tx.get(elevRef)
          if (!snap.exists()) {
            tx.set(
              elevRef,
              mapOf(
                "elevId" to elevId,
                "hubId" to hubId,
                "capacity" to cap,
                "controllerUid" to uid,
                "phase" to safePhase,
                "countdownEndsAtMs" to countdownEndsAtMs,
                "targetRoomCode" to targetRoomCode.take(4),
                "targetHostUid" to targetHostUid.take(128),
                "targetSeed" to targetSeed.toLong(),
                "riderUids" to cleanRiders,
                "updatedAt" to FieldValue.serverTimestamp(),
              ),
            )
          } else {
            val effController = if (safePhase == "IDLE") "" else uid
            tx.update(
              elevRef,
              mapOf(
                "controllerUid" to effController,
                "phase" to safePhase,
                "countdownEndsAtMs" to countdownEndsAtMs,
                "targetRoomCode" to targetRoomCode.take(4),
                "targetHostUid" to targetHostUid.take(128),
                "targetSeed" to targetSeed.toLong(),
                "riderUids" to cleanRiders,
                "updatedAt" to FieldValue.serverTimestamp(),
              ),
            )
          }
        }.await()
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        if (auth.currentUser?.uid == uid && !destroyed) {
          handleFirestoreError(e, OperationType.WRITE, path)
        }
      }
    }
  }

  override fun createElevatorMatchRoom(
    roomCode: String,
    seed: Int,
    maxPlayers: Int,
    onResult: (Boolean) -> Unit,
  ) {
    val uid = auth.currentUser?.uid
    val cleanCode = roomCode.filter { it.isDigit() }.take(4)
    if (uid.isNullOrBlank() || cleanCode.length != 4) {
      onResult(false)
      return
    }
    val targetRoomId = "room_$cleanCode"
    val docRef = db.collection("rooms").document(targetRoomId)
    val clampedCap = maxPlayers.coerceIn(2, 15).toLong()

    scope.launch {
      try {
        val existing = runCatching { docRef.get().await() }.getOrNull()
        if (existing != null && existing.exists()) {
          runCatching { docRef.delete().await() }
        }
        docRef.set(
          mapOf(
            "hostUid" to uid,
            "roomCode" to cleanCode,
            "mode" to "ELEVATOR_BOARD",
            "phase" to "PLAYING",
            "publicRoom" to false,
            "seed" to seed.toLong(),
            "difficulty" to difficulty.name,
            "memberUids" to listOf(uid),
            "playerCount" to 1L,
            "maxPlayers" to clampedCap,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        ).await()
        onResult(true)
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        handleFirestoreError(e, OperationType.CREATE, "rooms/$targetRoomId")
        onResult(false)
      }
    }
  }

  override fun sendMonsterState(monsterName: String, x: Float, z: Float, yaw: Float, state: String) {
    if (role == RoomRole.SOLO || isHubMode || destroyed) return
    val puncher = stunP2p ?: return
    if (!puncher.hasAnyVerifiedPeers()) return
    puncher.broadcastJsonToVerifiedPeers(
      JSONObject().apply {
        put("type", "MONSTER_STATE")
        put("monsterName", monsterName)
        put("x", x.toDouble())
        put("z", z.toDouble())
        put("yaw", yaw.toDouble())
        put("state", state)
      }
    )
  }

  private fun emitRoomRosterStatus() {
    if (isHubMode) {
      emitHubRosterStatus()
      return
    }
    if (roomId.isBlank() || destroyed) return
    val directCount = stunP2p?.verifiedPeerCount() ?: 0
    val msg =
      if (role == RoomRole.HOST) {
        if (directCount > 0) "Çevrimiçi Host (#$roomCode) • ${roster.size}/$maxPlayers • STUN P2P ($directCount)"
        else "Çevrimiçi Host (#$roomCode) • ${roster.size}/$maxPlayers"
      } else {
        val hostDirect = hostUid.isNotBlank() && stunP2p?.hasVerifiedTunnel(hostUid) == true
        if (hostDirect) "Çevrimiçi Oda #$roomCode • ${roster.size}/$maxPlayers • STUN P2P"
        else "Çevrimiçi Oda #$roomCode • ${roster.size}/$maxPlayers"
      }
    emitStatus(true, msg)
  }

  override fun broadcastRoster() {
    emitRoomRosterStatus()
  }

  override fun updateVoiceSettings(enabled: Boolean, hasPermission: Boolean) {
    currentMicEnabled = enabled
    currentHasMicPermission = hasPermission
    stunP2p?.updateVoiceSettings(enabled, hasPermission)
  }

  override fun updateListenerPosition(x: Float, z: Float) {
    stunP2p?.updateListenerPosition(x, z)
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
    val now = System.currentTimeMillis()
    if (role != RoomRole.CLIENT || roomId.isBlank() || destroyed || isHubMode) return
    val uid = auth.currentUser?.uid ?: return

    val puncher = stunP2p
    val hostDirect = hostUid.isNotBlank() && puncher?.hasVerifiedTunnel(hostUid) == true
    if (puncher != null && puncher.hasAnyVerifiedPeers()) {
      if (now - lastClientUdpMs >= 55L) {
        lastClientUdpMs = now
        val pkt =
          JSONObject().apply {
            put("type", "CLIENT_STATE")
            put("id", uid)
            put("x", x.toDouble())
            put("z", z.toDouble())
            put("yaw", yaw.toDouble())
            put("crouching", crouching)
            put("flashlightOn", flashlightOn)
            put("uvMode", uvMode)
            put("alive", alive)
            put("hiding", hiding)
            put("sprinting", sprinting)
            put("sanity", sanity.toInt().coerceIn(0, 100))
            put("micLevel", micLevel.toDouble())
          }
        puncher.broadcastJsonToVerifiedPeers(pkt)
      }
      if (hostDirect) return
    }

    // Strict carrier CGNAT fallback via Firestore
    if (now - lastClientWriteMs < 260L) return
    lastClientWriteMs = now
    val path = "rooms/$roomId/players/$uid"
    scope.launch {
      try {
        db.collection("rooms").document(roomId).collection("players").document(uid).update(
          mapOf(
            "name" to playerName.take(24),
            "x" to x.toDouble(),
            "z" to z.toDouble(),
            "yaw" to yaw.toDouble(),
            "crouching" to crouching,
            "flashlightOn" to flashlightOn,
            "uvMode" to uvMode,
            "alive" to alive,
            "hiding" to hiding,
            "sprinting" to sprinting,
            "sanity" to sanity.toInt().coerceIn(0, 100).toLong(),
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        ).await()
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        if (auth.currentUser?.uid == uid && !destroyed) {
          handleFirestoreError(e, OperationType.UPDATE, path)
        }
      }
    }
  }

  override fun sendHostSnapshot(snapshot: JSONObject) {
    val now = System.currentTimeMillis()
    if (role != RoomRole.HOST || roomId.isBlank() || destroyed) return
    val uid = auth.currentUser?.uid ?: return

    val puncher = stunP2p
    if (puncher != null && now - lastHostUdpMs >= 55L) {
      lastHostUdpMs = now
      val fullPkt =
        JSONObject().apply {
          put("type", "HOST_SNAPSHOT")
          put("snapshot", snapshot)
        }
      puncher.broadcastJsonToVerifiedPeers(fullPkt)
    }

    val remoteIds = roster.keys.filter { it != uid }.toSet()
    val hasUnverifiedPeer = remoteIds.any { puncher?.hasVerifiedTunnel(it) != true }
    if (!hasUnverifiedPeer || now - lastHostWriteMs < 280L) return
    lastHostWriteMs = now
    val path = "rooms/$roomId/sync/world"

    val openDoors = buildList<String> {
      snapshot.optJSONArray("openDoors")?.let { arr ->
        for (i in 0 until arr.length().coerceAtMost(40)) add(arr.optString(i))
      }
    }
    val unlockedDoors = buildList<String> {
      snapshot.optJSONArray("unlockedDoors")?.let { arr ->
        for (i in 0 until arr.length().coerceAtMost(40)) add(arr.optString(i))
      }
    }
    val monsters = buildList<Map<String, Any>> {
      snapshot.optJSONArray("monsters")?.let { arr ->
        for (i in 0 until arr.length().coerceAtMost(10)) {
          val mo = arr.optJSONObject(i) ?: continue
          add(
            mapOf(
              "name" to mo.optString("name"),
              "x" to mo.optDouble("x", 0.0),
              "z" to mo.optDouble("z", 0.0),
              "yaw" to mo.optDouble("yaw", 0.0),
              "state" to mo.optString("state", "PATROL"),
            )
          )
        }
      }
    }

    val hostPlayer =
      snapshot.optJSONArray("players")?.let { arr ->
        (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.firstOrNull {
          it.optString("id") == uid
        }
      }

    scope.launch {
      try {
        db.collection("rooms").document(roomId).collection("sync").document("world").set(
          mapOf(
            "hostUid" to uid,
            "fusesInstalled" to snapshot.optInt("fusesInstalled", 0).coerceIn(0, 3).toLong(),
            "serverBooted" to snapshot.optBoolean("serverBooted", false),
            "airlockOpen" to snapshot.optBoolean("airlockOpen", false),
            "openDoors" to openDoors,
            "unlockedDoors" to unlockedDoors,
            "monsters" to monsters,
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        ).await()

        if (hostPlayer != null) {
          db.collection("rooms").document(roomId).collection("players").document(uid).update(
            mapOf(
              "name" to playerName.take(24),
              "x" to hostPlayer.optDouble("x", 0.0),
              "z" to hostPlayer.optDouble("z", 0.0),
              "yaw" to hostPlayer.optDouble("yaw", 0.0),
              "crouching" to hostPlayer.optBoolean("crouching", false),
              "flashlightOn" to hostPlayer.optBoolean("flashlightOn", true),
              "uvMode" to hostPlayer.optBoolean("uvMode", false),
              "alive" to hostPlayer.optBoolean("alive", true),
              "hiding" to hostPlayer.optBoolean("hiding", false),
              "sprinting" to hostPlayer.optBoolean("sprinting", false),
              "sanity" to hostPlayer.optInt("sanity", 100).coerceIn(0, 100).toLong(),
              "updatedAt" to FieldValue.serverTimestamp(),
            )
          ).await()
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        if (auth.currentUser?.uid == uid && !destroyed) {
          handleFirestoreError(e, OperationType.WRITE, path)
        }
      }
    }
  }

  private fun postAction(
    kind: String,
    value: String,
    payload: Map<String, Any>? = null,
    udpPacket: JSONObject,
    forceFirestore: Boolean = false,
  ) {
    if (roomId.isBlank() || destroyed) return
    val uid = auth.currentUser?.uid ?: return
    val actionId = "act_${UUID.randomUUID().toString().replace("-", "").take(16)}"
    processedActionIds.add(actionId)
    udpPacket.put("actionId", actionId)

    val puncher = stunP2p
    puncher?.broadcastJsonToVerifiedPeers(udpPacket)

    val remoteIds = roster.keys.filter { it != uid }.toSet()
    val allDirect = remoteIds.isNotEmpty() && puncher?.allPeersHaveDirectTunnel(remoteIds) == true
    if (allDirect && !forceFirestore) return

    val path = "rooms/$roomId/actions/$actionId"
    scope.launch {
      try {
        val docMap =
          buildMap<String, Any> {
            put("senderUid", uid)
            put("senderName", playerName.take(24))
            put("kind", kind.take(32))
            put("value", value.take(160))
            if (payload != null) put("payload", payload)
            put("createdAt", FieldValue.serverTimestamp())
          }
        db.collection("rooms").document(roomId).collection("actions").document(actionId)
          .set(docMap)
          .await()
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        if (auth.currentUser?.uid == uid && !destroyed) {
          handleFirestoreError(e, OperationType.CREATE, path)
        }
      }
    }
  }

  override fun sendAction(action: JSONObject) {
    val kind = action.optString("kind", "EVENT")
    val value = action.optString("value", "")
    postAction(
      kind = kind,
      value = value,
      udpPacket =
        JSONObject().apply {
          put("type", "ACTION")
          put(
            "action",
            JSONObject().apply {
              put("kind", kind)
              put("value", value)
            },
          )
        },
    )
  }

  override fun sendFlareEvent(ox: Float, oy: Float, oz: Float, dx: Float, dy: Float, dz: Float) {
    postAction(
      kind = "FLARE_EVENT",
      value = "flare",
      payload =
        mapOf(
          "ox" to ox.toDouble(),
          "oy" to oy.toDouble(),
          "oz" to oz.toDouble(),
          "dx" to dx.toDouble(),
          "dy" to dy.toDouble(),
          "dz" to dz.toDouble(),
        ),
      udpPacket =
        JSONObject().apply {
          put("type", "FLARE_EVENT")
          put("ox", ox.toDouble())
          put("oy", oy.toDouble())
          put("oz", oz.toDouble())
          put("dx", dx.toDouble())
          put("dy", dy.toDouble())
          put("dz", dz.toDouble())
        },
    )
  }

  override fun sendPlayerHit(targetId: String, monsterName: String) {
    if (role == RoomRole.SOLO || roomId.isBlank()) return
    postAction(
      kind = "PLAYER_HIT",
      value = targetId,
      payload = mapOf("monsterName" to monsterName),
      udpPacket =
        JSONObject().apply {
          put("type", "PLAYER_HIT")
          put("targetId", targetId)
          put("monsterName", monsterName)
        },
    )
  }

  override fun sendMimicEvent(speakerName: String, x: Float, z: Float) {
    if (role == RoomRole.SOLO || roomId.isBlank()) return
    postAction(
      kind = "MIMIC_EVENT",
      value = speakerName,
      payload = mapOf("x" to x.toDouble(), "z" to z.toDouble()),
      udpPacket =
        JSONObject().apply {
          put("type", "MIMIC_EVENT")
          put("speakerName", speakerName)
          put("x", x.toDouble())
          put("z", z.toDouble())
        },
    )
  }

  override fun sendMatchOver(escaped: Boolean, reason: String) {
    if (role != RoomRole.HOST || roomId.isBlank()) return
    phase = GamePhase.GAME_OVER
    postAction(
      kind = "MATCH_OVER",
      value = reason,
      payload = mapOf("escaped" to escaped),
      udpPacket =
        JSONObject().apply {
          put("type", "MATCH_OVER")
          put("escaped", escaped)
          put("reason", reason)
        },
      forceFirestore = true,
    )
    scope.launch {
      runCatching {
        db.collection("rooms").document(roomId).update(
          mapOf(
            "phase" to "GAME_OVER",
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        ).await()
      }
    }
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

  private fun detachListeners() {
    runCatching { roomListener?.remove() }
    runCatching { playersListener?.remove() }
    runCatching { worldListener?.remove() }
    runCatching { actionsListener?.remove() }
    runCatching { hubOccupantsListener?.remove() }
    runCatching { hubElevatorsListener?.remove() }
    roomListener = null
    playersListener = null
    worldListener = null
    actionsListener = null
    hubOccupantsListener = null
    hubElevatorsListener = null
  }

  override fun dispose() {
    if (destroyed) return
    destroyed = true
    detachListeners()
    stunP2p?.dispose()
    stunP2p = null

    val leaveRoomId = roomId
    val leaveRole = role
    val leaveHubMode = isHubMode
    val uid = auth.currentUser?.uid
    if (leaveHubMode && !uid.isNullOrBlank()) {
      scope.launch(NonCancellable) {
        try {
          runCatching {
            db.collection("hubs").document(hubId).collection("occupants").document(uid).delete().await()
          }
        } finally {
          scope.cancel()
        }
      }
    } else if (leaveRoomId.isNotBlank() && !uid.isNullOrBlank()) {
      scope.launch(NonCancellable) {
        try {
          val roomRef = db.collection("rooms").document(leaveRoomId)
          if (leaveRole == RoomRole.HOST) {
            runCatching { roomRef.delete().await() }
          } else {
            runCatching { roomRef.collection("players").document(uid).delete().await() }
            runCatching {
              db.runTransaction { tx ->
                val snap = tx.get(roomRef)
                if (!snap.exists()) return@runTransaction null
                val members = (snap.get("memberUids") as? List<*>)?.filterIsInstance<String>() ?: return@runTransaction null
                if (uid !in members || snap.getString("phase") == "GAME_OVER") return@runTransaction null
                val next = members.filter { it != uid }
                tx.update(
                  roomRef,
                  mapOf(
                    "memberUids" to next,
                    "playerCount" to next.size.toLong(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                  ),
                )
              }.await()
            }
          }
        } finally {
          scope.cancel()
        }
      }
    } else {
      scope.cancel()
    }
  }
}
