package com.example.gles.engine

import com.example.gles.cinematics.CinematicUiState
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

data class NativeSessionConfig(
  val mode: GameMode = GameMode.OFFLINE,
  val roomCode: String = "",
  val playerName: String = "Operatör-1",
  val seed: Int = 4042,
  val micEnabled: Boolean = false,
  val hasMicPermission: Boolean = false,
  val sensitivity: Float = 1.0f,
  val performanceMode: Boolean = false,
  val graphics: GraphicsSettings = GraphicsSettings(),
  val orientationMode: OrientationFixMode = OrientationFixMode.AUTO,
  val audioMode: AudioQualityMode = AudioQualityMode.FULL,
  val masterVolume: Float = 1.0f,
  val vibrationEnabled: Boolean = true,
  val vibrationIntensity: Float = 1.0f,
  val difficulty: GameDifficulty = GameDifficulty.NORMAL,
  val savedStateJson: String? = null,
  val useInternetFirebase: Boolean = false,
  val maxPlayers: Int = 4,
  val skipWaitingLobby: Boolean = false,
  val precreatedHostRoom: Boolean = false,
  val absurdMode: Boolean = false,
)

data class ElevatorCabinHud(
  val id: String,
  val label: String,
  val capacity: Int,
  val occupantCount: Int,
  val countdownSec: Int,
  val isLaunching: Boolean,
  val localInside: Boolean,
  val isController: Boolean,
  val accentHex: Int = 0x39ff88,
)

data class NativeInventoryCounts(
  val battery: Int = 1,
  val medkit: Int = 0,
  val flare: Int = 1,
  val taser: Int = 1,
  val pill: Int = 1,
)

data class NativeInteractPrompt(
  val kind: String = "",
  val targetId: String = "",
  val title: String = "",
  val subtitle: String = "",
  val actionLabel: String = "ETKİLEŞİM",
)

data class NativeSubtitleState(
  val speaker: String = "",
  val text: String = "",
  val accentHex: Int = 0x56E0C8,
)

data class NativeCompanionHudState(
  val active: Boolean = false,
  val name: String = "",
  val role: String = "",
  val hp: Int = 0,
  val maxHp: Int = 100,
  val combatRemainingSec: Int = 0,
  val state: String = "",
)

data class NativeLoreEntry(
  val id: String,
  val speaker: String,
  val preview: String,
)

data class LgsQuizState(
  val active: Boolean = false,
  val question: String = "",
  val options: List<String> = emptyList(),
  val correctIndex: Int = 0,
  val remainingSec: Int = 12,
)

data class NativeMinimapSnapshot(
  val playerX: Float = 0f,
  val playerZ: Float = 0f,
  val playerYaw: Float = 0f,
  val serverActive: Boolean = false,
  val airlockOpen: Boolean = false,
  val monsterPositions: List<Pair<Float, Float>> = emptyList(),
  val fusePositions: List<Pair<Float, Float>> = emptyList(),
  val npcPositions: List<Pair<Float, Float>> = emptyList(),
)

