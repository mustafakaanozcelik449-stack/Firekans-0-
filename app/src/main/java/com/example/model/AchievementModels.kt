package com.example.model

enum class AchievementRarity(
  val label: String,
  val points: Int,
) {
  COMMON("SIRADAN", 10),
  RARE("NADİR", 25),
  EPIC("DESTANSI", 50),
  LEGENDARY("EFSANEVİ", 100),
  SECRET("GİZLİ", 120),
}

enum class AchievementCategory(val label: String) {
  ESCAPE("Kaçış & Hız"),
  STEALTH("Gizlilik & Av"),
  GEAR("Teçhizat & Silah"),
  EXPLORATION("Keşif & Dosya"),
  SURVIVAL("Dayanıklılık"),
  COOP("Eşli Operasyon"),
  SECRET("Gizli Anomaliler"),
}

data class AchievementDef(
  val id: String,
  val title: String,
  val description: String,
  val rarity: AchievementRarity,
  val category: AchievementCategory,
  val statKey: String,
  val targetValue: Long,
  val isLowerBetter: Boolean = false,
  val hiddenHint: String = "Gizli Başarım — İstasyonda özel bir koşulu gerçekleştir.",
) {
  fun currentProgress(stats: Map<String, Long>): Long {
    val raw = stats[statKey] ?: 0L
    return if (isLowerBetter) {
      if (raw in 1..targetValue) targetValue else 0L
    } else {
      raw.coerceAtLeast(0L)
    }
  }

  fun isSatisfied(stats: Map<String, Long>): Boolean {
    val raw = stats[statKey] ?: 0L
    return if (isLowerBetter) {
      raw in 1..targetValue
    } else {
      raw >= targetValue
    }
  }
}
