package com.nuvio.app.core.ui

import androidx.compose.runtime.Composable

/** Desktop windows have no system bars to tint. */
@Composable
actual fun SystemBarsAppearance(lightBackground: Boolean) = Unit
