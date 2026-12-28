package com.example.myplayer.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myplayer.R
import com.example.myplayer.data.local.entity.PlaylistEntity
import com.example.myplayer.ui.navigation.Screen
import com.example.myplayer.ui.theme.*
import kotlin.math.abs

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

private val primarySidebarItems = listOf(
    NavItem(Screen.Search.route,    "Search",    Icons.Filled.Search,       Icons.Outlined.Search),
    NavItem(Screen.Home.route,      "Home",      Icons.Filled.Home,         Icons.Outlined.Home),
    NavItem(Screen.Trending.route,  "New",       Icons.Filled.GridView,     Icons.Outlined.GridView)
)

private val librarySidebarItems = listOf(
    NavItem(Screen.Downloads.route,        "Downloads",   Icons.Filled.Download,      Icons.Outlined.Download),
    NavItem(Screen.Library.route,          "Library",     Icons.Filled.LibraryMusic,  Icons.Outlined.LibraryMusic),
    NavItem(Screen.MyPlayerAudioLab.route, "Audio Lab",   Icons.Filled.Equalizer,     Icons.Outlined.Equalizer),
    NavItem(Screen.StemStudio.route,       "Stem Studio", Icons.Filled.GraphicEq,     Icons.Outlined.GraphicEq),
    NavItem(Screen.DualBud.route,          "DualBud",     Icons.Filled.Headphones,    Icons.Outlined.Headphones),
    NavItem(Screen.SyncPlay.route,         "SyncPlay",    Icons.Filled.Groups,        Icons.Outlined.Groups)
)

private val playlistBadgeColors = listOf(
    Color(0xFFFA586A),
    Color(0xFF0A84FF),
    Color(0xFF32D74B),
    Color(0xFFFF9F0A),
    Color(0xFFBF5AF2),
    Color(0xFF64D2FF),
    Color(0xFFFF375F),
    Color(0xFF30D158)
)

@Composable
fun FloatingNavBar(
    currentRoute: String?,
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier,
    playlists: List<PlaylistEntity> = emptyList(),
    onPlaylistClick: ((Long) -> Unit)? = null,
    userName: String? = null,
    isPlaying: Boolean = false
) {
    val isCrimson = ThemeState.isCrimsonTheme
    if (isCrimson) {
        CrimsonFloatingNavBar(
            currentRoute = currentRoute,
            onNavigate = onNavigate,
            modifier = modifier
        )
    } else {
        BitChordFloatingSidebar(
            currentRoute = currentRoute,
            onNavigate = onNavigate,
            playlists = playlists,
            onPlaylistClick = onPlaylistClick,
            userName = userName,
            isPlaying = isPlaying,
            modifier = modifier
        )
    }
}

private fun isNavItemSelected(currentRoute: String?, itemRoute: String): Boolean =
    currentRoute == itemRoute ||
        (itemRoute == Screen.Settings.route && currentRoute in setOf(
            Screen.AudioPlayback.route,
            Screen.MyPlayerAppearance.route,
            Screen.RemoteNotifications.route
        )) ||
        (itemRoute == Screen.MyPlayerAudioLab.route && currentRoute == Screen.MyPlayerEqualizer.route) ||
        (itemRoute == Screen.Library.route && currentRoute?.startsWith("playlist_detail") == true)

private fun isCrimsonNavItemSelected(currentRoute: String?, itemRoute: String): Boolean =
    currentRoute == itemRoute ||
        (itemRoute == Screen.Settings.route && currentRoute in setOf(
            Screen.DualBud.route, Screen.SyncPlay.route, Screen.AudioPlayback.route,
            Screen.MyPlayerAudioLab.route, Screen.MyPlayerEqualizer.route,
            Screen.MyPlayerAppearance.route, Screen.RemoteNotifications.route
        )) ||
        (itemRoute == Screen.Library.route && currentRoute?.startsWith("playlist_detail") == true)

