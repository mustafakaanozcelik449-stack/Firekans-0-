package com.example.gles.world

import com.example.gles.core.GlMath
import com.example.gles.core.Mulberry32
import com.example.gles.core.Vec3
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

enum class FloorSurface {
  CONCRETE,
  METAL,
  TILE,
  PUDDLE,
}

enum class SupplyType {
  BATTERY,
  MEDKIT,
  FLARE,
  TASER,
  PILL,
}

data class GridCell(val gx: Int, val gz: Int)

data class WorldXZ(val x: Float, val z: Float)

data class PuddleZone(
  val x: Float,
  val z: Float,
  val radius: Float,
  val radiusSq: Float,
  val rotY: Float,
)

data class RoomLightSpec(
  val gx: Float,
  val gz: Float,
  val x: Float,
  val z: Float,
  val colorHex: Int,
  val intensity: Float,
  val range: Float,
  val flicker: Boolean,
  val rotY: Float,
  val phase: Float,
)

data class BulkheadSpec(
  val x: Float,
  val y: Float,
  val z: Float,
  val rotY: Float,
  val colorHex: Int,
  val intensity: Float,
  val flicker: Boolean,
  val phase: Float,
)

data class AlarmBeaconSpec(
  val cx: Float,
  val cz: Float,
)

data class CeilingVentSpec(
  val x: Float,
  val z: Float,
  val rotY: Float = 0f,
)

data class RoomSignSpec(
  val x: Float,
  val z: Float,
  val rotY: Float,
  val title: String,
  val accentHex: Int,
)

data class DoorEntity(
  val id: String,
  val x: Float,
  val z: Float,
  val rotY: Float,
  val reqKeycard: Int,
  var unlocked: Boolean,
  val lockGroup: String?,
  val title: String,
  val accentHex: Int,
  val gridCells: List<GridCell>,
  var isOpen: Boolean = false,
  var openProgress: Float = 0f,
  var breachCooldown: Float = 0f,
)

data class LockerEntity(
  val id: String,
  val x: Float,
  val z: Float,
  val exitX: Float,
  val exitZ: Float,
  val yaw: Float,
  var openProgress: Float = 0f,
  var swingTimer: Float = 0f,
)

data class LoreEntity(
  val id: String,
  val speaker: String,
  val lines: List<String>,
  val x: Float,
  val z: Float,
  var collected: Boolean = false,
)

data class FuseEntity(
  val id: String,
  val x: Float,
  val z: Float,
  var collected: Boolean = false,
)

data class ClueEntity(
  val id: String,
  val slotIndex: Int,
  val digit: Char,
  val x: Float,
  val z: Float,
  var discovered: Boolean = false,
)

data class KeycardEntity(
  val id: String,
  val level: Int,
  val label: String,
  val x: Float,
  val y: Float,
  val z: Float,
  val colorHex: Int,
  var collected: Boolean = false,
)

data class SupplyEntity(
  val id: String,
  val type: SupplyType,
  val x: Float,
  val z: Float,
  var collected: Boolean = false,
)

data class WallDecalSpec(
  val x: Float,
  val y: Float,
  val z: Float,
  val rotY: Float,
  val mainText: String,
  val subText: String,
  val isUv: Boolean,
)

data class EffectEmitterCoord(
  val x: Float,
  val y: Float,
  val z: Float,
  val colorHex: Int,
)

data class NpcRewardSpec(
  val type: String,
  val amount: Int,
)

data class NpcSpec(
  val id: String,
  val name: String,
  val role: String,
  val x: Float,
  val z: Float,
  val rotY: Float,
  val coatColorHex: Int,
  val accentColorHex: Int,
  val badgeHex: Int,
  val skinHex: Int,
  val skinShadeHex: Int,
  val hairColorHex: Int,
  val hairStyle: String,
  val eyeColorHex: Int,
  val beard: Boolean = false,
  val bandaged: Boolean = false,
  val headset: Boolean = false,
  val stethoscope: Boolean = false,
  val helmet: Boolean = false,
  val glasses: Boolean = false,
  val propType: String,
  val weaponType: String,
  val weaponColorHex: Int,
  val combatDuration: Float,
  val seated: Boolean,
  val reward: NpcRewardSpec,
  val lines: List<String>,
  val combatLines: List<String>,
  val sacrificeLine: String,
)

data class DynamicPointLight(
  var x: Float,
  var y: Float,
  var z: Float,
  var r: Float,
  var g: Float,
  var b: Float,
  var intensity: Float,
  var range: Float,
)

class StationWorldState(val seed: Int) {
  val exitCode: String
  val airlockPos: WorldXZ = StationMap.gridToWorld(10.5f, 18f)
  val panelPos: WorldXZ = StationMap.gridToWorld(19f, 13f)
  val serverTerminalPos: WorldXZ = StationMap.gridToWorld(10.5f, 13f)
  val secDeskPos: WorldXZ = StationMap.gridToWorld(2f, 2f)
  val archPos: WorldXZ = StationMap.gridToWorld(8.6f, 3.5f)
  val morgTablePos: WorldXZ = StationMap.gridToWorld(19f, 3f)
  val bioTankPos: WorldXZ = StationMap.gridToWorld(1.5f, 13f)
  val genTurbinePos: WorldXZ = StationMap.gridToWorld(16.5f, 13f)
  val fallenGuardPos: WorldXZ = StationMap.gridToWorld(14.3f, 4.8f)

  val hospitalBedPositions = listOf(
    StationMap.gridToWorld(12f, 1f),
    StationMap.gridToWorld(15f, 1f),
  )

  val serverRackPositions = listOf(
    StationMap.gridToWorld(8f, 12f),
    StationMap.gridToWorld(13f, 12f),
  )

