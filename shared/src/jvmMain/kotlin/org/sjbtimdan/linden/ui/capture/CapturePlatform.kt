package org.sjbtimdan.linden.ui.capture

import androidx.compose.runtime.Composable

/** Notification capture is Android-only: the JVM target reports it as unsupported. */
@Composable
actual fun rememberNotificationAccess(recover: () -> Unit): NotificationAccess =
    NotificationAccess(supported = false, granted = false, openSettings = {}, recover = recover)

@Composable
actual fun rememberCapturableApps(): List<CapturableApp> = emptyList()
