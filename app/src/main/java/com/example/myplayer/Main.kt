package com.example.myplayer

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.example.myplayer.data.local.datastore.SettingsDataStore
import com.example.myplayer.data.update.InAppUpdateManager
import com.example.myplayer.data.update.PostUpdateResult
import com.example.myplayer.data.update.UpdateChecker
import com.example.myplayer.data.update.UpdateInfo
import com.example.myplayer.data.update.WindowsInstallHelper
import com.example.myplayer.di.AppContainer
import com.example.myplayer.playback.MusicController
import com.example.myplayer.ui.components.WhatsNewDialog
import com.example.myplayer.ui.components.WhatsNewRepository
import com.example.myplayer.ui.myplayer.MyPlayerRemoteNotificationManager
import com.example.myplayer.ui.myplayer.MyPlayerRemoteNotificationPopupDialog
import com.example.myplayer.ui.navigation.DesktopSingleInstanceBridge
import com.example.myplayer.ui.navigation.ExternalIntentParser
import com.example.myplayer.ui.navigation.MyPlayerDeepLinkRouter
import com.example.myplayer.ui.screens.main.DesktopFloatingWidgetStyle
import com.example.myplayer.ui.screens.main.DesktopShortcutState
import com.example.myplayer.ui.screens.main.FloatingMiniPlayerWindow
import com.example.myplayer.ui.screens.main.LocalDesktopShortcutState
import com.example.myplayer.ui.screens.main.MainScreen
import com.example.myplayer.ui.theme.LiquidGlassBackdropLayer
import com.example.myplayer.ui.theme.MyPlayerTheme
import com.example.myplayer.ui.theme.ThemeState
import com.example.myplayer.ui.theme.themeShape
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.awt.Frame
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import java.awt.event.WindowStateListener