  val stainPositions: List<Pair<WorldXZ, Float>>
  val puddleZones: List<PuddleZone>
  val roomLights: List<RoomLightSpec>
  val bulkheads: List<BulkheadSpec>
  val alarmBeacons: List<AlarmBeaconSpec>
  val ceilingVents: List<CeilingVentSpec>
  val roomSigns: List<RoomSignSpec>
  val doors: List<DoorEntity>
  val lockers: List<LockerEntity>
  val loreItems: List<LoreEntity>
  val fuseItems: List<FuseEntity>
  val clueItems: List<ClueEntity>
  val keycards: List<KeycardEntity>
  val supplyItems: List<SupplyEntity>
  val wallDecals: List<WallDecalSpec>
  val dustPositions: FloatArray
  val steamVentCoords: List<EffectEmitterCoord>
  val sparkCoords: List<EffectEmitterCoord>
  val npcSpecs: List<NpcSpec>

  val patrolWaypoints: List<WorldXZ>
  val stalkerWaypoints: List<WorldXZ>
  val crawlerWaypoints: List<WorldXZ>
  val enforcerWaypoints: List<WorldXZ>
  val ceilingWaypoints: List<WorldXZ>

  var airlockOpen: Boolean = false
  var airlockProgress: Float = 0f
  var fusesInstalled: Int = 0
  var serverActive: Boolean = false
  var uvModeActive: Boolean = false

