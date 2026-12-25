package com.nuvio.app.core.ui

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventType

@OptIn(ExperimentalComposeUiApi::class)
actual fun PointerEvent.isBackButtonPress(): Boolean =
    type == PointerEventType.Press && button == PointerButton.Back

@OptIn(ExperimentalComposeUiApi::class)
actual fun PointerEvent.isForwardButtonPress(): Boolean =
    type == PointerEventType.Press && button == PointerButton.Forward
