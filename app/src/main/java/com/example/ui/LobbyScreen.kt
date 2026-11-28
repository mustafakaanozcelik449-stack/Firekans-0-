package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.AchievementCatalog
import com.example.model.GraphicsQualityPreset
import com.example.model.GraphicsSettings
import com.example.model.OrientationFixMode
import com.example.model.SavedRunSummary
import com.example.model.UserSettings
import com.example.ui.theme.AlarmCrimson
import com.example.ui.theme.BioAmber
import com.example.ui.theme.BunkerBorder
import com.example.ui.theme.BunkerSteel
import com.example.ui.theme.ObsidianBunker
import com.example.ui.theme.PhosphorGreen
import com.example.ui.theme.TelemetryMuted

@Composable
fun LobbyScreen(
  settings: UserSettings,
  hasMicPermission: Boolean,
  onRequestMicPermission: () -> Unit,
  onPlayerNameChange: (String) -> Unit,
  onSensitivityChange: (Float) -> Unit,
  onMicDefaultChange: (Boolean) -> Unit,
  onOrientationModeChange: (OrientationFixMode) -> Unit,
  onSelectGraphicsPreset: (GraphicsQualityPreset) -> Unit,
  onUpdateGraphics: (GraphicsSettings) -> Unit,
  onResumeSaved: () -> Unit,
  onDeleteSaved: () -> Unit,
  onLogout: () -> Unit,
  onStartOffline: () -> Unit,
  onStartQuickMatch: () -> Unit,
  onCreateRoom: () -> Unit,
  onJoinRoom: (String) -> Unit,
) {
  var roomCodeInput by remember { mutableStateOf("") }
  var showGuideDialog by remember { mutableStateOf(false) }
  var showSettingsDialog by remember { mutableStateOf(false) }
  var showAchievementsDialog by remember { mutableStateOf(false) }
  var nameDraft by remember(settings.playerName) { mutableStateOf(settings.playerName) }
  val totalAchievements = remember { AchievementCatalog.totalCount }
  val unlockedAchievementsCount = settings.unlockedAchievements.size

  val infiniteTransition = rememberInfiniteTransition(label = "vhsPulse")
  val recAlpha by
    infiniteTransition.animateFloat(
      initialValue = 1f,
      targetValue = 0.25f,
      animationSpec =
        infiniteRepeatable(
          animation = tween(900, easing = LinearEasing),
          repeatMode = RepeatMode.Reverse,
        ),
      label = "recDot",
    )

  Box(modifier = Modifier.fillMaxSize().background(ObsidianBunker)) {
    Image(
      painter = painterResource(id = R.drawable.img_lobby_station),
      contentDescription = "Karantina İstasyonu Koridoru",
      modifier = Modifier.fillMaxSize().alpha(0.34f),
      contentScale = ContentScale.Crop,
    )

    Canvas(modifier = Modifier.fillMaxSize()) {
      drawRect(
        brush =
          Brush.horizontalGradient(
            colors =
              listOf(
                ObsidianBunker.copy(alpha = 0.90f),
                ObsidianBunker.copy(alpha = 0.65f),
                ObsidianBunker.copy(alpha = 0.92f),
              )
          )
      )
      var y = 0f
      while (y < size.height) {
        drawLine(
          color = Color.Black.copy(alpha = 0.24f),
          start = Offset(0f, y),
          end = Offset(size.width, y),
          strokeWidth = 1.5f,
        )
        y += 6f
      }
    }

    BoxWithConstraints(
      modifier =
        Modifier.fillMaxSize()
          .statusBarsPadding()
          .navigationBarsPadding()
          .padding(horizontal = 20.dp, vertical = 12.dp)
    ) {
      val isWide = maxWidth >= 580.dp

      if (isWide) {
        // Landscape 2-column tactical VHS layout
        Row(
          modifier = Modifier.fillMaxSize(),
          horizontalArrangement = Arrangement.spacedBy(18.dp),
        ) {
          // Left Column: Brand Hero, Station Preview Card, Operator & Mic, Guide/Settings
          Column(
            modifier =
              Modifier.weight(0.45f)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.SpaceBetween,
          ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                  Box(
                    modifier =
                      Modifier.size(9.dp)
                        .alpha(recAlpha)
                        .background(AlarmCrimson, shape = CircleShape)
                  )
                  Spacer(Modifier.width(7.dp))
                  Text(
                    text = "REC ● BÖLÜM 01",
                    style = MaterialTheme.typography.labelSmall,
                    color = AlarmCrimson,
                  )
                }
                if (settings.escapeCount > 0) {
                  Surface(
                    color = BunkerSteel.copy(alpha = 0.88f),
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, PhosphorGreen.copy(alpha = 0.45f)),
                  ) {
                    Text(
                      text = "KAÇIŞ: ${settings.escapeCount} • ${settings.bestEscapeSeconds}sn",
                      style = MaterialTheme.typography.labelSmall,
                      color = PhosphorGreen,
                      modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                  }
                }
              }

              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                  imageVector = Icons.Default.GraphicEq,
                  contentDescription = null,
                  tint = PhosphorGreen,
                  modifier = Modifier.size(28.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                  text = "FREKANS-0: YANKI",
                  style = MaterialTheme.typography.headlineMedium,
                  fontWeight = FontWeight.Bold,
                  color = MaterialTheme.colorScheme.onBackground,
                )
              }

              Text(
                text = "Karantina İstasyonu • 3D yakınlık sesli sohbet, akıl sağlığı ve Skinwalker AI",
                style = MaterialTheme.typography.bodyMedium,
                color = TelemetryMuted,
              )

              // Framed Station Thumbnail
              Box(
                modifier =
                  Modifier.fillMaxWidth()
                    .height(92.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .border(1.dp, PhosphorGreen.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
              ) {
                Image(
                  painter = painterResource(id = R.drawable.img_lobby_station),
                  contentDescription = "Bölüm 1: Karantina İstasyonu",
                  contentScale = ContentScale.Crop,
                  modifier = Modifier.fillMaxSize(),
                )
                Surface(
                  color = ObsidianBunker.copy(alpha = 0.78f),
                  shape = RoundedCornerShape(4.dp),
                  modifier = Modifier.align(Alignment.BottomStart).padding(8.dp),
                ) {
                  Text(
                    text = "SEKTÖR 01: KARANTİNA İSTASYONU",
                    style = MaterialTheme.typography.labelSmall,
                    color = PhosphorGreen,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                  )
                }
              }

              // Operator Name / Signed-in Account & Mic Row
              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                if (settings.activeUsername != null) {
                  Surface(
                    color = BunkerSteel.copy(alpha = 0.9f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, PhosphorGreen.copy(alpha = 0.55f)),
                    modifier = Modifier.weight(1f).height(54.dp).testTag("active_account_badge"),
                  ) {
                    Row(
                      modifier = Modifier.padding(start = 10.dp, end = 4.dp),
                      verticalAlignment = Alignment.CenterVertically,
                    ) {
                      Icon(
                        imageVector = Icons.Default.Person,
                        contentDescription = null,
                        tint = PhosphorGreen,
                        modifier = Modifier.size(20.dp),
                      )
                      Spacer(Modifier.width(8.dp))
                      Column(modifier = Modifier.weight(1f)) {
                        Text(
                          text = "HESAP",
                          style = MaterialTheme.typography.labelSmall,
                          color = TelemetryMuted,
                        )
                        Text(
                          text = settings.activeUsername,
                          style = MaterialTheme.typography.titleSmall,
                          fontWeight = FontWeight.Bold,
                          color = PhosphorGreen,
                          maxLines = 1,
                          overflow = TextOverflow.Ellipsis,
                        )
                      }
                      IconButton(
                        onClick = onLogout,
                        modifier = Modifier.size(48.dp).testTag("logout_button"),
                      ) {
                        Icon(
                          imageVector = Icons.AutoMirrored.Filled.ExitToApp,
                          contentDescription = "Hesaptan Çıkış Yap",
                          tint = AlarmCrimson,
                        )
                      }
                    }
                  }
                } else {
                  OutlinedTextField(
                    value = nameDraft,
                    onValueChange = {
                      nameDraft = it.take(16)
                      onPlayerNameChange(nameDraft)
                    },
                    label = { Text("Misafir Adı") },
                    leadingIcon = {
                      Icon(Icons.Default.Person, contentDescription = null, tint = PhosphorGreen)
                    },
                    trailingIcon = {
                      IconButton(
                        onClick = onLogout,
                        modifier = Modifier.size(48.dp).testTag("logout_button"),
                      ) {
                        Icon(
                          imageVector = Icons.AutoMirrored.Filled.ExitToApp,
                          contentDescription = "Giriş Ekranına Dön",
                          tint = BioAmber,
                        )
                      }
                    },
                    singleLine = true,
                    colors =
                      OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = PhosphorGreen,
                        unfocusedBorderColor = BunkerBorder,
                        focusedLabelColor = PhosphorGreen,
                      ),
                    modifier = Modifier.weight(1f).testTag("operator_name_input"),
                  )
                }

                Surface(
                  color =
                    if (hasMicPermission) PhosphorGreen.copy(alpha = 0.14f)
                    else BioAmber.copy(alpha = 0.16f),
                  shape = RoundedCornerShape(10.dp),
                  border =
                    BorderStroke(
                      1.dp,
                      if (hasMicPermission) PhosphorGreen.copy(alpha = 0.6f)
                      else BioAmber.copy(alpha = 0.7f),
                    ),
                  modifier =
                    Modifier.height(54.dp)
                      .clickable { if (!hasMicPermission) onRequestMicPermission() }
                      .testTag("mic_permission_badge"),
                ) {
                  Row(
                    modifier = Modifier.padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Icon(
                      imageVector =
                        if (hasMicPermission) Icons.Default.Mic else Icons.Default.MicOff,
                      contentDescription = "Mikrofon Durumu",
                      tint = if (hasMicPermission) PhosphorGreen else BioAmber,
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                      text = if (hasMicPermission) "MİK" else "İZİN",
                      style = MaterialTheme.typography.labelSmall,
                      color = if (hasMicPermission) PhosphorGreen else BioAmber,
                    )
                  }
                }
              }
            }

            Column(
              modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              OutlinedButton(
                onClick = { showAchievementsDialog = true },
                border = BorderStroke(1.dp, BioAmber.copy(alpha = 0.65f)),
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("achievements_button"),
              ) {
                Icon(
                  Icons.Default.EmojiEvents,
                  contentDescription = null,
                  tint = BioAmber,
                  modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                  text = "Başarımlar ($unlockedAchievementsCount/$totalAchievements)",
                  color = BioAmber,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }

              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                OutlinedButton(
                  onClick = { showGuideDialog = true },
                  border = BorderStroke(1.dp, BunkerBorder),
                  modifier = Modifier.weight(1f).height(48.dp).testTag("how_to_play_button"),
                ) {
                  Icon(
                    Icons.AutoMirrored.Filled.HelpOutline,
                    contentDescription = null,
                    tint = PhosphorGreen,
                    modifier = Modifier.size(18.dp),
                  )
                  Spacer(Modifier.width(5.dp))
                  Text("Rehber", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }

                OutlinedButton(
                  onClick = { showSettingsDialog = true },
                  border = BorderStroke(1.dp, BunkerBorder),
                  modifier = Modifier.weight(1f).height(48.dp).testTag("settings_button"),
                ) {
                  Icon(
                    Icons.Default.Settings,
                    contentDescription = null,
                    tint = BioAmber,
                    modifier = Modifier.size(18.dp),
                  )
                  Spacer(Modifier.width(5.dp))
                  Text("Ayarlar", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
              }
            }
          }

          // Right Column: Saved Solo Checkpoint + 4 Mode Cards
          Column(
            modifier =
              Modifier.weight(0.55f)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            settings.savedRun?.let { saved ->
              SavedRunCard(
                saved = saved,
                onResume = onResumeSaved,
                onDelete = onDeleteSaved,
              )
            }

            ModeActionCard(
              title = "ÇEVRİMDIŞI TEK OYUNCULU",
              subtitle =
                if (settings.savedRun != null)
                  "Yeni bir tek oyunculu görev başlat (mevcut kaydın yerine geçer)."
                else "İnternet gerektirmez. 3 sigortayı topla, kodu çöz ve tek başına kaç.",
              badge = "İNTERNETSİZ",
              accentColor = PhosphorGreen,
              icon = Icons.Default.WifiOff,
              testTag = "offline_solo_button",
              onClick = onStartOffline,
            )

            ModeActionCard(
              title = "RASTGELE EŞLEŞME (HIZLI OYUN)",
              subtitle = "Açık P2P kanallarını tarar; bulursa katılır, bulamazsa geçici Host olur.",
              badge = "SUNUCUSUZ P2P",
              accentColor = BioAmber,
              icon = Icons.Default.Public,
              testTag = "quick_match_button",
              onClick = onStartQuickMatch,
            )

            ModeActionCard(
              title = "ARKADAŞLARLA ODA KUR (HOST)",
              subtitle = "4 haneli kod üretir. Maç boyunca telefonun geçici sunucu olur.",
              badge = "4 HANELİ KOD",
              accentColor = PhosphorGreen,
              icon = Icons.Default.AddCircleOutline,
              testTag = "create_room_button",
              onClick = onCreateRoom,
            )

            JoinCodeCard(
              roomCodeInput = roomCodeInput,
              onCodeChange = { roomCodeInput = it },
              onJoinRoom = onJoinRoom,
            )
          }
        }
      } else {
        // Fallback Portrait Stack
        Column(
          modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Text(
            text = "FREKANS-0: YANKI",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
          )
          settings.savedRun?.let { saved ->
            SavedRunCard(
              saved = saved,
              onResume = onResumeSaved,
              onDelete = onDeleteSaved,
            )
          }
          ModeActionCard(
            title = "ÇEVRİMDIŞI TEK OYUNCULU",
            subtitle = "İnternetsiz tek başına kaç.",
            badge = "İNTERNETSİZ",
            accentColor = PhosphorGreen,
            icon = Icons.Default.WifiOff,
            testTag = "offline_solo_button",
            onClick = onStartOffline,
          )
          ModeActionCard(
            title = "RASTGELE EŞLEŞME",
            subtitle = "Sunucusuz açık P2P havuzu.",
            badge = "P2P",
            accentColor = BioAmber,
            icon = Icons.Default.Public,
            testTag = "quick_match_button",
            onClick = onStartQuickMatch,
          )
          ModeActionCard(
            title = "ODA KUR (HOST)",
            subtitle = "4 haneli arkadaş odası aç.",
            badge = "HOST",
            accentColor = PhosphorGreen,
            icon = Icons.Default.AddCircleOutline,
            testTag = "create_room_button",
            onClick = onCreateRoom,
          )
          JoinCodeCard(
            roomCodeInput = roomCodeInput,
            onCodeChange = { roomCodeInput = it },
            onJoinRoom = onJoinRoom,
          )
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            OutlinedButton(
              onClick = { showAchievementsDialog = true },
              border = BorderStroke(1.dp, BioAmber.copy(alpha = 0.65f)),
              modifier = Modifier.weight(1f).height(48.dp),
            ) {
              Icon(Icons.Default.EmojiEvents, contentDescription = null, tint = BioAmber, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(4.dp))
              Text("Başarımlar ($unlockedAchievementsCount)", color = BioAmber, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            OutlinedButton(
              onClick = { showSettingsDialog = true },
              border = BorderStroke(1.dp, BunkerBorder),
              modifier = Modifier.height(48.dp),
            ) {
              Icon(Icons.Default.Settings, contentDescription = null, tint = PhosphorGreen, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(4.dp))
              Text("Ayarlar", maxLines = 1)
            }
          }
        }
      }
    }
  }

  if (showGuideDialog) {
    BackHandler { showGuideDialog = false }
    Box(
      modifier =
        Modifier.fillMaxSize()
          .background(Color.Black.copy(alpha = 0.74f))
          .clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = { showGuideDialog = false },
          ),
      contentAlignment = Alignment.Center,
    ) {
      Card(
        colors = CardDefaults.cardColors(containerColor = BunkerSteel),
        border = BorderStroke(1.2.dp, BunkerBorder),
        shape = RoundedCornerShape(16.dp),
        modifier =
          Modifier.padding(20.dp)
            .widthIn(max = 560.dp)
            .heightIn(max = 420.dp)
            .fillMaxWidth()
            .clickable(
              interactionSource = remember { MutableInteractionSource() },
              indication = null,
              onClick = {},
            ),
      ) {
        Column(
          modifier = Modifier.padding(18.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Text(
            text = "KARANTİNA İSTASYONU REHBERİ",
            style = MaterialTheme.typography.titleMedium,
            color = PhosphorGreen,
          )
          Column(
            modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text(
              "1. GÖREV & KARTLAR: Seviye-1 (Mavi) Kart ile Morg'a, Seviye-2 (Kırmızı) Kart ile Jeneratör'e gir. 3 Sigortayı tak, Sunucu'yu aç ve 4 haneli kodla kaç!",
              style = MaterialTheme.typography.bodyMedium,
            )
            Text(
              "2. EKİPMAN & ENVANTER: Sağdaki ÇANTA simgesinden pilleri, ilaçları, hapları, haritayı ve tehdit dosyalarını yönet. UV Fener ile duvarlardaki gizli şifre notlarını oku!",
              style = MaterialTheme.typography.bodyMedium,
              color = PhosphorGreen,
            )
            Text(
              "3. 4 YARATIK TEHDİDİ: Yankı-01 (ses taklitçi), Gölge-04 (kör çığlıkçı — eğil), Sürüngen-07 (hızlı duvar/zemin avcısı — Fişekle kaçır) ve ağır zırhlı Nöbetçi-09 (Şok Cihazı ile felç et!).",
              style = MaterialTheme.typography.bodyMedium,
              color = BioAmber,
            )
            Text(
              "4. MÜTTEFİKLER & DOLAP: İstasyon girişindeki Dr. Selin Kaya ve Teknisyen Kerem'le konuşup destek al. Metal dolaplara girip feneri kapatarak saklan.",
              style = MaterialTheme.typography.bodyMedium,
            )
            Text(
              "5. SENSÖR KORUMASI & KAYIT: Telefonu yatay dönemeyen cihazlar için oyun otomatik Sanal Yatay 90° moduna geçer. İlerlemeni KAYDET ile saklayabilirsin.",
              style = MaterialTheme.typography.bodyMedium,
              color = PhosphorGreen,
            )
          }
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = { showGuideDialog = false }) {
              Text("ANLADIM", color = PhosphorGreen)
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
private fun JoinCodeCard(
  roomCodeInput: String,
  onCodeChange: (String) -> Unit,
  onJoinRoom: (String) -> Unit,
) {
  Card(
    colors = CardDefaults.cardColors(containerColor = BunkerSteel.copy(alpha = 0.92f)),
    border = BorderStroke(1.dp, BunkerBorder),
    shape = RoundedCornerShape(12.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Icon(
        imageVector = Icons.Default.GroupAdd,
        contentDescription = null,
        tint = AlarmCrimson,
        modifier = Modifier.size(24.dp),
      )
      OutlinedTextField(
        value = roomCodeInput,
        onValueChange = { input -> onCodeChange(input.filter { it.isDigit() }.take(4)) },
        placeholder = { Text("4 Haneli Kod") },
        singleLine = true,
        keyboardOptions =
          KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Go),
        keyboardActions =
          KeyboardActions(onGo = { if (roomCodeInput.length == 4) onJoinRoom(roomCodeInput) }),
        colors =
          OutlinedTextFieldDefaults.colors(
            focusedBorderColor = AlarmCrimson,
            unfocusedBorderColor = BunkerBorder,
          ),
        modifier = Modifier.weight(1f).testTag("join_room_input"),
      )
      Button(
        onClick = { onJoinRoom(roomCodeInput) },
        enabled = roomCodeInput.length == 4,
        colors =
          ButtonDefaults.buttonColors(containerColor = AlarmCrimson, contentColor = Color.White),
        modifier = Modifier.height(50.dp).testTag("join_room_button"),
      ) {
        Text("KATIL", style = MaterialTheme.typography.labelLarge)
      }
    }
  }
}

@Composable
private fun ModeActionCard(
  title: String,
  subtitle: String,
  badge: String,
  accentColor: Color,
  icon: ImageVector,
  testTag: String,
  onClick: () -> Unit,
) {
  Card(
    onClick = onClick,
    colors = CardDefaults.cardColors(containerColor = BunkerSteel.copy(alpha = 0.92f)),
    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f)),
    shape = RoundedCornerShape(12.dp),
    modifier = Modifier.fillMaxWidth().testTag(testTag),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Box(
        modifier =
          Modifier.size(44.dp)
            .background(accentColor.copy(alpha = 0.14f), RoundedCornerShape(10.dp))
            .border(1.dp, accentColor.copy(alpha = 0.5f), RoundedCornerShape(10.dp)),
        contentAlignment = Alignment.Center,
      ) {
        Icon(imageVector = icon, contentDescription = null, tint = accentColor)
      }
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
          )
          Surface(color = accentColor.copy(alpha = 0.16f), shape = RoundedCornerShape(6.dp)) {
            Text(
              text = badge,
              style = MaterialTheme.typography.labelSmall,
              color = accentColor,
              modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
            )
          }
        }
        Text(text = subtitle, style = MaterialTheme.typography.bodyMedium, color = TelemetryMuted)
      }
    }
  }
}

