package com.example

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.ManageAccounts
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.AutoAwesome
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.material3.CircularProgressIndicator
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.ai.GrowthAiService
import com.example.ai.configureAppCheckAsync
import com.example.auth.saveLastSignedInEmail
import com.example.auth.signOut
import com.example.data.AccessState
import com.example.data.GrowthRepository
import com.example.data.LinkHubRepository
import com.example.data.SocialLink
import com.example.data.SubscriptionRepository
import com.example.data.ThemePreferences
import com.example.data.UiState
import com.example.data.UserProfile
import com.example.data.buildUnifiedShareText
import com.example.i18n.AppStrings
import com.example.i18n.LocalAppStrings
import com.example.i18n.stringsForLanguage
import com.example.ui.GrowthViewModel
import com.example.ui.LinkHubViewModel
import com.example.ui.SubscriptionViewModel
import com.example.ui.components.LanguagePickerSheet
import com.example.ui.components.TrialCountdownBanner
import com.example.ui.screens.AccountScreen
import com.example.ui.screens.AddEditLinkSheet
import com.example.ui.screens.AnalyticsScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.HubScreen
import com.example.ui.screens.PaywallScreen
import com.example.ui.screens.PlatformsScreen
import com.example.ui.screens.StudioScreen
import com.example.ui.theme.LinkHubTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private sealed interface HardwareShortcut {
    data class SwitchTab(val route: String) : HardwareShortcut
    data object OpenAddPlatform : HardwareShortcut
    data object OpenLanguagePicker : HardwareShortcut
}

private enum class HubDestination(
    val route: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    HUB("hub", Icons.Rounded.Hub, Icons.Outlined.Hub),
    PLATFORMS("platforms", Icons.Rounded.Link, Icons.Outlined.Link),
    STUDIO("studio", Icons.Rounded.AutoAwesome, Icons.Outlined.AutoAwesome),
    ANALYTICS("analytics", Icons.Rounded.Analytics, Icons.Outlined.Analytics),
    ACCOUNT("account", Icons.Rounded.ManageAccounts, Icons.Outlined.ManageAccounts);

    fun label(strings: AppStrings): String = when (this) {
        HUB -> strings.navHub
        PLATFORMS -> strings.navPlatforms
        STUDIO -> strings.navStudio
        ANALYTICS -> strings.navAnalytics
        ACCOUNT -> strings.navAccount
    }
}

class MainActivity : ComponentActivity() {
    private val hardwareShortcuts = MutableSharedFlow<HardwareShortcut>(extraBufferCapacity = 4)

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (
            event.action == KeyEvent.ACTION_DOWN &&
            !event.isCanceled &&
            event.isCtrlPressed &&
            !event.isAltPressed &&
            !event.isMetaPressed &&
            event.keyCode != KeyEvent.KEYCODE_LANGUAGE_SWITCH &&
            event.keyCode != KeyEvent.KEYCODE_SWITCH_CHARSET &&
            event.keyCode != KeyEvent.KEYCODE_SPACE
        ) {
            val shortcut = when (event.keyCode) {
                KeyEvent.KEYCODE_1 -> HardwareShortcut.SwitchTab(HubDestination.HUB.route)
                KeyEvent.KEYCODE_2 -> HardwareShortcut.SwitchTab(HubDestination.PLATFORMS.route)
                KeyEvent.KEYCODE_3 -> HardwareShortcut.SwitchTab(HubDestination.STUDIO.route)
                KeyEvent.KEYCODE_4 -> HardwareShortcut.SwitchTab(HubDestination.ANALYTICS.route)
                KeyEvent.KEYCODE_5 -> HardwareShortcut.SwitchTab(HubDestination.ACCOUNT.route)
                KeyEvent.KEYCODE_N -> HardwareShortcut.OpenAddPlatform
                KeyEvent.KEYCODE_K -> HardwareShortcut.OpenLanguagePicker
                else -> null
            }
            if (shortcut != null) {
                hardwareShortcuts.tryEmit(shortcut)
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val context = LocalContext.current
            val scope = rememberCoroutineScope()
            val themePreferences = remember(context) { ThemePreferences(context.applicationContext) }
            val themeMode by themePreferences.themeModeFlow.collectAsStateWithLifecycle(initialValue = "system")
            val languageCode by themePreferences.languageCodeFlow.collectAsStateWithLifecycle(initialValue = "ar")

            LinkHubTheme(themeMode = themeMode, languageCode = languageCode) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    AppContent(
                        themeMode = themeMode,
                        languageCode = languageCode,
                        themePreferences = themePreferences,
                        hardwareShortcuts = hardwareShortcuts,
                        onLocalThemeChange = { mode ->
                            scope.launch { themePreferences.setThemeMode(mode) }
                        },
                        onLanguageChange = { code ->
                            scope.launch { themePreferences.setLanguageCode(code) }
                        }
                    )
                }
            }
        }
        // Defer App Check disk I/O + provider install well past initial SurfaceSyncGroup window sync
        window.decorView.post {
            lifecycleScope.launch {
                delay(1800L)
                configureAppCheckAsync(applicationContext, intent)
            }
        }
    }
}

