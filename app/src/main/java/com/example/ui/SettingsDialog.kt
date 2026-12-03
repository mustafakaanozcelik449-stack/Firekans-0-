package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DisplaySettings
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.VolumeUp
import com.example.model.AudioQualityMode
import com.example.model.GameDifficulty
import com.example.model.GraphicsQualityPreset
import com.example.model.GraphicsSettings
import com.example.model.OrientationFixMode
import com.example.model.UserSettings
import com.example.ui.theme.AlarmCrimson
import com.example.ui.theme.BioAmber
import com.example.ui.theme.BunkerBorder
import com.example.ui.theme.BunkerSteel
import com.example.ui.theme.ObsidianBunker
import com.example.ui.theme.PhosphorGreen
import com.example.ui.theme.TelemetryMuted

@Composable
fun BunkerSettingsDialog(
  settings: UserSettings,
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
  onDismiss: () -> Unit,
) {
  var selectedTab by remember { mutableIntStateOf(0) } // 0 = Görüntü & Performans, 1 = Kontrol & Ses
  val gfx = settings.graphics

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
      border = BorderStroke(1.2.dp, BunkerBorder),
      shape = RoundedCornerShape(16.dp),
      modifier =
        Modifier.padding(horizontal = 20.dp, vertical = 12.dp)
          .widthIn(max = 680.dp)
          .fillMaxWidth()
          .heightIn(max = 460.dp)
          .clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = {},
          )
          .testTag("settings_dialog"),
    ) {
      Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
        // Header + Tab Switcher + Close
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(
              imageVector = Icons.Default.DisplaySettings,
              contentDescription = null,
              tint = PhosphorGreen,
              modifier = Modifier.size(22.dp),
            )
            Text(
              text = "İSTASYON AYARLARI",
              style = MaterialTheme.typography.titleMedium,
              color = PhosphorGreen,
            )
          }

          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SettingsTabChip(
              label = "GÖRÜNTÜ & 4K",
              icon = Icons.Default.HighQuality,
              selected = selectedTab == 0,
              accent = BioAmber,
              testTag = "tab_graphics_settings",
              onClick = { selectedTab = 0 },
            )
            SettingsTabChip(
              label = "KONTROL & SES",
              icon = Icons.Default.Tune,
              selected = selectedTab == 1,
              accent = PhosphorGreen,
              testTag = "tab_controls_settings",
              onClick = { selectedTab = 1 },
            )
          }

          IconButton(
            onClick = onDismiss,
            modifier = Modifier.size(48.dp).testTag("close_settings_button"),
          ) {
            Icon(
              imageVector = Icons.Default.Close,
              contentDescription = "Ayarları Kapat",
              tint = TelemetryMuted,
            )
          }
        }

        Spacer(Modifier.height(10.dp))

        if (selectedTab == 0) {
          GraphicsSettingsBody(
            gfx = gfx,
            performanceMode = settings.performanceMode || gfx.preset == GraphicsQualityPreset.PERFORMANCE,
            onPerformanceModeChange = onPerformanceModeChange,
            onSelectPreset = onSelectGraphicsPreset,
            onUpdate = onUpdateGraphics,
            modifier = Modifier.weight(1f, fill = false),
          )
        } else {
          ControlsAndAudioBody(
            settings = settings,
            onSensitivityChange = onSensitivityChange,
            onMicDefaultChange = onMicDefaultChange,
            onOrientationModeChange = onOrientationModeChange,
            onAudioModeChange = onAudioModeChange,
            onMasterVolumeChange = onMasterVolumeChange,
            onVibrationChange = onVibrationChange,
            onVibrationIntensityChange = onVibrationIntensityChange,
            onDifficultyChange = onDifficultyChange,
            modifier = Modifier.weight(1f, fill = false),
          )
        }

        Spacer(Modifier.height(10.dp))

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text =
              if (gfx.preset == GraphicsQualityPreset.EXTREME_4K)
                "4K SİNEMATİK MOD: En yüksek piksel yoğunluğu ve 4096px gölge aktif."
              else "Değişiklikler anında kaydedilir ve 3D motora uygulanır.",
            style = MaterialTheme.typography.bodySmall,
            color = if (gfx.preset == GraphicsQualityPreset.EXTREME_4K) BioAmber else TelemetryMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(end = 10.dp),
          )

          Button(
            onClick = onDismiss,
            colors = ButtonDefaults.buttonColors(containerColor = PhosphorGreen),
            modifier = Modifier.height(48.dp).testTag("apply_close_settings_button"),
          ) {
            Text("TAMAM", color = ObsidianBunker, fontWeight = FontWeight.Bold)
          }
        }
      }
    }
  }
}

