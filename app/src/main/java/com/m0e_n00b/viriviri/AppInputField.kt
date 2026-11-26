package com.m0e_n00b.viriviri

import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.PlatformTextInputInterceptor
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.*
import android.util.Log
import android.os.SystemClock
import android.view.inputmethod.EditorInfo
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.m0e_n00b.spatialworkbench.core.InputMode
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first

/** Per-field explicit actions; callbacks are removed when the owning composition is disposed. */
class InputFieldHandle(keyboardChoice: MutableState<InputMode> = mutableStateOf(InputMode.INTERNAL)) {
  // Login fields share this choice for the lifetime of one form. Each field owns its connection.
  internal var preferredMode by keyboardChoice
  private val alternateMode get() = if (preferredMode == InputMode.SYSTEM) InputMode.INTERNAL else InputMode.SYSTEM
  @get:androidx.annotation.StringRes
  val alternateKeyboardLabelRes get() = if (alternateMode == InputMode.INTERNAL) R.string.keyboard_internal else R.string.keyboard_system
  fun open() { request?.invoke(preferredMode) }
  fun switchKeyboard() { request?.invoke(alternateMode) }
  internal var request: ((InputMode) -> Unit)? = null
  fun internal() { request?.invoke(InputMode.INTERNAL) }
  fun system() { request?.invoke(InputMode.SYSTEM) }
  internal var initializeRequest: ((() -> Boolean) -> Boolean)? = null
  /** Explicit page entry resets transient conversion state without clearing the document. */
  fun initializeInternal(admitted: () -> Boolean = { true }): Boolean = initializeRequest?.invoke(admitted) ?: false
  internal var dismissRequest: (() -> Unit)? = null
  fun dismiss() { dismissRequest?.invoke() }
}

/** Project a bounded plain-text window around the active caret; all returned offsets are local. */
internal fun TextFieldValue.inputReadoutWindow(): TextFieldValue {
  val limit = 1000
  val caret = selection.end.coerceIn(0, text.length)
  var start = (caret - limit / 2).coerceIn(0, (text.length - limit).coerceAtLeast(0))
  fun splitsPair(offset: Int) = offset in 1 until text.length &&
      text[offset - 1].isHighSurrogate() && text[offset].isLowSurrogate()
  if (splitsPair(start)) start++
  var end = start + minOf(text.length - start, limit)
  if (splitsPair(end)) end--
  fun local(range: androidx.compose.ui.text.TextRange) = androidx.compose.ui.text.TextRange(
      range.start.coerceIn(start, end) - start, range.end.coerceIn(start, end) - start)
  return TextFieldValue(text.substring(start, end), local(selection),
      composition?.takeIf { it.max > start && it.min < end }?.let(::local))
}

