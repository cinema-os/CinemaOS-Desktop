package com.nuvio.app.core.ui

import androidx.compose.ui.input.pointer.PointerEvent

expect fun PointerEvent.isBackButtonPress(): Boolean

expect fun PointerEvent.isForwardButtonPress(): Boolean
