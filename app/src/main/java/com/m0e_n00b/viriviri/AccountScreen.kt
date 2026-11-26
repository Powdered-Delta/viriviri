package com.m0e_n00b.viriviri

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.m0e_n00b.spatialworkbench.compose.LocalWorkbenchTheme
import com.m0e_n00b.spatialworkbench.compose.WorkbenchPage
import com.m0e_n00b.spatialworkbench.compose.WorkbenchPageHeader
import com.m0e_n00b.spatialworkbench.compose.WorkbenchPanelStyle
import com.m0e_n00b.spatialworkbench.core.CinemaPalette
import com.m0e_n00b.spatialworkbench.core.InputMode

@Composable
internal fun AccountScreen(appState: ViriViriAppState, palette: CinemaPalette, onBack: () -> Unit, nativeActions: (@Composable () -> Unit)? = null, onOpenHistory: (() -> Unit)? = null) {
  val controller = appState.accountController
  if (!appState.supports(PlatformFeature.LEGACY_ACCOUNT) || controller == null) {
    Text("当前平台不支持账号登录")
    return
  }
  val state by controller.state.collectAsState()
  val style = LocalWorkbenchTheme.current.panelFor(palette)
  var method by remember { mutableStateOf(LoginPurpose.SMS) }
  var username by remember { mutableStateOf(TextFieldValue()) }
  var password by remember { mutableStateOf(TextFieldValue()) }
  var phone by remember { mutableStateOf(TextFieldValue()) }
  var code by remember { mutableStateOf(TextFieldValue()) }
  var riskCode by remember { mutableStateOf(TextFieldValue()) }
  var agreed by remember { mutableStateOf(false) }
  var captchaReload by remember(state.captcha?.id) { mutableStateOf(0) }
  var localError by remember { mutableStateOf<String?>(null) }
  val keyboardChoice = remember(state.hasSession) { mutableStateOf(InputMode.INTERNAL) }
  val accountHandle = remember(keyboardChoice) { InputFieldHandle(keyboardChoice) }
  val secretHandle = remember(keyboardChoice) { InputFieldHandle(keyboardChoice) }
  val codeHandle = remember(keyboardChoice) { InputFieldHandle(keyboardChoice) }
  DisposableEffect(controller) { onDispose { controller.cancelChallenge() } }
  LaunchedEffect(state.captcha?.id, state.webPage, state.account) {
    if (state.captcha != null || state.webPage != null || state.account != null) appState.inputController.hide()
    if (state.account != null) { password = TextFieldValue(); code = TextFieldValue(); riskCode = TextFieldValue() }
  }
  LaunchedEffect(state.riskPhone, state.error) {
    if (state.riskPhone != null || state.error != null) password = TextFieldValue()
  }
  fun sendCode() {
    if (state.busy) return
    localError = null
    if (!agreed) { localError = "请先阅读并同意登录协议"; return }
    if (!phone.text.matches(Regex("1[0-9]{10}"))) { localError = "请输入中国大陆 11 位手机号"; return }
    appState.inputController.hide()
    controller.sendSms(phone.text)
  }
  fun submit() {
    if (state.busy) return
    localError = null
    if (!agreed) { localError = "请先阅读并同意登录协议"; return }
    if (method == LoginPurpose.SMS) {
      appState.inputController.hide()
      controller.loginSms(phone.text, code.text)
    }
    else if (username.text.isBlank() || password.text.isEmpty()) localError = "请输入账号和密码"
    else { appState.inputController.hide(); controller.loginPassword(username.text, password.text) }
  }
  val ui by appState.state.collectAsState()
  if (nativeActions != null) HostBackHandler(enabled = !ui.inputUi.visible, onBack = onBack)
  WorkbenchPage(style = style) {
    WorkbenchPageHeader("账号", style,
        leading = { PanelIconButton(Icons.AutoMirrored.Filled.ArrowBack, "返回", style, onClick = onBack) }) {
      if (state.account == null && onOpenHistory != null) TextButton(onClick = onOpenHistory) {
        Text("本地观看历史", color = style.text)
      }
      nativeActions?.invoke()
    }
    val captcha = state.captcha
    val webPage = state.webPage
    if (captcha != null || webPage != null) {
      Text(state.message ?: "完成验证后将继续本次操作", color = style.secondaryText)
      BilibiliLoginWebView(
          page = webPage, captcha = captcha, seedCookies = controller.webCookies(),
          attemptId = state.webAttemptId, reloadKey = captchaReload,
          onSessionAvailable = { controller.completeWebLogin(state.webAttemptId, automatic = true) },
          modifier = Modifier.fillMaxWidth().weight(1f),
          onAnswer = { result ->
            if (captcha != null) {
              when (state.purpose) {
                LoginPurpose.SMS -> controller.sendSms(phone.text, captcha, result)
                LoginPurpose.PASSWORD -> controller.loginPassword(username.text, password.text, captcha, result)
                LoginPurpose.RISK_SMS -> controller.sendRiskSms(captcha, result)
                null -> Unit
              }
            }
          },
          onCancel = { controller.cancelChallenge(); password = TextFieldValue() },
          onError = { localError = "验证页面加载失败，请重试或检查网络" },
      )
      (localError ?: state.error)?.let { Text(it, color = style.text) }
      Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (webPage != null) Button(onClick = { controller.completeWebLogin(state.webAttemptId) }, enabled = !state.busy) { Text("验证完成") }
        if (captcha != null && localError != null) TextButton(onClick = { localError = null; captchaReload++ }) { Text("重新加载验证码", color = style.text) }
        TextButton(onClick = { password = TextFieldValue(); controller.cancelChallenge(); localError = null }) { Text("取消验证", color = style.text) }
      }
    } else {
      Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val account = state.account
        if (state.guestMode) {
          Text(stringResource(R.string.guest_profile_mode), color = style.text, style = MaterialTheme.typography.h5)
          Text(stringResource(R.string.guest_profile_description), color = style.secondaryText)
          Button(onClick = appState::openOwnProfile) { Text(stringResource(R.string.guest_profile_return)) }
        } else if (account != null || state.hasSession || state.restoring) {
          Text(account?.name ?: "已保存的登录会话", color = style.text, style = MaterialTheme.typography.h5)
          account?.let { Text("UID ${it.uid}" + if (it.vip) " · 大会员" else "", color = style.secondaryText) }
          TextButton(onClick = controller::restore, enabled = !state.busy && !state.restoring) {
            Text(if (state.restoring) "正在恢复登录状态…" else "刷新登录状态", color = style.text)
          }
          if (state.hasSession) {
            TextButton(onClick = controller::logout, enabled = !state.busy) { Text("退出登录", color = style.text) }
          }
        } else if (state.riskPhone != null) {
          Text("验证绑定手机号：${state.riskPhone}", color = style.text)
          if (!state.busy) {
            Button(onClick = controller::beginRiskSms, enabled = state.smsWaitSeconds == 0) {
              Text(if (state.smsWaitSeconds > 0) "${state.smsWaitSeconds} 秒后重发" else "获取安全验证码")
            }
            LoginField("安全验证码", "login-risk-code", riskCode, { riskCode = it }, appState,
                InputFieldKind.NUMBER, ImeAction.Done, codeHandle, style,
                onAction = { controller.verifyRiskSms(riskCode.text) })
            Button(onClick = { controller.verifyRiskSms(riskCode.text) }) { Text("验证并登录") }
            TextButton(onClick = { riskCode = TextFieldValue(); controller.cancelChallenge() }) { Text("取消安全验证", color = style.text) }
            TextButton(onClick = controller::openWebLogin) { Text("改用官方页面验证", color = style.secondaryText) }
          }
        } else {
          Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(LoginPurpose.SMS, LoginPurpose.PASSWORD).forEach { item ->
              OutlinedButton(onClick = {
                controller.cancelChallenge(); method = item; password = TextFieldValue(); code = TextFieldValue(); localError = null
              }, enabled = !state.busy) { Text(if (item == LoginPurpose.SMS) "短信登录" else "密码登录") }
            }
          }
          if (!state.busy) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(value = agreed, role = Role.Checkbox) {
                  agreed = it
                  localError = null
                },
                verticalAlignment = Alignment.CenterVertically,
            ) {
              Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                Checkbox(checked = agreed, onCheckedChange = null,
                    colors = CheckboxDefaults.colors(checkedColor = style.accent, uncheckedColor = style.secondaryText))
              }
              Text("我已阅读并同意哔哩哔哩用户协议和隐私政策", Modifier.weight(1f), color = style.text)
            }
            val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
            Row {
              TextButton(onClick = { uriHandler.openUri("https://www.bilibili.com/blackboard/protocal/licence.html") }) { Text("用户协议", color = style.highlightText) }
              TextButton(onClick = { uriHandler.openUri("https://www.bilibili.com/blackboard/privacy-pc.html") }) { Text("隐私政策", color = style.highlightText) }
            }
            if (method == LoginPurpose.SMS) {
              Text("未注册的手机号可能会创建账号。", color = style.secondaryText)
            }
            if (!agreed) Text(
                if (method == LoginPurpose.SMS) "同意协议后可获取验证码。" else "同意协议后可登录。",
                color = style.secondaryText,
            )
            if (method == LoginPurpose.SMS) {
              LoginField("手机号（+86 中国大陆）", "login-phone", phone,
                  { if (phone.text != it.text) { code = TextFieldValue(); controller.phoneChanged() }; phone = it }, appState,
                  InputFieldKind.NUMBER, ImeAction.Next, accountHandle, style, codeHandle::open)
              Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = ::sendCode, enabled = agreed && state.smsWaitSeconds == 0) {
                  Text(if (state.smsWaitSeconds > 0) "${state.smsWaitSeconds} 秒后重发" else "获取验证码")
                }
              }
              (localError ?: state.error ?: state.message)?.let { Text(it, color = style.text) }
              LoginField("短信验证码", "login-code", code, { code = it }, appState,
                  InputFieldKind.NUMBER, ImeAction.Done, codeHandle, style, ::submit)
            } else {
              LoginField("手机号／邮箱", "login-username", username, { username = it }, appState,
                  InputFieldKind.EMAIL, ImeAction.Next, accountHandle, style, secretHandle::open)
              LoginField("密码", "login-password", password, { password = it }, appState,
                  InputFieldKind.PASSWORD, ImeAction.Done, secretHandle, style, ::submit)
            }
            Button(onClick = ::submit, enabled = agreed) { Text("登录") }
          }
          TextButton(onClick = { password = TextFieldValue(); controller.openWebLogin() }, enabled = !state.busy) {
            Text("使用官方网页登录／完成安全验证", color = style.secondaryText)
          }
        }
        state.restoreError?.takeUnless { state.guestMode }?.let { error ->
          Text(error, color = style.secondaryText)
          if (!state.hasSession) TextButton(onClick = controller::restore, enabled = !state.restoring) {
            Text("重试恢复登录状态", color = style.text)
          }
        }
        if (state.busy) { LinearProgressIndicator(Modifier.fillMaxWidth()); Text("正在处理，请稍候…", color = style.secondaryText) }
        if (state.busy || method != LoginPurpose.SMS || account != null || state.hasSession || state.riskPhone != null) {
          (localError ?: state.error ?: state.message)?.let { Text(it, color = style.text) }
        }
        if (state.busy) TextButton(onClick = { password = TextFieldValue(); controller.cancelChallenge() }) { Text("取消", color = style.text) }
      }
    }
  }
}

@Composable
private fun LoginField(
    label: String, id: String, value: TextFieldValue, changed: (TextFieldValue) -> Unit,
    app: ViriViriAppState, kind: InputFieldKind, action: ImeAction,
    handle: InputFieldHandle, style: WorkbenchPanelStyle, onAction: () -> Unit,
) {
  val lifecycle = LocalLifecycleOwner.current.lifecycle
  Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
      Text(label, color = style.secondaryText)
      TextButton(onClick = handle::switchKeyboard) { Text(handle.alternateKeyboardLabel, color = style.secondaryText) }
    }
    AppInputField(id, value, changed, app.inputController,
        modifier = Modifier.fillMaxWidth().border(1.dp, style.border, MaterialTheme.shapes.small).padding(LocalWorkbenchTheme.current.fieldInset),
        options = InputFieldOptions(kind, label = label), imeAction = action, handle = handle,
        admitted = { app.state.value.accountOpen && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) },
        textStyle = TextStyle(color = style.text), cursorColor = style.text, onEditorAction = onAction)
  }
}
