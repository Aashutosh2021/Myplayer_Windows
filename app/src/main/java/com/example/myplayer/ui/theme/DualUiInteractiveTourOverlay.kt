package com.example.myplayer.ui.theme

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Persistence helper for the v7.2 Dual UI interactive click-gated walkthrough.
 * Runs automatically once for both fresh installs and existing users upgrading to v7.2,
 * and can be replayed anytime from Settings -> Help, Tour & Support.
 */
object DualUiTourPrefs {
    private const val PREFS_NAME = "myplayer_ui_prefs"
    private const val KEY_V72_DUAL_UI_TOUR_DONE = "dual_ui_tour_v72_done"

    fun shouldShow(context: Context): Boolean {
        return !context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_V72_DUAL_UI_TOUR_DONE, false)
    }

    fun markCompleted(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_V72_DUAL_UI_TOUR_DONE, true)
            .apply()
    }

    fun reset(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_V72_DUAL_UI_TOUR_DONE, false)
            .apply()
    }
}

/**
 * Strictly click-gated 5-step interactive Spotlight Tour for MyPlayer v7.2 Dual UI.
 * The user MUST tap each pulsing highlighted element to advance to the next step;
 * only after completing all steps does the "Start Using MyPlayer" button unlock the app.
 */
@Composable
fun DualUiInteractiveTourOverlay(
    onComplete: () -> Unit
) {
    // Prevent hardware back from bypassing the guided walkthrough before completion
    BackHandler(enabled = true) { /* Locked until walkthrough completes */ }

    var step by remember { mutableIntStateOf(0) }
    val totalSteps = 5
    val initialUiTheme = remember { ThemeState.uiTheme }
    val initialCrimsonPalette = remember { ThemeState.crimsonPalette }
    val isCrimson = ThemeState.isCrimsonTheme

    val infinite = rememberInfiniteTransition(label = "dualUiTourPulse")
    val pulseAlpha by infinite.animateFloat(
        initialValue = 0.55f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 750, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseAlpha"
    )
    val bounceOffsetY by infinite.animateFloat(
        initialValue = 0f,
        targetValue = -7f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 620, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "bounceY"
    )

    val stepTitles = listOf(
        "Welcome to v7.4 Dual UI!",
        "Open Appearance & UI Theme",
        "Try Crimson UI Live!",
        "Customize Colors in Real Time",
        "You're All Set!"
    )
    val stepDescriptions = listOf(
        "MyPlayer v7.4 lets you switch live between Original Smooth UI and Neo-Brutalist Crimson UI with zero restart. Tap the glowing Settings tab below to begin.",
        "Inside Settings, every visual & theme control lives under Appearance & UI Theme. Tap the highlighted row below to open it.",
        "Tap the Crimson UI card below to watch the entire app transform instantly into crisp Light-Mode Neo-Brutalist style — sharp corners, bold borders & hard shadows!",
        "Crimson UI includes Crimson Color Studio! Tap any color preset below to change the poster bands, navbar & surfaces live.",
        "Awesome! You've mastered v7.4 Dual UI. Keep Crimson UI or switch back to Original UI anytime — pick your favorite below and start enjoying your music."
    )

    val overlayBg = if (isCrimson) CrimsonDayBg.copy(alpha = 0.97f) else Color(0xF20B0C12)
    val cardBg = if (isCrimson) CrimsonDaySurface else Color(0xFF171923)
    val primaryText = if (isCrimson) CrimsonDayInk else Color.White
    val secondaryText = if (isCrimson) CrimsonDayMuted else Color(0xFFB4B9C9)
    val accentColor = if (isCrimson) CrimsonHeroRed else Color(0xFFFF3B5C)
    val spotlightColor = if (isCrimson) CrimsonGold else Color(0xFFFFD54F)

    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(overlayBg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) {
                    false
                } else {
                    when (event.key) {
                        Key.Escape -> {
                            onComplete()
                            true
                        }
                        Key.Enter, Key.NumPadEnter -> {
                            if (step < totalSteps - 1) {
                                step += 1
                            } else {
                                onComplete()
                            }
                            true
                        }
                        else -> false
                    }
                }
            }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // ── TOP STEPPER & COACHMARK HEADER ──
            Surface(
                shape = themeShape(22.dp),
                color = if (isCrimson) CrimsonHeroRed else cardBg,
                border = BorderStroke(
                    width = if (isCrimson) 2.5.dp else 1.5.dp,
                    color = if (isCrimson) CrimsonDayInk else accentColor.copy(alpha = 0.65f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .brutalistShadow(offsetX = 5.dp, offsetY = 5.dp)
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = themeCircleOrSquare(),
                            color = if (isCrimson) CrimsonGold else accentColor.copy(alpha = 0.2f),
                            border = BorderStroke(
                                width = if (isCrimson) 2.dp else 1.dp,
                                color = if (isCrimson) CrimsonDayInk else accentColor
                            )
                        ) {
                            Text(
                                text = "V7.4 GUIDED TOUR • STEP ${step + 1} / $totalSteps",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (isCrimson) CrimsonDayInk else Color.White,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                        if (step < totalSteps - 1) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.TouchApp,
                                        contentDescription = null,
                                        tint = if (isCrimson) CrimsonGold else spotlightColor,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "TAP TO ADVANCE",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = if (isCrimson) CrimsonGold else spotlightColor
                                    )
                                }
                                Surface(
                                    shape = themeCircleOrSquare(),
                                    color = if (isCrimson) CrimsonDaySurface else Color.White.copy(alpha = 0.14f),
                                    border = BorderStroke(
                                        width = if (isCrimson) 2.dp else 1.dp,
                                        color = if (isCrimson) CrimsonDayInk else Color.White.copy(alpha = 0.45f)
                                    ),
                                    modifier = Modifier.clickable {
                                        ThemeState.setCrimsonPalette(initialCrimsonPalette)
                                        ThemeState.setUiTheme(initialUiTheme)
                                        onComplete()
                                    }
                                ) {
                                    Text(
                                        text = "Skip (Keep UI)",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = if (isCrimson) CrimsonDayInk else Color.White,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Progress indicator bars
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        for (i in 0 until totalSteps) {
                            val active = i <= step
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(6.dp)
                                    .clip(themeShape(4.dp))
                                    .background(
                                        when {
                                            isCrimson && active -> CrimsonGold
                                            isCrimson -> Color.White.copy(alpha = 0.3f)
                                            active -> accentColor
                                            else -> Color.White.copy(alpha = 0.16f)
                                        }
                                    )
                                    .then(
                                        if (isCrimson) Modifier.border(1.dp, CrimsonDayInk, RectangleShape)
                                        else Modifier
                                    )
                            )
                        }
                    }

                    Text(
                        text = stepTitles[step],
                        fontSize = 22.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White
                    )
                    Text(
                        text = stepDescriptions[step],
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = Color.White.copy(alpha = 0.9f)
                    )
                }
            }

            // ── INTERACTIVE CLICK-GATED STAGE ──
            AnimatedContent(
                targetState = step,
                transitionSpec = {
                    (fadeIn(tween(240)) + slideInVertically { it / 8 })
                        .togetherWith(fadeOut(tween(180)) + slideOutVertically { -it / 10 })
                },
                label = "dualUiTourStage"
            ) { currentStep ->
                when (currentStep) {
                    // STEP 1: Tap the glowing Settings tab on the navigation bar preview
                    0 -> {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Surface(
                                shape = themeShape(22.dp),
                                color = cardBg,
                                border = BorderStroke(
                                    if (isCrimson) 2.dp else 1.dp,
                                    if (isCrimson) CrimsonDayInk else Color.White.copy(alpha = 0.14f)
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .brutalistShadow(offsetX = 4.dp, offsetY = 4.dp)
                            ) {
                                Column(
                                    modifier = Modifier.padding(18.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Text(
                                        text = "NAVIGATION BAR PREVIEW",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = secondaryText
                                    )
                                    Text(
                                        text = "Other tabs are locked during the tour. Tap the highlighted Settings icon to continue.",
                                        fontSize = 12.sp,
                                        color = secondaryText
                                    )

                                    Spacer(Modifier.height(6.dp))

                                    // Pointer badge above Settings
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End
                                    ) {
                                        TourTapPointerBadge(
                                            label = "TAP SETTINGS ↓",
                                            offsetY = bounceOffsetY,
                                            isCrimson = isCrimson
                                        )
                                    }

                                    // Simulated bottom nav bar with Settings spotlighted
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(themeShape(20.dp))
                                            .background(if (isCrimson) CrimsonDaySurfaceLow else Color(0xFF0E1017))
                                            .border(
                                                width = if (isCrimson) 2.dp else 1.dp,
                                                color = if (isCrimson) CrimsonDayInk else Color.White.copy(alpha = 0.12f),
                                                shape = themeShape(20.dp)
                                            )
                                            .padding(horizontal = 10.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        LockedNavTabMock(Icons.Filled.Home, "Home", isCrimson)
                                        LockedNavTabMock(Icons.Filled.Explore, "Explore", isCrimson)
                                        LockedNavTabMock(Icons.Filled.Search, "Search", isCrimson)
                                        LockedNavTabMock(Icons.Filled.LibraryMusic, "Library", isCrimson)

                                        // Spotlighted clickable Settings button
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            modifier = Modifier
                                                .brutalistShadow(offsetX = 3.dp, offsetY = 3.dp)
                                                .clip(themeShape(14.dp))
                                                .background(
                                                    if (isCrimson) CrimsonGold else accentColor.copy(alpha = 0.25f)
                                                )
                                                .border(
                                                    width = 2.5.dp,
                                                    color = spotlightColor.copy(alpha = pulseAlpha),
                                                    shape = themeShape(14.dp)
                                                )
                                                .clickable { step = 1 }
                                                .padding(horizontal = 12.dp, vertical = 8.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Settings,
                                                contentDescription = "Settings",
                                                tint = if (isCrimson) CrimsonDayInk else Color.White,
                                                modifier = Modifier.size(22.dp)
                                            )
                                            Spacer(Modifier.height(2.dp))
                                            Text(
                                                text = "Settings",
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = if (isCrimson) CrimsonDayInk else Color.White
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // STEP 2: Tap "Appearance & UI Theme" inside Settings preview
                    1 -> {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            LockedSettingsRowMock(
                                icon = Icons.Filled.Tune,
                                title = "Audio & Playback",
                                subtitle = "USB DAC, Crossfade, ReplayGain (locked during tour)",
                                isCrimson = isCrimson
                            )

                            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                                TourTapPointerBadge(
                                    label = "TAP HERE TO OPEN DUAL UI ↓",
                                    offsetY = bounceOffsetY,
                                    isCrimson = isCrimson
                                )
                            }

                            // Spotlighted clickable Appearance & UI Theme row
                            Surface(
                                shape = themeShape(20.dp),
                                color = if (isCrimson) CrimsonGold else cardBg,
                                border = BorderStroke(
                                    width = 3.dp,
                                    color = if (isCrimson) CrimsonDayInk else spotlightColor.copy(alpha = pulseAlpha)
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .brutalistShadow(offsetX = 5.dp, offsetY = 5.dp)
                                    .clickable { step = 2 }
                            ) {
                                Row(
                                    modifier = Modifier.padding(18.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(themeCircleOrSquare())
                                            .background(if (isCrimson) CrimsonHeroRed else accentColor)
                                            .then(
                                                if (isCrimson) Modifier.border(2.dp, CrimsonDayInk, RectangleShape)
                                                else Modifier
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Palette,
                                            contentDescription = null,
                                            tint = Color.White
                                        )
                                    }
                                    Spacer(Modifier.width(14.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Appearance & UI Theme",
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = primaryText
                                        )
                                        Text(
                                            text = "Switch between Original UI & Neo-Brutalist Crimson UI live",
                                            fontSize = 12.sp,
                                            color = if (isCrimson) CrimsonDayInk.copy(alpha = 0.85f) else secondaryText
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Filled.ChevronRight,
                                        contentDescription = null,
                                        tint = primaryText
                                    )
                                }
                            }

                            LockedSettingsRowMock(
                                icon = Icons.Filled.LibraryMusic,
                                title = "Library & Downloads",
                                subtitle = "Local folders & offline vault (locked during tour)",
                                isCrimson = isCrimson
                            )
                        }
                    }

                    // STEP 3: Choose between keeping Original UI or activating Crimson UI live
                    2 -> {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            // Original UI card (clickable so users are never forced into Crimson UI)
                            Surface(
                                shape = themeShape(18.dp),
                                color = cardBg,
                                border = BorderStroke(
                                    1.5.dp,
                                    if (isCrimson) CrimsonDayInk else Color.White.copy(alpha = 0.35f)
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        ThemeState.setUiTheme(AppUiTheme.ORIGINAL)
                                        step = 4
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(16.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFF3A3F52))
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column {
                                        Text(
                                            text = "Original UI — Tap to keep",
                                            fontWeight = FontWeight.Bold,
                                            color = primaryText
                                        )
                                        Text(
                                            text = "Smooth rounded glass surfaces • Light & Dark modes",
                                            fontSize = 12.sp,
                                            color = secondaryText
                                        )
                                    }
                                }
                            }

                            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                                TourTapPointerBadge(
                                    label = "TAP CRIMSON UI TO ACTIVATE LIVE ↓",
                                    offsetY = bounceOffsetY,
                                    isCrimson = isCrimson
                                )
                            }

                            // Spotlighted clickable Crimson UI card -> activates Crimson UI live!
                            Surface(
                                shape = RectangleShape,
                                color = CrimsonHeroRed,
                                border = BorderStroke(
                                    width = 3.dp,
                                    color = spotlightColor.copy(alpha = pulseAlpha)
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .brutalistShadow(offsetX = 5.dp, offsetY = 5.dp, enabled = true)
                                    .clickable {
                                        ThemeState.setUiTheme(AppUiTheme.CRIMSON_POSTER)
                                        step = 3
                                    }
                            ) {
                                Column(
                                    modifier = Modifier.padding(18.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Surface(
                                            shape = RectangleShape,
                                            color = CrimsonGold,
                                            border = BorderStroke(2.dp, CrimsonDayInk)
                                        ) {
                                            Text(
                                                text = "NEW IN v7.4",
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = CrimsonDayInk,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                        Text(
                                            text = "CRIMSON UI",
                                            fontSize = 18.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = Color.White
                                        )
                                    }
                                    Text(
                                        text = "Light-Mode Neo-Brutalist poster blocks, sharp 0.dp corners, bold black borders & hard shadows — instant switch with zero app restart.",
                                        fontSize = 12.sp,
                                        color = Color.White.copy(alpha = 0.92f)
                                    )
                                }
                            }
                        }
                    }

                    // STEP 4: Tap a Crimson Color Studio preset to see live color customization!
                    3 -> {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                                TourTapPointerBadge(
                                    label = "TAP ANY COLOR PRESET ↓",
                                    offsetY = bounceOffsetY,
                                    isCrimson = isCrimson
                                )
                            }

                            Surface(
                                shape = RectangleShape,
                                color = CrimsonDaySurface,
                                border = BorderStroke(2.5.dp, CrimsonDayInk),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .brutalistShadow(offsetX = 5.dp, offsetY = 5.dp, enabled = true)
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Text(
                                        text = "CRIMSON COLOR STUDIO",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = CrimsonDayInk
                                    )
                                    Text(
                                        text = "Tap any palette preset below to apply it live right now:",
                                        fontSize = 12.sp,
                                        color = CrimsonDayMuted
                                    )

                                    CrimsonPalettePresets.take(4).forEach { preset ->
                                        Surface(
                                            shape = RectangleShape,
                                            color = CrimsonDaySurfaceLow,
                                            border = BorderStroke(
                                                width = 2.dp,
                                                color = CrimsonDayInk.copy(alpha = pulseAlpha)
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .brutalistShadow(offsetX = 3.dp, offsetY = 3.dp, enabled = true)
                                                .clickable {
                                                    ThemeState.setCrimsonPalette(preset.palette)
                                                    step = 4
                                                }
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text(
                                                    text = preset.name,
                                                    fontSize = 14.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    color = CrimsonDayInk
                                                )
                                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                    listOf(
                                                        preset.palette.band1,
                                                        preset.palette.band2,
                                                        preset.palette.band3,
                                                        preset.palette.band4
                                                    ).forEach { swatch ->
                                                        Box(
                                                            modifier = Modifier
                                                                .size(20.dp)
                                                                .background(swatch, RectangleShape)
                                                                .border(1.5.dp, CrimsonDayInk, RectangleShape)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // STEP 5: Choose preferred UI & unlock the app!
                    else -> {
                        Surface(
                            shape = themeShape(22.dp),
                            color = cardBg,
                            border = BorderStroke(
                                width = if (isCrimson) 2.5.dp else 1.5.dp,
                                color = if (isCrimson) CrimsonDayInk else accentColor
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .brutalistShadow(offsetX = 5.dp, offsetY = 5.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = null,
                                    tint = if (isCrimson) CrimsonEmerald else Color(0xFF4ADE80),
                                    modifier = Modifier.size(52.dp)
                                )
                                Text(
                                    text = "Ready to Use MyPlayer v7.4!",
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = primaryText,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = "Pick which UI you want active right now (you can switch anytime in Settings → Appearance):",
                                    fontSize = 13.sp,
                                    color = secondaryText,
                                    textAlign = TextAlign.Center
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Surface(
                                        shape = themeShape(14.dp),
                                        color = if (!isCrimson) accentColor else CrimsonDaySurfaceLow,
                                        border = BorderStroke(
                                            2.dp,
                                            if (isCrimson) CrimsonDayInk else accentColor
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .brutalistShadow(offsetX = 3.dp, offsetY = 3.dp)
                                            .clickable { ThemeState.setUiTheme(AppUiTheme.ORIGINAL) }
                                    ) {
                                        Text(
                                            text = if (!isCrimson) "✓ Original UI" else "Original UI",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = if (!isCrimson) Color.White else CrimsonDayInk,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.padding(vertical = 12.dp)
                                        )
                                    }
                                    Surface(
                                        shape = themeShape(14.dp),
                                        color = if (isCrimson) CrimsonGold else Color(0xFF232634),
                                        border = BorderStroke(
                                            2.dp,
                                            if (isCrimson) CrimsonDayInk else Color.White.copy(alpha = 0.25f)
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .brutalistShadow(offsetX = 3.dp, offsetY = 3.dp)
                                            .clickable { ThemeState.setUiTheme(AppUiTheme.CRIMSON_POSTER) }
                                    ) {
                                        Text(
                                            text = if (isCrimson) "✓ Crimson UI" else "Crimson UI",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = if (isCrimson) CrimsonDayInk else Color.White,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.padding(vertical = 12.dp)
                                        )
                                    }
                                }

                                Spacer(Modifier.height(4.dp))

                                Button(
                                    onClick = onComplete,
                                    shape = themeShape(16.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (isCrimson) CrimsonHeroRed else accentColor,
                                        contentColor = Color.White
                                    ),
                                    border = if (isCrimson) BorderStroke(2.5.dp, CrimsonDayInk) else null,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(54.dp)
                                        .brutalistShadow(offsetX = 4.dp, offsetY = 4.dp)
                                ) {
                                    Text(
                                        text = "START USING MYPLAYER",
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TourTapPointerBadge(
    label: String,
    offsetY: Float,
    isCrimson: Boolean
) {
    Surface(
        shape = themeCircleOrSquare(),
        color = if (isCrimson) CrimsonGold else Color(0xFFFFD54F),
        border = BorderStroke(2.dp, CrimsonDayInk),
        modifier = Modifier
            .offset(y = offsetY.dp)
            .brutalistShadow(offsetX = 2.dp, offsetY = 2.dp, enabled = true)
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.ExtraBold,
            color = CrimsonDayInk,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun LockedNavTabMock(
    icon: ImageVector,
    label: String,
    isCrimson: Boolean
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .alpha(0.32f)
            .padding(horizontal = 6.dp, vertical = 6.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (isCrimson) CrimsonDayInk else Color.White,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            fontSize = 10.sp,
            color = if (isCrimson) CrimsonDayInk else Color.White
        )
    }
}

@Composable
private fun LockedSettingsRowMock(
    icon: ImageVector,
    title: String,
    subtitle: String,
    isCrimson: Boolean
) {
    Surface(
        shape = themeShape(18.dp),
        color = if (isCrimson) CrimsonDaySurface else Color(0xFF171923),
        border = BorderStroke(
            1.dp,
            if (isCrimson) CrimsonDayInk.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.1f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .alpha(0.38f)
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isCrimson) CrimsonDayInk else Color.White,
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.width(14.dp))
            Column {
                Text(
                    text = title,
                    fontWeight = FontWeight.Bold,
                    color = if (isCrimson) CrimsonDayInk else Color.White
                )
                Text(
                    text = subtitle,
                    fontSize = 11.sp,
                    color = if (isCrimson) CrimsonDayMuted else Color(0xFFB4B9C9)
                )
            }
        }
    }
}