/** The field owns TextFieldValue; the console only obtains a lifecycle-bound InputConnection. */
@OptIn(ExperimentalComposeUiApi::class, ExperimentalLayoutApi::class)
@Composable
fun AppInputField(
    id: String,
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    controller: AppInputController,
    modifier: Modifier = Modifier,
    options: InputFieldOptions = InputFieldOptions(),
    imeAction: ImeAction = if (options.singleLine) ImeAction.Done else ImeAction.None,
    handle: InputFieldHandle = remember { InputFieldHandle() },
    textStyle: TextStyle = TextStyle.Default,
    cursorColor: Color = Color.White,
    onEditorAction: () -> Unit = {},
    readoutLabel: String? = null,
    admitted: () -> Boolean = { true },
    decorationBox: @Composable (innerTextField: @Composable () -> Unit) -> Unit = { it() },
) {
  val owner = remember(controller, id) { Any() }
  val focus = remember { FocusRequester() }
  val keyboard = LocalSoftwareKeyboardController.current
  val view = LocalView.current
  val focusManager = LocalFocusManager.current
  val currentValue by rememberUpdatedState(value)
  val currentLabel by rememberUpdatedState(readoutLabel)
  val allowed by rememberUpdatedState(admitted)
  val readout = remember(owner, options) { {
    // Only an explicit TEXT opt-in; cap the projection independently of caller validation.
    currentLabel?.takeIf { options.kind == InputFieldKind.TEXT }?.let { label ->
      InputReadout(label.take(80), currentValue.inputReadoutWindow())
    }
  } }
  SideEffect { controller.refreshReadout(owner) }
  val action by rememberUpdatedState(onEditorAction)
  val changed by rememberUpdatedState(onValueChange)
  var requestedMode by remember(owner) { mutableStateOf(InputMode.INTERNAL) }
  var requestRevision by remember(owner) { mutableLongStateOf(0L) }
  var requestEpoch by remember(owner) { mutableLongStateOf(-1L) }
  var requestStartedAt by remember(owner) { mutableLongStateOf(0L) }
  var feedbackRevision by remember(owner) { mutableLongStateOf(0L) }
  var feedbackTimedOut by remember(owner) { mutableStateOf(false) }
  var connectedRevision by remember(owner) { mutableLongStateOf(0L) }
  val controllerState by controller.state.collectAsState()
  val lifecycle = LocalLifecycleOwner.current.lifecycle
  val imeVisible = WindowInsets.isImeVisible
  // A mode lifetime, independent of connection/editor epochs. Reconnects and edits
  // must not invalidate it, but an old INTERNAL interceptor cannot survive SYSTEM.
  var sessionRequest by remember(owner) { mutableStateOf(Any()) }
  // Capture the value, rather than only its State container, so changing modes replaces
  // the interceptor and restarts the upstream platform session.
  val mode = requestedMode
  fun activate(mode: InputMode) {
    controller.activate(owner, id, options, imeAction, mode, { action() }, { handle.system() }, readout, { allowed() })
  }
  fun editorAction() {
    if (controller.isActiveOwner(owner) && allowed()) action()
  }
  fun request(mode: InputMode) {
    if (!allowed()) return
    requestStartedAt = SystemClock.uptimeMillis()
    connectedRevision = 0L
    if (requestedMode != mode) sessionRequest = Any()
    requestedMode = mode
    handle.preferredMode = mode
    if (mode == InputMode.INTERNAL) keyboard?.hide()
    activate(mode)
    requestEpoch = controller.state.value.epoch
    requestRevision++
    feedbackRevision = if (mode == InputMode.SYSTEM) requestRevision else 0L
    feedbackTimedOut = false
    if (mode == InputMode.INTERNAL) {
      view.requestFocus()
      focus.requestFocus()
    } else if (BuildConfig.DEBUG) {
      Log.i("AppInputHandoff", "request SYSTEM epoch=$requestEpoch revision=$requestRevision uptimeMs=$requestStartedAt elapsedMs=0 windowFocus=${view.hasWindowFocus()} viewFocus=${view.hasFocus()}")
    }
    // SYSTEM must wait until its interceptor has been composed. Focusing here can
    // start the old INTERNAL interceptor synchronously and invalidate this request.
  }
  DisposableEffect(handle, owner, options, imeAction) {
    handle.request = { request(it) }
    handle.initializeRequest = { admit ->
      // Consume navigation only after the current field has installed this callback
      // and confirmed its live host admission.
      if (allowed() && admit()) {
        controller.externalEdit(owner)
        if (currentValue.composition != null) changed(currentValue.copy(composition = null))
        request(InputMode.INTERNAL)
        true
      } else false
    }
    handle.dismissRequest = {
      feedbackRevision = 0L
      if (controller.isActiveOwner(owner)) {
        controller.release(owner)
        keyboard?.hide()
        focusManager.clearFocus(force = true)
      }
    }
    onDispose {
      handle.request = null; handle.initializeRequest = null; handle.dismissRequest = null
      controller.release(owner)
    }
  }
  DisposableEffect(lifecycle, owner) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP ||
          event == Lifecycle.Event.ON_DESTROY) feedbackRevision = 0L
    }
    lifecycle.addObserver(observer)
    onDispose { lifecycle.removeObserver(observer) }
  }
  val renderedFeedbackRevision = feedbackRevision
  val renderedRequestRevision = requestRevision
  val renderedFeedbackEpoch = requestEpoch
  // Effects and recovery buttons retain this immutable identity. A newer request
  // can be published before recomposition cancels/replaces the old callbacks.
  fun ownsFeedback() = renderedFeedbackRevision > 0L &&
      renderedFeedbackRevision == renderedRequestRevision &&
      feedbackRevision == renderedFeedbackRevision && requestRevision == renderedRequestRevision &&
      requestEpoch == renderedFeedbackEpoch
  fun feedbackIsLive() = ownsFeedback() && requestedMode == InputMode.SYSTEM &&
      controller.state.value.mode == InputMode.SYSTEM && controller.state.value.epoch == renderedFeedbackEpoch &&
      controller.isActiveOwner(owner) && allowed() && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
  val feedbackCurrent = ownsFeedback() && mode == InputMode.SYSTEM &&
      controllerState.mode == InputMode.SYSTEM && controllerState.epoch == renderedFeedbackEpoch && feedbackIsLive()
  LaunchedEffect(renderedFeedbackRevision, renderedFeedbackEpoch, feedbackCurrent, imeVisible) {
    if (!feedbackCurrent || imeVisible) {
      if (ownsFeedback()) feedbackRevision = 0L
      return@LaunchedEffect
    }
    // Admission can read snapshot state even if no other field UI changes. This
    // observer only cancels feedback; it never schedules an IME/focus operation.
    launch {
      snapshotFlow { allowed() }.first { !it }
      if (ownsFeedback()) feedbackRevision = 0L
    }
    delay(3000L)
    if (feedbackIsLive()) feedbackTimedOut = true
    // A missing floating-IME visibility signal must produce recovery UI, never a
    // permanent spinner or a false success. Keep admission observation alive.
    awaitCancellation()
  }
  // Re-focus after the requested interceptor has been composed, never after an arbitrary
  // frame delay. The request's original editor/epoch must still own the handoff.
  val handoffRevision = requestRevision
  val handoffEpoch = requestEpoch
  LaunchedEffect(handoffRevision, handoffEpoch, mode) {
    fun stillOwnsRequest() = requestRevision == handoffRevision && requestedMode == InputMode.SYSTEM &&
        allowed() && controller.isActiveOwner(owner) && controller.state.value.mode == InputMode.SYSTEM &&
        controller.state.value.epoch == handoffEpoch
    if (handoffRevision > 0L && mode == InputMode.SYSTEM && stillOwnsRequest()) {
      view.requestFocus()
      if (stillOwnsRequest()) {
        focus.requestFocus()
        if (BuildConfig.DEBUG) Log.i("AppInputHandoff", "focus SYSTEM epoch=$handoffEpoch revision=$handoffRevision elapsedMs=${SystemClock.uptimeMillis() - requestStartedAt} windowFocus=${view.hasWindowFocus()} viewFocus=${view.hasFocus()}")
      }
    }
  }
  LaunchedEffect(value.composition, value.text) {
    if (value.composition == null && controller.state.value.session.raw.isNotEmpty()) controller.externalEdit(owner)
  }
  // A repeated explicit SYSTEM request also restarts a dismissed platform session.
  val systemRevision = if (mode == InputMode.SYSTEM) requestRevision else 0L
  val systemEpoch = if (mode == InputMode.SYSTEM) requestEpoch else -1L
  val composedSessionRequest = sessionRequest
  val systemStartedAt = requestStartedAt
  val interceptor = remember(controller, owner, mode, options, systemRevision, systemEpoch, composedSessionRequest) {
    PlatformTextInputInterceptor { platformRequest, next ->
      if (mode == InputMode.SYSTEM) {
        if (!allowed() || !controller.isActiveOwner(owner) || sessionRequest !== composedSessionRequest ||
            requestRevision != systemRevision || controller.state.value.mode != InputMode.SYSTEM ||
            controller.state.value.epoch != systemEpoch) {
          if (BuildConfig.DEBUG) Log.i("AppInputHandoff", "reject SYSTEM expectedEpoch=$systemEpoch actualEpoch=${controller.state.value.epoch} revision=$systemRevision elapsedMs=${SystemClock.uptimeMillis() - systemStartedAt} windowFocus=${view.hasWindowFocus()}")
          awaitCancellation()
        }
        view.requestFocus()
        if (BuildConfig.DEBUG) Log.i("AppInputHandoff", "start SYSTEM epoch=$systemEpoch revision=$systemRevision elapsedMs=${SystemClock.uptimeMillis() - systemStartedAt} windowFocus=${view.hasWindowFocus()} viewFocus=${view.hasFocus()}")
        // This real field session opens the system IME. A separate keyboard.show() can
        // race the old internal connection's teardown or address the console's window.
        val request = object : PlatformTextInputMethodRequest {
          override fun createInputConnection(outAttributes: EditorInfo): android.view.inputmethod.InputConnection {
            val connection = platformRequest.createInputConnection(outAttributes)
            if (requestRevision == systemRevision && sessionRequest === composedSessionRequest &&
                requestedMode == InputMode.SYSTEM && controller.isActiveOwner(owner) &&
                controller.state.value.epoch == systemEpoch) connectedRevision = systemRevision
            if (BuildConfig.DEBUG) Log.i("AppInputHandoff", "connection SYSTEM epoch=$systemEpoch revision=$systemRevision elapsedMs=${SystemClock.uptimeMillis() - systemStartedAt} windowFocus=${view.hasWindowFocus()}")
            if (options.kind == InputFieldKind.PASSWORD)
              outAttributes.imeOptions = outAttributes.imeOptions or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
            return connection
          }
        }
        next.startInputMethod(request)
      } else {
        val info = EditorInfo()
        val connection = platformRequest.createInputConnection(info)
        val token = controller.connect(owner, connection, info) {
          requestedMode == InputMode.INTERNAL && sessionRequest === composedSessionRequest
        }
        try { awaitCancellation() } finally {
          controller.disconnect(token)
          connection.closeConnection()
        }
      }
    }
  }
  BoxWithConstraints(modifier = modifier, propagateMinConstraints = true) {
    val showFeedback = feedbackCurrent && !imeVisible
    // Reserve the small status row before measuring a multiline editor. Search is
    // hosted in a fixed 40dp row; comments cap the whole field at 90dp.
    val editorMaxHeight = if (showFeedback && maxHeight != Dp.Infinity)
      (maxHeight - 18.dp).coerceAtLeast(0.dp) else Dp.Infinity
    Column {
      InterceptPlatformTextInput(interceptor = interceptor) {
        BasicTextField(
            value = value,
            onValueChange = {
              // Editing after the new platform connection is usable ends cosmetic
              // feedback, without claiming that a floating IME became visible.
              if (mode == InputMode.SYSTEM && connectedRevision == requestRevision &&
                  (it.text != currentValue.text || it.selection != currentValue.selection)) feedbackRevision = 0L
              // Our InputConnection callbacks arrive within an applying transaction. Pointer,
              // hardware-key and system-IME changes reset the old candidate generation.
              val external = controller.externalEdit(owner)
              changed(if (external) it.copy(composition = null) else it)
            },
            modifier = Modifier.fillMaxWidth().heightIn(max = editorMaxHeight).pointerInput(owner, handle) {
              awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                // A tap in a live system session belongs to the editor (caret/selection).
                val active = controller.state.value
                if (!controller.isActiveOwner(owner) ||
                    (active.mode == InputMode.INTERNAL && !active.visible)) handle.open()
              }
            }.focusRequester(focus).onFocusChanged {
              if (it.isFocused && !controller.isActiveOwner(owner)) {
                request(handle.preferredMode)
              }
            },
            textStyle = textStyle,
            singleLine = options.singleLine,
            visualTransformation = if (options.kind == InputFieldKind.PASSWORD) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(
                keyboardType = when (options.kind) {
                  InputFieldKind.TEXT -> KeyboardType.Text
                  InputFieldKind.PASSWORD -> KeyboardType.Password
                  InputFieldKind.EMAIL -> KeyboardType.Email
                  InputFieldKind.NUMBER -> KeyboardType.Number
                },
                autoCorrectEnabled = !options.direct,
                imeAction = imeAction,
            ),
            keyboardActions = KeyboardActions(
                onSearch = { editorAction() }, onDone = { editorAction() }, onNext = { editorAction() },
            ),
            cursorBrush = SolidColor(cursorColor),
            decorationBox = decorationBox,
        )
      }
      if (showFeedback) {
        SystemKeyboardRequestFeedback(feedbackTimedOut, textStyle, cursorColor,
            retry = { if (feedbackIsLive()) request(InputMode.SYSTEM) },
            internal = { if (feedbackIsLive()) request(InputMode.INTERNAL) })
      }
    }
  }
}

