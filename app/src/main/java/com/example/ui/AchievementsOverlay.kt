package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.AchievementCatalog
import com.example.model.AchievementCategory
import com.example.model.AchievementDef
import com.example.model.AchievementRarity
import com.example.ui.theme.AlarmCrimson
import com.example.ui.theme.BioAmber
import com.example.ui.theme.BunkerBorder
import com.example.ui.theme.BunkerSteel
import com.example.ui.theme.ObsidianBunker
import com.example.ui.theme.PhosphorGreen
import com.example.ui.theme.TelemetryMuted

private val RarityCommonColor = Color(0xFF9FB1B7)
private val RarityRareColor = Color(0xFF38BDF8)
private val RarityEpicColor = Color(0xFFC084FC)
private val RarityLegendaryColor = Color(0xFFFBBF24)
private val RaritySecretColor = Color(0xFFFB7185)

fun rarityColor(rarity: AchievementRarity): Color =
  when (rarity) {
    AchievementRarity.COMMON -> RarityCommonColor
    AchievementRarity.RARE -> RarityRareColor
    AchievementRarity.EPIC -> RarityEpicColor
    AchievementRarity.LEGENDARY -> RarityLegendaryColor
    AchievementRarity.SECRET -> RaritySecretColor
  }

private enum class UnlockFilter(val label: String) {
  ALL("TÜMÜ"),
  UNLOCKED("AÇILANLAR"),
  LOCKED("KİLİTLİ"),
}

