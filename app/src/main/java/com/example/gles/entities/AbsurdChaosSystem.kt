package com.example.gles.entities

import com.example.gles.engine.LgsQuizState
import com.example.gles.engine.NativeInteractPrompt
import com.example.gles.world.DoorEntity
import com.example.gles.world.DynamicPointLight
import com.example.gles.world.ElevatorHubState
import com.example.gles.world.StationMap
import com.example.gles.world.WorldXZ
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

enum class ChaosActorKind(
  val title: String,
  val subtitle: String,
  val auraHex: Int,
  val lethalOrChaser: Boolean,
) {
  SINEM("SİNEM", "Arkadaş Grubu VIP • Kaos Lideri", 0xff4081, false),
  OCU("ÖCÜ", "BÖÖ! Klasik Koridor Öcüsü", 0xffd600, true),
  KONGRE_BASKANI("KONGRE BAŞKANI", "Olağanüstü Oturum Delegesi", 0x2979ff, false),
  TUNG_SAHUR("TUNG TUNG SAHUR", "Sopalı Ahşap Efsane", 0xff9100, true),
  LIRILI_LARILA("LİRİLİ LARİLİ", "Terlikli Kaktüs Fil", 0x00e676, false),
  HOROR_BOCEGI("HOROR BÖCEĞİ", "DOKTOR YOK MU?!", 0x8d6e63, true),
  DOKTOR("DOKTOR", "Buradayım Hastam! (+40 Can)", 0x00e5ff, false),
  DIVA("DİVA", "Sahne Işığı & Gözlük", 0xe040fb, false),
  LULULU("LÜLÜLÜ", "Zıpzıp Gökkuşağı Kaosu", 0x18ffff, false),
  SCP_096("SCP-096", "Utangaç Adam (Yüzüne Bakma!)", 0xeceff1, true),
  SCP_001("SCP-001", "Kapı Bekçisi • Alev Kılıcı", 0xff3d00, true),
}

enum class ChaosPropKind(val title: String, val subtitle: String, val actionLabel: String) {
  KONGRE_KURSUSU("Kongre Kürsüsü", "Yaratıkları oylamayla dondur!", "OYLA"),
  KALEMLIK("Kalemlik", "Çantaya al (Fırlatmalı Sersemletici)", "AL"),
  UZUN_PARLAMENT("Uzun Parliament (1.8m)", "Efsanevi dev meme paketi!", "TEKMELE"),
  LGS_MAT_KITABI("LGS Matematik Kitabı", "Yeni Nesil Soru + LGS Denemesi!", "AÇ / AL"),
}

data class ChaosActor(
  val id: String,
  val kind: ChaosActorKind,
  var x: Float,
  var z: Float,
  var yaw: Float = 0f,
  var targetX: Float = x,
  var targetZ: Float = z,
  var waypointIdx: Int = 0,
  var stunTimer: Float = 0f,
  var rageTimer: Float = 0f,
  var soundCooldown: Float = 2f,
  var touchCooldown: Float = 0f,
)

data class ChaosProp(
  val id: String,
  val kind: ChaosPropKind,
  val x: Float,
  val z: Float,
  var collected: Boolean = false,
  var cooldownSec: Float = 0f,
)

interface ChaosEffectSink {
  fun onChaosBanner(text: String, durationSec: Float)
  fun onChaosSubtitle(speaker: String, text: String, accentHex: Int, durationSec: Float)
  fun onChaosSound(tag: String, wx: Float?, wz: Float?)
  fun onChaosHeal(hpDelta: Float, sanityDelta: Float, fullStamina: Boolean)
  fun onChaosFreezeMonsters(durationSec: Float)
  fun onChaosShockwave(wx: Float, wz: Float, colorHex: Int)
  fun onChaosHitPlayer(attackerName: String, damage: Float)
}