/** A sibling of the editor, so recovery buttons leave cursor gestures alone. */
@Composable
private fun SystemKeyboardRequestFeedback(
    timedOut: Boolean, textStyle: TextStyle, fallbackColor: Color,
    retry: () -> Unit, internal: () -> Unit,
) {
  val color = if (textStyle.color == Color.Unspecified) fallbackColor else textStyle.color
  Row(Modifier.fillMaxWidth().heightIn(min = 18.dp),
      verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    if (!timedOut) CircularProgressIndicator(Modifier.size(12.dp), color = color, strokeWidth = 1.dp)
    Text(if (timedOut) stringResource(R.string.keyboard_system_timeout) else stringResource(R.string.keyboard_system_opening),
        modifier = Modifier.weight(1f), style = textStyle.copy(color = color, fontSize = 11.sp),
        maxLines = 1, overflow = TextOverflow.Ellipsis)
    if (timedOut) {
      Text(stringResource(R.string.retry), Modifier.focusProperties { canFocus = false }.clickable(onClick = retry),
          style = textStyle.copy(color = color, fontSize = 11.sp))
      Text(stringResource(R.string.keyboard_internal_short), Modifier.focusProperties { canFocus = false }.clickable(onClick = internal),
          style = textStyle.copy(color = color, fontSize = 11.sp))
    }
  }
}