  init {
    val rng = Mulberry32(seed)

    stainPositions = listOf(
      StationMap.gridToWorld(11f, 3f),
      StationMap.gridToWorld(19f, 3f),
      StationMap.gridToWorld(8f, 8f),
      StationMap.gridToWorld(3f, 13f),
      StationMap.gridToWorld(10.5f, 17f),
    ).map { it to (rng.nextFloat() * GlMath.TWO_PI) }

    val puddleCoords = listOf(
      5.5f to 3.8f,
      9.5f to 8.5f,
      14.5f to 8.6f,
      4.2f to 13.5f,
      16.5f to 13.8f,
      10.5f to 16.5f,
      18.5f to 4.2f,
      17.2f to 12.4f,
    )
    puddleZones = puddleCoords.mapIndexed { idx, (gx, gz) ->
      val p = StationMap.gridToWorld(gx, gz)
      val rad = 1.15f + (idx % 3) * 0.35f
      val effRad = rad * 1.05f
      PuddleZone(p.x, p.z, effRad, effRad * effRad, idx * 1.1f)
    }

    val rawLights = listOf(
      Triple(4.5f to 3.5f, 0x7effbe, Triple(4.8f, 15.5f, false to 0f)),
      Triple(7.5f to 4.0f, 0x9ad8eb, Triple(3.1f, 11.5f, true to GlMath.HALF_PI)),
      Triple(12.5f to 3.0f, 0xb0d8eb, Triple(2.6f, 11.0f, true to 0f)),
      Triple(18.8f to 3.5f, 0x78c4ff, Triple(2.8f, 10.5f, false to GlMath.HALF_PI)),
      Triple(4.5f to 8.5f, 0xd4e8f0, Triple(2.4f, 10.5f, true to 0f)),
      Triple(11.0f to 8.5f, 0xd4e8f0, Triple(2.5f, 11.0f, false to 0f)),
      Triple(17.5f to 8.5f, 0xffb76b, Triple(2.4f, 10.5f, true to 0f)),
      Triple(3.5f to 13.0f, 0x6effb2, Triple(2.9f, 11.0f, false to GlMath.HALF_PI)),
      Triple(10.5f to 13.0f, 0x78dcff, Triple(3.0f, 11.5f, false to 0f)),
      Triple(17.5f to 13.0f, 0xffb347, Triple(3.2f, 12.0f, false to GlMath.HALF_PI)),
      Triple(10.5f to 17.0f, 0xff5e52, Triple(2.8f, 11.0f, true to 0f)),
      Triple(10.5f to 19.0f, 0x45ff94, Triple(3.4f, 10.0f, false to 0f)),
    )
    roomLights = rawLights.mapIndexed { idx, (pos, col, cfg) ->
      val wp = StationMap.gridToWorld(pos.first, pos.second)
      RoomLightSpec(
        gx = pos.first,
        gz = pos.second,
        x = wp.x,
        z = wp.z,
        colorHex = col,
        intensity = cfg.first,
        range = cfg.second,
        flicker = cfg.third.first,
        rotY = cfg.third.second,
        phase = idx * 2.17f,
      )
    }

    val halfCell = StationMap.CELL_SIZE * 0.5f + 0.04f
    bulkheads = listOf(
      BulkheadSpec(StationMap.gridToWorld(4f, 0f).x, 2.65f, StationMap.gridToWorld(4f, 0f).z + halfCell, 0f, 0x39ff88, 2.6f, false, 1.4f),
      BulkheadSpec(StationMap.gridToWorld(12f, 0f).x, 2.65f, StationMap.gridToWorld(12f, 0f).z + halfCell, 0f, 0xffb74d, 2.2f, true, 4.5f),
      BulkheadSpec(StationMap.gridToWorld(19f, 0f).x, 2.65f, StationMap.gridToWorld(19f, 0f).z + halfCell, 0f, 0x64b5f6, 2.3f, false, 7.6f),
      BulkheadSpec(StationMap.gridToWorld(0f, 8.5f).x + halfCell, 2.65f, StationMap.gridToWorld(0f, 8.5f).z, GlMath.HALF_PI, 0xffa726, 2.5f, false, 10.7f),
      BulkheadSpec(StationMap.gridToWorld(21f, 13f).x - halfCell, 2.65f, StationMap.gridToWorld(21f, 13f).z, -GlMath.HALF_PI, 0xffb300, 2.8f, false, 13.8f),
      BulkheadSpec(StationMap.gridToWorld(9f, 18f).x, 2.75f, StationMap.gridToWorld(9f, 18f).z - halfCell, kotlin.math.PI.toFloat(), 0xff3b30, 3.0f, true, 16.9f),
      BulkheadSpec(StationMap.gridToWorld(12f, 18f).x, 2.75f, StationMap.gridToWorld(12f, 18f).z - halfCell, kotlin.math.PI.toFloat(), 0xff3b30, 3.0f, true, 20.0f),
    )

    alarmBeacons = listOf(
      StationMap.gridToWorld(10.5f, 8.5f),
      StationMap.gridToWorld(10.5f, 17f),
    ).map { AlarmBeaconSpec(it.x, it.z) }

    ceilingVents = listOf(
      Triple(6.5f, 3.5f, 0f),
      Triple(12.5f, 3.5f, GlMath.HALF_PI),
      Triple(5.5f, 8.5f, 0f),
      Triple(10.5f, 8.5f, 0f),
      Triple(15.5f, 8.5f, 0f),
      Triple(4.0f, 13.0f, GlMath.HALF_PI),
      Triple(10.5f, 13.0f, 0f),
      Triple(17.5f, 13.0f, GlMath.HALF_PI),
      Triple(7.5f, 17.0f, 0f),
      Triple(14.5f, 17.0f, 0f),
    ).map { (gx, gz, rot) ->
      val p = StationMap.gridToWorld(gx, gz)
      CeilingVentSpec(p.x, p.z, rot)
    }

    roomSigns = listOf(
      RoomSignSpec(StationMap.gridToWorld(9f, 3.5f).x, StationMap.gridToWorld(9f, 3.5f).z, -GlMath.HALF_PI, "KARANTİNA KOĞUŞU", 0x39ff88),
      RoomSignSpec(StationMap.gridToWorld(16f, 3.5f).x, StationMap.gridToWorld(16f, 3.5f).z, -GlMath.HALF_PI, "MORG // -04°C", 0x70b8ff),
      RoomSignSpec(StationMap.gridToWorld(3.5f, 10f).x, StationMap.gridToWorld(3.5f, 10f).z, 0f, "TIBBİ LAB", 0x39ff88),
      RoomSignSpec(StationMap.gridToWorld(10.5f, 10f).x, StationMap.gridToWorld(10.5f, 10f).z, 0f, "SUNUCU SALONU", 0x80d8ff),
      RoomSignSpec(StationMap.gridToWorld(17.5f, 10f).x, StationMap.gridToWorld(17.5f, 10f).z, 0f, "JENERATÖR HOLÜ", 0xf5a623),
      RoomSignSpec(StationMap.gridToWorld(10.5f, 17.3f).x, StationMap.gridToWorld(10.5f, 17.3f).z, kotlin.math.PI.toFloat(), "TAHLİYE HANGARI", 0xff5252),
    )

    doors = listOf(
      DoorEntity("door_ward", StationMap.gridToWorld(9f, 3.5f).x, StationMap.gridToWorld(9f, 3.5f).z, GlMath.HALF_PI, 0, true, null, "KARANTİNA KOĞUŞU", 0x39ff88, listOf(GridCell(9, 3), GridCell(9, 4))),
      DoorEntity("door_morg_w", StationMap.gridToWorld(16f, 3.5f).x, StationMap.gridToWorld(16f, 3.5f).z, GlMath.HALF_PI, 1, false, "MORG_LV1", "MORG // SVY-1", 0x29b6f6, listOf(GridCell(16, 3), GridCell(16, 4))),
      DoorEntity("door_morg_s", StationMap.gridToWorld(18.5f, 7f).x, StationMap.gridToWorld(18.5f, 7f).z, 0f, 1, false, "MORG_LV1", "MORG // SVY-1", 0x29b6f6, listOf(GridCell(18, 7), GridCell(19, 7))),
      DoorEntity("door_medlab_n", StationMap.gridToWorld(3.5f, 10f).x, StationMap.gridToWorld(3.5f, 10f).z, 0f, 0, true, null, "TIBBİ LAB", 0x39ff88, listOf(GridCell(3, 10), GridCell(4, 10))),
      DoorEntity("door_server_n", StationMap.gridToWorld(10.5f, 10f).x, StationMap.gridToWorld(10.5f, 10f).z, 0f, 0, true, null, "SUNUCU SALONU", 0x80d8ff, listOf(GridCell(10, 10), GridCell(11, 10))),
      DoorEntity("door_gen_n", StationMap.gridToWorld(17.5f, 10f).x, StationMap.gridToWorld(17.5f, 10f).z, 0f, 2, false, "GEN_LV2", "JENERATÖR // SVY-2", 0xff5252, listOf(GridCell(17, 10), GridCell(18, 10))),
      DoorEntity("door_gen_s", StationMap.gridToWorld(17.5f, 16f).x, StationMap.gridToWorld(17.5f, 16f).z, 0f, 2, false, "GEN_LV2", "JENERATÖR // SVY-2", 0xff5252, listOf(GridCell(17, 16), GridCell(18, 16))),
    )

    val lockerSpecs = listOf(
      Triple(10f, 5f, 0f),
      Triple(17f, 6f, 0f),
      Triple(4f, 15f, -GlMath.HALF_PI),
      Triple(13f, 15f, kotlin.math.PI.toFloat()),
      Triple(15f, 17f, -GlMath.HALF_PI),
    )
    lockers = lockerSpecs.mapIndexed { idx, (gx, gz, rotY) ->
      val p = StationMap.gridToWorld(gx, gz)
      val lx = p.x + if (rotY == -GlMath.HALF_PI) 0.9f else 0f
      val lz = p.z + when (rotY) {
        0f -> -0.9f
        kotlin.math.PI.toFloat() -> 0.9f
        else -> 0f
      }
      LockerEntity("locker_$idx", lx, lz, p.x, p.z, rotY)
    }

    loreItems = listOf(
      LoreEntity(
        "lore_0",
        "KOMUTA MERKEZİ",
        listOf(
          "Kayıt #01: Karantina İstasyonu ile tüm iletişim 72 saat önce kesildi.",
          "Operatör, Jeneratör’e 3 sigortayı tak, Sunucu’yu aç ve Tahliye şifresini bul.",
        ),
        StationMap.gridToWorld(2f, 3f).x,
        StationMap.gridToWorld(2f, 3f).z,
      ),
      LoreEntity(
        "lore_1",
        "DR. SELİN // KARANTİNA",
        listOf(
          "Kayıt #02: Yankı-01 sadece insan etini değil, ses frekanslarını da kopyalıyor...",
          "Telsizden arkadaşınızın sesini duyarsanız sakın koşarak yaklaşmayın!",
        ),
        StationMap.gridToWorld(13f, 2f).x,
        StationMap.gridToWorld(13f, 2f).z,
      ),
      LoreEntity(
        "lore_2",
        "GÜVENLİK ŞEFİ ARAS",
        listOf(
          "Kayıt #03: Alt katta Gölge-04 serbest kaldı! Tamamen kör ama her adımı duyuyor.",
          "Yanından geçerken mutlaka EĞİL ya da metal dolapların içine saklan!",
        ),
        StationMap.gridToWorld(19f, 4f).x,
        StationMap.gridToWorld(19f, 4f).z,
      ),
      LoreEntity(
        "lore_3",
        "DR. SELİN // SON MESAJ",
        listOf(
          "Kayıt #04: Tahliye kilidini sıfırladık. Sunucu salonundan gücü verdiğiniz an sirenler çalacak.",
          "Dev hangar kapısı açıldığında arkanıza bakmadan Tahliye Hangarı’na koşun!",
        ),
        StationMap.gridToWorld(3f, 12f).x,
        StationMap.gridToWorld(3f, 12f).z,
      ),
    )

    val dustCount = 320
    dustPositions = FloatArray(dustCount * 3)
    val totalW = 22f * StationMap.CELL_SIZE
    val totalH = 21f * StationMap.CELL_SIZE
    for (i in 0 until dustCount) {
      dustPositions[i * 3] = (rng.nextFloat() - 0.5f) * (totalW - 4f)
      dustPositions[i * 3 + 1] = 0.3f + rng.nextFloat() * (StationMap.WALL_HEIGHT - 0.8f)
      dustPositions[i * 3 + 2] = (rng.nextFloat() - 0.5f) * (totalH - 4f)
    }

    exitCode = (0 until 4).joinToString("") { rng.nextInt(10).toString() }

    val fuseCandidates = listOf(
      10f to 1f, 13f to 5f, 19f to 2f, 3f to 12f,
      5f to 15f, 8f to 13f, 16f to 15f, 19f to 12f,
    )
    fuseItems = rng.shuffle(fuseCandidates).take(3).mapIndexed { idx, (gx, gz) ->
      val p = StationMap.gridToWorld(gx, gz)
      FuseEntity("fuse_$idx", p.x, p.z)
    }

    val clueCandidates = listOf(
      12f to 1f, 18f to 6f, 1f to 14f, 11f to 12f, 15f to 11f, 19f to 17f,
    )
    clueItems = rng.shuffle(clueCandidates).take(4).mapIndexed { slotIndex, (gx, gz) ->
      val p = StationMap.gridToWorld(gx, gz)
      ClueEntity("clue_$slotIndex", slotIndex, exitCode[slotIndex], p.x, p.z)
    }

    val k1 = StationMap.gridToWorld(14.1f, 4.4f)
    val k2 = StationMap.gridToWorld(19.0f, 3.0f)
    keycards = listOf(
      KeycardEntity("keycard_1", 1, "Seviye-1 Mavi Erişim Kartı", k1.x, 0.36f, k1.z, 0x29b6f6),
      KeycardEntity("keycard_2", 2, "Seviye-2 Kırmızı Yetki Kartı", k2.x, 0.96f, k2.z, 0xff5252),
    )

    val supplySpots = listOf(
      Triple(7f, 1f, SupplyType.BATTERY),
      Triple(6.5f, 5f, SupplyType.FLARE),
      Triple(11f, 4f, SupplyType.TASER),
      Triple(17f, 1f, SupplyType.PILL),
      Triple(18f, 5f, SupplyType.FLARE),
      Triple(1f, 11f, SupplyType.BATTERY),
      Triple(4f, 12f, SupplyType.TASER),
      Triple(8f, 14f, SupplyType.MEDKIT),
      Triple(13f, 17f, SupplyType.BATTERY),
      Triple(4f, 17f, SupplyType.PILL),
      Triple(15f, 13f, SupplyType.FLARE),
      Triple(20f, 15f, SupplyType.MEDKIT),
    )
    supplyItems = supplySpots.mapIndexed { idx, (gx, gz, type) ->
      val p = StationMap.gridToWorld(gx, gz)
      SupplyEntity("sup_$idx", type, p.x, p.z)
    }

    val off = StationMap.CELL_SIZE * 0.5f + 0.025f
    wallDecals = listOf(
      Triple(9f to 2f, "W", Triple("MAVİ KART →", "KOĞUŞ CESEDİNDE", true)),
      Triple(16f to 2f, "W", Triple("MORG = SVY-1", "KIRMIZI KART İÇERİDE", true)),
      Triple(10f to 14f, "N", Triple("FİŞEK AT!", "YANKIYI KÖR EDER", true)),
      Triple(7f to 14f, "N", Triple("JENERATÖR ↑", "SVY-2 KIRMIZI KART", true)),
      Triple(6f to 2f, "W", Triple("SES ÇIKARMA!", "GÖLGE-04 DİNLİYOR", false)),
      Triple(14f to 5f, "E", Triple("KAÇIN!", "KARANTİNA KIRILDI", false)),
    ).map { (grid, face, txt) ->
      val wp = StationMap.gridToWorld(grid.first, grid.second)
      val (x, z, rotY) = when (face) {
        "W" -> Triple(wp.x - off, wp.z, -GlMath.HALF_PI)
        "E" -> Triple(wp.x + off, wp.z, GlMath.HALF_PI)
        "N" -> Triple(wp.x, wp.z - off, kotlin.math.PI.toFloat())
        else -> Triple(wp.x, wp.z + off, 0f)
      }
      WallDecalSpec(x, 1.72f, z, rotY, txt.first, txt.second, txt.third)
    }

    steamVentCoords = listOf(
      EffectEmitterCoord(StationMap.gridToWorld(18.6f, 2.2f).x, 0.35f, StationMap.gridToWorld(18.6f, 2.2f).z, 0xbfe8ff),
      EffectEmitterCoord(StationMap.gridToWorld(16.6f, 13.4f).x, 1.45f, StationMap.gridToWorld(16.6f, 13.4f).z, 0xe2eef5),
      EffectEmitterCoord(StationMap.gridToWorld(18.8f, 12.2f).x, 1.10f, StationMap.gridToWorld(18.8f, 12.2f).z, 0xf5d7b0),
    )

    sparkCoords = listOf(
      EffectEmitterCoord(StationMap.gridToWorld(8.6f, 4.4f).x, 2.35f, StationMap.gridToWorld(8.6f, 4.4f).z, 0xffb84d),
      EffectEmitterCoord(StationMap.gridToWorld(13.6f, 8.6f).x, 2.15f, StationMap.gridToWorld(13.6f, 8.6f).z, 0x40e8ff),
      EffectEmitterCoord(StationMap.gridToWorld(18.5f, 13.0f).x, 1.65f, StationMap.gridToWorld(18.5f, 13.0f).z, 0xffa726),
    )

    val selinP = StationMap.gridToWorld(6.3f, 3.2f)
    val keremP = StationMap.gridToWorld(12.2f, 5.0f)
    val muratP = StationMap.gridToWorld(4.2f, 13.8f)
    val zeynepP = StationMap.gridToWorld(10.5f, 11.3f)

    npcSpecs = listOf(
      NpcSpec(
        id = "npc_selin",
        name = "DR. SELİN KAYA",
        role = "Baş Virolog",
        x = selinP.x,
        z = selinP.z,
        rotY = -GlMath.HALF_PI,
        coatColorHex = 0xdbe5ea,
        accentColorHex = 0x26a69a,
        badgeHex = 0x39ff88,
        skinHex = 0xd9ad91,
        skinShadeHex = 0xb37d62,
        hairColorHex = 0x2a1d17,
        hairStyle = "BUN",
        eyeColorHex = 0x3d7a5a,
        headset = true,
        stethoscope = true,
        propType = "TABLET",
        weaponType = "BIO_FLARE",
        weaponColorHex = 0x39ff88,
        combatDuration = 45f,
        seated = false,
        reward = NpcRewardSpec("MEDICAL_BOOST", 25),
        lines = listOf(
          "Operatör! Sonunda kendine geldin... Nefes al, benim adım Dr. Selin. İstasyon tam bir karantina çöküşünde!",
          "Dört mutasyonlu varlık serbest: Ses taklitçisi Yankı-01, kör çığlıkçı Gölge-04, ışıktan kaçan Sürüngen-07 ve zırhlı Nöbetçi-09.",
          "Hemen doğudaki Karantina Koğuşu’ndan Seviye-1 Mavi Kartı bul, ardından Morg’da Kırmızı Kartı alıp Jeneratör’e güç ver!",
        ),
        combatLines = listOf(
          "Seninle geliyorum Operatör! Biyo-işaret tabancam yaratıkları geri püskürtür.",
          "Yanındayım, sigortaları ararken sırtını koruyacağım!",
        ),
        sacrificeLine = "Kaç Operatör! Biyo-şarjı maksimuma çektim — onu burada ben oyalıyorum, kapıyı mutlaka aç!",
      ),
      NpcSpec(
        id = "npc_kerem",
        name = "TEKNİSYEN KEREM",
        role = "Sistem Mühendisi",
        x = keremP.x,
        z = keremP.z,
        rotY = -kotlin.math.PI.toFloat() * 0.65f,
        coatColorHex = 0x37474f,
        accentColorHex = 0xf5a623,
        badgeHex = 0xffb300,
        skinHex = 0xc99878,
        skinShadeHex = 0x9a684e,
        hairColorHex = 0x1b1715,
        hairStyle = "SHORT",
        beard = true,
        bandaged = true,
        eyeColorHex = 0x5c4632,
        propType = "FLARE",
        weaponType = "FLARE",
        weaponColorHex = 0xff7043,
        combatDuration = 38f,
        seated = true,
        reward = NpcRewardSpec("FLARE_KIT", 2),
        lines = listOf(
          "Öhö... Operatör, bacağım incindi ama şalterler hâlâ çalışıyor. İstersen seni kısa süre fişek tabancamla koruyabilirim.",
          "Al bu 2 İşaret Fişeğini ve yedek pili — özellikle yeşil Sürüngen-07 üzerine fişek atarsan panikleyip geri çekilir!",
          "Fenerindeki UV modunu açmayı unutma; duvarlardaki fosforlu yazılar kartların ve şifrenin yerini işaret ediyor.",
        ),
        combatLines = listOf(
          "Ayağım aksasa da hâlâ ateş edebiliyorum — arkanda duracağım!",
          "Fişek hazır! Yaklaşan olursa gözünü kör ederim!",
        ),
        sacrificeLine = "Bacağım artık taşımıyor... Kaç Operatör! Son fişek paketini patlatıyorum, durma koş!",
      ),
      NpcSpec(
        id = "npc_murat",
        name = "ŞEF MURAT DEMİR",
        role = "Güvenlik Komutanı",
        x = muratP.x,
        z = muratP.z,
        rotY = 0.7f,
        coatColorHex = 0x263238,
        accentColorHex = 0x0288d1,
        badgeHex = 0x00e5ff,
        skinHex = 0xbe8c6e,
        skinShadeHex = 0x8c5d43,
        hairColorHex = 0x15181c,
        hairStyle = "SHORT",
        beard = true,
        eyeColorHex = 0x3b5875,
        helmet = true,
        propType = "BATON",
        weaponType = "TACTICAL_CARBINE",
        weaponColorHex = 0x00e5ff,
        combatDuration = 52f,
        seated = false,
        reward = NpcRewardSpec("SECURITY_KIT", 2),
        lines = listOf(
          "Tıbbi Laboratuvar’a sağ ulaşabilmene sevindim Operatör. Bütün devriye timim koridorlarda parçalandı.",
          "Ağır zırhlı Nöbetçi-09 açık kapıları tek darbede itip geçebiliyor; kapıları kapatıp arkanda bırakmaya çalış.",
          "Sana cephaneliğimden +2 Şok Bataryası ve 1 Acil İlaç Çantası veriyorum. Şimdi karabina ile koridoru temizlemene yardım edeceğim!",
        ),
        combatLines = listOf(
          "Karabina dolu! Önünü ben açıyorum Operatör, devam et!",
          "Hedef menzilde! Şok mermisiyle yavaşlatıyorum!",
        ),
        sacrificeLine = "Şarjör bitti ama bunu bırakmam! Çekil Operatör, tüm şok kapsüllerini ateşliyorum — tahliyeyi tamamla!",
      ),
      NpcSpec(
        id = "npc_zeynep",
        name = "ZEYNEP ARSLAN",
        role = "Veri Analisti",
        x = zeynepP.x,
        z = zeynepP.z,
        rotY = 0.05f,
        coatColorHex = 0x303f4c,
        accentColorHex = 0x7e57c2,
        badgeHex = 0xb388ff,
        skinHex = 0xdfc0a8,
        skinShadeHex = 0xb88c72,
        hairColorHex = 0x3a2018,
        hairStyle = "BOB",
        glasses = true,
        eyeColorHex = 0x4b6e82,
        headset = true,
        propType = "PAD",
        weaponType = "EMP_DISRUPTOR",
        weaponColorHex = 0xb388ff,
        combatDuration = 45f,
        seated = false,
        reward = NpcRewardSpec("INTEL_CODE", 1),
        lines = listOf(
          "Sessiz ol Operatör... Sunucu kabloları koptu ama yedek kara kutu belleğinden şifre bloklarını kurtardım.",
          "Jeneratör Holü’ne 3 sigortayı taktığın an ortadaki Ana Sunucu Terminali’ni başlatabilirsin. Ama sirenler hepsini çekecek!",
          "Veri padimdeki şifre parçasını sana aktarıyorum. EMP bozucumu aldım, çıkışa kadar yolunu koruyacağım!",
        ),
        combatLines = listOf(
          "EMP bozucu aktif! Yaratıkların sinir ağını kesiyorum!",
          "Frekans kilitlendi, atış yapıyorum — sakın durma!",
        ),
        sacrificeLine = "EMP çekirdeği aşırı yüklendi! Geri çekil Operatör — dalgayı üstüme çekiyorum, kendini kurtar!",
      ),
    )

    patrolWaypoints = listOf(
      StationMap.gridToWorld(11f, 8f),
      StationMap.gridToWorld(12f, 3f),
      StationMap.gridToWorld(17f, 8f),
      StationMap.gridToWorld(10.5f, 17f),
      StationMap.gridToWorld(3f, 13f),
      StationMap.gridToWorld(9f, 13f),
    )

    stalkerWaypoints = listOf(
      StationMap.gridToWorld(10f, 13f),
      StationMap.gridToWorld(3f, 13f),
      StationMap.gridToWorld(4f, 17f),
      StationMap.gridToWorld(15f, 17f),
      StationMap.gridToWorld(12f, 8f),
    )

    crawlerWaypoints = listOf(
      StationMap.gridToWorld(11f, 17f),
      StationMap.gridToWorld(4f, 17f),
      StationMap.gridToWorld(3f, 13f),
      StationMap.gridToWorld(10f, 13f),
      StationMap.gridToWorld(15f, 8f),
      StationMap.gridToWorld(18f, 17f),
    )

    enforcerWaypoints = listOf(
      StationMap.gridToWorld(15f, 8f),
      StationMap.gridToWorld(6f, 8f),
      StationMap.gridToWorld(12f, 3f),
      StationMap.gridToWorld(12f, 8f),
      StationMap.gridToWorld(10.5f, 17f),
      StationMap.gridToWorld(17f, 17f),
    )

    ceilingWaypoints = listOf(
      StationMap.gridToWorld(10.5f, 8.5f),
      StationMap.gridToWorld(15.5f, 8.5f),
      StationMap.gridToWorld(12.5f, 3.5f),
      StationMap.gridToWorld(10.5f, 13.0f),
      StationMap.gridToWorld(14.5f, 17.0f),
      StationMap.gridToWorld(7.5f, 17.0f),
      StationMap.gridToWorld(4.0f, 13.0f),
      StationMap.gridToWorld(5.5f, 8.5f),
    )
  }
}

