package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.Backspace
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.model.AudioQualityMode
import com.example.model.GameDifficulty
import com.example.model.GameMode
import com.example.model.GamePhase
import com.example.model.GameResultData
import com.example.model.GraphicsQualityPreset
import com.example.model.GraphicsSettings
import com.example.model.OrientationFixMode
import com.example.model.RoomRole
import com.example.model.ScreenState
import com.example.model.UserSettings
import com.example.ui.theme.AlarmCrimson
import com.example.ui.theme.BioAmber
import com.example.ui.theme.BunkerBorder
import com.example.ui.theme.BunkerSteel
import com.example.ui.theme.ObsidianBunker
import com.example.ui.theme.PhosphorGreen
import com.example.ui.theme.TelemetryMuted

@Composable
fun WaitingLobbyOverlay(
  session: ScreenState.SessionActive,
  micMuted: Boolean,
  onToggleMic: () -> Unit,
  onHostStartMatch: () -> Unit,
  onLeave: () -> Unit,
) {
  Box(
    modifier =
      Modifier.fillMaxSize()
        .background(ObsidianBunker.copy(alpha = 0.92f))
        .statusBarsPadding()
        .navigationBarsPadding()
        .padding(20.dp),
    contentAlignment = Alignment.Center,
  ) {
    Card(
      colors = CardDefaults.cardColors(containerColor = BunkerSteel),
      border = BorderStroke(1.dp, PhosphorGreen.copy(alpha = 0.45f)),
      shape = RoundedCornerShape(16.dp),
      modifier = Modifier.widthIn(max = 500.dp).fillMaxWidth(),
    ) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        // Room Code Header
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column {
            Text(
              text =
                if (session.role == RoomRole.HOST) "GEÇİCİ TELEFON HOST AKTİF"
                else "P2P İSTEMCİ OTURUMU",
              style = MaterialTheme.typography.labelSmall,
              color = if (session.role == RoomRole.HOST) PhosphorGreen else BioAmber,
            )
            Text(
              text =
                if (session.mode == GameMode.QUICK_MATCH) "AÇIK KANAL: ${session.roomCode}"
                else "ODA KODU: ${session.roomCode}",
              style = MaterialTheme.typography.headlineMedium,
              color = MaterialTheme.colorScheme.onSurface,
            )
          }

          IconButton(
            onClick = onToggleMic,
            modifier =
              Modifier.size(48.dp)
                .background(
                  if (micMuted) AlarmCrimson.copy(alpha = 0.2f)
                  else PhosphorGreen.copy(alpha = 0.16f),
                  CircleShape,
                )
                .testTag("lobby_mic_toggle"),
          ) {
            Icon(
              imageVector = if (micMuted) Icons.Default.MicOff else Icons.Default.Mic,
              contentDescription = "Mikrofon Aç/Kapat",
              tint = if (micMuted) AlarmCrimson else PhosphorGreen,
            )
          }
        }

        // Connection status bar
        Surface(
          color = ObsidianBunker,
          shape = RoundedCornerShape(10.dp),
          border = BorderStroke(1.dp, BunkerBorder),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            if (!session.isConnected) {
              CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = BioAmber,
              )
            } else {
              Box(modifier = Modifier.size(10.dp).background(PhosphorGreen, CircleShape))
            }
            Text(
              text = session.connectionMessage,
              style = MaterialTheme.typography.bodyMedium,
              color = if (session.isConnected) PhosphorGreen else BioAmber,
            )
          }
        }

        // Squad List
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            text = "EKİP LİSTESİ (${session.players.size}/${session.maxPlayers})",
            style = MaterialTheme.typography.labelLarge,
            color = TelemetryMuted,
          )
          session.players.forEach { player ->
            Surface(
              color = ObsidianBunker.copy(alpha = 0.7f),
              shape = RoundedCornerShape(10.dp),
              border = BorderStroke(1.dp, BunkerBorder),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                  Icon(
                    imageVector = Icons.Default.Shield,
                    contentDescription = null,
                    tint = if (player.isHost) PhosphorGreen else TelemetryMuted,
                    modifier = Modifier.size(18.dp),
                  )
                  Spacer(Modifier.width(8.dp))
                  Text(
                    text = player.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                  )
                }
                Text(
                  text = if (player.isHost) "HOST" else "OYUNCU",
                  style = MaterialTheme.typography.labelSmall,
                  color = if (player.isHost) PhosphorGreen else TelemetryMuted,
                )
              }
            }
          }
        }

        // Start / Leave Buttons
        if (session.role == RoomRole.HOST) {
          Button(
            onClick = onHostStartMatch,
            enabled = session.isConnected,
            colors =
              ButtonDefaults.buttonColors(
                containerColor = PhosphorGreen,
                contentColor = ObsidianBunker,
              ),
            modifier = Modifier.fillMaxWidth().height(52.dp).testTag("start_match_button"),
          ) {
            Icon(Icons.Default.PlayArrow, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("GÖREVİ BAŞLAT", style = MaterialTheme.typography.labelLarge)
          }
        } else {
          Text(
            text = "Host telefonu görevi başlattığında istasyona aktarılacaksınız...",
            style = MaterialTheme.typography.bodyMedium,
            color = TelemetryMuted,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
          )
        }

        OutlinedButton(
          onClick = onLeave,
          border = BorderStroke(1.dp, AlarmCrimson.copy(alpha = 0.6f)),
          modifier = Modifier.fillMaxWidth().height(48.dp).testTag("leave_lobby_button"),
        ) {
          Icon(
            Icons.AutoMirrored.Filled.ExitToApp,
            contentDescription = null,
            tint = AlarmCrimson,
          )
          Spacer(Modifier.width(8.dp))
          Text("ODADAN AYRIL", color = AlarmCrimson)
        }
      }
    }
  }
}