fun main(args: Array<String> = emptyArray()) {
    System.setProperty("sun.java2d.uiScale.enabled", "true")
    System.setProperty("sun.java2d.dpiaware", "true")

    if (DesktopSingleInstanceBridge.tryForwardToRunningInstance(args)) {
        return
    }

    // Start initializing AppContainer on a high-priority bootstrap thread concurrently
    // while Compose/Skiko initializes the native OS window so the window opens immediately.
    // Ensure SQLite WAL checkpoint & clean resource flush whenever Windows/installer sends WM_CLOSE
    Runtime.getRuntime().addShutdownHook(Thread({
        runCatching { AppContainer.cleanup() }
    }, "MyPlayer-ShutdownFlush"))

    val bootstrapThread = Thread({
        runCatching { AppContainer.initialize() }
    }, "MyPlayer-FastBootstrap").apply {
        isDaemon = true
        priority = Thread.MAX_PRIORITY
        start()
    }

    val restoreCallbackHolder = arrayOfNulls<() -> Unit>(1)
    DesktopSingleInstanceBridge.startServer { incomingArgs ->
        ExternalIntentParser.parseArgs(incomingArgs.toTypedArray()).forEach { parsed ->
            MyPlayerDeepLinkRouter.handleParsedIntent(parsed)
        }
        restoreCallbackHolder[0]?.invoke()
    }
    ExternalIntentParser.parseArgs(args).forEach { initialIntent ->
        MyPlayerDeepLinkRouter.handleParsedIntent(initialIntent)
    }

    application {
        val shortcutState = remember { DesktopShortcutState() }
        val mainWindowState = rememberWindowState(width = 1200.dp, height = 800.dp)
        var isMainWindowMinimized by remember { mutableStateOf(false) }
        var isHiddenToTray by remember { mutableStateOf(false) }
        var popupDismissedForMinimize by remember { mutableStateOf(false) }
        var mainAwtWindow by remember { mutableStateOf<java.awt.Window?>(null) }
        var showWhatsNewState by remember { mutableStateOf<Boolean?>(null) }
        var availableUpdateState by remember { mutableStateOf<UpdateInfo?>(null) }
        var markWhatsNewSeen: (() -> Unit)? by remember { mutableStateOf(null) }
        var dismissUpdateDialog: (() -> Unit)? by remember { mutableStateOf(null) }

        val performCleanExit: () -> Unit = {
            try {
                // FilmCraft-style on_exit hook: launch any scheduled pending silent update
                AppContainer.get(InAppUpdateManager::class.java)?.runPendingUpdateIfScheduled()
            } catch (_: Throwable) {}
            try {
                AppContainer.cleanup()
            } catch (_: Throwable) {}
            exitApplication()
            kotlin.system.exitProcess(0)
        }

        val restoreMainWindowAction: () -> Unit = {
            isHiddenToTray = false
            mainWindowState.isMinimized = false
            isMainWindowMinimized = false
            (mainAwtWindow as? Frame)?.let { frame ->
                frame.extendedState = frame.extendedState and Frame.ICONIFIED.inv()
                frame.isVisible = true
                frame.toFront()
                frame.requestFocus()
            }
        }
        restoreCallbackHolder[0] = restoreMainWindowAction

        LaunchedEffect(mainWindowState.isMinimized) {
            isMainWindowMinimized = mainWindowState.isMinimized
            if (mainWindowState.isMinimized) {
                popupDismissedForMinimize = false
            }
        }

        val settingsDataStore = remember {
            runCatching { bootstrapThread.join(1500L) }
            AppContainer.initialize()
            AppContainer.get(SettingsDataStore::class.java)
        }
        val widgetPinned by (settingsDataStore?.floatingWidgetPinned ?: kotlinx.coroutines.flow.flowOf(false))
            .collectAsState(initial = false)
        val widgetStyleKey by (settingsDataStore?.floatingWidgetStyle ?: kotlinx.coroutines.flow.flowOf("wide"))
            .collectAsState(initial = "wide")
        val minimizeToTray by (settingsDataStore?.minimizeToTray ?: kotlinx.coroutines.flow.flowOf(false))
            .collectAsState(initial = false)
        val appScope = rememberCoroutineScope()

        Tray(
            icon = painterResource(R.drawable.app_icon_spark),
            tooltip = "MyPlayer Desktop",
            onAction = restoreMainWindowAction,
            menu = {
                Item("Show / Restore MyPlayer", onClick = restoreMainWindowAction)
                Separator()
                Item("Play / Pause", onClick = {
                    AppContainer.get(MusicController::class.java)?.playPause()
                })
                Item("Next Track", onClick = {
                    AppContainer.get(MusicController::class.java)?.skipToNext()
                })
                Item("Previous Track", onClick = {
                    AppContainer.get(MusicController::class.java)?.skipToPrevious()
                })
                Separator()
                Item(
                    text = if (widgetPinned) "Unpin Floating Widget" else "Pin Floating Widget",
                    onClick = {
                        appScope.launch { settingsDataStore?.setFloatingWidgetPinned(!widgetPinned) }
                    }
                )
                Separator()
                Item("Exit MyPlayer", onClick = performCleanExit)
            }
        )

        Window(
            onCloseRequest = {
                if (minimizeToTray) {
                    isHiddenToTray = true
                    mainWindowState.isMinimized = true
                    isMainWindowMinimized = true
                    popupDismissedForMinimize = false
                } else {
                    performCleanExit()
                }
            },
            visible = !isHiddenToTray,
            title = "MyPlayer",
            icon = painterResource(R.drawable.app_icon_spark),
            state = mainWindowState,
            onPreviewKeyEvent = { event ->
                if (event.type != KeyEventType.KeyDown) {
                    false
                } else {
                    val isCtrl = event.isCtrlPressed && !event.isAltPressed && !event.isMetaPressed
                    val isAlt = event.isAltPressed && !event.isCtrlPressed && !event.isMetaPressed
                    val textFocused = shortcutState.isTextFieldFocused
                    val hasWindowModal = (showWhatsNewState == true) ||
                        availableUpdateState != null ||
                        MyPlayerRemoteNotificationManager.activeRemotePopup != null
                    val modalActive = hasWindowModal || shortcutState.hasActiveModal

                    when {
                        event.key == Key.Escape -> {
                            when {
                                showWhatsNewState == true -> {
                                    markWhatsNewSeen?.invoke()
                                    true
                                }
                                MyPlayerRemoteNotificationManager.activeRemotePopup != null -> {
                                    MyPlayerRemoteNotificationManager.dismissActivePopup()
                                    true
                                }
                                availableUpdateState != null -> {
                                    dismissUpdateDialog?.invoke()
                                    true
                                }
                                else -> shortcutState.onEscape?.invoke() ?: false
                            }
                        }
                        event.key == Key.MediaNext -> {
                            shortcutState.onNext?.invoke()
                            true
                        }
                        event.key == Key.MediaPrevious -> {
                            shortcutState.onPrevious?.invoke()
                            true
                        }
                        event.key == Key.MediaPlayPause || event.key == Key.MediaPlay || event.key == Key.MediaPause -> {
                            shortcutState.onPlayPause?.invoke()
                            true
                        }
                        isCtrl && event.key == Key.DirectionRight && !textFocused -> {
                            shortcutState.onNext?.invoke()
                            true
                        }
                        isCtrl && event.key == Key.DirectionLeft && !textFocused -> {
                            shortcutState.onPrevious?.invoke()
                            true
                        }
                        isCtrl && event.key == Key.DirectionUp -> {
                            shortcutState.onVolumeDelta?.invoke(0.05f)
                            true
                        }
                        isCtrl && event.key == Key.DirectionDown -> {
                            shortcutState.onVolumeDelta?.invoke(-0.05f)
                            true
                        }
                        isCtrl && event.key == Key.M -> {
                            shortcutState.onToggleMute?.invoke()
                            true
                        }
                        isCtrl && event.key == Key.Spacebar -> {
                            shortcutState.onPlayPause?.invoke()
                            true
                        }
                        isCtrl && event.key == Key.F -> {
                            shortcutState.onNavigateToSearch?.invoke()
                            true
                        }
                        isAlt && event.key == Key.DirectionRight -> {
                            shortcutState.onSeekDeltaMs?.invoke(10_000L)
                            true
                        }
                        event.isCtrlPressed && event.isShiftPressed && !event.isAltPressed && !event.isMetaPressed &&
                            event.key == Key.U -> {
                            ThemeState.toggleUiTheme()
                            android.widget.Toast.makeText(
                                null,
                                "Switched to ${ThemeState.uiTheme.displayName}",
                                android.widget.Toast.LENGTH_SHORT
                            ).show()
                            true
                        }
                        isAlt && event.key == Key.DirectionLeft -> {
                            shortcutState.onSeekDeltaMs?.invoke(-10_000L)
                            true
                        }
                        else -> false
                    }
                }
            },
            onKeyEvent = { event ->
                if (event.type != KeyEventType.KeyDown) {
                    false
                } else {
                    val textFocused = shortcutState.isTextFieldFocused
                    val hasWindowModal = (showWhatsNewState == true) ||
                        availableUpdateState != null ||
                        MyPlayerRemoteNotificationManager.activeRemotePopup != null
                    val modalActive = hasWindowModal || shortcutState.hasActiveModal
                    if (!event.isCtrlPressed && !event.isAltPressed && !event.isMetaPressed && !event.isShiftPressed &&
                        event.key == Key.Spacebar && shortcutState.isOnNowPlaying && !modalActive && !textFocused
                    ) {
                        shortcutState.onPlayPause?.invoke()
                        true
                    } else {
                        false
                    }
                }
            }
        ) {
            DisposableEffect(window) {
                mainAwtWindow = window
                val stateListener = WindowStateListener { e ->
                    val minimized = (e.newState and Frame.ICONIFIED) != 0
                    isMainWindowMinimized = minimized
                    if (minimized) {
                        popupDismissedForMinimize = false
                    }
                }
                val windowAdapter = object : WindowAdapter() {
                    override fun windowIconified(e: WindowEvent?) {
                        isMainWindowMinimized = true
                        popupDismissedForMinimize = false
                    }
                    override fun windowDeiconified(e: WindowEvent?) {
                        isMainWindowMinimized = false
                    }
                }
                window.addWindowStateListener(stateListener)
                window.addWindowListener(windowAdapter)
                onDispose {
                    window.removeWindowStateListener(stateListener)
                    window.removeWindowListener(windowAdapter)
                    if (mainAwtWindow === window) mainAwtWindow = null
                }
            }

            // Ensure fast non-blocking DI graph is ready before first composition frame
            remember {
                runCatching { bootstrapThread.join(1500L) }
                AppContainer.initialize()
                // Wire clean-exit hook into InAppUpdateManager for FilmCraft-style silent auto-relaunch
                AppContainer.get(InAppUpdateManager::class.java)?.onRequestAppExit = performCleanExit
                true
            }

            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(
                    density = density.density * 1.25f,
                    fontScale = density.fontScale
                ),
                LocalDesktopShortcutState provides shortcutState
            ) {
                MyPlayerTheme(darkTheme = com.example.myplayer.ui.theme.ThemeState.effectiveDarkMode, uiTheme = com.example.myplayer.ui.theme.ThemeState.uiTheme) {
                    var showStartupSplash by remember { mutableStateOf(true) }
                    var postUpdateBanner by remember { mutableStateOf<PostUpdateResult?>(null) }

                    // FilmCraft-style startup status check: show confirmation if MyPlayer just auto-updated
                    LaunchedEffect(Unit) {
                        val lastResult = WindowsInstallHelper.consumeLastUpdateResult()
                        if (lastResult != null) {
                            postUpdateBanner = lastResult
                            delay(7_000L)
                            postUpdateBanner = null
                        }
                    }

                    Box(modifier = Modifier.fillMaxSize()) {
                        if (ThemeState.isLiquidGlassTheme) {
                            LiquidGlassBackdropLayer(
                                backdrop = ThemeState.liquidGlassBackdrop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        MainScreen(shortcutState = shortcutState)

                        val context = LocalContext.current

                        // Remote Push Notifications Background Poller (delayed slightly so UI renders first):
                        LaunchedEffect(Unit) {
                            delay(1_500L)
                            MyPlayerRemoteNotificationManager.startAutoPolling(context)
                        }

                        var showWhatsNew by remember { mutableStateOf(WhatsNewRepository.shouldShow(context)) }
                        var availableUpdate by remember { mutableStateOf<UpdateInfo?>(null) }

                        LaunchedEffect(showWhatsNew, availableUpdate) {
                            showWhatsNewState = showWhatsNew
                            availableUpdateState = availableUpdate
                            markWhatsNewSeen = {
                                showWhatsNew = false
                                WhatsNewRepository.markSeen(context)
                            }
                            dismissUpdateDialog = {
                                availableUpdate?.let { AppContainer.get(UpdateChecker::class.java)?.markNotified(it) }
                                availableUpdate = null
                            }
                        }

                        if (showWhatsNew) {
                            WhatsNewDialog(
                                onDismiss = {
                                    showWhatsNew = false
                                    WhatsNewRepository.markSeen(context)
                                }
                            )
                        }

                        val remotePopup = MyPlayerRemoteNotificationManager.activeRemotePopup
                        if (!showWhatsNew && remotePopup != null) {
                            MyPlayerRemoteNotificationPopupDialog(
                                notification = remotePopup,
                                onDismiss = { MyPlayerRemoteNotificationManager.dismissActivePopup(context) },
                                onNavigateToSettings = {
                                    MyPlayerRemoteNotificationManager.dismissActivePopup(context)
                                    MyPlayerRemoteNotificationManager.pendingNavigateToSettings = true
                                }
                            )
                        }

                        // FilmCraft-style Automatic Background Update Checker + Auto-Download/Auto-Install:
                        LaunchedEffect(Unit) {
                            delay(4_000L)
                            while (isActive) {
                                try {
                                    val updateChecker = AppContainer.get(UpdateChecker::class.java)
                                    val inAppUpdater = AppContainer.get(InAppUpdateManager::class.java)
                                    val update = updateChecker?.checkForUpdate()
                                    if (update != null && updateChecker.shouldNotifyFor(update)) {
                                        availableUpdate = update
                                        // Automatically download -> silently install -> reopen when auto-update is enabled
                                        if (inAppUpdater != null && inAppUpdater.autoUpdateEnabled) {
                                            inAppUpdater.startDownloadAndInstall(
                                                update = update,
                                                autoInstallOnFinish = inAppUpdater.autoInstallOnDownload
                                            )
                                        }
                                    }
                                } catch (_: Throwable) {}
                                delay(6 * 3600 * 1000L)
                            }
                        }

                        if (!showWhatsNew && remotePopup == null && availableUpdate != null) {
                            val update = availableUpdate!!
                            val inAppUpdater = AppContainer.get(InAppUpdateManager::class.java)
                            if (inAppUpdater != null) {
                                com.example.myplayer.ui.components.MyPlayerInAppUpdateDialog(
                                    updateInfo = update,
                                    inAppUpdateManager = inAppUpdater,
                                    onDismiss = {
                                        AppContainer.get(UpdateChecker::class.java)?.markNotified(update)
                                        availableUpdate = null
                                    },
                                    onSnooze24h = {
                                        AppContainer.get(UpdateChecker::class.java)?.snoozeUpdateFor24Hours(update.updateKey)
                                        availableUpdate = null
                                    }
                                )
                            }
                        }

                        // Post-Update Status Toast Banner (shown once right after automatic reopen)
                        postUpdateBanner?.let { result ->
                            Surface(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(18.dp)
                                    .widthIn(max = 380.dp),
                                shape = themeShape(14.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(
                                    1.dp,
                                    if (result.succeeded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                                ),
                                shadowElevation = 14.dp
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = if (result.succeeded) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline,
                                        contentDescription = null,
                                        tint = if (result.succeeded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (result.succeeded) "Updated to ${result.versionName}" else "Update Notice",
                                            color = MaterialTheme.colorScheme.onSurface,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp
                                        )
                                        Text(
                                            text = result.message,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontSize = 11.5.sp
                                        )
                                    }
                                    IconButton(
                                        onClick = { postUpdateBanner = null },
                                        modifier = Modifier.size(26.dp)
                                    ) {
                                        Icon(
                                            Icons.Filled.Close,
                                            contentDescription = "Dismiss",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }

                        // In-app Toast pill overlay
                        android.widget.Toast.activeToast?.let { toast ->
                            LaunchedEffect(toast.first) {
                                delay(2600L)
                                android.widget.Toast.dismiss()
                            }
                            Surface(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(bottom = 28.dp, start = 24.dp, end = 24.dp)
                                    .widthIn(max = 520.dp)
                                    .pointerHoverIcon(PointerIcon.Hand)
                                    .clickable { android.widget.Toast.dismiss() },
                                shape = themeShape(999.dp),
                                color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.96f),
                                border = BorderStroke(
                                    if (ThemeState.isCrimsonTheme) 2.dp else 1.dp,
                                    if (ThemeState.isCrimsonTheme) com.example.myplayer.ui.theme.CrimsonDayInk
                                    else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                                ),
                                shadowElevation = 10.dp
                            ) {
                                Text(
                                    text = toast.second,
                                    color = MaterialTheme.colorScheme.inverseOnSurface,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                                )
                            }
                        }

                        if (showStartupSplash) {
                            MyPlayerStartupSplash(
                                onFinished = { showStartupSplash = false }
                            )
                        }
                    }
                }
            }
        }

        val showFloatingWidget = widgetPinned || ((isMainWindowMinimized || isHiddenToTray) && !popupDismissedForMinimize)
        if (showFloatingWidget) {
            FloatingMiniPlayerWindow(
                onRestoreMainWindow = restoreMainWindowAction,
                onDismissPopup = {
                    if (widgetPinned) {
                        appScope.launch { settingsDataStore?.setFloatingWidgetPinned(false) }
                    }
                    popupDismissedForMinimize = true
                },
                isPinned = widgetPinned,
                onTogglePin = {
                    appScope.launch { settingsDataStore?.setFloatingWidgetPinned(!widgetPinned) }
                },
                widgetStyleKey = widgetStyleKey,
                onCycleWidgetStyle = {
                    val styles = DesktopFloatingWidgetStyle.entries
                    val cur = DesktopFloatingWidgetStyle.fromKey(widgetStyleKey)
                    val next = styles[(styles.indexOf(cur) + 1) % styles.size]
                    appScope.launch { settingsDataStore?.setFloatingWidgetStyle(next.key) }
                }
            )
        }
    }
}

@Composable
private fun MyPlayerStartupSplash(onFinished: () -> Unit) {
    val badgeScale = remember { Animatable(0.72f) }
    val badgeAlpha = remember { Animatable(0f) }
    val ringScale = remember { Animatable(1f) }
    val ringAlpha = remember { Animatable(0f) }
    val overlayAlpha = remember { Animatable(1f) }

    LaunchedEffect(Unit) {
        launch {
            badgeAlpha.animateTo(1f, tween(durationMillis = 260, easing = FastOutSlowInEasing))
        }
        badgeScale.animateTo(1f, tween(durationMillis = 360, easing = FastOutSlowInEasing))

        delay(40L)
        launch {
            ringAlpha.snapTo(0.55f)
            ringAlpha.animateTo(0f, tween(durationMillis = 620, easing = FastOutSlowInEasing))
        }
        ringScale.animateTo(2.15f, tween(durationMillis = 620, easing = FastOutSlowInEasing))

        delay(140L)
        overlayAlpha.animateTo(0f, tween(durationMillis = 260, easing = FastOutSlowInEasing))
        onFinished()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .alpha(overlayAlpha.value)
            .background(Color.Black),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(88.dp)
                .scale(ringScale.value)
                .alpha(ringAlpha.value)
                .border(width = 1.5.dp, color = Color.White, shape = CircleShape)
        )
        Box(
            modifier = Modifier
                .size(88.dp)
                .scale(badgeScale.value)
                .alpha(badgeAlpha.value)
                .clip(CircleShape)
                .background(Color.White),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(R.drawable.inside_logo),
                contentDescription = "MyPlayer",
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(54.dp)
            )
        }
    }
}