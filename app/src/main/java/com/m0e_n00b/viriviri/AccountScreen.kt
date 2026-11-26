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
    Text(stringResource(R.string.account_login_unavailable))
    return
  }
  val state by controller.state.collectAsState()
  val riskPhone = state.riskPhone
  val style = LocalWorkbenchTheme.current.panelFor(palette)
  var method by remember { mutableStateOf(LoginPurpose.SMS) }
  var username by remember { mutableStateOf(TextFieldValue()) }
  var password by remember { mutableStateOf(TextFieldValue()) }
  var phone by remember { mutableStateOf(TextFieldValue()) }
  var code by remember { mutableStateOf(TextFieldValue()) }
  var riskCode by remember { mutableStateOf(TextFieldValue()) }
  var agreed by remember { mutableStateOf(false) }
  var captchaReload by remember(state.captcha?.id) { mutableStateOf(0) }
  var localError by remember { mutableStateOf<Int?>(null) }
  val loginError = state.error?.let { error ->
    error.platformCode?.let { stringResource(error.messageRes, it) } ?: stringResource(error.messageRes)
  }
  val feedback = localError?.let { stringResource(it) } ?: loginError
  val message = state.message?.let { stringResource(it) }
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
    if (!agreed) { localError = R.string.account_agreement_required; return }
    if (!phone.text.matches(Regex("1[0-9]{10}"))) { localError = R.string.account_phone_invalid; return }
    appState.inputController.hide()
    controller.sendSms(phone.text)
  }
  fun submit() {
    if (state.busy) return
    localError = null
    if (!agreed) { localError = R.string.account_agreement_required; return }
    if (method == LoginPurpose.SMS) {
      appState.inputController.hide()
      controller.loginSms(phone.text, code.text)
    }
    else if (username.text.isBlank() || password.text.isEmpty()) localError = R.string.account_credentials_required
    else { appState.inputController.hide(); controller.loginPassword(username.text, password.text) }
  }
  val ui by appState.state.collectAsState()
  if (nativeActions != null) HostBackHandler(enabled = !ui.inputUi.visible, onBack = onBack)
  WorkbenchPage(style = style) {
    WorkbenchPageHeader(stringResource(R.string.nav_account), style,
        leading = { PanelIconButton(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.nav_back), style, onClick = onBack) }) {
      if (state.account == null && onOpenHistory != null) TextButton(onClick = onOpenHistory) {
        Text(stringResource(R.string.account_local_history), color = style.text)
      }
      nativeActions?.invoke()
    }
    val captcha = state.captcha
    val webPage = state.webPage
    if (captcha != null || webPage != null) {
      Text(message ?: stringResource(R.string.account_verify_continue), color = style.secondaryText)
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
          onError = { localError = R.string.account_verify_load_failed },
      )
      feedback?.let { Text(it, color = style.text) }
      Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (webPage != null) Button(onClick = { controller.completeWebLogin(state.webAttemptId) }, enabled = !state.busy) { Text(stringResource(R.string.account_verify_done)) }
        if (captcha != null && localError != null) TextButton(onClick = { localError = null; captchaReload++ }) { Text(stringResource(R.string.account_reload_captcha), color = style.text) }
        TextButton(onClick = { password = TextFieldValue(); controller.cancelChallenge(); localError = null }) { Text(stringResource(R.string.account_cancel_verification), color = style.text) }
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
          Text(account?.name ?: stringResource(R.string.account_saved_session), color = style.text, style = MaterialTheme.typography.h5)
          account?.let { Text(if (it.vip) stringResource(R.string.account_vip_uid, it.uid) else "UID ${it.uid}", color = style.secondaryText) }
          TextButton(onClick = controller::restore, enabled = !state.busy && !state.restoring) {
            Text(if (state.restoring) stringResource(R.string.account_restoring) else stringResource(R.string.account_refresh), color = style.text)
          }
          if (state.hasSession) {
            TextButton(onClick = controller::logout, enabled = !state.busy) { Text(stringResource(R.string.account_sign_out), color = style.text) }
          }
        } else if (riskPhone != null) {
          val verificationLabel = if (riskPhone.isBlank()) stringResource(R.string.account_verify_linked_phone)
              else stringResource(R.string.account_verify_phone, riskPhone)
          Text(verificationLabel, color = style.text)
          if (!state.busy) {
            Button(onClick = controller::beginRiskSms, enabled = state.smsWaitSeconds == 0) {
              Text(if (state.smsWaitSeconds > 0) stringResource(R.string.account_resend_wait, state.smsWaitSeconds) else stringResource(R.string.account_get_security_code))
            }
            LoginField(stringResource(R.string.account_security_code), "login-risk-code", riskCode, { riskCode = it }, appState,
                InputFieldKind.NUMBER, ImeAction.Done, codeHandle, style,
                onAction = { controller.verifyRiskSms(riskCode.text) })
            Button(onClick = { controller.verifyRiskSms(riskCode.text) }) { Text(stringResource(R.string.account_verify_sign_in)) }
            TextButton(onClick = { riskCode = TextFieldValue(); controller.cancelChallenge() }) { Text(stringResource(R.string.account_cancel_security), color = style.text) }
            TextButton(onClick = controller::openWebLogin) { Text(stringResource(R.string.account_official_verify), color = style.secondaryText) }
          }
        } else {
          Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(LoginPurpose.SMS, LoginPurpose.PASSWORD).forEach { item ->
              OutlinedButton(onClick = {
                controller.cancelChallenge(); method = item; password = TextFieldValue(); code = TextFieldValue(); localError = null
              }, enabled = !state.busy) { Text(if (item == LoginPurpose.SMS) stringResource(R.string.account_sms_sign_in) else stringResource(R.string.account_password_sign_in)) }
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
              Text(stringResource(R.string.account_agreement), Modifier.weight(1f), color = style.text)
            }
            val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
            Row {
              TextButton(onClick = { uriHandler.openUri("https://www.bilibili.com/blackboard/protocal/licence.html") }) { Text(stringResource(R.string.account_terms), color = style.highlightText) }
              TextButton(onClick = { uriHandler.openUri("https://www.bilibili.com/blackboard/privacy-pc.html") }) { Text(stringResource(R.string.account_privacy), color = style.highlightText) }
            }
            if (method == LoginPurpose.SMS) {
              Text(stringResource(R.string.account_sms_registration), color = style.secondaryText)
            }
            if (!agreed) Text(
                if (method == LoginPurpose.SMS) stringResource(R.string.account_terms_before_code) else stringResource(R.string.account_terms_before_login),
                color = style.secondaryText,
            )
            if (method == LoginPurpose.SMS) {
              LoginField(stringResource(R.string.account_phone), "login-phone", phone,
                  { if (phone.text != it.text) { code = TextFieldValue(); controller.phoneChanged() }; phone = it }, appState,
                  InputFieldKind.NUMBER, ImeAction.Next, accountHandle, style, codeHandle::open)
              Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = ::sendCode, enabled = agreed && state.smsWaitSeconds == 0) {
                  Text(if (state.smsWaitSeconds > 0) stringResource(R.string.account_resend_wait, state.smsWaitSeconds) else stringResource(R.string.account_get_code))
                }
              }
              (feedback ?: message)?.let { Text(it, color = style.text) }
              LoginField(stringResource(R.string.account_sms_code), "login-code", code, { code = it }, appState,
                  InputFieldKind.NUMBER, ImeAction.Done, codeHandle, style, ::submit)
            } else {
              LoginField(stringResource(R.string.account_username), "login-username", username, { username = it }, appState,
                  InputFieldKind.EMAIL, ImeAction.Next, accountHandle, style, secretHandle::open)
              LoginField(stringResource(R.string.account_password), "login-password", password, { password = it }, appState,
                  InputFieldKind.PASSWORD, ImeAction.Done, secretHandle, style, ::submit)
            }
            Button(onClick = ::submit, enabled = agreed) { Text(stringResource(R.string.account_sign_in)) }
          }
          TextButton(onClick = { password = TextFieldValue(); controller.openWebLogin() }, enabled = !state.busy) {
            Text(stringResource(R.string.account_official_sign_in), color = style.secondaryText)
          }
        }
        state.restoreError?.takeUnless { state.guestMode }?.let { error ->
          Text(stringResource(error), color = style.secondaryText)
          if (!state.hasSession) TextButton(onClick = controller::restore, enabled = !state.restoring) {
            Text(stringResource(R.string.account_retry_restore), color = style.text)
          }
        }
        if (state.busy) { LinearProgressIndicator(Modifier.fillMaxWidth()); Text(stringResource(R.string.common_processing), color = style.secondaryText) }
        if (state.busy || method != LoginPurpose.SMS || account != null || state.hasSession || state.riskPhone != null) {
          (feedback ?: message)?.let { Text(it, color = style.text) }
        }
        if (state.busy) TextButton(onClick = { password = TextFieldValue(); controller.cancelChallenge() }) { Text(stringResource(R.string.common_cancel), color = style.text) }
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
      TextButton(onClick = handle::switchKeyboard) { Text(stringResource(handle.alternateKeyboardLabelRes), color = style.secondaryText) }
    }
    AppInputField(id, value, changed, app.inputController,
        modifier = Modifier.fillMaxWidth().border(1.dp, style.border, MaterialTheme.shapes.small).padding(LocalWorkbenchTheme.current.fieldInset),
        options = InputFieldOptions(kind, label = label), imeAction = action, handle = handle,
        admitted = { app.state.value.accountOpen && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) },
        textStyle = TextStyle(color = style.text), cursorColor = style.text, onEditorAction = onAction)
  }
}