data class NativeHudState(
  val initialized: Boolean = false,
  val phase: GamePhase = GamePhase.PLAYING,
  val role: RoomRole = RoomRole.SOLO,
  val roomCode: String = "YRL",
  val health: Int = 100,
  val sanity: Int = 100,
  val battery: Int = 100,
  val stamina: Int = 100,
  val exhausted: Boolean = false,
  val keycardLevel: Int = 0,
  val flashlightOn: Boolean = true,
  val uvMode: Boolean = false,
  val crouching: Boolean = false,
  val sprinting: Boolean = false,
  val hiding: Boolean = false,
  val alive: Boolean = true,
  val fusesCarried: Int = 0,
  val fusesInstalled: Int = 0,
  val serverBooted: Boolean = false,
  val airlockOpen: Boolean = false,
  val discoveredDigits: List<String> = listOf("?", "?", "?", "?"),
  val exitCodeHint: String = "????",
  val inventory: NativeInventoryCounts = NativeInventoryCounts(),
  val collectedLore: List<NativeLoreEntry> = emptyList(),
  val interactPrompt: NativeInteractPrompt? = null,
  val subtitle: NativeSubtitleState? = null,
  val statusBanner: String = "",
  val missionHeadline: String = "3 sigortayı bul ve türbin odasına tak",
  val currentRoomName: String = "Ana Karantina Holü",
  val inSafeZone: Boolean = true,
  val elapsedSeconds: Int = 0,
  val monsterDistance: Float = 99f,
  val monsterState: String = "PATROL",
  val threatMonsterName: String = "",
  val isMimicking: Boolean = false,
  val mimicSpeakerName: String = "",
  val micEnabled: Boolean = false,
  val micLevel: Float = 0f,
  val keypadOpen: Boolean = false,
  val inventoryOpen: Boolean = false,
  val fps: Int = 60,
  val showFpsCounter: Boolean = true,
  val difficultyLabel: String = "NORMAL",
  val damageFlash: Float = 0f,
  val jumpscareFlash: Float = 0f,
  val jumpscareMonster: String = "",
  val cinematic: CinematicUiState = CinematicUiState(),
  val companion: NativeCompanionHudState = NativeCompanionHudState(),
  val players: List<PlayerSummary> = emptyList(),
  val minimap: NativeMinimapSnapshot = NativeMinimapSnapshot(),
  val isElevatorHub: Boolean = false,
  val elevators: List<ElevatorCabinHud> = emptyList(),
  val activeElevator: ElevatorCabinHud? = null,
  val assignedMonsterLabel: String = "",
  val maxPlayers: Int = 4,
  val absurdMode: Boolean = false,
  val kalemlikCount: Int = 0,
  val mathBookCount: Int = 0,
  val lgsQuiz: LgsQuizState? = null,
  val absurdDiscoFlash: Float = 0f,
)

interface NativeEngineCallbacks {
  fun onNetworkStatus(
    role: RoomRole,
    roomCode: String,
    connected: Boolean,
    message: String,
    phase: GamePhase,
    players: List<PlayerSummary>,
  )

  fun onTelemetry(telemetry: GameTelemetry)
  fun onSaveCheckpoint(json: String)
  fun onGameEnded(result: GameResultData)
  fun onAchievementMetrics(
    deltas: Map<String, Long>,
    minStats: Map<String, Long>,
    maxStats: Map<String, Long>,
    flags: Set<String>,
  )

  fun onElevatorMatchLaunch(
    isHost: Boolean,
    roomCode: String,
    seed: Int,
    maxPlayers: Int,
  ) = Unit

  fun onEngineError(message: String) = Unit
}

internal data class EngineDifficultyProfile(
  val speedMult: Float,
  val detectMult: Float,
  val damage: Float,
  val batteryDrainMult: Float,
  val sanityDrainMult: Float,
  val staminaRegenMult: Float,
  val label: String,
) {
  companion object {
    fun from(diff: GameDifficulty): EngineDifficultyProfile = when (diff) {
      GameDifficulty.EASY -> EngineDifficultyProfile(
        speedMult = 0.78f,
        detectMult = 0.78f,
        damage = 25f,
        batteryDrainMult = 0.72f,
        sanityDrainMult = 0.65f,
        staminaRegenMult = 1.25f,
        label = "KOLAY",
      )
      GameDifficulty.NORMAL -> EngineDifficultyProfile(
        speedMult = 1.0f,
        detectMult = 1.0f,
        damage = 40f,
        batteryDrainMult = 1.0f,
        sanityDrainMult = 1.0f,
        staminaRegenMult = 1.0f,
        label = "NORMAL",
      )
      GameDifficulty.HARD -> EngineDifficultyProfile(
        speedMult = 1.18f,
        detectMult = 1.22f,
        damage = 55f,
        batteryDrainMult = 1.25f,
        sanityDrainMult = 1.35f,
        staminaRegenMult = 0.90f,
        label = "ZOR",
      )
      GameDifficulty.NIGHTMARE -> EngineDifficultyProfile(
        speedMult = 1.32f,
        detectMult = 1.40f,
        damage = 100f,
        batteryDrainMult = 1.45f,
        sanityDrainMult = 1.65f,
        staminaRegenMult = 0.80f,
        label = "KABUS",
      )
    }
  }
}
