package org.sjbtimdan.linden.capture

/**
 * Whether [enabledListeners] — the colon-separated
 * `enabled_notification_listeners` system setting — contains [packageName] as an
 * enabled listener. OEMs store the component short-form (`pkg/.Listener`), so
 * the match is on the package part before the `/` rather than a flattened
 * component comparison.
 */
fun listenerListContainsPackage(enabledListeners: String?, packageName: String): Boolean =
    enabledListeners?.split(':')?.any { entry ->
        entry.substringBefore('/').equals(packageName, ignoreCase = true)
    } == true

/**
 * Human description of how long the listener has been without a connection.
 * [lastConnectedMillis] of 0 means no connection was ever recorded; otherwise
 * the elapsed time is reported in whole minutes.
 */
fun inactivityDescription(lastConnectedMillis: Long, nowMillis: Long): String {
    if (lastConnectedMillis == 0L) return "no recorded connection"
    val staleMinutes = (nowMillis - lastConnectedMillis) / 60_000L
    return "inactive for ~$staleMinutes minutes"
}
