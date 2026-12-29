package com.byanr.veena.android.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.byanr.veena.android.AppViewModel
import com.byanr.veena.android.R
import com.byanr.veena.android.data.ModelCatalog
import com.byanr.veena.android.ui.conversation.ConversationScreen
import com.byanr.veena.android.ui.conversation.ConversationViewModel
import com.byanr.veena.android.ui.dictate.DictateScreen
import com.byanr.veena.android.ui.history.HistoryDetailScreen
import com.byanr.veena.android.ui.history.HistoryScreen
import com.byanr.veena.android.ui.onboarding.LanguagePickerScreen
import com.byanr.veena.android.ui.onboarding.ModelDownloadScreen
import com.byanr.veena.android.ui.settings.SettingsScreen
import com.byanr.veena.android.ui.settings.VoiceKeyboardScreen
import com.byanr.veena.android.ui.theme.veenaColors

private data class TabSpec(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
)

private val TABS = listOf(
    TabSpec("dictate", "Dictate", Icons.Filled.Mic, Icons.Outlined.Mic),
    TabSpec(CONVERSATION, "Conversation", Icons.Filled.Forum, Icons.Outlined.Forum),
    TabSpec("history", "History", Icons.Filled.History, Icons.Outlined.History),
    TabSpec("settings", "Settings", Icons.Filled.Settings, Icons.Outlined.Settings),
)

/** Full screen like Live Transcribe: it has its own bottom bar instead of the tabs. */
private const val CONVERSATION = "conversation"

