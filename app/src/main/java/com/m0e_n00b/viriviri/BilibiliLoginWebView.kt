package com.m0e_n00b.viriviri

import android.annotation.SuppressLint
import android.webkit.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import org.json.JSONObject

/** Existing Android panel content only; owns no Spatial entity or video Surface. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun BilibiliLoginWebView(
    page: String? = null,
    captcha: LoginCaptcha? = null,
    seedCookies: String? = null,
    modifier: Modifier = Modifier,
    onAnswer: (CaptchaAnswer) -> Unit = {},
    onCancel: () -> Unit = {},
    onError: () -> Unit,
) {
  val context = LocalContext.current
  val answer by rememberUpdatedState(onAnswer)
  val failed by rememberUpdatedState(onError)
  val cancel by rememberUpdatedState(onCancel)
  val view = remember(page, captcha?.id) { runCatching { WebView(context) }.getOrNull() }
  if (view == null) {
    LaunchedEffect(Unit) { failed() }
    androidx.compose.material.Text("设备的网页组件暂不可用，请更新系统 WebView 后重试")
    return
  }
  val alive = remember(view) { booleanArrayOf(true) }
  DisposableEffect(view) {
    onDispose {
      alive[0] = false
      view.stopLoading(); view.removeJavascriptInterface("ViriCaptcha")
      view.loadUrl("about:blank"); view.clearHistory(); view.clearCache(true); view.destroy()
      CookieManager.getInstance().removeAllCookies(null)
      WebStorage.getInstance().deleteAllData()
    }
  }
  AndroidView(factory = {
    view.apply {
      settings.javaScriptEnabled = true
      settings.domStorageEnabled = captcha == null
      settings.cacheMode = WebSettings.LOAD_NO_CACHE
      settings.allowFileAccess = false
      settings.allowContentAccess = false
      settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
      if (captcha == null) settings.userAgentString = BILIBILI_AUTH_UA
      settings.setSupportMultipleWindows(false)
      CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
      webViewClient = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
            captcha != null || !isBilibiliHttps(request.url.toString())
        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
          if (request.isForMainFrame) failed()
        }
        override fun onReceivedSslError(view: WebView, handler: android.webkit.SslErrorHandler,
            error: android.net.http.SslError) { handler.cancel(); failed() }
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
        val typeUrl = "https://api.geetest.com/gettype.php?gt=" + android.net.Uri.encode(captcha.gt) + "&callback=viriviriCaptchaType"
        loadDataWithBaseURL("https://passport.bilibili.com/", """
          <!doctype html><html><head><meta name="viewport" content="width=device-width, initial-scale=1">
          <style>body{font:18px sans-serif;background:#fff;color:#222;margin:28px}#captcha{max-width:420px}</style>
          </head><body><p>正在加载人机验证…</p>
          <script>
          let libraryReady=false, configuration=null, widget=null, completed=false;
          function launchVerifier(){
            if(!libraryReady || !configuration || widget)return;
            widget=Geetest(configuration);
            widget.onSuccess(()=>{if(completed)return;completed=true;ViriCaptcha.complete(JSON.stringify(widget.getValidate()));});
            widget.onError(()=>ViriCaptcha.error());
            widget.onClose(()=>{if(!completed)ViriCaptcha.close();});
            widget.onReady(()=>widget.verify());
          }
          function viriviriCaptchaType(response){
            if(response.status!=='success'){ViriCaptcha.error();return;}
            configuration=Object.assign($json,response.data);launchVerifier();
          }
          </script>
          <script src="https://static.geetest.com/static/js/fullpage.0.0.0.js"
          onload="libraryReady=true;launchVerifier()" onerror="ViriCaptcha.error()"></script>
          <script src="$typeUrl" onerror="ViriCaptcha.error()"></script></body></html>
        """.trimIndent(), "text/html", "UTF-8", null)
      } else if (page != null && safePassportPage(page)) {
        // Start a clean web transaction, then seed only the current native attempt.
        CookieManager.getInstance().removeAllCookies {
          seedCookies?.split(';')?.forEach { item ->
            CookieManager.getInstance().setCookie("https://passport.bilibili.com/",
                item.trim() + "; Domain=.bilibili.com; Path=/; Secure; HttpOnly")
          }
          if (alive[0]) loadUrl(page)
        }
      }
    }
  }, modifier = modifier)
}