object StationMap {
  const val CELL_SIZE = 2.8f
  const val WALL_HEIGHT = 4.6f
  const val GRID_CENTER_X = 10.5f
  const val GRID_CENTER_Z = 10.0f
  const val GRID_ROWS = 21
  const val GRID_COLS = 22

  val STATION_GRID: Array<IntArray> = arrayOf(
    intArrayOf(1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1),
    intArrayOf(1, 2, 2, 2, 2, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1),
    intArrayOf(1, 2, 2, 1, 2, 0, 1, 0, 0, 1, 0, 1, 0, 0, 1, 0, 1, 0, 0, 0, 0, 1),
    intArrayOf(1, 2, 2, 2, 2, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1, 0, 0, 1),
    intArrayOf(1, 2, 2, 2, 2, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1),
    intArrayOf(1, 0, 0, 1, 0, 0, 1, 0, 0, 1, 0, 1, 0, 0, 1, 0, 1, 0, 0, 0, 0, 1),
    intArrayOf(1, 0, 0, 0, 0, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1),
    intArrayOf(1, 1, 1, 1, 0, 0, 1, 0, 1, 1, 1, 1, 0, 0, 1, 1, 1, 1, 0, 0, 1, 1),
    intArrayOf(1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1),
    intArrayOf(1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1),
    intArrayOf(1, 1, 1, 0, 0, 1, 1, 1, 1, 1, 0, 0, 1, 1, 1, 1, 1, 0, 0, 1, 1, 1),
    intArrayOf(1, 0, 0, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0, 1),
    intArrayOf(1, 0, 1, 0, 0, 1, 0, 1, 0, 1, 0, 0, 1, 0, 1, 0, 0, 1, 0, 0, 0, 1),
    intArrayOf(1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1),
    intArrayOf(1, 0, 1, 0, 0, 1, 0, 1, 0, 1, 0, 0, 1, 0, 1, 0, 0, 1, 0, 0, 0, 1),
    intArrayOf(1, 0, 0, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0, 1),
    intArrayOf(1, 1, 1, 0, 0, 1, 1, 1, 1, 1, 0, 0, 1, 1, 1, 1, 1, 0, 0, 1, 1, 1),
    intArrayOf(1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1),
    intArrayOf(1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 3, 3, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1),
    intArrayOf(1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 0, 0, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1),
    intArrayOf(1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1),
  )

