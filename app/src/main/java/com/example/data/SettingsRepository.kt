package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.AchievementCatalog
import com.example.model.AchievementDef
import com.example.model.AudioQualityMode
import com.example.model.GameDifficulty
import com.example.model.GraphicsQualityPreset
import com.example.model.GraphicsSettings
import com.example.model.OrientationFixMode
import com.example.model.SavedRunSummary
import com.example.model.UserSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

private val Context.dataStore by preferencesDataStore(name = "frekans0_settings")

sealed interface AuthResult {
  data class Success(val username: String) : AuthResult
  data class Error(val message: String) : AuthResult
}

class SettingsRepository(private val context: Context) {

  private val achievementMutex = Mutex()

  private object Keys {
    val PLAYER_NAME = stringPreferencesKey("player_name")
    val LOOK_SENSITIVITY = floatPreferencesKey("look_sensitivity")
    val MIC_ENABLED = booleanPreferencesKey("mic_enabled")
    val BEST_ESCAPE_SECONDS = intPreferencesKey("best_escape_seconds")
    val ESCAPE_COUNT = intPreferencesKey("escape_count")
    val SAVED_SOLO_JSON = stringPreferencesKey("saved_solo_json")
    val ACTIVE_USERNAME = stringPreferencesKey("active_username")
    val IS_GUEST = booleanPreferencesKey("is_guest")
    val ACCOUNTS_JSON = stringPreferencesKey("accounts_json")
    val GRAPHICS_JSON = stringPreferencesKey("graphics_json")
    val ORIENTATION_MODE = stringPreferencesKey("orientation_mode")
    val PERFORMANCE_MODE = booleanPreferencesKey("performance_mode")
    val AUDIO_MODE = stringPreferencesKey("audio_mode")
    val MASTER_VOLUME = floatPreferencesKey("master_volume")
    val VIBRATION_ENABLED = booleanPreferencesKey("vibration_enabled")
    val VIBRATION_INTENSITY = floatPreferencesKey("vibration_intensity")
    val DIFFICULTY = stringPreferencesKey("difficulty")
    val GUEST_ACHIEVEMENT_STATS_JSON = stringPreferencesKey("guest_achievement_stats_json")
    val GUEST_UNLOCKED_ACHIEVEMENTS_JSON = stringPreferencesKey("guest_unlocked_achievements_json")
    val ABSURD_MODE = booleanPreferencesKey("absurd_mode")
  }

  private val usernamePattern = Regex("^[\\p{L}0-9_.-]{3,16}$")