@Composable
private fun SavedRunCard(
  saved: SavedRunSummary,
  onResume: () -> Unit,
  onDelete: () -> Unit,
) {
  val mins = saved.elapsedSeconds / 60
  val secs = saved.elapsedSeconds % 60
  val timeText = String.format("%02d:%02d", mins, secs)

  Card(
    onClick = onResume,
    colors = CardDefaults.cardColors(containerColor = BunkerSteel.copy(alpha = 0.96f)),
    border = BorderStroke(1.5.dp, BioAmber.copy(alpha = 0.78f)),
    shape = RoundedCornerShape(12.dp),
    modifier = Modifier.fillMaxWidth().testTag("resume_saved_solo_button"),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Box(
        modifier =
          Modifier.size(44.dp)
            .background(BioAmber.copy(alpha = 0.16f), RoundedCornerShape(10.dp))
            .border(1.dp, BioAmber.copy(alpha = 0.6f), RoundedCornerShape(10.dp)),
        contentAlignment = Alignment.Center,
      ) {
        Icon(imageVector = Icons.Default.PlayArrow, contentDescription = null, tint = BioAmber)
      }
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text(
            text = "KAYITLI OYUNA DEVAM ET",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = BioAmber,
          )
          Surface(color = BioAmber.copy(alpha = 0.18f), shape = RoundedCornerShape(6.dp)) {
            Text(
              text = "KAYIT VAR",
              style = MaterialTheme.typography.labelSmall,
              color = BioAmber,
              modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            )
          }
        }
        Text(
          text = "${saved.roomName} • Sigorta ${saved.fusesInstalled}/3 • Can %${saved.healthPct} • $timeText",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      IconButton(
        onClick = onDelete,
        modifier = Modifier.size(48.dp).testTag("delete_saved_solo_button"),
      ) {
        Icon(
          imageVector = Icons.Default.DeleteOutline,
          contentDescription = "Kayıtlı Oyunu Sil",
          tint = TelemetryMuted,
        )
      }
    }
  }
}