  private const val GRID_COUNT = GRID_ROWS * GRID_COLS

  private class BfsScratch {
    val visitedStamp = IntArray(GRID_COUNT)
    val lockedStamp = IntArray(GRID_COUNT)
    val parentIdx = IntArray(GRID_COUNT)
    val queue = IntArray(GRID_COUNT)
    var epoch = 1
  }

  private val bfsScratchLocal = ThreadLocal.withInitial { BfsScratch() }

  fun worldToGridX(x: Float): Int = (x / CELL_SIZE + GRID_CENTER_X).roundToInt()

  fun worldToGridZ(z: Float): Int = (z / CELL_SIZE + GRID_CENTER_Z).roundToInt()

  fun gridToWorldX(gx: Int): Float = (gx - GRID_CENTER_X) * CELL_SIZE

  fun gridToWorldZ(gz: Int): Float = (gz - GRID_CENTER_Z) * CELL_SIZE

  fun gridToWorld(gx: Float, gz: Float): WorldXZ =
    WorldXZ((gx - GRID_CENTER_X) * CELL_SIZE, (gz - GRID_CENTER_Z) * CELL_SIZE)

  fun gridToWorld(gx: Int, gz: Int): WorldXZ =
    WorldXZ((gx - GRID_CENTER_X) * CELL_SIZE, (gz - GRID_CENTER_Z) * CELL_SIZE)