@Composable
private fun GraphicsSettingsBody(
  gfx: GraphicsSettings,
  performanceMode: Boolean,
  onPerformanceModeChange: (Boolean) -> Unit,
  onSelectPreset: (GraphicsQualityPreset) -> Unit,
  onUpdate: (GraphicsSettings) -> Unit,
  modifier: Modifier = Modifier,
) {
  val scroll = rememberScrollState()
  val resLabel =
    when {
      gfx.resolutionScale >= 2.35f -> "4K UHD (${String.format("%.2fx", gfx.resolutionScale)})"
      gfx.resolutionScale >= 1.90f -> "QHD+ (${String.format("%.2fx", gfx.resolutionScale)})"
      gfx.resolutionScale >= 1.40f -> "2K Süper (${String.format("%.2fx", gfx.resolutionScale)})"
      gfx.resolutionScale >= 1.0f -> "Doğal FHD (${String.format("%.2fx", gfx.resolutionScale)})"
      else -> "Performans (${String.format("%.2fx", gfx.resolutionScale)})"
    }

  Column(
    modifier = modifier.fillMaxWidth().verticalScroll(scroll),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    // One-tap Extreme Performance / Anti-Crash Toggle Banner
    Surface(
      color = if (performanceMode) PhosphorGreen.copy(alpha = 0.16f) else ObsidianBunker,
      shape = RoundedCornerShape(10.dp),
      border = BorderStroke(1.2.dp, if (performanceMode) PhosphorGreen else BioAmber.copy(alpha = 0.65f)),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          modifier = Modifier.weight(1f).padding(end = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Icon(
            imageVector = Icons.Default.Speed,
            contentDescription = null,
            tint = if (performanceMode) PhosphorGreen else BioAmber,
            modifier = Modifier.size(22.dp),
          )
          Column {
            Text(
              text = "ULTRA PERFORMANS MODU (DÜŞÜK CİHAZ)",
              style = MaterialTheme.typography.labelLarge,
              color = if (performanceMode) PhosphorGreen else BioAmber,
            )
            Text(
              text = "60 FPS akıcılık için 0.50x çözünürlük, hafif gölgelendirici ve düşük RAM koruması uygular.",
              style = MaterialTheme.typography.bodySmall,
              color = TelemetryMuted,
            )
          }
        }
        Switch(
          checked = performanceMode,
          onCheckedChange = onPerformanceModeChange,
          colors =
            SwitchDefaults.colors(
              checkedThumbColor = ObsidianBunker,
              checkedTrackColor = PhosphorGreen,
            ),
          modifier = Modifier.testTag("settings_performance_mode_switch"),
        )
      }
    }

    // Active Profile Telemetry Card
    Box(
      modifier =
        Modifier.fillMaxWidth()
          .clip(RoundedCornerShape(10.dp))
          .background(
            Brush.horizontalGradient(
              listOf(
                ObsidianBunker,
                if (gfx.preset == GraphicsQualityPreset.EXTREME_4K) AlarmCrimson.copy(alpha = 0.25f)
                else PhosphorGreen.copy(alpha = 0.14f),
              )
            )
          )
          .padding(horizontal = 12.dp, vertical = 9.dp)
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "AKTİF PROFİL: ${gfx.preset.label}",
            style = MaterialTheme.typography.labelLarge,
            color = if (gfx.preset == GraphicsQualityPreset.EXTREME_4K) BioAmber else PhosphorGreen,
          )
          Text(
            text = gfx.preset.subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = TelemetryMuted,
          )
        }
        Text(
          text = "$resLabel • ${if (gfx.shadowResolution == 0) "Gölgesiz" else "${gfx.shadowResolution}px"} • ${gfx.anisotropy}x AF",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurface,
        )
      }
    }

    // 1. Quality Preset Chips (including PERFORMANS & 4K SİNEMATİK)
    Text(
      text = "HAZIR GÖRÜNTÜ PROFİLLERİ",
      style = MaterialTheme.typography.labelMedium,
      color = TelemetryMuted,
    )
    Row(
      modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      listOf(
        GraphicsQualityPreset.PERFORMANCE,
        GraphicsQualityPreset.LOW,
        GraphicsQualityPreset.MEDIUM,
        GraphicsQualityPreset.HIGH,
        GraphicsQualityPreset.ULTRA,
        GraphicsQualityPreset.EXTREME_4K,
      ).forEach { preset ->
        val selected = gfx.preset == preset
        val accent =
          when (preset) {
            GraphicsQualityPreset.PERFORMANCE -> PhosphorGreen
            GraphicsQualityPreset.EXTREME_4K -> AlarmCrimson
            GraphicsQualityPreset.ULTRA -> BioAmber
            else -> PhosphorGreen
          }
        Surface(
          onClick = { onSelectPreset(preset) },
          color = if (selected) accent.copy(alpha = 0.22f) else ObsidianBunker,
          shape = RoundedCornerShape(10.dp),
          border = BorderStroke(1.2.dp, if (selected) accent else BunkerBorder),
          modifier = Modifier.height(48.dp).testTag("preset_${preset.name.lowercase()}"),
        ) {
          Box(
            modifier = Modifier.padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center,
          ) {
            Text(
              text = preset.label,
              style = MaterialTheme.typography.labelLarge,
              color = if (selected) accent else MaterialTheme.colorScheme.onSurface,
              fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
            )
          }
        }
      }
    }

    // 2. Resolution Scale (0.50x .. 2.50x)
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .clip(RoundedCornerShape(10.dp))
          .background(ObsidianBunker.copy(alpha = 0.65f))
          .padding(10.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = "ÇÖZÜNÜRLÜK ÖLÇEĞİ (SÜPER ÖRNEKLEME)",
          style = MaterialTheme.typography.labelMedium,
        )
        Text(
          text = resLabel,
          style = MaterialTheme.typography.labelMedium,
          color = if (gfx.resolutionScale >= 2.2f) AlarmCrimson else PhosphorGreen,
        )
      }
      Slider(
        value = gfx.resolutionScale,
        onValueChange = {
          onUpdate(gfx.copy(preset = GraphicsQualityPreset.CUSTOM, resolutionScale = it))
        },
        valueRange = 0.50f..2.50f,
        steps = 7,
        colors =
          SliderDefaults.colors(
            thumbColor = if (gfx.resolutionScale >= 2.2f) AlarmCrimson else PhosphorGreen,
            activeTrackColor = if (gfx.resolutionScale >= 2.2f) AlarmCrimson else PhosphorGreen,
          ),
      )
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        listOf(
          0.55f to "0.55x",
          0.75f to "0.75x",
          1.00f to "1.0x",
          1.50f to "2K (1.5x)",
          2.50f to "4K (2.5x)",
        ).forEach { (scale, tag) ->
          val active = kotlin.math.abs(gfx.resolutionScale - scale) < 0.08f
          OptionPill(
            label = tag,
            selected = active,
            accent = if (scale >= 2.4f) AlarmCrimson else PhosphorGreen,
            onClick = {
              onUpdate(gfx.copy(preset = GraphicsQualityPreset.CUSTOM, resolutionScale = scale))
            },
            modifier = Modifier.weight(1f),
          )
        }
      }
    }

    // 3. Shadow Map Resolution + Anisotropy + FPS Cap
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Column(
        modifier =
          Modifier.weight(1f)
            .clip(RoundedCornerShape(10.dp))
            .background(ObsidianBunker.copy(alpha = 0.65f))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Text("GÖLGE HARİTASI ÇÖZÜNÜRLÜĞÜ", style = MaterialTheme.typography.labelMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
          listOf(0 to "KAPALI", 512 to "512", 1024 to "1K", 2048 to "2K", 4096 to "4K")
            .forEach { (res, lbl) ->
              OptionPill(
                label = lbl,
                selected = gfx.shadowResolution == res,
                accent = if (res == 4096) AlarmCrimson else BioAmber,
                onClick = {
                  onUpdate(gfx.copy(preset = GraphicsQualityPreset.CUSTOM, shadowResolution = res))
                },
                modifier = Modifier.weight(1f),
              )
            }
        }
      }

      Column(
        modifier =
          Modifier.weight(0.95f)
            .clip(RoundedCornerShape(10.dp))
            .background(ObsidianBunker.copy(alpha = 0.65f))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Text("DOKU KESKİNLİĞİ & FPS LİMİTİ", style = MaterialTheme.typography.labelMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
          listOf(1, 2, 4, 8, 16).forEach { af ->
            OptionPill(
              label = "${af}xAF",
              selected = gfx.anisotropy == af,
              accent = PhosphorGreen,
              onClick = {
                onUpdate(gfx.copy(preset = GraphicsQualityPreset.CUSTOM, anisotropy = af))
              },
              modifier = Modifier.weight(1f),
            )
          }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
          listOf(30 to "30 FPS", 60 to "60 FPS", 120 to "120 MAX").forEach { (fps, lbl) ->
            OptionPill(
              label = lbl,
              selected = gfx.maxFps == fps,
              accent = BioAmber,
              onClick = {
                onUpdate(gfx.copy(preset = GraphicsQualityPreset.CUSTOM, maxFps = fps))
              },
              modifier = Modifier.weight(1f),
            )
          }
        }
      }
    }

    // 4. Exposure Slider
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .clip(RoundedCornerShape(10.dp))
          .background(ObsidianBunker.copy(alpha = 0.65f))
          .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text("HDR PARLAKLIK / POZLAMA", style = MaterialTheme.typography.labelMedium)
        Text(
          text = String.format("%.2fx", gfx.exposure),
          style = MaterialTheme.typography.labelMedium,
          color = BioAmber,
        )
      }
      Slider(
        value = gfx.exposure,
        onValueChange = {
          onUpdate(gfx.copy(preset = GraphicsQualityPreset.CUSTOM, exposure = it))
        },
        valueRange = 0.90f..1.70f,
        colors = SliderDefaults.colors(thumbColor = BioAmber, activeTrackColor = BioAmber),
      )
    }

    // 5. Effect Toggles
    GraphicsToggleRow(
      title = "HDR Bloom & Işık Halesi",
      subtitle = "Floresan lambalar ve acil durum sirenlerinde sinematik parlama",
      checked = gfx.bloomEnabled,
      onCheckedChange = {
        onUpdate(gfx.copy(preset = GraphicsQualityPreset.CUSTOM, bloomEnabled = it))
      },
    )
    GraphicsToggleRow(
      title = "Hacimsel El Feneri Hüzmesi (Volumetric Fresnel)",
      subtitle = "Karanlık koridorlarda toz içinde süzülen yumuşak fener konisi",
      checked = gfx.volumetricBeamEnabled,
      onCheckedChange = {
        onUpdate(gfx.copy(preset = GraphicsQualityPreset.CUSTOM, volumetricBeamEnabled = it))
      },
    )
    GraphicsToggleRow(
      title = "Islak Zemin & Metal Yansımaları (PMREM)",
      subtitle = "Su birikintileri, çelik dolaplar ve türbinlerde gerçek zamanlı çevre parıltısı",
      checked = gfx.reflectionsEnabled,
      onCheckedChange = {
        onUpdate(gfx.copy(preset = GraphicsQualityPreset.CUSTOM, reflectionsEnabled = it))
      },
    )
    GraphicsToggleRow(
      title = "4K Doku Keskinleştirme & Renk Sapması",
      subtitle = "Görüntü netliğini artırır ve tehlike anlarında lens kırılması uygular",
      checked = gfx.sharpenAndChromaticEnabled,
      onCheckedChange = {
        onUpdate(
          gfx.copy(preset = GraphicsQualityPreset.CUSTOM, sharpenAndChromaticEnabled = it)
        )
      },
    )
    GraphicsToggleRow(
      title = "Sinematik VHS Film Greni",
      subtitle = "Karanlık bölgelerde bantlanmayı önleyen ince analog doku",
      checked = gfx.filmGrainEnabled,
      onCheckedChange = {
        onUpdate(gfx.copy(preset = GraphicsQualityPreset.CUSTOM, filmGrainEnabled = it))
      },
    )
    GraphicsToggleRow(
      title = "Ekranda Canlı FPS & Çözünürlük Göstergesi",
      subtitle = "Sağ üst köşede anlık kare hızını ve aktif piksel çözünürlüğünü gösterir",
      checked = gfx.showFpsCounter,
      onCheckedChange = { onUpdate(gfx.copy(showFpsCounter = it)) },
    )
  }
}

