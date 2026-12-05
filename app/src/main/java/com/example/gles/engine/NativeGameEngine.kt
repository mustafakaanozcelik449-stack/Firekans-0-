package com.example.gles.engine

import android.content.Context
import android.os.SystemClock
import com.example.gles.audio.NativeAudioEngine
import com.example.gles.audio.NativeHapticEngine
import com.example.gles.audio.NativeNpcSpeaker
import com.example.gles.cinematics.CinematicManager
import com.example.gles.cinematics.CinematicType
import com.example.gles.core.DeviceMemoryTier
import com.example.gles.core.GlMath
import com.example.gles.core.Vec3
import com.example.gles.entities.AbsurdChaosRenderer
import com.example.gles.entities.AbsurdChaosSystem
import com.example.gles.entities.ActiveFlarePos
import com.example.gles.entities.BaseMonster
import com.example.gles.entities.ChaosEffectSink
import com.example.gles.entities.DifficultyTuning
import com.example.gles.entities.MonsterSystem
import com.example.gles.entities.NpcSystem
import com.example.gles.entities.ParticleEffectsManager
import com.example.gles.entities.PlayerTargetInfo
import com.example.gles.entities.StationNpc
import com.example.gles.network.FirebaseOnlineMultiplayer
import com.example.gles.network.MultiplayerTransport
import com.example.gles.network.NativeNetworkCallbacks
import com.example.gles.network.NativeNetworkStatus
import com.example.gles.network.NativeP2PMultiplayer
import com.example.gles.trailer.TrailerHeliRenderer
import com.example.gles.world.BunkerGlRenderer
import com.example.gles.world.DoorEntity
import com.example.gles.world.DynamicPointLight
import com.example.gles.world.ElevatorBayRuntimeState
import com.example.gles.world.ElevatorHubState
import com.example.gles.world.FloorSurface
import com.example.gles.world.LockerEntity
import com.example.gles.world.StationMap
import com.example.gles.world.StationWorldState
import com.example.gles.world.SupplyType
import com.example.model.AudioQualityMode
import com.example.model.GameDifficulty
import com.example.model.GameMode
import com.example.model.GamePhase
import com.example.model.GameResultData
import com.example.model.GameTelemetry
import com.example.model.GraphicsSettings
import com.example.model.OrientationFixMode
import com.example.model.PlayerSummary
import com.example.model.RoomRole
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

