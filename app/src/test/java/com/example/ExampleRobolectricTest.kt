package com.example

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.AuthResult
import com.example.data.SettingsRepository
import com.example.gles.audio.NativeHapticEngine
import com.example.gles.engine.NativeGameEngine
import com.example.gles.engine.NativeSessionConfig
import com.example.model.GameMode
import com.example.model.GamePhase
import com.example.model.RoomRole
import com.example.model.ScreenState
import com.example.viewmodel.GameViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import com.example.gles.world.StationMap
import com.example.gles.world.StationWorldState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `app name and pure native station world initialize cleanly`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("Frekans-0", appName)

    val world = StationWorldState(seed = 424242)
    assertTrue("World should spawn fuses", world.fuseItems.isNotEmpty())
    assertTrue("World should spawn doors", world.doors.isNotEmpty())
    assertTrue("World should spawn NPCs", world.npcSpecs.isNotEmpty())

    val spawn = StationMap.gridToWorld(4f, 3.5f)
    assertFalse(
      "Starting safe zone should not collide with walls",
      StationMap.checkCollision(spawn.x, spawn.z, 0.35f),
    )
  }

  @Test
  fun `viewModel supports offline solo, 4-digit host room, quick match, and clean exit`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val vm = GameViewModel(app)
    assertTrue(vm.screenState.value is ScreenState.Lobby)

    vm.startOfflineSolo()
    val offline = vm.screenState.value as ScreenState.SessionActive
    assertEquals(GameMode.OFFLINE, offline.mode)
    assertEquals(RoomRole.SOLO, offline.role)
    assertEquals(GamePhase.PLAYING, offline.phase)

    vm.leaveSession()
    assertTrue(vm.screenState.value is ScreenState.Lobby)

    vm.createPrivateRoom()
    val hostState = vm.screenState.value as ScreenState.SessionActive
    assertEquals(GameMode.CREATE_ROOM, hostState.mode)
    assertEquals(RoomRole.HOST, hostState.role)
    assertEquals(4, hostState.roomCode.length)
    assertTrue(hostState.roomCode.all { it.isDigit() })

    vm.leaveSession()
    vm.startQuickMatch()
    val qmState = vm.screenState.value as ScreenState.SessionActive
    assertEquals(GameMode.QUICK_MATCH, qmState.mode)
    assertEquals(GamePhase.WAITING_LOBBY, qmState.phase)
  }

  @Test
  fun `settingsRepository saves, parses, and clears offline solo checkpoint`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val repo = SettingsRepository(context)
    val checkpointJson =
      """
      {
        "version": 1,
        "seed": 424242,
        "savedAtMs": 1732700000000,
        "elapsedSeconds": 95,
        "roomName": "Sunucu Salonu",
        "fusesInstalled": 2,
        "player": { "health": 80 }
      }
      """.trimIndent()

    repo.saveSoloRun(checkpointJson)
    val loaded = repo.settingsFlow.first()
    assertNotNull(loaded.savedRun)
    assertEquals("Sunucu Salonu", loaded.savedRun?.roomName)
    assertEquals(2, loaded.savedRun?.fusesInstalled)
    assertEquals(95, loaded.savedRun?.elapsedSeconds)
    assertEquals(80, loaded.savedRun?.healthPct)

    repo.clearSavedSoloRun()
    val cleared = repo.settingsFlow.first()
    assertNull(cleared.savedRun)
    assertNull(cleared.savedRunJson)
  }

  @Test
  fun `accounts support register, duplicate block, password verification, and isolated saves`() =
    runBlocking {
      val context = ApplicationProvider.getApplicationContext<Context>()
      val repo = SettingsRepository(context)

      val regA = repo.register("KaanTest", "gizli123", "gizli123")
      assertTrue(regA is AuthResult.Success)
      assertEquals("KaanTest", repo.settingsFlow.first().activeUsername)

      val dup = repo.register("kaantest", "abcd", "abcd")
      assertTrue(dup is AuthResult.Error)

      repo.saveSoloRun("""{"seed":11,"roomName":"Morg","fusesInstalled":1,"elapsedSeconds":40,"player":{"health":90}}""")
      assertEquals("Morg", repo.settingsFlow.first().savedRun?.roomName)

      val regB = repo.register("OyuncuB", "sifre456", "sifre456")
      assertTrue(regB is AuthResult.Success)
      assertEquals("OyuncuB", repo.settingsFlow.first().activeUsername)
      assertNull(repo.settingsFlow.first().savedRun)

      repo.logout()
      assertNull(repo.settingsFlow.first().activeUsername)

      val badLogin = repo.login("KaanTest", "yanlis")
      assertTrue(badLogin is AuthResult.Error)

      val goodLogin = repo.login("KaanTest", "gizli123")
      assertTrue(goodLogin is AuthResult.Success)
      assertEquals("KaanTest", repo.settingsFlow.first().activeUsername)
      assertEquals("Morg", repo.settingsFlow.first().savedRun?.roomName)
    }

  @Test
  fun `nativeGameEngine and hapticEngine start save and dispose cleanly without EGL context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val haptics = NativeHapticEngine(context)
    haptics.trigger("pickup")
    haptics.trigger("taser_shock", 1.2f)
    haptics.trigger("proximity_pulse", 0.3f)

    val engine = NativeGameEngine(
      context,
      NativeSessionConfig(
        mode = GameMode.OFFLINE,
        playerName = "TestOp",
        seed = 12345,
      ),
    )
    engine.start()
    assertTrue(engine.hudState.value.initialized)
    engine.saveCheckpointNow()
    engine.dispose()
    engine.saveCheckpointNow()
    engine.dispose()
  }

  @Test
  fun `viewModel starts and leaves elevator hub session cleanly`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val vm = GameViewModel(app)
    vm.startElevatorHub()
    val hub = vm.screenState.value as ScreenState.SessionActive
    assertEquals(GameMode.ELEVATOR_HUB, hub.mode)
    assertEquals(GamePhase.PLAYING, hub.phase)
    assertNull(vm.engineError.value)
    vm.leaveSession()
    assertTrue(vm.screenState.value is ScreenState.Lobby)
  }

  @Test
  fun `sacmalik modu spawns all 15 friend items, runs LGS quiz and throws kalemlik & math book`() =
    runBlocking {
      val context = ApplicationProvider.getApplicationContext<Context>()
      val repo = SettingsRepository(context)
      assertFalse(repo.settingsFlow.first().absurdMode)
      repo.updateAbsurdMode(true)
      assertTrue(repo.settingsFlow.first().absurdMode)

      val chaos = com.example.gles.entities.AbsurdChaosSystem(
        enabled = true,
        isHub = false,
        seed = 4242,
      )
      assertEquals(
        com.example.gles.entities.ChaosActorKind.entries.size,
        chaos.actors.size,
      )
      assertTrue(chaos.props.any { it.kind == com.example.gles.entities.ChaosPropKind.KONGRE_KURSUSU })
      assertTrue(chaos.props.any { it.kind == com.example.gles.entities.ChaosPropKind.KALEMLIK })
      assertTrue(chaos.props.any { it.kind == com.example.gles.entities.ChaosPropKind.UZUN_PARLAMENT })
      assertTrue(chaos.props.any { it.kind == com.example.gles.entities.ChaosPropKind.LGS_MAT_KITABI })

      var freezeCalls = 0
      var healHp = 0f
      val sink = object : com.example.gles.entities.ChaosEffectSink {
        override fun onChaosBanner(text: String, durationSec: Float) {}
        override fun onChaosSubtitle(speaker: String, text: String, accentHex: Int, durationSec: Float) {}
        override fun onChaosSound(tag: String, wx: Float?, wz: Float?) {}
        override fun onChaosHeal(hpDelta: Float, sanityDelta: Float, fullStamina: Boolean) {
          healHp += hpDelta
        }
        override fun onChaosFreezeMonsters(durationSec: Float) {
          freezeCalls++
        }
        override fun onChaosShockwave(wx: Float, wz: Float, colorHex: Int) {}
        override fun onChaosHitPlayer(attackerName: String, damage: Float) {}
      }

      val lgsProp = chaos.props.first { it.kind == com.example.gles.entities.ChaosPropKind.LGS_MAT_KITABI }
      assertTrue(chaos.handleInteract("CHAOS_PROP:LGS_MAT_KITABI", lgsProp.id, sink))
      val quiz = chaos.activeQuiz
      assertNotNull(quiz)
      assertTrue(quiz!!.active)
      assertEquals(2, chaos.mathBookCount)

      chaos.answerQuiz(quiz.correctIndex, sink)
      assertNull(chaos.activeQuiz)
      assertEquals(35f, healHp)
      assertEquals(3, chaos.kalemlikCount)

      assertTrue(chaos.throwKalemlik(0f, 0f, sink))
      assertEquals(2, chaos.kalemlikCount)
      assertTrue(chaos.throwMathBook(0f, 0f, sink))
      assertEquals(1, chaos.mathBookCount)
      assertEquals(2, freezeCalls)

      val engineAbsurd = NativeGameEngine(
        context,
        NativeSessionConfig(
          mode = GameMode.OFFLINE,
          playerName = "KaosOp",
          seed = 999,
          absurdMode = true,
        ),
      )
      engineAbsurd.start()
      assertTrue(engineAbsurd.hudState.value.absurdMode)
      assertEquals(2, engineAbsurd.hudState.value.kalemlikCount)
      assertEquals(1, engineAbsurd.hudState.value.mathBookCount)
      engineAbsurd.dispose()

      val engineNormal = NativeGameEngine(
        context,
        NativeSessionConfig(
          mode = GameMode.OFFLINE,
          playerName = "NormalOp",
          seed = 999,
          absurdMode = false,
        ),
      )
      engineNormal.start()
      assertFalse(engineNormal.hudState.value.absurdMode)
      assertEquals(0, engineNormal.hudState.value.kalemlikCount)
      engineNormal.dispose()
    }
}