@Composable
private fun ControlsAndAudioBody(
  settings: UserSettings,
  onSensitivityChange: (Float) -> Unit,
  onMicDefaultChange: (Boolean) -> Unit,
  onOrientationModeChange: (OrientationFixMode) -> Unit,
  onAudioModeChange: (AudioQualityMode) -> Unit,
  onMasterVolumeChange: (Float) -> Unit,
  onVibrationChange: (Boolean) -> Unit,
  onVibrationIntensityChange: (Float) -> Unit,
  onDifficultyChange: (GameDifficulty) -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier = modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    // Difficulty Level Selector
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .clip(RoundedCornerShape(10.dp))
          .background(ObsidianBunker.copy(alpha = 0.65f))
          .padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text("ZORLUK SEVİYESİ", style = MaterialTheme.typography.labelLarge, color = BioAmber)
        Text(
          text = settings.difficulty.label,
          style = MaterialTheme.typography.labelLarge,
          color = if (settings.difficulty == GameDifficulty.NIGHTMARE) AlarmCrimson else PhosphorGreen,
        )
      }
      Text(
        text = settings.difficulty.subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = TelemetryMuted,
      )
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        GameDifficulty.entries.forEach { diff ->
          val active = settings.difficulty == diff
          val accent =
            when (diff) {
              GameDifficulty.EASY -> PhosphorGreen
              GameDifficulty.NORMAL -> BioAmber
              GameDifficulty.HARD -> Color(0xFFFF7043)
              GameDifficulty.NIGHTMARE -> AlarmCrimson
            }
          OptionPill(
            label = diff.label,
            selected = active,
            accent = accent,
            onClick = { onDifficultyChange(diff) },
            modifier = Modifier.weight(1f),
          )
        }
      }
    }
    // Master Audio Volume & Audio Quality Mode
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .clip(RoundedCornerShape(10.dp))
          .background(ObsidianBunker.copy(alpha = 0.65f))
          .padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Icon(
            imageVector = Icons.Default.VolumeUp,
            contentDescription = null,
            tint = PhosphorGreen,
            modifier = Modifier.size(18.dp),
          )
          Text("ANA SES SEVİYESİ & EFEKT MOTORU", style = MaterialTheme.typography.labelLarge)
        }
        Text(
          text = if (settings.audioMode == AudioQualityMode.MUTE) "SESSİZ" else "%${(settings.masterVolume * 100).toInt()}",
          style = MaterialTheme.typography.labelLarge,
          color = if (settings.audioMode == AudioQualityMode.MUTE) AlarmCrimson else PhosphorGreen,
        )
      }
      Slider(
        value = settings.masterVolume,
        onValueChange = onMasterVolumeChange,
        valueRange = 0f..1f,
        colors =
          SliderDefaults.colors(
            thumbColor = PhosphorGreen,
            activeTrackColor = PhosphorGreen,
          ),
      )
      Text(
        text = settings.audioMode.subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = TelemetryMuted,
      )
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        AudioQualityMode.entries.forEach { mode ->
          val active = settings.audioMode == mode
          val accent =
            when (mode) {
              AudioQualityMode.FULL -> PhosphorGreen
              AudioQualityMode.LIGHT -> BioAmber
              AudioQualityMode.MUTE -> AlarmCrimson
            }
          OptionPill(
            label = mode.label,
            selected = active,
            accent = accent,
            onClick = { onAudioModeChange(mode) },
            modifier = Modifier.weight(1f),
          )
        }
      }
    }

    GraphicsToggleRow(
      title = "Dokunsal Titreşim (Haptic Gerilim Motoru)",
      subtitle = "Yaratık yakınlığı, su birikintisi, kapı kilidi, adım ve yakalanma titreşimleri",
      checked = settings.vibrationEnabled,
      onCheckedChange = onVibrationChange,
    )

    if (settings.vibrationEnabled) {
      Column(
        modifier =
          Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(ObsidianBunker.copy(alpha = 0.65f))
            .padding(12.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text("Titreşim Hassasiyeti & Şiddeti", style = MaterialTheme.typography.labelLarge)
          Text(
            text = "%${(settings.vibrationIntensity * 100).toInt()}",
            style = MaterialTheme.typography.labelLarge,
            color = BioAmber,
          )
        }
        Slider(
          value = settings.vibrationIntensity,
          onValueChange = onVibrationIntensityChange,
          valueRange = 0.25f..1.50f,
          colors =
            SliderDefaults.colors(
              thumbColor = BioAmber,
              activeTrackColor = BioAmber,
            ),
        )
      }
    }

    Column(
      modifier =
        Modifier.fillMaxWidth()
          .clip(RoundedCornerShape(10.dp))
          .background(ObsidianBunker.copy(alpha = 0.65f))
          .padding(12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text("Kamera Bakış Hassasiyeti", style = MaterialTheme.typography.labelLarge)
        Text(
          text = String.format("%.1fx", settings.lookSensitivity),
          style = MaterialTheme.typography.labelLarge,
          color = PhosphorGreen,
        )
      }
      Slider(
        value = settings.lookSensitivity,
        onValueChange = onSensitivityChange,
        valueRange = 0.4f..2.2f,
        colors =
          SliderDefaults.colors(
            thumbColor = PhosphorGreen,
            activeTrackColor = PhosphorGreen,
          ),
      )
    }

    GraphicsToggleRow(
      title = "Çok Oyunculuda Mikrofon Açık Başla",
      subtitle = "P2P eşleşmelerinde yakınlık telsizi varsayılan olarak açık başlar",
      checked = settings.micEnabled,
      onCheckedChange = onMicDefaultChange,
    )

    Column(
      modifier =
        Modifier.fillMaxWidth()
          .clip(RoundedCornerShape(10.dp))
          .background(ObsidianBunker.copy(alpha = 0.65f))
          .padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Text(
        text = "EKRAN YÖNÜ & SENSÖR KORUMASI",
        style = MaterialTheme.typography.labelLarge,
        color = BioAmber,
      )
      Text(
        text = settings.orientationMode.subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = TelemetryMuted,
      )
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        OrientationFixMode.entries.forEach { mode ->
          val active = settings.orientationMode == mode
          OptionPill(
            label =
              when (mode) {
                OrientationFixMode.AUTO -> "OTOMATİK"
                OrientationFixMode.SYSTEM_LANDSCAPE -> "SİSTEM"
                OrientationFixMode.VIRTUAL_LANDSCAPE_90 -> "SANAL 90°"
              },
            selected = active,
            accent = if (mode == OrientationFixMode.VIRTUAL_LANDSCAPE_90) BioAmber else PhosphorGreen,
            onClick = { onOrientationModeChange(mode) },
            modifier = Modifier.weight(1f),
          )
        }
      }
    }
  }
}

