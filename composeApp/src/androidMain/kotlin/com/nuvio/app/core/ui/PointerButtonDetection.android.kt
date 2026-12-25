package com.nuvio.app.core.ui

import androidx.compose.ui.input.pointer.PointerEvent

actual fun PointerEvent.isBackButtonPress(): Boolean = false

actual fun PointerEvent.isForwardButtonPress(): Boolean = false