  val settingsFlow: Flow<UserSettings> =
    context.dataStore.data.map { prefs ->
      val activeKey = prefs[Keys.ACTIVE_USERNAME]?.takeIf { it.isNotBlank() }
      val isGuest = prefs[Keys.IS_GUEST] ?: false
      val accounts = parseAccounts(prefs[Keys.ACCOUNTS_JSON])
      val accountObj = activeKey?.let { accounts.optJSONObject(it) }

      val resolvedUsername = accountObj?.optString("username")?.takeIf { it.isNotBlank() }
      val savedJson =
        if (accountObj != null) {
          accountObj.optString("savedRunJson", "").takeIf { it.isNotBlank() }
        } else {
          prefs[Keys.SAVED_SOLO_JSON]?.takeIf { it.isNotBlank() }
        }

      val escapeCount =
        if (accountObj != null) accountObj.optInt("escapeCount", 0)
        else (prefs[Keys.ESCAPE_COUNT] ?: 0)

      val bestEscape =
        if (accountObj != null) accountObj.optInt("bestEscapeSeconds", 0)
        else (prefs[Keys.BEST_ESCAPE_SECONDS] ?: 0)

      val playerName =
        resolvedUsername ?: (prefs[Keys.PLAYER_NAME]?.takeIf { it.isNotBlank() } ?: "Operatör-1")

      val achStatsRaw =
        if (accountObj != null) accountObj.optString("achievementStats", "")
        else prefs[Keys.GUEST_ACHIEVEMENT_STATS_JSON].orEmpty()
      val achStats = parseLongMap(achStatsRaw).toMutableMap()
      if (escapeCount > 0 && (achStats["escapes"] ?: 0L) < escapeCount.toLong()) {
        achStats["escapes"] = escapeCount.toLong()
      }
      if (bestEscape > 0) {
        val curFast = achStats["fastestEscapeSec"] ?: 0L
        if (curFast <= 0L || bestEscape.toLong() < curFast) {
          achStats["fastestEscapeSec"] = bestEscape.toLong()
        }
      }

      val unlockedRaw =
        if (accountObj != null) accountObj.optString("unlockedAchievements", "")
        else prefs[Keys.GUEST_UNLOCKED_ACHIEVEMENTS_JSON].orEmpty()
      val unlocked = parseLongMap(unlockedRaw)

      UserSettings(
        authLoaded = true,
        activeUsername = resolvedUsername,
        isGuest = isGuest && resolvedUsername == null,
        playerName = playerName,
        lookSensitivity = prefs[Keys.LOOK_SENSITIVITY] ?: 1.0f,
        micEnabled = prefs[Keys.MIC_ENABLED] ?: true,
        performanceMode = prefs[Keys.PERFORMANCE_MODE] ?: false,
        audioMode = AudioQualityMode.fromName(prefs[Keys.AUDIO_MODE]),
        masterVolume = (prefs[Keys.MASTER_VOLUME] ?: 1.0f).coerceIn(0f, 1f),
        vibrationEnabled = prefs[Keys.VIBRATION_ENABLED] ?: true,
        vibrationIntensity = (prefs[Keys.VIBRATION_INTENSITY] ?: 1.0f).coerceIn(0.25f, 1.5f),
        difficulty = GameDifficulty.fromName(prefs[Keys.DIFFICULTY]),
        bestEscapeSeconds = bestEscape,
        escapeCount = escapeCount,
        savedRunJson = savedJson,
        savedRun = savedJson?.let(::parseSavedRunSummary),
        graphics = parseGraphicsSettings(prefs[Keys.GRAPHICS_JSON]),
        orientationMode = OrientationFixMode.fromName(prefs[Keys.ORIENTATION_MODE]),
        achievementStats = achStats,
        unlockedAchievements = unlocked,
        absurdMode = prefs[Keys.ABSURD_MODE] ?: false,
      )
    }

  suspend fun register(
    rawUsername: String,
    password: String,
    confirmPassword: String,
  ): AuthResult {
    val display = rawUsername.trim()
    if (!usernamePattern.matches(display)) {
      return AuthResult.Error("Kullanıcı adı 3-16 karakter olmalı (harf, rakam, _ veya -).")
    }
    if (password.length < 4) {
      return AuthResult.Error("Şifre en az 4 karakter olmalıdır.")
    }
    if (password != confirmPassword) {
      return AuthResult.Error("Şifreler birbiriyle eşleşmiyor.")
    }

    val key = display.lowercase()
    var conflict = false
    val salt = AuthCrypto.generateSalt()
    val hash = AuthCrypto.hashPassword(password, salt)

    context.dataStore.edit { prefs ->
      val accounts = parseAccounts(prefs[Keys.ACCOUNTS_JSON])
      if (accounts.has(key)) {
        conflict = true
        return@edit
      }
      val record =
        JSONObject().apply {
          put("username", display)
          put("salt", salt)
          put("hash", hash)
          put("escapeCount", 0)
          put("bestEscapeSeconds", 0)
          put("savedRunJson", "")
        }
      accounts.put(key, record)
      prefs[Keys.ACCOUNTS_JSON] = accounts.toString()
      prefs[Keys.ACTIVE_USERNAME] = key
      prefs[Keys.IS_GUEST] = false
      prefs[Keys.PLAYER_NAME] = display
    }

    return if (conflict) {
      AuthResult.Error("Bu kullanıcı adı zaten kayıtlı. Giriş yapmayı dene.")
    } else {
      AuthResult.Success(display)
    }
  }

