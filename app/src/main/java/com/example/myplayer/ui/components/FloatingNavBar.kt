package com.example.myplayer.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myplayer.R
import com.example.myplayer.ui.navigation.Screen
import com.example.myplayer.ui.theme.*

data class NavItem(
    val route: String,
    val label: String,
    val activeIcon: ImageVector,
    val inactiveIcon: ImageVector
)

val bottomNavItems = listOf(
    NavItem(Screen.Home.route,      "Home",      Icons.Filled.Home,         Icons.Outlined.Home),
    NavItem(Screen.Search.route,    "Search",    Icons.Filled.Search,       Icons.Outlined.Search),
    NavItem(Screen.Library.route,   "Library",   Icons.Filled.LibraryMusic, Icons.Outlined.LibraryMusic),
    NavItem(Screen.Trending.route,  "Hotlist",   Icons.Filled.Whatshot,     Icons.Outlined.Whatshot),
    NavItem(Screen.Settings.route,  "Settings",  Icons.Filled.Settings,     Icons.Outlined.Settings)
)

@Composable
fun FloatingNavBar(
    currentRoute: String?,
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val isCrimson = ThemeState.isCrimsonTheme
    val navBg = if (isCrimson) ThemeState.crimsonPalette.navBarBg else PureWhite
    Column(
        modifier = modifier
            .width(210.dp)
            .fillMaxHeight()
            .then(
                if (isCrimson) {
                    Modifier
                        .background(navBg)
                        .drawBehind {
                            drawLine(
                                color = CrimsonDayInk,
                                start = Offset(size.width - 1.dp.toPx(), 0f),
                                end = Offset(size.width - 1.dp.toPx(), size.height),
                                strokeWidth = 2.dp.toPx()
                            )
                        }
                } else {
                    Modifier
                        .shadow(elevation = 6.dp, spotColor = CharcoalPrimary.copy(alpha = 0.08f))
                        .background(navBg)
                }
            )
            .padding(horizontal = 14.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.Top
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(start = 8.dp, bottom = 28.dp, top = 4.dp)
        ) {
            Image(
                painter = painterResource(R.drawable.app_icon_spark),
                contentDescription = "MyPlayer Logo",
                modifier = Modifier.size(34.dp)
            )
            Text(
                text = "MYPLAYER",
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
                color = CharcoalPrimary
            )
        }

        bottomNavItems.forEach { item ->
            val isSelected = currentRoute == item.route ||
                (item.route == Screen.Settings.route && currentRoute in setOf(
                    Screen.DualBud.route, Screen.SyncPlay.route, Screen.AudioPlayback.route,
                    Screen.MyPlayerAudioLab.route, Screen.MyPlayerEqualizer.route,
                    Screen.MyPlayerAppearance.route, Screen.RemoteNotifications.route
                )) ||
                (item.route == Screen.Library.route && currentRoute?.startsWith("playlist_detail") == true)
            val itemInteraction = remember { MutableInteractionSource() }
            val isHovered by itemInteraction.collectIsHoveredAsState()
            val crimsonActiveBg = ThemeState.crimsonPalette.navBarActive
            val navInk = if (isCrimson) contrastInkFor(navBg) else CharcoalPrimary
            val tint by animateColorAsState(
                targetValue = when {
                    isCrimson && isSelected -> contrastInkFor(crimsonActiveBg)
                    isCrimson -> navInk.copy(alpha = if (isHovered) 1f else 0.78f)
                    isSelected || isHovered -> CharcoalPrimary
                    else -> SilverMuted
                },
                animationSpec = tween(180),
                label = "navTint_${item.route}"
            )
            val bg by animateColorAsState(
                targetValue = when {
                    isCrimson && isSelected -> crimsonActiveBg
                    isCrimson && isHovered -> navInk.copy(alpha = 0.08f)
                    isCrimson -> Color.Transparent
                    isSelected -> CloudBlueBackground
                    isHovered -> CloudBlueBackground.copy(alpha = 0.55f)
                    else -> Color.Transparent
                },
                animationSpec = tween(140),
                label = "navBg_${item.route}"
            )
            val itemShape = if (isCrimson) RectangleShape else themeShape(12.dp)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = if (isCrimson) 4.dp else 3.dp)
                    .then(
                        if (isCrimson && isSelected) Modifier.brutalistShadow(offsetX = 3.dp, offsetY = 3.dp)
                        else Modifier
                    )
                    .clip(itemShape)
                    .background(bg)
                    .then(
                        if (isCrimson && isSelected) Modifier.border(2.dp, CrimsonDayInk, itemShape)
                        else Modifier
                    )
                    .pointerHoverIcon(PointerIcon.Hand)
                    .clickable(
                        interactionSource = itemInteraction,
                        indication = null,
                        onClick = { onNavigate(item.route) }
                    )
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = if (isSelected) item.activeIcon else item.inactiveIcon,
                    contentDescription = item.label,
                    tint = tint,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = item.label,
                    fontSize = 14.sp,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    color = tint
                )
            }
        }

        Spacer(Modifier.weight(1f))

        val uiSwitchInteraction = remember { MutableInteractionSource() }
        val isUiSwitchHovered by uiSwitchInteraction.collectIsHoveredAsState()
        val isUiSwitchFocused by uiSwitchInteraction.collectIsFocusedAsState()
        val uiSwitchBg = when {
            isCrimson -> ThemeState.crimsonPalette.band4
            ThemeState.effectiveDarkMode -> Color(0xFF1F2532)
            else -> SoftGraySurface
        }
        val uiSwitchInk = when {
            isCrimson -> contrastInkFor(uiSwitchBg)
            ThemeState.effectiveDarkMode -> Color(0xFFF5F5F7)
            else -> CharcoalPrimary
        }

        val themeInteraction = remember { MutableInteractionSource() }
        val isThemeHovered by themeInteraction.collectIsHoveredAsState()
        val isThemeFocused by themeInteraction.collectIsFocusedAsState()
        val focusBorderColor = if (isCrimson) CrimsonRoyalBlue else MaterialTheme.colorScheme.primary
        val toggleDayNightAction: () -> Unit = {
            if (isCrimson) {
                android.widget.Toast.makeText(
                    android.content.Context.DEFAULT,
                    "Crimson UI is Light Mode only — switch to Original UI above for Night Mode",
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            } else {
                ThemeState.toggle()
            }
        }
        val themeBaseBg = when {
            isCrimson -> ThemeState.crimsonPalette.cardSurface
            ThemeState.effectiveDarkMode -> Color(0xFF1F2532)
            else -> SoftGraySurface
        }
        val themeBtnShape = if (isCrimson) RectangleShape else themeShape(12.dp)
        val themeBtnInk = when {
            isCrimson -> contrastInkFor(themeBaseBg)
            ThemeState.effectiveDarkMode -> Color(0xFFF5F5F7)
            else -> CharcoalPrimary
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 1. Always-visible bidirectional UI Style Switcher (Original UI <-> Crimson UI)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (isCrimson) Modifier.brutalistShadow(offsetX = 3.dp, offsetY = 3.dp) else Modifier)
                    .clip(themeBtnShape)
                    .background(if (isUiSwitchHovered) uiSwitchBg.copy(alpha = 0.85f) else uiSwitchBg)
                    .then(
                        when {
                            isUiSwitchFocused -> Modifier.border(2.dp, focusBorderColor, themeBtnShape)
                            isCrimson -> Modifier.border(2.dp, CrimsonDayInk, themeBtnShape)
                            else -> Modifier
                        }
                    )
                    .pointerHoverIcon(PointerIcon.Hand)
                    .onKeyEvent {
                        if (it.type == KeyEventType.KeyDown &&
                            (it.key == Key.Enter || it.key == Key.NumPadEnter || it.key == Key.Spacebar)
                        ) {
                            ThemeState.toggleUiTheme()
                            true
                        } else {
                            false
                        }
                    }
                    .clickable(
                        interactionSource = uiSwitchInteraction,
                        indication = null,
                        role = Role.Button,
                        onClick = { ThemeState.toggleUiTheme() }
                    )
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Palette,
                    contentDescription = "Switch UI Style",
                    tint = uiSwitchInk,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = if (isCrimson) "UI: Crimson  ⇄" else "UI: Original  ⇄",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = uiSwitchInk
                )
            }

            // 2. Day / Night Mode Button (explains Light-only lock in Crimson UI)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (isCrimson) Modifier.brutalistShadow(offsetX = 3.dp, offsetY = 3.dp) else Modifier)
                    .clip(themeBtnShape)
                    .background(if (isThemeHovered) themeBaseBg.copy(alpha = 0.85f) else themeBaseBg)
                    .then(
                        when {
                            isThemeFocused -> Modifier.border(2.dp, focusBorderColor, themeBtnShape)
                            isCrimson -> Modifier.border(2.dp, CrimsonDayInk, themeBtnShape)
                            else -> Modifier
                        }
                    )
                    .pointerHoverIcon(PointerIcon.Hand)
                    .onKeyEvent {
                        if (it.type == KeyEventType.KeyDown &&
                            (it.key == Key.Enter || it.key == Key.NumPadEnter || it.key == Key.Spacebar)
                        ) {
                            toggleDayNightAction()
                            true
                        } else {
                            false
                        }
                    }
                    .clickable(
                        interactionSource = themeInteraction,
                        indication = null,
                        role = Role.Button,
                        onClick = toggleDayNightAction
                    )
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = when {
                        isCrimson -> Icons.Filled.LightMode
                        ThemeState.effectiveDarkMode -> Icons.Filled.DarkMode
                        else -> Icons.Filled.LightMode
                    },
                    contentDescription = if (isCrimson) "Light Mode Locked" else "Toggle Day/Night Mode",
                    tint = themeBtnInk,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = when {
                        isCrimson -> "Light Mode (Locked)"
                        ThemeState.effectiveDarkMode -> "Night Mode"
                        else -> "Day Mode"
                    },
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = themeBtnInk
                )
            }
        }
    }
}