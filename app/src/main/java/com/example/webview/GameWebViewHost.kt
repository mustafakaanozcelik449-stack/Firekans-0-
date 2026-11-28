package com.example.webview

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.example.viewmodel.GameViewModel
import java.io.ByteArrayInputStream

private const val VIRTUAL_ORIGIN = "https://frekans0.local"

class AndroidGameBridge(
  private val viewModel: GameViewModel,
  private val mainHandler: Handler = Handler(Looper.getMainLooper()),
) {
  @JavascriptInterface
  fun onEngineReady() {
    mainHandler.post { viewModel.onJsEngineReady() }
  }

  @JavascriptInterface
  fun onEngineError(message: String) {
    mainHandler.post { viewModel.onJsEngineError(message) }
  }

  @JavascriptInterface
  fun onSessionStatus(jsonStr: String) {
    mainHandler.post { viewModel.onJsSessionStatus(jsonStr) }
  }

  @JavascriptInterface
  fun onTelemetry(jsonStr: String) {
    mainHandler.post { viewModel.onJsTelemetry(jsonStr) }
  }

  @JavascriptInterface
  fun onGameEnded(jsonStr: String) {
    mainHandler.post { viewModel.onJsGameEnded(jsonStr) }
  }

  @JavascriptInterface
  fun triggerHaptic(type: String) {
    mainHandler.post { viewModel.triggerHaptic(type) }
  }

  @JavascriptInterface
  fun onSaveState(jsonStr: String) {
    mainHandler.post { viewModel.onJsSaveState(jsonStr) }
  }

  @JavascriptInterface
  fun onAchievementMetrics(jsonStr: String) {
    mainHandler.post { viewModel.onJsAchievementMetrics(jsonStr) }
  }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun GameWebViewContainer(
  viewModel: GameViewModel,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val webView = remember {
    WebView(context).apply {
      layoutParams =
        ViewGroup.LayoutParams(
          ViewGroup.LayoutParams.MATCH_PARENT,
          ViewGroup.LayoutParams.MATCH_PARENT,
        )
      setBackgroundColor(android.graphics.Color.parseColor("#07090B"))
      isFocusable = true
      isFocusableInTouchMode = true

      settings.apply {
        javaScriptEnabled = true
        domStorageEnabled = true
        mediaPlaybackRequiresUserGesture = false
        allowFileAccess = false
        allowContentAccess = false
        cacheMode = WebSettings.LOAD_DEFAULT
        useWideViewPort = true
        loadWithOverviewMode = true
      }

      addJavascriptInterface(AndroidGameBridge(viewModel), "AndroidBridge")

      webViewClient =
        object : WebViewClient() {
          override fun shouldInterceptRequest(
            view: WebView?,
            request: WebResourceRequest?,
          ): WebResourceResponse? {
            val url = request?.url ?: return null
            if (url.host != "frekans0.local") return null

            val rawPath = (url.path ?: "/").removePrefix("/")
            val targetPath = if (rawPath.isEmpty()) "index.html" else rawPath
            return serveVirtualAsset(context, targetPath)
          }
        }

      webChromeClient =
        object : WebChromeClient() {
          override fun onPermissionRequest(request: PermissionRequest?) {
            if (request == null) return
            val wantsAudio =
              request.resources.contains(PermissionRequest.RESOURCE_AUDIO_CAPTURE)
            val hasMic =
              ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
            if (wantsAudio && hasMic) {
              request.grant(arrayOf(PermissionRequest.RESOURCE_AUDIO_CAPTURE))
            } else {
              request.deny()
            }
          }

          override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
            consoleMessage?.let {
              Log.d(
                "FrekansWebGL",
                "[${it.messageLevel()}] ${it.message()} (${it.sourceId()}:${it.lineNumber()})",
              )
              if (it.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                viewModel.onJsEngineError("WebGL/JS Hatası: ${it.message()}")
              }
            }
            return true
          }
        }
    }
  }

  LaunchedEffect(viewModel, webView) {
    if (webView.url == null) {
      webView.loadUrl("$VIRTUAL_ORIGIN/index.html")
    }
    viewModel.jsCommands.collect { script -> webView.evaluateJavascript(script, null) }
  }

  DisposableEffect(webView) {
    onDispose {
      viewModel.onWebViewDisposed()
      webView.evaluateJavascript(
        "window.FrekansApp && window.FrekansApp.destroySession();",
        null,
      )
      webView.destroy()
    }
  }

  AndroidView(factory = { webView }, modifier = modifier)
}

private fun serveVirtualAsset(context: Context, path: String): WebResourceResponse {
  if (path.contains("..")) {
    return notFoundResponse()
  }

  val stream = runCatching { context.assets.open("game/$path") }.getOrNull() ?: return notFoundResponse()

  val mimeType =
    when {
      path.endsWith(".html") -> "text/html"
      path.endsWith(".js") || path.endsWith(".mjs") -> "application/javascript"
      path.endsWith(".css") -> "text/css"
      path.endsWith(".json") -> "application/json"
      path.endsWith(".svg") -> "image/svg+xml"
      path.endsWith(".png") -> "image/png"
      else -> "application/octet-stream"
    }

  val headers =
    mapOf(
      "Access-Control-Allow-Origin" to VIRTUAL_ORIGIN,
      "Cache-Control" to "no-store",
    )

  return WebResourceResponse(mimeType, "UTF-8", 200, "OK", headers, stream)
}

private fun notFoundResponse(): WebResourceResponse {
  return WebResourceResponse(
    "text/plain",
    "UTF-8",
    404,
    "Not Found",
    emptyMap(),
    ByteArrayInputStream("Not Found".toByteArray()),
  )
}
