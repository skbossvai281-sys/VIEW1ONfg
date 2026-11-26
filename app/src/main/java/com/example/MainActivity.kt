package com.example

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Subscriptions
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.control.AppDeepLinkTarget
import com.example.control.AppLifecyclePhase
import com.example.control.DeepLinkParser
import com.example.control.SessionHealthState
import com.example.control.ThemeMode
import com.example.control.view1onControl
import com.example.data.remote.CloudinaryUploader
import com.example.data.remote.FirebaseStorageUploader
import com.example.data.remote.UploadMediaKind
import com.example.data.repository.ChannelInteractionRepository
import com.example.data.repository.FirebaseAuthService
import com.example.data.repository.ModerationMonetizationRepository
import com.example.data.repository.SessionValidity
import com.example.data.repository.UserChannelRepository
import com.example.data.repository.VideoRepository
import com.example.data.repository.authStateFlow
import com.example.data.security.DeviceSecurityTracker
import com.example.data.security.configureAppCheck
import com.example.ui.components.AppControlAndLifecycleCard
import com.example.ui.components.ConnectionAndSyncBanner
import com.example.ui.components.FloatingNeonUploadButton
import com.example.ui.components.MediaUploadOptionsBottomSheet
import com.example.ui.components.View1onAnimatedSplash
import com.example.ui.components.View1onHomeTopBar
import com.example.ui.navigation.AdminPanelRoute
import com.example.ui.navigation.CreateChannelRoute
import com.example.ui.navigation.CreatorChannelRoute
import com.example.ui.navigation.EditChannelRoute
import com.example.ui.navigation.EditProfileRoute
import com.example.ui.navigation.HomeRoute
import com.example.ui.navigation.MonetizationRoute
import com.example.ui.navigation.NotificationsRoute
import com.example.ui.navigation.ProfileRoute
import com.example.ui.navigation.SearchRoute
import com.example.ui.navigation.SettingsRoute
import com.example.ui.navigation.ShortsRoute
import com.example.ui.navigation.SubscriptionsRoute
import com.example.ui.navigation.UploadRoute
import com.example.ui.navigation.VideoEditorRoute
import com.example.ui.navigation.WatchRoute
import com.example.ui.screens.AdminPanelScreen
import com.example.ui.screens.AuthNavHost
import com.example.ui.screens.CreateEditChannelScreen
import com.example.ui.screens.CreatorChannelScreen
import com.example.ui.screens.EditProfileScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.MonetizationScreen
import com.example.ui.screens.NotificationsScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.SearchScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.ShortsScreen
import com.example.ui.screens.SubscriptionsScreen
import com.example.ui.screens.UploadScreen
import com.example.ui.screens.VideoEditorScreen
import com.example.ui.screens.WatchScreen
import com.example.ui.theme.View1onTheme
import com.example.ui.viewmodel.AdminMonetizationViewModel
import com.example.ui.viewmodel.FeedUiState
import com.example.ui.viewmodel.MainFeedViewModel
import com.example.ui.viewmodel.UploadViewModel
import com.example.ui.viewmodel.VideoEditorViewModel
import com.example.ui.viewmodel.WatchViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.database.database
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.io.File

class MainActivity : ComponentActivity() {

    private val pendingDeepLinkFlow = MutableStateFlow<AppDeepLinkTarget?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        pendingDeepLinkFlow.value = DeepLinkParser.parse(intent)
        val control = applicationContext.view1onControl()

