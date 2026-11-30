package com.example.gles.network

import com.example.model.GameMode
import org.json.JSONObject

/**
 * Common transport abstraction used by NativeGameEngine so matches can run
 * identically over either:
 * - Local LAN/Hotspot P2P sockets (NativeP2PMultiplayer)
 * - Global Internet Firebase Firestore rooms (FirebaseOnlineMultiplayer)
 */
interface MultiplayerTransport {
  val myId: String
  val micLevel: Float

  fun start(
    mode: GameMode,
    requestedRoomCode: String,
    playerName: String,
    micEnabled: Boolean,
    hasMicPermission: Boolean,
    maxPlayers: Int = 4,
    precreatedHostRoom: Boolean = false,
  )

  fun startMatchHost(seed: Int)
  fun broadcastRoster()
  fun updateVoiceSettings(enabled: Boolean, hasPermission: Boolean)
  fun updateListenerPosition(x: Float, z: Float)

  fun sendClientState(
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
  )

  fun sendHubState(x: Float, z: Float, yaw: Float, elevatorId: String) = Unit

  fun sendElevatorControl(
    elevId: String,
    phase: String,
    countdownEndsAtMs: Long,
    targetRoomCode: String,
    targetHostUid: String,
    targetSeed: Int,
    riderUids: List<String>,
  ) = Unit

  fun createElevatorMatchRoom(
    roomCode: String,
    seed: Int,
    maxPlayers: Int,
    onResult: (Boolean) -> Unit,
  ) = onResult(false)

  fun sendMonsterState(monsterName: String, x: Float, z: Float, yaw: Float, state: String) = Unit

  fun sendHostSnapshot(snapshot: JSONObject)
  fun sendAction(action: JSONObject)
  fun sendFlareEvent(ox: Float, oy: Float, oz: Float, dx: Float, dy: Float, dz: Float)
  fun sendPlayerHit(targetId: String, monsterName: String)
  fun sendMimicEvent(speakerName: String, x: Float, z: Float)
  fun sendMatchOver(escaped: Boolean, reason: String)

  fun dispose()
}