  suspend fun login(rawUsername: String, password: String): AuthResult {
    val key = rawUsername.trim().lowercase()
    if (key.isEmpty() || password.isEmpty()) {
      return AuthResult.Error("Kullanıcı adı ve şifre boş bırakılamaz.")
    }

    var matchedDisplay: String? = null
    context.dataStore.edit { prefs ->
      val accounts = parseAccounts(prefs[Keys.ACCOUNTS_JSON])
      val record = accounts.optJSONObject(key) ?: return@edit
      val salt = record.optString("salt", "")
      val expectedHash = record.optString("hash", "")
      if (AuthCrypto.verifyPassword(password, salt, expectedHash)) {
        val display = record.optString("username", rawUsername.trim())
        matchedDisplay = display
        prefs[Keys.ACTIVE_USERNAME] = key
        prefs[Keys.IS_GUEST] = false
        prefs[Keys.PLAYER_NAME] = display
      }
    }

    val username = matchedDisplay
    return if (username != null) {
      AuthResult.Success(username)
    } else {
      AuthResult.Error("Kullanıcı adı veya şifre hatalı.")
    }
  }

  suspend fun continueAsGuest() {
    context.dataStore.edit { prefs ->
      prefs.remove(Keys.ACTIVE_USERNAME)
      prefs[Keys.IS_GUEST] = true
    }
  }

  suspend fun logout() {
    context.dataStore.edit { prefs ->
      prefs.remove(Keys.ACTIVE_USERNAME)
      prefs[Keys.IS_GUEST] = false
    }
  }

  suspend fun updatePlayerName(name: String) {
    val clean = name.trim().take(16).ifEmpty { "Operatör-1" }
    context.dataStore.edit { it[Keys.PLAYER_NAME] = clean }
  }

  suspend fun updateLookSensitivity(value: Float) {
    context.dataStore.edit { it[Keys.LOOK_SENSITIVITY] = value.coerceIn(0.4f, 2.2f) }
  }

  suspend fun updateMicEnabled(enabled: Boolean) {
    context.dataStore.edit { it[Keys.MIC_ENABLED] = enabled }
  }

  suspend fun updateOrientationMode(mode: OrientationFixMode) {
    context.dataStore.edit { it[Keys.ORIENTATION_MODE] = mode.name }
  }

  suspend fun updateAudioMode(mode: AudioQualityMode) {
    context.dataStore.edit { it[Keys.AUDIO_MODE] = mode.name }
  }

  suspend fun updateMasterVolume(volume: Float) {
    context.dataStore.edit { it[Keys.MASTER_VOLUME] = volume.coerceIn(0f, 1f) }
  }

  suspend fun updateVibrationEnabled(enabled: Boolean) {
    context.dataStore.edit { it[Keys.VIBRATION_ENABLED] = enabled }
  }

  suspend fun updateVibrationIntensity(intensity: Float) {
    context.dataStore.edit { it[Keys.VIBRATION_INTENSITY] = intensity.coerceIn(0.25f, 1.5f) }
  }

  suspend fun updateDifficulty(difficulty: GameDifficulty) {
    context.dataStore.edit { it[Keys.DIFFICULTY] = difficulty.name }
  }

  suspend fun updateAbsurdMode(enabled: Boolean) {
    context.dataStore.edit { it[Keys.ABSURD_MODE] = enabled }
  }

  suspend fun setPerformanceMode(enabled: Boolean, graphics: GraphicsSettings) {
    val sanitized = sanitizeGraphics(graphics)
    context.dataStore.edit { prefs ->
      prefs[Keys.PERFORMANCE_MODE] = enabled
      if (enabled) {
        prefs[Keys.AUDIO_MODE] = AudioQualityMode.LIGHT.name
        prefs[Keys.MASTER_VOLUME] = 0.55f
        prefs[Keys.VIBRATION_ENABLED] = false
      } else {
        prefs[Keys.AUDIO_MODE] = AudioQualityMode.FULL.name
        prefs[Keys.MASTER_VOLUME] = 1.0f
        prefs[Keys.VIBRATION_ENABLED] = true
      }
      prefs[Keys.GRAPHICS_JSON] = encodeGraphics(sanitized)
    }
  }

