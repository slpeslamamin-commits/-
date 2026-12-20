package com.example

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.ManageAccounts
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.ManageAccounts
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.signOut
import com.example.data.LinkHubRepository
import com.example.data.SocialLink
import com.example.data.ThemePreferences
import com.example.data.UiState
import com.example.data.UserProfile
import com.example.data.buildUnifiedShareText
import com.example.ui.LinkHubViewModel
import com.example.ui.screens.AccountScreen
import com.example.ui.screens.AddEditLinkSheet
import com.example.ui.screens.AnalyticsScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.HubScreen
import com.example.ui.screens.PlatformsScreen
import com.example.ui.theme.LinkHubTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

private enum class HubDestination(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    HUB("hub", R.string.nav_hub, Icons.Rounded.Hub, Icons.Outlined.Hub),
    PLATFORMS("platforms", R.string.nav_platforms, Icons.Rounded.Link, Icons.Outlined.Link),
    ANALYTICS("analytics", R.string.nav_analytics, Icons.Rounded.Analytics, Icons.Outlined.Analytics),
    ACCOUNT("account", R.string.nav_account, Icons.Rounded.ManageAccounts, Icons.Outlined.ManageAccounts)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val context = LocalContext.current
            val scope = rememberCoroutineScope()
            val themePreferences = remember(context) { ThemePreferences(context.applicationContext) }
            val themeMode by themePreferences.themeModeFlow.collectAsStateWithLifecycle(initialValue = "system")

            LinkHubTheme(themeMode = themeMode) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    AppContent(
                        themeMode = themeMode,
                        themePreferences = themePreferences,
                        onLocalThemeChange = { mode ->
                            scope.launch { themePreferences.setThemeMode(mode) }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun AppContent(
    themeMode: String,
    themePreferences: ThemePreferences,
    onLocalThemeChange: (String) -> Unit
) {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(
            themeMode = themeMode,
            onToggleTheme = onLocalThemeChange,
            onAuthSuccess = { currentUser = Firebase.auth.currentUser }
        )
    } else {
        val uid = user.uid
        key(uid) {
            AuthenticatedHubShell(
                currentUserId = uid,
                userEmail = user.email.orEmpty(),
                themeMode = themeMode,
                themePreferences = themePreferences
            )
        }
    }
}

@Composable
private fun AuthenticatedHubShell(
    currentUserId: String,
    userEmail: String,
    themeMode: String,
    themePreferences: ThemePreferences
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val snackbarHostState = remember { SnackbarHostState() }

    val viewModel: LinkHubViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                LinkHubViewModel(
                    repository = LinkHubRepository(db),
                    themePreferences = themePreferences,
                    currentUserId = currentUserId
                )
            }
        }
    )

    val profileState by viewModel.profileState.collectAsStateWithLifecycle()
    val linksState by viewModel.linksState.collectAsStateWithLifecycle()
    val filteredLinks by viewModel.filteredLinks.collectAsStateWithLifecycle()
    val analytics by viewModel.analyticsSummary.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val selectedFilter by viewModel.selectedFilter.collectAsStateWithLifecycle()
    val editorSheet by viewModel.editorSheet.collectAsStateWithLifecycle()
    val isSaving by viewModel.isSaving.collectAsStateWithLifecycle()

    val effectiveTheme = (profileState as? UiState.Success)?.data?.themeMode ?: themeMode
    var selectedRoute by rememberSaveable { mutableStateOf(HubDestination.HUB.route) }
    val currentDest = HubDestination.entries.firstOrNull { it.route == selectedRoute } ?: HubDestination.HUB

    LaunchedEffect(viewModel) {
        viewModel.messages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    fun copyToClipboard(label: String, text: String, successMsg: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
        viewModel.notifyMessage(successMsg)
    }

    fun shareUnifiedHub(profile: UserProfile, links: List<SocialLink>) {
        val text = buildUnifiedShareText(profile, links)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, profile.displayName)
            putExtra(Intent.EXTRA_TEXT, text)
        }
        try {
            context.startActivity(Intent.createChooser(intent, "مشاركة الرابط الموحد"))
        } catch (_: ActivityNotFoundException) {
            viewModel.notifyMessage("لا يوجد تطبيق متاح للمشاركة حالياً.")
        }
    }

    fun openSocialLink(link: SocialLink, source: String) {
        viewModel.recordVisit(link, source)
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(link.url))
            context.startActivity(intent)
        } catch (_: Exception) {
            viewModel.notifyMessage("تم تسجيل الزيارة، تعذر فتح الرابط خارجياً.")
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Row(modifier = Modifier.fillMaxSize()) {
            if (useRail) {
                NavigationRail(
                    modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing),
                    containerColor = MaterialTheme.colorScheme.surface
                ) {
                    HubDestination.entries.forEach { dest ->
                        val selected = currentDest == dest
                        NavigationRailItem(
                            selected = selected,
                            onClick = { selectedRoute = dest.route },
                            icon = {
                                Icon(
                                    imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                    contentDescription = stringResource(dest.labelRes)
                                )
                            },
                            label = { Text(stringResource(dest.labelRes)) },
                            modifier = Modifier.testTag("nav_${dest.route}")
                        )
                    }
                }
            }

            Scaffold(
                modifier = Modifier.weight(1f),
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                floatingActionButton = {
                    if (currentDest == HubDestination.PLATFORMS) {
                        ExtendedFloatingActionButton(
                            onClick = { viewModel.openAddSheet(null) },
                            icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                            text = { Text(stringResource(R.string.add_platform)) },
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.testTag("fab_add_platform")
                        )
                    }
                },
                bottomBar = {
                    if (!useRail) {
                        NavigationBar(
                            windowInsets = WindowInsets.navigationBars,
                            containerColor = MaterialTheme.colorScheme.surface,
                            tonalElevation = 3.dp
                        ) {
                            HubDestination.entries.forEach { dest ->
                                val selected = currentDest == dest
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { selectedRoute = dest.route },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = stringResource(dest.labelRes)
                                        )
                                    },
                                    label = { Text(stringResource(dest.labelRes), maxLines = 1) },
                                    modifier = Modifier.testTag("nav_${dest.route}")
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    Crossfade(targetState = currentDest, label = "tab_crossfade") { dest ->
                        when (dest) {
                            HubDestination.HUB -> HubScreen(
                                profileState = profileState,
                                linksState = linksState,
                                analytics = analytics,
                                themeMode = effectiveTheme,
                                onToggleTheme = {
                                    viewModel.updateThemeMode(if (effectiveTheme == "dark") "light" else "dark")
                                },
                                onCopyUnifiedLink = { profile, links ->
                                    copyToClipboard(
                                        label = "LinkHub",
                                        text = buildUnifiedShareText(profile, links),
                                        successMsg = "تم نسخ الرابط الموحد مع جميع منصاتك ✓"
                                    )
                                },
                                onShareUnifiedLink = { profile, links ->
                                    shareUnifiedHub(profile, links)
                                },
                                onOpenLink = { link -> openSocialLink(link, "hub_tap") },
                                onCopySingleLink = { link ->
                                    copyToClipboard(link.title, link.url, "تم نسخ رابط ${link.title}")
                                    viewModel.recordVisit(link, "share_copy")
                                },
                                onQuickAddPreset = { preset -> viewModel.openAddSheet(preset) },
                                onAddCustom = { viewModel.openAddSheet(null) },
                                onNavigateToPlatforms = { selectedRoute = HubDestination.PLATFORMS.route }
                            )

                            HubDestination.PLATFORMS -> PlatformsScreen(
                                linksState = linksState,
                                filteredLinks = filteredLinks,
                                searchQuery = searchQuery,
                                selectedFilter = selectedFilter,
                                onSearchChange = viewModel::setSearchQuery,
                                onFilterChange = viewModel::setFilter,
                                onAddPlatform = { preset -> viewModel.openAddSheet(preset) },
                                onEditLink = viewModel::openEditSheet,
                                onToggleActive = viewModel::toggleActive,
                                onToggleFeatured = viewModel::toggleFeatured,
                                onMoveUp = { viewModel.moveLink(it, moveUp = true) },
                                onMoveDown = { viewModel.moveLink(it, moveUp = false) },
                                onDeleteLink = viewModel::deleteLink,
                                onOpenLink = { link -> openSocialLink(link, "preview_tap") },
                                onCopyLink = { link ->
                                    copyToClipboard(link.title, link.url, "تم نسخ رابط ${link.title}")
                                    viewModel.recordVisit(link, "share_copy")
                                }
                            )

                            HubDestination.ANALYTICS -> AnalyticsScreen(
                                analytics = analytics,
                                onOpenLink = { link -> openSocialLink(link, "preview_tap") },
                                onResetAnalytics = viewModel::resetAnalytics
                            )

                            HubDestination.ACCOUNT -> AccountScreen(
                                userEmail = userEmail,
                                profileState = profileState,
                                themeMode = effectiveTheme,
                                isSaving = isSaving,
                                onSaveProfile = viewModel::updateProfile,
                                onThemeModeChange = viewModel::updateThemeMode,
                                onSignOut = {
                                    signOut(credentialManager = credentialManager, scope = scope)
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    val activeEditor = editorSheet
    if (activeEditor != null) {
        AddEditLinkSheet(
            editingLink = activeEditor.editingLink,
            initialPreset = activeEditor.preset,
            isSaving = isSaving,
            onDismiss = viewModel::dismissEditorSheet,
            onSave = { key, title, handle, url, subtitle, colorHex, customPlatform, active, featured ->
                viewModel.saveLink(
                    existingLink = activeEditor.editingLink,
                    platformKey = key,
                    title = title,
                    handle = handle,
                    url = url,
                    subtitle = subtitle,
                    colorHex = colorHex,
                    customPlatform = customPlatform,
                    active = active,
                    featured = featured
                )
            }
        )
    }
}