@Composable
fun InGameTopOverlay(
  session: ScreenState.SessionActive,
  settings: UserSettings,
  micMuted: Boolean,
  onToggleMic: () -> Unit,
  onSensitivityChange: (Float) -> Unit,
  onMicDefaultChange: (Boolean) -> Unit,
  onOrientationModeChange: (OrientationFixMode) -> Unit,
  onPerformanceModeChange: (Boolean) -> Unit,
  onAudioModeChange: (AudioQualityMode) -> Unit,
  onMasterVolumeChange: (Float) -> Unit,
  onVibrationChange: (Boolean) -> Unit,
  onVibrationIntensityChange: (Float) -> Unit,
  onDifficultyChange: (GameDifficulty) -> Unit,
  onSelectGraphicsPreset: (GraphicsQualityPreset) -> Unit,
  onUpdateGraphics: (GraphicsSettings) -> Unit,
  onSaveProgress: () -> Unit,
  onSaveAndLeave: () -> Unit,
  onLeave: () -> Unit,
) {
  var showLeaveConfirm by remember { mutableStateOf(false) }
  var showSettingsDialog by remember { mutableStateOf(false) }
  var showAchievementsDialog by remember { mutableStateOf(false) }
  var justSaved by remember { mutableStateOf(false) }

  LaunchedEffect(justSaved) {
    if (justSaved) {
      delay(2000L)
      justSaved = false
    }
  }

  Row(
    modifier =
      Modifier.fillMaxWidth()
        .statusBarsPadding()
        .padding(horizontal = 12.dp, vertical = 8.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    // Left Room/Mode Pill + Room Location
    Surface(
      color = ObsidianBunker.copy(alpha = 0.72f),
      shape = RoundedCornerShape(8.dp),
      border = BorderStroke(1.dp, BunkerBorder),
    ) {
      Row(
        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(
          text =
            when (session.mode) {
              GameMode.OFFLINE -> "ÇEVRİMDIŞI"
              GameMode.ELEVATOR_HUB -> "ASANSÖR HUB"
              else -> "ODA #${session.roomCode}"
            },
          style = MaterialTheme.typography.labelSmall,
          color = PhosphorGreen,
        )
        Text(
          text = "• ${session.telemetry.currentRoomName}",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurface,
        )
      }
    }

    // Right Quick Controls (Save in Offline, Mic in Online, & Exit)
    Row(
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      if (session.mode == GameMode.OFFLINE) {
        Surface(
          onClick = {
            onSaveProgress()
            justSaved = true
          },
          color =
            if (justSaved) PhosphorGreen.copy(alpha = 0.22f)
            else ObsidianBunker.copy(alpha = 0.78f),
          shape = RoundedCornerShape(24.dp),
          border =
            BorderStroke(
              1.dp,
              if (justSaved) PhosphorGreen else BioAmber.copy(alpha = 0.72f),
            ),
          modifier = Modifier.height(48.dp).testTag("hud_save_button"),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Icon(
              imageVector = Icons.Default.Save,
              contentDescription = "Oyunu Kaydet",
              tint = if (justSaved) PhosphorGreen else BioAmber,
              modifier = Modifier.size(18.dp),
            )
            Text(
              text = if (justSaved) "KAYDEDİLDİ" else "KAYDET",
              style = MaterialTheme.typography.labelSmall,
              color = if (justSaved) PhosphorGreen else BioAmber,
            )
          }
        }
      } else {
        Surface(
          color = ObsidianBunker.copy(alpha = 0.75f),
          shape = CircleShape,
          border =
            BorderStroke(
              1.dp,
              if (micMuted) AlarmCrimson.copy(alpha = 0.6f) else PhosphorGreen.copy(alpha = 0.6f),
            ),
        ) {
          IconButton(
            onClick = onToggleMic,
            modifier = Modifier.size(48.dp).testTag("hud_mic_toggle"),
          ) {
            Icon(
              imageVector = if (micMuted) Icons.Default.MicOff else Icons.Default.Mic,
              contentDescription = "Mikrofon",
              tint = if (micMuted) AlarmCrimson else PhosphorGreen,
            )
          }
        }
      }

      Surface(
        color = ObsidianBunker.copy(alpha = 0.75f),
        shape = CircleShape,
        border = BorderStroke(1.dp, BioAmber.copy(alpha = 0.65f)),
      ) {
        IconButton(
          onClick = { showAchievementsDialog = true },
          modifier = Modifier.size(48.dp).testTag("hud_achievements_button"),
        ) {
          Icon(
            imageVector = Icons.Default.EmojiEvents,
            contentDescription = "Başarımlar",
            tint = BioAmber,
          )
        }
      }

      Surface(
        color = ObsidianBunker.copy(alpha = 0.75f),
        shape = CircleShape,
        border = BorderStroke(1.dp, BunkerBorder),
      ) {
        IconButton(
          onClick = { showSettingsDialog = true },
          modifier = Modifier.size(48.dp).testTag("hud_settings_button"),
        ) {
          Icon(
            imageVector = Icons.Default.Settings,
            contentDescription = "Görüntü ve Kontrol Ayarları",
            tint = PhosphorGreen,
          )
        }
      }

      Surface(
        color = ObsidianBunker.copy(alpha = 0.75f),
        shape = CircleShape,
        border = BorderStroke(1.dp, BunkerBorder),
      ) {
        IconButton(
          onClick = { showLeaveConfirm = true },
          modifier = Modifier.size(48.dp).testTag("hud_exit_button"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Filled.ExitToApp,
            contentDescription = "Oyundan Çık",
            tint = AlarmCrimson,
          )
        }
      }
    }
  }

  if (showLeaveConfirm) {
    BackHandler { showLeaveConfirm = false }
    Box(
      modifier =
        Modifier.fillMaxSize()
          .background(Color.Black.copy(alpha = 0.72f))
          .clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = { showLeaveConfirm = false },
          ),
      contentAlignment = Alignment.Center,
    ) {
      Card(
        colors = CardDefaults.cardColors(containerColor = BunkerSteel),
        border = BorderStroke(1.2.dp, AlarmCrimson.copy(alpha = 0.65f)),
        shape = RoundedCornerShape(16.dp),
        modifier =
          Modifier.padding(24.dp)
            .widthIn(max = 460.dp)
            .fillMaxWidth()
            .clickable(
              interactionSource = remember { MutableInteractionSource() },
              indication = null,
              onClick = {},
            ),
      ) {
        Column(
          modifier = Modifier.padding(20.dp),
          verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
          Text("GÖREVDEN AYRIL", style = MaterialTheme.typography.titleMedium, color = AlarmCrimson)
          Text(
            text =
              when {
                session.mode == GameMode.OFFLINE ->
                  "İlerlemen otomatik olarak kaydedilip ana menüye dönülecektir."
                session.mode == GameMode.ELEVATOR_HUB ->
                  "Asansör İstasyonundan çıkıp ana menüye dönmek istiyor musunuz?"
                session.role == RoomRole.HOST ->
                  "Host olduğunuz için çıkarsanız bu geçici oda kapanacaktır. Emin misiniz?"
                else ->
                  "Karantina İstasyonu oturumundan çıkmak istediğinize emin misiniz?"
              },
            style = MaterialTheme.typography.bodyMedium,
          )
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            TextButton(onClick = { showLeaveConfirm = false }) {
              Text("DEVAM ET", color = PhosphorGreen)
            }
            Spacer(Modifier.width(8.dp))
            TextButton(
              onClick = {
                showLeaveConfirm = false
                if (session.mode == GameMode.OFFLINE) {
                  onSaveAndLeave()
                } else {
                  onLeave()
                }
              }
            ) {
              Text(
                text = if (session.mode == GameMode.OFFLINE) "KAYDET VE ÇIK" else "ÇIKIŞ YAP",
                color = AlarmCrimson,
              )
            }
          }
        }
      }
    }
  }

  if (showSettingsDialog) {
    BunkerSettingsDialog(
      settings = settings,
      onSensitivityChange = onSensitivityChange,
      onMicDefaultChange = onMicDefaultChange,
      onOrientationModeChange = onOrientationModeChange,
      onPerformanceModeChange = onPerformanceModeChange,
      onAudioModeChange = onAudioModeChange,
      onMasterVolumeChange = onMasterVolumeChange,
      onVibrationChange = onVibrationChange,
      onVibrationIntensityChange = onVibrationIntensityChange,
      onDifficultyChange = onDifficultyChange,
      onSelectGraphicsPreset = onSelectGraphicsPreset,
      onUpdateGraphics = onUpdateGraphics,
      onDismiss = { showSettingsDialog = false },
    )
  }

  if (showAchievementsDialog) {
    AchievementsOverlay(
      stats = settings.achievementStats,
      unlockedMap = settings.unlockedAchievements,
      onDismiss = { showAchievementsDialog = false },
    )
  }
}

