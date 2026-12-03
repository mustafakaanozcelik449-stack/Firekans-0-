package com.example.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AuthResult
import com.example.data.SettingsRepository
import com.example.gles.audio.NativeHapticEngine
import com.example.gles.engine.NativeEngineCallbacks
import com.example.gles.engine.NativeGameEngine
import com.example.gles.engine.NativeSessionConfig
import com.example.model.AchievementDef
import com.example.model.AudioQualityMode
import com.example.model.GameDifficulty
import com.example.model.GameMode
import com.example.model.GamePhase
import com.example.model.GameResultData
import com.example.model.GameTelemetry
import com.example.model.GraphicsQualityPreset
import com.example.model.GraphicsSettings
import com.example.model.OrientationFixMode
import com.example.model.PlayerSummary
import com.example.model.RoomRole
import com.example.model.ScreenState
import com.example.model.UserSettings
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import kotlin.random.Random

class GameViewModel(application: Application) : AndroidViewModel(application) {

  private val settingsRepo = SettingsRepository(application)
  private val lobbyHaptics = NativeHapticEngine(application)

  val settings: StateFlow<UserSettings> =
    settingsRepo.settingsFlow.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5_000),
      initialValue = UserSettings(),
    )

  private val _screenState = MutableStateFlow<ScreenState>(ScreenState.Lobby)
  val screenState: StateFlow<ScreenState> = _screenState.asStateFlow()

  private val _activeEngine = MutableStateFlow<NativeGameEngine?>(null)
  val activeEngine: StateFlow<NativeGameEngine?> = _activeEngine.asStateFlow()

  private val _hasMicPermission = MutableStateFlow(false)
  val hasMicPermission: StateFlow<Boolean> = _hasMicPermission.asStateFlow()

  private val _micMuted = MutableStateFlow(false)
  val micMuted: StateFlow<Boolean> = _micMuted.asStateFlow()

  private val _engineError = MutableStateFlow<String?>(null)
  val engineError: StateFlow<String?> = _engineError.asStateFlow()

  private val _authError = MutableStateFlow<String?>(null)
  val authError: StateFlow<String?> = _authError.asStateFlow()

  private val _authBusy = MutableStateFlow(false)
  val authBusy: StateFlow<Boolean> = _authBusy.asStateFlow()

  private val _activeAchievementToast = MutableStateFlow<AchievementDef?>(null)
  val activeAchievementToast: StateFlow<AchievementDef?> = _activeAchievementToast.asStateFlow()

  private val _onlineUseFirebase = MutableStateFlow(true)
  val onlineUseFirebase: StateFlow<Boolean> = _onlineUseFirebase.asStateFlow()

  private val achievementToastChannel = Channel<AchievementDef>(Channel.UNLIMITED)

  private var currentSessionResumed = false
  private var currentSessionVirtualLandscape = false

  init {
    viewModelScope.launch {
      for (ach in achievementToastChannel) {
        _activeAchievementToast.value = ach
        val cur = settings.value
        lobbyHaptics.updateSettings(cur.vibrationEnabled, cur.vibrationIntensity, cur.performanceMode)
        lobbyHaptics.trigger("pickup", 1.0f)
        delay(2600L)
        _activeAchievementToast.value = null
        delay(220L)
      }
    }
  }

  fun clearAuthError() {
    _authError.value = null
  }

  fun login(username: String, password: String) {
    if (_authBusy.value) return
    _authBusy.value = true
    _authError.value = null
    viewModelScope.launch {
      val result = withContext(Dispatchers.Default) { settingsRepo.login(username, password) }
      if (result is AuthResult.Error) _authError.value = result.message
      _authBusy.value = false
    }
  }

  fun register(username: String, password: String, confirmPassword: String) {
    if (_authBusy.value) return
    _authBusy.value = true
    _authError.value = null
    viewModelScope.launch {
      val result = withContext(Dispatchers.Default) { settingsRepo.register(username, password, confirmPassword) }
      if (result is AuthResult.Error) _authError.value = result.message
      _authBusy.value = false
    }
  }

  fun continueAsGuest() {
    _authError.value = null
    viewModelScope.launch { settingsRepo.continueAsGuest() }
  }

  fun setOnlineUseFirebase(useFirebase: Boolean) {
    _onlineUseFirebase.value = useFirebase
  }

  fun syncGoogleAccount(displayName: String?) {
    val cleanName = displayName?.trim()?.take(16).orEmpty()
    viewModelScope.launch {
      if (cleanName.isNotBlank() && settings.value.playerName == "Operatör-1") {
        settingsRepo.updatePlayerName(cleanName)
      }
      if (settings.value.activeUsername == null && !settings.value.isGuest) {
        settingsRepo.continueAsGuest()
      }
    }
  }

  fun logout() {
    _authError.value = null
    leaveSession()
    viewModelScope.launch { settingsRepo.logout() }
  }

  fun updateMicPermission(granted: Boolean) {
    _hasMicPermission.value = granted
    _activeEngine.value?.setMicSettings(!_micMuted.value, granted)
  }

  fun updatePlayerName(name: String) {
    viewModelScope.launch { settingsRepo.updatePlayerName(name) }
  }

  fun updateLookSensitivity(value: Float) {
    viewModelScope.launch {
      settingsRepo.updateLookSensitivity(value)
      _activeEngine.value?.setSensitivity(value)
    }
  }

  fun updateMicDefault(enabled: Boolean) {
    viewModelScope.launch { settingsRepo.updateMicEnabled(enabled) }
  }

  fun updateOrientationMode(mode: OrientationFixMode) {
    viewModelScope.launch {
      settingsRepo.updateOrientationMode(mode)
      _activeEngine.value?.setOrientationMode(mode)
    }
  }

  fun updateAudioMode(mode: AudioQualityMode) {
    viewModelScope.launch {
      settingsRepo.updateAudioMode(mode)
      val cur = settings.value
      _activeEngine.value?.setAudioConfig(mode, cur.masterVolume, cur.performanceMode)
    }
  }

  fun updateMasterVolume(volume: Float) {
    val clamped = volume.coerceIn(0f, 1f)
    viewModelScope.launch {
      settingsRepo.updateMasterVolume(clamped)
      val cur = settings.value
      _activeEngine.value?.setAudioConfig(cur.audioMode, clamped, cur.performanceMode)
    }
  }

  fun updateVibrationEnabled(enabled: Boolean) {
    viewModelScope.launch {
      settingsRepo.updateVibrationEnabled(enabled)
      val cur = settings.value
      _activeEngine.value?.setHapticConfig(enabled, cur.vibrationIntensity, cur.performanceMode)
    }
  }

  fun updateVibrationIntensity(intensity: Float) {
    val clamped = intensity.coerceIn(0.25f, 1.5f)
    viewModelScope.launch {
      settingsRepo.updateVibrationIntensity(clamped)
      val cur = settings.value
      _activeEngine.value?.setHapticConfig(cur.vibrationEnabled, clamped, cur.performanceMode)
    }
  }

  fun updateDifficulty(difficulty: GameDifficulty) {
    viewModelScope.launch {
      settingsRepo.updateDifficulty(difficulty)
      _activeEngine.value?.setDifficulty(difficulty)
    }
  }

  fun updateAbsurdMode(enabled: Boolean) {
    viewModelScope.launch {
      settingsRepo.updateAbsurdMode(enabled)
    }
  }

  fun togglePerformanceMode(enabled: Boolean) {
    val showFps = settings.value.graphics.showFpsCounter
    val targetPreset =
      if (enabled) GraphicsQualityPreset.PERFORMANCE else GraphicsQualityPreset.MEDIUM
    val targetGfx = GraphicsSettings.forPreset(targetPreset, showFps = showFps)
    viewModelScope.launch {
      settingsRepo.setPerformanceMode(enabled, targetGfx)
      val audioMode = if (enabled) AudioQualityMode.LIGHT else AudioQualityMode.FULL
      val vol = if (enabled) 0.55f else 1.0f
      _activeEngine.value?.let { eng ->
        eng.setGraphics(targetGfx, enabled)
        eng.setAudioConfig(audioMode, vol, enabled)
        eng.setHapticConfig(!enabled, settings.value.vibrationIntensity, enabled)
      }
    }
  }

  fun applyGraphicsPreset(preset: GraphicsQualityPreset) {
    if (preset == GraphicsQualityPreset.PERFORMANCE) {
      togglePerformanceMode(true)
      return
    }
    val currentShowFps = settings.value.graphics.showFpsCounter
    updateGraphicsSettings(GraphicsSettings.forPreset(preset, showFps = currentShowFps))
  }

  fun updateGraphicsSettings(graphics: GraphicsSettings) {
    viewModelScope.launch {
      settingsRepo.updateGraphicsSettings(graphics)
      val cur = settings.value
      val perf = graphics.preset == GraphicsQualityPreset.PERFORMANCE
      _activeEngine.value?.let { eng ->
        eng.setGraphics(graphics, perf)
        eng.setAudioConfig(cur.audioMode, cur.masterVolume, perf)
      }
    }
  }

  fun startOfflineSolo() {
    launchSession(
      mode = GameMode.OFFLINE,
      role = RoomRole.SOLO,
      roomCode = "YRL",
      phase = GamePhase.PLAYING,
      initialMessage = "Çevrimdışı Karantina İstasyonu yükleniyor...",
      savedStateJson = null,
    )
  }

  fun resumeSavedSolo() {
    val savedJson = settings.value.savedRunJson
    launchSession(
      mode = GameMode.OFFLINE,
      role = RoomRole.SOLO,
      roomCode = "YRL",
      phase = GamePhase.PLAYING,
      initialMessage = "Kayıtlı Karantina İstasyonu devam ettiriliyor...",
      savedStateJson = savedJson,
    )
  }

  fun clearSavedSolo() {
    viewModelScope.launch { settingsRepo.clearSavedSoloRun() }
  }

  fun saveCurrentSoloGame() {
    _activeEngine.value?.saveCheckpointNow()
  }

  fun saveAndLeaveSession() {
    val cur = _screenState.value as? ScreenState.SessionActive
    if (cur != null && cur.mode == GameMode.OFFLINE && cur.telemetry.alive) {
      _activeEngine.value?.saveCheckpointNow()
    }
    leaveSession()
  }

  private fun isFirebaseAuthenticated(): Boolean =
    runCatching { Firebase.auth.currentUser != null }.getOrDefault(false)

  fun startQuickMatch() {
    val useFirebase = _onlineUseFirebase.value && isFirebaseAuthenticated()
    launchSession(
      mode = GameMode.QUICK_MATCH,
      role = RoomRole.CLIENT,
      roomCode = "OTO",
      phase = GamePhase.WAITING_LOBBY,
      initialMessage =
        if (useFirebase) "İnternet üzerinden açık istasyon odası aranıyor..."
        else "Yerel ağda açık istasyon odası taranıyor...",
      useInternetFirebase = useFirebase,
    )
  }

  fun createPrivateRoom() {
    val useFirebase = _onlineUseFirebase.value && isFirebaseAuthenticated()
    val code = Random.nextInt(1000, 10000).toString()
    launchSession(
      mode = GameMode.CREATE_ROOM,
      role = RoomRole.HOST,
      roomCode = code,
      phase = GamePhase.WAITING_LOBBY,
      initialMessage =
        if (useFirebase) "Çevrimiçi Host (#$code) internet odası açılıyor..."
        else "Telefonunuz yerel Host olarak #$code odasını açıyor...",
      useInternetFirebase = useFirebase,
    )
  }

  fun joinPrivateRoom(rawCode: String) {
    val cleanCode = rawCode.filter { it.isDigit() }.take(4)
    if (cleanCode.length != 4) return
    val useFirebase = _onlineUseFirebase.value && isFirebaseAuthenticated()
    launchSession(
      mode = GameMode.JOIN_ROOM,
      role = RoomRole.CLIENT,
      roomCode = cleanCode,
      phase = GamePhase.WAITING_LOBBY,
      initialMessage =
        if (useFirebase) "#$cleanCode kodlu çevrimiçi odaya bağlanılıyor..."
        else "#$cleanCode kodlu Host telefona bağlanılıyor...",
      useInternetFirebase = useFirebase,
    )
  }

  fun startElevatorHub() {
    val useFirebase = _onlineUseFirebase.value && isFirebaseAuthenticated()
    launchSession(
      mode = GameMode.ELEVATOR_HUB,
      role = RoomRole.CLIENT,
      roomCode = "HUB",
      phase = GamePhase.PLAYING,
      initialMessage =
        if (useFirebase) "3D Asansör İstasyonu (DOORS Hub) internet ağına bağlanıyor..."
        else "Yerel Wi-Fi / Hotspot 3D Asansör İstasyonuna bağlanıyor...",
      useInternetFirebase = useFirebase,
      maxPlayers = 15,
    )
  }

  private fun launchSession(
    mode: GameMode,
    role: RoomRole,
    roomCode: String,
    phase: GamePhase,
    initialMessage: String,
    savedStateJson: String? = null,
    useInternetFirebase: Boolean = false,
    maxPlayers: Int = 4,
    skipWaitingLobby: Boolean = false,
    precreatedHostRoom: Boolean = false,
    explicitSeed: Int? = null,
  ) {
    _activeEngine.value?.dispose()
    _activeEngine.value = null
    _engineError.value = null

    val currentSettings = settings.value
    val micActive = mode != GameMode.OFFLINE && _hasMicPermission.value && currentSettings.micEnabled
    _micMuted.value = !micActive
    currentSessionResumed = !savedStateJson.isNullOrBlank()

    val startDeltas = buildMap {
      put("sessionsStarted", 1L)
      if (mode != GameMode.OFFLINE) put("coopGames", 1L)
    }
    val startFlags = buildSet {
      if (currentSettings.graphics.preset == GraphicsQualityPreset.EXTREME_4K) {
        add("flag_4k_session")
      }
      if (
        currentSettings.orientationMode == OrientationFixMode.VIRTUAL_LANDSCAPE_90 ||
          currentSessionVirtualLandscape
      ) {
        add("flag_virtual_landscape")
      }
      if (mode == GameMode.QUICK_MATCH) add("flag_quick_match_join")
      if (mode == GameMode.CREATE_ROOM) add("flag_private_host")
    }
    recordAchievements(deltas = startDeltas, flags = startFlags)

    val selfPlayer =
      PlayerSummary(
        id = "local",
        name = currentSettings.playerName,
        isHost = role != RoomRole.CLIENT,
      )

    _screenState.value =
      ScreenState.SessionActive(
        mode = mode,
        role = role,
        roomCode = roomCode,
        phase = phase,
        connectionMessage = initialMessage,
        isConnected = mode == GameMode.OFFLINE,
        players = listOf(selfPlayer),
        telemetry = GameTelemetry(),
        maxPlayers = maxPlayers,
      )

    val restoredSeed =
      savedStateJson?.let { raw ->
        runCatching { JSONObject(raw).optInt("seed", 0) }.getOrNull()?.takeIf { it > 0 }
      } ?: Random.nextInt(1000, 99999)

    val sessionConfig = NativeSessionConfig(
      mode = mode,
      roomCode = roomCode,
      playerName = currentSettings.playerName,
      seed = explicitSeed ?: restoredSeed,
      micEnabled = micActive,
      hasMicPermission = _hasMicPermission.value,
      sensitivity = currentSettings.lookSensitivity,
      performanceMode = currentSettings.performanceMode ||
        currentSettings.graphics.preset == GraphicsQualityPreset.PERFORMANCE,
      graphics = currentSettings.graphics,
      orientationMode = currentSettings.orientationMode,
      audioMode = currentSettings.audioMode,
      masterVolume = currentSettings.masterVolume,
      vibrationEnabled = currentSettings.vibrationEnabled,
      vibrationIntensity = currentSettings.vibrationIntensity,
      difficulty = currentSettings.difficulty,
      savedStateJson = savedStateJson,
      useInternetFirebase = useInternetFirebase,
      maxPlayers = maxPlayers,
      skipWaitingLobby = skipWaitingLobby,
      precreatedHostRoom = precreatedHostRoom,
      absurdMode = currentSettings.absurdMode,
    )

    val engine =
      try {
        NativeGameEngine(getApplication(), sessionConfig)
      } catch (t: Throwable) {
        _engineError.value =
          "Oyun motoru başlatılamadı: ${t.localizedMessage ?: t::class.java.simpleName}"
        return
      }

    engine.attachCallbacks(
      object : NativeEngineCallbacks {
        override fun onNetworkStatus(
          role: RoomRole,
          roomCode: String,
          connected: Boolean,
          message: String,
          phase: GamePhase,
          players: List<PlayerSummary>,
        ) {
          viewModelScope.launch {
            if (_activeEngine.value !== engine) return@launch
            val cur = _screenState.value as? ScreenState.SessionActive ?: return@launch
            _screenState.value = cur.copy(
              role = role,
              roomCode = roomCode,
              isConnected = connected,
              connectionMessage = message,
              phase = phase,
              players = players.ifEmpty { cur.players },
            )
          }
        }

        override fun onTelemetry(telemetry: GameTelemetry) {
          viewModelScope.launch {
            if (_activeEngine.value !== engine) return@launch
            val cur = _screenState.value as? ScreenState.SessionActive ?: return@launch
            _screenState.value = cur.copy(telemetry = telemetry)
          }
        }

        override fun onSaveCheckpoint(json: String) {
          viewModelScope.launch { settingsRepo.saveSoloRun(json) }
          recordAchievements(deltas = mapOf("checkpointsSaved" to 1L))
        }

        override fun onGameEnded(result: GameResultData) {
          viewModelScope.launch {
            if (_activeEngine.value !== engine) return@launch
            handleGameEnded(result)
          }
        }

        override fun onAchievementMetrics(
          deltas: Map<String, Long>,
          minStats: Map<String, Long>,
          maxStats: Map<String, Long>,
          flags: Set<String>,
        ) {
          recordAchievements(deltas, minStats, maxStats, flags)
        }

        override fun onElevatorMatchLaunch(
          isHost: Boolean,
          roomCode: String,
          seed: Int,
          maxPlayers: Int,
        ) {
          viewModelScope.launch {
            if (_activeEngine.value !== engine) return@launch
            launchSession(
              mode = if (isHost) GameMode.CREATE_ROOM else GameMode.JOIN_ROOM,
              role = if (isHost) RoomRole.HOST else RoomRole.CLIENT,
              roomCode = roomCode,
              phase = GamePhase.PLAYING,
              initialMessage =
                if (isHost) "Asansör Oda #$roomCode başlatılıyor (Dağıtılmış Yük • ${maxPlayers}P)..."
                else "Asansörle Oda #$roomCode görevine iniş yapılıyor...",
              useInternetFirebase = useInternetFirebase,
              maxPlayers = maxPlayers,
              skipWaitingLobby = true,
              precreatedHostRoom = true,
              explicitSeed = seed,
            )
          }
        }

        override fun onEngineError(message: String) {
          viewModelScope.launch {
            if (_activeEngine.value !== engine) return@launch
            _engineError.value = message
          }
        }
      }
    )

    _activeEngine.value = engine
    try {
      engine.start()
    } catch (t: Throwable) {
      runCatching { engine.dispose() }
      if (_activeEngine.value === engine) _activeEngine.value = null
      _engineError.value =
        "Oturum başlatılırken hata oluştu: ${t.localizedMessage ?: t::class.java.simpleName}"
    }
  }

  fun hostStartMatch() {
    _activeEngine.value?.startHostMatch()
  }

  fun toggleMic() {
    val nextMuted = !_micMuted.value
    if (!nextMuted && !_hasMicPermission.value) return
    _micMuted.value = nextMuted
    _activeEngine.value?.setMicSettings(!nextMuted, _hasMicPermission.value)
  }

  fun submitKeypadCode(code: String) {
    _activeEngine.value?.submitKeypadCode(code)
  }

  fun closeKeypad() {
    val cur = _screenState.value
    if (cur is ScreenState.SessionActive) {
      _screenState.value = cur.copy(telemetry = cur.telemetry.copy(keypadOpen = false))
    }
    _activeEngine.value?.setKeypadOpen(false)
  }

  fun leaveSession() {
    _activeEngine.value?.dispose()
    _activeEngine.value = null
    _engineError.value = null
    _screenState.value = ScreenState.Lobby
  }

  fun openTrailerStudio() {
    _activeEngine.value?.dispose()
    _activeEngine.value = null
    _engineError.value = null
    _screenState.value = ScreenState.Trailer
  }

  fun closeTrailerStudio() {
    _screenState.value = ScreenState.Lobby
  }

  fun replayLastMode(mode: GameMode) {
    when (mode) {
      GameMode.OFFLINE -> startOfflineSolo()
      GameMode.QUICK_MATCH -> startQuickMatch()
      GameMode.CREATE_ROOM -> createPrivateRoom()
      GameMode.JOIN_ROOM -> _screenState.value = ScreenState.Lobby
      GameMode.ELEVATOR_HUB -> startElevatorHub()
    }
  }

  private fun handleGameEnded(result: GameResultData) {
    val cur = _screenState.value as? ScreenState.SessionActive
    val mode = cur?.mode ?: result.mode
    if (result.escaped) {
      viewModelScope.launch { settingsRepo.recordEscape(result.elapsedSeconds) }
    }
    if (mode == GameMode.OFFLINE) {
      viewModelScope.launch { settingsRepo.clearSavedSoloRun() }
    }

    val endDeltas = buildMap {
      if (result.escaped) {
        put("escapes", 1L)
        if (mode == GameMode.OFFLINE) put("soloEscapes", 1L) else put("coopEscapes", 1L)
      } else {
        put("deaths", 1L)
      }
    }
    val endMin =
      if (result.escaped && result.elapsedSeconds > 0) mapOf("fastestEscapeSec" to result.elapsedSeconds.toLong())
      else emptyMap()

    val endFlags = buildSet {
      if (result.escaped) {
        if (settings.value.graphics.preset == GraphicsQualityPreset.EXTREME_4K) add("flag_4k_escape")
        if (settings.value.orientationMode == OrientationFixMode.VIRTUAL_LANDSCAPE_90 || currentSessionVirtualLandscape) {
          add("flag_virtual_landscape_escape")
        }
        if (settings.value.activeUsername != null) add("flag_registered_escape")
        if (currentSessionResumed) add("flag_checkpoint_resume")
        if (mode != GameMode.OFFLINE && result.totalPlayers > 1) {
          if (result.survivorsCount >= result.totalPlayers) add("flag_coop_squad_escape")
          else if (result.survivorsCount == 1) add("flag_coop_clutch_solo")
        }
      } else {
        add("flag_first_death")
        if (result.elapsedSeconds in 1..35) add("flag_quick_death")
      }
    }
    recordAchievements(deltas = endDeltas, minStats = endMin, flags = endFlags)

    _activeEngine.value?.dispose()
    _activeEngine.value = null
    _screenState.value = ScreenState.Result(result)
  }

  fun notifyVirtualLandscapeActive(active: Boolean) {
    currentSessionVirtualLandscape = active
    if (active) {
      recordAchievements(flags = setOf("flag_virtual_landscape"))
    }
  }

  private fun recordAchievements(
    deltas: Map<String, Long> = emptyMap(),
    minStats: Map<String, Long> = emptyMap(),
    maxStats: Map<String, Long> = emptyMap(),
    flags: Set<String> = emptySet(),
  ) {
    viewModelScope.launch {
      val newlyUnlocked =
        withContext(Dispatchers.Default) {
          settingsRepo.recordAchievementMetrics(
            deltas = deltas,
            minStats = minStats,
            maxStats = maxStats,
            flags = flags,
          )
        }
      newlyUnlocked.take(5).forEach { def -> achievementToastChannel.trySend(def) }
    }
  }

  override fun onCleared() {
    _activeEngine.value?.dispose()
    _activeEngine.value = null
    super.onCleared()
  }
}