@Composable
private fun BitChordFloatingSidebar(
    currentRoute: String?,
    onNavigate: (String) -> Unit,
    playlists: List<PlaylistEntity>,
    onPlaylistClick: ((Long) -> Unit)?,
    userName: String?,
    @Suppress("UNUSED_PARAMETER") isPlaying: Boolean,
    modifier: Modifier = Modifier
) {
    val isDark = ThemeState.isDarkMode
    val sidebarBg = if (isDark) BitChordGlassDark else BitChordGlassLight
    val dividerColor = if (isDark) BitChordDividerDark else BitChordDividerLight
    val keyColor = if (isDark) BitChordKeyColorDark else BitChordKeyColorLight
    val textPrimary = if (isDark) Color.White.copy(alpha = 0.92f) else Color.Black.copy(alpha = 0.88f)
    val textSecondary = if (isDark) Color.White.copy(alpha = 0.64f) else Color.Black.copy(alpha = 0.56f)
    val activeFill = textPrimary.copy(alpha = 0.10f)
    val hoverFill = textPrimary.copy(alpha = 0.05f)
    val itemShape = RoundedCornerShape(11.dp)
    val inSettings = isNavItemSelected(currentRoute, Screen.Settings.route)
    val displayName = userName?.trim()?.takeIf { it.isNotEmpty() } ?: "Account"

    Column(
        modifier = modifier
            .width(260.dp)
            .fillMaxHeight()
            .background(sidebarBg)
            .drawBehind {
                val strokePx = 0.5.dp.toPx()
                drawLine(
                    color = dividerColor,
                    start = Offset(size.width - strokePx / 2f, 0f),
                    end = Offset(size.width - strokePx / 2f, size.height),
                    strokeWidth = strokePx
                )
            },
        verticalArrangement = Arrangement.Top
    ) {
        // Top strip clearance for frameless WindowDraggableArea
        Spacer(Modifier.height(32.dp))

        // Header: BitChordLogoMark + "MyPlayer"
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp),
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .clip(RoundedCornerShape(8.dp))
                .pointerHoverIcon(PointerIcon.Hand)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { onNavigate(Screen.Home.route) }
                )
                .padding(horizontal = 4.dp, vertical = 4.dp)
        ) {
            BitChordLogoMark(
                width = 22.dp,
                color = keyColor
            )
            Text(
                text = "MyPlayer",
                fontSize = 19.sp,
                lineHeight = 24.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.3).sp,
                color = textPrimary
            )
        }

        // Scrollable navigation body
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 4.dp)
        ) {
            primarySidebarItems.forEach { item ->
                BitChordSidebarRow(
                    item = item,
                    isSelected = isNavItemSelected(currentRoute, item.route),
                    keyColor = keyColor,
                    textPrimary = textPrimary,
                    textSecondary = textSecondary,
                    activeFill = activeFill,
                    hoverFill = hoverFill,
                    shape = itemShape,
                    onClick = { onNavigate(item.route) }
                )
            }

            Spacer(Modifier.height(14.dp))

            SidebarSectionHeader(text = "Library", color = textSecondary)
            librarySidebarItems.forEach { item ->
                BitChordSidebarRow(
                    item = item,
                    isSelected = isNavItemSelected(currentRoute, item.route),
                    keyColor = keyColor,
                    textPrimary = textPrimary,
                    textSecondary = textSecondary,
                    activeFill = activeFill,
                    hoverFill = hoverFill,
                    shape = itemShape,
                    onClick = { onNavigate(item.route) }
                )
            }

            if (playlists.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                SidebarSectionHeader(text = "Playlists", color = textSecondary)
                playlists.forEach { pl ->
                    BitChordSidebarPlaylistRow(
                        playlist = pl,
                        isSelected = currentRoute == "playlist_detail/${pl.id}",
                        textPrimary = textPrimary,
                        textSecondary = textSecondary,
                        activeFill = activeFill,
                        hoverFill = hoverFill,
                        shape = itemShape,
                        onClick = {
                            if (onPlaylistClick != null) {
                                onPlaylistClick(pl.id)
                            } else {
                                onNavigate("playlist_detail/${pl.id}")
                            }
                        }
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
        }

        // Footer divider
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.5.dp)
                .background(dividerColor)
        )

        val btnBg = if (isDark) BitChordShelfDark else BitChordShelfLight
        val btnHoverBg = textPrimary.copy(alpha = 0.09f)

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Compact Account pill (clicks to Settings)
            val accountInteraction = remember { MutableInteractionSource() }
            val isAccountHovered by accountInteraction.collectIsHoveredAsState()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (isAccountHovered) hoverFill else Color.Transparent)
                    .pointerHoverIcon(PointerIcon.Hand)
                    .clickable(
                        interactionSource = accountInteraction,
                        indication = null,
                        role = Role.Button,
                        onClick = { onNavigate(Screen.Settings.route) }
                    )
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(keyColor.copy(alpha = 0.20f)),
                    contentAlignment = Alignment.Center
                ) {
                    val initial = userName?.trim()?.firstOrNull()?.uppercase()
                    if (initial != null) {
                        Text(
                            text = initial,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = keyColor
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.Person,
                            contentDescription = null,
                            tint = keyColor,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
                Text(
                    text = displayName,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }

            // Compact icon buttons row: UI Switcher + Dark/Light toggle + Settings gear
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BitChordSidebarCompactIconButton(
                    icon = Icons.Filled.Settings,
                    contentDescription = "Settings",
                    tint = if (inSettings) keyColor else textSecondary,
                    bg = if (inSettings) activeFill else btnBg,
                    hoverBg = btnHoverBg,
                    onClick = { onNavigate(Screen.Settings.route) }
                )
                BitChordSidebarUiSwitchChip(
                    label = "Original  ⇄",
                    baseBg = btnBg,
                    hoverBg = btnHoverBg,
                    textColor = textPrimary,
                    focusBorderColor = keyColor,
                    onClick = { ThemeState.toggleUiTheme() },
                    modifier = Modifier.weight(1f)
                )
                BitChordSidebarCompactIconButton(
                    icon = if (isDark) Icons.Filled.DarkMode else Icons.Filled.LightMode,
                    contentDescription = if (isDark) "Switch to Light Mode" else "Switch to Dark Mode",
                    tint = textPrimary,
                    bg = btnBg,
                    hoverBg = btnHoverBg,
                    onClick = { ThemeState.toggle() }
                )
            }
        }
    }
}

