package org.sjbtimdan.linden.ui.capture

import androidx.compose.runtime.Composable

/**
 * State of Linden's notification listener in system settings. [supported] is
 * false on platforms without notification access (the JVM test target). [granted] is
 * re-checked when the host resumes, because the grant happens outside the app;
 * [openSettings] opens the system toggle to grant or revoke it; [recover]
 * performs the platform's full capture recovery and is a no-op without [granted].
 */
data class NotificationAccess(
    val supported: Boolean,
    val granted: Boolean,
    val openSettings: () -> Unit,
    val recover: () -> Unit = {},
)

@Composable
expect fun rememberNotificationAccess(recover: () -> Unit = {}): NotificationAccess

/** Launcher apps offered in the capture allowlist; empty where unsupported. */
@Composable
expect fun rememberCapturableApps(): List<CapturableApp>
