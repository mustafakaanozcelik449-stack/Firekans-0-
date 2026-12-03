package com.example.model

enum class GameMode {
  OFFLINE,
  QUICK_MATCH,
  CREATE_ROOM,
  JOIN_ROOM,
  ELEVATOR_HUB,
}

enum class RoomRole {
  SOLO,
  HOST,
  CLIENT,
}

enum class GamePhase {
  WAITING_LOBBY,
  PLAYING,
  GAME_OVER,
}

data class PlayerSummary(
  val id: String,
  val name: String,
  val isHost: Boolean,
  val alive: Boolean = true,
  val sanity: Int = 100,
  val isSpeaking: Boolean = false,
)

data class GameTelemetry(
  val sanity: Int = 100,
  val battery: Int = 100,
  val flashlightOn: Boolean = true,
  val crouching: Boolean = false,
  val fusesCarried: Int = 0,
  val fusesInstalled: Int = 0,
  val totalFuses: Int = 3,
  val discoveredDigits: List<String> = listOf("?", "?", "?", "?"),
  val monsterDistance: Float = 99f,
  val monsterState: String = "PATROL",
  val micLevel: Float = 0f,
  val isMimicking: Boolean = false,
  val mimicSpeakerName: String = "",
  val interactPrompt: String = "",
  val statusBanner: String = "",
  val elapsedSeconds: Int = 0,
  val inSafeZone: Boolean = true,
  val currentRoomName: String = "Güvenlik Girişi",
  val keypadOpen: Boolean = false,
  val alive: Boolean = true,
)

data class GameResultData(
  val escaped: Boolean,
  val reason: String,
  val elapsedSeconds: Int,
  val fusesInstalled: Int,
  val survivorsCount: Int,
  val totalPlayers: Int,
  val mode: GameMode,
)

sealed interface ScreenState {
  data object Lobby : ScreenState

  data class SessionActive(
    val mode: GameMode,
    val role: RoomRole,
    val roomCode: String,
    val phase: GamePhase,
    val connectionMessage: String,
    val isConnected: Boolean,
    val players: List<PlayerSummary>,
    val telemetry: GameTelemetry,
    val maxPlayers: Int = 4,
  ) : ScreenState

  data class Result(val result: GameResultData) : ScreenState

  data object Trailer : ScreenState
}

data class SavedRunSummary(
  val roomName: String,
  val fusesInstalled: Int,
  val elapsedSeconds: Int,
  val healthPct: Int,
  val savedAtMs: Long,
)

enum class GraphicsQualityPreset(
  val label: String,
  val subtitle: String,
) {
  PERFORMANCE("PERFORMANS", "60 FPS • 0.50x Ölçek • Hafif Gölgelendirici • Çökme Önleyici"),
  LOW("DÜŞÜK", "Akıcı Performans • 0.72x Ölçek • Hafif Efekt"),
  MEDIUM("ORTA", "Dengeli • Optimize Çözünürlük • Standart Efektler"),
  HIGH("YÜKSEK", "FHD+ Keskinlik • Tam Aydınlatma • HDR Bloom"),
  ULTRA("ULTRA", "Üst Düzey PBR • 2048px Gölge • Tam Yansıma"),
  EXTREME_4K("4K SİNEMATİK", "Abartılı Kalite • 4K Süper Örnekleme • 4096px Gölge"),
  CUSTOM("ÖZEL", "Kullanıcı Tarafından Özelleştirilmiş Profil");

  companion object {
    fun fromName(raw: String?): GraphicsQualityPreset =
      entries.firstOrNull { it.name == raw } ?: MEDIUM
  }
}

enum class AudioQualityMode(
  val label: String,
  val subtitle: String,
) {
  FULL("TAM", "Tüm 3D çevre yankıları, yüzey adımları ve gerilim sesleri"),
  LIGHT("HAFİF", "Düşük CPU — yalnız kritik uyarılar ve temel sesler"),
  MUTE("SESSİZ", "Tüm ses efektleri ve müzik kapalı");

  companion object {
    fun fromName(raw: String?): AudioQualityMode =
      entries.firstOrNull { it.name == raw } ?: FULL
  }
}

