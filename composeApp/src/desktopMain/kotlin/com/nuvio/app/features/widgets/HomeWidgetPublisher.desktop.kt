package com.nuvio.app.features.widgets

/** Desktop has no home-screen widgets. */
internal actual object HomeWidgetPublisher {
    actual fun publish(continueWatching: List<HomeWidgetItem>, upcoming: List<HomeWidgetItem>) = Unit
}
