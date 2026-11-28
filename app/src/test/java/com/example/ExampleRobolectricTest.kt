package com.example

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.AuthResult
import com.example.data.SettingsRepository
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
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `app name and offline threejs webjar assets are bundled`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("Frekans-0", appName)

    val threeText =
      context.assets.open("game/vendor/three.module.js").bufferedReader().use { it.readText() }
    assertTrue("three.module.js should be non-empty", threeText.length > 100_000)
    assertTrue(
      "three.module.js 0.167.1 should be self-contained",
      !threeText.contains("./three.core.js"),
    )

    val gameAssets =
      listOf(
        "game/index.html",
        "game/styles.css",
        "game/js/main.js",
        "game/js/map.js",
        "game/js/monster.js",
        "game/js/network.js",
        "game/js/audio.js",
        "game/js/textures.js",
        "game/js/postfx.js",
      )
    gameAssets.forEach { path ->
      context.assets.open(path).use { stream ->
        assertTrue("Asset $path should be non-empty", stream.available() > 0)
      }
    }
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
}