  private fun sanitizeGraphics(graphics: GraphicsSettings): GraphicsSettings =
    graphics.copy(
      resolutionScale = graphics.resolutionScale.coerceIn(0.50f, 2.50f),
      shadowResolution = graphics.shadowResolution.coerceIn(0, 4096),
      anisotropy = graphics.anisotropy.coerceIn(1, 16),
      exposure = graphics.exposure.coerceIn(0.85f, 1.75f),
      maxFps = if (graphics.maxFps in listOf(30, 60, 120)) graphics.maxFps else 60,
    )

  private fun encodeGraphics(sanitized: GraphicsSettings): String =
    JSONObject().apply {
      put("preset", sanitized.preset.name)
      put("resolutionScale", sanitized.resolutionScale.toDouble())
      put("shadowResolution", sanitized.shadowResolution)
      put("anisotropy", sanitized.anisotropy)
      put("bloomEnabled", sanitized.bloomEnabled)
      put("volumetricBeamEnabled", sanitized.volumetricBeamEnabled)
      put("reflectionsEnabled", sanitized.reflectionsEnabled)
      put("sharpenAndChromaticEnabled", sanitized.sharpenAndChromaticEnabled)
      put("filmGrainEnabled", sanitized.filmGrainEnabled)
      put("exposure", sanitized.exposure.toDouble())
      put("maxFps", sanitized.maxFps)
      put("showFpsCounter", sanitized.showFpsCounter)
    }.toString()

  suspend fun updateGraphicsSettings(graphics: GraphicsSettings) {
    val sanitized = sanitizeGraphics(graphics)
    val encoded = encodeGraphics(sanitized)
    context.dataStore.edit { prefs ->
      prefs[Keys.GRAPHICS_JSON] = encoded
      if (sanitized.preset != GraphicsQualityPreset.PERFORMANCE) {
        prefs[Keys.PERFORMANCE_MODE] = false
      } else {
        prefs[Keys.PERFORMANCE_MODE] = true
      }
    }
  }

  suspend fun saveSoloRun(json: String) {
    if (json.isBlank()) return
    context.dataStore.edit { prefs ->
      updateActiveAccountOrGuest(
        prefs = prefs,
        onAccount = { acc -> acc.put("savedRunJson", json) },
        onGuest = { prefs[Keys.SAVED_SOLO_JSON] = json },
      )
    }
  }

  suspend fun clearSavedSoloRun() {
    context.dataStore.edit { prefs ->
      updateActiveAccountOrGuest(
        prefs = prefs,
        onAccount = { acc -> acc.put("savedRunJson", "") },
        onGuest = { prefs.remove(Keys.SAVED_SOLO_JSON) },
      )
    }
  }

  suspend fun recordEscape(elapsedSeconds: Int) {
    context.dataStore.edit { prefs ->
      updateActiveAccountOrGuest(
        prefs = prefs,
        onAccount = { acc ->
          val currentCount = acc.optInt("escapeCount", 0)
          acc.put("escapeCount", currentCount + 1)
          val prevBest = acc.optInt("bestEscapeSeconds", 0)
          if (prevBest == 0 || elapsedSeconds < prevBest) {
            acc.put("bestEscapeSeconds", elapsedSeconds)
          }
        },
        onGuest = {
          val currentCount = prefs[Keys.ESCAPE_COUNT] ?: 0
          prefs[Keys.ESCAPE_COUNT] = currentCount + 1
          val prevBest = prefs[Keys.BEST_ESCAPE_SECONDS] ?: 0
          if (prevBest == 0 || elapsedSeconds < prevBest) {
            prefs[Keys.BEST_ESCAPE_SECONDS] = elapsedSeconds
          }
        },
      )
    }
  }