@Composable
private fun SidebarSectionHeader(
    text: String,
    color: Color
) {
    Text(
        text = text,
        fontSize = 12.sp,
        lineHeight = 15.sp,
        fontWeight = FontWeight.SemiBold,
        color = color,
        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
    )
}

@Composable
private fun BitChordSidebarRow(
    item: NavItem,
    isSelected: Boolean,
    keyColor: Color,
    textPrimary: Color,
    textSecondary: Color,
    activeFill: Color,
    hoverFill: Color,
    shape: RoundedCornerShape,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val isHovered by interaction.collectIsHoveredAsState()

    val bg by animateColorAsState(
        targetValue = when {
            isSelected -> activeFill
            isHovered -> hoverFill
            else -> Color.Transparent
        },
        animationSpec = tween(140),
        label = "bitchordNavBg_${item.route}"
    )
    val iconTint by animateColorAsState(
        targetValue = when {
            isSelected -> keyColor
            isHovered -> textPrimary
            else -> textSecondary
        },
        animationSpec = tween(160),
        label = "bitchordNavIcon_${item.route}"
    )
    val labelTint by animateColorAsState(
        targetValue = when {
            isSelected || isHovered -> textPrimary
            else -> textSecondary
        },
        animationSpec = tween(160),
        label = "bitchordNavLabel_${item.route}"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 1.dp)
            .height(36.dp)
            .clip(shape)
            .background(bg)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = if (isSelected) item.activeIcon else item.inactiveIcon,
            contentDescription = item.label,
            tint = iconTint,
            modifier = Modifier.size(20.dp)
        )
        Text(
            text = item.label,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
            color = labelTint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun BitChordSidebarPlaylistRow(
    playlist: PlaylistEntity,
    isSelected: Boolean,
    textPrimary: Color,
    textSecondary: Color,
    activeFill: Color,
    hoverFill: Color,
    shape: RoundedCornerShape,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val isHovered by interaction.collectIsHoveredAsState()
    val badgeColor = remember(playlist.id) {
        playlistBadgeColors[abs(playlist.id.hashCode()) % playlistBadgeColors.size]
    }
    val initial = remember(playlist.name) {
        playlist.name.trim().firstOrNull()?.uppercase() ?: "♪"
    }

    val bg by animateColorAsState(
        targetValue = when {
            isSelected -> activeFill
            isHovered -> hoverFill
            else -> Color.Transparent
        },
        animationSpec = tween(140),
        label = "bitchordPlBg_${playlist.id}"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 1.dp)
            .height(36.dp)
            .clip(shape)
            .background(bg)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(badgeColor.copy(alpha = 0.24f)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = initial,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = badgeColor
            )
        }
        Text(
            text = playlist.name.ifBlank { "Untitled Playlist" },
            fontSize = 14.sp,
            lineHeight = 20.sp,
            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (isSelected || isHovered) textPrimary else textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun BitChordSidebarCompactIconButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    bg: Color,
    hoverBg: Color,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val isHovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(9.dp)
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(shape)
            .background(if (isHovered) hoverBg else bg)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(16.dp)
        )
    }
}