@Composable
fun AppRoot(
    appViewModel: AppViewModel = viewModel(),
    // Activity-scoped, so a conversation outlives a visit to another tab.
    conversationViewModel: ConversationViewModel = viewModel(),
) {
    val settings by appViewModel.settings.collectAsState()
    val colors = veenaColors

    val languageCode = settings?.languageCode

    // Load (or reload) the engine whenever the selected language changes.
    LaunchedEffect(languageCode) {
        if (languageCode != null) appViewModel.warmEngine()
    }

    val current = settings
    if (current == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    // Recreate the graph once onboarding finishes so "dictate" becomes home.
    key(current.languageCode == null) {
        val onboarding = current.languageCode == null
        val navController = rememberNavController()
        val backStackEntry by navController.currentBackStackEntryAsState()
        val currentRoute = backStackEntry?.destination?.route
        val showBottomBar =
            !onboarding && currentRoute in TABS.map { it.route } && currentRoute != CONVERSATION

        fun openTab(route: String) {
            navController.navigate(route) {
                popUpTo(navController.graph.findStartDestination().id) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        }
        // Conversation's back button returns to the tab it was opened from.
        var tabBeforeConversation by rememberSaveable { mutableStateOf("dictate") }

        // The IME deep-links into setup when a gate is missing (MainActivity
        // surfaces the launch flag here); navigate exactly once per request.
        val voiceKeyboardRequested by appViewModel.voiceKeyboardRequested.collectAsState()
        LaunchedEffect(voiceKeyboardRequested) {
            if (voiceKeyboardRequested) {
                navController.navigate("voiceKeyboard") { launchSingleTop = true }
                appViewModel.consumeVoiceKeyboardRequest()
            }
        }

        Scaffold(
            containerColor = colors.background,
            bottomBar = {
                if (showBottomBar) {
                    NavigationBar(containerColor = colors.background) {
                        TABS.forEach { tab ->
                            val selected = currentRoute == tab.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    if (tab.route == CONVERSATION && currentRoute != null) {
                                        tabBeforeConversation = currentRoute
                                    }
                                    openTab(tab.route)
                                },
                                icon = {
                                    Icon(
                                        if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label,
                                    )
                                },
                                label = { Text(tab.label) },
                            )
                        }
                    }
                }
            },
        ) { padding ->
            NavHost(
                navController = navController,
                startDestination = if (onboarding) "picker/onboarding" else "dictate",
                modifier = Modifier
                    .fillMaxSize()
                    // Edge-to-edge: keep every screen below the status bar / camera cutout.
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(bottom = padding.calculateBottomPadding()),
            ) {
                composable("dictate") {
                    // The screen ends above an open keyboard, less what the tab
                    // bar already takes: the keyboard covers that.
                    Box(
                        Modifier
                            .consumeWindowInsets(
                                PaddingValues(bottom = padding.calculateBottomPadding())
                            )
                            .imePadding()
                    ) {
                        DictateScreen(
                            appViewModel = appViewModel,
                            onOpenLanguagePicker = {
                                navController.navigate("picker/dictate")
                            },
                            onOpenVoiceKeyboard = {
                                navController.navigate("voiceKeyboard")
                            },
                        )
                    }
                }
                composable(CONVERSATION) {
                    ConversationScreen(
                        appViewModel = appViewModel,
                        viewModel = conversationViewModel,
                        onBack = { openTab(tabBeforeConversation) },
                        onOpenLanguagePicker = {
                            navController.navigate("picker/conversation")
                        },
                    )
                }
                composable("history") {
                    HistoryScreen(
                        onOpenEntry = { id ->
                            navController.navigate("detail/$id")
                        },
                    )
                }
                composable("settings") {
                    SettingsScreen(
                        appViewModel = appViewModel,
                        onChangeLanguage = {
                            navController.navigate("picker/settings")
                        },
                        onOpenVoiceKeyboard = {
                            navController.navigate("voiceKeyboard")
                        },
                    )
                }
                composable("voiceKeyboard") {
                    VoiceKeyboardScreen(
                        appViewModel = appViewModel,
                        onBack = { navController.popBackStack() },
                        onAddLanguage = {
                            navController.navigate("picker/ime")
                        },
                    )
                }
                composable(
                    "detail/{id}",
                    arguments = listOf(navArgument("id") { type = NavType.LongType }),
                ) { entry ->
                    val id = entry.arguments?.getLong("id") ?: return@composable
                    HistoryDetailScreen(
                        entryId = id,
                        onBack = { navController.popBackStack() },
                    )
                }
                composable("picker/{mode}") { entry ->
                    val mode = entry.arguments?.getString("mode") ?: "onboarding"
                    LanguagePickerScreen(
                        title = when (mode) {
                            "onboarding" -> "Welcome to Veena"
                            // Opened from the voice-keyboard setup screen.
                            "ime" -> stringResource(R.string.vk_picker_title)
                            else -> "Choose your language"
                        },
                        subtitle = when (mode) {
                            "onboarding" -> "Pick the language you'll dictate in. Its voice model downloads next, and you can switch languages anytime in Settings."
                            "ime" -> stringResource(R.string.vk_picker_subtitle)
                            else -> "A new language downloads its voice model the first time you pick it."
                        },
                        // Ime mode highlights the keyboard's language, not the app's;
                        // picking there must never change the app dictation language.
                        selectedCode = if (mode == "ime") {
                            current.imeLanguageCode ?: current.languageCode
                        } else {
                            current.languageCode
                        },
                        onPick = { language ->
                            val def = ModelCatalog.modelForLanguage(language.code)
                            if (appViewModel.models.isDownloaded(def)) {
                                if (mode == "ime") {
                                    appViewModel.setImeLanguage(language.code)
                                    navController.popBackStack()
                                } else {
                                    appViewModel.setLanguage(language.code)
                                    if (mode == "onboarding") {
                                        navController.navigate("dictate") {
                                            popUpTo(0) { inclusive = true }
                                        }
                                    } else {
                                        navController.popBackStack()
                                    }
                                }
                            } else {
                                navController.navigate("download/$mode/${language.code}")
                            }
                        },
                        onBack = if (mode in setOf("settings", "dictate", "ime", CONVERSATION)) {
                            { navController.popBackStack() }
                        } else null,
                    )
                }
                composable(
                    route = "download/{mode}/{lang}",
                    arguments = listOf(
                        navArgument("mode") { type = NavType.StringType },
                        navArgument("lang") { type = NavType.StringType },
                    ),
                ) { entry ->
                    val mode = entry.arguments?.getString("mode") ?: "onboarding"
                    val lang = entry.arguments?.getString("lang") ?: "te"
                    val def = ModelCatalog.modelForLanguage(lang)
                    ModelDownloadScreen(
                        appViewModel = appViewModel,
                        def = def,
                        headline = if (mode == "onboarding") {
                            "Downloading your voice model"
                        } else {
                            "Downloading language model"
                        },
                        onSuccess = {
                            if (mode == "ime") {
                                appViewModel.setImeLanguage(lang)
                            } else {
                                appViewModel.setLanguage(lang)
                            }
                            when (mode) {
                                "onboarding" -> {
                                    navController.navigate("dictate") {
                                        popUpTo(0) { inclusive = true }
                                    }
                                }
                                // Opened from the home-page language chip: pop the
                                // download screen and the picker, back to Dictate.
                                "dictate" -> navController.popBackStack("dictate", inclusive = false)
                                CONVERSATION -> navController.popBackStack(CONVERSATION, inclusive = false)
                                // Opened from the voice-keyboard setup screen: pop
                                // back there, leaving the app language untouched.
                                "ime" -> navController.popBackStack("voiceKeyboard", inclusive = false)
                                else -> navController.popBackStack("settings", inclusive = false)
                            }
                        },
                        onCancel = { navController.popBackStack() },
                    )
                }
            }
        }
    }
}