@Composable
private fun AppContent(
    themeMode: String,
    languageCode: String,
    themePreferences: ThemePreferences,
    hardwareShortcuts: SharedFlow<HardwareShortcut>,
    onLocalThemeChange: (String) -> Unit,
    onLanguageChange: (String) -> Unit
) {
    val context = LocalContext.current
    var currentUser by remember { mutableStateOf<FirebaseUser?>(null) }
    var authResolved by remember { mutableStateOf(false) }
    var showLanguagePicker by remember { mutableStateOf(false) }

    LaunchedEffect(hardwareShortcuts) {
        hardwareShortcuts.collect { shortcut ->
            if (shortcut is HardwareShortcut.OpenLanguagePicker) {
                showLanguagePicker = true
            }
        }
    }

    val scope = rememberCoroutineScope()

    LaunchedEffect(context) {
        // Commit initial frames before touching Firebase Auth disk/GMS init
        withFrameNanos { }
        withFrameNanos { }
        val auth = withContext(Dispatchers.IO) { Firebase.auth }
        val initialCallback = CompletableDeferred<FirebaseUser?>()
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            val resolvedUser = firebaseAuth.currentUser
            currentUser = resolvedUser
            if (resolvedUser != null) {
                val emailToSave = resolvedUser.email
                scope.launch(Dispatchers.IO) {
                    saveLastSignedInEmail(context, emailToSave)
                }
            }
            if (!initialCallback.isCompleted) {
                initialCallback.complete(resolvedUser)
            }
        }
        auth.addAuthStateListener(listener)
        try {
            // Only leave the loading state after the initial AuthStateListener callback fires
            val firstUser = withTimeoutOrNull(2500L) { initialCallback.await() } ?: auth.currentUser
            currentUser = firstUser
            if (firstUser != null) {
                withContext(Dispatchers.IO) { saveLastSignedInEmail(context, firstUser.email) }
            }
            authResolved = true
            // Continue listening for explicit sign-in / sign-out changes
            awaitCancellation()
        } finally {
            auth.removeAuthStateListener(listener)
        }
    }

    val user = currentUser
    if (!authResolved) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
        }
    } else if (user == null) {
        AuthScreen(
            themeMode = themeMode,
            languageCode = languageCode,
            onOpenLanguagePicker = { showLanguagePicker = true },
            onToggleTheme = onLocalThemeChange,
            onAuthSuccess = {
                val restored = Firebase.auth.currentUser
                val emailToSave = restored?.email
                scope.launch(Dispatchers.IO) {
                    saveLastSignedInEmail(context, emailToSave)
                }
                currentUser = restored
                authResolved = true
            }
        )
    } else {
        val uid = user.uid
        key(uid) {
            AuthenticatedHubShell(
                currentUserId = uid,
                userEmail = user.email.orEmpty(),
                themeMode = themeMode,
                languageCode = languageCode,
                themePreferences = themePreferences,
                hardwareShortcuts = hardwareShortcuts,
                onOpenLanguagePicker = { showLanguagePicker = true }
            )
        }
    }

    if (showLanguagePicker) {
        LanguagePickerSheet(
            currentLanguageCode = languageCode,
            onSelectLanguage = { selected ->
                onLanguageChange(selected.code)
                showLanguagePicker = false
            },
            onDismiss = { showLanguagePicker = false }
        )
    }
}