@Composable
private fun SettingsTabChip(
  label: String,
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  selected: Boolean,
  accent: Color,
  testTag: String,
  onClick: () -> Unit,
) {
  Surface(
    onClick = onClick,
    color = if (selected) accent.copy(alpha = 0.18f) else ObsidianBunker,
    shape = RoundedCornerShape(10.dp),
    border = BorderStroke(1.dp, if (selected) accent else BunkerBorder),
    modifier = Modifier.height(48.dp).testTag(testTag),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = if (selected) accent else TelemetryMuted,
        modifier = Modifier.size(16.dp),
      )
      Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        color = if (selected) accent else TelemetryMuted,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
      )
    }
  }
}

@Composable
private fun OptionPill(
  label: String,
  selected: Boolean,
  accent: Color,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Box(
    modifier =
      modifier
        .height(48.dp)
        .clip(RoundedCornerShape(8.dp))
        .background(if (selected) accent.copy(alpha = 0.22f) else BunkerSteel)
        .clickable(onClick = onClick)
        .padding(horizontal = 4.dp),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      color = if (selected) accent else MaterialTheme.colorScheme.onSurface,
      fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
private fun GraphicsToggleRow(
  title: String,
  subtitle: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
) {
  Row(
    modifier =
      Modifier.fillMaxWidth()
        .clip(RoundedCornerShape(10.dp))
        .background(ObsidianBunker.copy(alpha = 0.65f))
        .padding(horizontal = 12.dp, vertical = 8.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
      Text(title, style = MaterialTheme.typography.labelLarge)
      Text(subtitle, style = MaterialTheme.typography.bodySmall, color = TelemetryMuted)
    }
    Switch(
      checked = checked,
      onCheckedChange = onCheckedChange,
      colors =
        SwitchDefaults.colors(
          checkedThumbColor = ObsidianBunker,
          checkedTrackColor = PhosphorGreen,
        ),
    )
  }
}