  suspend fun recordAchievementMetrics(
    deltas: Map<String, Long>,
    minStats: Map<String, Long> = emptyMap(),
    maxStats: Map<String, Long> = emptyMap(),
    flags: Set<String> = emptySet(),
  ): List<AchievementDef> =
    achievementMutex.withLock {
      if (deltas.isEmpty() && minStats.isEmpty() && maxStats.isEmpty() && flags.isEmpty()) {
        return@withLock emptyList()
      }
      var newlyUnlocked = emptyList<AchievementDef>()
      context.dataStore.edit { prefs ->
        var statsRaw = ""
        var unlockedRaw = ""
        var existingEscapes = 0L
        var existingFastest = 0L

        val activeKey = prefs[Keys.ACTIVE_USERNAME]?.takeIf { it.isNotBlank() }
        val accounts = if (activeKey != null) parseAccounts(prefs[Keys.ACCOUNTS_JSON]) else null
        val accObj = if (activeKey != null) accounts?.optJSONObject(activeKey) else null

        if (accObj != null) {
          statsRaw = accObj.optString("achievementStats", "")
          unlockedRaw = accObj.optString("unlockedAchievements", "")
          existingEscapes = accObj.optInt("escapeCount", 0).toLong()
          existingFastest = accObj.optInt("bestEscapeSeconds", 0).toLong()
        } else {
          statsRaw = prefs[Keys.GUEST_ACHIEVEMENT_STATS_JSON].orEmpty()
          unlockedRaw = prefs[Keys.GUEST_UNLOCKED_ACHIEVEMENTS_JSON].orEmpty()
          existingEscapes = (prefs[Keys.ESCAPE_COUNT] ?: 0).toLong()
          existingFastest = (prefs[Keys.BEST_ESCAPE_SECONDS] ?: 0).toLong()
        }

        val stats = parseLongMap(statsRaw).toMutableMap()
        val unlocked = parseLongMap(unlockedRaw).toMutableMap()

        if (existingEscapes > 0L && (stats["escapes"] ?: 0L) < existingEscapes) {
          stats["escapes"] = existingEscapes
        }
        if (existingFastest > 0L) {
          val cur = stats["fastestEscapeSec"] ?: 0L
          if (cur <= 0L || existingFastest < cur) {
            stats["fastestEscapeSec"] = existingFastest
          }
        }

        deltas.forEach { (k, d) ->
          if (d > 0L) {
            stats[k] = (stats[k] ?: 0L) + d
          }
        }
        minStats.forEach { (k, v) ->
          if (v > 0L) {
            val cur = stats[k] ?: 0L
            if (cur <= 0L || v < cur) {
              stats[k] = v
            }
          }
        }
        maxStats.forEach { (k, v) ->
          if (v > 0L) {
            val cur = stats[k] ?: 0L
            if (v > cur) {
              stats[k] = v
            }
          }
        }
        flags.forEach { f ->
          if (f.isNotBlank()) {
            stats[f] = 1L
          }
        }

        val unlockedNow = AchievementCatalog.evaluateNewUnlocks(stats, unlocked)
        if (unlockedNow.isNotEmpty()) {
          val nowMs = System.currentTimeMillis()
          unlockedNow.forEach { def -> unlocked[def.id] = nowMs }
          newlyUnlocked = unlockedNow
        }

        val statsJson = encodeLongMap(stats)
        val unlockedJson = encodeLongMap(unlocked)
        if (accObj != null && activeKey != null && accounts != null) {
          accObj.put("achievementStats", statsJson)
          accObj.put("unlockedAchievements", unlockedJson)
          accounts.put(activeKey, accObj)
          prefs[Keys.ACCOUNTS_JSON] = accounts.toString()
        } else {
          prefs[Keys.GUEST_ACHIEVEMENT_STATS_JSON] = statsJson
          prefs[Keys.GUEST_UNLOCKED_ACHIEVEMENTS_JSON] = unlockedJson
        }
      }
      newlyUnlocked
    }

