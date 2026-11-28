package com.example.viewmodel

import android.app.Application
import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AuthResult
import com.example.data.SettingsRepository
import com.example.model.AchievementDef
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import kotlin.random.Random

class GameViewModel(application: Application) : AndroidViewModel(application) {

  private val settingsRepo = SettingsRepository(application)

  val settings: StateFlow<UserSettings> =
    settingsRepo.settingsFlow.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5_000),
      initialValue = UserSettings(),
    )

  private val _screenState = MutableStateFlow<ScreenState>(ScreenState.Lobby)
  val screenState: StateFlow<ScreenState> = _screenState.asStateFlow()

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

  private val _jsCommandChannel = Channel<String>(Channel.BUFFERED)
  val jsCommands = _jsCommandChannel.receiveAsFlow()

  private val _activeAchievementToast = MutableStateFlow<AchievementDef?>(null)
  val activeAchievementToast: StateFlow<AchievementDef?> = _activeAchievementToast.asStateFlow()

  private val achievementToastChannel = Channel<AchievementDef>(Channel.UNLIMITED)

  private var engineReady = false
  private var pendingConfigJson: String? = null
  private var currentSessionResumed = false
  private var currentSessionVirtualLandscape = false

  init {
    viewModelScope.launch {
      for (ach in achievementToastChannel) {
        _activeAchievementToast.value = ach
        triggerHaptic("pickup")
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
      if (result is AuthResult.Error) {
        _authError.value = result.message
      }
      _authBusy.value = false
    }
  }

  fun register(username: String, password: String, confirmPassword: String) {
    if (_authBusy.value) return
    _authBusy.value = true
    _authError.value = null
    viewModelScope.launch {
      val result =
        withContext(Dispatchers.Default) {
          settingsRepo.register(username, password, confirmPassword)
        }
      if (result is AuthResult.Error) {
        _authError.value = result.message
      }
      _authBusy.value = false
    }
  }

  fun continueAsGuest() {
    _authError.value = null
    viewModelScope.launch { settingsRepo.continueAsGuest() }
  }

  fun logout() {
    _authError.value = null
    viewModelScope.launch { settingsRepo.logout() }
  }

  fun updateMicPermission(granted: Boolean) {
    _hasMicPermission.value = granted
  }

  fun updatePlayerName(name: String) {
    viewModelScope.launch { settingsRepo.updatePlayerName(name) }
  }

  fun updateLookSensitivity(value: Float) {
    viewModelScope.launch {
      settingsRepo.updateLookSensitivity(value)
      if (engineReady) {
        _jsCommandChannel.trySend("window.FrekansApp && window.FrekansApp.setSensitivity(${value});")
      }
    }
  }

  fun updateMicDefault(enabled: Boolean) {
    viewModelScope.launch { settingsRepo.updateMicEnabled(enabled) }
  }

  fun updateOrientationMode(mode: OrientationFixMode) {
    viewModelScope.launch {
      settingsRepo.updateOrientationMode(mode)
      if (engineReady) {
        val quoted = JSONObject.quote(mode.name)
        _jsCommandChannel.trySend("window.FrekansApp && window.FrekansApp.setOrientationMode($quoted);")
      }
    }
  }

  fun applyGraphicsPreset(preset: GraphicsQualityPreset) {
    val currentShowFps = settings.value.graphics.showFpsCounter
    updateGraphicsSettings(GraphicsSettings.forPreset(preset, showFps = currentShowFps))
  }

  fun updateGraphicsSettings(graphics: GraphicsSettings) {
    viewModelScope.launch {
      settingsRepo.updateGraphicsSettings(graphics)
      if (engineReady) {
        val gfxJson = graphicsToJson(graphics).toString()
        _jsCommandChannel.trySend("window.FrekansApp && window.FrekansApp.setGraphics($gfxJson);")
      }
    }
  }

  private fun graphicsToJson(graphics: GraphicsSettings): JSONObject =
    JSONObject().apply {
      put("preset", graphics.preset.name)
      put("resolutionScale", graphics.resolutionScale.toDouble())
      put("shadowResolution", graphics.shadowResolution)
      put("anisotropy", graphics.anisotropy)
      put("bloomEnabled", graphics.bloomEnabled)
      put("volumetricBeamEnabled", graphics.volumetricBeamEnabled)
      put("reflectionsEnabled", graphics.reflectionsEnabled)
      put("sharpenAndChromaticEnabled", graphics.sharpenAndChromaticEnabled)
      put("filmGrainEnabled", graphics.filmGrainEnabled)
      put("exposure", graphics.exposure.toDouble())
      put("maxFps", graphics.maxFps)
      put("showFpsCounter", graphics.showFpsCounter)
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
    if (engineReady) {
      _jsCommandChannel.trySend("window.FrekansApp && window.FrekansApp.saveNow(false);")
    }
  }

  fun saveAndLeaveSession() {
    val cur = _screenState.value as? ScreenState.SessionActive
    if (cur != null && cur.mode == GameMode.OFFLINE && cur.telemetry.alive && engineReady) {
      _jsCommandChannel.trySend("window.FrekansApp && window.FrekansApp.saveNow(true);")
      viewModelScope.launch {
        delay(180L)
        leaveSession()
      }
    } else {
      leaveSession()
    }
  }

  fun startQuickMatch() {
    launchSession(
      mode = GameMode.QUICK_MATCH,
      role = RoomRole.CLIENT,
      roomCode = "OTO",
      phase = GamePhase.WAITING_LOBBY,
      initialMessage = "Açık P2P kanalları taranıyor (01-12)...",
    )
  }

  fun createPrivateRoom() {
    val code = Random.nextInt(1000, 10000).toString()
    launchSession(
      mode = GameMode.CREATE_ROOM,
      role = RoomRole.HOST,
      roomCode = code,
      phase = GamePhase.WAITING_LOBBY,
      initialMessage = "Telefonunuz geçici Host olarak #$code odasını açıyor...",
    )
  }

  fun joinPrivateRoom(rawCode: String) {
    val cleanCode = rawCode.filter { it.isDigit() }.take(4)
    if (cleanCode.length != 4) return
    launchSession(
      mode = GameMode.JOIN_ROOM,
      role = RoomRole.CLIENT,
      roomCode = cleanCode,
      phase = GamePhase.WAITING_LOBBY,
      initialMessage = "#$cleanCode kodlu Host telefona bağlanılıyor...",
    )
  }

  private fun launchSession(
    mode: GameMode,
    role: RoomRole,
    roomCode: String,
    phase: GamePhase,
    initialMessage: String,
    savedStateJson: String? = null,
  ) {
    _engineError.value = null
    val currentSettings = settings.value
    val micActive =
      mode != GameMode.OFFLINE && _hasMicPermission.value && currentSettings.micEnabled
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
      )

    val config =
      JSONObject().apply {
        put("mode", mode.name)
        put("roomCode", roomCode)
        put("playerName", currentSettings.playerName)
        put("sensitivity", currentSettings.lookSensitivity.toDouble())
        put("micEnabled", micActive)
        put("graphics", graphicsToJson(currentSettings.graphics))
        put("orientationMode", currentSettings.orientationMode.name)
        if (!savedStateJson.isNullOrBlank()) {
          runCatching { put("savedState", JSONObject(savedStateJson)) }
        }
      }
    val jsonStr = config.toString()
    if (engineReady) {
      _jsCommandChannel.trySend("window.FrekansApp && window.FrekansApp.initSession($jsonStr);")
    } else {
      pendingConfigJson = jsonStr
    }
  }

  fun hostStartMatch() {
    _jsCommandChannel.trySend("window.FrekansApp && window.FrekansApp.hostStartMatch();")
  }

  fun toggleMic() {
    val nextMuted = !_micMuted.value
    if (!nextMuted && !_hasMicPermission.value) return
    _micMuted.value = nextMuted
    _jsCommandChannel.trySend(
      "window.FrekansApp && window.FrekansApp.setMicEnabled(${!nextMuted});"
    )
  }

  fun submitKeypadCode(code: String) {
    val escaped = JSONObject.quote(code)
    _jsCommandChannel.trySend("window.FrekansApp && window.FrekansApp.submitKeypadCode($escaped);")
  }

  fun closeKeypad() {
    val cur = _screenState.value
    if (cur is ScreenState.SessionActive) {
      _screenState.value = cur.copy(telemetry = cur.telemetry.copy(keypadOpen = false))
    }
    _jsCommandChannel.trySend("window.FrekansApp && window.FrekansApp.closeKeypad();")
  }

  fun leaveSession() {
    _jsCommandChannel.trySend("window.FrekansApp && window.FrekansApp.destroySession();")
    pendingConfigJson = null
    _engineError.value = null
    engineReady = false
    _screenState.value = ScreenState.Lobby
  }

  fun onWebViewDisposed() {
    engineReady = false
  }

  fun replayLastMode(mode: GameMode) {
    when (mode) {
      GameMode.OFFLINE -> startOfflineSolo()
      GameMode.QUICK_MATCH -> startQuickMatch()
      GameMode.CREATE_ROOM -> createPrivateRoom()
      GameMode.JOIN_ROOM -> _screenState.value = ScreenState.Lobby
    }
  }

  // --- Called from WebView JS Bridge on Main Thread ---

  fun onJsEngineReady() {
    engineReady = true
    _engineError.value = null
    pendingConfigJson?.let { cfg ->
      pendingConfigJson = null
      _jsCommandChannel.trySend("window.FrekansApp && window.FrekansApp.initSession($cfg);")
    }
  }

  fun onJsEngineError(message: String) {
    _engineError.value = message
  }

  fun onJsSessionStatus(jsonStr: String) {
    val cur = _screenState.value as? ScreenState.SessionActive ?: return
    runCatching {
      val obj = JSONObject(jsonStr)
      val roleStr = obj.optString("role", cur.role.name)
      val role = RoomRole.entries.firstOrNull { it.name == roleStr } ?: cur.role
      val roomCode = obj.optString("roomCode", cur.roomCode)
      val connected = obj.optBoolean("connected", cur.isConnected)
      val message = obj.optString("message", cur.connectionMessage)
      val phaseStr = obj.optString("phase", cur.phase.name)
      val phase = GamePhase.entries.firstOrNull { it.name == phaseStr } ?: cur.phase

      val playersArr = obj.optJSONArray("players") ?: JSONArray()
      val players = buildList {
        for (i in 0 until playersArr.length()) {
          val p = playersArr.optJSONObject(i) ?: continue
          add(
            PlayerSummary(
              id = p.optString("id"),
              name = p.optString("name", "Oyuncu"),
              isHost = p.optBoolean("isHost", false),
              alive = p.optBoolean("alive", true),
              sanity = p.optInt("sanity", 100),
              isSpeaking = p.optBoolean("isSpeaking", false),
            )
          )
        }
      }

      _screenState.value =
        cur.copy(
          role = role,
          roomCode = roomCode,
          isConnected = connected,
          connectionMessage = message,
          phase = phase,
          players = players.ifEmpty { cur.players },
        )
    }
  }

  fun onJsTelemetry(jsonStr: String) {
    val cur = _screenState.value as? ScreenState.SessionActive ?: return
    runCatching {
      val obj = JSONObject(jsonStr)
      val digitsArr = obj.optJSONArray("discoveredDigits")
      val digits =
        if (digitsArr != null && digitsArr.length() == 4) {
          List(4) { idx -> digitsArr.optString(idx, "?") }
        } else {
          cur.telemetry.discoveredDigits
        }

      val nextTelemetry =
        cur.telemetry.copy(
          sanity = obj.optInt("sanity", cur.telemetry.sanity),
          battery = obj.optInt("battery", cur.telemetry.battery),
          flashlightOn = obj.optBoolean("flashlightOn", cur.telemetry.flashlightOn),
          crouching = obj.optBoolean("crouching", cur.telemetry.crouching),
          fusesCarried = obj.optInt("fusesCarried", cur.telemetry.fusesCarried),
          fusesInstalled = obj.optInt("fusesInstalled", cur.telemetry.fusesInstalled),
          discoveredDigits = digits,
          monsterDistance = obj.optDouble("monsterDistance", 99.0).toFloat(),
          monsterState = obj.optString("monsterState", cur.telemetry.monsterState),
          micLevel = obj.optDouble("micLevel", 0.0).toFloat(),
          isMimicking = obj.optBoolean("isMimicking", false),
          mimicSpeakerName = obj.optString("mimicSpeakerName", ""),
          interactPrompt = obj.optString("interactPrompt", ""),
          statusBanner = obj.optString("statusBanner", ""),
          elapsedSeconds = obj.optInt("elapsedSeconds", cur.telemetry.elapsedSeconds),
          inSafeZone = obj.optBoolean("inSafeZone", cur.telemetry.inSafeZone),
          currentRoomName = obj.optString("currentRoomName", cur.telemetry.currentRoomName),
          keypadOpen = obj.optBoolean("keypadOpen", cur.telemetry.keypadOpen),
          alive = obj.optBoolean("alive", cur.telemetry.alive),
        )
      _screenState.value = cur.copy(telemetry = nextTelemetry)
    }
  }

  fun onJsGameEnded(jsonStr: String) {
    val cur = _screenState.value as? ScreenState.SessionActive ?: return
    runCatching {
      val obj = JSONObject(jsonStr)
      val escaped = obj.optBoolean("escaped", false)
      val reason = obj.optString("reason", if (escaped) "Tahliye tamamlandı!" else "Yankı-01 sizi yakaladı.")
      val elapsed = obj.optInt("elapsedSeconds", cur.telemetry.elapsedSeconds)
      val fuses = obj.optInt("fusesInstalled", cur.telemetry.fusesInstalled)
      val survivors = obj.optInt("survivorsCount", if (escaped) 1 else 0)
      val total = obj.optInt("totalPlayers", cur.players.size)

      if (escaped) {
        viewModelScope.launch { settingsRepo.recordEscape(elapsed) }
      }
      if (cur.mode == GameMode.OFFLINE) {
        viewModelScope.launch { settingsRepo.clearSavedSoloRun() }
      }

      val endDeltas = buildMap {
        if (escaped) {
          put("escapes", 1L)
          if (cur.mode == GameMode.OFFLINE) put("soloEscapes", 1L) else put("coopEscapes", 1L)
        } else {
          put("deaths", 1L)
        }
      }
      val endMin =
        if (escaped && elapsed > 0) mapOf("fastestEscapeSec" to elapsed.toLong()) else emptyMap()
      val endFlags = buildSet {
        if (escaped) {
          if (settings.value.graphics.preset == GraphicsQualityPreset.EXTREME_4K) {
            add("flag_4k_escape")
          }
          if (
            settings.value.orientationMode == OrientationFixMode.VIRTUAL_LANDSCAPE_90 ||
              currentSessionVirtualLandscape
          ) {
            add("flag_virtual_landscape_escape")
          }
          if (settings.value.activeUsername != null) {
            add("flag_registered_escape")
          }
          if (currentSessionResumed) {
            add("flag_checkpoint_resume")
          }
          if (cur.mode != GameMode.OFFLINE && total > 1) {
            if (survivors >= total) add("flag_coop_squad_escape")
            else if (survivors == 1) add("flag_coop_clutch_solo")
          }
        } else {
          add("flag_first_death")
          if (elapsed in 1..35) add("flag_quick_death")
        }
      }
      recordAchievements(deltas = endDeltas, minStats = endMin, flags = endFlags)

      _screenState.value =
        ScreenState.Result(
          GameResultData(
            escaped = escaped,
            reason = reason,
            elapsedSeconds = elapsed,
            fusesInstalled = fuses,
            survivorsCount = survivors,
            totalPlayers = total,
            mode = cur.mode,
          )
        )
    }
  }

  fun onJsSaveState(jsonStr: String) {
    viewModelScope.launch { settingsRepo.saveSoloRun(jsonStr) }
    recordAchievements(deltas = mapOf("checkpointsSaved" to 1L))
  }

  fun notifyVirtualLandscapeActive(active: Boolean) {
    currentSessionVirtualLandscape = active
    if (active) {
      recordAchievements(flags = setOf("flag_virtual_landscape"))
    }
  }

  fun onJsAchievementMetrics(jsonStr: String) {
    runCatching {
      val obj = JSONObject(jsonStr)
      val deltasObj = obj.optJSONObject("deltas")
      val minObj = obj.optJSONObject("minStats")
      val maxObj = obj.optJSONObject("maxStats")
      val flagsArr = obj.optJSONArray("flags")

      val deltas = HashMap<String, Long>()
      deltasObj?.keys()?.forEach { k ->
        val v = deltasObj.optLong(k, 0L)
        if (v > 0L) deltas[k] = v
      }

      val minStats = HashMap<String, Long>()
      minObj?.keys()?.forEach { k ->
        val v = minObj.optLong(k, 0L)
        if (v > 0L) minStats[k] = v
      }

      val maxStats = HashMap<String, Long>()
      maxObj?.keys()?.forEach { k ->
        val v = maxObj.optLong(k, 0L)
        if (v > 0L) maxStats[k] = v
      }

      val flags = HashSet<String>()
      if (flagsArr != null) {
        for (i in 0 until flagsArr.length()) {
          val f = flagsArr.optString(i, "")
          if (f.isNotBlank()) flags.add(f)
        }
      }

      recordAchievements(deltas = deltas, minStats = minStats, maxStats = maxStats, flags = flags)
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

  fun triggerHaptic(type: String) {
    val context = getApplication<Application>()
    val vibrator =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val mgr = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
        mgr?.defaultVibrator
      } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
      } ?: return

    if (!vibrator.hasVibrator()) return

    val effect =
      when (type) {
        "jumpscare" ->
          VibrationEffect.createWaveform(longArrayOf(0, 140, 50, 220), intArrayOf(0, 255, 0, 255), -1)
        "heartbeat" ->
          VibrationEffect.createOneShot(45, 110)
        "pickup" ->
          VibrationEffect.createOneShot(25, 150)
        else ->
          VibrationEffect.createOneShot(30, 120)
      }
    vibrator.vibrate(effect)
  }
}
