package com.example.myplayer.ui.screens.search

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import com.example.myplayer.data.online.InnertubeApi
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.myplayer.R
import com.example.myplayer.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    onNavigateToNowPlaying: () -> Unit,
    bottomPadding: Dp = 100.dp,
    onlineViewModel: OnlineSearchViewModel = hiltViewModel()
) {
    val query by onlineViewModel.query.collectAsStateWithLifecycle()
    val clipboardManager = LocalClipboardManager.current
    val focusManager = LocalFocusManager.current
    var clipboardLink by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        try {
            val clipText = clipboardManager.getText()?.text?.trim()
            if (!clipText.isNullOrBlank() && InnertubeApi.extractYouTubeVideoId(clipText) != null) {
                clipboardLink = clipText
            }
        } catch (_: Exception) {}
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(if (ThemeState.isCrimsonTheme) CrimsonDayBg else MaterialTheme.colorScheme.background)
            .statusBarsPadding()
    ) {
        // ── Header ────────────────────────────────────────────────────────────
        val isCrimsonSearch = ThemeState.isCrimsonTheme
        val isDarkSearch = ThemeState.effectiveDarkMode
        val searchGutter = if (isCrimsonSearch) 24.dp else 28.dp
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = searchGutter,
                    end = searchGutter,
                    top = if (isCrimsonSearch) 20.dp else 28.dp,
                    bottom = if (isCrimsonSearch) 20.dp else 14.dp
                )
        ) {
            if (isCrimsonSearch) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Image(
                        painter = painterResource(R.drawable.inside_logo),
                        contentDescription = null,
                        modifier = Modifier.size(38.dp)
                    )
                    Column {
                        Text(
                            text = "MYPLAYER",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp
                            ),
                            color = MaterialTheme.colorScheme.secondary,
                            fontSize = 10.sp
                        )
                        Text(
                            text = "Search",
                            style = MaterialTheme.typography.headlineSmall.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.4).sp
                            ),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            } else {
                Text(
                    text = "Search",
                    style = MaterialTheme.typography.displaySmall.copy(
                        fontSize = 34.sp,
                        lineHeight = 40.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.5).sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Spacer(Modifier.height(if (isCrimsonSearch) 16.dp else 14.dp))

            // ── Search bar (BitChord centered 492dp pill OR Neo-Brutalist Square in Crimson UI) ──
            val searchShape = themeShape(1000.dp)
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = if (isCrimsonSearch) Alignment.CenterStart else Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .then(
                            if (isCrimsonSearch) {
                                Modifier.fillMaxWidth().heightIn(min = 42.dp).brutalistShadow(offsetX = 4.dp, offsetY = 4.dp, enabled = true)
                            } else {
                                Modifier.widthIn(max = 492.dp).fillMaxWidth().height(40.dp)
                            }
                        )
                        .clip(searchShape)
                        .background(
                            when {
                                isCrimsonSearch -> Color.White
                                isDarkSearch -> Color(0xFF1F1F1F)
                                else -> Color.White
                            }
                        )
                        .border(
                            BorderStroke(
                                if (isCrimsonSearch) 2.5.dp else 0.5.dp,
                                if (isCrimsonSearch) CrimsonDayInk
                                else if (isDarkSearch) Color.White.copy(alpha = 0.15f)
                                else Color.Black.copy(alpha = 0.15f)
                            ),
                            searchShape
                        ),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (isCrimsonSearch) {
                        TextField(
                            value = query,
                            onValueChange = onlineViewModel::onQueryChange,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp),
                            placeholder = {
                                Text(
                                    "Search songs or paste YouTube link...",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            leadingIcon = { Icon(Icons.Filled.Search, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp)) },
                            trailingIcon = {
                                if (query.isNotEmpty()) {
                                    IconButton(onClick = { onlineViewModel.onQueryChange("") }) {
                                        Icon(Icons.Filled.Close, null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(20.dp))
                                    }
                                } else {
                                    IconButton(onClick = {
                                        val clipText = clipboardManager.getText()?.text?.trim()
                                        if (!clipText.isNullOrBlank()) {
                                            onlineViewModel.onQueryChange(clipText)
                                            onlineViewModel.onSearch(clipText)
                                            clipboardLink = null
                                        }
                                    }) {
                                        Icon(
                                            Icons.Filled.Link,
                                            contentDescription = "Paste YouTube link",
                                            tint = MaterialTheme.colorScheme.secondary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(
                                onSearch = {
                                    if (query.isNotBlank()) {
                                        onlineViewModel.onSearch(query)
                                    }
                                    focusManager.clearFocus()
                                }
                            ),
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                focusedTextColor = MaterialTheme.colorScheme.onSurface,
                                unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent,
                            ),
                            textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface)
                        )
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(start = 12.dp, end = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Search,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Box(
                                modifier = Modifier.weight(1f),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                if (query.isEmpty()) {
                                    Text(
                                        text = "Artists, Songs, Lyrics, or YouTube link",
                                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                                        color = if (isDarkSearch) Color.White.copy(alpha = 0.40f) else Color.Black.copy(alpha = 0.48f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                BasicTextField(
                                    value = query,
                                    onValueChange = onlineViewModel::onQueryChange,
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                                        fontSize = 13.sp,
                                        color = MaterialTheme.colorScheme.onSurface
                                    ),
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                    keyboardActions = KeyboardActions(
                                        onSearch = {
                                            if (query.isNotBlank()) {
                                                onlineViewModel.onSearch(query)
                                            }
                                            focusManager.clearFocus()
                                        }
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            if (query.isNotEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clip(RoundedCornerShape(1000.dp))
                                        .background(if (isDarkSearch) Color.White.copy(alpha = 0.35f) else Color.Black.copy(alpha = 0.32f))
                                        .clickable { onlineViewModel.onQueryChange("") },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = "Clear",
                                        tint = if (isDarkSearch) Color(0xFF1F1F1F) else Color.White,
                                        modifier = Modifier.size(11.dp)
                                    )
                                }
                            } else {
                                IconButton(
                                    onClick = {
                                        val clipText = clipboardManager.getText()?.text?.trim()
                                        if (!clipText.isNullOrBlank()) {
                                            onlineViewModel.onQueryChange(clipText)
                                            onlineViewModel.onSearch(clipText)
                                            clipboardLink = null
                                        }
                                    },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        Icons.Filled.Link,
                                        contentDescription = "Paste YouTube link",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Quick banner if a YouTube link is currently in user's clipboard
            AnimatedVisibility(
                visible = clipboardLink != null && query.isEmpty(),
                enter = slideInVertically() + fadeIn(),
                exit = slideOutVertically() + fadeOut()
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = if (isCrimsonSearch) Alignment.CenterStart else Alignment.Center
                ) {
                    Surface(
                        modifier = Modifier
                            .then(if (isCrimsonSearch) Modifier.fillMaxWidth() else Modifier.widthIn(max = 492.dp).fillMaxWidth())
                            .padding(top = 10.dp)
                            .clip(themeShape(12.dp))
                            .clickable {
                                clipboardLink?.let { link ->
                                    onlineViewModel.onQueryChange(link)
                                    onlineViewModel.onSearch(link)
                                }
                                clipboardLink = null
                            },
                        shape = themeShape(12.dp),
                        color = MaterialTheme.colorScheme.primary.copy(alpha = if (isDarkSearch) 0.14f else 0.08f),
                        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.30f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Filled.Link,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "YouTube link in clipboard",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    text = clipboardLink ?: "",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Search",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }

        // ── Content ───────────────────────────────────────────────────────────
        OnlineSearchScreen(
            onNavigateToNowPlaying = onNavigateToNowPlaying,
            bottomPadding = bottomPadding,
            viewModel = onlineViewModel
        )
    }
}