        setContent {
            val themeMode by control.vault.themeMode.collectAsStateWithLifecycle()
            val systemIsDark = isSystemInDarkTheme()
            val darkThemeEnabled = when (themeMode) {
                ThemeMode.SYSTEM -> systemIsDark
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
            }
            var splashFinished by rememberSaveable { mutableStateOf(false) }
            val pendingDeepLink by pendingDeepLinkFlow.collectAsStateWithLifecycle()

            View1onTheme(darkTheme = darkThemeEnabled) {
                Box(modifier = Modifier.fillMaxSize()) {
                    View1onRootApp(
                        darkThemeEnabled = darkThemeEnabled,
                        onToggleDarkTheme = { enabled ->
                            control.vault.setThemeMode(if (enabled) ThemeMode.DARK else ThemeMode.LIGHT)
                        },
                        themeMode = themeMode,
                        onSelectThemeMode = { control.vault.setThemeMode(it) },
                        pendingDeepLink = pendingDeepLink,
                        onConsumeDeepLink = { pendingDeepLinkFlow.value = null }
                    )

                    AnimatedVisibility(
                        visible = !splashFinished,
                        exit = fadeOut(animationSpec = tween(260))
                    ) {
                        View1onAnimatedSplash(onFinished = { splashFinished = true })
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        DeepLinkParser.parse(intent)?.let { target ->
            pendingDeepLinkFlow.value = target
        }
    }
}

@Composable
fun View1onRootApp(
    darkThemeEnabled: Boolean,
    onToggleDarkTheme: (Boolean) -> Unit,
    themeMode: ThemeMode = if (darkThemeEnabled) ThemeMode.DARK else ThemeMode.LIGHT,
    onSelectThemeMode: (ThemeMode) -> Unit = { onToggleDarkTheme(it != ThemeMode.LIGHT) },
    pendingDeepLink: AppDeepLinkTarget? = null,
    onConsumeDeepLink: () -> Unit = {}
) {
    val auth = Firebase.auth
    val authService = remember { FirebaseAuthService() }
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    var authFlowBusy by remember { mutableStateOf(false) }
    var hasSignedOutThisSession by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val control = remember(context) { context.applicationContext.view1onControl() }
    val lifecycleSnapshot by control.lifecycleMonitor.state.collectAsStateWithLifecycle()

    LaunchedEffect(lifecycleSnapshot.currentPhase, currentUser?.uid) {
        if (currentUser != null && lifecycleSnapshot.currentPhase == AppLifecyclePhase.RESUMED) {
            control.sessionManager?.refreshTokenIfNeeded()
            control.offlineSyncManager.syncPendingQueue()
        }
    }

    if (currentUser == null || authFlowBusy) {
        AuthNavHost(
            authService = authService,
            allowAutoGoogleSignIn = !hasSignedOutThisSession,
            onAuthFlowBusyChanged = { authFlowBusy = it },
            onAuthSuccess = {
                hasSignedOutThisSession = false
                authFlowBusy = false
            }
        )
    } else {
        val uid = currentUser!!.uid
        val email = currentUser!!.email
        val rootScope = rememberCoroutineScope()
        key(uid) {
            AuthenticatedView1onApp(
                currentUserId = uid,
                currentUserEmail = email,
                darkThemeEnabled = darkThemeEnabled,
                onToggleDarkTheme = onToggleDarkTheme,
                themeMode = themeMode,
                onSelectThemeMode = onSelectThemeMode,
                pendingDeepLink = pendingDeepLink,
                onConsumeDeepLink = onConsumeDeepLink,
                onSignOut = {
                    hasSignedOutThisSession = true
                    authFlowBusy = false
                    rootScope.launch {
                        control.sessionManager?.markCurrentDeviceClosed()
                        control.vault.clearUserSessionSecrets()
                        authService.signOutCompletely(context)
                    }
                }
            )
        }
    }
}

private data class BottomNavItem(
    val label: String,
    val route: Any,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

@Composable
fun AuthenticatedView1onApp(
    currentUserId: String,
    currentUserEmail: String?,
    darkThemeEnabled: Boolean,
    onToggleDarkTheme: (Boolean) -> Unit,
    themeMode: ThemeMode = if (darkThemeEnabled) ThemeMode.DARK else ThemeMode.LIGHT,
    onSelectThemeMode: (ThemeMode) -> Unit = { onToggleDarkTheme(it != ThemeMode.LIGHT) },
    pendingDeepLink: AppDeepLinkTarget? = null,
    onConsumeDeepLink: () -> Unit = {},
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val control = remember(context) { context.applicationContext.view1onControl() }

    val mainViewModel: MainFeedViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val appControl = app.view1onControl()
                val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                val rtdb = runCatching { Firebase.database.reference }.getOrNull()
                MainFeedViewModel(
                    videoRepository = VideoRepository(db, rtdb),
                    userChannelRepository = UserChannelRepository(db, rtdb),
                    moderationRepository = ModerationMonetizationRepository(db),
                    channelInteractionRepository = ChannelInteractionRepository(db),
                    currentUserId = currentUserId,
                    offlineSyncManager = appControl.offlineSyncManager,
                    isOnlineProvider = { appControl.networkManager.status.value.isOnline }
                )
            }
        }
    )

    val adminMonetizationViewModel: AdminMonetizationViewModel = viewModel(
        key = "admin_$currentUserId",
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                AdminMonetizationViewModel(ModerationMonetizationRepository(db), currentUserId)
            }
        }
    )

    val platformSettings by mainViewModel.platformSettings.collectAsStateWithLifecycle()
    val adminAccess by mainViewModel.adminAccess.collectAsStateWithLifecycle()
    val adminAccessResolved by mainViewModel.adminAccessResolved.collectAsStateWithLifecycle()
    val statusMessage by mainViewModel.statusMessage.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val securityRepository = remember {
        val db = FirebaseFirestore.getInstance(context.applicationContext.getString(R.string.firestore_database_id))
        ModerationMonetizationRepository(db).securityRepository
    }
    val deviceTracker = remember(context) { DeviceSecurityTracker(context) }
    var registeredSessionId by remember(currentUserId) { mutableStateOf<String?>(null) }

    LaunchedEffect(currentUserId) {
        control.sessionManager?.registerOrHeartbeatCurrentDevice()
        control.sessionManager?.refreshTokenIfNeeded(force = false)
        control.offlineSyncManager.syncPendingQueue()
        control.errorReporter.uploadRecentCrashTelemetryIfSignedIn()
    }

    LaunchedEffect(currentUserId) {
        val mgr = control.sessionManager ?: return@LaunchedEffect
        mgr.observeCurrentDeviceRevoked(currentUserId).collect { isRevoked ->
            if (isRevoked) {
                snackbarHostState.showSnackbar("This device session was revoked remotely.")
                onSignOut()
            }
        }
    }

    LaunchedEffect(adminAccess.isMainOwner, adminAccess.isActiveAdmin, currentUserId) {
        if ((adminAccess.isMainOwner || adminAccess.isActiveAdmin) && registeredSessionId == null) {
            val snapshot = deviceTracker.captureSnapshot()
            adminMonetizationViewModel.currentDeviceSnapshot = snapshot
            securityRepository.registerAdminSessionAndLogin(adminAccess, snapshot)
                .onSuccess { sessionId ->
                    registeredSessionId = sessionId
                    adminMonetizationViewModel.currentSessionId = sessionId
                }
        }
    }

    LaunchedEffect(registeredSessionId, currentUserId, adminAccess.isMainOwner) {
        val activeSid = registeredSessionId ?: return@LaunchedEffect
        securityRepository.observeActiveSessionValidity(activeSid, currentUserId, adminAccess.isMainOwner)
            .collect { validity ->
                if (validity is SessionValidity.Revoked) {
                    snackbarHostState.showSnackbar(validity.reason)
                    onSignOut()
                }
            }
    }

    LaunchedEffect(statusMessage) {
        statusMessage?.let {
            snackbarHostState.showSnackbar(it)
            mainViewModel.clearStatusMessage()
        }
    }

    val performCleanSignOut: () -> Unit = {
        scope.launch {
            securityRepository.endCurrentSessionCleanly(registeredSessionId)
            control.sessionManager?.markCurrentDeviceClosed()
            onSignOut()
        }
    }

    if (!adminAccessResolved) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    if (adminAccess.hasAnyPanelAccess) {
        AdminPanelScreen(
            viewModel = adminMonetizationViewModel,
            adminAccess = adminAccess,
            platformSetting = platformSettings,
            initialTab = 0,
            onRefreshAdminAccess = { mainViewModel.bootstrapSession() },
            onLogout = performCleanSignOut
        )
        return
    }

    UserView1onScaffold(
        currentUserId = currentUserId,
        currentUserEmail = currentUserEmail,
        darkThemeEnabled = darkThemeEnabled,
        onToggleDarkTheme = onToggleDarkTheme,
        themeMode = themeMode,
        onSelectThemeMode = onSelectThemeMode,
        pendingDeepLink = pendingDeepLink,
        onConsumeDeepLink = onConsumeDeepLink,
        mainViewModel = mainViewModel,
        adminMonetizationViewModel = adminMonetizationViewModel,
        securityRepository = securityRepository,
        adminAccess = adminAccess,
        platformSettings = platformSettings,
        snackbarHostState = snackbarHostState,
        performCleanSignOut = performCleanSignOut,
        onSignOut = onSignOut
    )
}