@Composable
fun AchievementsOverlay(
  stats: Map<String, Long>,
  unlockedMap: Map<String, Long>,
  onDismiss: () -> Unit,
) {
  BackHandler { onDismiss() }

  val allAchievements = remember { AchievementCatalog.all }
  var searchQuery by remember { mutableStateOf("") }
  var selectedRarity by remember { mutableStateOf<AchievementRarity?>(null) }
  var selectedCategory by remember { mutableStateOf<AchievementCategory?>(null) }
  var unlockFilter by remember { mutableStateOf(UnlockFilter.ALL) }

  val summary =
    remember(allAchievements, unlockedMap) {
      var unlockedCount = 0
      var totalPoints = 0
      var earnedPoints = 0
      val rarityTotals = HashMap<AchievementRarity, Int>()
      val rarityUnlocked = HashMap<AchievementRarity, Int>()

      for (def in allAchievements) {
        totalPoints += def.rarity.points
        rarityTotals[def.rarity] = (rarityTotals[def.rarity] ?: 0) + 1
        if (unlockedMap.containsKey(def.id)) {
          unlockedCount++
          earnedPoints += def.rarity.points
          rarityUnlocked[def.rarity] = (rarityUnlocked[def.rarity] ?: 0) + 1
        }
      }
      AchievementSummary(
        total = allAchievements.size,
        unlocked = unlockedCount,
        earnedPoints = earnedPoints,
        totalPoints = totalPoints,
        rarityTotals = rarityTotals,
        rarityUnlocked = rarityUnlocked,
      )
    }

  val filtered =
    remember(allAchievements, unlockedMap, searchQuery, selectedRarity, selectedCategory, unlockFilter) {
      val q = searchQuery.trim().lowercase()
      allAchievements
        .filter { def ->
          val isUnlocked = unlockedMap.containsKey(def.id)
          val matchesUnlock =
            when (unlockFilter) {
              UnlockFilter.ALL -> true
              UnlockFilter.UNLOCKED -> isUnlocked
              UnlockFilter.LOCKED -> !isUnlocked
            }
          if (!matchesUnlock) return@filter false
          if (selectedRarity != null && def.rarity != selectedRarity) return@filter false
          if (selectedCategory != null && def.category != selectedCategory) return@filter false
          if (q.isNotEmpty()) {
            val visibleTitle =
              if (def.rarity == AchievementRarity.SECRET && !isUnlocked) "gizli başarım"
              else def.title.lowercase()
            val visibleDesc =
              if (def.rarity == AchievementRarity.SECRET && !isUnlocked) def.hiddenHint.lowercase()
              else def.description.lowercase()
            if (!visibleTitle.contains(q) && !visibleDesc.contains(q)) return@filter false
          }
          true
        }
        .sortedWith(
          compareByDescending<AchievementDef> { unlockedMap.containsKey(it.id) }
            .thenByDescending {
              val p = it.currentProgress(stats).toFloat() / it.targetValue.coerceAtLeast(1L)
              if (it.rarity == AchievementRarity.SECRET && !unlockedMap.containsKey(it.id)) -1f else p
            }
        )
    }

  Box(
    modifier =
      Modifier.fillMaxSize()
        .background(Color.Black.copy(alpha = 0.80f))
        .clickable(
          interactionSource = remember { MutableInteractionSource() },
          indication = null,
          onClick = onDismiss,
        )
        .testTag("achievements_overlay"),
    contentAlignment = Alignment.Center,
  ) {
    Card(
      colors = CardDefaults.cardColors(containerColor = BunkerSteel),
      border = BorderStroke(1.2.dp, PhosphorGreen.copy(alpha = 0.55f)),
      shape = RoundedCornerShape(18.dp),
      modifier =
        Modifier.padding(14.dp)
          .widthIn(max = 820.dp)
          .fillMaxWidth()
          .fillMaxHeight(0.92f)
          .clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = {},
          ),
    ) {
      Column(
        modifier = Modifier.fillMaxSize().padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        // Header + XP Summary
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f),
          ) {
            Box(
              modifier =
                Modifier.size(40.dp)
                  .background(BioAmber.copy(alpha = 0.16f), RoundedCornerShape(10.dp)),
              contentAlignment = Alignment.Center,
            ) {
              Icon(
                imageVector = Icons.Default.EmojiEvents,
                contentDescription = null,
                tint = BioAmber,
              )
            }
            Column {
              Text(
                text = "BAŞARIM ARŞİVİ (${summary.total})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = PhosphorGreen,
              )
              val pct =
                if (summary.total > 0) (summary.unlocked * 100f / summary.total) else 0f
              Text(
                text =
                  "Açılan: ${summary.unlocked}/${summary.total} (%${String.format("%.1f", pct)}) • Puan: ${summary.earnedPoints}/${summary.totalPoints}",
                style = MaterialTheme.typography.labelSmall,
                color = TelemetryMuted,
              )
            }
          }

          IconButton(
            onClick = onDismiss,
            modifier = Modifier.size(48.dp).testTag("close_achievements_button"),
          ) {
            Icon(Icons.Default.Close, contentDescription = "Başarımları Kapat", tint = TelemetryMuted)
          }
        }

        LinearProgressIndicator(
          progress = {
            if (summary.total > 0) summary.unlocked.toFloat() / summary.total else 0f
          },
          color = PhosphorGreen,
          trackColor = ObsidianBunker,
          modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(4.dp)),
        )

        // Search + Status Filters
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Başarım ara...", style = MaterialTheme.typography.bodySmall) },
            leadingIcon = {
              Icon(Icons.Default.Search, contentDescription = null, tint = TelemetryMuted)
            },
            trailingIcon = {
              if (searchQuery.isNotEmpty()) {
                IconButton(onClick = { searchQuery = "" }) {
                  Icon(Icons.Default.Close, contentDescription = "Temizle", tint = TelemetryMuted)
                }
              }
            },
            singleLine = true,
            colors =
              OutlinedTextFieldDefaults.colors(
                focusedBorderColor = PhosphorGreen,
                unfocusedBorderColor = BunkerBorder,
              ),
            modifier = Modifier.weight(1f).testTag("achievements_search_input"),
          )

          Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            UnlockFilter.entries.forEach { f ->
              val active = unlockFilter == f
              FilterChip(
                selected = active,
                onClick = { unlockFilter = f },
                label = { Text(f.label, style = MaterialTheme.typography.labelSmall) },
                colors =
                  FilterChipDefaults.filterChipColors(
                    selectedContainerColor = PhosphorGreen.copy(alpha = 0.22f),
                    selectedLabelColor = PhosphorGreen,
                  ),
              )
            }
          }
        }

        // Rarity Filter Chips with live counts
        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          FilterChip(
            selected = selectedRarity == null,
            onClick = { selectedRarity = null },
            label = {
              Text("TÜM NADİRLİK (${summary.unlocked}/${summary.total})", style = MaterialTheme.typography.labelSmall)
            },
            colors =
              FilterChipDefaults.filterChipColors(
                selectedContainerColor = PhosphorGreen.copy(alpha = 0.2f),
                selectedLabelColor = PhosphorGreen,
              ),
          )
          AchievementRarity.entries.forEach { rarity ->
            val col = rarityColor(rarity)
            val un = summary.rarityUnlocked[rarity] ?: 0
            val tot = summary.rarityTotals[rarity] ?: 0
            FilterChip(
              selected = selectedRarity == rarity,
              onClick = { selectedRarity = if (selectedRarity == rarity) null else rarity },
              label = {
                Text("${rarity.label} ($un/$tot)", style = MaterialTheme.typography.labelSmall)
              },
              colors =
                FilterChipDefaults.filterChipColors(
                  selectedContainerColor = col.copy(alpha = 0.22f),
                  selectedLabelColor = col,
                  labelColor = col.copy(alpha = 0.85f),
                ),
            )
          }
        }

        // Category Filter Chips
        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          FilterChip(
            selected = selectedCategory == null,
            onClick = { selectedCategory = null },
            label = { Text("TÜM KATEGORİLER", style = MaterialTheme.typography.labelSmall) },
          )
          AchievementCategory.entries.forEach { cat ->
            FilterChip(
              selected = selectedCategory == cat,
              onClick = { selectedCategory = if (selectedCategory == cat) null else cat },
              label = { Text(cat.label, style = MaterialTheme.typography.labelSmall) },
              colors =
                FilterChipDefaults.filterChipColors(
                  selectedContainerColor = BioAmber.copy(alpha = 0.2f),
                  selectedLabelColor = BioAmber,
                ),
            )
          }
        }

        // Achievement List (LazyColumn for silky 60fps with 1,000+ entries)
        if (filtered.isEmpty()) {
          Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Text(
              text = "Bu filtreye uygun başarım bulunamadı.",
              style = MaterialTheme.typography.bodyMedium,
              color = TelemetryMuted,
            )
          }
        } else {
          LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 8.dp),
          ) {
            items(items = filtered, key = { it.id }) { def ->
              val isUnlocked = unlockedMap.containsKey(def.id)
              AchievementRowCard(
                def = def,
                unlocked = isUnlocked,
                progress = def.currentProgress(stats),
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun AchievementRowCard(
  def: AchievementDef,
  unlocked: Boolean,
  progress: Long,
) {
  val accent = rarityColor(def.rarity)
  val isSecretLocked = def.rarity == AchievementRarity.SECRET && !unlocked
  val pct =
    if (unlocked) 1f
    else (progress.toFloat() / def.targetValue.coerceAtLeast(1L)).coerceIn(0f, 1f)

  Surface(
    color =
      if (unlocked) ObsidianBunker.copy(alpha = 0.94f)
      else ObsidianBunker.copy(alpha = 0.56f),
    shape = RoundedCornerShape(12.dp),
    border =
      BorderStroke(
        width = if (unlocked) 1.2.dp else 1.dp,
        color = if (unlocked) accent.copy(alpha = 0.72f) else BunkerBorder.copy(alpha = 0.65f),
      ),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Box(
        modifier =
          Modifier.size(40.dp)
            .background(
              if (unlocked) accent.copy(alpha = 0.18f) else BunkerSteel.copy(alpha = 0.8f),
              RoundedCornerShape(10.dp),
            ),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          imageVector =
            when {
              unlocked -> Icons.Default.CheckCircle
              isSecretLocked -> Icons.Default.VisibilityOff
              else -> Icons.Default.Lock
            },
          contentDescription = null,
          tint = if (unlocked) accent else TelemetryMuted,
          modifier = Modifier.size(20.dp),
        )
      }

      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Surface(
            color = accent.copy(alpha = if (unlocked) 0.22f else 0.12f),
            shape = RoundedCornerShape(5.dp),
          ) {
            Text(
              text = def.rarity.label,
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.Bold,
              color = accent,
              modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            )
          }
          Text(
            text = if (isSecretLocked) "??? (Gizli Başarım)" else def.title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = if (unlocked) Color.White else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.86f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
          )
          Text(
            text = "+${def.rarity.points}",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = if (unlocked) accent else TelemetryMuted,
          )
        }

        Text(
          text = if (isSecretLocked) def.hiddenHint else def.description,
          style = MaterialTheme.typography.bodySmall,
          color = TelemetryMuted,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )

        if (!isSecretLocked) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            LinearProgressIndicator(
              progress = { pct },
              color = if (unlocked) accent else PhosphorGreen.copy(alpha = 0.72f),
              trackColor = BunkerSteel,
              modifier = Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(3.dp)),
            )
            Text(
              text =
                if (unlocked) "TAMAMLANDI"
                else if (def.isLowerBetter) "HEDEF: ≤${def.targetValue}sn"
                else "${progress.coerceAtMost(def.targetValue)}/${def.targetValue}",
              style = MaterialTheme.typography.labelSmall,
              color = if (unlocked) accent else TelemetryMuted,
            )
          }
        }
      }
    }
  }
}