class NativeGameEngine(
  context: Context,
  initialConfig: NativeSessionConfig,
) {
  @Volatile private var config: NativeSessionConfig = initialConfig
  @Volatile private var callbacks: NativeEngineCallbacks? = null
  @Volatile private var disposed = false
  private val stateLock = Any()

  private val hubState: ElevatorHubState? =
    if (initialConfig.mode == GameMode.ELEVATOR_HUB) ElevatorHubState() else null
  private var worldState = StationWorldState(initialConfig.seed)
  val glRenderer = BunkerGlRenderer(worldState, initialConfig.graphics, hubState)

  private var monsters = MonsterSystem(worldState)
  private var npcSystem = NpcSystem(worldState)
  private var chaosSystem = AbsurdChaosSystem(
    enabled = initialConfig.absurdMode,
    isHub = hubState != null,
    seed = initialConfig.seed,
  )
  private val memoryTier = DeviceMemoryTier.detect(context)
  private var chaosRendererInitialized = false

  private val chaosRenderer = AbsurdChaosRenderer()
  private val particles = ParticleEffectsManager()
  private val cinematics = CinematicManager()
  private val viewModel = FirstPersonViewModelRenderer()
  private val remoteRenderer = RemotePlayerGlRenderer()
  private var escapeHeliRenderer: TrailerHeliRenderer? = null
  private val escapeHeliPose = TrailerHeliRenderer.HeliFlightPose()
  private var lastEscapeHeliSmokeT = -1f

  private val chaosSink = object : ChaosEffectSink {
    override fun onChaosBanner(text: String, durationSec: Float) {
      showBanner(text, durationSec)
    }

    override fun onChaosSubtitle(speaker: String, text: String, accentHex: Int, durationSec: Float) {
      setSubtitle(speaker, text, accentHex, durationSec)
    }

    override fun onChaosSound(tag: String, wx: Float?, wz: Float?) {
      audio.playChaosSound(tag, wx, wz)
    }

    override fun onChaosHeal(hpDelta: Float, sanityDelta: Float, fullStamina: Boolean) {
      health = (health + hpDelta).coerceIn(0f, 100f)
      sanity = (sanity + sanityDelta).coerceIn(0f, 100f)
      if (fullStamina) {
        stamina = 100f
        exhausted = false
      }
    }

    override fun onChaosFreezeMonsters(durationSec: Float) {
      monsters.all.forEach { it.applyTaserStun(durationSec) }
    }

    override fun onChaosShockwave(wx: Float, wz: Float, colorHex: Int) {
      if (hubState == null) {
        particles.emitShockwaveRing(wx, 0.4f, wz, colorHex, 12f)
      }
    }

    override fun onChaosHitPlayer(attackerName: String, damage: Float) {
      handleLocalPlayerHit(attackerName, damage)
    }
  }

  val audio = NativeAudioEngine()
  val haptics = NativeHapticEngine(context)
  val npcSpeaker = NativeNpcSpeaker(context)

  private val remotes = ConcurrentHashMap<String, RemoteAvatarState>()
  private var rosterPlayers: List<PlayerSummary> = emptyList()
  @Volatile private var role: RoomRole =
    when {
      initialConfig.mode == GameMode.OFFLINE -> RoomRole.SOLO
      initialConfig.mode == GameMode.CREATE_ROOM -> RoomRole.HOST
      else -> RoomRole.CLIENT
    }
  @Volatile private var roomCode: String =
    when (initialConfig.mode) {
      GameMode.OFFLINE -> "YRL"
      GameMode.ELEVATOR_HUB -> "HUB"
      else -> initialConfig.roomCode.ifBlank { "OTO" }
    }
  @Volatile private var phase: GamePhase =
    if (initialConfig.mode == GameMode.OFFLINE || initialConfig.mode == GameMode.ELEVATOR_HUB || initialConfig.skipWaitingLobby) {
      GamePhase.PLAYING
    } else {
      GamePhase.WAITING_LOBBY
    }

  private val remoteHubElevators = ConcurrentHashMap<String, String>()
  private val creatingElevatorRooms = HashSet<String>()
  private var myHubElevId = ""
  private var nextHubSyncMs = 0L
  private var nextElevCtrlTickMs = 0L
  private var launchPending = false
  private var launchTriggered = false
  private var launchDoorAnimRemainingSec = 0f
  private var pendingLaunchIsHost = false
  private var pendingLaunchCode = ""
  private var pendingLaunchSeed = 0
  private var pendingLaunchCap = 4

  private val lastUdpMonsterMs = ConcurrentHashMap<String, Long>()
  private var nextMonsterBroadcastMs = 0L
  private var assignedMonsterLabelCache = ""

  // Pre-allocated scratch collections reused every frame in updateMonstersAndThreat
  private val aliveIdsScratch = ArrayList<String>(8)
  private val ownersScratch = ArrayList<String>(8)
  private val ownedIndicesScratch = HashSet<Int>(8)
  private val ownedNamesScratch = ArrayList<String>(8)
  private val targetsScratch = ArrayList<PlayerTargetInfo>(8)
  private val flaresScratch = ArrayList<ActiveFlarePos>(8)

  private val netCallbacks =
    object : NativeNetworkCallbacks {
      override fun onStatus(status: NativeNetworkStatus) {
        if (disposed) return
        role = status.role
        roomCode = status.roomCode
        phase = if (hubState != null || config.skipWaitingLobby) GamePhase.PLAYING else status.phase
        rosterPlayers = status.players
        reconcileRemotes(status.players)
        callbacks?.onNetworkStatus(
          role = status.role,
          roomCode = status.roomCode,
          connected = status.connected,
          message = status.message,
          phase = status.phase,
          players = status.players,
        )
        publishHudNow()
      }

      override fun onPacket(peerId: String, packet: JSONObject) {
        if (!disposed) {
          glActions.offer {
            if (!disposed) handleNetworkPacketOnGlThread(peerId, packet)
          }
        }
      }

      override fun onPeerLeft(peerId: String) {
        if (disposed) return
        remotes.remove(peerId)
        remoteHubElevators.remove(peerId)
        publishHudNow()
      }
    }

  private val network: MultiplayerTransport =
    if (initialConfig.mode != GameMode.OFFLINE && initialConfig.useInternetFirebase) {
      FirebaseOnlineMultiplayer(context, netCallbacks, initialConfig.difficulty)
    } else {
      NativeP2PMultiplayer(netCallbacks)
    }

  private val _hudState = MutableStateFlow(NativeHudState())
  val hudState: StateFlow<NativeHudState> = _hudState.asStateFlow()

  private val glActions = ConcurrentLinkedQueue<() -> Unit>()
  private var emittersRegistered = false

  // --- Control Inputs (written from UI thread, consumed on GL thread) ---
  @Volatile private var moveX = 0f
  @Volatile private var moveY = 0f
  @Volatile private var lookDeltaAccumX = 0f
  @Volatile private var lookDeltaAccumY = 0f
  @Volatile private var paused = false
  @Volatile private var keypadOpen = false
  @Volatile private var inventoryOpen = false

  // --- Player Simulation State ---
  private var playerX = 0f
  private var playerZ = 0f
  private var playerYaw = -PI.toFloat() * 0.5f
  private var playerPitch = 0f
  private var camYCurrent = 1.68f
  private var camRollCurrent = 0f
  private var camFovCurrent = 72f
  private var lastYawForHand = playerYaw
  private var lastPitchForHand = playerPitch
  private var handDeltaYaw = 0f
  private var handDeltaPitch = 0f

  private var health = 100f
  private var sanity = 100f
  private var battery = 100f
  private var stamina = 100f
  private var exhausted = false
  private var keycardLevel = 0
  private var flashlightOn = true
  private var uvMode = false
  private var crouching = false
  private var sprintWanted = false
  private var hidingLocker: LockerEntity? = null
  private var alive = true

  private var inv = NativeInventoryCounts()
  private var fusesCarried = 0
  private var fusesInstalled = 0
  private val discoveredDigits = CharArray(4) { '?' }
  private val collectedLore = ArrayList<NativeLoreEntry>(8)
  private val talkedNpcIds = HashSet<String>()
  private val fallenNpcIds = HashSet<String>()
  private var guardInspected = false

  private var elapsedSec = 0f
  private var totalSimTimeSec = 0f
  private var walkBobPhase = 0f
  private var stepImpact = 0f
  private var wetStepsLeft = 0
  private var wetLeftFoot = true
  private var adrenalineTimer = 0f
  private var damageFlash = 0f
  private var jumpscareFlash = 0f
  private var jumpscareMonster = ""
  private var taserCooldown = 0f
  private var flareCooldown = 0f
  private var lowBattWarnTimer = 0f
  private var lowBattBlink = 1f
  private var prevMonsterDist = 99f
  private var wasInChase = false
  private var currentMonsterState = "PATROL"
  private var currentThreatMonsterName = ""
  private var tavanSpotWarnCooldown = 0f
  private var tavanSparkCooldown = 0f
  private var doorSteamCooldown = 0f
  private var switchPulse = 0f
  private var activeMimicBanner = false
  private var mimicSpeakerName = ""
  private var mimicTimer = 0f

  private var pendingGrabMonster: BaseMonster? = null
  private var grabStruggleTaps = 0
  private var nearLockerSoundAt = 0L
  private var nextAutoSaveSec = 14f
  private var nextAchFlushSec = 20f
  private var nextTelemetryMs = 0L
  private var nextNetSyncMs = 0L
  private var gameEnded = false

  private var activePrompt: NativeInteractPrompt? = null
  private var statusBanner = ""
  private var statusBannerTimer = 0f
  private var subtitleState: NativeSubtitleState? = null
  private var subtitleTimer = 0f
  private var companionSacrificedThisRun = false

  // FPS counter
  private var fpsAccumSec = 0f
  private var fpsFrames = 0
  private var currentFps = 60

  // --- Achievement Counters ---
  private var metersWalkedAccum = 0f
  private var metersSprintedAccum = 0f
  private var crouchSecAccum = 0f
  private var uvSecAccum = 0f
  private var minuteSecAccum = 0f
  private var sanityRecoveredAccum = 0f
  private val pendingDeltas = HashMap<String, Long>()
  private val pendingFlags = HashSet<String>()

  private var wasSafeZoneLastTick = true

  init {
    audio.setAssetManager(context.applicationContext.assets)
    glRenderer.worldRenderer.setMemoryTier(memoryTier)
    glRenderer.worldRenderer.assetManager = context.applicationContext.assets
    applySettings(initialConfig)
    resetWorldState(initialConfig)
    bindGlRenderer()
  }

  fun attachCallbacks(cb: NativeEngineCallbacks?) {
    callbacks = cb
  }

  fun start() {
    if (disposed) return
    audio.ensureStarted()
    npcSpeaker.ensureInitialized()
    network.start(
      mode = config.mode,
      requestedRoomCode = config.roomCode,
      playerName = config.playerName,
      micEnabled = config.micEnabled,
      hasMicPermission = config.hasMicPermission,
      maxPlayers = config.maxPlayers,
      precreatedHostRoom = config.precreatedHostRoom,
    )

    if (hubState != null) {
      showBanner("Asansör İstasyonuna hoş geldin! Gitmek istediğin kabine yürü.", 4.5f)
    } else if (config.mode == GameMode.OFFLINE || config.skipWaitingLobby) {
      val hasCheckpoint = config.mode == GameMode.OFFLINE && !config.savedStateJson.isNullOrBlank()
      if (!hasCheckpoint) {
        glActions.offer {
          if (!disposed) startNewRunOpeningCinematics()
        }
      } else {
        showBanner("Kayıt noktasından devam edildi.", 3.5f)
        setSubtitle("TESİS RADYOSU", "Sinyal geri döndü. Sigortaları tamamla ve tahliye kapısına ulaş.", 0x56E0C8, 5.5f)
      }
    }
    publishHudNow()
  }

  fun startHostMatch() {
    glActions.offer {
      if (role == RoomRole.HOST && phase == GamePhase.WAITING_LOBBY) {
        network.startMatchHost(worldState.seed)
        phase = GamePhase.PLAYING
        startNewRunOpeningCinematics()
        publishHudNow()
      }
    }
  }

  private fun startNewRunOpeningCinematics() {
    val renderer = glRenderer.worldRenderer
    cinematics.startArrival(
      spawnX = playerX,
      spawnZ = playerZ,
      renderer = renderer,
      onSpeak = { spk, line, _, _ ->
        npcSpeaker.speak(spk, line)
      },
      onCue = { cue ->
        when (cue) {
          "cable_snap" -> {
            audio.playArrivalSequenceSfx("BREACH")
            haptics.trigger("cable_snap", 1.15f)
          }
          "pod_crash" -> {
            audio.playArrivalSequenceSfx("CRASH")
            haptics.trigger("pod_crash", 1.3f)
          }
          else -> {
            audio.playArrivalSequenceSfx("APPROACH")
            haptics.trigger("cutscene_rumble", 0.9f)
          }
        }
      },
      onDone = {
        val greeting = "Operatör ${config.playerName}! Asansör kabini -420m seviyesine çakıldı. " +
          "İlk yardım çantamı kontrol odasında bıraktım — 3 sigortayı topla ve Güney Tahliye Kapısını aç!"
        setSubtitle("Dr. Selin (Ana Hol)", greeting, 0x39FF88, 6.5f)
        npcSpeaker.speak("selin", greeting)
      },
    )
    audio.playArrivalSequenceSfx("APPROACH")
    haptics.trigger("cutscene_rumble", 1.0f)
  }

  private fun resetWorldState(cfg: NativeSessionConfig) {
    worldState = StationWorldState(cfg.seed)
    monsters = MonsterSystem(worldState)
    npcSystem = NpcSystem(worldState)
    chaosSystem = AbsurdChaosSystem(
      enabled = cfg.absurdMode,
      isHub = cfg.mode == GameMode.ELEVATOR_HUB,
      seed = cfg.seed,
    )
    emittersRegistered = false

    val spawn = StationMap.gridToWorld(4f, 3f)
    if (cfg.mode == GameMode.ELEVATOR_HUB) {
      playerX = 0f
      playerZ = 6.5f
      playerYaw = 0f
      flashlightOn = false
    } else {
      playerX = spawn.x
      playerZ = spawn.z
      playerYaw = -PI.toFloat() * 0.5f
      flashlightOn = true
    }
    playerPitch = 0f
    camYCurrent = 1.68f
    camRollCurrent = 0f
    camFovCurrent = 72f
    lastYawForHand = playerYaw
    lastPitchForHand = playerPitch

    health = 100f
    sanity = 100f
    battery = 100f
    stamina = 100f
    exhausted = false
    keycardLevel = 0
    uvMode = false
    crouching = false
    sprintWanted = false
    hidingLocker = null
    alive = true
    inv = NativeInventoryCounts()
    fusesCarried = 0
    fusesInstalled = 0
    for (i in 0..3) discoveredDigits[i] = '?'
    collectedLore.clear()
    talkedNpcIds.clear()
    fallenNpcIds.clear()
    guardInspected = false
    elapsedSec = 0f
    gameEnded = false
    lastEscapeHeliSmokeT = -1f
    keypadOpen = false
    inventoryOpen = false

    if (cfg.mode == GameMode.OFFLINE && !cfg.savedStateJson.isNullOrBlank()) {
      val restored = NativeCheckpointCodec.decodeAndApply(
        json = cfg.savedStateJson,
        worldState = worldState,
        monsters = monsters.all,
        talkedNpcIds = talkedNpcIds,
        fallenNpcIds = fallenNpcIds,
      )
      if (restored != null) {
        playerX = restored.playerX
        playerZ = restored.playerZ
        playerYaw = restored.yaw
        playerPitch = restored.pitch
        health = restored.health
        sanity = restored.sanity
        battery = restored.battery
        stamina = restored.stamina
        keycardLevel = restored.keycardLevel
        crouching = restored.crouching
        flashlightOn = restored.flashlightOn
        uvMode = restored.uvMode
        elapsedSec = restored.elapsedSec
        fusesCarried = restored.fusesCarried
        fusesInstalled = restored.fusesInstalled
        worldState.fusesInstalled = restored.fusesInstalled
        for (i in 0..3) discoveredDigits[i] = restored.discoveredDigits[i]
        inv = restored.inv
        guardInspected = restored.guardInspected
        camYCurrent = if (crouching) 1.05f else 1.68f
        if (restored.serverBooted) audio.startEmergencySiren()

        for (npc in npcSystem.npcs) {
          if (npc.id in talkedNpcIds) npc.talked = true
          if (npc.id in fallenNpcIds) npc.setFallenPose()
        }
        worldState.loreItems.filter { it.collected }.forEach { lore ->
          collectedLore.add(NativeLoreEntry(lore.id, lore.speaker, lore.lines.firstOrNull() ?: ""))
        }
      }
    }
  }

  private fun bindGlRenderer() {
    glRenderer.onError = { msg ->
      if (!disposed) {
        callbacks?.onEngineError(msg)
      }
    }

    glRenderer.onInitExtraGl = { renderer ->
      if (!disposed) {
        remoteRenderer.initGl(renderer)
        if (config.absurdMode) {
          chaosRenderer.initGl(renderer)
          chaosRendererInitialized = true
        } else {
          chaosRendererInitialized = false
        }
        if (hubState == null) {
          monsters.initGl(renderer)
          npcSystem.initGl(renderer)
          particles.initGl(renderer)
          viewModel.initGl(renderer)
          escapeHeliRenderer = TrailerHeliRenderer(renderer.meshes)
          if (!emittersRegistered) {
            emittersRegistered = true
            for (sv in worldState.steamVentCoords) particles.registerSteamVent(sv.x, sv.y, sv.z, sv.colorHex)
            for (sp in worldState.sparkCoords) particles.registerSparkSource(sp.x, sp.y, sp.z, sp.colorHex)
          }
        } else {
          escapeHeliRenderer = null
        }
      }
    }

    glRenderer.onUpdateFrame = { dt, tSec, renderer ->
      onGlFrameUpdate(dt, tSec, renderer)
    }

    glRenderer.onDrawExtraOpaque = { _, _ ->
      if (!disposed) {
        val wr = glRenderer.worldRenderer
        if (chaosSystem.enabled && !chaosRendererInitialized) {
          chaosRenderer.initGl(wr)
          chaosRendererInitialized = true
        }
        if (hubState != null) {
          remoteRenderer.drawOpaque(wr, remotes.values, totalSimTimeSec)
          if (chaosSystem.enabled) {
            chaosRenderer.drawOpaque(wr, chaosSystem, totalSimTimeSec)
          }
        } else {
          val arrival = cinematics.arrivalDiorama
          arrival?.drawOpaque(wr)
          if (cinematics.isEscapeVictory || worldState.airlockOpen) {
            escapeHeliRenderer?.drawOpaque(
              wr,
              escapeHeliPose.x,
              escapeHeliPose.y,
              escapeHeliPose.z,
              escapeHeliPose.yaw,
              escapeHeliPose.pitch,
              escapeHeliPose.roll,
              escapeHeliPose.rotorAngle,
              escapeHeliPose.searchYaw,
              totalSimTimeSec,
            )
          }
          monsters.drawOpaque(wr, totalSimTimeSec)
          npcSystem.drawOpaque(wr, totalSimTimeSec)
          if (chaosSystem.enabled) {
            chaosRenderer.drawOpaque(wr, chaosSystem, totalSimTimeSec)
          }
          particles.drawOpaque(wr)
          remoteRenderer.drawOpaque(wr, remotes.values, totalSimTimeSec)
          val ui = cinematics.uiState()
          viewModel.drawOpaque(
            renderer = wr,
            camX = glRenderer.camera.pos.x,
            camY = glRenderer.camera.pos.y,
            camZ = glRenderer.camera.pos.z,
            camYaw = playerYaw,
            camPitch = playerPitch,
            camRoll = camRollCurrent,
            walkBobPhase = walkBobPhase,
            stepImpact = stepImpact,
            activeSprint = sprintWanted && !crouching && !exhausted && (abs(moveX) > 0.1f || abs(moveY) > 0.1f),
            exhausted = exhausted,
            handDeltaYaw = handDeltaYaw,
            handDeltaPitch = handDeltaPitch,
            tSec = totalSimTimeSec,
            hiding = hidingLocker != null,
            inCutscene = ui.active,
            allowReachInCutscene = ui.type == CinematicType.KEYCARD_INSPECT || ui.type == CinematicType.DOOR_UNLOCK,
            flashlightOn = glRenderer.camera.flashlightOn,
            uvMode = uvMode,
            switchPulse = switchPulse,
          )
        }
      }
    }

    glRenderer.onDrawExtraTransparent = { _, _ ->
      if (!disposed) {
        val wr = glRenderer.worldRenderer
        val camPos = glRenderer.camera.pos
        if (hubState != null) {
          remoteRenderer.drawTransparent(wr, remotes.values, camPos.x, camPos.z)
        } else {
          cinematics.arrivalDiorama?.drawTransparent(wr)
          if (cinematics.isEscapeVictory || worldState.airlockOpen) {
            escapeHeliRenderer?.drawTransparent(
              wr,
              escapeHeliPose.x,
              escapeHeliPose.y,
              escapeHeliPose.z,
              escapeHeliPose.yaw,
              escapeHeliPose.pitch,
              escapeHeliPose.roll,
              escapeHeliPose.searchYaw,
              escapeHeliPose.searchPitch,
            )
          }
          monsters.drawTransparent(wr, totalSimTimeSec)
          npcSystem.drawTransparent(wr)
          particles.drawTransparent(wr, camPos)
          remoteRenderer.drawTransparent(wr, remotes.values, camPos.x, camPos.z)
          val ui = cinematics.uiState()
          viewModel.drawTransparent(
            renderer = wr,
            camX = camPos.x,
            camY = camPos.y,
            camZ = camPos.z,
            camYaw = playerYaw,
            camPitch = playerPitch,
            camRoll = camRollCurrent,
            walkBobPhase = walkBobPhase,
            stepImpact = stepImpact,
            activeSprint = sprintWanted && !crouching && !exhausted && (abs(moveX) > 0.1f || abs(moveY) > 0.1f),
            exhausted = exhausted,
            handDeltaYaw = handDeltaYaw,
            handDeltaPitch = handDeltaPitch,
            tSec = totalSimTimeSec,
            hiding = hidingLocker != null,
            inCutscene = ui.active,
            flashlightOn = glRenderer.camera.flashlightOn,
            uvMode = uvMode,
            volumetricEnabled = config.graphics.volumetricBeamEnabled,
            sputter = lowBattBlink,
          )
        }
      }
    }
  }

  // --- Public UI Controls (thread-safe) ---

  fun setJoystick(x: Float, y: Float) {
    moveX = x.coerceIn(-1f, 1f)
    moveY = y.coerceIn(-1f, 1f)
  }

  fun addLookDelta(dx: Float, dy: Float) {
    lookDeltaAccumX += dx
    lookDeltaAccumY += dy
  }

  fun toggleFlashlight() {
    glActions.offer {
      if (!alive || hidingLocker != null || cinematics.uiState().active) return@offer
      if (!flashlightOn && battery <= 0.1f) {
        showBanner("Batarya tükendi! Pil kullan.", 2.2f)
        audio.playKeycardScan(false)
        return@offer
      }
      flashlightOn = !flashlightOn
      switchPulse = 1f
      audio.playClick(if (flashlightOn) 1.15f else 0.85f)
      incMetric("flashlightToggles", 1L)
      publishHudNow()
    }
  }

  fun toggleUvMode() {
    glActions.offer {
      if (!alive || cinematics.uiState().active) return@offer
      uvMode = !uvMode
      if (uvMode && !flashlightOn && battery > 0.5f) flashlightOn = true
      switchPulse = 1f
      audio.playClick(if (uvMode) 1.32f else 0.92f)
      showBanner(if (uvMode) "UV Morötesi Mod Açık — duvarları tara!" else "Normal Taktik Fener", 2.0f)
      publishHudNow()
    }
  }

  fun toggleCrouch() {
    glActions.offer {
      if (!alive || hidingLocker != null || cinematics.uiState().active) return@offer
      crouching = !crouching
      if (crouching) sprintWanted = false
      audio.playClick(0.95f)
      publishHudNow()
    }
  }

  fun setSprint(active: Boolean) {
    glActions.offer {
      if (active && (crouching || exhausted)) return@offer
      sprintWanted = active
      publishHudNow()
    }
  }

  fun toggleSprint() {
    glActions.offer {
      if (crouching || exhausted) {
        sprintWanted = false
      } else {
        sprintWanted = !sprintWanted
      }
      publishHudNow()
    }
  }

  fun interact() {
    glActions.offer { performInteract() }
  }

  fun throwFlare() {
    glActions.offer { performThrowFlare() }
  }

  fun fireTaser() {
    glActions.offer { performFireTaser() }
  }

  fun useKalemlik() {
    glActions.offer {
      if (!alive || hidingLocker != null || cinematics.uiState().active) return@offer
      if (chaosSystem.throwKalemlik(playerX, playerZ, chaosSink)) {
        haptics.trigger("pickup", 1.1f)
        publishHudNow()
      }
    }
  }

  fun useMathBook() {
    glActions.offer {
      if (!alive || hidingLocker != null || cinematics.uiState().active) return@offer
      if (chaosSystem.throwMathBook(playerX, playerZ, chaosSink)) {
        haptics.trigger("taser_shock", 1.15f)
        publishHudNow()
      }
    }
  }

  fun answerLgsQuiz(optionIndex: Int) {
    glActions.offer {
      chaosSystem.answerQuiz(optionIndex, chaosSink)
      publishHudNow()
    }
  }

  fun useInventoryItem(itemKey: String) {
    glActions.offer { performUseInventoryItem(itemKey) }
  }

  fun submitKeypadCode(code: String) {
    glActions.offer { performSubmitKeypadCode(code) }
  }

  fun setKeypadOpen(open: Boolean) {
    keypadOpen = open
    publishHudNow()
  }

  fun setInventoryOpen(open: Boolean) {
    inventoryOpen = open
    publishHudNow()
  }

  fun setPaused(isPaused: Boolean) {
    paused = isPaused
    if (isPaused) {
      audio.pause()
    } else {
      audio.resume()
    }
  }

  fun advanceDialogue() {
    glActions.offer { cinematics.advanceNpcDialogue() }
  }

  fun recruitCompanion() {
    glActions.offer {
      val npc = cinematics.currentNpc() ?: return@offer
      val prev = npcSystem.activeCompanion()
      if (prev != null && prev.id != npc.id) {
        prev.state = "IDLE"
      }
      npc.activateCompanion()
      cinematics.skip()
      showBanner("${npc.name} yanına katıldı (${npc.spec.combatDuration.toInt()}sn)!", 3.2f)
      val line = npc.spec.combatLines.firstOrNull() ?: "Arkandayım, yürüyelim!"
      npcSpeaker.speak(npc.id, line)
      publishHudNow()
    }
  }

  fun dismissDialogue() {
    glActions.offer {
      cinematics.skip()
      publishHudNow()
    }
  }

  fun skipCutscene() {
    glActions.offer {
      cinematics.skip()
      publishHudNow()
    }
  }

  fun struggleTap() {
    glActions.offer {
      if (cinematics.uiState().type != CinematicType.GRAB_STRUGGLE) return@offer
      grabStruggleTaps++
      haptics.trigger("grab_struggle", 1.0f)
      audio.playClick(1.2f + grabStruggleTaps * 0.08f)
      if (inv.taser > 0 || grabStruggleTaps >= 5) {
        if (inv.taser > 0) {
          inv = inv.copy(taser = inv.taser - 1)
          incMetric("tasersFired", 1L)
          incMetric("monstersStunned", 1L)
          audio.playTaserZap()
          haptics.trigger("taser_shock", 1.25f)
        }
        pendingGrabMonster?.let { m ->
          m.clearGrabPose()
          m.applyTaserStun(5.5f)
          particles.triggerTaserArc(Vec3(playerX, 1.35f, playerZ), Vec3(m.x, 1.45f, m.z))
          particles.emitShockwaveRing(m.x, 0.35f, m.z, 0x00e5ff, 12f)
        }
        pendingGrabMonster = null
        cinematics.skip()
        adrenalineTimer = 2.6f
        stamina = max(stamina, 55f)
        exhausted = false
        showBanner("Kurtuldun! Yaratık şoklandı — hemen kaç!", 2.8f)
      }
    }
  }

  fun setSensitivity(value: Float) {
    config = config.copy(sensitivity = value.coerceIn(0.4f, 2.2f))
  }

  fun setDifficulty(difficulty: GameDifficulty) {
    config = config.copy(difficulty = difficulty)
  }

  fun setGraphics(graphics: GraphicsSettings, performanceMode: Boolean) {
    val prev = config.graphics
    config = config.copy(graphics = graphics, performanceMode = performanceMode)
    glRenderer.graphicsSettings = graphics
    particles.setPerformanceMode(performanceMode || memoryTier == DeviceMemoryTier.LOW)
    if (prev.preset != graphics.preset || prev.anisotropy != graphics.anisotropy) {
      glRenderer.requestGlReinit()
    }
  }

  fun setOrientationMode(mode: OrientationFixMode) {
    config = config.copy(orientationMode = mode)
  }

  fun setAudioConfig(mode: AudioQualityMode, masterVolume: Float, performanceMode: Boolean) {
    config = config.copy(audioMode = mode, masterVolume = masterVolume, performanceMode = performanceMode)
    audio.setAudioSettings(mode, masterVolume, performanceMode)
    npcSpeaker.updateSettings(mode, masterVolume)
  }

  fun setHapticConfig(enabled: Boolean, intensity: Float, performanceMode: Boolean) {
    config = config.copy(vibrationEnabled = enabled, vibrationIntensity = intensity, performanceMode = performanceMode)
    haptics.updateSettings(enabled, intensity, performanceMode)
  }

  fun setMicSettings(enabled: Boolean, hasPermission: Boolean) {
    config = config.copy(micEnabled = enabled, hasMicPermission = hasPermission)
    network.updateVoiceSettings(enabled, hasPermission)
    publishHudNow()
  }

  private fun applySettings(cfg: NativeSessionConfig) {
    glRenderer.graphicsSettings = cfg.graphics
    particles.setPerformanceMode(cfg.performanceMode || memoryTier == DeviceMemoryTier.LOW)
    audio.setAudioSettings(cfg.audioMode, cfg.masterVolume, cfg.performanceMode)
    haptics.updateSettings(cfg.vibrationEnabled, cfg.vibrationIntensity, cfg.performanceMode)
    npcSpeaker.updateSettings(cfg.audioMode, cfg.masterVolume)
  }

  fun saveCheckpointNow() {
    if (disposed) return
    val json = synchronized(stateLock) {
      if (disposed || config.mode != GameMode.OFFLINE || !alive || gameEnded) return@synchronized null
      NativeCheckpointCodec.encode(
        worldState = worldState,
        monsters = monsters.all,
        talkedNpcIds = talkedNpcIds,
        fallenNpcIds = fallenNpcIds,
        playerX = playerX,
        playerZ = playerZ,
        yaw = playerYaw,
        pitch = playerPitch,
        health = health,
        sanity = sanity,
        battery = battery,
        stamina = stamina,
        keycardLevel = keycardLevel,
        crouching = crouching,
        flashlightOn = flashlightOn,
        uvMode = uvMode,
        elapsedSec = elapsedSec,
        fusesCarried = fusesCarried,
        fusesInstalled = fusesInstalled,
        discoveredDigits = discoveredDigits,
        inv = inv,
        guardInspected = guardInspected,
      )
    } ?: return
    callbacks?.onSaveCheckpoint(json)
  }

  fun dispose() {
    if (disposed) return
    saveCheckpointNow()
    disposed = true
    runCatching { flushAchievements(force = true) }
    glRenderer.onError = null
    callbacks = null
    glActions.clear()
    runCatching { network.dispose() }
    runCatching { audio.dispose() }
    runCatching { npcSpeaker.shutdown() }
  }

  // --- Main GL Simulation Tick ---

  private fun onGlFrameUpdate(dt: Float, elapsedGlSec: Float, renderer: BunkerGlRenderer) {
    if (disposed) return
    synchronized(stateLock) {
      if (disposed) return
      while (true) {
        if (disposed) return
        val action = glActions.poll() ?: break
        runCatching { action.invoke() }
      }

      fpsAccumSec += dt
      fpsFrames++
      if (fpsAccumSec >= 0.5f) {
        currentFps = (fpsFrames / fpsAccumSec).roundToInt().coerceAtLeast(1)
        fpsAccumSec = 0f
        fpsFrames = 0
      }

      totalSimTimeSec = elapsedGlSec
      if (paused) return

      val diff = EngineDifficultyProfile.from(config.difficulty)
      val nowMs = SystemClock.elapsedRealtime()

      if (hubState != null) {
        onGlHubFrameUpdate(dt, renderer, nowMs)
        return
      }

    if (statusBannerTimer > 0f) {
      statusBannerTimer = max(0f, statusBannerTimer - dt)
      if (statusBannerTimer <= 0f) statusBanner = ""
    }
    if (subtitleTimer > 0f) {
      subtitleTimer = max(0f, subtitleTimer - dt)
      if (subtitleTimer <= 0f) subtitleState = null
    }
    if (damageFlash > 0f) damageFlash = max(0f, damageFlash - dt * 1.4f)
    if (jumpscareFlash > 0f) jumpscareFlash = max(0f, jumpscareFlash - dt * 1.15f)
    if (taserCooldown > 0f) taserCooldown = max(0f, taserCooldown - dt)
    if (flareCooldown > 0f) flareCooldown = max(0f, flareCooldown - dt)
    if (switchPulse > 0f) switchPulse = max(0f, switchPulse - dt * 6.5f)
    if (doorSteamCooldown > 0f) doorSteamCooldown = max(0f, doorSteamCooldown - dt)
    if (mimicTimer > 0f) {
      mimicTimer = max(0f, mimicTimer - dt)
      if (mimicTimer <= 0f) {
        activeMimicBanner = false
        mimicSpeakerName = ""
      }
    }

    // Animate bi-parting sliding doors, airlock & locker doors smoothly with hydraulic steam & damped spring swing
    var emitSlideSteam = false
    for (d in worldState.doors) {
      val tgt = if (d.isOpen) 1f else 0f
      val diffDoor = tgt - d.openProgress
      if (abs(diffDoor) > 0.005f) {
        val rate = if (d.isOpen) 5.4f else 4.6f
        d.openProgress += diffDoor * min(1f, dt * rate)
        if (doorSteamCooldown <= 0f && d.openProgress in 0.12f..0.82f) {
          val c = cos(d.rotY)
          val s = sin(d.rotY)
          val lat = (0.35f + d.openProgress * 0.75f) * (if ((totalSimTimeSec * 10f).toInt() % 2 == 0) 1f else -1f)
          particles.emitSmoke(d.x + c * lat, 1.35f, d.z - s * lat, 0xc8e4ee, size = 0.48f, vy = 0.70f)
          emitSlideSteam = true
        }
      } else {
        d.openProgress = tgt
      }
    }
    val airTarget = if (worldState.airlockOpen) 1f else 0f
    val diffAir = airTarget - worldState.airlockProgress
    if (abs(diffAir) > 0.005f) {
      worldState.airlockProgress += diffAir * min(1f, dt * 4.0f)
      if (doorSteamCooldown <= 0f && worldState.airlockProgress in 0.10f..0.85f) {
        val side = if ((totalSimTimeSec * 12f).toInt() % 2 == 0) 1f else -1f
        particles.emitSmoke(7.0f + side * (0.4f + worldState.airlockProgress * 1.1f), 1.55f, 30.8f, 0xd4eaf4, size = 0.65f, vy = 0.90f)
        emitSlideSteam = true
      }
    } else {
      worldState.airlockProgress = airTarget
    }
    if (emitSlideSteam) {
      doorSteamCooldown = 0.14f
    }
    for (lk in worldState.lockers) {
      if (lk.swingTimer > 0f) {
        lk.swingTimer = max(0f, lk.swingTimer - dt)
        val u = 1f - (lk.swingTimer / 0.55f).coerceIn(0f, 1f)
        lk.openProgress = (sin(u * PI.toFloat() * 1.35f) * kotlin.math.exp(-u * 1.9f) * 1.35f).coerceIn(0f, 1f)
      } else {
        lk.openProgress = 0f
      }
    }

    val cutUi = cinematics.uiState()
    if (phase == GamePhase.PLAYING && alive && !gameEnded && !cutUi.active) {
      elapsedSec += dt
      minuteSecAccum += dt
      if (minuteSecAccum >= 60f) {
        minuteSecAccum -= 60f
        incMetric("minutesPlayed", 1L)
      }
    }

    // Update Cinematics & Arrival Diorama
    cinematics.update(dt, totalSimTimeSec, particles)

    // Update player look & movement if playing & alive & free
    if (phase == GamePhase.PLAYING && alive && !gameEnded) {
      updatePlayerSimulation(dt, nowMs, diff, cutUi.active)
    }

    // Update world particles & viewmodel reach arm
    particles.update(dt, totalSimTimeSec)
    viewModel.updateReach(
      dt,
      allowed = !cutUi.active || cutUi.type == CinematicType.KEYCARD_INSPECT || cutUi.type == CinematicType.DOOR_UNLOCK,
    )

    // Update NPC idle animations & active companion combat AI
    updateNpcsAndCompanion(dt)

    // Update Monsters (Host or Solo runs full AI; Client smoothly interpolates snapshot)
    updateMonstersAndThreat(dt, nowMs, diff, cutUi.active)

    // Update Saçmalık Modu (Absurd Chaos actors, SCPs, props, quiz)
    if (phase == GamePhase.PLAYING && alive && !gameEnded && !cutUi.active) {
      chaosSystem.update(
        dt = dt,
        playerX = playerX,
        playerZ = playerZ,
        camFwdX = renderer.camera.forward.x,
        camFwdZ = renderer.camera.forward.z,
        hiding = hidingLocker != null,
        doors = worldState.doors,
        sink = chaosSink,
      )
    }

    // Update Multiplayer Remotes & Network Sync
    updateMultiplayerSync(nowMs, dt)

    // Escape helicopter finale camera/outdoor visibility/rotor-wash & idle pad state
    if (cinematics.isEscapeVictory) {
      val escCam = renderer.camera
      cinematics.applyCameraOverride(totalSimTimeSec, escCam)
      escCam.flashlightOn = false
      renderer.farPlane = 140f
      renderer.fogDensityOverride = 0.017f
      renderer.ambientScale = 2.5f

      val uEsc = cinematics.escapeProgress
      TrailerHeliRenderer.computeEscapePose(uEsc, totalSimTimeSec, escapeHeliPose)
      if (totalSimTimeSec - lastEscapeHeliSmokeT >= 0.14f) {
        lastEscapeHeliSmokeT = totalSimTimeSec
        if (uEsc < 0.36f) {
          particles.emitSmoke(
            TrailerHeliRenderer.PAD_X + (Random.nextFloat() - 0.5f) * 3.8f,
            0.25f,
            TrailerHeliRenderer.PAD_Z + (Random.nextFloat() - 0.5f) * 3.8f,
            0xc8d8e0,
            size = 1.05f,
            vy = 1.25f,
          )
        } else {
          particles.emitSparks(
            escapeHeliPose.x,
            escapeHeliPose.y + 0.6f,
            escapeHeliPose.z - 1.5f,
            0xff9800,
            4,
            0.75f,
          )
        }
      }
    } else {
      renderer.farPlane = 64f
      renderer.fogDensityOverride = null
      renderer.ambientScale = 1f
      if (worldState.airlockOpen) {
        TrailerHeliRenderer.computeEscapePose(0f, totalSimTimeSec, escapeHeliPose)
      }
    }

    // Sync Audio Listener & Adaptive Music
    val cam = renderer.camera
    audio.updateListener(cam.pos.x, cam.pos.y, cam.pos.z, cam.forward.x, cam.forward.z)
    audio.updateAdaptiveMusic(nowMs, prevMonsterDist, wasInChase, worldState.serverActive)
    network.updateListenerPosition(cam.pos.x, cam.pos.z)

    // Add dynamic lights for Arrival diorama, Escape Helicopter, Monsters, NPCs, Chaos, Particles
    cinematics.arrivalDiorama?.let { diorama ->
      renderer.frameExtraLights.add(
        DynamicPointLight(diorama.spawnX, diorama.podY + 2.15f, diorama.spawnZ, 0.35f, 0.90f, 1.0f, 2.5f, 10f)
      )
      renderer.frameExtraLights.add(
        DynamicPointLight(diorama.spawnX, diorama.podY + 2.65f, diorama.spawnZ, 1f, 0.25f, 0.12f, 3.2f, 12f)
      )
    }
    if (cinematics.isEscapeVictory || worldState.airlockOpen) {
      escapeHeliRenderer?.collectLights(
        renderer.frameExtraLights,
        escapeHeliPose.x,
        escapeHeliPose.y,
        escapeHeliPose.z,
        totalSimTimeSec,
        inAir = cinematics.isEscapeVictory && cinematics.escapeProgress > 0.25f,
      )
    }
    monsters.collectAuraLights(renderer.frameExtraLights)
    npcSystem.collectLights(renderer.frameExtraLights, totalSimTimeSec)
    chaosSystem.collectLights(renderer.frameExtraLights)
    particles.collectLights(renderer.frameExtraLights)

    // Evaluate nearest interactive prompt & auto-save/telemetry cadence
    evaluateInteractions(nowMs)

    if (config.mode == GameMode.OFFLINE && elapsedSec >= nextAutoSaveSec && alive && !gameEnded && !cutUi.active) {
      nextAutoSaveSec = elapsedSec + 14f
      saveCheckpointNow()
    }
    if (elapsedSec >= nextAchFlushSec) {
      nextAchFlushSec = elapsedSec + 20f
      flushAchievements(force = false)
    }

      if (nowMs >= nextTelemetryMs) {
        nextTelemetryMs = nowMs + if (config.performanceMode) 155L else 110L
        publishHudNow()
      }
    }
  }

  private fun updatePlayerSimulation(
    dt: Float,
    nowMs: Long,
    diff: EngineDifficultyProfile,
    inCutscene: Boolean,
  ) {
    // Consume queued touch look deltas
    val dxLook = lookDeltaAccumX
    val dyLook = lookDeltaAccumY
    lookDeltaAccumX = 0f
    lookDeltaAccumY = 0f

    if (!inCutscene && !keypadOpen && !inventoryOpen) {
      val lookGain = 0.0042f * config.sensitivity
      playerYaw -= dxLook * lookGain
      playerPitch = (playerPitch - dyLook * lookGain).coerceIn(-1.38f, 1.38f)
    }

    // Hand inertia lag
    val dyaw = GlMath.wrapAngle(playerYaw - lastYawForHand)
    val dpitch = playerPitch - lastPitchForHand
    lastYawForHand = playerYaw
    lastPitchForHand = playerPitch
    handDeltaYaw = (handDeltaYaw + dyaw * 0.55f).coerceIn(-0.18f, 0.18f) * max(0f, 1f - dt * 11f)
    handDeltaPitch = (handDeltaPitch + dpitch * 0.55f).coerceIn(-0.16f, 0.16f) * max(0f, 1f - dt * 11f)

    val movingInput = abs(moveX) > 0.08f || abs(moveY) > 0.08f
    val activeSprint = !inCutscene && hidingLocker == null && sprintWanted && !crouching && !exhausted && movingInput

    if (adrenalineTimer > 0f) adrenalineTimer = max(0f, adrenalineTimer - dt)

    if (activeSprint) {
      stamina = max(0f, stamina - 18.5f * dt)
      if (stamina <= 0.1f) {
        exhausted = true
        sprintWanted = false
        audio.playExhaustedBreath(heavy = true, intensity = 1.15f)
      }
    } else {
      val regen = (if (crouching) 22f else 15.5f) * diff.staminaRegenMult
      stamina = min(100f, stamina + regen * dt)
      if (exhausted && stamina >= 34f) {
        exhausted = false
        audio.playRecoverySigh()
      }
    }

    var speed = 0f
    var didMove = false
    if (!inCutscene && hidingLocker == null && !keypadOpen && !inventoryOpen && movingInput) {
      speed = when {
        crouching -> 2.15f
        activeSprint -> 5.75f
        exhausted -> 2.65f
        else -> 3.65f
      }
      if (adrenalineTimer > 0f) speed *= 1.18f

      // Forward along OpenGL -Z rotated by yaw: (-sin(yaw), -cos(yaw)); Right = (cos(yaw), -sin(yaw))
      val fwdX = -sin(playerYaw)
      val fwdZ = -cos(playerYaw)
      val rgtX = cos(playerYaw)
      val rgtZ = -sin(playerYaw)

      val len = hypot(moveX, moveY).coerceAtLeast(1f)
      val nxInput = moveX / len
      val nyInput = moveY / len
      val vx = (rgtX * nxInput + fwdX * nyInput) * speed * dt
      val vz = (rgtZ * nxInput + fwdZ * nyInput) * speed * dt

      val oldX = playerX
      val oldZ = playerZ
      val rad = 0.34f
      if (!StationMap.checkCollision(playerX + vx, playerZ, rad, worldState.airlockOpen, worldState.doors)) {
        playerX += vx
      }
      if (!StationMap.checkCollision(playerX, playerZ + vz, rad, worldState.airlockOpen, worldState.doors)) {
        playerZ += vz
      }
      val movedDist = hypot(playerX - oldX, playerZ - oldZ)
      if (movedDist > 0.002f) {
        didMove = true
        metersWalkedAccum += movedDist
        if (metersWalkedAccum >= 1f) {
          val m = metersWalkedAccum.toLong()
          metersWalkedAccum -= m.toFloat()
          incMetric("metersWalked", m)
        }
        if (activeSprint) {
          metersSprintedAccum += movedDist
          if (metersSprintedAccum >= 1f) {
            val m = metersSprintedAccum.toLong()
            metersSprintedAccum -= m.toFloat()
            incMetric("metersSprinted", m)
          }
        }
      }
    }

    if (crouching && !inCutscene) {
      crouchSecAccum += dt
      if (crouchSecAccum >= 1f) {
        val s = crouchSecAccum.toLong()
        crouchSecAccum -= s.toFloat()
        incMetric("crouchSeconds", s)
      }
    }

    // Surface footsteps, puddles, wet footprints & haptics
    val surface = StationMap.getFloorSurfaceAt(playerX, playerZ, worldState.puddleZones)
    if (didMove) {
      val bobFreq = if (activeSprint) 14.5f else if (crouching) 6.5f else 9.6f
      walkBobPhase += dt * bobFreq
      val stepTriggered = audio.playFootstep(activeSprint, crouching, exhausted, surface.name)
      if (stepTriggered) {
        stepImpact = if (activeSprint) 0.045f else if (crouching) 0.012f else 0.025f
        when (surface) {
          FloorSurface.PUDDLE -> {
            wetStepsLeft = 8
            particles.emitWaterSplash(playerX, playerZ, if (activeSprint) 1.3f else 0.85f)
            haptics.trigger("puddle_step", if (activeSprint) 1.15f else 0.8f)
          }
          FloorSurface.METAL -> {
            haptics.trigger("metal_step", if (activeSprint) 1.1f else 0.75f)
          }
          FloorSurface.TILE -> {
            haptics.trigger("tile_step", 0.65f)
          }
          FloorSurface.CONCRETE -> {
            if (activeSprint) haptics.trigger("concrete_step", 0.7f)
          }
        }
        if (wetStepsLeft > 0 && surface != FloorSurface.PUDDLE) {
          wetStepsLeft--
          wetLeftFoot = !wetLeftFoot
          particles.spawnFootprint(playerX, playerZ, playerYaw, wetLeftFoot, surface)
        }
      }
    } else {
      walkBobPhase += dt * 1.4f
    }
    stepImpact = max(0f, stepImpact - dt * 0.24f)

    // Safe Zone sanity recovery & Airlock escape victory check
    val gx = StationMap.worldToGridX(playerX)
    val gz = StationMap.worldToGridZ(playerZ)
    val inSafeZone = StationMap.isSafeZoneCell(gx, gz)
    if (!wasSafeZoneLastTick && inSafeZone && prevMonsterDist < 12f) {
      incMetric("closeCalls", 1L)
      incMetric("chasesEscaped", 1L)
    }
    wasSafeZoneLastTick = inSafeZone

    if (inSafeZone) {
      val oldSan = sanity
      sanity = min(100f, sanity + 4.8f * dt)
      val gained = sanity - oldSan
      if (gained > 0f) {
        sanityRecoveredAccum += gained
        if (sanityRecoveredAccum >= 1f) {
          val pts = sanityRecoveredAccum.toLong()
          sanityRecoveredAccum -= pts.toFloat()
          incMetric("sanityRecovered", pts)
        }
      }
    } else {
      val drainBase = if (flashlightOn) 0.42f else 1.55f
      val threatMult = if (prevMonsterDist < 10f) 2.2f else 1.0f
      sanity = max(0f, sanity - drainBase * threatMult * diff.sanityDrainMult * dt)
    }

    // Flashlight Battery drain & low battery sputter
    if (flashlightOn && hidingLocker == null && !inCutscene) {
      val drain = (if (uvMode) 1.85f else 1.05f) * diff.batteryDrainMult * dt
      battery = max(0f, battery - drain)
      if (uvMode) {
        uvSecAccum += dt
        if (uvSecAccum >= 1f) {
          val s = uvSecAccum.toLong()
          uvSecAccum -= s.toFloat()
          incMetric("uvSeconds", s)
        }
      }
      if (battery <= 0.05f) {
        battery = 0f
        flashlightOn = false
        audio.playClick(0.65f)
        showBanner("Fener pili tükendi! Çantandan pil kullan.", 3.0f)
      } else if (battery < 20f) {
        lowBattWarnTimer -= dt
        if (lowBattWarnTimer <= 0f) {
          lowBattWarnTimer = 1.6f + Random.nextFloat() * 1.4f
          lowBattBlink = 0.22f
          audio.playLowBatterySpark()
          haptics.trigger("low_battery_tick", 0.7f)
        }
      }
    }
    lowBattBlink = min(1f, lowBattBlink + dt * 4.2f)

    // Exit Airlock Victory Trigger (beyond z > world(10.5, 18.7) while airlockOpen)
    if (worldState.airlockOpen && playerZ >= worldState.airlockPos.z + 2.1f) {
      triggerEscapeVictory()
      return
    }

    // Apply camera pose (unless CinematicManager overrides camera)
    val cam = glRenderer.camera
    if (!cinematics.applyCameraOverride(totalSimTimeSec, cam)) {
      val targetY = when {
        hidingLocker != null -> 1.42f
        crouching -> 1.05f
        else -> 1.68f
      }
      camYCurrent += (targetY - camYCurrent) * min(1f, dt * 10f)
      val bobAmp = if (didMove) (if (activeSprint) 0.048f else if (crouching) 0.015f else 0.026f) else 0.004f
      val bobOffsetY = sin(walkBobPhase) * bobAmp - stepImpact
      val targetRoll = if (didMove) (-moveX * 0.022f + sin(walkBobPhase * 0.5f) * (if (activeSprint) 0.018f else 0.006f)) else 0f
      camRollCurrent += (targetRoll - camRollCurrent) * min(1f, dt * 10f)
      val targetFov = if (activeSprint) 78f else if (crouching) 68f else 72f
      camFovCurrent += (targetFov - camFovCurrent) * min(1f, dt * 7.5f)

      val cx = hidingLocker?.x ?: playerX
      val cz = hidingLocker?.z ?: playerZ
      cam.pos.set(cx, camYCurrent + bobOffsetY, cz)
      val cosP = cos(playerPitch)
      cam.forward.set(-sin(playerYaw) * cosP, sin(playerPitch), -cos(playerYaw) * cosP).normalize()
      cam.right.set(cos(playerYaw), 0f, -sin(playerYaw)).normalize()
      cam.up.set(
        cam.right.y * cam.forward.z - cam.right.z * cam.forward.y,
        cam.right.z * cam.forward.x - cam.right.x * cam.forward.z,
        cam.right.x * cam.forward.y - cam.right.y * cam.forward.x,
      ).normalize()
      cam.fovDeg = camFovCurrent
    }

    cam.flashlightOn = flashlightOn && hidingLocker == null && battery > 0.1f
    cam.uvMode = uvMode
    cam.flashlightIntensity = (if (uvMode) 4.8f else 6.0f) * lowBattBlink
    cam.damageFlash = damageFlash
    cam.sanityRatio = (sanity / 100f).coerceIn(0f, 1f)
  }

  private fun updateNpcsAndCompanion(dt: Float) {
    val activeSpeechNpcId = cinematics.currentNpc()?.id
    val talkPulse = 0.5f + 0.5f * sin(totalSimTimeSec * 14f)

    for (npc in npcSystem.npcs) {
      if (npc.state == "FOLLOW" || npc.state == "COMBAT") {
        npc.updateCompanion(
          dt = dt,
          tSec = totalSimTimeSec,
          playerX = playerX,
          playerZ = playerZ,
          monsters = monsters.all,
          doors = worldState.doors,
          onFireShot = { n, target, startV, endV ->
            particles.emitCompanionBolt(startV, endV, n.spec.weaponColorHex)
            audio.playCompanionShot(n.spec.weaponType, n.x, n.z)
            haptics.trigger("companion_shot", 0.85f)
            if (n.spec.weaponType == "EMP_DISRUPTOR") {
              target.applyTaserStun(2.2f)
            } else {
              target.applyTaserStun(0.8f)
            }
          },
          onFallOrExpire = { n, _ ->
            if (n.id !in fallenNpcIds) {
              fallenNpcIds.add(n.id)
              companionSacrificedThisRun = true
              incMetric("companionsSacrificed", 1L)
              cinematics.startCompanionFate(
                npc = n,
                monsters = monsters,
                particles = particles,
                onCue = { cue ->
                  if (cue == "sacrifice_blast") {
                    audio.playCompanionSacrifice(n.x, n.z)
                    haptics.trigger("sacrifice_blast", 1.35f)
                  }
                },
                onDone = {
                  showBanner("${n.name} geçidi açık tutmak için kendini feda etti...", 4.5f)
                },
              )
              npcSpeaker.speak(n.id, n.spec.sacrificeLine)
            }
          },
          onCallout = { n, line ->
            setSubtitle(n.name, line, n.spec.accentColorHex, 3.8f)
            npcSpeaker.speak(n.id, line)
          },
        )
      } else {
        npc.updateIdle(
          tSec = totalSimTimeSec,
          playerX = playerX,
          playerZ = playerZ,
          isTalking = npc.id == activeSpeechNpcId,
          talkPulse = talkPulse,
        )
      }
    }
  }

  private fun updateMonstersAndThreat(
    dt: Float,
    nowMs: Long,
    diff: EngineDifficultyProfile,
    inCutscene: Boolean,
  ) {
    aliveIdsScratch.clear()
    ownersScratch.clear()
    ownedIndicesScratch.clear()
    ownedNamesScratch.clear()

    if (role == RoomRole.SOLO || remotes.isEmpty()) {
      for (idx in 0 until monsters.all.size) {
        ownedIndicesScratch.add(idx)
      }
      assignedMonsterLabelCache = ""
    } else {
      if (alive) aliveIdsScratch.add(network.myId)
      for (r in remotes.values) {
        if (r.alive) aliveIdsScratch.add(r.id)
      }
      if (aliveIdsScratch.isNotEmpty()) {
        aliveIdsScratch.sort()
        ownersScratch.addAll(aliveIdsScratch)
      } else {
        ownersScratch.add(network.myId)
        for (k in remotes.keys) ownersScratch.add(k)
        ownersScratch.sort()
      }
      val allMonsters = monsters.all
      for (idx in 0 until allMonsters.size) {
        val m = allMonsters[idx]
        val ownerId = if (ownersScratch.isEmpty()) network.myId else ownersScratch[idx % ownersScratch.size]
        if (ownerId == network.myId) {
          ownedIndicesScratch.add(idx)
          ownedNamesScratch.add(m.name)
        }
      }
      assignedMonsterLabelCache = ownedNamesScratch.joinToString(", ")
    }

    if (ownedIndicesScratch.isNotEmpty()) {
      targetsScratch.clear()
      targetsScratch.add(
        PlayerTargetInfo(
          id = network.myId,
          name = config.playerName,
          x = playerX,
          z = playerZ,
          alive = alive,
          hiding = hidingLocker != null,
          crouching = crouching,
          sprinting = sprintWanted && !crouching && !exhausted,
          flashlightOn = flashlightOn && hidingLocker == null && battery > 0.5f,
          micLevel = if (config.micEnabled && config.hasMicPermission) network.micLevel else 0f,
        )
      )
      for (r in remotes.values) {
        targetsScratch.add(
          PlayerTargetInfo(
            id = r.id,
            name = r.name,
            x = r.x,
            z = r.z,
            alive = r.alive,
            hiding = r.hiding,
            crouching = r.crouching,
            sprinting = r.sprinting,
            flashlightOn = r.flashlightOn,
            micLevel = r.micLevel,
          )
        )
      }

      flaresScratch.clear()
      val activeFlares = particles.activeFlares
      for (i in 0 until activeFlares.size) {
        val fl = activeFlares[i]
        flaresScratch.add(ActiveFlarePos(fl.x, fl.z))
      }
      val tuning = DifficultyTuning(diff.speedMult, diff.detectMult, diff.damage)

      monsters.updateOwnedHost(
        ownedIndices = ownedIndicesScratch,
        dt = dt,
        players = targetsScratch,
        alarmActive = worldState.serverActive,
        doors = worldState.doors,
        flares = flaresScratch,
        diffCfg = tuning,
        onPlayerHit = { hitPlayerId, monsterName ->
          if (hitPlayerId == network.myId) {
            handleLocalPlayerHit(monsterName, diff.damage)
          } else {
            network.sendPlayerHit(hitPlayerId, monsterName)
          }
        },
        onMimicTrigger = { mimicName ->
          activeMimicBanner = true
          mimicSpeakerName = mimicName
          mimicTimer = 3.2f
          audio.playSkinwalkerMimic()
          if (role != RoomRole.SOLO) {
            network.sendMimicEvent(mimicName, monsters.yanki.x, monsters.yanki.z)
          }
        },
        onMonsterDoor = { door, opening ->
          if (opening && !door.isOpen) {
            door.isOpen = true
            audio.playDoorSound(opening = true, denied = false, worldX = door.x, worldZ = door.z)
          }
        },
      )

      if (role != RoomRole.SOLO && nowMs >= nextMonsterBroadcastMs) {
        nextMonsterBroadcastMs = nowMs + 75L
        for (idx in ownedIndicesScratch) {
          val m = monsters.all[idx]
          network.sendMonsterState(m.name, m.x, m.z, m.yaw, m.state)
        }
      }
    }

    // Smoothly interpolate any monster simulated on another peer's device
    val allMonsters = monsters.all
    for (idx in 0 until allMonsters.size) {
      if (idx !in ownedIndicesScratch) {
        val m = allMonsters[idx]
        m.x += (m.targetX - m.x) * min(1f, dt * 10f)
        m.z += (m.targetZ - m.z) * min(1f, dt * 10f)
        m.interpolateHeightRemote(dt)
      }
    }

    tavanSpotWarnCooldown = max(0f, tavanSpotWarnCooldown - dt)
    tavanSparkCooldown = max(0f, tavanSparkCooldown - dt)
    val tavan = monsters.tavan
    if (tavan.ceilingDropBurstPending) {
      tavan.ceilingDropBurstPending = false
      particles.emitShockwaveRing(tavan.x, 0.25f, tavan.z, 0xff3d00, 10.5f)
      particles.emitSparks(tavan.x, 0.45f, tavan.z, 0xff7043, 18, 1.35f)
      audio.playObjectBounce("METAL", 1.15f, "METAL", tavan.x, tavan.z)
      audio.playMonsterRoar("SURUNGEN", tavan.x, tavan.z)
      if (hypot(tavan.x - playerX, tavan.z - playerZ) < 10f) {
        haptics.trigger("heavy_stomp", 1.25f)
      }
    }

    // Upward flashlight beam spots & deters TAVAN-11 when stalking on the ceiling
    if (alive && !inCutscene && flashlightOn && hidingLocker == null && battery > 1f && tavan.y > 2.2f) {
      val cam = glRenderer.camera
      if (cam.forward.y > 0.24f) {
        val dx = tavan.x - cam.pos.x
        val dy = (tavan.y - 0.28f) - cam.pos.y
        val dz = tavan.z - cam.pos.z
        val dist3 = kotlin.math.sqrt(dx * dx + dy * dy + dz * dz)
        if (dist3 in 0.8f..13.5f) {
          val dot3 = (dx * cam.forward.x + dy * cam.forward.y + dz * cam.forward.z) / dist3
          if (dot3 > 0.84f && StationMap.hasLineOfSight(playerX, playerZ, tavan.x, tavan.z, worldState.doors)) {
            if (tavan.applyFlashlightDeterrent(uvMode, playerX, playerZ)) {
              audio.playCrawlerHiss(dist3, true, tavan.x, tavan.z)
              if (tavanSpotWarnCooldown <= 0f) {
                tavanSpotWarnCooldown = 6.0f
                showBanner(
                  if (uvMode) "UV ışığı TAVAN-11'i tavana geri püskürttü!" else "YUKARIYA BAK! TAVAN-11 tavandan takip ediyor!",
                  2.4f,
                )
              }
            }
          }
        }
      }
    }

    if (tavan.y > 2.2f && tavanSparkCooldown <= 0f) {
      val dTavan = hypot(tavan.x - playerX, tavan.z - playerZ)
      if (dTavan < 11.5f) {
        tavanSparkCooldown = if (tavan.state == "CEILING_STALK") 0.42f else 0.95f
        particles.emitSparks(tavan.x, tavan.y - 0.15f, tavan.z, 0xff8a3d, 3, 0.65f)
      }
    }

    // Spatial threat audio + haptics
    var closestDist = 99f
    var closestName = ""
    var anyChase = false
    for (m in monsters.all) {
      val d = hypot(m.x - playerX, m.z - playerZ)
      if (d < closestDist) {
        closestDist = d
        closestName = m.name
        currentMonsterState = m.state
      }
      if (m.state == "CHASE" || m.state == "CEILING_DROP" || m.state == "CEILING_STALK") anyChase = true

      val mChasing = m.state == "CHASE" || m.state == "CEILING_DROP" || m.state == "CEILING_STALK"
      val surf = StationMap.getFloorSurfaceAt(m.x, m.z, worldState.puddleZones).name
      when (m.name) {
        "YANKI-01" -> {
          audio.updateMonsterPosition(m.x, 1.5f, m.z)
          audio.playMonsterFootstep(d, mChasing, surf, m.x, m.z)
        }
        "GÖLGE-04" -> {
          audio.updateStalkerPosition(m.x, 1.6f, m.z)
          audio.playStalkerSonar(d, mChasing, m.x, m.z)
          audio.playStalkerStep(d, mChasing, surf, m.x, m.z)
        }
        "SÜRÜNGEN-07" -> {
          audio.playCrawlerStep(d, mChasing, m.x, m.z)
          audio.playCrawlerHiss(d, mChasing, m.x, m.z)
        }
        "TAVAN-11" -> {
          if (m.y > 2.2f) {
            audio.playCrawlerHiss(d, mChasing, m.x, m.z)
            audio.playCrawlerStep(d, mChasing, m.x, m.z)
          } else {
            audio.playCrawlerStep(d, mChasing, m.x, m.z)
          }
        }
        "NÖBETÇİ-09" -> {
          if (audio.playHeavyStep(d, mChasing, m.x, m.z)) {
            haptics.trigger("heavy_stomp", (1f - d / 14f).coerceIn(0.35f, 1.1f))
          }
        }
      }
    }

    if (anyChase && !wasInChase && !inCutscene) {
      val roarKey = when (closestName) {
        "GÖLGE-04" -> "GOLGE"
        "SÜRÜNGEN-07", "TAVAN-11" -> "SURUNGEN"
        "NÖBETÇİ-09" -> "NOBETCI"
        else -> "YANKI"
      }
      audio.playMonsterRoar(roarKey)
    }

    prevMonsterDist = closestDist
    currentThreatMonsterName = closestName
    wasInChase = anyChase

    if (closestDist < 12f && alive && !inCutscene) {
      audio.playHeartbeat(closestDist, exhausted)
    } else if (exhausted && alive && !inCutscene) {
      audio.playHeartbeat(9f, true)
      audio.playExhaustedBreath(heavy = false, intensity = 0.85f)
    }

    if (closestDist < 8.5f && nowMs % 750L < 22L && alive && !inCutscene) {
      haptics.trigger("proximity_pulse", ((8.5f - closestDist) / 8.5f).coerceIn(0.2f, 1f))
    }
  }

  private fun handleLocalPlayerHit(monsterName: String, damageAmt: Float) {
    if (!alive || cinematics.uiState().active || gameEnded) return
    val attacker = monsters.findByName(monsterName) ?: monsters.yanki
    hidingLocker = null

    health = max(0f, health - damageAmt)
    sanity = max(0f, sanity - 18f)
    damageFlash = 1.0f
    jumpscareFlash = 0.95f
    jumpscareMonster = monsterName
    audio.playDamageHit()
    audio.playJumpscare()
    haptics.trigger("jumpscare", 1.3f)

    if (health > 0f && inv.taser > 0) {
      pendingGrabMonster = attacker
      grabStruggleTaps = 0
      cinematics.startGrabStruggle(attacker, playerX, playerZ, playerYaw, inv.taser) {
        if (pendingGrabMonster != null) {
          pendingGrabMonster = null
          adrenalineTimer = 2.0f
          audio.playAdrenalineRinging()
          showBanner("Son anda sıyrıldın — adrenalin devrede!", 2.5f)
        }
      }
    } else if (health <= 0f) {
      alive = false
      audio.playBoneCrunch()
      haptics.trigger("grab_bite", 1.4f)
      cinematics.startGrabKill(attacker, playerX, playerZ, playerYaw) {
        finishGame(escaped = false, reason = "$monsterName tarafından avlandın.")
      }
    } else {
      adrenalineTimer = 2.2f
      audio.playAdrenalineRinging()
      showBanner("$monsterName saldırdı! Sağlık kritik!", 2.4f)
    }
    publishHudNow()
  }

  // --- Interactions & Tools ---

  private fun evaluateInteractions(nowMs: Long) {
    if (!alive || cinematics.uiState().active) {
      activePrompt = null
      return
    }
    if (hidingLocker != null) {
      activePrompt = NativeInteractPrompt(
        kind = "LOCKER_EXIT",
        targetId = hidingLocker!!.id,
        title = "Dolaptan Çık",
        subtitle = "Güvenli çıkış için dokun",
        actionLabel = "ÇIK",
      )
      return
    }

    var bestDist = 2.45f
    var found: NativeInteractPrompt? = null

    // 1. Fallen Guard Onur
    if (!guardInspected) {
      val d = hypot(worldState.fallenGuardPos.x - playerX, worldState.fallenGuardPos.z - playerZ)
      if (d < bestDist) {
        bestDist = d
        found = NativeInteractPrompt("GUARD", "guard_onur", "Muhafız Onur", "+1 Şok Cihazı & +1 Pil & Kamera Kaydı", "İNCELE")
      }
    }

    // 2. NPCs
    for (npc in npcSystem.npcs) {
      if (npc.state == "FALLEN" || npc.state == "FOLLOW" || npc.state == "COMBAT") continue
      val d = hypot(npc.x - playerX, npc.z - playerZ)
      if (d < bestDist) {
        bestDist = d
        found = NativeInteractPrompt("NPC", npc.id, npc.name, npc.role, "KONUŞ")
      }
    }

    // 3. Fuses
    for (f in worldState.fuseItems) {
      if (f.collected) continue
      val d = hypot(f.x - playerX, f.z - playerZ)
      if (d < bestDist) {
        bestDist = d
        found = NativeInteractPrompt("FUSE", f.id, "Yüksek Voltaj Sigortası", "Jeneratör paneline gerekli", "AL")
      }
    }

    // 4. Keycards
    for (k in worldState.keycards) {
      if (k.collected) continue
      val d = hypot(k.x - playerX, k.z - playerZ)
      if (d < bestDist) {
        bestDist = d
        found = NativeInteractPrompt("KEYCARD", k.id, k.label, "Seviye ${k.level} Erişim Kartı", "AL")
      }
    }

    // 5. Lore Blackboxes
    for (l in worldState.loreItems) {
      if (l.collected) continue
      val d = hypot(l.x - playerX, l.z - playerZ)
      if (d < bestDist) {
        bestDist = d
        found = NativeInteractPrompt("LORE", l.id, "Kara Kutu Kaydı", l.speaker, "DİNLE")
      }
    }

    // 6. Clue Notes
    for (c in worldState.clueItems) {
      if (c.discovered) continue
      val d = hypot(c.x - playerX, c.z - playerZ)
      if (d < bestDist) {
        bestDist = d
        found = NativeInteractPrompt("CLUE", c.id, "Şifre Notu (#${c.slotIndex + 1}. Hane)", "Çıkış kodu parçası", "OKU")
      }
    }

    // 7. Supplies
    for (s in worldState.supplyItems) {
      if (s.collected) continue
      val d = hypot(s.x - playerX, s.z - playerZ)
      if (d < bestDist) {
        bestDist = d
        val label = when (s.type) {
          SupplyType.BATTERY -> "Yüksek Kapasiteli Pil"
          SupplyType.MEDKIT -> "İlk Yardım Çantası"
          SupplyType.FLARE -> "Sinyal Fişeği"
          SupplyType.TASER -> "Şok Kartuşu"
          SupplyType.PILL -> "Sakinleştirici Hap"
        }
        found = NativeInteractPrompt("SUPPLY", s.id, label, "Çantaya ekle", "AL")
      }
    }

    // 8. Fuse Panel (Jeneratör)
    if (fusesCarried > 0 && fusesInstalled < 3) {
      val d = hypot(worldState.panelPos.x - playerX, worldState.panelPos.z - playerZ)
      if (d < 2.65f && d < bestDist) {
        bestDist = d
        found = NativeInteractPrompt("PANEL", "panel", "Ana Sigorta Panosu", "$fusesInstalled/3 takılı • Taşınan: $fusesCarried", "SİGORTA TAK")
      }
    }

    // 9. Server Terminal
    if (!worldState.serverActive) {
      val d = hypot(worldState.serverTerminalPos.x - playerX, worldState.serverTerminalPos.z - playerZ)
      if (d < 2.65f && d < bestDist) {
        bestDist = d
        val sub = if (fusesInstalled < 3) "Önce 3 sigorta takılmalı ($fusesInstalled/3)" else "Gücü tahliye kapısına aktar"
        found = NativeInteractPrompt("SERVER", "server", "Ana Sunucu Terminali", sub, "BAŞLAT")
      }
    }

    // 10. Exit Keypad (Tahliye Hava Kilidi)
    if (!worldState.airlockOpen) {
      val d = hypot(worldState.airlockPos.x - playerX, worldState.airlockPos.z - playerZ)
      if (d < 2.95f && d < bestDist) {
        bestDist = d
        val sub = if (!worldState.serverActive) "Güç yok — Sunucuyu başlat!" else "4 haneli tahliye kodunu gir"
        found = NativeInteractPrompt("KEYPAD", "keypad", "Tahliye Çıkış Terminali", sub, "ŞİFRE GİR")
      }
    }

    // 11. Security Doors
    for (door in worldState.doors) {
      val d = hypot(door.x - playerX, door.z - playerZ)
      if (d < 2.55f && d < bestDist) {
        bestDist = d
        val sub = if (!door.unlocked) "Seviye ${door.reqKeycard} Kart Gerekli" else if (door.isOpen) "Açık" else "Kapalı"
        val act = if (!door.unlocked) "KİLİDİ AÇ" else if (door.isOpen) "KAPAT" else "AÇ"
        found = NativeInteractPrompt("DOOR", door.id, door.title, sub, act)
      }
    }

    // 12. Metal Lockers
    for (lk in worldState.lockers) {
      val d = hypot(lk.x - playerX, lk.z - playerZ)
      if (d < 2.0f && d < bestDist) {
        bestDist = d
        if (nowMs - nearLockerSoundAt > 5000L) {
          nearLockerSoundAt = nowMs
          audio.playDoorReachClick()
        }
        found = NativeInteractPrompt("LOCKER", lk.id, "Metal Dolap", "Gizlenmek için içine gir", "SAKLAN")
      }
    }

    activePrompt = found ?: chaosSystem.evaluatePrompt(playerX, playerZ)
  }

  private fun performInteract() {
    val prompt = activePrompt ?: return
    if (!alive || cinematics.uiState().active) return

    when (prompt.kind) {
      "ELEVATOR_LAUNCH" -> {
        val bay = hubState?.bays?.get(prompt.targetId) ?: return
        if (bay.controllerUid == network.myId && bay.phase == "COUNTDOWN" && !launchPending) {
          val occupants = buildBayOccupants(bay.def.id)
          triggerElevatorDeparture(bay, occupants)
          audio.playClick(1.25f)
        }
      }
      "LOCKER_EXIT" -> {
        val lk = hidingLocker ?: return
        lk.swingTimer = 0.55f
        hidingLocker = null
        playerX = lk.exitX
        playerZ = lk.exitZ
        audio.playLockerDoor(entering = false)
        haptics.trigger("door_swing", 0.85f)
      }
      "LOCKER" -> {
        val lk = worldState.lockers.firstOrNull { it.id == prompt.targetId } ?: return
        lk.swingTimer = 0.55f
        hidingLocker = lk
        sprintWanted = false
        flashlightOn = false
        incMetric("lockerHides", 1L)
        audio.playLockerDoor(entering = true)
        haptics.trigger("door_swing", 0.85f)
        showBanner("Dolaba saklandın — feneri kapalı tut!", 2.5f)
      }
      "FUSE" -> {
        val f = worldState.fuseItems.firstOrNull { it.id == prompt.targetId && !it.collected } ?: return
        viewModel.triggerReach("GRAB") {
          f.collected = true
          fusesCarried++
          incMetric("fusesPicked", 1L)
          audio.playPickup(true)
          haptics.trigger("pickup", 1.0f)
          showBanner("Sigorta alındı ($fusesCarried taşınıyor).", 2.4f)
          sendActionToNet("COLLECT_FUSE", f.id)
        }
      }
      "KEYCARD" -> {
        val k = worldState.keycards.firstOrNull { it.id == prompt.targetId && !it.collected } ?: return
        viewModel.triggerReach("KEYCARD", k.level) {
          k.collected = true
          keycardLevel = max(keycardLevel, k.level)
          incMetric("keycardsPicked", 1L)
          audio.playKeycardScan(true)
          haptics.trigger("pickup", 1.15f)
          cinematics.startInteractionFocus(
            cinematicType = CinematicType.KEYCARD_INSPECT,
            targetX = k.x,
            targetY = k.y,
            targetZ = k.z,
            playerX = playerX,
            playerZ = playerZ,
            title = k.label,
            text = "Seviye ${k.level} güvenlik yetkisi tanımlandı!",
            durSec = 1.6f,
          ) {}
          sendActionToNet("COLLECT_KEYCARD", k.id)
        }
      }
      "LORE" -> {
        val l = worldState.loreItems.firstOrNull { item -> item.id == prompt.targetId && !item.collected } ?: return
        l.collected = true
        incMetric("blackboxesCollected", 1L)
        collectedLore.add(NativeLoreEntry(l.id, l.speaker, l.lines.firstOrNull() ?: ""))
        audio.playRadioLog()
        haptics.trigger("pickup", 0.9f)
        cinematics.startLogDialogue(
          cinematicType = CinematicType.CLUE_INSPECT,
          targetX = l.x,
          targetY = 0.95f,
          targetZ = l.z,
          playerX = playerX,
          playerZ = playerZ,
          speakerName = l.speaker,
          roleName = "KARA KUTU KAYDI",
          lines = l.lines,
          onLineSpoken = { _, line -> npcSpeaker.speak("command", line) },
          onDone = {},
        )
        sendActionToNet("COLLECT_LORE", l.id)
      }
      "CLUE" -> {
        val c = worldState.clueItems.firstOrNull { item -> item.id == prompt.targetId && !item.discovered } ?: return
        c.discovered = true
        discoveredDigits[c.slotIndex] = c.digit
        incMetric("uvNotesRead", 1L)
        audio.playPickup(true)
        haptics.trigger("pickup", 0.9f)
        cinematics.startInteractionFocus(
          cinematicType = CinematicType.CLUE_INSPECT,
          targetX = c.x,
          targetY = 1.35f,
          targetZ = c.z,
          playerX = playerX,
          playerZ = playerZ,
          title = "ŞİFRE PARÇASI #${c.slotIndex + 1}",
          text = "Tahliye kodu ${c.slotIndex + 1}. rakamı: [ ${c.digit} ]",
          durSec = 1.9f,
        ) {}
        sendActionToNet("COLLECT_CLUE", c.id)
      }
      "SUPPLY" -> {
        val s = worldState.supplyItems.firstOrNull { item -> item.id == prompt.targetId && !item.collected } ?: return
        viewModel.triggerReach("GRAB") {
          s.collected = true
          audio.playPickup(true)
          haptics.trigger("pickup", 0.95f)
          when (s.type) {
            SupplyType.BATTERY -> {
              if (inv.battery < 5) inv = inv.copy(battery = inv.battery + 1)
              else battery = min(100f, battery + 55f)
              showBanner("+1 Pil alındı.", 2.0f)
            }
            SupplyType.MEDKIT -> {
              if (inv.medkit < 5) inv = inv.copy(medkit = inv.medkit + 1)
              else health = min(100f, health + 45f)
              showBanner("+1 İlk Yardım Çantası alındı.", 2.0f)
            }
            SupplyType.FLARE -> {
              inv = inv.copy(flare = (inv.flare + 1).coerceAtMost(5))
              showBanner("+1 Sinyal Fişeği alındı.", 2.0f)
            }
            SupplyType.TASER -> {
              inv = inv.copy(taser = (inv.taser + 1).coerceAtMost(5))
              showBanner("+1 Şok Kartuşu alındı.", 2.0f)
            }
            SupplyType.PILL -> {
              if (inv.pill < 5) inv = inv.copy(pill = inv.pill + 1)
              else sanity = min(100f, sanity + 35f)
              showBanner("+1 Sakinleştirici Hap alındı.", 2.0f)
            }
          }
          sendActionToNet("COLLECT_SUPPLY", s.id)
        }
      }
      "GUARD" -> {
        if (guardInspected) return
        guardInspected = true
        inv = inv.copy(
          taser = (inv.taser + 1).coerceAtMost(5),
          battery = (inv.battery + 1).coerceAtMost(5),
        )
        audio.playRadioLog()
        haptics.trigger("pickup", 1.1f)
        cinematics.startLogDialogue(
          cinematicType = CinematicType.GUARD_INSPECT,
          targetX = worldState.fallenGuardPos.x,
          targetY = 0.45f,
          targetZ = worldState.fallenGuardPos.z,
          playerX = playerX,
          playerZ = playerZ,
          speakerName = "MUHAFIZ ONUR // VÜCUT KAMERASI",
          roleName = "SON KAYIT",
          lines = listOf(
            "Silah odası kapısını kilitledim... Nöbetçi duvarı delecek gibi vuruyor!",
            "Çantamdaki şok kartuşuyla yedek pili bıraktım. Kim bulursa... Sunucu odasını uyandırın.",
          ),
          onLineSpoken = { _, line -> npcSpeaker.speak("onur", line) },
          onDone = {},
        )
      }
      "NPC" -> {
        val npc = npcSystem.findById(prompt.targetId) ?: return
        if (npc.id !in talkedNpcIds) {
          talkedNpcIds.add(npc.id)
          npc.talked = true
          incMetric("npcsTalked", 1L)
          grantNpcReward(npc)
        }
        cinematics.startNpcDialogue(
          npc = npc,
          onLineSpoken = { n, line ->
            audio.playNpcVoice(n.id, 0, hasNativeTts = true)
            npcSpeaker.speak(n.id, line)
          },
          onDone = {},
        )
      }
      "PANEL" -> {
        if (fusesCarried <= 0 || fusesInstalled >= 3) return
        fusesCarried--
        fusesInstalled++
        worldState.fusesInstalled = fusesInstalled
        incMetric("fusesInstalled", 1L)
        audio.playFuseSnap()
        haptics.trigger("cutscene_rumble", 1.1f)
        particles.emitSparks(worldState.panelPos.x, 1.5f, worldState.panelPos.z, 0x39ff88, 16, 1.1f)
        cinematics.startInteractionFocus(
          cinematicType = CinematicType.FUSE_INSTALL,
          targetX = worldState.panelPos.x,
          targetY = 1.55f,
          targetZ = worldState.panelPos.z,
          playerX = playerX,
          playerZ = playerZ,
          title = "SİGORTA TAKILDI ($fusesInstalled/3)",
          text = if (fusesInstalled >= 3) "Tüm jeneratör sigortaları aktif! Şimdi Sunucu Salonu terminalini başlat."
          else "Türbin devri yükseliyor... Kalan sigorta: ${3 - fusesInstalled}",
          durSec = 2.0f,
        ) {}
        sendActionToNet("INSTALL_FUSE", fusesInstalled.toString())
      }
      "SERVER" -> {
        if (fusesInstalled < 3) {
          audio.playKeycardScan(false)
          haptics.trigger("door_locked", 1.0f)
          showBanner("Güç yetersiz! Önce 3 sigortayı jeneratöre tak ($fusesInstalled/3).", 3.0f)
          return
        }
        if (worldState.serverActive) return
        worldState.serverActive = true
        incMetric("serverBoots", 1L)
        audio.playPowerUp()
        audio.startEmergencySiren()
        haptics.trigger("cutscene_rumble", 1.25f)
        cinematics.startInteractionFocus(
          cinematicType = CinematicType.SERVER_BOOT,
          targetX = worldState.serverTerminalPos.x,
          targetY = 1.55f,
          targetZ = worldState.serverTerminalPos.z,
          playerX = playerX,
          playerZ = playerZ,
          title = "SUNUCU VE TAHLİYE GÜCÜ AKTİF",
          text = "DİKKAT: Alarm devrede! Tüm yaratıklar gürültüye yöneliyor — hemen Güney Çıkışına koş!",
          durSec = 2.4f,
        ) {}
        sendActionToNet("BOOT_SERVER", "1")
      }
      "KEYPAD" -> {
        if (!worldState.serverActive) {
          audio.playKeycardScan(false)
          haptics.trigger("door_locked", 1.0f)
          showBanner("Tahliye kapısı elektriksiz! Önce Sunucu Terminalini başlat.", 3.0f)
          return
        }
        keypadOpen = true
        audio.playClick(1.1f)
      }
      "DOOR" -> {
        val door = worldState.doors.firstOrNull { it.id == prompt.targetId } ?: return
        if (!door.unlocked) {
          if (keycardLevel >= door.reqKeycard) {
            viewModel.triggerReach("KEYCARD", door.reqKeycard)
            unlockDoorAndGroup(door)
            incMetric("doorsUnlocked", 1L)
            incMetric("doorsOpened", 1L)
            audio.playKeycardScan(true)
            audio.playDoorSound(opening = true, denied = false, worldX = door.x, worldZ = door.z)
            haptics.trigger("door_swing", 1.0f)
            emitDoorEffect(door, unlockedBurst = true, isOpening = true)
            showBanner("${door.title} kilidi açıldı!", 2.4f)
            sendActionToNet("DOOR_TOGGLE", door.id)
          } else {
            val rx = door.x + cos(door.rotY) * 1.58f
            val rz = door.z - sin(door.rotY) * 1.58f
            particles.emitSparks(rx, 1.48f, rz, 0xff3b30, 8, 0.7f)
            audio.playDoorSound(opening = false, denied = true, worldX = door.x, worldZ = door.z)
            haptics.trigger("door_locked", 1.1f)
            showBanner("Erişim Reddedildi! Seviye ${door.reqKeycard} Kart gerekiyor.", 2.6f)
          }
        } else {
          door.isOpen = !door.isOpen
          viewModel.triggerReach("DOOR")
          if (door.isOpen) incMetric("doorsOpened", 1L)
          audio.playDoorSound(opening = door.isOpen, denied = false, worldX = door.x, worldZ = door.z)
          haptics.trigger("door_swing", 0.85f)
          emitDoorEffect(door, unlockedBurst = false, isOpening = door.isOpen)
          sendActionToNet("DOOR_TOGGLE", door.id)
        }
      }
      else -> {
        if (chaosSystem.handleInteract(prompt.kind, prompt.targetId, chaosSink)) {
          haptics.trigger("pickup", 0.9f)
        }
      }
    }
    publishHudNow()
  }

  private fun emitDoorEffect(door: DoorEntity, unlockedBurst: Boolean, isOpening: Boolean) {
    val c = cos(door.rotY)
    val s = sin(door.rotY)
    val readerX = door.x + c * 1.52f
    val readerZ = door.z - s * 1.52f
    val seamColor = when {
      unlockedBurst && door.reqKeycard >= 2 -> 0x39ff88
      unlockedBurst -> 0x40e8ff
      isOpening -> 0x39ff88
      else -> 0xb8d4e0
    }
    if (unlockedBurst) {
      particles.emitSparks(readerX, 1.48f, readerZ, seamColor, 16, 1.15f)
      particles.emitShockwaveRing(door.x, 0.25f, door.z, seamColor, 9.5f)
    } else if (isOpening) {
      particles.emitSparks(readerX, 1.48f, readerZ, seamColor, 10, 0.88f)
      particles.emitShockwaveRing(door.x, 0.24f, door.z, seamColor, 8.0f)
    }
    if (isOpening) {
      // Sparks along the center parting seam (mid and top hydraulic track)
      particles.emitSparks(door.x, 1.45f, door.z, 0xffb84d, 12, 0.95f)
      particles.emitSparks(door.x, 2.55f, door.z, seamColor, 10, 0.80f)
    }
    // Hydraulic steam hiss spraying outward along the left & right slide tracks (zero-GC)
    for (i in 0 until 4) {
      val lat = -1.05f + i * 0.70f
      val px = door.x + c * lat
      val pz = door.z - s * lat
      particles.emitSmoke(px, 0.45f, pz, 0xc4dce6, size = 0.65f, vy = 0.85f)
      particles.emitSmoke(px, 1.85f, pz, 0xc4dce6, size = 0.55f, vy = 0.45f)
    }
  }

  private fun unlockDoorAndGroup(door: DoorEntity) {
    door.unlocked = true
    door.isOpen = true
    val grp = door.lockGroup ?: return
    for (other in worldState.doors) {
      if (other.lockGroup == grp) {
        other.unlocked = true
        other.isOpen = true
      }
    }
  }

  private fun grantNpcReward(npc: StationNpc) {
    val rw = npc.spec.reward
    when (rw.type) {
      "BATTERY" -> {
        inv = inv.copy(battery = (inv.battery + rw.amount).coerceAtMost(5))
        showBanner("${npc.name}: +${rw.amount} Pil verdi!", 3.0f)
      }
      "MEDKIT" -> {
        inv = inv.copy(medkit = (inv.medkit + rw.amount).coerceAtMost(5))
        showBanner("${npc.name}: +${rw.amount} İlk Yardım verdi!", 3.0f)
      }
      "TASER" -> {
        inv = inv.copy(taser = (inv.taser + rw.amount).coerceAtMost(5))
        showBanner("${npc.name}: +${rw.amount} Şok Kartuşu verdi!", 3.0f)
      }
      "FLARE" -> {
        inv = inv.copy(flare = (inv.flare + rw.amount).coerceAtMost(5))
        showBanner("${npc.name}: +${rw.amount} Sinyal Fişeği verdi!", 3.0f)
      }
      "PILL" -> {
        inv = inv.copy(pill = (inv.pill + rw.amount).coerceAtMost(5))
        showBanner("${npc.name}: +${rw.amount} Sakinleştirici verdi!", 3.0f)
      }
      "EXIT_HINT" -> {
        discoveredDigits[0] = worldState.exitCode[0]
        discoveredDigits[1] = worldState.exitCode[1]
        showBanner("${npc.name}: Tahliye kodunun ilk 2 hanesini paylaştı (${worldState.exitCode.take(2)}--)!", 3.6f)
      }
    }
    audio.playPickup(true)
  }

  private fun performThrowFlare() {
    if (!alive || hidingLocker != null || cinematics.uiState().active || flareCooldown > 0f) return
    if (inv.flare <= 0) {
      showBanner("Sinyal fişeğin kalmadı!", 2.0f)
      return
    }
    inv = inv.copy(flare = inv.flare - 1)
    flareCooldown = 0.85f
    incMetric("flaresFired", 1L)
    audio.playFlareIgnite()
    haptics.trigger("pickup", 0.9f)

    val dir = glRenderer.camera.forward.copy()
    val origin = Vec3(playerX + dir.x * 0.45f, camYCurrent - 0.14f, playerZ + dir.z * 0.45f)
    particles.throwFlare(
      origin = origin,
      dir = dir,
      collisionFn = { x, z, r -> StationMap.checkCollision(x, z, r, worldState.airlockOpen, worldState.doors) },
      onBounce = { kind, strength, bx, bz ->
        val surf = StationMap.getFloorSurfaceAt(bx, bz, worldState.puddleZones).name
        audio.playObjectBounce(kind, strength, surf, bx, bz)
        haptics.trigger("flare_bounce", strength)
      },
    )
    if (monsters.all.any { hypot(it.x - playerX, it.z - playerZ) < 12f }) {
      incMetric("flaresRepelled", 1L)
    }
    if (role != RoomRole.SOLO) {
      network.sendFlareEvent(origin.x, origin.y, origin.z, dir.x, dir.y, dir.z)
    }
    publishHudNow()
  }

  private fun performFireTaser() {
    if (!alive || hidingLocker != null || cinematics.uiState().active || taserCooldown > 0f) return
    if (inv.taser <= 0) {
      showBanner("Şok kartuşun kalmadı!", 2.0f)
      return
    }
    inv = inv.copy(taser = inv.taser - 1)
    taserCooldown = 0.9f
    incMetric("tasersFired", 1L)
    audio.playTaserZap()
    haptics.trigger("taser_shock", 1.2f)

    val fwd = glRenderer.camera.forward
    val startV = Vec3(playerX + fwd.x * 0.35f, camYCurrent - 0.12f, playerZ + fwd.z * 0.35f)
    var hitTarget: BaseMonster? = null
    var bestD = 10.5f
    for (m in monsters.all) {
      val dx = m.x - playerX
      val targetY = if (m.y > 1.8f) m.y - 0.32f else m.y + 1.20f
      val dy = targetY - camYCurrent
      val dz = m.z - playerZ
      val d = kotlin.math.sqrt(dx * dx + dy * dy + dz * dz)
      if (d < bestD && StationMap.hasLineOfSight(playerX, playerZ, m.x, m.z, worldState.doors)) {
        val dot = (dx * fwd.x + dy * fwd.y + dz * fwd.z) / d.coerceAtLeast(0.01f)
        if (dot > 0.55f || d < 2.4f) {
          bestD = d
          hitTarget = m
        }
      }
    }

    if (hitTarget != null) {
      hitTarget.applyTaserStun(6.0f)
      incMetric("monstersStunned", 1L)
      val hitY = if (hitTarget.y > 1.8f) hitTarget.y - 0.32f else hitTarget.y + 1.35f
      particles.triggerTaserArc(startV, Vec3(hitTarget.x, hitY, hitTarget.z))
      particles.emitShockwaveRing(hitTarget.x, if (hitTarget.y > 1.8f) hitTarget.y - 0.25f else 0.35f, hitTarget.z, 0x00e5ff, 11f)
      showBanner("${hitTarget.name} yüksek voltajla şoklandı!", 2.4f)
      sendActionToNet("TASER_HIT", hitTarget.name)
    } else {
      val endV = Vec3(startV.x + fwd.x * 4.5f, startV.y + fwd.y * 4.5f, startV.z + fwd.z * 4.5f)
      particles.triggerTaserArc(startV, endV)
      showBanner("Şok atışı boşa gitti!", 1.8f)
    }
    publishHudNow()
  }

  private fun performUseInventoryItem(itemKey: String) {
    if (!alive || cinematics.uiState().active) return
    val dir = glRenderer.camera.forward
    val dropOrigin = Vec3(playerX + dir.x * 0.3f, camYCurrent - 0.25f, playerZ + dir.z * 0.3f)

    when (itemKey) {
      "battery" -> {
        if (inv.battery <= 0) return
        inv = inv.copy(battery = inv.battery - 1)
        battery = min(100f, battery + 65f)
        if (!flashlightOn) flashlightOn = true
        incMetric("batteriesUsed", 1L)
        audio.playPickup(true)
        particles.dropDebrisProp("BATTERY", dropOrigin, dir, { x, z, r ->
          StationMap.checkCollision(x, z, r, worldState.airlockOpen, worldState.doors)
        }) { k, amp, bx, bz ->
          audio.playObjectBounce(k, amp, StationMap.getFloorSurfaceAt(bx, bz, worldState.puddleZones).name, bx, bz)
        }
        showBanner("Pil değiştirildi (%${battery.toInt()}).", 2.0f)
      }
      "medkit" -> {
        if (inv.medkit <= 0 || health >= 99.5f) return
        inv = inv.copy(medkit = inv.medkit - 1)
        health = min(100f, health + 55f)
        incMetric("medkitsUsed", 1L)
        audio.playPickup(true)
        showBanner("İlk yardım uygulandı (Sağlık: %${health.toInt()}).", 2.0f)
      }
      "pill" -> {
        if (inv.pill <= 0 || sanity >= 99.5f) return
        inv = inv.copy(pill = inv.pill - 1)
        val old = sanity
        sanity = min(100f, sanity + 45f)
        incMetric("pillsUsed", 1L)
        incMetric("sanityRecovered", max(0f, sanity - old).toLong())
        audio.playPickup(true)
        particles.dropDebrisProp("PILL", dropOrigin, dir, { x, z, r ->
          StationMap.checkCollision(x, z, r, worldState.airlockOpen, worldState.doors)
        }) { k, amp, bx, bz ->
          audio.playObjectBounce(k, amp, StationMap.getFloorSurfaceAt(bx, bz, worldState.puddleZones).name, bx, bz)
        }
        showBanner("Akıl sağlığı dengelendi (%${sanity.toInt()}).", 2.0f)
      }
      "flare" -> performThrowFlare()
      "taser" -> performFireTaser()
    }
    publishHudNow()
  }

  private fun performSubmitKeypadCode(code: String) {
    if (!worldState.serverActive) {
      keypadOpen = false
      showBanner("Tahliye terminali güç bekliyor!", 2.5f)
      return
    }
    if (code.trim() == worldState.exitCode) {
      keypadOpen = false
      worldState.airlockOpen = true
      val ap = worldState.airlockPos
      particles.emitShockwaveRing(ap.x, 0.35f, ap.z, 0x39ff88, 12.5f)
      for (dx in floatArrayOf(-2.0f, 0f, 2.0f)) {
        particles.emitSparks(ap.x + dx, 1.9f, ap.z, 0x39ff88, 14, 1.25f)
        particles.emitSmoke(ap.x + dx, 0.6f, ap.z, 0xcce8f0, size = 0.85f, vy = 1.05f)
        particles.emitSmoke(ap.x + dx, 2.2f, ap.z, 0xcce8f0, size = 0.75f, vy = 0.65f)
      }
      audio.playKeycardScan(true)
      audio.playPowerUp()
      haptics.trigger("cutscene_rumble", 1.2f)
      cinematics.startInteractionFocus(
        cinematicType = CinematicType.AIRLOCK_OPEN,
        targetX = ap.x,
        targetY = 2.0f,
        targetZ = ap.z,
        playerX = playerX,
        playerZ = playerZ,
        title = "TAHLİYE KAPISI AÇILDI!",
        text = "Kilitler çözüldü — hemen Güney Hangarına koş ve kaç!",
        durSec = 2.2f,
      ) {}
      sendActionToNet("OPEN_AIRLOCK", code.trim())
    } else {
      audio.playKeycardScan(false)
      haptics.trigger("door_locked", 1.0f)
      showBanner("HATALI KOD! UV ışıkla duvarları ve notları kontrol et.", 2.5f)
    }
    publishHudNow()
  }

  private fun triggerEscapeVictory() {
    if (gameEnded) return
    gameEnded = true
    audio.stopEmergencySiren()
    audio.playEscapeHelicopter()
    haptics.trigger("cutscene_rumble", 1.2f)
    val ap = worldState.airlockPos
    particles.emitShockwaveRing(ap.x, 0.3f, ap.z + 2.5f, 0x39ff88, 14f)
    particles.emitSparks(ap.x, 2.5f, ap.z + 2.0f, 0x39ff88, 22, 1.3f)
    cinematics.startInteractionFocus(
      cinematicType = CinematicType.ESCAPE_VICTORY,
      targetX = ap.x,
      targetY = 3.2f,
      targetZ = ap.z + 6.5f,
      playerX = playerX,
      playerZ = playerZ,
      title = "TAHLİYE BAŞARILI",
      text = "Helikopter tahliyesi onaylandı — Karantina İstasyonundan sağ çıktın!",
      durSec = 5.6f,
    ) {
      finishGame(escaped = true, reason = "Tahliye kapısından başarıyla kaçtın!")
    }
  }

  private fun finishGame(escaped: Boolean, reason: String) {
    if (role == RoomRole.HOST) {
      network.sendMatchOver(escaped, reason)
    }
    val survivors = if (remotes.isEmpty()) (if (alive) 1 else 0) else {
      remotes.values.count { it.alive } + if (alive) 1 else 0
    }
    val totalPlayers = (1 + remotes.size).coerceAtLeast(1)

    if (escaped) {
      incMetric("escapes", 1L)
      if (config.mode != GameMode.OFFLINE && remotes.isNotEmpty()) pendingFlags.add("coopEscape")
      if (config.difficulty == GameDifficulty.HARD) pendingFlags.add("hardEscape")
      if (config.difficulty == GameDifficulty.NIGHTMARE) pendingFlags.add("nightmareEscape")
      if (health >= 99.5f) pendingFlags.add("noDamageEscape")
      if (battery >= 20f && (pendingDeltas["batteriesUsed"] ?: 0L) == 0L) pendingFlags.add("noBatteryEscape")
      if (!companionSacrificedThisRun && talkedNpcIds.isNotEmpty()) pendingFlags.add("allSaved")
    }
    flushAchievements(force = true, fastestSecIfEscaped = if (escaped) elapsedSec.roundToInt().coerceAtLeast(1) else 0)

    callbacks?.onGameEnded(
      GameResultData(
        escaped = escaped,
        reason = reason,
        elapsedSeconds = elapsedSec.roundToInt().coerceAtLeast(1),
        fusesInstalled = fusesInstalled,
        survivorsCount = survivors,
        totalPlayers = totalPlayers,
        mode = config.mode,
      )
    )
  }

  // --- Multiplayer Sync ---

  private fun reconcileRemotes(players: List<PlayerSummary>) {
    val activeIds = players.map { it.id }.toHashSet()
    remotes.keys.removeAll { it !in activeIds || it == network.myId }
    remoteHubElevators.keys.removeAll { it !in activeIds || it == network.myId }
    for (p in players) {
      if (p.id == network.myId) continue
      val existing = remotes[p.id]
      if (existing != null) {
        existing.name = p.name
        existing.alive = p.alive
      } else {
        val spX = if (hubState != null) 0f else StationMap.gridToWorld(4f, 3f).x
        val spZ = if (hubState != null) 6.5f else StationMap.gridToWorld(4f, 3f).z
        remotes[p.id] = RemoteAvatarState(
          id = p.id,
          name = p.name,
          x = spX,
          z = spZ,
          targetX = spX,
          targetZ = spZ,
        )
      }
    }
  }

  private fun updateMultiplayerSync(nowMs: Long, dt: Float) {
    for (r in remotes.values) {
      r.x += (r.targetX - r.x) * min(1f, dt * 10f)
      r.z += (r.targetZ - r.z) * min(1f, dt * 10f)
      r.yaw = GlMath.lerpAngle(r.yaw, r.targetYaw, min(1f, dt * 10f))
    }

    if (role == RoomRole.SOLO || phase != GamePhase.PLAYING || nowMs < nextNetSyncMs) return
    nextNetSyncMs = nowMs + 65L

    if (role == RoomRole.CLIENT) {
      network.sendClientState(
        x = playerX,
        z = playerZ,
        yaw = playerYaw,
        crouching = crouching,
        flashlightOn = flashlightOn && hidingLocker == null && battery > 0.1f,
        uvMode = uvMode,
        alive = alive,
        hiding = hidingLocker != null,
        sprinting = sprintWanted && !crouching && !exhausted,
        sanity = sanity,
        micLevel = if (config.micEnabled && config.hasMicPermission) network.micLevel else 0f,
      )
    } else if (role == RoomRole.HOST) {
      val monJson = JSONArray()
      for (m in monsters.all) {
        monJson.put(JSONObject().apply {
          put("name", m.name)
          put("x", m.x.toDouble())
          put("z", m.z.toDouble())
          put("yaw", m.yaw.toDouble())
          put("state", m.state)
        })
      }
      val playersJson = JSONArray()
      playersJson.put(JSONObject().apply {
        put("id", network.myId)
        put("x", playerX.toDouble())
        put("z", playerZ.toDouble())
        put("yaw", playerYaw.toDouble())
        put("crouching", crouching)
        put("flashlightOn", flashlightOn)
        put("uvMode", uvMode)
        put("alive", alive)
        put("hiding", hidingLocker != null)
        put("sprinting", sprintWanted)
        put("sanity", sanity.toInt())
        put("micLevel", network.micLevel.toDouble())
      })
      for (r in remotes.values) {
        playersJson.put(JSONObject().apply {
          put("id", r.id)
          put("x", r.x.toDouble())
          put("z", r.z.toDouble())
          put("yaw", r.yaw.toDouble())
          put("crouching", r.crouching)
          put("flashlightOn", r.flashlightOn)
          put("uvMode", r.uvMode)
          put("alive", r.alive)
          put("hiding", r.hiding)
          put("sprinting", r.sprinting)
          put("sanity", r.sanity.toInt())
          put("micLevel", r.micLevel.toDouble())
        })
      }
      val worldObj = JSONObject().apply {
        put("fusesInstalled", fusesInstalled)
        put("serverBooted", worldState.serverActive)
        put("airlockOpen", worldState.airlockOpen)
        put("openDoors", JSONArray(worldState.doors.filter { it.isOpen }.map { it.id }))
        put("unlockedDoors", JSONArray(worldState.doors.filter { it.unlocked }.map { it.id }))
        put("monsters", monJson)
        put("players", playersJson)
      }
      network.sendHostSnapshot(worldObj)
    }
  }

  private fun sendActionToNet(kind: String, value: String) {
    if (role == RoomRole.SOLO) return
    network.sendAction(JSONObject().apply {
      put("kind", kind)
      put("value", value)
    })
  }

  private fun handleNetworkPacketOnGlThread(peerId: String, packet: JSONObject) {
    when (packet.optString("type")) {
      "START_MATCH" -> {
        val seed = packet.optInt("seed", config.seed)
        if (seed != worldState.seed) {
          config = config.copy(seed = seed)
          resetWorldState(config)
        }
        phase = GamePhase.PLAYING
        startNewRunOpeningCinematics()
        callbacks?.onNetworkStatus(role, roomCode, true, "Operasyon başladı.", phase, rosterPlayers)
        publishHudNow()
      }
      "CLIENT_STATE" -> {
        val rem = remotes[peerId] ?: return
        rem.targetX = packet.optDouble("x", rem.x.toDouble()).toFloat()
        rem.targetZ = packet.optDouble("z", rem.z.toDouble()).toFloat()
        rem.targetYaw = packet.optDouble("yaw", rem.yaw.toDouble()).toFloat()
        rem.crouching = packet.optBoolean("crouching", false)
        rem.flashlightOn = packet.optBoolean("flashlightOn", true)
        rem.uvMode = packet.optBoolean("uvMode", false)
        rem.alive = packet.optBoolean("alive", true)
        rem.hiding = packet.optBoolean("hiding", false)
        rem.sprinting = packet.optBoolean("sprinting", false)
        rem.sanity = packet.optDouble("sanity", 100.0).toFloat()
        rem.micLevel = packet.optDouble("micLevel", 0.0).toFloat()
      }
      "HOST_SNAPSHOT" -> {
        val snap = packet.optJSONObject("snapshot") ?: return
        fusesInstalled = snap.optInt("fusesInstalled", fusesInstalled)
        worldState.fusesInstalled = fusesInstalled
        val srv = snap.optBoolean("serverBooted", worldState.serverActive)
        if (srv && !worldState.serverActive) audio.startEmergencySiren()
        worldState.serverActive = srv
        worldState.airlockOpen = snap.optBoolean("airlockOpen", worldState.airlockOpen)

        val openSet = HashSet<String>()
        snap.optJSONArray("openDoors")?.let { arr ->
          for (i in 0 until arr.length()) openSet.add(arr.optString(i))
        }
        val unlockSet = HashSet<String>()
        snap.optJSONArray("unlockedDoors")?.let { arr ->
          for (i in 0 until arr.length()) unlockSet.add(arr.optString(i))
        }
        for (d in worldState.doors) {
          if (d.id in unlockSet) d.unlocked = true
          d.isOpen = d.id in openSet
        }
        snap.optJSONArray("monsters")?.let { mArr ->
          val curMs = SystemClock.elapsedRealtime()
          for (i in 0 until mArr.length()) {
            val mObj = mArr.optJSONObject(i) ?: continue
            val monName = mObj.optString("name")
            val lastUdp = lastUdpMonsterMs[monName] ?: 0L
            if (curMs - lastUdp < 900L) continue
            val m = monsters.findByName(monName) ?: continue
            m.targetX = mObj.optDouble("x", m.x.toDouble()).toFloat()
            m.targetZ = mObj.optDouble("z", m.z.toDouble()).toFloat()
            m.yaw = mObj.optDouble("yaw", m.yaw.toDouble()).toFloat()
            m.state = mObj.optString("state", m.state)
          }
        }
        snap.optJSONArray("players")?.let { pArr ->
          for (i in 0 until pArr.length()) {
            val po = pArr.optJSONObject(i) ?: continue
            val pid = po.optString("id")
            if (pid == network.myId) continue
            val rem = remotes[pid] ?: continue
            rem.targetX = po.optDouble("x", rem.x.toDouble()).toFloat()
            rem.targetZ = po.optDouble("z", rem.z.toDouble()).toFloat()
            rem.targetYaw = po.optDouble("yaw", rem.yaw.toDouble()).toFloat()
            rem.crouching = po.optBoolean("crouching", false)
            rem.flashlightOn = po.optBoolean("flashlightOn", true)
            rem.uvMode = po.optBoolean("uvMode", false)
            rem.alive = po.optBoolean("alive", true)
            rem.hiding = po.optBoolean("hiding", false)
            rem.sprinting = po.optBoolean("sprinting", false)
            rem.sanity = po.optDouble("sanity", 100.0).toFloat()
            rem.micLevel = po.optDouble("micLevel", 0.0).toFloat()
          }
        }
      }
      "MONSTER_STATE" -> {
        val monName = packet.optString("monsterName")
        val m = monsters.findByName(monName) ?: return
        lastUdpMonsterMs[monName] = SystemClock.elapsedRealtime()
        m.targetX = packet.optDouble("x", m.x.toDouble()).toFloat()
        m.targetZ = packet.optDouble("z", m.z.toDouble()).toFloat()
        m.yaw = packet.optDouble("yaw", m.yaw.toDouble()).toFloat()
        m.state = packet.optString("state", m.state)
      }
      "HUB_STATE" -> {
        val id = packet.optString("id").ifBlank { peerId }
        if (id == network.myId) return
        val rem = remotes.getOrPut(id) {
          RemoteAvatarState(
            id = id,
            name = packet.optString("name", "Operatör"),
            x = 0f,
            z = 6.5f,
            targetX = 0f,
            targetZ = 6.5f,
          )
        }
        if (packet.has("x") && packet.has("z")) {
          rem.targetX = packet.optDouble("x", rem.x.toDouble()).toFloat()
          rem.targetZ = packet.optDouble("z", rem.z.toDouble()).toFloat()
          rem.targetYaw = packet.optDouble("yaw", rem.yaw.toDouble()).toFloat()
        }
        remoteHubElevators[id] = packet.optString("elevatorId", "")
      }
      "ELEVATOR_UPDATE" -> {
        val hub = hubState ?: return
        val elevId = packet.optString("elevId")
        val bay = hub.bays[elevId] ?: return
        bay.controllerUid = packet.optString("controllerUid", "")
        bay.phase = packet.optString("phase", "IDLE")
        bay.countdownEndsAtMs = packet.optLong("countdownEndsAtMs", 0L)
        bay.targetRoomCode = packet.optString("targetRoomCode", "")
        bay.targetHostUid = packet.optString("targetHostUid", "")
        bay.targetSeed = packet.optInt("targetSeed", 0)
        bay.updatedAtMs = System.currentTimeMillis()
        val arr = packet.optJSONArray("riderUids")
        bay.riderUids = if (arr != null) {
          (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotBlank() }
        } else emptyList()
        publishHudNow()
      }
      "ACTION" -> {
        val act = packet.optJSONObject("action") ?: return
        val kind = act.optString("kind")
        val value = act.optString("value")
        when (kind) {
          "COLLECT_FUSE" -> worldState.fuseItems.firstOrNull { it.id == value }?.collected = true
          "COLLECT_KEYCARD" -> worldState.keycards.firstOrNull { it.id == value }?.collected = true
          "COLLECT_LORE" -> worldState.loreItems.firstOrNull { it.id == value }?.collected = true
          "COLLECT_CLUE" -> worldState.clueItems.firstOrNull { it.id == value }?.let {
            it.discovered = true
            discoveredDigits[it.slotIndex] = it.digit
          }
          "COLLECT_SUPPLY" -> worldState.supplyItems.firstOrNull { it.id == value }?.collected = true
          "INSTALL_FUSE" -> {
            fusesInstalled = max(fusesInstalled, value.toIntOrNull() ?: fusesInstalled)
            worldState.fusesInstalled = fusesInstalled
          }
          "BOOT_SERVER" -> {
            worldState.serverActive = true
            audio.startEmergencySiren()
          }
          "DOOR_TOGGLE" -> {
            worldState.doors.firstOrNull { it.id == value }?.let { d ->
              d.unlocked = true
              d.isOpen = !d.isOpen
              audio.playDoorSound(d.isOpen, false, d.x, d.z)
            }
          }
          "TASER_HIT" -> monsters.findByName(value)?.applyTaserStun(6.0f)
          "OPEN_AIRLOCK" -> worldState.airlockOpen = true
        }
      }
      "FLARE_EVENT" -> {
        val ox = packet.optDouble("ox", 0.0).toFloat()
        val oy = packet.optDouble("oy", 1.2).toFloat()
        val oz = packet.optDouble("oz", 0.0).toFloat()
        val dx = packet.optDouble("dx", 0.0).toFloat()
        val dy = packet.optDouble("dy", 0.0).toFloat()
        val dz = packet.optDouble("dz", 1.0).toFloat()
        particles.throwFlare(
          origin = Vec3(ox, oy, oz),
          dir = Vec3(dx, dy, dz),
          collisionFn = { x, z, r -> StationMap.checkCollision(x, z, r, worldState.airlockOpen, worldState.doors) },
        )
      }
      "PLAYER_HIT" -> {
        val targetId = packet.optString("targetId")
        val monName = packet.optString("monsterName", "YANKI-01")
        if (targetId == network.myId) {
          handleLocalPlayerHit(monName, EngineDifficultyProfile.from(config.difficulty).damage)
        }
      }
      "MIMIC_EVENT" -> {
        activeMimicBanner = true
        mimicSpeakerName = packet.optString("speakerName", "Operatör")
        mimicTimer = 3.2f
        audio.playSkinwalkerMimic()
      }
      "MATCH_OVER" -> {
        if (!gameEnded) {
          gameEnded = true
          finishGame(
            escaped = packet.optBoolean("escaped", false),
            reason = packet.optString("reason", "Oyun sona erdi."),
          )
        }
      }
    }
  }

  // --- Helpers & Publishing ---

  private fun showBanner(text: String, durSec: Float = 2.6f) {
    statusBanner = text
    statusBannerTimer = durSec
  }

  private fun setSubtitle(speaker: String, text: String, accentHex: Int = 0x56E0C8, durSec: Float = 4.5f) {
    subtitleState = NativeSubtitleState(speaker, text, accentHex)
    subtitleTimer = durSec
  }

  private fun incMetric(key: String, delta: Long) {
    if (delta <= 0L) return
    pendingDeltas[key] = (pendingDeltas[key] ?: 0L) + delta
  }

  private fun flushAchievements(force: Boolean, fastestSecIfEscaped: Int = 0) {
    if (!force && pendingDeltas.isEmpty() && pendingFlags.isEmpty()) return
    val deltasCopy = HashMap(pendingDeltas)
    val flagsCopy = HashSet(pendingFlags)
    pendingDeltas.clear()
    pendingFlags.clear()
    val mins = if (fastestSecIfEscaped > 0) mapOf("fastestEscapeSec" to fastestSecIfEscaped.toLong()) else emptyMap()
    val maxs = if (elapsedSec > 10f) mapOf("longestSurvivalSec" to elapsedSec.toLong()) else emptyMap()
    callbacks?.onAchievementMetrics(deltasCopy, mins, maxs, flagsCopy)
  }

  private fun computeMissionHeadline(): String = when {
    worldState.airlockOpen -> "Tahliye kapısı açık! Güney hangarına koş ve kaç!"
    worldState.serverActive -> "Güç aktif! 4 haneli kodu Tahliye Terminaline gir!"
    fusesInstalled >= 3 -> "Sigortalar tam! Sunucu Salonundaki terminali başlat!"
    else -> "3 sigorta topla & Türbin Holüne tak ($fusesInstalled/3)"
  }

  private fun onGlHubFrameUpdate(dt: Float, renderer: BunkerGlRenderer, nowMs: Long) {
    val hub = hubState ?: return
    if (statusBannerTimer > 0f) {
      statusBannerTimer = max(0f, statusBannerTimer - dt)
      if (statusBannerTimer <= 0f) statusBanner = ""
    }
    if (subtitleTimer > 0f) {
      subtitleTimer = max(0f, subtitleTimer - dt)
      if (subtitleTimer <= 0f) subtitleState = null
    }

    hub.animateDoors(dt)

    if (launchPending && !launchTriggered) {
      launchDoorAnimRemainingSec -= dt
      if (launchDoorAnimRemainingSec <= 0f) {
        launchTriggered = true
        callbacks?.onElevatorMatchLaunch(
          isHost = pendingLaunchIsHost,
          roomCode = pendingLaunchCode,
          seed = pendingLaunchSeed,
          maxPlayers = pendingLaunchCap,
        )
        return
      }
    }

    // Consume queued look deltas
    val dxLook = lookDeltaAccumX
    val dyLook = lookDeltaAccumY
    lookDeltaAccumX = 0f
    lookDeltaAccumY = 0f
    val lookGain = 0.0042f * config.sensitivity
    playerYaw -= dxLook * lookGain
    playerPitch = (playerPitch - dyLook * lookGain).coerceIn(-1.38f, 1.38f)

    val movingInput = abs(moveX) > 0.08f || abs(moveY) > 0.08f
    val activeSprint = !launchPending && sprintWanted && !crouching && movingInput
    var didMove = false
    if (!launchPending && movingInput) {
      val speed = when {
        crouching -> 2.35f
        activeSprint -> 5.65f
        else -> 3.85f
      }
      val fwdX = -sin(playerYaw)
      val fwdZ = -cos(playerYaw)
      val rgtX = cos(playerYaw)
      val rgtZ = -sin(playerYaw)
      val len = hypot(moveX, moveY).coerceAtLeast(1f)
      val nxInput = moveX / len
      val nyInput = moveY / len
      val vx = (rgtX * nxInput + fwdX * nyInput) * speed * dt
      val vz = (rgtZ * nxInput + fwdZ * nyInput) * speed * dt
      val rad = 0.34f
      val oldX = playerX
      val oldZ = playerZ
      if (!hub.checkCollision(playerX + vx, playerZ, rad)) playerX += vx
      if (!hub.checkCollision(playerX, playerZ + vz, rad)) playerZ += vz
      didMove = hypot(playerX - oldX, playerZ - oldZ) > 0.002f
    }

    if (didMove) {
      val bobFreq = if (activeSprint) 14.5f else if (crouching) 6.5f else 9.6f
      walkBobPhase += dt * bobFreq
      audio.playFootstep(activeSprint, crouching, false, "TILE")
    } else {
      walkBobPhase += dt * 1.2f
    }

    val cam = renderer.camera
    val targetY = if (crouching) 1.05f else 1.68f
    camYCurrent += (targetY - camYCurrent) * min(1f, dt * 10f)
    val bobOffsetY = sin(walkBobPhase) * (if (didMove) 0.024f else 0.004f)
    cam.pos.set(playerX, camYCurrent + bobOffsetY, playerZ)
    val cosP = cos(playerPitch)
    cam.forward.set(-sin(playerYaw) * cosP, sin(playerPitch), -cos(playerYaw) * cosP).normalize()
    cam.right.set(cos(playerYaw), 0f, -sin(playerYaw)).normalize()
    cam.up.set(
      cam.right.y * cam.forward.z - cam.right.z * cam.forward.y,
      cam.right.z * cam.forward.x - cam.right.x * cam.forward.z,
      cam.right.x * cam.forward.y - cam.right.y * cam.forward.x,
    ).normalize()
    cam.fovDeg = if (activeSprint) 76f else 72f
    cam.flashlightOn = flashlightOn
    cam.flashlightIntensity = 4.2f
    cam.uvMode = false
    cam.damageFlash = 0f
    cam.sanityRatio = 1f

    for (r in remotes.values) {
      r.x += (r.targetX - r.x) * min(1f, dt * 10f)
      r.z += (r.targetZ - r.z) * min(1f, dt * 10f)
      r.yaw = GlMath.lerpAngle(r.yaw, r.targetYaw, min(1f, dt * 10f))
    }

    val prevElevId = myHubElevId
    val curBay = hub.findElevatorAt(playerX, playerZ)
    myHubElevId = curBay?.def?.id.orEmpty()
    if (curBay != null && curBay.def.id != prevElevId) {
      audio.playClick(1.18f)
      showBanner("${curBay.def.label} kabinine girdin (${curBay.def.capacity} Kişilik)", 2.2f)
    }

    if (nowMs >= nextHubSyncMs || myHubElevId != prevElevId) {
      nextHubSyncMs = nowMs + 65L
      network.sendHubState(playerX, playerZ, playerYaw, myHubElevId)
    }

    if (nowMs >= nextElevCtrlTickMs) {
      nextElevCtrlTickMs = nowMs + 400L
      tickDistributedElevators(hub)
    }

    chaosSystem.update(
      dt = dt,
      playerX = playerX,
      playerZ = playerZ,
      camFwdX = cam.forward.x,
      camFwdZ = cam.forward.z,
      hiding = false,
      doors = null,
      sink = chaosSink,
    )
    chaosSystem.collectLights(renderer.frameExtraLights)

    activePrompt =
      if (curBay != null && curBay.controllerUid == network.myId && curBay.phase == "COUNTDOWN" && !launchPending) {
        val occCount = buildBayOccupants(curBay.def.id).size
        NativeInteractPrompt(
          kind = "ELEVATOR_LAUNCH",
          targetId = curBay.def.id,
          title = curBay.def.label,
          subtitle = "$occCount/${curBay.def.capacity} yolcu • Kontrol sende",
          actionLabel = "HEMEN BAŞLAT",
        )
      } else chaosSystem.evaluatePrompt(playerX, playerZ)

    audio.updateListener(cam.pos.x, cam.pos.y, cam.pos.z, cam.forward.x, cam.forward.z)
    network.updateListenerPosition(cam.pos.x, cam.pos.z)

    if (nowMs >= nextTelemetryMs) {
      nextTelemetryMs = nowMs + 110L
      publishHudNow()
    }
  }

  private fun buildBayOccupants(elevId: String): List<String> =
    buildList {
      if (myHubElevId == elevId) add(network.myId)
      for ((uid, eId) in remoteHubElevators) {
        if (eId == elevId) add(uid)
      }
    }.distinct().sorted()

  private fun tickDistributedElevators(hub: ElevatorHubState) {
    val activeHubIds = (remotes.keys + network.myId).toSet()
    val lowestHubUid = activeHubIds.minOrNull() ?: network.myId

    for (bay in hub.bays.values) {
      val occupants = buildBayOccupants(bay.def.id)
      val controller = occupants.firstOrNull().orEmpty()
      val isInside = myHubElevId == bay.def.id

      if (bay.phase == "LAUNCHING") {
        val amRider = isInside || network.myId in bay.riderUids
        if (amRider && !launchPending && !launchTriggered) {
          launchPending = true
          launchDoorAnimRemainingSec = 1.15f
          pendingLaunchIsHost = (bay.targetHostUid == network.myId)
          pendingLaunchCode = bay.targetRoomCode
          pendingLaunchSeed = bay.targetSeed
          pendingLaunchCap = bay.def.capacity
          audio.playDoorSound(opening = false, denied = false, worldX = playerX, worldZ = playerZ)
          showBanner("${bay.def.label} hareket ediyor! Bölgeye iniliyor...", 2.5f)
        }
        if (occupants.isEmpty() && lowestHubUid == network.myId &&
          (System.currentTimeMillis() - bay.updatedAtMs) > 6500L
        ) {
          bay.phase = "IDLE"
          bay.controllerUid = ""
          bay.riderUids = emptyList()
          network.sendElevatorControl(bay.def.id, "IDLE", 0L, "", "", 0, emptyList())
        }
        continue
      }

      if (occupants.isEmpty()) {
        if (bay.phase == "COUNTDOWN" && lowestHubUid == network.myId &&
          (bay.controllerUid.isBlank() || bay.controllerUid !in activeHubIds ||
            System.currentTimeMillis() > bay.countdownEndsAtMs + 2500L)
        ) {
          bay.phase = "IDLE"
          bay.controllerUid = ""
          bay.riderUids = emptyList()
          network.sendElevatorControl(bay.def.id, "IDLE", 0L, "", "", 0, emptyList())
        }
        continue
      }

      if (controller != network.myId) continue

      val nowWallMs = System.currentTimeMillis()
      if (bay.phase == "IDLE") {
        val code = Random.nextInt(1000, 10000).toString()
        val seed = Random.nextInt(100_000, 999_999)
        val endsAt = nowWallMs + 10_000L
        bay.phase = "COUNTDOWN"
        bay.controllerUid = network.myId
        bay.countdownEndsAtMs = endsAt
        bay.targetRoomCode = code
        bay.targetHostUid = network.myId
        bay.targetSeed = seed
        bay.riderUids = occupants
        bay.updatedAtMs = nowWallMs
        network.sendElevatorControl(bay.def.id, "COUNTDOWN", endsAt, code, network.myId, seed, occupants)
      } else if (bay.phase == "COUNTDOWN") {
        val needFailover = bay.targetHostUid != network.myId || bay.controllerUid != network.myId
        if (needFailover) {
          val code = bay.targetRoomCode.ifBlank { Random.nextInt(1000, 10000).toString() }
          val seed = if (bay.targetSeed > 0) bay.targetSeed else Random.nextInt(100_000, 999_999)
          val endsAt = if (bay.countdownEndsAtMs > nowWallMs + 1000L) bay.countdownEndsAtMs else nowWallMs + 6_000L
          bay.controllerUid = network.myId
          bay.targetHostUid = network.myId
          bay.targetRoomCode = code
          bay.targetSeed = seed
          bay.countdownEndsAtMs = endsAt
          bay.riderUids = occupants
          network.sendElevatorControl(bay.def.id, "COUNTDOWN", endsAt, code, network.myId, seed, occupants)
        } else if (nowWallMs >= bay.countdownEndsAtMs || occupants.size >= bay.def.capacity) {
          triggerElevatorDeparture(bay, occupants)
        } else if (occupants != bay.riderUids) {
          bay.riderUids = occupants
          network.sendElevatorControl(
            bay.def.id,
            "COUNTDOWN",
            bay.countdownEndsAtMs,
            bay.targetRoomCode,
            network.myId,
            bay.targetSeed,
            occupants,
          )
        }
      }
    }
  }

  private fun triggerElevatorDeparture(bay: ElevatorBayRuntimeState, riders: List<String>) {
    if (bay.phase == "LAUNCHING" || bay.def.id in creatingElevatorRooms) return
    val finalCode = bay.targetRoomCode.ifBlank { Random.nextInt(1000, 10000).toString() }
    val finalSeed = if (bay.targetSeed > 0) bay.targetSeed else Random.nextInt(100_000, 999_999)
    val finalHost = network.myId
    creatingElevatorRooms.add(bay.def.id)
    bay.phase = "LAUNCHING"
    bay.targetRoomCode = finalCode
    bay.targetHostUid = finalHost
    bay.targetSeed = finalSeed
    bay.riderUids = riders

    network.createElevatorMatchRoom(finalCode, finalSeed, bay.def.capacity) { ok ->
      glActions.offer {
        creatingElevatorRooms.remove(bay.def.id)
        if (ok) {
          network.sendElevatorControl(
            bay.def.id,
            "LAUNCHING",
            System.currentTimeMillis(),
            finalCode,
            finalHost,
            finalSeed,
            riders,
          )
        } else {
          bay.phase = "COUNTDOWN"
          bay.countdownEndsAtMs = System.currentTimeMillis() + 3000L
        }
      }
    }
  }

  private fun publishHudNow() {
    if (disposed) return
    val (hud, telemetry) = synchronized(stateLock) {
      if (disposed) return
      val gx = StationMap.worldToGridX(playerX)
      val gz = StationMap.worldToGridZ(playerZ)
      val isHub = hubState != null
      val roomName = if (isHub) "Merkez Asansör Lobisi" else StationMap.getRoomNameAt(gx, gz)
      val inSafe = if (isHub) true else StationMap.isSafeZoneCell(gx, gz)
      val digitsList = discoveredDigits.map { it.toString() }
      val comp = npcSystem.activeCompanion()
      val compHud = if (!isHub && comp != null) {
        NativeCompanionHudState(
          active = true,
          name = comp.name,
          role = comp.role,
          hp = comp.hp.roundToInt().coerceIn(0, 100),
          maxHp = 100,
          combatRemainingSec = comp.combatTimer.roundToInt().coerceAtLeast(0),
          state = comp.state,
        )
      } else {
        NativeCompanionHudState()
      }

      val nowWallMs = System.currentTimeMillis()
      val elevHudList =
        if (hubState != null) {
          ElevatorHubState.ELEVATOR_DEFS.mapNotNull { def ->
            val bay = hubState.bays[def.id] ?: return@mapNotNull null
            val occCount = buildBayOccupants(def.id).size
            val remSec =
              if (bay.phase == "COUNTDOWN") ((bay.countdownEndsAtMs - nowWallMs) / 1000L).toInt().coerceAtLeast(0)
              else 0
            ElevatorCabinHud(
              id = def.id,
              label = def.label,
              capacity = def.capacity,
              occupantCount = occCount,
              countdownSec = remSec,
              isLaunching = bay.phase == "LAUNCHING",
              localInside = myHubElevId == def.id,
              isController = bay.controllerUid == network.myId ||
                (myHubElevId == def.id && buildBayOccupants(def.id).firstOrNull() == network.myId),
              accentHex = def.accentHex,
            )
          }
        } else emptyList()
      val activeElev = elevHudList.firstOrNull { it.localInside }

      val hudSnap = NativeHudState(
        initialized = true,
        phase = phase,
        role = role,
        roomCode = roomCode,
        health = health.roundToInt().coerceIn(0, 100),
        sanity = sanity.roundToInt().coerceIn(0, 100),
        battery = battery.roundToInt().coerceIn(0, 100),
        stamina = stamina.roundToInt().coerceIn(0, 100),
        exhausted = exhausted,
        keycardLevel = keycardLevel,
        flashlightOn = if (isHub) flashlightOn else (flashlightOn && hidingLocker == null && battery > 0.1f),
        uvMode = uvMode,
        crouching = crouching,
        sprinting = sprintWanted && !crouching && !exhausted,
        hiding = hidingLocker != null,
        alive = alive,
        fusesCarried = fusesCarried,
        fusesInstalled = fusesInstalled,
        serverBooted = worldState.serverActive,
        airlockOpen = worldState.airlockOpen,
        discoveredDigits = digitsList,
        exitCodeHint = discoveredDigits.joinToString(""),
        inventory = inv,
        collectedLore = collectedLore.toList(),
        interactPrompt = activePrompt,
        subtitle = subtitleState,
        statusBanner = statusBanner,
        missionHeadline =
          if (isHub) "Bir asansöre bin ve istasyona in (${rosterPlayers.size} operatör çevrimiçi)"
          else computeMissionHeadline(),
        currentRoomName = roomName,
        inSafeZone = inSafe,
        elapsedSeconds = elapsedSec.roundToInt().coerceAtLeast(0),
        monsterDistance = if (isHub) 99f else prevMonsterDist,
        monsterState = currentMonsterState,
        threatMonsterName = currentThreatMonsterName,
        isMimicking = activeMimicBanner,
        mimicSpeakerName = mimicSpeakerName,
        micEnabled = config.micEnabled && config.hasMicPermission,
        micLevel = network.micLevel,
        keypadOpen = keypadOpen,
        inventoryOpen = inventoryOpen,
        fps = currentFps,
        showFpsCounter = config.graphics.showFpsCounter,
        difficultyLabel = EngineDifficultyProfile.from(config.difficulty).label,
        damageFlash = damageFlash,
        jumpscareFlash = jumpscareFlash,
        jumpscareMonster = jumpscareMonster,
        cinematic = cinematics.uiState(),
        companion = compHud,
        players = rosterPlayers,
        minimap = NativeMinimapSnapshot(
          playerX = playerX,
          playerZ = playerZ,
          playerYaw = playerYaw,
          serverActive = worldState.serverActive,
          airlockOpen = worldState.airlockOpen,
          monsterPositions = if (isHub) emptyList() else monsters.all.map { it.x to it.z },
          fusePositions = if (isHub) emptyList() else worldState.fuseItems.filter { !it.collected }.map { it.x to it.z },
          npcPositions = if (isHub) emptyList() else npcSystem.npcs.filter { it.state != "FALLEN" }.map { it.x to it.z },
        ),
        isElevatorHub = isHub,
        elevators = elevHudList,
        activeElevator = activeElev,
        assignedMonsterLabel = assignedMonsterLabelCache,
        maxPlayers = config.maxPlayers,
        absurdMode = chaosSystem.enabled,
        kalemlikCount = chaosSystem.kalemlikCount,
        mathBookCount = chaosSystem.mathBookCount,
        lgsQuiz = chaosSystem.activeQuiz,
        absurdDiscoFlash = chaosSystem.discoFlash,
      )

      val telemetrySnap = GameTelemetry(
        sanity = hudSnap.sanity,
        battery = hudSnap.battery,
        flashlightOn = hudSnap.flashlightOn,
        crouching = hudSnap.crouching,
        fusesCarried = hudSnap.fusesCarried,
        fusesInstalled = hudSnap.fusesInstalled,
        totalFuses = 3,
        discoveredDigits = digitsList,
        monsterDistance = hudSnap.monsterDistance,
        monsterState = currentMonsterState,
        micLevel = network.micLevel,
        isMimicking = activeMimicBanner,
        mimicSpeakerName = mimicSpeakerName,
        interactPrompt = activePrompt?.title ?: "",
        statusBanner = statusBanner,
        elapsedSeconds = hudSnap.elapsedSeconds,
        inSafeZone = inSafe,
        currentRoomName = roomName,
        keypadOpen = keypadOpen,
        alive = alive,
      )
      hudSnap to telemetrySnap
    }

    if (disposed) return
    _hudState.value = hud
    callbacks?.onTelemetry(telemetry)
  }
}