@Composable
fun EvacuationKeypadDialog(
  discoveredDigits: List<String>,
  onSubmitCode: (String) -> Unit,
  onDismiss: () -> Unit,
) {
  var entered by remember { mutableStateOf("") }
  BackHandler(onBack = onDismiss)

  Box(
    modifier =
      Modifier.fillMaxSize()
        .background(Color.Black.copy(alpha = 0.74f))
        .clickable(
          interactionSource = remember { MutableInteractionSource() },
          indication = null,
          onClick = onDismiss,
        ),
    contentAlignment = Alignment.Center,
  ) {
    Card(
      colors = CardDefaults.cardColors(containerColor = BunkerSteel),
      border = BorderStroke(1.2.dp, BioAmber.copy(alpha = 0.65f)),
      shape = RoundedCornerShape(16.dp),
      modifier =
        Modifier.padding(20.dp)
          .widthIn(max = 360.dp)
          .fillMaxWidth()
          .clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = {},
          ),
    ) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Default.Lock, contentDescription = null, tint = BioAmber)
          Spacer(Modifier.width(8.dp))
          Text("TAHLİYE KİLİDİ ŞİFRESİ", style = MaterialTheme.typography.titleMedium, color = BioAmber)
        }

        Text(
          text = "Bulunan İpuçları: ${discoveredDigits.joinToString(" - ")}",
          style = MaterialTheme.typography.labelLarge,
          color = PhosphorGreen,
        )

        // 4-slot code readout
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          for (i in 0 until 4) {
            val ch = entered.getOrNull(i)?.toString() ?: "_"
            Box(
              modifier =
                Modifier.size(48.dp)
                  .background(ObsidianBunker, RoundedCornerShape(8.dp))
                  .border(
                    1.dp,
                    if (i < entered.length) PhosphorGreen else BunkerBorder,
                    RoundedCornerShape(8.dp),
                  ),
              contentAlignment = Alignment.Center,
            ) {
              Text(
                text = ch,
                style = MaterialTheme.typography.headlineMedium,
                color = PhosphorGreen,
              )
            }
          }
        }

        // Numeric grid 1-9, clear, 0, submit
        val rows = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              row.forEach { digit ->
                Button(
                  onClick = { if (entered.length < 4) entered += digit },
                  colors = ButtonDefaults.buttonColors(containerColor = ObsidianBunker),
                  modifier = Modifier.size(60.dp, 48.dp),
                ) {
                  Text(digit, style = MaterialTheme.typography.titleMedium, color = Color.White)
                }
              }
            }
          }
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
              onClick = { if (entered.isNotEmpty()) entered = entered.dropLast(1) },
              modifier = Modifier.size(60.dp, 48.dp),
            ) {
              Icon(Icons.Default.Backspace, contentDescription = "Sil", tint = AlarmCrimson)
            }
            Button(
              onClick = { if (entered.length < 4) entered += "0" },
              colors = ButtonDefaults.buttonColors(containerColor = ObsidianBunker),
              modifier = Modifier.size(60.dp, 48.dp),
            ) {
              Text("0", style = MaterialTheme.typography.titleMedium, color = Color.White)
            }
            Button(
              onClick = {
                if (entered.length == 4) {
                  onSubmitCode(entered)
                }
              },
              enabled = entered.length == 4,
              colors =
                ButtonDefaults.buttonColors(
                  containerColor = PhosphorGreen,
                  contentColor = ObsidianBunker,
                ),
              modifier = Modifier.size(60.dp, 48.dp),
            ) {
              Text("OK", fontWeight = FontWeight.Bold)
            }
          }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
          TextButton(onClick = onDismiss) { Text("KAPAT", color = TelemetryMuted) }
        }
      }
    }
  }
}

