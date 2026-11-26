package com.m0e_n00b.viriviri

import androidx.compose.ui.res.stringResource
import android.annotation.SuppressLint
import android.content.Context
import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.webkit.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import org.json.JSONObject

/** Keep the DOM password masked; expose the ordinary secure editor type to older headset IMEs. */
private class LoginWebView(context: Context) : WebView(context) {
  override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection? {
    val connection = super.onCreateInputConnection(outAttrs)
    if (outAttrs.inputType and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_TEXT &&
        outAttrs.inputType and InputType.TYPE_MASK_VARIATION == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD) {
      outAttrs.inputType = (outAttrs.inputType and InputType.TYPE_MASK_VARIATION.inv()) or
          InputType.TYPE_TEXT_VARIATION_PASSWORD or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
      outAttrs.imeOptions = outAttrs.imeOptions or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
    }
    return connection
  }
}

private fun allowedLoginFrame(url: String): Boolean {
  if (url == "about:blank" || isBilibiliHttps(url)) return true
  val uri = runCatching { java.net.URI(url) }.getOrNull() ?: return false
  val host = uri.host?.lowercase() ?: return false
  return uri.scheme == "https" && uri.rawUserInfo == null && (uri.port == -1 || uri.port == 443) &&
      listOf("geetest.com", "geetest.cn", "geevisit.com").any { host == it || host.endsWith(".$it") }
}

/** Existing Android panel content only; owns no Spatial entity or video Surface. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun BilibiliLoginWebView(
    page: String? = null,
    captcha: LoginCaptcha? = null,
    seedCookies: String? = null,
    attemptId: Long = 0,
    reloadKey: Int = 0,
    modifier: Modifier = Modifier,
    onAnswer: (CaptchaAnswer) -> Unit = {},
    onCancel: () -> Unit = {},
    onSessionAvailable: () -> Unit = {},
    onError: () -> Unit,
) {
  val context = LocalContext.current
  val lifecycle = LocalLifecycleOwner.current.lifecycle
  val answer by rememberUpdatedState(onAnswer)
  val failed by rememberUpdatedState(onError)
  val cancel by rememberUpdatedState(onCancel)
  val sessionAvailable by rememberUpdatedState(onSessionAvailable)
  val view = remember(page, captcha?.id, attemptId, reloadKey) { runCatching { LoginWebView(context) }.getOrNull() }
  if (view == null) {
    LaunchedEffect(Unit) { failed() }
    androidx.compose.material.Text(stringResource(R.string.account_webview_unavailable))
    return
  }
  val alive = remember(view) { booleanArrayOf(true) }
  var pageReady by remember(view) { mutableStateOf(false) }
  DisposableEffect(view) {
    onDispose {
      alive[0] = false
      view.stopLoading(); view.removeJavascriptInterface("ViriCaptcha")
      view.loadUrl("about:blank"); view.clearHistory(); view.clearCache(true); view.destroy()
      CookieManager.getInstance().removeAllCookies(null)
      WebStorage.getInstance().deleteAllData()
    }
  }
  // Website login can finish via XHR without another page navigation. Read-only,
  // bounded observation imports once per changed session; /nav remains authoritative.
  LaunchedEffect(view) {
    if (captcha != null || page == null) return@LaunchedEffect
    var previous: String? = null
    var attempted: String? = null
    repeat(120) {
      delay(2000)
      if (!alive[0] || !pageReady || !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return@repeat
      if (!isBilibiliHttps(view.url.orEmpty())) return@repeat
      val current = CookieManager.getInstance().getCookie("https://passport.bilibili.com/")
          ?.split(';')?.map { it.trim() }?.firstOrNull { it.startsWith("SESSDATA=") }
          ?.substringAfter('=')?.takeIf { it.isNotBlank() }
      if (current != null && current == previous && current != attempted) {
        attempted = current
        sessionAvailable()
      }
      previous = current
    }
  }
  // AndroidView's factory is one-shot: a new challenge/reload MUST replace its View.
  key(view) {
    AndroidView(factory = {
      view.apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = captcha == null
        settings.cacheMode = WebSettings.LOAD_NO_CACHE
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        settings.userAgentString = WebSettings.getDefaultUserAgent(context)
        settings.setSupportMultipleWindows(false)
        CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
        webViewClient = object : WebViewClient() {
          override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val url = request.url.toString()
            // Challenge iframes are not top-level navigation. Blocking every frame
            // prevents both native CAPTCHA and the official login challenge completing.
            return if (request.isForMainFrame) captcha != null || !isBilibiliHttps(url)
                else !allowedLoginFrame(url)
          }
          override fun onPageFinished(view: WebView, url: String) {
            if (alive[0] && captcha == null && isBilibiliHttps(url)) pageReady = true
          }
          override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (request.isForMainFrame && alive[0]) failed()
          }
          override fun onReceivedSslError(view: WebView, handler: android.webkit.SslErrorHandler,
              error: android.net.http.SslError) { handler.cancel(); if (alive[0]) failed() }
        }
        if (captcha != null) {
          addJavascriptInterface(object {
            @JavascriptInterface fun complete(json: String) {
              if (json.length > 4096) return
              val result = runCatching {
                val j = JSONObject(json)
                CaptchaAnswer(j.getString("geetest_challenge"), j.getString("geetest_validate"), j.getString("geetest_seccode"))
              }.getOrNull() ?: return
              post { if (alive[0]) answer(result) }
            }
            @JavascriptInterface fun error() { post { if (alive[0]) failed() } }
            @JavascriptInterface fun close() { post { if (alive[0]) cancel() } }
          }, "ViriCaptcha")
          val config = JSONObject().put("gt", captcha.gt).put("challenge", captcha.challenge)
              .put("new_captcha", true).put("offline", false).put("product", "bind")
              .put("https", true).put("protocol", "https://").put("width", "100%")
          val json = config.toString().replace("<", "\\u003c")
          loadDataWithBaseURL("https://passport.bilibili.com/", """
            <!doctype html><html><head><meta name="viewport" content="width=device-width, initial-scale=1">
            <style>body{font:18px sans-serif;background:#fff;color:#222;margin:16px}#status{padding:12px}</style>
            </head><body><p id="status">正在加载人机验证…</p>
            <script>
            var completed=false, ready=false;
            function fail(){document.getElementById('status').textContent='验证码加载失败，请重新加载或改用官方页面';ViriCaptcha.error();}
            function start(){
              try {
                initGeetest($json,function(widget){
                  widget.onSuccess(function(){if(completed)return;var result=widget.getValidate();if(!result){fail();return;}completed=true;ViriCaptcha.complete(JSON.stringify(result));});
                  widget.onError(fail);
                  widget.onClose(function(){if(!completed)ViriCaptcha.close();});
                  widget.onReady(function(){ready=true;document.getElementById('status').textContent='请完成下方验证';widget.verify();});
                });
              } catch(e){fail();}
            }
            setTimeout(function(){if(!ready&&!completed)fail();},30000);
            </script>
            <script src="https://static.geetest.com/static/js/gt.0.5.0.js" onload="start()" onerror="fail()"></script>
            </body></html>
          """.trimIndent(), "text/html", "UTF-8", null)
        } else if (page != null && safePassportPage(page)) {
          CookieManager.getInstance().removeAllCookies {
            if (alive[0]) {
              seedCookies?.split(';')?.forEach { item ->
                CookieManager.getInstance().setCookie("https://passport.bilibili.com/",
                    item.trim() + "; Domain=.bilibili.com; Path=/; Secure; HttpOnly")
              }
              loadUrl(page)
            }
          }
        }
      }
    }, modifier = modifier)
  }
}