@Composable
private fun BitChordSidebarUiSwitchChip(
    label: String,
    baseBg: Color,
    hoverBg: Color,
    textColor: Color,
    focusBorderColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    val isHovered by interaction.collectIsHoveredAsState()
    val isFocused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(9.dp)

    Row(
        modifier = modifier
            .height(32.dp)
            .clip(shape)
            .background(if (isHovered) hoverBg else baseBg)
            .then(
                if (isFocused) Modifier.border(1.5.dp, focusBorderColor, shape)
                else Modifier
            )
            .pointerHoverIcon(PointerIcon.Hand)
            .onKeyEvent {
                if (it.type == KeyEventType.KeyDown &&
                    (it.key == Key.Enter || it.key == Key.NumPadEnter || it.key == Key.Spacebar)
                ) {
                    onClick()
                    true
                } else {
                    false
                }
            }
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            imageVector = Icons.Filled.Palette,
            contentDescription = "Switch UI Style",
            tint = textColor,
            modifier = Modifier.size(15.dp)
        )
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun CrimsonFloatingNavBar(
    currentRoute: String?,
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val navBg = ThemeState.crimsonPalette.navBarBg
    Column(
        modifier = modifier
            .width(210.dp)
            .fillMaxHeight()
            .background(navBg)
            .drawBehind {
                drawLine(
                    color = CrimsonDayInk,
                    start = Offset(size.width - 1.dp.toPx(), 0f),
                    end = Offset(size.width - 1.dp.toPx(), size.height),
                    strokeWidth = 2.dp.toPx()
                )
            }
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
            val isSelected = isCrimsonNavItemSelected(currentRoute, item.route)
            val itemInteraction = remember { MutableInteractionSource() }
            val isHovered by itemInteraction.collectIsHoveredAsState()
            val crimsonActiveBg = ThemeState.crimsonPalette.navBarActive
            val navInk = contrastInkFor(navBg)
            val tint by animateColorAsState(
                targetValue = when {
                    isSelected -> contrastInkFor(crimsonActiveBg)
                    else -> navInk.copy(alpha = if (isHovered) 1f else 0.78f)
                },
                animationSpec = tween(180),
                label = "navTint_${item.route}"
            )
            val bg by animateColorAsState(
                targetValue = when {
                    isSelected -> crimsonActiveBg
                    isHovered -> navInk.copy(alpha = 0.08f)
                    else -> Color.Transparent
                },
                animationSpec = tween(140),
                label = "navBg_${item.route}"
            )
            val itemShape = RectangleShape

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .then(
                        if (isSelected) Modifier.brutalistShadow(offsetX = 3.dp, offsetY = 3.dp)
                        else Modifier
                    )
                    .clip(itemShape)
                    .background(bg)
                    .then(
                        if (isSelected) Modifier.border(2.dp, CrimsonDayInk, itemShape)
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
        val uiSwitchBg = ThemeState.crimsonPalette.band4
        val uiSwitchInk = contrastInkFor(uiSwitchBg)

        val themeInteraction = remember { MutableInteractionSource() }
        val isThemeHovered by themeInteraction.collectIsHoveredAsState()
        val isThemeFocused by themeInteraction.collectIsFocusedAsState()
        val focusBorderColor = CrimsonRoyalBlue
        val toggleDayNightAction: () -> Unit = {
            android.widget.Toast.makeText(
                android.content.Context.DEFAULT,
                "Crimson UI is Light Mode only — switch to Original UI above for Night Mode",
                android.widget.Toast.LENGTH_SHORT
            ).show()
        }
        val themeBaseBg = ThemeState.crimsonPalette.cardSurface
        val themeBtnShape = RectangleShape
        val themeBtnInk = contrastInkFor(themeBaseBg)

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 1. Always-visible bidirectional UI Style Switcher (Original UI <-> Crimson UI)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .brutalistShadow(offsetX = 3.dp, offsetY = 3.dp)
                    .clip(themeBtnShape)
                    .background(if (isUiSwitchHovered) uiSwitchBg.copy(alpha = 0.85f) else uiSwitchBg)
                    .border(2.dp, if (isUiSwitchFocused) focusBorderColor else CrimsonDayInk, themeBtnShape)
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
                    text = "UI: Crimson  ⇄",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = uiSwitchInk
                )
            }

            // 2. Day / Night Mode Button (explains Light-only lock in Crimson UI)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .brutalistShadow(offsetX = 3.dp, offsetY = 3.dp)
                    .clip(themeBtnShape)
                    .background(if (isThemeHovered) themeBaseBg.copy(alpha = 0.85f) else themeBaseBg)
                    .border(2.dp, if (isThemeFocused) focusBorderColor else CrimsonDayInk, themeBtnShape)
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
                    imageVector = Icons.Filled.LightMode,
                    contentDescription = "Light Mode Locked",
                    tint = themeBtnInk,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = "Light Mode (Locked)",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = themeBtnInk
                )
            }
        }
    }
}