@Composable
fun GameResultScreen(
  result: GameResultData,
  onReplay: () -> Unit,
  onBackToMenu: () -> Unit,
) {
  val accent = if (result.escaped) PhosphorGreen else AlarmCrimson

  Box(
    modifier =
      Modifier.fillMaxSize()
        .background(ObsidianBunker)
        .statusBarsPadding()
        .navigationBarsPadding()
        .padding(20.dp),
    contentAlignment = Alignment.Center,
  ) {
    Card(
      colors = CardDefaults.cardColors(containerColor = BunkerSteel),
      border = BorderStroke(1.5.dp, accent.copy(alpha = 0.6f)),
      shape = RoundedCornerShape(16.dp),
      modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth(),
    ) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        Icon(
          imageVector = if (result.escaped) Icons.Default.CheckCircle else Icons.Default.Warning,
          contentDescription = null,
          tint = accent,
          modifier = Modifier.size(56.dp),
        )
        Text(
          text = if (result.escaped) "TAHLİYE BAŞARILI" else "SİNYAL KESİLDİ",
          style = MaterialTheme.typography.displayLarge,
          color = accent,
          textAlign = TextAlign.Center,
        )
        Text(
          text = result.reason,
          style = MaterialTheme.typography.bodyLarge,
          color = MaterialTheme.colorScheme.onSurface,
          textAlign = TextAlign.Center,
        )

        Surface(
          color = ObsidianBunker,
          shape = RoundedCornerShape(12.dp),
          border = BorderStroke(1.dp, BunkerBorder),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            ResultStatRow("Süre", "${result.elapsedSeconds} saniye")
            ResultStatRow("Takılan Sigorta", "${result.fusesInstalled} / 3")
            ResultStatRow("Hayatta Kalan", "${result.survivorsCount} / ${result.totalPlayers}")
          }
        }

        if (result.mode != GameMode.JOIN_ROOM) {
          Button(
            onClick = onReplay,
            colors =
              ButtonDefaults.buttonColors(
                containerColor = accent,
                contentColor = ObsidianBunker,
              ),
            modifier = Modifier.fillMaxWidth().height(50.dp).testTag("replay_button"),
          ) {
            Icon(Icons.Default.Refresh, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("TEKRAR DENE", style = MaterialTheme.typography.labelLarge)
          }
        }

        OutlinedButton(
          onClick = onBackToMenu,
          border = BorderStroke(1.dp, BunkerBorder),
          modifier = Modifier.fillMaxWidth().height(48.dp).testTag("back_to_lobby_button"),
        ) {
          Text("ANA MENÜYE DÖN")
        }
      }
    }
  }
}

@Composable
private fun ResultStatRow(label: String, value: String) {
  Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
    Text(label, style = MaterialTheme.typography.bodyMedium, color = TelemetryMuted)
    Text(value, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
  }
}