@Composable
private fun UserView1onScaffold(
    currentUserId: String,
    currentUserEmail: String?,
    darkThemeEnabled: Boolean,
    onToggleDarkTheme: (Boolean) -> Unit,
    themeMode: ThemeMode,
    onSelectThemeMode: (ThemeMode) -> Unit,
    pendingDeepLink: AppDeepLinkTarget?,
    onConsumeDeepLink: () -> Unit,
    mainViewModel: MainFeedViewModel,
    adminMonetizationViewModel: AdminMonetizationViewModel,
    securityRepository: com.example.data.repository.AdminSecurityRepository,
    adminAccess: com.example.data.model.AdminAccessStatus,
    platformSettings: com.example.data.model.PlatformSetting,
    snackbarHostState: SnackbarHostState,
    performCleanSignOut: () -> Unit,
    onSignOut: () -> Unit
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDest = backStackEntry?.destination
    val scaffoldContext = LocalContext.current
    val scope = rememberCoroutineScope()
    val control = remember(scaffoldContext) { scaffoldContext.applicationContext.view1onControl() }

    val networkState by control.networkManager.status.collectAsStateWithLifecycle()
    val syncStatus by control.offlineSyncManager.syncStatus.collectAsStateWithLifecycle()
    val lifecycleSnapshot by control.lifecycleMonitor.state.collectAsStateWithLifecycle()
    val preservedState by control.vault.preservedState.collectAsStateWithLifecycle()
    val crashRecords by control.errorReporter.crashHistory.collectAsStateWithLifecycle()
    val activeErrorBanner by control.errorReporter.activeErrorBanner.collectAsStateWithLifecycle()
    val conflictLogs by control.offlineSyncManager.conflictLogs.collectAsStateWithLifecycle()
    val sessionHealth by (control.sessionManager?.sessionHealth
        ?: MutableStateFlow<SessionHealthState>(SessionHealthState.Unauthenticated)).collectAsStateWithLifecycle()
    val deviceSessionsFlow = remember(currentUserId) {
        control.sessionManager?.observeUserDeviceSessions(currentUserId)
    }
    val deviceSessions by (deviceSessionsFlow ?: MutableStateFlow(emptyList()))
        .collectAsStateWithLifecycle(initialValue = emptyList())

    var hasNotificationPermission by remember {
        mutableStateOf(control.notificationController.hasNotificationPermission())
    }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotificationPermission = granted || control.notificationController.hasNotificationPermission()
        scope.launch {
            snackbarHostState.showSnackbar(
                if (granted) "Push & background alerts enabled." else "Notifications permission denied. You can enable it later in Settings."
            )
        }
    }
    val requestNotificationPermission: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            hasNotificationPermission = control.notificationController.hasNotificationPermission()
        }
    }

    LaunchedEffect(pendingDeepLink) {
        val link = pendingDeepLink ?: return@LaunchedEffect
        when (link) {
            is AppDeepLinkTarget.Watch -> navController.navigate(WatchRoute(link.videoId))
            is AppDeepLinkTarget.Channel -> navController.navigate(CreatorChannelRoute(link.channelUid))
            AppDeepLinkTarget.Notifications -> navController.navigate(NotificationsRoute)
            AppDeepLinkTarget.Shorts -> navController.navigate(ShortsRoute) {
                popUpTo(HomeRoute) { saveState = true }
                launchSingleTop = true
            }
        }
        onConsumeDeepLink()
    }

    val uploadViewModel: UploadViewModel = viewModel(
        key = "upload_$currentUserId",
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                val rtdb = runCatching { Firebase.database.reference }.getOrNull()
                UploadViewModel(
                    videoRepository = VideoRepository(db, rtdb),
                    cloudinaryUploader = CloudinaryUploader(),
                    firebaseStorageUploader = FirebaseStorageUploader(),
                    channelInteractionRepository = ChannelInteractionRepository(db)
                )
            }
        }
    )

    var showUploadSheet by remember { mutableStateOf(false) }
    var uploadSheetPermissionError by remember { mutableStateOf<String?>(null) }
    var pendingCaptureUri by remember { mutableStateOf<Uri?>(null) }
    var pendingCaptureIsVideo by remember { mutableStateOf(false) }

    val takePhotoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val captured = pendingCaptureUri
        if (success && captured != null) {
            showUploadSheet = false
            navController.navigate(UploadRoute(initialMediaUri = captured.toString(), initialIsVideo = false))
        }
    }

    val captureVideoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CaptureVideo()
    ) { success ->
        val recorded = pendingCaptureUri
        if (success && recorded != null) {
            showUploadSheet = false
            navController.navigate(UploadRoute(initialMediaUri = recorded.toString(), initialIsVideo = true))
        }
    }

    val pickImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            showUploadSheet = false
            navController.navigate(UploadRoute(initialMediaUri = uri.toString(), initialIsVideo = false))
        }
    }

    val pickVideoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            showUploadSheet = false
            navController.navigate(UploadRoute(initialMediaUri = uri.toString(), initialIsVideo = true))
        }
    }

    val launchCameraMode: (Boolean) -> Unit = { isVideo ->
        uploadSheetPermissionError = null
        val uri = createGlobalUploadTempUri(scaffoldContext, isVideo)
        pendingCaptureUri = uri
        if (isVideo) {
            captureVideoLauncher.launch(uri)
        } else {
            takePhotoLauncher.launch(uri)
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            launchCameraMode(pendingCaptureIsVideo)
        } else {
            uploadSheetPermissionError = "Camera access denied. Allow camera permission in settings or select from Gallery."
        }
    }

    val requestGlobalCamera: (Boolean) -> Unit = { isVideo ->
        pendingCaptureIsVideo = isVideo
        val hasPerm = ContextCompat.checkSelfPermission(
            scaffoldContext,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (hasPerm) {
            launchCameraMode(isVideo)
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    val feedState by mainViewModel.feedState.collectAsStateWithLifecycle()
    val filteredFeed by mainViewModel.filteredFeed.collectAsStateWithLifecycle()
    val homeFeedItems by mainViewModel.homeFeedItems.collectAsStateWithLifecycle()
    val shortsVideos by mainViewModel.shortsVideos.collectAsStateWithLifecycle()
    val selectedCategory by mainViewModel.selectedCategory.collectAsStateWithLifecycle()
    val isRefreshing by mainViewModel.isRefreshing.collectAsStateWithLifecycle()
    val myProfile by mainViewModel.myProfile.collectAsStateWithLifecycle()
    val myChannel by mainViewModel.myChannel.collectAsStateWithLifecycle()
    val myVideos by mainViewModel.myVideos.collectAsStateWithLifecycle()
    val activeChannels by mainViewModel.activeChannels.collectAsStateWithLifecycle()
    val subscriptions by mainViewModel.subscriptions.collectAsStateWithLifecycle()
    val notifications by mainViewModel.notifications.collectAsStateWithLifecycle()
    val activeCategories by mainViewModel.activeCategories.collectAsStateWithLifecycle()
    val activeFaqs by mainViewModel.activeFaqs.collectAsStateWithLifecycle()

    var initialNotifLoaded by remember(currentUserId) { mutableStateOf(false) }
    LaunchedEffect(notifications) {
        control.notificationController.dispatchUnseenRealtimeNotifications(
            items = notifications,
            isInitialLoad = !initialNotifLoaded
        )
        initialNotifLoaded = true
    }

    LaunchedEffect(currentDest?.route, selectedCategory) {
        val routeLabel = currentDest?.route?.substringAfterLast(".")?.substringBefore("/") ?: "HomeRoute"
        control.offlineSyncManager.preserveNavigationState(routeLabel, selectedCategory)
    }

    val allPublicVideos = (feedState as? FeedUiState.Success)?.videos.orEmpty()
    val subscribedIds = remember(subscriptions) { subscriptions.map { it.creatorUid }.toSet() }
    val savedIds = myProfile?.savedVideoIds.orEmpty()
    val unreadNotifications = notifications.count { !it.isRead }

    val navItems = remember {
        listOf(
            BottomNavItem("Home", HomeRoute, Icons.Rounded.Home, Icons.Outlined.Home, "nav_home_button"),
            BottomNavItem("Shorts", ShortsRoute, Icons.Rounded.Bolt, Icons.Outlined.Bolt, "nav_shorts_button"),
            BottomNavItem("Create", UploadRoute(), Icons.Rounded.Add, Icons.Rounded.Add, "nav_upload_button"),
            BottomNavItem("Subscriptions", SubscriptionsRoute, Icons.Rounded.Subscriptions, Icons.Outlined.Subscriptions, "nav_subscriptions_button"),
            BottomNavItem("You", ProfileRoute, Icons.Rounded.AccountCircle, Icons.Outlined.AccountCircle, "nav_profile_button")
        )
    }

    val isTopLevelTab = currentDest?.hasRoute(HomeRoute::class) == true ||
        currentDest?.hasRoute(ShortsRoute::class) == true ||
        currentDest?.hasRoute(SubscriptionsRoute::class) == true ||
        currentDest?.hasRoute(ProfileRoute::class) == true

    val showHomeTopBar = currentDest?.hasRoute(HomeRoute::class) == true ||
        currentDest?.hasRoute(SubscriptionsRoute::class) == true ||
        currentDest?.hasRoute(ProfileRoute::class) == true

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            floatingActionButton = {
                if (isTopLevelTab && currentDest?.hasRoute(ShortsRoute::class) != true) {
                    FloatingNeonUploadButton(
                        onClick = {
                            uploadSheetPermissionError = null
                            showUploadSheet = true
                        }
                    )
                }
            },
            topBar = {
                if (showHomeTopBar) {
                    View1onHomeTopBar(
                        unreadNotifications = unreadNotifications,
                        avatarUrl = myProfile?.photoUrl ?: myChannel?.avatarUrl,
                        displayName = myProfile?.displayName ?: "V",
                        onSearchClick = { navController.navigate(SearchRoute) },
                        onNotificationsClick = { navController.navigate(NotificationsRoute) },
                        onProfileClick = { navController.navigate(ProfileRoute) }
                    )
                }
            },
            bottomBar = {
                if (isTopLevelTab && !useRail) {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        navItems.forEach { item ->
                            val selected = when (item.route) {
                                HomeRoute -> currentDest?.hasRoute(HomeRoute::class) == true
                                ShortsRoute -> currentDest?.hasRoute(ShortsRoute::class) == true
                                SubscriptionsRoute -> currentDest?.hasRoute(SubscriptionsRoute::class) == true
                                ProfileRoute -> currentDest?.hasRoute(ProfileRoute::class) == true
                                else -> false
                            }
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    if (item.route is UploadRoute) {
                                        uploadSheetPermissionError = null
                                        showUploadSheet = true
                                    } else {
                                        navController.navigate(item.route) {
                                            popUpTo(HomeRoute) { saveState = true }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    }
                                },
                                icon = {
                                    if (item.route is UploadRoute) {
                                        Box(
                                            modifier = Modifier
                                                .size(width = 40.dp, height = 28.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(
                                                    Brush.linearGradient(
                                                        listOf(
                                                            MaterialTheme.colorScheme.primary,
                                                            MaterialTheme.colorScheme.primaryContainer
                                                        )
                                                    )
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = item.selectedIcon,
                                                contentDescription = item.label,
                                                tint = Color.White,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    } else {
                                        Icon(
                                            imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                            contentDescription = item.label
                                        )
                                    }
                                },
                                label = { Text(item.label, maxLines = 1) },
                                modifier = Modifier.testTag(item.testTag)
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
            ) {
                if (platformSettings.maintenanceMode && !adminAccess.isAdmin) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "VIEW1ON Maintenance Mode is active — uploads and changes are temporarily paused.",
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    }
                }
                ConnectionAndSyncBanner(
                    networkState = networkState,
                    syncStatus = syncStatus,
                    sessionHealth = sessionHealth,
                    activeErrorBanner = activeErrorBanner,
                    onSyncNow = { scope.launch { control.offlineSyncManager.syncPendingQueue() } },
                    onRetryNetwork = {
                        control.networkManager.updateNetworkState()
                        scope.launch { control.networkManager.recoverFirebaseConnection() }
                    },
                    onDismissError = { control.errorReporter.dismissBanner() },
                    onReauthenticate = performCleanSignOut
                )
                Row(
                    modifier = Modifier.weight(1f)
                ) {
                if (isTopLevelTab && useRail) {
                    NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                        navItems.forEach { item ->
                            val selected = when (item.route) {
                                HomeRoute -> currentDest?.hasRoute(HomeRoute::class) == true
                                ShortsRoute -> currentDest?.hasRoute(ShortsRoute::class) == true
                                SubscriptionsRoute -> currentDest?.hasRoute(SubscriptionsRoute::class) == true
                                ProfileRoute -> currentDest?.hasRoute(ProfileRoute::class) == true
                                else -> false
                            }
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    if (item.route is UploadRoute) {
                                        uploadSheetPermissionError = null
                                        showUploadSheet = true
                                    } else {
                                        navController.navigate(item.route) {
                                            popUpTo(HomeRoute) { saveState = true }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    }
                                },
                                icon = {
                                    if (item.route is UploadRoute) {
                                        Box(
                                            modifier = Modifier
                                                .size(36.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(MaterialTheme.colorScheme.primary),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = item.selectedIcon,
                                                contentDescription = item.label,
                                                tint = Color.White,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    } else {
                                        Icon(
                                            imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                            contentDescription = item.label
                                        )
                                    }
                                },
                                label = { Text(item.label) },
                                modifier = Modifier.testTag(item.testTag)
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = HomeRoute,
                    enterTransition = { fadeIn(tween(220)) + slideInHorizontally(tween(240)) { it / 14 } },
                    exitTransition = { fadeOut(tween(180)) },
                    popEnterTransition = { fadeIn(tween(220)) + slideInHorizontally(tween(240)) { -it / 14 } },
                    popExitTransition = { fadeOut(tween(180)) },
                    modifier = Modifier.weight(1f)
                ) {
                    composable<HomeRoute> {
                        HomeScreen(
                            feedState = feedState,
                            filteredVideos = filteredFeed,
                            selectedCategory = selectedCategory,
                            isRefreshing = isRefreshing,
                            platformSetting = platformSettings,
                            currentUserId = currentUserId,
                            savedVideoIds = savedIds,
                            onSelectCategory = mainViewModel::selectCategory,
                            onRefresh = mainViewModel::refresh,
                            onLoadMore = mainViewModel::loadMore,
                            onVideoClick = { videoId -> navController.navigate(WatchRoute(videoId)) },
                            onCreatorClick = { uid -> navController.navigate(CreatorChannelRoute(uid)) },
                            onUploadClick = {
                                uploadSheetPermissionError = null
                                showUploadSheet = true
                            },
                            onSaveVideo = mainViewModel::toggleSaveVideo,
                            onDeleteVideo = mainViewModel::deleteVideo,
                            onReportVideo = { video, reason, details ->
                                mainViewModel.submitReport("video", video.id, video.id, reason, details)
                            },
                            homeFeedItems = homeFeedItems,
                            observeIsPostLiked = mainViewModel::observeIsPostLiked,
                            onTogglePostLike = mainViewModel::togglePostLike,
                            observePostComments = mainViewModel::observePostComments,
                            onAddPostComment = mainViewModel::addPostComment,
                            onDeletePostComment = mainViewModel::deletePostComment,
                            onDeletePost = mainViewModel::deleteChannelPost,
                            isNetworkOnline = networkState.isOnline,
                            initialScrollIndex = mainViewModel.homeScrollIndex,
                            initialScrollOffset = mainViewModel.homeScrollOffset,
                            onSaveScrollPosition = mainViewModel::saveHomeScrollPosition,
                            onEditVideoDetails = { video, title, desc, cat, vis ->
                                mainViewModel.updateVideoDetails(video.id, title, desc, cat, vis)
                            }
                        )
                    }

                    composable<ShortsRoute> {
                        ShortsScreen(
                            shorts = shortsVideos,
                            currentUserId = currentUserId,
                            subscribedChannelIds = subscribedIds,
                            observeUserReaction = mainViewModel::observeVideoReaction,
                            onWatchProgress = mainViewModel::onShortWatchProgress,
                            onToggleLike = mainViewModel::toggleVideoLike,
                            onShareCompleted = { vid -> mainViewModel.recordVerifiedShare(vid, "shorts_share") },
                            onOpenWatchComments = { videoId -> navController.navigate(WatchRoute(videoId)) },
                            onCreatorClick = { uid -> navController.navigate(CreatorChannelRoute(uid)) },
                            onToggleSubscribe = mainViewModel::toggleSubscribe,
                            onReportShort = { video, reason, details ->
                                mainViewModel.submitReport("video", video.id, video.id, reason, details)
                            },
                            onUploadShort = { navController.navigate(UploadRoute(initialIsVideo = true)) }
                        )
                    }

                    composable<UploadRoute> { entry ->
                        val args = entry.toRoute<UploadRoute>()
                        UploadScreen(
                            viewModel = uploadViewModel,
                            myChannel = myChannel,
                            currentUserId = currentUserId,
                            publicUserId = myChannel?.resolvedUsername ?: myProfile?.username,
                            uploadsEnabled = platformSettings.uploadsEnabled && !platformSettings.maintenanceMode,
                            dynamicCategories = activeCategories,
                            initialMediaUri = args.initialMediaUri,
                            initialMediaKind = if (args.initialMediaUri != null) {
                                if (args.initialIsVideo) UploadMediaKind.VIDEO else UploadMediaKind.IMAGE
                            } else {
                                null
                            },
                            onBack = { navController.popBackStack() },
                            onWatchUploadedVideo = { videoId ->
                                navController.navigate(WatchRoute(videoId)) {
                                    popUpTo<UploadRoute> { inclusive = true }
                                }
                            },
                            onPostPublished = {
                                navController.navigate(HomeRoute) {
                                    popUpTo(HomeRoute) { inclusive = true }
                                }
                            },
                            onCreateChannelClick = { navController.navigate(CreateChannelRoute) },
                            onOpenVideoEditor = { uri ->
                                navController.navigate(VideoEditorRoute(initialVideoUri = uri))
                            }
                        )
                    }

                    composable<VideoEditorRoute> { entry ->
                        val args = entry.toRoute<VideoEditorRoute>()
                        val editorVm: VideoEditorViewModel = viewModel(
                            key = "video_editor_${currentUserId}",
                            factory = viewModelFactory {
                                initializer {
                                    val app = checkNotNull(this[APPLICATION_KEY])
                                    val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                                    val rtdb = runCatching { Firebase.database.reference }.getOrNull()
                                    VideoEditorViewModel(
                                        videoRepository = VideoRepository(db, rtdb),
                                        firebaseStorageUploader = FirebaseStorageUploader(),
                                        cloudinaryUploader = CloudinaryUploader()
                                    )
                                }
                            }
                        )
                        VideoEditorScreen(
                            viewModel = editorVm,
                            myChannel = myChannel,
                            currentUserId = currentUserId,
                            publicUserId = myChannel?.resolvedUsername ?: myProfile?.username,
                            uploadsEnabled = platformSettings.uploadsEnabled && !platformSettings.maintenanceMode,
                            initialVideoUri = args.initialVideoUri,
                            onBack = { navController.popBackStack() },
                            onPublishedWatchVideo = { videoId ->
                                navController.navigate(WatchRoute(videoId)) {
                                    popUpTo<VideoEditorRoute> { inclusive = true }
                                }
                            }
                        )
                    }

                    composable<SubscriptionsRoute> {
                        SubscriptionsScreen(
                            subscriptions = subscriptions,
                            allVideos = allPublicVideos,
                            onVideoClick = { videoId -> navController.navigate(WatchRoute(videoId)) },
                            onCreatorClick = { uid -> navController.navigate(CreatorChannelRoute(uid)) }
                        )
                    }

                    composable<ProfileRoute> {
                        val savedVideos = remember(allPublicVideos, savedIds) {
                            allPublicVideos.filter { savedIds.contains(it.id) }
                        }
                        ProfileScreen(
                            profile = myProfile,
                            channel = myChannel,
                            myVideos = myVideos,
                            savedVideos = savedVideos,
                            adminAccess = adminAccess,
                            onOpenChannel = { uid ->
                                if (uid.isBlank() || (uid == currentUserId && myChannel == null)) {
                                    navController.navigate(CreateChannelRoute)
                                } else {
                                    navController.navigate(CreatorChannelRoute(uid))
                                }
                            },
                            onOpenEditProfile = { navController.navigate(EditProfileRoute) },
                            onOpenSettings = { navController.navigate(SettingsRoute) },
                            onOpenMonetization = { navController.navigate(MonetizationRoute) },
                            onOpenAdminPanel = { tab -> navController.navigate(AdminPanelRoute(tab)) },
                            onVideoClick = { videoId -> navController.navigate(WatchRoute(videoId)) },
                            onSignOut = performCleanSignOut,
                            onOpenCreateChannel = { navController.navigate(CreateChannelRoute) },
                            onOpenEditChannel = { navController.navigate(EditChannelRoute) },
                            savedVideoIds = savedIds,
                            onSaveVideo = mainViewModel::toggleSaveVideo,
                            onEditVideoDetails = { video, title, desc, cat, vis ->
                                mainViewModel.updateVideoDetails(video.id, title, desc, cat, vis)
                            },
                            onDeleteVideo = mainViewModel::deleteVideo,
                            onReportVideo = { video, reason, details ->
                                mainViewModel.submitReport("video", video.id, video.id, reason, details)
                            }
                        )
                    }

                    composable<WatchRoute> { entry ->
                        val args = entry.toRoute<WatchRoute>()
                        val watchVm: WatchViewModel = viewModel(
                            key = "watch_${currentUserId}_${args.videoId}",
                            factory = viewModelFactory {
                                initializer {
                                    val app = checkNotNull(this[APPLICATION_KEY])
                                    val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                                    val rtdb = runCatching { Firebase.database.reference }.getOrNull()
                                    WatchViewModel(
                                        videoRepository = VideoRepository(db, rtdb),
                                        userChannelRepository = UserChannelRepository(db, rtdb),
                                        moderationRepository = ModerationMonetizationRepository(db),
                                        currentUserId = currentUserId,
                                        videoId = args.videoId
                                    )
                                }
                            }
                        )
                        val watchState by watchVm.watchState.collectAsStateWithLifecycle()
                        val currentOwnerUid = (watchState as? com.example.ui.viewmodel.WatchUiState.Ready)?.video?.ownerUid
                        val hasPreviousWatch = navController.previousBackStackEntry?.destination?.hasRoute(WatchRoute::class) == true
                        val previousFeedVideo = remember(args.videoId, allPublicVideos) {
                            val idx = allPublicVideos.indexOfFirst { it.id == args.videoId }
                            if (idx > 0) allPublicVideos[idx - 1]
                            else allPublicVideos.lastOrNull { it.id != args.videoId }
                        }
                        WatchScreen(
                            viewModel = watchVm,
                            currentUserId = currentUserId,
                            actorName = myProfile?.displayName ?: "VIEW1ON User",
                            actorAvatarUrl = myProfile?.photoUrl,
                            isSubscribed = currentOwnerUid != null && subscribedIds.contains(currentOwnerUid),
                            isSaved = savedIds.contains(args.videoId),
                            relatedVideos = allPublicVideos,
                            onBack = { navController.popBackStack() },
                            onCreatorClick = { uid -> navController.navigate(CreatorChannelRoute(uid)) },
                            onRelatedVideoClick = { videoId -> navController.navigate(WatchRoute(videoId)) },
                            onToggleSubscribe = mainViewModel::toggleSubscribe,
                            onToggleSave = mainViewModel::toggleSaveVideo,
                            onPreviousVideoClick = when {
                                hasPreviousWatch -> { { navController.popBackStack() } }
                                previousFeedVideo != null -> { { navController.navigate(WatchRoute(previousFeedVideo.id)) } }
                                else -> null
                            }
                        )
                    }

                    composable<SearchRoute> {
                        SearchScreen(
                            allVideos = allPublicVideos,
                            allChannels = activeChannels,
                            recentSearches = myProfile?.recentSearches.orEmpty(),
                            onBack = { navController.popBackStack() },
                            onSearchExecuted = mainViewModel::addSearchHistory,
                            onClearHistory = mainViewModel::clearSearchHistory,
                            onVideoClick = { videoId -> navController.navigate(WatchRoute(videoId)) },
                            onCreatorClick = { uid -> navController.navigate(CreatorChannelRoute(uid)) }
                        )
                    }

                    composable<NotificationsRoute> {
                        NotificationsScreen(
                            notifications = notifications,
                            onBack = { navController.popBackStack() },
                            onNotificationClick = { item ->
                                mainViewModel.markNotificationRead(item.id)
                                when {
                                    !item.targetVideoId.isNullOrBlank() ->
                                        navController.navigate(WatchRoute(item.targetVideoId))
                                    !item.targetChannelUid.isNullOrBlank() ->
                                        navController.navigate(CreatorChannelRoute(item.targetChannelUid))
                                }
                            },
                            onDeleteNotification = mainViewModel::deleteNotification,
                            hasNotificationPermission = hasNotificationPermission,
                            onRequestNotificationPermission = requestNotificationPermission,
                            onMarkAllRead = mainViewModel::markAllNotificationsRead
                        )
                    }

                    composable<CreatorChannelRoute> { entry ->
                        val args = entry.toRoute<CreatorChannelRoute>()
                        val channelObj = remember(args.channelUid, myChannel, activeChannels) {
                            if (args.channelUid == currentUserId) myChannel
                            else activeChannels.firstOrNull { it.resolvedOwnerUid == args.channelUid }
                        }
                        val channelVideos = remember(args.channelUid, myVideos, allPublicVideos) {
                            if (args.channelUid == currentUserId) myVideos
                            else allPublicVideos.filter { it.ownerUid == args.channelUid }
                        }
                        val followersFlow = remember(args.channelUid) {
                            mainViewModel.observeChannelFollowers(args.channelUid)
                        }
                        val postsFlow = remember(args.channelUid) {
                            mainViewModel.observeChannelPosts(args.channelUid)
                        }
                        val followers by followersFlow.collectAsStateWithLifecycle(initialValue = emptyList())
                        val posts by postsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
                        val channelContext = LocalContext.current
                        CreatorChannelScreen(
                            channel = channelObj,
                            videos = channelVideos,
                            followers = followers,
                            currentUserId = currentUserId,
                            isSubscribed = subscribedIds.contains(args.channelUid),
                            onBack = { navController.popBackStack() },
                            onToggleSubscribe = mainViewModel::toggleSubscribe,
                            onEditProfile = {
                                when {
                                    args.channelUid == currentUserId && myChannel == null ->
                                        navController.navigate(CreateChannelRoute)
                                    args.channelUid == currentUserId ->
                                        navController.navigate(EditChannelRoute)
                                    else -> navController.navigate(EditProfileRoute)
                                }
                            },
                            onVideoClick = { videoId -> navController.navigate(WatchRoute(videoId)) },
                            posts = posts,
                            isCloudinaryConfigured = mainViewModel.isCloudinaryConfigured(),
                            onUploadPostImage = { uri, onProgress ->
                                mainViewModel.uploadChannelImage(channelContext, uri, onProgress)
                            },
                            onCreatePost = mainViewModel::createChannelPost,
                            onDeletePost = mainViewModel::deleteChannelPost,
                            observeIsPostLiked = mainViewModel::observeIsPostLiked,
                            onTogglePostLike = mainViewModel::togglePostLike,
                            observePostComments = mainViewModel::observePostComments,
                            onAddPostComment = mainViewModel::addPostComment,
                            onDeletePostComment = mainViewModel::deletePostComment,
                            onToggleVideoLike = mainViewModel::toggleVideoLike,
                            onUploadClick = { navController.navigate(UploadRoute()) }
                        )
                    }

                    composable<CreateChannelRoute> {
                        val channelContext = LocalContext.current
                        CreateEditChannelScreen(
                            existingChannel = myChannel,
                            isEditMode = false,
                            dynamicCategories = activeCategories,
                            isCloudinaryConfigured = mainViewModel.isCloudinaryConfigured(),
                            onUploadImage = { uri, onProgress ->
                                mainViewModel.uploadChannelImage(channelContext, uri, onProgress)
                            },
                            onCheckUsernameAvailable = mainViewModel::checkHandleAvailability,
                            onSubmitChannel = { name, username, profilePhoto, coverPhoto, desc, cat ->
                                mainViewModel.createChannel(
                                    channelName = name,
                                    rawUsername = username,
                                    profilePhotoUrl = profilePhoto,
                                    coverPhotoUrl = coverPhoto,
                                    description = desc,
                                    category = cat
                                )
                            },
                            onBack = { navController.popBackStack() },
                            onCompleted = { channelUid ->
                                navController.navigate(CreatorChannelRoute(channelUid)) {
                                    popUpTo(CreateChannelRoute) { inclusive = true }
                                }
                            }
                        )
                    }

                    composable<EditChannelRoute> {
                        val channelContext = LocalContext.current
                        CreateEditChannelScreen(
                            existingChannel = myChannel,
                            isEditMode = true,
                            dynamicCategories = activeCategories,
                            isCloudinaryConfigured = mainViewModel.isCloudinaryConfigured(),
                            onUploadImage = { uri, onProgress ->
                                mainViewModel.uploadChannelImage(channelContext, uri, onProgress)
                            },
                            onCheckUsernameAvailable = mainViewModel::checkHandleAvailability,
                            onSubmitChannel = { name, username, profilePhoto, coverPhoto, desc, cat ->
                                mainViewModel.updateChannel(
                                    channelName = name,
                                    rawUsername = username,
                                    profilePhotoUrl = profilePhoto,
                                    coverPhotoUrl = coverPhoto,
                                    description = desc,
                                    category = cat
                                )
                            },
                            onBack = { navController.popBackStack() },
                            onCompleted = { navController.popBackStack() }
                        )
                    }

                    composable<EditProfileRoute> {
                        EditProfileScreen(
                            profile = myProfile,
                            channel = myChannel,
                            onBack = { navController.popBackStack() },
                            onSave = { dName, uName, bio, cName, handle, cDesc ->
                                mainViewModel.updateProfileAndChannel(
                                    displayName = dName,
                                    username = uName,
                                    bio = bio,
                                    channelName = cName,
                                    handle = handle,
                                    channelDescription = cDesc,
                                    onComplete = { navController.popBackStack() }
                                )
                            }
                        )
                    }

                    composable<SettingsRoute> {
                        val firebaseUser = remember(currentUserId) { runCatching { Firebase.auth.currentUser }.getOrNull() }
                        val mfaCount = remember(firebaseUser) {
                            runCatching { firebaseUser?.multiFactor?.enrolledFactors?.size ?: 0 }.getOrDefault(0)
                        }
                        SettingsScreen(
                            email = currentUserEmail,
                            darkThemeEnabled = darkThemeEnabled,
                            onToggleDarkTheme = onToggleDarkTheme,
                            onBack = { navController.popBackStack() },
                            onSignOut = performCleanSignOut,
                            platformSetting = platformSettings,
                            faqs = activeFaqs,
                            isEmailVerified = firebaseUser?.isEmailVerified ?: false,
                            enrolledMfaFactors = mfaCount,
                            onSendVerificationEmail = { onDone ->
                                scope.launch {
                                    securityRepository.sendEmailVerification()
                                        .onSuccess { onDone("Verification email sent. Check your inbox.") }
                                        .onFailure { err -> onDone(err.message ?: "Unable to send verification email.") }
                                }
                            },
                            onRefreshVerificationStatus = { onDone ->
                                scope.launch {
                                    val verified = securityRepository.reloadEmailVerificationStatus().getOrDefault(false)
                                    onDone(verified)
                                }
                            },
                            onSendPasswordResetEmail = { onDone ->
                                val targetEmail = currentUserEmail?.trim().orEmpty()
                                if (targetEmail.isBlank()) {
                                    onDone("No email address linked to this account.")
                                } else {
                                    scope.launch {
                                        runCatching { Firebase.auth.sendPasswordResetEmail(targetEmail).await() }
                                            .onSuccess { onDone("Password reset link sent to $targetEmail.") }
                                            .onFailure { err -> onDone(err.message ?: "Unable to send password reset email.") }
                                    }
                                }
                            },
                            onRevokeAllSessions = { onDone ->
                                scope.launch {
                                    onDone("Revoking active sessions across all devices...")
                                    control.sessionManager?.revokeAllOtherDevices(currentUserId)
                                    securityRepository.revokeMyRefreshTokensOnServer()
                                    performCleanSignOut()
                                }
                            },
                            onSubmitCategorizedTicket = { category, subject, msg, onDone ->
                                adminMonetizationViewModel.submitSupportTicket(
                                    userName = myProfile?.displayName ?: currentUserEmail ?: "VIEW1ON User",
                                    subject = subject,
                                    messageText = msg,
                                    ticketCategory = category,
                                    onSuccess = onDone
                                )
                            },
                            onConfirmDeleteAccount = { onErr ->
                                mainViewModel.deleteAccount(
                                    onComplete = onSignOut,
                                    onError = onErr
                                )
                            },
                            themeMode = themeMode,
                            onSelectThemeMode = onSelectThemeMode,
                            controlCardContent = {
                                AppControlAndLifecycleCard(
                                    lifecycleSnapshot = lifecycleSnapshot,
                                    networkState = networkState,
                                    syncStatus = syncStatus,
                                    preservedState = preservedState,
                                    deviceSessions = deviceSessions,
                                    currentDeviceId = control.sessionManager?.currentDeviceId.orEmpty(),
                                    crashRecords = crashRecords,
                                    conflictLogs = conflictLogs,
                                    hasNotificationPermission = hasNotificationPermission,
                                    onSyncNow = {
                                        scope.launch {
                                            val synced = control.offlineSyncManager.syncPendingQueue()
                                            snackbarHostState.showSnackbar("Offline sync finished ($synced updated).")
                                        }
                                    },
                                    onRefreshToken = {
                                        scope.launch {
                                            val res = control.sessionManager?.refreshTokenIfNeeded(force = true)
                                            snackbarHostState.showSnackbar(
                                                if (res?.isSuccess == true) "Session token refreshed securely." else "Unable to refresh token right now."
                                            )
                                        }
                                    },
                                    onRevokeDevice = { targetId ->
                                        scope.launch {
                                            control.sessionManager?.revokeDeviceSession(currentUserId, targetId)
                                            snackbarHostState.showSnackbar("Device session revoked.")
                                        }
                                    },
                                    onRevokeOtherDevices = {
                                        scope.launch {
                                            val count = control.sessionManager?.revokeAllOtherDevices(currentUserId)?.getOrDefault(0) ?: 0
                                            snackbarHostState.showSnackbar("Revoked $count other device session(s).")
                                        }
                                    },
                                    onRequestNotificationPermission = requestNotificationPermission,
                                    onClearCrashHistory = {
                                        control.errorReporter.clearHistory()
                                        scope.launch { snackbarHostState.showSnackbar("Diagnostic history cleared.") }
                                    },
                                    onUploadCrashTelemetry = {
                                        scope.launch {
                                            val uploaded = control.errorReporter.uploadRecentCrashTelemetryIfSignedIn().getOrDefault(0)
                                            snackbarHostState.showSnackbar("Uploaded $uploaded sanitized diagnostic report(s).")
                                        }
                                    }
                                )
                            }
                        )
                    }

                    composable<MonetizationRoute> {
                        MonetizationScreen(
                            viewModel = adminMonetizationViewModel,
                            channel = myChannel,
                            platformSetting = platformSettings,
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable<AdminPanelRoute> { entry ->
                        val args = entry.toRoute<AdminPanelRoute>()
                        AdminPanelScreen(
                            viewModel = adminMonetizationViewModel,
                            adminAccess = adminAccess,
                            platformSetting = platformSettings,
                            initialTab = args.initialTab,
                            onRefreshAdminAccess = { mainViewModel.bootstrapSession() },
                            onLogout = performCleanSignOut
                        )
                    }
                }
            }
            }
        }
    }

    if (showUploadSheet) {
        MediaUploadOptionsBottomSheet(
            permissionMessage = uploadSheetPermissionError,
            onDismiss = { showUploadSheet = false },
            onCameraPhoto = { requestGlobalCamera(false) },
            onGalleryImage = {
                pickImageLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            },
            onSelectVideo = {
                pickVideoLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                )
            },
            onRecordVideo = { requestGlobalCamera(true) },
            onOpenVideoEditor = {
                showUploadSheet = false
                navController.navigate(VideoEditorRoute())
            }
        )
    }
}

private fun createGlobalUploadTempUri(context: Context, isVideo: Boolean): Uri {
    val ext = if (isVideo) "mp4" else "jpg"
    val prefix = if (isVideo) "view1on_cap_vid_" else "view1on_cap_img_"
    val file = File(context.cacheDir, "$prefix${System.currentTimeMillis()}.$ext")
    return FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        file
    )
}