class AbsurdChaosSystem(
  val enabled: Boolean,
  val isHub: Boolean,
  seed: Int,
) {
  val actors = ArrayList<ChaosActor>()
  val props = ArrayList<ChaosProp>()

  var kalemlikCount: Int = if (enabled) 2 else 0
    private set
  var mathBookCount: Int = if (enabled) 1 else 0
    private set
  var discoFlash: Float = 0f
    private set
  var activeQuiz: LgsQuizState? = null
    private set
  private var quizTimerAccum = 0f
  private val rng = Random(seed xor 0x5A5A1337)

  private val waypoints: List<WorldXZ> = if (isHub) {
    listOf(
      WorldXZ(-5.5f, -4.5f),
      WorldXZ(3.5f, -4.5f),
      WorldXZ(3.5f, 6.5f),
      WorldXZ(-5.5f, 6.5f),
      WorldXZ(-1.0f, 1.0f),
      WorldXZ(0.5f, -2.5f),
      WorldXZ(-3.5f, 3.5f),
    )
  } else {
    listOf(
      StationMap.gridToWorld(6.5f, 3.5f),
      StationMap.gridToWorld(12.0f, 3.5f),
      StationMap.gridToWorld(11.0f, 8.0f),
      StationMap.gridToWorld(15.0f, 8.0f),
      StationMap.gridToWorld(10.5f, 12.0f),
      StationMap.gridToWorld(3.5f, 13.0f),
      StationMap.gridToWorld(4.5f, 17.0f),
      StationMap.gridToWorld(10.5f, 17.0f),
      StationMap.gridToWorld(15.5f, 17.0f),
      StationMap.gridToWorld(6.5f, 8.0f),
    )
  }

  private val lgsQuestions = listOf(
    Triple("2x + 6 = 18 ise x kaçtır?", listOf("4", "6", "8", "12"), 1),
    Triple("3² + 4² toplamının karekökü kaçtır?", listOf("5", "7", "12", "25"), 0),
    Triple("200 TL'lik Kalemlik %25 indirimle kaç TL?", listOf("120 TL", "140 TL", "150 TL", "175 TL"), 2),
    Triple("Bir üçgenin iç açıları toplamı kaç derecedir?", listOf("90°", "180°", "270°", "360°"), 1),
    Triple("120 sayfalık LGS kitabının %30'u kaç sayfa?", listOf("24", "30", "36", "40"), 2),
    Triple("4⁴ ÷ 4² işleminin sonucu kaçtır?", listOf("4", "8", "16", "64"), 2),
  )

  init {
    if (enabled) {
      spawnAll()
    }
  }

  private fun wp(idx: Int): WorldXZ = waypoints[idx % waypoints.size]

  private fun spawnAll() {
    val startBase = if (isHub) 0 else 1
    ChaosActorKind.entries.forEachIndexed { idx, kind ->
      val p = wp(startBase + idx)
      actors.add(
        ChaosActor(
          id = "chaos_${kind.name.lowercase()}",
          kind = kind,
          x = p.x,
          z = p.z,
          targetX = wp(startBase + idx + 2).x,
          targetZ = wp(startBase + idx + 2).z,
          waypointIdx = (startBase + idx + 2) % waypoints.size,
          soundCooldown = 1.5f + idx * 0.7f,
        )
      )
    }

    if (isHub) {
      props.add(ChaosProp("prop_kongre", ChaosPropKind.KONGRE_KURSUSU, -1.0f, -5.2f))
      props.add(ChaosProp("prop_parlament", ChaosPropKind.UZUN_PARLAMENT, 3.2f, -1.8f))
      props.add(ChaosProp("prop_kalemlik_1", ChaosPropKind.KALEMLIK, -4.8f, 2.2f))
      props.add(ChaosProp("prop_lgs_1", ChaosPropKind.LGS_MAT_KITABI, 2.8f, 4.2f))
    } else {
      val kPos = StationMap.gridToWorld(10.5f, 8.0f)
      val pPos = StationMap.gridToWorld(6.2f, 4.4f)
      val c1 = StationMap.gridToWorld(8.5f, 3.2f)
      val c2 = StationMap.gridToWorld(13.5f, 8.2f)
      val c3 = StationMap.gridToWorld(5.0f, 13.5f)
      val m1 = StationMap.gridToWorld(7.0f, 7.6f)
      val m2 = StationMap.gridToWorld(11.0f, 16.5f)
      props.add(ChaosProp("prop_kongre", ChaosPropKind.KONGRE_KURSUSU, kPos.x, kPos.z))
      props.add(ChaosProp("prop_parlament", ChaosPropKind.UZUN_PARLAMENT, pPos.x, pPos.z))
      props.add(ChaosProp("prop_kalemlik_1", ChaosPropKind.KALEMLIK, c1.x, c1.z))
      props.add(ChaosProp("prop_kalemlik_2", ChaosPropKind.KALEMLIK, c2.x, c2.z))
      props.add(ChaosProp("prop_kalemlik_3", ChaosPropKind.KALEMLIK, c3.x, c3.z))
      props.add(ChaosProp("prop_lgs_1", ChaosPropKind.LGS_MAT_KITABI, m1.x, m1.z))
      props.add(ChaosProp("prop_lgs_2", ChaosPropKind.LGS_MAT_KITABI, m2.x, m2.z))
    }
  }

  fun update(
    dt: Float,
    playerX: Float,
    playerZ: Float,
    camFwdX: Float,
    camFwdZ: Float,
    hiding: Boolean,
    doors: List<DoorEntity>?,
    sink: ChaosEffectSink,
  ) {
    if (!enabled) return
    discoFlash = max(0f, discoFlash - dt * 0.45f)

    // Tick LGS Quiz countdown if open
    activeQuiz?.let { quiz ->
      if (quiz.active) {
        quizTimerAccum += dt
        if (quizTimerAccum >= 1f) {
          quizTimerAccum -= 1f
          val nextSec = quiz.remainingSec - 1
          if (nextSec <= 0) {
            activeQuiz = null
            sink.onChaosBanner("LGS SÜRESİ BİTTİ! Matematik kitabı kaçtı!", 2.8f)
            sink.onChaosHeal(0f, -12f, false)
            sink.onChaosSound("ocu", null, null)
          } else {
            activeQuiz = quiz.copy(remainingSec = nextSec)
          }
        }
      }
    }

    for (p in props) {
      if (p.cooldownSec > 0f) p.cooldownSec = max(0f, p.cooldownSec - dt)
    }

    val bugActor = actors.firstOrNull { it.kind == ChaosActorKind.HOROR_BOCEGI }

    for (a in actors) {
      a.stunTimer = max(0f, a.stunTimer - dt)
      a.rageTimer = max(0f, a.rageTimer - dt)
      a.soundCooldown = max(0f, a.soundCooldown - dt)
      a.touchCooldown = max(0f, a.touchCooldown - dt)

      if (a.stunTimer > 0f) continue

      val distToPlayer = hypot(playerX - a.x, playerZ - a.z)

      // SCP-096 Look-At-Face Detection!
      if (a.kind == ChaosActorKind.SCP_096 && !isHub && !hiding && distToPlayer < 13.5f) {
        val toScpX = (a.x - playerX) / distToPlayer.coerceAtLeast(0.01f)
        val toScpZ = (a.z - playerZ) / distToPlayer.coerceAtLeast(0.01f)
        val lookDot = camFwdX * toScpX + camFwdZ * toScpZ
        if (lookDot > 0.80f && StationMap.hasLineOfSight(playerX, playerZ, a.x, a.z, doors)) {
          if (a.rageTimer <= 0.1f) {
            sink.onChaosBanner("SCP-096'NIN YÜZÜNE BAKTIN! ÇABUK KAÇ!", 3.2f)
            sink.onChaosSubtitle("SCP-096", "AAAAĞĞĞĞH!! YÜZÜME BAKTIN!!", 0xff5252, 3.0f)
            sink.onChaosSound("scp096", a.x, a.z)
          }
          a.rageTimer = 5.5f
        }
      }

      // Proximity funny callouts
      if (distToPlayer < 8.5f && a.soundCooldown <= 0f) {
        a.soundCooldown = when (a.kind) {
          ChaosActorKind.TUNG_SAHUR -> 4.2f
          ChaosActorKind.LULULU -> 3.6f
          ChaosActorKind.HOROR_BOCEGI -> 4.0f
          ChaosActorKind.DOKTOR -> 4.4f
          else -> 6.0f
        }
        when (a.kind) {
          ChaosActorKind.TUNG_SAHUR -> {
            sink.onChaosSound("tung", a.x, a.z)
            sink.onChaosSubtitle("TUNG TUNG SAHUR", "TUNG TUNG TUNG SAHUUUR! 🪵🏏", 0xff9100, 2.5f)
          }
          ChaosActorKind.LIRILI_LARILA -> {
            sink.onChaosSound("lirili", a.x, a.z)
            sink.onChaosSubtitle("LİRİLİ LARİLİ", "Lirilì Larilà! Çöl terlikli kaktüs fil geliyor! 🌵🐘", 0x00e676, 2.6f)
          }
          ChaosActorKind.HOROR_BOCEGI -> {
            sink.onChaosSound("ocu", a.x, a.z)
            sink.onChaosSubtitle("HOROR BÖCEĞİ", "DOKTOR YOK MUUU?! AĞĞĞ DOKTOR!! 🪳", 0xffab40, 2.6f)
          }
          ChaosActorKind.DOKTOR -> {
            sink.onChaosSound("doktor", a.x, a.z)
            sink.onChaosSubtitle("DOKTOR", "BURADAYIM HASTAM! Hamam böceğine acil müdahale! 🩺", 0x00e5ff, 2.6f)
          }
          ChaosActorKind.DIVA -> {
            discoFlash = 1.0f
            sink.onChaosSound("diva", a.x, a.z)
            sink.onChaosSubtitle("DİVA", "SAHNE BENİM TATLIM! ✨ Işıkları açın!", 0xe040fb, 2.5f)
          }
          ChaosActorKind.LULULU -> {
            sink.onChaosSound("lululu", a.x, a.z)
            sink.onChaosSubtitle("LÜLÜLÜ", "LÜLÜLÜLÜLÜLÜLÜ!! 🌀", 0x18ffff, 2.2f)
          }
          ChaosActorKind.OCU -> {
            sink.onChaosSound("ocu", a.x, a.z)
            sink.onChaosSubtitle("ÖCÜ", "BÖÖÖÖ! Öcü arkanda!", 0xffd600, 2.3f)
          }
          ChaosActorKind.SCP_001 -> {
            sink.onChaosSound("kongre", a.x, a.z)
            sink.onChaosSubtitle("SCP-001 (KAPI BEKÇİSİ)", "KUTSAL ALEV KILICI YAKLAŞIYOR! 🔥", 0xff3d00, 2.8f)
          }
          ChaosActorKind.SINEM -> {
            sink.onChaosSound("diva", a.x, a.z)
            sink.onChaosSubtitle("SİNEM", "Kankaa! Arkadaşlar bizi buraya koymuş, şoka bak! 💅", 0xff4081, 2.6f)
          }
          ChaosActorKind.KONGRE_BASKANI -> {
            sink.onChaosSound("kongre", a.x, a.z)
            sink.onChaosSubtitle("KONGRE BAŞKANI", "Delege yoklaması alınıyor, imza atın! 📜", 0x2979ff, 2.5f)
          }
          ChaosActorKind.SCP_096 -> {
            sink.onChaosSound("ocu", a.x, a.z)
            sink.onChaosSubtitle("SCP-096", "...hıçkırıyor... SAKIN YÜZÜNE BAKMA!", 0xeceff1, 2.4f)
          }
        }
      }

      // Target selection
      val speed = when (a.kind) {
        ChaosActorKind.SCP_096 -> if (a.rageTimer > 0f) 4.95f else 1.45f
        ChaosActorKind.TUNG_SAHUR -> if (!isHub && distToPlayer < 10f && !hiding) 3.45f else 2.25f
        ChaosActorKind.HOROR_BOCEGI -> 3.65f
        ChaosActorKind.DOKTOR -> 3.35f
        ChaosActorKind.LULULU -> 3.20f
        ChaosActorKind.OCU -> if (!isHub && distToPlayer < 9f && !hiding) 3.25f else 2.15f
        ChaosActorKind.SCP_001 -> 2.10f
        ChaosActorKind.SINEM, ChaosActorKind.DIVA, ChaosActorKind.KONGRE_BASKANI, ChaosActorKind.LIRILI_LARILA -> 2.05f
      }

      val chasingPlayer = !isHub && !hiding && (
        (a.kind == ChaosActorKind.SCP_096 && a.rageTimer > 0f) ||
          ((a.kind == ChaosActorKind.TUNG_SAHUR || a.kind == ChaosActorKind.OCU || a.kind == ChaosActorKind.SCP_001) &&
            distToPlayer < 9.5f && StationMap.hasLineOfSight(a.x, a.z, playerX, playerZ, doors))
        )

      if (chasingPlayer) {
        a.targetX = playerX
        a.targetZ = playerZ
      } else if (a.kind == ChaosActorKind.DOKTOR && bugActor != null) {
        a.targetX = bugActor.x
        a.targetZ = bugActor.z
      } else {
        val wp = wp(a.waypointIdx)
        a.targetX = wp.x
        a.targetZ = wp.z
        if (hypot(a.targetX - a.x, a.targetZ - a.z) < 1.15f) {
          a.waypointIdx = (a.waypointIdx + 1) % waypoints.size
        }
      }

      stepActor(a, speed, dt, doors)

      // Chaos touch knock/hit
      if (!isHub && !hiding && a.kind.lethalOrChaser && distToPlayer < 1.25f && a.touchCooldown <= 0f) {
        a.touchCooldown = 4.0f
        a.stunTimer = 2.2f
        val dmg = when (a.kind) {
          ChaosActorKind.SCP_096 -> 32f
          ChaosActorKind.SCP_001 -> 30f
          ChaosActorKind.TUNG_SAHUR -> 22f
          ChaosActorKind.OCU -> 18f
          ChaosActorKind.HOROR_BOCEGI -> 12f
          else -> 15f
        }
        sink.onChaosHitPlayer(a.kind.title, dmg)
      }
    }
  }

  private fun stepActor(a: ChaosActor, speed: Float, dt: Float, doors: List<DoorEntity>?) {
    val dest = if (isHub) {
      WorldXZ(a.targetX, a.targetZ)
    } else {
      val curG = StationMap.worldToGrid(a.x, a.z)
      val tgtG = StationMap.worldToGrid(a.targetX, a.targetZ)
      val nextCell = StationMap.findNextStepBFS(curG.gx, curG.gz, tgtG.gx, tgtG.gz, doors)
      if (nextCell != null) StationMap.gridToWorld(nextCell.gx, nextCell.gz) else WorldXZ(a.targetX, a.targetZ)
    }
    val dx = dest.x - a.x
    val dz = dest.z - a.z
    val len = hypot(dx, dz)
    if (len > 0.05f) {
      val step = min(len, speed * dt)
      a.x += (dx / len) * step
      a.z += (dz / len) * step
      a.yaw = atan2(dx, dz)
    }
  }

  fun evaluatePrompt(playerX: Float, playerZ: Float): NativeInteractPrompt? {
    if (!enabled) return null
    var bestDist = 2.65f
    var prompt: NativeInteractPrompt? = null

    for (p in props) {
      if (p.collected || p.cooldownSec > 0f) continue
      val d = hypot(p.x - playerX, p.z - playerZ)
      if (d < bestDist) {
        bestDist = d
        prompt = NativeInteractPrompt(
          kind = "CHAOS_PROP:${p.kind.name}",
          targetId = p.id,
          title = p.kind.title,
          subtitle = p.kind.subtitle,
          actionLabel = p.kind.actionLabel,
        )
      }
    }

    for (a in actors) {
      if (a.kind == ChaosActorKind.SCP_096 || a.kind == ChaosActorKind.SCP_001) continue
      val d = hypot(a.x - playerX, a.z - playerZ)
      if (d < bestDist) {
        bestDist = d
        val actLabel = when (a.kind) {
          ChaosActorKind.DOKTOR -> "TEDAVİ OL"
          ChaosActorKind.KONGRE_BASKANI -> "OY VER"
          else -> "KONUŞ"
        }
        prompt = NativeInteractPrompt(
          kind = "CHAOS_ACTOR:${a.kind.name}",
          targetId = a.id,
          title = a.kind.title,
          subtitle = a.kind.subtitle,
          actionLabel = actLabel,
        )
      }
    }
    return prompt
  }

  fun handleInteract(kind: String, targetId: String, sink: ChaosEffectSink): Boolean {
    if (!enabled) return false
    if (kind.startsWith("CHAOS_PROP:")) {
      val prop = props.firstOrNull { it.id == targetId && !it.collected } ?: return false
      when (prop.kind) {
        ChaosPropKind.KALEMLIK -> {
          prop.collected = true
          kalemlikCount = (kalemlikCount + 2).coerceAtMost(9)
          sink.onChaosSound("quiz", prop.x, prop.z)
          sink.onChaosBanner("KALEMLİK ALINDI! (Çantada $kalemlikCount adet)", 2.8f)
        }
        ChaosPropKind.KONGRE_KURSUSU -> {
          prop.cooldownSec = 8.0f
          sink.onChaosSound("kongre", prop.x, prop.z)
          sink.onChaosFreezeMonsters(5.5f)
          actors.forEach { if (it.kind.lethalOrChaser) it.stunTimer = max(it.stunTimer, 5.5f) }
          sink.onChaosShockwave(prop.x, prop.z, 0x2979ff)
          sink.onChaosSubtitle("KONGRE KÜRSÜSÜ", "OY BİRLİĞİYLE KARAR: Tüm canavarlar 5.5 saniye donduruldu!", 0x2979ff, 3.6f)
          sink.onChaosBanner("OLAĞANÜSTÜ KONGRE KARARI: YARATIKLAR DURDURULDU!", 3.2f)
        }
        ChaosPropKind.UZUN_PARLAMENT -> {
          prop.cooldownSec = 7.0f
          sink.onChaosSound("diva", prop.x, prop.z)
          sink.onChaosHeal(0f, 15f, fullStamina = true)
          sink.onChaosShockwave(prop.x, prop.z, 0x1e88e5)
          sink.onChaosBanner("UZUN PARLAMENT (1.8m) TEKMELENDİ! Nefes & Enerji %100!", 3.0f)
        }
        ChaosPropKind.LGS_MAT_KITABI -> {
          prop.collected = true
          mathBookCount = (mathBookCount + 1).coerceAtMost(5)
          openRandomLgsQuiz(sink)
        }
      }
      return true
    }

    if (kind.startsWith("CHAOS_ACTOR:")) {
      val actor = actors.firstOrNull { it.id == targetId } ?: return false
      when (actor.kind) {
        ChaosActorKind.SINEM -> {
          sink.onChaosSound("diva", actor.x, actor.z)
          sink.onChaosHeal(15f, 25f, true)
          kalemlikCount = (kalemlikCount + 1).coerceAtMost(9)
          sink.onChaosSubtitle("SİNEM", "Kanka hiç korkma, al bu Kalemlik'i! Diva enerjisiyle çıkıyoruz buradan! 💅✨", 0xff4081, 3.8f)
        }
        ChaosActorKind.DOKTOR -> {
          sink.onChaosSound("doktor", actor.x, actor.z)
          sink.onChaosHeal(40f, 25f, true)
          sink.onChaosSubtitle("DOKTOR", "Hamam böceğini bırakıp sana baktım! +40 Can & +25 Akıl Sağlığı!", 0x00e5ff, 3.4f)
        }
        ChaosActorKind.DIVA -> {
          discoFlash = 1.0f
          sink.onChaosSound("diva", actor.x, actor.z)
          sink.onChaosHeal(10f, 30f, true)
          sink.onChaosSubtitle("DİVA", "Flaşlar patlasın tatlım! Akıl sağlığın yerine geldi! ✨", 0xe040fb, 3.2f)
        }
        ChaosActorKind.KONGRE_BASKANI -> {
          sink.onChaosSound("kongre", actor.x, actor.z)
          sink.onChaosFreezeMonsters(4.5f)
          sink.onChaosSubtitle("KONGRE BAŞKANI", "Delege oyu kabul edildi! Canavarlara 4.5sn mola verildi!", 0x2979ff, 3.2f)
        }
        ChaosActorKind.LIRILI_LARILA -> {
          sink.onChaosSound("lirili", actor.x, actor.z)
          sink.onChaosHeal(10f, 15f, true)
          sink.onChaosSubtitle("LİRİLİ LARİLİ", "Terlikli kaktüs fil sana şans üfledi! 🌵🐘", 0x00e676, 3.0f)
        }
        ChaosActorKind.LULULU -> {
          sink.onChaosSound("lululu", actor.x, actor.z)
          sink.onChaosBanner("LÜLÜLÜLÜLÜLÜ! +1 Kalemlik!", 2.4f)
          kalemlikCount = (kalemlikCount + 1).coerceAtMost(9)
        }
        else -> {
          sink.onChaosSound("ocu", actor.x, actor.z)
          sink.onChaosBanner("${actor.kind.title}: BÖÖ!", 2.0f)
        }
      }
      return true
    }
    return false
  }

  private fun openRandomLgsQuiz(sink: ChaosEffectSink) {
    val q = lgsQuestions[rng.nextInt(lgsQuestions.size)]
    quizTimerAccum = 0f
    activeQuiz = LgsQuizState(
      active = true,
      question = q.first,
      options = q.second,
      correctIndex = q.third,
      remainingSec = 12,
    )
    sink.onChaosSound("quiz", null, null)
    sink.onChaosBanner("ACİL LGS MATEMATİK DENEMESİ BAŞLADI!", 2.5f)
  }

  fun answerQuiz(optionIndex: Int, sink: ChaosEffectSink) {
    val q = activeQuiz ?: return
    activeQuiz = null
    if (optionIndex == q.correctIndex) {
      kalemlikCount = (kalemlikCount + 1).coerceAtMost(9)
      sink.onChaosSound("lirili", null, null)
      sink.onChaosHeal(35f, 35f, true)
      sink.onChaosBanner("DOĞRU CEVAP! Fen Lisesi Bonusu: +35 Can, +35 Akıl & +1 Kalemlik!", 3.5f)
    } else {
      sink.onChaosSound("ocu", null, null)
      sink.onChaosHeal(0f, -15f, false)
      sink.onChaosBanner("YANLIŞ ŞIK! LGS stresi bastı (-15 Akıl Sağlığı)!", 3.0f)
    }
  }

  fun throwKalemlik(playerX: Float, playerZ: Float, sink: ChaosEffectSink): Boolean {
    if (!enabled || kalemlikCount <= 0) return false
    kalemlikCount--
    sink.onChaosSound("tung", playerX, playerZ)
    sink.onChaosShockwave(playerX, playerZ, 0xffd600)
    actors.forEach {
      if (hypot(it.x - playerX, it.z - playerZ) < 12f) {
        it.stunTimer = max(it.stunTimer, 6.5f)
      }
    }
    sink.onChaosFreezeMonsters(6.5f)
    sink.onChaosBanner("KALEMLİK FIRLATILDI! Renkli kalem yağmuru her şeyi 6.5sn dondurdu!", 3.0f)
    return true
  }

  fun throwMathBook(playerX: Float, playerZ: Float, sink: ChaosEffectSink): Boolean {
    if (!enabled || mathBookCount <= 0) return false
    mathBookCount--
    sink.onChaosSound("kongre", playerX, playerZ)
    sink.onChaosShockwave(playerX, playerZ, 0xff1744)
    actors.forEach {
      if (hypot(it.x - playerX, it.z - playerZ) < 14f) {
        it.stunTimer = max(it.stunTimer, 8.0f)
      }
    }
    sink.onChaosFreezeMonsters(8.0f)
    sink.onChaosBanner("LGS MATEMATİK KİTABI FIRLATILDI! Yeni nesil soru şoku: 8sn sersemletme!", 3.2f)
    return true
  }

  fun collectLights(outLights: MutableList<DynamicPointLight>) {
    if (!enabled) return
    for (a in actors) {
      if (a.kind == ChaosActorKind.DIVA || a.kind == ChaosActorKind.SCP_001 ||
        a.kind == ChaosActorKind.SINEM || a.kind == ChaosActorKind.LULULU
      ) {
        val c = com.example.gles.core.Color3.fromHex(a.kind.auraHex)
        val intensity = if (a.kind == ChaosActorKind.SCP_001) 2.8f else 1.6f
        outLights.add(DynamicPointLight(a.x, 1.9f, a.z, c.r, c.g, c.b, intensity, 8.5f))
      }
    }
  }
}