  private inline fun updateActiveAccountOrGuest(
    prefs: MutablePreferences,
    onAccount: (JSONObject) -> Unit,
    onGuest: () -> Unit,
  ) {
    val activeKey = prefs[Keys.ACTIVE_USERNAME]?.takeIf { it.isNotBlank() }
    if (activeKey != null) {
      val accounts = parseAccounts(prefs[Keys.ACCOUNTS_JSON])
      val acc = accounts.optJSONObject(activeKey)
      if (acc != null) {
        onAccount(acc)
        accounts.put(activeKey, acc)
        prefs[Keys.ACCOUNTS_JSON] = accounts.toString()
        return
      }
    }
    onGuest()
  }

  private fun parseAccounts(raw: String?): JSONObject {
    if (raw.isNullOrBlank()) return JSONObject()
    return runCatching { JSONObject(raw) }.getOrElse { JSONObject() }
  }

  private fun parseSavedRunSummary(json: String): SavedRunSummary? =
    runCatching {
      val obj = JSONObject(json)
      val player = obj.optJSONObject("player")
      SavedRunSummary(
        roomName = obj.optString("roomName", "Ana Karantina Holü"),
        fusesInstalled = obj.optInt("fusesInstalled", 0).coerceIn(0, 3),
        elapsedSeconds = obj.optInt("elapsedSeconds", 0).coerceAtLeast(0),
        healthPct = (player?.optInt("health", 100) ?: 100).coerceIn(0, 100),
        savedAtMs = obj.optLong("savedAtMs", 0L),
      )
    }.getOrNull()

  private fun parseGraphicsSettings(raw: String?): GraphicsSettings {
    if (raw.isNullOrBlank()) return GraphicsSettings()
    return runCatching {
      val obj = JSONObject(raw)
      val preset = GraphicsQualityPreset.fromName(obj.optString("preset"))
      GraphicsSettings(
        preset = preset,
        resolutionScale = obj.optDouble("resolutionScale", 1.00).toFloat().coerceIn(0.50f, 2.50f),
        shadowResolution = obj.optInt("shadowResolution", 1024).coerceIn(0, 4096),
        anisotropy = obj.optInt("anisotropy", 4).coerceIn(1, 16),
        bloomEnabled = obj.optBoolean("bloomEnabled", true),
        volumetricBeamEnabled = obj.optBoolean("volumetricBeamEnabled", true),
        reflectionsEnabled = obj.optBoolean("reflectionsEnabled", true),
        sharpenAndChromaticEnabled = obj.optBoolean("sharpenAndChromaticEnabled", false),
        filmGrainEnabled = obj.optBoolean("filmGrainEnabled", true),
        exposure = obj.optDouble("exposure", 1.28).toFloat().coerceIn(0.85f, 1.75f),
        maxFps = obj.optInt("maxFps", 60).let { if (it in listOf(30, 60, 120)) it else 60 },
        showFpsCounter = obj.optBoolean("showFpsCounter", true),
      )
    }.getOrElse { GraphicsSettings() }
  }

  private fun parseLongMap(raw: String): Map<String, Long> {
    if (raw.isBlank()) return emptyMap()
    return runCatching {
      val obj = JSONObject(raw)
      val out = HashMap<String, Long>(obj.length())
      val keys = obj.keys()
      while (keys.hasNext()) {
        val k = keys.next()
        out[k] = obj.optLong(k, 0L)
      }
      out
    }.getOrElse { emptyMap() }
  }

  private fun encodeLongMap(map: Map<String, Long>): String {
    if (map.isEmpty()) return "{}"
    val obj = JSONObject()
    map.forEach { (k, v) -> obj.put(k, v) }
    return obj.toString()
  }
}