@Composable
fun AchievementUnlockToastOverlay(
  achievement: AchievementDef?,
  modifier: Modifier = Modifier,
) {
  AnimatedVisibility(
    visible = achievement != null,
    enter = slideInVertically(initialOffsetY = { -it }) + fadeIn(),
    exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut(),
    modifier = modifier,
  ) {
    achievement?.let { def ->
      val accent = rarityColor(def.rarity)
      Surface(
        color = ObsidianBunker.copy(alpha = 0.95f),
        border = BorderStroke(1.5.dp, accent),
        shape = RoundedCornerShape(14.dp),
        shadowElevation = 10.dp,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp).widthIn(max = 460.dp),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Box(
            modifier =
              Modifier.size(36.dp)
                .background(accent.copy(alpha = 0.2f), RoundedCornerShape(9.dp)),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              imageVector = Icons.Default.EmojiEvents,
              contentDescription = null,
              tint = accent,
              modifier = Modifier.size(20.dp),
            )
          }
          Column(modifier = Modifier.weight(1f)) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Text(
                text = "BAŞARIM AÇILDI!",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = PhosphorGreen,
              )
              Surface(color = accent.copy(alpha = 0.22f), shape = RoundedCornerShape(4.dp)) {
                Text(
                  text = def.rarity.label,
                  style = MaterialTheme.typography.labelSmall,
                  fontWeight = FontWeight.Bold,
                  color = accent,
                  modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                )
              }
            }
            Text(
              text = def.title,
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.Bold,
              color = Color.White,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = "${def.description} (+${def.rarity.points} Puan)",
              style = MaterialTheme.typography.bodySmall,
              color = TelemetryMuted,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }
    }
  }
}

private data class AchievementSummary(
  val total: Int,
  val unlocked: Int,
  val earnedPoints: Int,
  val totalPoints: Int,
  val rarityTotals: Map<AchievementRarity, Int>,
  val rarityUnlocked: Map<AchievementRarity, Int>,
)