@Composable
private fun AuthenticatedHubShell(
    currentUserId: String,
    userEmail: String,
    themeMode: String,
    languageCode: String,
    themePreferences: ThemePreferences,
    hardwareShortcuts: SharedFlow<HardwareShortcut>,
    onOpenLanguagePicker: () -> Unit
) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { lazy { CredentialManager.create(context.applicationContext) } }
    val firestoreDb by produceState<FirebaseFirestore?>(initialValue = null, context) {
        val dbId = context.applicationContext.getString(R.string.firestore_database_id)
        value = withContext(Dispatchers.IO) {
            FirebaseFirestore.getInstance(dbId)
        }
    }
    val readyDb = firestoreDb
    if (readyDb == null) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
        }
        return
    }
    val snackbarHostState = remember { SnackbarHostState() }

    val viewModel: LinkHubViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                LinkHubViewModel(
                    repository = LinkHubRepository(readyDb),
                    themePreferences = themePreferences,
                    currentUserId = currentUserId
                )
            }
        }
    )

    val growthViewModel: GrowthViewModel = viewModel(
        key = "growth_$currentUserId",
        factory = viewModelFactory {
            initializer {
                GrowthViewModel(
                    repository = GrowthRepository(readyDb),
                    aiService = GrowthAiService(),
                    currentUserId = currentUserId
                )
            }
        }
    )

    val subscriptionViewModel: SubscriptionViewModel = viewModel(
        key = "sub_$currentUserId",
        factory = viewModelFactory {
            initializer {
                SubscriptionViewModel(
                    repository = SubscriptionRepository(readyDb),
                    currentUserId = currentUserId,
                    currentUserEmail = userEmail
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

    val accessState by subscriptionViewModel.accessState.collectAsStateWithLifecycle()
    val ownRequests by subscriptionViewModel.ownRequests.collectAsStateWithLifecycle()
    val ownerRequests by subscriptionViewModel.allRequestsForOwner.collectAsStateWithLifecycle()
    val ownerFreeEmails by subscriptionViewModel.freeEmailsForOwner.collectAsStateWithLifecycle()
    val busyRequestId by subscriptionViewModel.busyRequestId.collectAsStateWithLifecycle()
    val isBusyFreeEmails by subscriptionViewModel.isBusyFreeEmails.collectAsStateWithLifecycle()
    val isSubmittingUpgrade by subscriptionViewModel.isSubmitting.collectAsStateWithLifecycle()
    var showUpgradeModal by rememberSaveable { mutableStateOf(false) }

    val competitorsState by growthViewModel.competitorsState.collectAsStateWithLifecycle()
    val suggestionsState by growthViewModel.suggestionsState.collectAsStateWithLifecycle()
    val scheduledPostsState by growthViewModel.scheduledPostsState.collectAsStateWithLifecycle()
    val automationConfigState by growthViewModel.automationConfigState.collectAsStateWithLifecycle()
    val adaptedCaptions by growthViewModel.adaptedCaptions.collectAsStateWithLifecycle()
    val isAnalyzingCompetitor by growthViewModel.isAnalyzingCompetitor.collectAsStateWithLifecycle()
    val isDiscoveringCompetitors by growthViewModel.isDiscoveringCompetitors.collectAsStateWithLifecycle()
    val isGeneratingIdeas by growthViewModel.isGeneratingIdeas.collectAsStateWithLifecycle()
    val isGeneratingSchedule by growthViewModel.isGeneratingSchedule.collectAsStateWithLifecycle()
    val isAdaptingPost by growthViewModel.isAdaptingPost.collectAsStateWithLifecycle()
    val isSendingWebhook by growthViewModel.isSendingWebhook.collectAsStateWithLifecycle()
    val aiError by growthViewModel.aiError.collectAsStateWithLifecycle()

    val effectiveTheme = (profileState as? UiState.Success)?.data?.themeMode ?: themeMode
    var selectedRoute by rememberSaveable { mutableStateOf(HubDestination.HUB.route) }
    val currentDest = HubDestination.entries.firstOrNull { it.route == selectedRoute } ?: HubDestination.HUB

    LaunchedEffect(profileState) {
        subscriptionViewModel.syncProfile(profileState)
    }
    LaunchedEffect(hardwareShortcuts, accessState) {
        hardwareShortcuts.collect { shortcut ->
            if (accessState is AccessState.TrialExpired) return@collect
            when (shortcut) {
                is HardwareShortcut.SwitchTab -> selectedRoute = shortcut.route
                HardwareShortcut.OpenAddPlatform -> viewModel.openAddSheet(null)
                HardwareShortcut.OpenLanguagePicker -> Unit
            }
        }
    }
    LaunchedEffect(viewModel) {
        viewModel.messages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }
    LaunchedEffect(growthViewModel) {
        growthViewModel.messages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }
    LaunchedEffect(subscriptionViewModel) {
        subscriptionViewModel.messages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    // Hard paywall gate once 3-day free trial expires (non-owner emails without active subscription)
    if (accessState is AccessState.TrialExpired) {
        val profileName = (profileState as? UiState.Success)?.data?.displayName.orEmpty()
        PaywallScreen(
            userEmail = userEmail,
            languageCode = languageCode,
            isExpired = true,
            isSubmitting = isSubmittingUpgrade,
            ownRequests = ownRequests,
            onSubmitRequest = { plan, note ->
                subscriptionViewModel.submitUpgradeRequest(plan, profileName, note, languageCode)
            },
            onSignOut = {
                signOut(
                    credentialManager = credentialManager.value,
                    scope = scope,
                    context = context.applicationContext
                )
            },
            onDismiss = null,
            accessState = accessState
        )
        return
    }

    if (showUpgradeModal) {
        BackHandler { showUpgradeModal = false }
        val profileName = (profileState as? UiState.Success)?.data?.displayName.orEmpty()
        PaywallScreen(
            userEmail = userEmail,
            languageCode = languageCode,
            isExpired = false,
            isSubmitting = isSubmittingUpgrade,
            ownRequests = ownRequests,
            onSubmitRequest = { plan, note ->
                subscriptionViewModel.submitUpgradeRequest(plan, profileName, note, languageCode)
            },
            onSignOut = {
                signOut(
                    credentialManager = credentialManager.value,
                    scope = scope,
                    context = context.applicationContext
                )
            },
            onDismiss = { showUpgradeModal = false },
            accessState = accessState
        )
        return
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
            context.startActivity(Intent.createChooser(intent, strings.shareTitle))
        } catch (_: ActivityNotFoundException) {
            viewModel.notifyMessage(stringsForLanguage(languageCode).msgNoShareApp)
        }
    }

    fun sharePostContent(text: String, mediaUriString: String?) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            val uri = mediaUriString?.takeIf { it.isNotBlank() }?.let { Uri.parse(it) }
            if (uri != null) {
                type = context.contentResolver.getType(uri) ?: "*/*"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } else {
                type = "text/plain"
            }
            putExtra(Intent.EXTRA_TEXT, text)
        }
        try {
            context.startActivity(Intent.createChooser(intent, strings.shareTitle))
        } catch (_: ActivityNotFoundException) {
            viewModel.notifyMessage(stringsForLanguage(languageCode).msgNoShareApp)
        }
    }

    fun openSocialLink(link: SocialLink, source: String) {
        viewModel.recordVisit(link, source)
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(link.url))
            context.startActivity(intent)
        } catch (_: Exception) {
            viewModel.notifyMessage(strings.msgExternalOpenFailed)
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
                                    contentDescription = dest.label(strings)
                                )
                            },
                            label = { Text(dest.label(strings)) },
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
                            text = { Text(strings.addPlatform) },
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
                                            contentDescription = dest.label(strings)
                                        )
                                    },
                                    label = { Text(dest.label(strings), maxLines = 1) },
                                    modifier = Modifier.testTag("nav_${dest.route}")
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .imePadding()
                ) {
                    val trial = accessState as? AccessState.TrialActive
                    if (trial != null) {
                        TrialCountdownBanner(
                            remainingHours = trial.remainingHours,
                            languageCode = languageCode,
                            onUpgradeClick = { showUpgradeModal = true }
                        )
                    }
                    Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    Crossfade(targetState = currentDest, label = "tab_crossfade") { dest ->
                        when (dest) {
                            HubDestination.HUB -> HubScreen(
                                profileState = profileState,
                                linksState = linksState,
                                analytics = analytics,
                                themeMode = effectiveTheme,
                                languageCode = languageCode,
                                onOpenLanguagePicker = onOpenLanguagePicker,
                                onToggleTheme = {
                                    viewModel.updateThemeMode(if (effectiveTheme == "dark") "light" else "dark")
                                },
                                onCopyUnifiedLink = { profile, links ->
                                    copyToClipboard(
                                        label = "LinkHub",
                                        text = buildUnifiedShareText(profile, links),
                                        successMsg = strings.msgCopiedUnified
                                    )
                                },
                                onShareUnifiedLink = { profile, links ->
                                    shareUnifiedHub(profile, links)
                                },
                                onOpenLink = { link -> openSocialLink(link, "hub_tap") },
                                onCopySingleLink = { link ->
                                    copyToClipboard(link.title, link.url, "${strings.msgCopiedPrefix}${link.title}")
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
                                    copyToClipboard(link.title, link.url, "${strings.msgCopiedPrefix}${link.title}")
                                    viewModel.recordVisit(link, "share_copy")
                                }
                            )

                            HubDestination.STUDIO -> {
                                val linked = (linksState as? UiState.Success)?.data.orEmpty()
                                val comps = (competitorsState as? UiState.Success)?.data.orEmpty()
                                val ideas = (suggestionsState as? UiState.Success)?.data.orEmpty()
                                val scheduled = (scheduledPostsState as? UiState.Success)?.data.orEmpty()
                                val autoConfig = (automationConfigState as? UiState.Success)?.data
                                StudioScreen(
                                    languageCode = languageCode,
                                    linkedPlatforms = linked,
                                    competitors = comps,
                                    suggestions = ideas,
                                    scheduledPosts = scheduled,
                                    automationConfig = autoConfig,
                                    adaptedCaptions = adaptedCaptions,
                                    isAnalyzingCompetitor = isAnalyzingCompetitor,
                                    isDiscoveringCompetitors = isDiscoveringCompetitors,
                                    isGeneratingIdeas = isGeneratingIdeas,
                                    isGeneratingSchedule = isGeneratingSchedule,
                                    isAdaptingPost = isAdaptingPost,
                                    isSendingWebhook = isSendingWebhook,
                                    aiError = aiError,
                                    onDismissError = growthViewModel::clearAiError,
                                    onAnalyzeCompetitor = { name, platformKey, region, niche, handle ->
                                        growthViewModel.analyzeCompetitor(name, platformKey, region, niche, handle, languageCode)
                                    },
                                    onAutoDiscoverCompetitors = { niche, platformKey, region ->
                                        val profile = (profileState as? UiState.Success)?.data
                                        growthViewModel.autoDiscoverCompetitors(
                                            nicheInput = niche,
                                            profileBio = profile?.bio.orEmpty(),
                                            profileName = profile?.displayName.orEmpty(),
                                            userLinks = linked,
                                            platformKey = platformKey,
                                            region = region,
                                            languageCode = languageCode
                                        )
                                    },
                                    onSendCompetitorToIdeas = { competitor ->
                                        growthViewModel.convertCompetitorToIdea(competitor, languageCode)
                                    },
                                    onDeleteCompetitor = growthViewModel::deleteCompetitor,
                                    onGenerateIdeas = { niche, region ->
                                        growthViewModel.generateMediaSuggestions(
                                            niche = niche,
                                            region = region,
                                            linkedPlatforms = linked.filter { it.active }.map { it.platformKey },
                                            languageCode = languageCode
                                        )
                                    },
                                    onScheduleSuggestion = { suggestion ->
                                        growthViewModel.scheduleSuggestion(
                                            suggestion = suggestion,
                                            allPlatforms = linked.filter { it.active }.map { it.platformKey },
                                            dayOffset = 1,
                                            languageCode = languageCode
                                        )
                                    },
                                    onDeleteSuggestion = growthViewModel::deleteSuggestion,
                                    onGenerateWeeklySchedule = { niche, region ->
                                        growthViewModel.generateWeeklySchedule(
                                            niche = niche,
                                            region = region,
                                            linkedPlatforms = linked.filter { it.active }.map { it.platformKey },
                                            languageCode = languageCode
                                        )
                                    },
                                    onShareScheduledPost = { post ->
                                        sharePostContent("${post.title}\n\n${post.caption}", post.mediaUri)
                                    },
                                    onMarkPlatformDone = growthViewModel::markPlatformPublished,
                                    onTogglePostStatus = { post ->
                                        val next = if (post.status == "published") "scheduled" else "published"
                                        growthViewModel.updatePostStatus(post.id, next)
                                    },
                                    onDeleteScheduledPost = growthViewModel::deleteScheduledPost,
                                    onAdaptPost = { caption, mediaType, source, targets ->
                                        growthViewModel.adaptPostForPlatforms(caption, mediaType, source, targets, languageCode)
                                    },
                                    onQueuePost = { title, caption, mediaType, mediaUri, source, targets, dateKey, timeLabel, sendWebhook ->
                                        growthViewModel.addManualScheduledPost(
                                            title = title,
                                            caption = caption,
                                            mediaType = mediaType,
                                            mediaUri = mediaUri,
                                            sourcePlatform = source,
                                            targetPlatforms = targets,
                                            dateKey = dateKey,
                                            timeLabel = timeLabel,
                                            languageCode = languageCode,
                                            autoSendWebhook = sendWebhook
                                        )
                                    },
                                    onShareExternal = { text, mediaUri -> sharePostContent(text, mediaUri) },
                                    onCopyText = { text ->
                                        copyToClipboard("Studio", text, if (languageCode == "ar") "تم النسخ ✓" else "Copied ✓")
                                    },
                                    onSaveAutomation = { autoCrossPost, webhookUrl, defaultRegion, defaultNiche, targets ->
                                        growthViewModel.saveAutomationConfig(
                                            autoCrossPost = autoCrossPost,
                                            webhookUrl = webhookUrl,
                                            defaultRegion = defaultRegion,
                                            defaultNiche = defaultNiche,
                                            targetPlatforms = targets,
                                            languageCode = languageCode
                                        )
                                    }
                                )
                            }

                            HubDestination.ANALYTICS -> AnalyticsScreen(
                                analytics = analytics,
                                languageCode = languageCode,
                                onOpenLink = { link -> openSocialLink(link, "preview_tap") },
                                onResetAnalytics = viewModel::resetAnalytics
                            )

                            HubDestination.ACCOUNT -> AccountScreen(
                                userEmail = userEmail,
                                profileState = profileState,
                                accessState = accessState,
                                ownerRequests = ownerRequests,
                                ownerFreeEmails = ownerFreeEmails,
                                busyRequestId = busyRequestId,
                                isBusyFreeEmails = isBusyFreeEmails,
                                themeMode = effectiveTheme,
                                languageCode = languageCode,
                                isSaving = isSaving,
                                onOpenUpgrade = { showUpgradeModal = true },
                                onApproveRequest = { req ->
                                    subscriptionViewModel.approveRequest(req, languageCode)
                                },
                                onRejectRequest = { req ->
                                    subscriptionViewModel.rejectRequest(req, languageCode)
                                },
                                onAddFreeEmail = { email, note ->
                                    subscriptionViewModel.addFreeEmail(email, note, languageCode)
                                },
                                onRemoveFreeEmail = { email ->
                                    subscriptionViewModel.removeFreeEmail(email, languageCode)
                                },
                                onOpenLanguagePicker = onOpenLanguagePicker,
                                onSaveProfile = viewModel::updateProfile,
                                onThemeModeChange = viewModel::updateThemeMode,
                                onSignOut = {
                                    signOut(
                                        credentialManager = credentialManager.value,
                                        scope = scope,
                                        context = context.applicationContext
                                    )
                                }
                            )
                        }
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