  fun worldToGrid(x: Float, z: Float): GridCell =
    GridCell(worldToGridX(x), worldToGridZ(z))

  fun getRoomNameAt(gx: Int, gz: Int): String = when {
    gx in 1..8 && gz in 1..6 -> "Ana Karantina Holü"
    gx in 10..15 && gz in 1..6 -> "Karantina Koğuşu"
    gx in 17..20 && gz in 1..6 -> "Morg"
    gz in 8..9 -> "Merkez Koridor"
    gx in 1..6 && gz in 11..15 -> "Tıbbi Laboratuvar"
    gx in 8..13 && gz in 11..15 -> "Sunucu Salonu"
    gx in 15..20 && gz in 11..15 -> "Jeneratör Türbin Holü"
    gz >= 18 -> "Tahliye Hangarı"
    else -> "Güney Tahliye Koridoru"
  }

  fun getFloorSurfaceAt(x: Float, z: Float, puddleZones: List<PuddleZone>? = null): FloorSurface {
    if (puddleZones != null) {
      for (i in 0 until puddleZones.size) {
        val p = puddleZones[i]
        val dx = x - p.x
        val dz = z - p.z
        if (dx * dx + dz * dz <= p.radiusSq) return FloorSurface.PUDDLE
      }
    }
    val gx = worldToGridX(x)
    val gz = worldToGridZ(z)
    if ((gx in 8..13 && gz in 11..15) || (gx in 15..20 && gz in 11..15) || gz >= 18) {
      return FloorSurface.METAL
    }
    if ((gx in 17..20 && gz in 1..6) || (gx in 1..6 && gz in 11..15)) {
      return FloorSurface.TILE
    }
    return FloorSurface.CONCRETE
  }