data class GraphicsSettings(
  val preset: GraphicsQualityPreset = GraphicsQualityPreset.MEDIUM,
  val resolutionScale: Float = 0.90f,
  val shadowResolution: Int = 1024,
  val anisotropy: Int = 4,
  val bloomEnabled: Boolean = true,
  val volumetricBeamEnabled: Boolean = true,
  val reflectionsEnabled: Boolean = true,
  val sharpenAndChromaticEnabled: Boolean = false,
  val filmGrainEnabled: Boolean = true,
  val exposure: Float = 1.28f,
  val maxFps: Int = 60,
  val showFpsCounter: Boolean = true,
) {
  companion object {
    fun forPreset(preset: GraphicsQualityPreset, showFps: Boolean = true): GraphicsSettings =
      when (preset) {
        GraphicsQualityPreset.PERFORMANCE ->
          GraphicsSettings(
            preset = preset,
            resolutionScale = 0.50f,
            shadowResolution = 0,
            anisotropy = 1,
            bloomEnabled = false,
            volumetricBeamEnabled = false,
            reflectionsEnabled = false,
            sharpenAndChromaticEnabled = false,
            filmGrainEnabled = false,
            exposure = 1.26f,
            maxFps = 60,
            showFpsCounter = showFps,
          )
        GraphicsQualityPreset.LOW ->
          GraphicsSettings(
            preset = preset,
            resolutionScale = 0.72f,
            shadowResolution = 512,
            anisotropy = 2,
            bloomEnabled = false,
            volumetricBeamEnabled = false,
            reflectionsEnabled = false,
            sharpenAndChromaticEnabled = false,
            filmGrainEnabled = false,
            exposure = 1.25f,
            maxFps = 60,
            showFpsCounter = showFps,
          )
        GraphicsQualityPreset.MEDIUM ->
          GraphicsSettings(
            preset = preset,
            resolutionScale = 0.90f,
            shadowResolution = 1024,
            anisotropy = 4,
            bloomEnabled = true,
            volumetricBeamEnabled = true,
            reflectionsEnabled = true,
            sharpenAndChromaticEnabled = false,
            filmGrainEnabled = false,
            exposure = 1.28f,
            maxFps = 60,
            showFpsCounter = showFps,
          )
        GraphicsQualityPreset.HIGH ->
          GraphicsSettings(
            preset = preset,
            resolutionScale = 1.0f,
            shadowResolution = 2048,
            anisotropy = 4,
            bloomEnabled = true,
            volumetricBeamEnabled = true,
            reflectionsEnabled = true,
            sharpenAndChromaticEnabled = true,
            filmGrainEnabled = true,
            exposure = 1.30f,
            maxFps = 60,
            showFpsCounter = showFps,
          )
        GraphicsQualityPreset.ULTRA ->
          GraphicsSettings(
            preset = preset,
            resolutionScale = 1.25f,
            shadowResolution = 2048,
            anisotropy = 8,
            bloomEnabled = true,
            volumetricBeamEnabled = true,
            reflectionsEnabled = true,
            sharpenAndChromaticEnabled = true,
            filmGrainEnabled = true,
            exposure = 1.34f,
            maxFps = 60,
            showFpsCounter = showFps,
          )
        GraphicsQualityPreset.EXTREME_4K ->
          GraphicsSettings(
            preset = preset,
            resolutionScale = 2.0f,
            shadowResolution = 4096,
            anisotropy = 16,
            bloomEnabled = true,
            volumetricBeamEnabled = true,
            reflectionsEnabled = true,
            sharpenAndChromaticEnabled = true,
            filmGrainEnabled = true,
            exposure = 1.38f,
            maxFps = 120,
            showFpsCounter = showFps,
          )
        GraphicsQualityPreset.CUSTOM ->
          GraphicsSettings(preset = GraphicsQualityPreset.CUSTOM, showFpsCounter = showFps)
      }
  }
}

enum class OrientationFixMode(
  val label: String,
  val subtitle: String,
) {
  AUTO("AKILLI OTOMATİK", "Önce normal yatayı dener; telefon dönmezse oyunu otomatik sanal yatay başlatır"),
  SYSTEM_LANDSCAPE("SİSTEM YATAYI", "Yalnızca telefonun kendi döndürme sensörünü kullanır"),
  VIRTUAL_LANDSCAPE_90("ZORUNLU SANAL YATAY (90°)", "Telefon dikey modda kalsa bile ekranı doğrudan 90° yatay oynatır");

  companion object {
    fun fromName(raw: String?): OrientationFixMode =
      entries.firstOrNull { it.name == raw } ?: AUTO
  }
}

enum class GameDifficulty(
  val label: String,
  val subtitle: String,
) {
  EASY("KOLAY", "Yavaş yaratıklar • Düşük hasar • Uzun fener pili ve hızlı nefes"),
  NORMAL("NORMAL", "Dengeli gerilim • Standart yapay zekâ, hız ve hasar"),
  HARD("ZOR", "Hızlı avcılar • Keskin duyular • Yüksek hasar"),
  NIGHTMARE("KÂBUS", "Ölümcül hız • Tek yakalanışta infaz • Acımasız karanlık");

  companion object {
    fun fromName(raw: String?): GameDifficulty =
      entries.firstOrNull { it.name == raw } ?: NORMAL
  }
}

data class UserSettings(
  val authLoaded: Boolean = false,
  val activeUsername: String? = null,
  val isGuest: Boolean = false,
  val playerName: String = "Operatör-1",
  val lookSensitivity: Float = 1.0f,
  val micEnabled: Boolean = true,
  val performanceMode: Boolean = false,
  val audioMode: AudioQualityMode = AudioQualityMode.FULL,
  val masterVolume: Float = 1.0f,
  val vibrationEnabled: Boolean = true,
  val vibrationIntensity: Float = 1.0f,
  val difficulty: GameDifficulty = GameDifficulty.NORMAL,
  val bestEscapeSeconds: Int = 0,
  val escapeCount: Int = 0,
  val savedRunJson: String? = null,
  val savedRun: SavedRunSummary? = null,
  val graphics: GraphicsSettings = GraphicsSettings(),
  val orientationMode: OrientationFixMode = OrientationFixMode.AUTO,
  val achievementStats: Map<String, Long> = emptyMap(),
  val unlockedAchievements: Map<String, Long> = emptyMap(),
  val absurdMode: Boolean = false,
)
