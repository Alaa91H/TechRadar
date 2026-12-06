package com.techradar.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.techradar.app.ui.model.RadarUiState
import com.techradar.app.ui.theme.TechRadarTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RadarApp(state: RadarUiState, actions: RadarActions) {
    val strings = remember(state.settings.uiLanguage) { AppStrings(state.settings.uiLanguage) }
    val darkTheme = when (state.settings.theme) {
        "light" -> false
        "dark" -> true
        else -> isSystemInDarkTheme()
    }
    TechRadarTheme(darkTheme = darkTheme, dynamicColor = state.settings.dynamicColor) {
        val navController = rememberNavController()
        val snackbar = remember { SnackbarHostState() }
        val backStackEntry by navController.currentBackStackEntryAsState()
        val route = backStackEntry?.destination?.route ?: FEED_ROUTE
        val isFeed = route == FEED_ROUTE
        var searchOpen by rememberSaveable { mutableStateOf(false) }
        val searchFocus = remember { FocusRequester() }

        LaunchedEffect(searchOpen) {
            if (searchOpen) searchFocus.requestFocus()
        }

        LaunchedEffect(state.notice) {
            state.notice?.let { message ->
                snackbar.showSnackbar(message)
                actions.dismissNotice()
            }
        }

        // Opening a story from a notification must land on the story, not the feed.
        LaunchedEffect(state.detail?.id) {
            val id = state.detail?.id
            if (id != null && route != "detail/{id}") {
                navController.navigate("detail/$id")
            }
        }

        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        if (isFeed && searchOpen) {
                            TextField(
                                value = state.searchQuery,
                                onValueChange = actions.setSearch,
                                placeholder = {
                                    Text(
                                        strings.p("ابحث في الأخبار…", "Search news…"),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                singleLine = true,
                                shape = RoundedCornerShape(24.dp),
                                leadingIcon = {
                                    Icon(Icons.Outlined.Search, contentDescription = null)
                                },
                                trailingIcon = {
                                    if (state.searchQuery.isNotEmpty()) {
                                        IconButton(onClick = { actions.setSearch("") }) {
                                            Icon(
                                                Icons.Outlined.Close,
                                                contentDescription = strings.p("مسح", "Clear"),
                                            )
                                        }
                                    }
                                },
                                colors = TextFieldDefaults.colors(
                                    focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    focusedIndicatorColor = Color.Transparent,
                                    unfocusedIndicatorColor = Color.Transparent,
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(searchFocus),
                            )
                        } else {
                            Text(
                                text = when (route) {
                                    "settings" -> strings.p("الإعدادات", "Settings")
                                    "sources" -> strings.p("إدارة المصادر والتصنيفات", "Sources & topics")
                                    "detail/{id}" -> strings.p("تفاصيل الخبر", "Story")
                                    else -> if (state.favoritesOnly) {
                                        strings.p("المفضلة", "Saved")
                                    } else {
                                        "TECH RADAR"
                                    }
                                },
                            )
                        }
                    },
                    navigationIcon = {
                        when {
                            isFeed && searchOpen -> IconButton(onClick = {
                                searchOpen = false
                                actions.setSearch("")
                            }) {
                                Icon(
                                    Icons.AutoMirrored.Outlined.ArrowBack,
                                    contentDescription = strings.p("إغلاق البحث", "Close search"),
                                )
                            }
                            !isFeed -> IconButton(onClick = {
                                actions.closeDetail()
                                navController.popBackStack()
                            }) {
                                Icon(
                                    Icons.AutoMirrored.Outlined.ArrowBack,
                                    contentDescription = strings.p("رجوع", "Back"),
                                )
                            }
                        }
                    },
                    actions = {
                        if (isFeed) {
                            if (!searchOpen) {
                                IconButton(onClick = { searchOpen = true }) {
                                    Icon(
                                        Icons.Outlined.Search,
                                        contentDescription = strings.p("بحث", "Search"),
                                    )
                                }
                                IconButton(onClick = actions.toggleFavoritesOnly) {
                                    Icon(
                                        if (state.favoritesOnly) Icons.Outlined.Bookmark
                                        else Icons.Outlined.BookmarkBorder,
                                        contentDescription = strings.p("المفضلة", "Saved"),
                                        tint = if (state.favoritesOnly) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                    )
                                }
                                IconButton(onClick = { navController.navigate("settings") }) {
                                    Icon(
                                        Icons.Outlined.Settings,
                                        contentDescription = strings.p("الإعدادات", "Settings"),
                                    )
                                }
                            }
                        }
                    },
                )
            },
            snackbarHost = { SnackbarHost(snackbar) },
        ) { padding ->
            Box(Modifier.padding(padding)) {
                RadarNavHost(navController, state, actions, strings)
            }
        }
    }
}

private const val FEED_ROUTE = "feed"

@Composable
private fun RadarNavHost(
    navController: NavHostController,
    state: RadarUiState,
    actions: RadarActions,
    strings: AppStrings,
) {
    NavHost(navController = navController, startDestination = FEED_ROUTE) {
        composable(FEED_ROUTE) {
            FeedScreen(state, actions, strings, onOpen = { id -> navController.navigate("detail/$id") })
        }
        composable("settings") {
            SettingsScreen(
                state = state,
                actions = actions,
                strings = strings,
                onOpenSources = { navController.navigate("sources") },
            )
        }
        composable("sources") {
            SourcesScreen(state, actions, strings)
        }
        composable("detail/{id}") { entry ->
            val id = entry.arguments?.getString("id")
            LaunchedEffect(id) { if (id != null) actions.open(id) }
            DetailScreen(state, actions, strings)
        }
    }
}