  fun isWallCell(gx: Int, gz: Int, airlockOpen: Boolean = false): Boolean {
    if (gz < 0 || gz >= GRID_ROWS || gx < 0 || gx >= GRID_COLS) return true
    val cell = STATION_GRID[gz][gx]
    if (cell == 1) return true
    if (cell == 3 && !airlockOpen) return true
    return false
  }

  fun isStaticWallCell(gx: Int, gz: Int): Boolean {
    if (gz < 0 || gz >= GRID_ROWS || gx < 0 || gx >= GRID_COLS) return true
    return STATION_GRID[gz][gx] == 1
  }

  fun isSafeZoneCell(gx: Int, gz: Int): Boolean {
    if (gz < 0 || gz >= GRID_ROWS || gx < 0 || gx >= GRID_COLS) return false
    return STATION_GRID[gz][gx] == 2
  }

  private fun testBoxCollision(
    lx: Float,
    lz: Float,
    radius: Float,
    minX: Float,
    maxX: Float,
    minZ: Float,
    maxZ: Float,
  ): Boolean {
    val cx = lx.coerceIn(minX, maxX)
    val cz = lz.coerceIn(minZ, maxZ)
    val dx = lx - cx
    val dz = lz - cz
    return dx * dx + dz * dz < radius * radius
  }

  fun checkCollision(
    x: Float,
    z: Float,
    radius: Float,
    airlockOpen: Boolean = false,
    doors: List<DoorEntity>? = null,
  ): Boolean {
    val minGx = floor((x - radius) / CELL_SIZE + GRID_CENTER_X).toInt()
    val maxGx = ceil((x + radius) / CELL_SIZE + GRID_CENTER_X).toInt()
    val minGz = floor((z - radius) / CELL_SIZE + GRID_CENTER_Z).toInt()
    val maxGz = ceil((z + radius) / CELL_SIZE + GRID_CENTER_Z).toInt()

    val half = CELL_SIZE * 0.5f
    for (gz in minGz..maxGz) {
      for (gx in minGx..maxGx) {
        if (!isWallCell(gx, gz, airlockOpen)) continue
        val cx = gridToWorldX(gx)
        val cz = gridToWorldZ(gz)
        if (testBoxCollision(x, z, radius, cx - half, cx + half, cz - half, cz + half)) {
          return true
        }
      }
    }

    if (doors != null) {
      for (i in 0 until doors.size) {
        val d = doors[i]
        val dx = x - d.x
        val dz = z - d.z
        if (dx * dx + dz * dz > 11.5f) continue
        val cos = cos(-d.rotY)
        val sin = sin(-d.rotY)
        val lx = dx * cos - dz * sin
        val lz = dx * sin + dz * cos
        if (testBoxCollision(lx, lz, radius, -2.8f, -1.42f, -0.32f, 0.32f)) return true
        if (testBoxCollision(lx, lz, radius, 1.42f, 2.8f, -0.32f, 0.32f)) return true
        if (d.openProgress < 0.55f && testBoxCollision(lx, lz, radius, -1.42f, 1.42f, -0.15f, 0.15f)) {
          return true
        }
      }
    }
    return false
  }

  /** Zero-allocation fast ray walk checking static concrete walls (STATION_GRID == 1), trimming endpoints by [endPad] to avoid false hits on wall-mounted props. */
  fun hasFastWallLos(x1: Float, z1: Float, x2: Float, z2: Float, startPad: Float = 0.55f, endPad: Float = 0.85f): Boolean {
    val dx = x2 - x1
    val dz = z2 - z1
    val dist = hypot(dx, dz)
    if (dist <= startPad + endPad + 0.4f) return true
    val invDist = 1f / dist
    val stepSize = 0.72f
    var s = startPad
    val limit = dist - endPad
    while (s < limit) {
      val sx = x1 + dx * (s * invDist)
      val sz = z1 + dz * (s * invDist)
      if (isStaticWallCell(worldToGridX(sx), worldToGridZ(sz))) return false
      s += stepSize
    }
    return true
  }

  /**
   * Pop-free multi-ray wall occlusion test: only returns true when an object > 5.5m away is
   * separated from the camera by solid station walls across center and ±0.75m lateral rays.
   */
  fun isOccludedByWalls(camX: Float, camZ: Float, wx: Float, wz: Float): Boolean {
    val dx = wx - camX
    val dz = wz - camZ
    val dSq = dx * dx + dz * dz
    if (dSq < 30.25f) return false
    if (hasFastWallLos(camX, camZ, wx, wz)) return false
    val invLen = 1f / kotlin.math.sqrt(dSq)
    val px = -dz * invLen * 0.75f
    val pz = dx * invLen * 0.75f
    if (hasFastWallLos(camX, camZ, wx + px, wz + pz)) return false
    if (hasFastWallLos(camX, camZ, wx - px, wz - pz)) return false
    return true
  }

  fun hasLineOfSight(
    x1: Float,
    z1: Float,
    x2: Float,
    z2: Float,
    doors: List<DoorEntity>? = null,
  ): Boolean {
    val dist = hypot(x2 - x1, z2 - z1)
    val steps = kotlin.math.max(2, ceil(dist / 0.45f).toInt())
    val stepDx = x2 - x1
    val stepDz = z2 - z1
    for (i in 1 until steps) {
      val t = i.toFloat() / steps
      val x = x1 + stepDx * t
      val z = z1 + stepDz * t
      if (isWallCell(worldToGridX(x), worldToGridZ(z), false)) return false
      if (doors != null) {
        for (di in 0 until doors.size) {
          val d = doors[di]
          val dx = x - d.x
          val dz = z - d.z
          if (dx * dx + dz * dz > 10.5f) continue
          val cos = cos(-d.rotY)
          val sin = sin(-d.rotY)
          val lx = dx * cos - dz * sin
          val lz = dx * sin + dz * cos
          if (abs(lz) < 0.32f) {
            if (abs(lx) in 1.42f..2.8f) return false
            if (d.openProgress < 0.65f && abs(lx) < 1.42f) return false
          }
        }
      }
    }
    return true
  }

  private val BFS_DX = intArrayOf(1, -1, 0, 0)
  private val BFS_DZ = intArrayOf(0, 0, 1, -1)

  /**
   * Zero-allocation BFS returning the packed grid coordinate `(nextGz * GRID_COLS + nextGx)` or `-1` if unreachable.
   */
  fun findNextStepBfsPacked(
    startGx: Int,
    startGz: Int,
    targetGx: Int,
    targetGz: Int,
    doors: List<DoorEntity>? = null,
  ): Int {
    if (startGx !in 0 until GRID_COLS || startGz !in 0 until GRID_ROWS) return -1
    if (targetGx !in 0 until GRID_COLS || targetGz !in 0 until GRID_ROWS) return -1
    val startIdx = startGz * GRID_COLS + startGx
    val targetIdx = targetGz * GRID_COLS + targetGx
    if (startIdx == targetIdx) return targetIdx

    val s = bfsScratchLocal.get()!!
    var stamp = s.epoch + 1
    if (stamp >= Int.MAX_VALUE - 4) {
      s.visitedStamp.fill(0)
      s.lockedStamp.fill(0)
      stamp = 1
    }
    s.epoch = stamp

    val visited = s.visitedStamp
    val locked = s.lockedStamp
    val parent = s.parentIdx
    val queue = s.queue

    if (doors != null) {
      for (di in 0 until doors.size) {
        val d = doors[di]
        if (!d.unlocked) {
          val cells = d.gridCells
          for (ci in 0 until cells.size) {
            val gc = cells[ci]
            if (gc.gz in 0 until GRID_ROWS && gc.gx in 0 until GRID_COLS) {
              locked[gc.gz * GRID_COLS + gc.gx] = stamp
            }
          }
        }
      }
    }

    var head = 0
    var tail = 0
    queue[tail++] = startIdx
    visited[startIdx] = stamp
    parent[startIdx] = -1
    var found = false

    while (head < tail) {
      val curIdx = queue[head++]
      if (curIdx == targetIdx) {
        found = true
        break
      }
      val cx = curIdx % GRID_COLS
      val cz = curIdx / GRID_COLS
      for (dir in 0 until 4) {
        val nx = cx + BFS_DX[dir]
        val nz = cz + BFS_DZ[dir]
        if (nx !in 0 until GRID_COLS || nz !in 0 until GRID_ROWS) continue
        val nIdx = nz * GRID_COLS + nx
        if (visited[nIdx] == stamp || isWallCell(nx, nz, false)) continue
        if (nIdx != targetIdx && locked[nIdx] == stamp) continue
        visited[nIdx] = stamp
        parent[nIdx] = curIdx
        queue[tail++] = nIdx
      }
    }

    if (!found) return -1
    var stepIdx = targetIdx
    while (true) {
      val pIdx = parent[stepIdx]
      if (pIdx < 0 || pIdx == startIdx) return stepIdx
      stepIdx = pIdx
    }
  }

  fun findNextStepBFS(
    startGx: Int,
    startGz: Int,
    targetGx: Int,
    targetGz: Int,
    doors: List<DoorEntity>? = null,
  ): GridCell? {
    val packed = findNextStepBfsPacked(startGx, startGz, targetGx, targetGz, doors)
    return if (packed < 0) null else GridCell(packed % GRID_COLS, packed / GRID_COLS)
  }
}
