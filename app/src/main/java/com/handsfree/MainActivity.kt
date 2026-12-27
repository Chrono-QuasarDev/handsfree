package com.handsfree

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.ContactsContract
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.handsfree.core.engine.FlowParseResult
import com.handsfree.core.engine.FsmParseResult
import com.handsfree.data.AppPreferences
import com.handsfree.data.CatalogFlow
import com.handsfree.data.CsvExporter
import com.handsfree.data.FlowCatalog
import com.handsfree.data.FlowKind
import com.handsfree.data.HandsfreeRepository
import com.handsfree.data.HistoryEntry
import com.handsfree.data.ThemeMode
import com.handsfree.data.UserPrefs
import com.handsfree.data.db.HandsfreeDatabase
import com.handsfree.designsystem.theme.HandsfreeTheme
import com.handsfree.designsystem.theme.HandsfreeTypography
import com.handsfree.exec.FlowCoordinator
import com.handsfree.exec.FlowLoader
import com.handsfree.exec.UssdDialer
import com.handsfree.exec.UssdExecutorService
import com.handsfree.telecom.SimRouter
import com.handsfree.telecom.SimRoutingPolicy
import com.handsfree.ui.AppTab
import com.handsfree.ui.FlowsScreen
import com.handsfree.ui.HandsfreeMotion
import com.handsfree.ui.HandsfreeViewModel
import com.handsfree.ui.HistoryScreen
import com.handsfree.ui.HomeScreen
import com.handsfree.ui.LocalReduceMotion
import androidx.compose.foundation.layout.statusBarsPadding
import com.handsfree.ui.FlowSetupScreen
import com.handsfree.ui.OnboardingHost
import com.handsfree.ui.OnboardingStep
import com.handsfree.ui.SettingsScreen
import com.handsfree.ui.UssdFlowSessionScreen
import com.handsfree.ui.rememberSystemReduceMotion
import com.handsfree.ui.tick
import com.handsfree.widget.HandsfreeWidgetProvider
import com.handsfree.widget.WidgetAction
import com.handsfree.widget.WidgetActionRouter
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

private enum class RootDestination {
    ONBOARDING,
    SESSION,
    SETUP,
    SETTINGS,
    TABS,
}

class MainActivity : ComponentActivity() {
    private val pendingWidgetAction = MutableStateFlow<WidgetAction?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingWidgetAction.value = WidgetActionRouter.parse(
            intent.getStringExtra(WidgetActionRouter.EXTRA_WIDGET_ACTION),
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        pendingWidgetAction.value = WidgetActionRouter.parse(
            intent?.getStringExtra(WidgetActionRouter.EXTRA_WIDGET_ACTION),
        )
        val appPreferences = AppPreferences(applicationContext)
        val database = HandsfreeDatabase.getInstance(applicationContext)
        val repository = HandsfreeRepository(database)

        setContent {
            val viewModel: HandsfreeViewModel = viewModel(factory = HandsfreeViewModel.factory(repository))
            val scope = rememberCoroutineScope()
            val reduceMotion = rememberSystemReduceMotion()

            val userPrefs by appPreferences.prefs.collectAsStateWithLifecycle(initialValue = UserPrefs())
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            val runnerState by FlowCoordinator.state.collectAsStateWithLifecycle()
            val widgetAction by pendingWidgetAction.collectAsStateWithLifecycle()

            var automationEnabled by remember { mutableStateOf(isAutomationServiceEnabled()) }
            var hasCallPermission by remember { mutableStateOf(hasCallPhonePermission()) }
            var showCallRationale by remember { mutableStateOf(false) }
            var showDisclosureReview by remember { mutableStateOf(false) }
            var pendingAction by remember { mutableStateOf<(() -> Unit)?>(null) }
            var pendingAutomationOffDial by remember { mutableStateOf<(() -> Unit)?>(null) }
            var pendingCarrierMismatch by remember { mutableStateOf<Triple<String, String, () -> Unit>?>(null) }
            var pendingContactField by remember { mutableStateOf<String?>(null) }

            val darkTheme = when (userPrefs.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }

            DisposableEffect(darkTheme) {
                val barStyle = if (darkTheme) {
                    SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(
                        android.graphics.Color.TRANSPARENT,
                        android.graphics.Color.TRANSPARENT,
                    )
                }
                enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
                onDispose {}
            }

            LaunchedEffect(userPrefs.stepDelayMs) {
                UssdExecutorService.stepDelayMs = userPrefs.stepDelayMs
            }

            LaunchedEffect(runnerState) {
                viewModel.onCoordinatorStateChanged(runnerState)
            }

            DisposableEffect(lifecycle) {
                viewModel.updateAvailableSims(SimRouter.listActiveSims(this@MainActivity))
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) {
                        automationEnabled = isAutomationServiceEnabled()
                        hasCallPermission = hasCallPhonePermission()
                        viewModel.updateAvailableSims(SimRouter.listActiveSims(this@MainActivity))
                    }
                }
                lifecycle.addObserver(observer)
                onDispose { lifecycle.removeObserver(observer) }
            }

            val callPermissionLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission(),
            ) { granted ->
                hasCallPermission = granted
                val action = pendingAction
                pendingAction = null
                viewModel.updateAvailableSims(SimRouter.listActiveSims(this@MainActivity))
                if (granted && action != null) {
                    action()
                }
            }

            val phonePermissionsLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestMultiplePermissions(),
            ) { results ->
                if (results.containsKey(Manifest.permission.CALL_PHONE)) {
                    hasCallPermission = results[Manifest.permission.CALL_PHONE] == true
                } else {
                    hasCallPermission = hasCallPhonePermission()
                }
                viewModel.updateAvailableSims(SimRouter.listActiveSims(this@MainActivity))
            }

            LaunchedEffect(userPrefs.onboardingCompleted, userPrefs.phonePermissionPrompted) {
                if (userPrefs.onboardingCompleted && !userPrefs.phonePermissionPrompted) {
                    val missing = buildList {
                        if (!hasReadPhoneStatePermission()) add(Manifest.permission.READ_PHONE_STATE)
                        if (!hasCallPhonePermission()) add(Manifest.permission.CALL_PHONE)
                    }
                    if (missing.isNotEmpty()) {
                        appPreferences.setPhonePermissionPrompted(true)
                        phonePermissionsLauncher.launch(missing.toTypedArray())
                    } else {
                        appPreferences.setPhonePermissionPrompted(true)
                        viewModel.updateAvailableSims(SimRouter.listActiveSims(this@MainActivity))
                    }
                }
            }

            val importFlowLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocument(),
            ) { uri ->
                if (uri != null) {
                    runCatching {
                        contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                    }.onSuccess { rawJson ->
                        if (!rawJson.isNullOrBlank()) {
                            viewModel.saveFlowFromJson(rawJson, source = "USER_IMPORTED")
                        }
                    }
                }
            }

            val contactPickerLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.StartActivityForResult(),
            ) { result ->
                val targetField = pendingContactField
                pendingContactField = null
                if (result.resultCode == Activity.RESULT_OK) {
                    val uri = result.data?.data ?: return@rememberLauncherForActivityResult
                    val projection = arrayOf(
                        ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                        ContactsContract.CommonDataKinds.Phone.NUMBER,
                    )
                    runCatching {
                        contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                            if (cursor.moveToFirst()) {
                                val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                                val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                                val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else ""
                                val number = if (numIdx >= 0) cursor.getString(numIdx).orEmpty() else ""
                                if (number.isNotBlank()) {
                                    viewModel.saveFavorite(name, number)
                                    if (targetField != null) {
                                        viewModel.updatePreFlightVariable(targetField, number)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            fun openAutomationConsistent() {
                if (!userPrefs.disclosureAccepted) {
                    showDisclosureReview = true
                } else {
                    openAccessibilitySettings()
                }
            }

            fun runWithCallPermission(action: () -> Unit) {
                if (hasCallPermission) {
                    action()
                } else {
                    pendingAction = action
                    if (shouldShowRequestPermissionRationale(Manifest.permission.CALL_PHONE)) {
                        showCallRationale = true
                    } else {
                        callPermissionLauncher.launch(Manifest.permission.CALL_PHONE)
                    }
                }
            }

            fun launchCatalogFlow(
                flow: CatalogFlow,
                entryCode: String,
                variables: Map<String, String>,
                subscriptionId: Int?,
                simLabel: String?,
                amountPrefill: String?,
            ) {
                val phoneAccountHandle = SimRouter.resolvePhoneAccountHandle(this@MainActivity, subscriptionId)
                val nowMs = System.currentTimeMillis()
                when (flow.kind) {
                    FlowKind.TELECEL_FLEXI_FSM -> when (val result = FlowLoader.loadFsmFromAssets(this@MainActivity)) {
                        is FsmParseResult.Failure -> {
                            val reason = result.errors.joinToString("; ") { "${it.path}: ${it.reason}" }
                            FlowCoordinator.stop("Flow error: $reason", allowDismiss = false)
                        }
                        is FsmParseResult.Success -> {
                            val started = FlowCoordinator.startFsm(
                                flow = result.flow,
                                variables = variables,
                                entryOverride = entryCode.trim(),
                            ) { entry ->
                                UssdDialer().dial(this@MainActivity, entry, phoneAccountHandle)
                            }
                            if (started) {
                                viewModel.markRunStarted(flow, entryCode.trim(), simLabel, amountPrefill, subscriptionId, nowMs)
                            }
                        }
                    }
                    FlowKind.MTN_DATA_BALANCE_LEGACY -> when (val result = FlowLoader.loadFromAssets(this@MainActivity)) {
                        is FlowParseResult.Failure -> {
                            val reason = result.errors.joinToString("; ") { "${it.path}: ${it.reason}" }
                            FlowCoordinator.stop("Flow error: $reason", allowDismiss = false)
                        }
                        is FlowParseResult.Success -> {
                            val started = FlowCoordinator.start(result.flow) { entry ->
                                UssdDialer().dial(this@MainActivity, entry, phoneAccountHandle)
                            }
                            if (started) {
                                viewModel.markRunStarted(flow, entryCode.trim(), simLabel, amountPrefill, subscriptionId, nowMs)
                            }
                        }
                    }
                    FlowKind.DIRECT_DIAL -> {
                        val started = FlowCoordinator.startDirect(
                            flowId = flow.id,
                            displayName = flow.title,
                            mccMnc = flow.mccMnc,
                            entryCode = entryCode.trim(),
                        ) { entry ->
                            UssdDialer().dial(this@MainActivity, entry, phoneAccountHandle)
                        }
                        if (started) {
                            viewModel.markRunStarted(flow, entryCode.trim(), simLabel, null, subscriptionId, nowMs)
                        }
                    }
                    FlowKind.CUSTOM_FSM -> {
                        scope.launch {
                            val rawJson = repository.getSavedFlowJson(flow.id)
                            if (rawJson.isNullOrBlank()) {
                                FlowCoordinator.stop("Saved flow not found.", allowDismiss = false)
                                return@launch
                            }
                            when (val result = FlowLoader.parseFsmJson(rawJson)) {
                                is FsmParseResult.Failure -> {
                                    val reason = result.errors.joinToString("; ") { "${it.path}: ${it.reason}" }
                                    FlowCoordinator.stop("Saved flow error: $reason", allowDismiss = false)
                                }
                                is FsmParseResult.Success -> {
                                    val started = FlowCoordinator.startFsm(
                                        flow = result.flow,
                                        variables = variables,
                                        entryOverride = entryCode.trim(),
                                    ) { entry ->
                                        UssdDialer().dial(this@MainActivity, entry, phoneAccountHandle)
                                    }
                                    if (started) {
                                        viewModel.markRunStarted(flow, entryCode.trim(), simLabel, amountPrefill, subscriptionId, nowMs)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            fun checkSimMismatchThenRun(
                flow: CatalogFlow,
                selectedSim: com.handsfree.telecom.SimProfile?,
                proceed: () -> Unit,
            ) {
                if (selectedSim != null && SimRoutingPolicy.isCarrierMismatch(selectedSim, flow.mccMnc)) {
                    val simCarrier = SimRoutingPolicy.carrierNameFor(SimRoutingPolicy.detectKnownCarrier(selectedSim))
                    val title = "Wrong SIM for ${flow.networkName}"
                    val message = "${selectedSim.label} is $simCarrier. ${flow.networkName} codes won't work on it."
                    pendingCarrierMismatch = Triple(title, message, proceed)
                } else {
                    proceed()
                }
            }

            fun triggerFlow(
                flow: CatalogFlow,
                prefillEntryCode: String? = null,
                prefillAmountText: String? = null,
                overrideSimId: Int? = null,
                overrideSimLabel: String? = null,
            ) {
                if (flow.requiresPreFlight) {
                    viewModel.openPreFlight(
                        flow = flow,
                        preferredSimByCarrier = userPrefs.preferredSimByCarrier,
                        prefillEntryCode = prefillEntryCode,
                        prefillAmountText = prefillAmountText,
                    )
                    return
                }
                val entry = prefillEntryCode?.takeIf { it.isNotBlank() } ?: flow.defaultEntry
                val chosenSim = if (overrideSimId != null) {
                    uiState.availableSims.firstOrNull { it.subscriptionId == overrideSimId }
                } else {
                    SimRoutingPolicy.chooseBestSim(
                        sims = uiState.availableSims,
                        targetMccMnc = flow.mccMnc,
                        preferredSubId = userPrefs.preferredSimByCarrier[flow.mccMnc],
                    )
                }
                val subId = overrideSimId ?: chosenSim?.subscriptionId
                val simLabel = overrideSimLabel ?: chosenSim?.label
                val proceed: () -> Unit = {
                    runWithCallPermission {
                        launchCatalogFlow(flow, entry, emptyMap(), subId, simLabel, null)
                    }
                }
                val afterAutomationGuard: () -> Unit = {
                    if (flow.kind == FlowKind.DIRECT_DIAL || automationEnabled) {
                        proceed()
                    } else {
                        pendingAutomationOffDial = proceed
                    }
                }
                checkSimMismatchThenRun(flow, chosenSim, afterAutomationGuard)
            }

            LaunchedEffect(widgetAction, userPrefs.onboardingCompleted) {
                val action = widgetAction ?: return@LaunchedEffect
                if (!userPrefs.onboardingCompleted) return@LaunchedEffect
                pendingWidgetAction.value = null
                val targetId = when (action) {
                    WidgetAction.OPEN_TELECEL_FLEXI -> "telecel-gh-buy-flexi-data"
                    WidgetAction.OPEN_MTN_DATA_BALANCE -> "mtn-gh-data-balance"
                    WidgetAction.CHECK_AIRTIME_BALANCE -> "gh-airtime-balance"
                }
                FlowCatalog.byId(targetId)?.let { flow ->
                    triggerFlow(flow)
                }
            }

            CompositionLocalProvider(LocalReduceMotion provides reduceMotion) {
                HandsfreeTheme(
                    darkTheme = darkTheme,
                    highContrast = userPrefs.highContrastMode,
                ) {
                    val colors = HandsfreeTheme.colors
                    val haptics = LocalHapticFeedback.current
                    val activeSession = uiState.activeSession

                    val rootDestination = when {
                        !userPrefs.onboardingCompleted || showDisclosureReview -> RootDestination.ONBOARDING
                        activeSession != null -> RootDestination.SESSION
                        uiState.preFlight != null -> RootDestination.SETUP
                        uiState.settingsOpen -> RootDestination.SETTINGS
                        else -> RootDestination.TABS
                    }

                    AnimatedContent(
                        targetState = rootDestination,
                        modifier = Modifier
                            .fillMaxSize()
                            .background(colors.canvas),
                        transitionSpec = {
                            if (reduceMotion) {
                                fadeIn(snap()) togetherWith fadeOut(snap())
                            } else {
                                when {
                                    // Dedicated USSD instrument enters/exits vertically along the same axis
                                    targetState == RootDestination.SESSION ->
                                        (slideInVertically(HandsfreeMotion.offsetSpring()) { it / 6 } + fadeIn()) togetherWith fadeOut()
                                    initialState == RootDestination.SESSION ->
                                        fadeIn() togetherWith (slideOutVertically(HandsfreeMotion.offsetSpring()) { it / 6 } + fadeOut())
                                    // Pushed full-screen pages (Settings & Flow Setup) slide from trailing edge
                                    targetState == RootDestination.SETTINGS || targetState == RootDestination.SETUP ->
                                        (slideInHorizontally(HandsfreeMotion.offsetSpring()) { it } + fadeIn()) togetherWith
                                            (slideOutHorizontally(HandsfreeMotion.offsetSpring()) { -it / 5 } + fadeOut())
                                    initialState == RootDestination.SETTINGS || initialState == RootDestination.SETUP ->
                                        (slideInHorizontally(HandsfreeMotion.offsetSpring()) { -it / 5 } + fadeIn()) togetherWith
                                            (slideOutHorizontally(HandsfreeMotion.offsetSpring()) { it } + fadeOut())
                                    else -> fadeIn() togetherWith fadeOut()
                                }
                            }
                        },
                        label = "root_navigation",
                    ) { destination ->
                        when (destination) {
                            RootDestination.ONBOARDING -> {
                                Box(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
                                    OnboardingHost(
                                        step = if (showDisclosureReview) OnboardingStep.DISCLOSURE else uiState.onboardingStep,
                                        automationEnabled = automationEnabled,
                                        isStandaloneReview = showDisclosureReview,
                                        onStepChange = { viewModel.setOnboardingStep(it) },
                                        onAcceptAndOpenSettings = {
                                            scope.launch {
                                                appPreferences.setDisclosureAccepted(true)
                                                appPreferences.setOnboardingCompleted(true)
                                            }
                                            showDisclosureReview = false
                                            if (!automationEnabled) {
                                                openAccessibilitySettings()
                                            }
                                        },
                                        onFinishWithoutEnabling = {
                                            scope.launch { appPreferences.setOnboardingCompleted(true) }
                                            showDisclosureReview = false
                                        },
                                        onBack = if (showDisclosureReview) ({ showDisclosureReview = false }) else null,
                                    )
                                }
                            }

                            RootDestination.SESSION -> {
                                activeSession?.let { session ->
                                    UssdFlowSessionScreen(
                                        session = session,
                                        onStop = { FlowCoordinator.stop() },
                                        onRetry = {
                                            val retryFlow = session.flow
                                            val retryEntry = session.entryCode
                                            val retryAmount = session.prefillAmountText
                                            val retrySubId = session.subscriptionId
                                            val retrySimLabel = session.simLabel
                                            viewModel.dismissSession()
                                            triggerFlow(
                                                flow = retryFlow,
                                                prefillEntryCode = retryEntry,
                                                prefillAmountText = retryAmount,
                                                overrideSimId = retrySubId,
                                                overrideSimLabel = retrySimLabel,
                                            )
                                        },
                                        onBack = { viewModel.dismissSession() },
                                    )
                                }
                            }

                            RootDestination.SETUP -> {
                                uiState.preFlight?.let { preFlight ->
                                    Box(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
                                        FlowSetupScreen(
                                            state = preFlight,
                                            availableSims = uiState.availableSims,
                                            isRunning = runnerState.isRunning,
                                            onEntryChange = { viewModel.updatePreFlightEntry(it) },
                                            onAmountChange = { viewModel.updatePreFlightAmount(it) },
                                            onVariableChange = { name, value ->
                                                viewModel.updatePreFlightVariable(name, value)
                                            },
                                            onSimSelect = { viewModel.updatePreFlightSim(it) },
                                            onPickContact = { fieldName ->
                                                pendingContactField = fieldName
                                                val intent = Intent(
                                                    Intent.ACTION_PICK,
                                                    ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                                                )
                                                contactPickerLauncher.launch(intent)
                                            },
                                            onConfirm = {
                                                val flow = preFlight.flow
                                                val entry = preFlight.entryCode.trim()
                                                val vars = preFlight.resolvedVariables()
                                                val selectedSim = preFlight.selectedSim
                                                val subId = selectedSim?.subscriptionId
                                                val simLabel = selectedSim?.label
                                                val amountPrefill = preFlight.amountText.trim().takeIf { flow.hasAmountInput && it.isNotEmpty() }
                                                val proceed: () -> Unit = {
                                                    runWithCallPermission {
                                                        viewModel.dismissPreFlight()
                                                        launchCatalogFlow(flow, entry, vars, subId, simLabel, amountPrefill)
                                                    }
                                                }
                                                val afterAutomationGuard: () -> Unit = {
                                                    if (automationEnabled) {
                                                        proceed()
                                                    } else {
                                                        pendingAutomationOffDial = proceed
                                                    }
                                                }
                                                checkSimMismatchThenRun(flow, selectedSim, afterAutomationGuard)
                                            },
                                            onBack = { viewModel.dismissPreFlight() },
                                        )
                                    }
                                }
                            }

                            RootDestination.SETTINGS -> {
                                Box(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
                                    SettingsScreen(
                                        automationEnabled = automationEnabled,
                                        userPrefs = userPrefs,
                                        availableSims = uiState.availableSims,
                                        onBack = { viewModel.closeSettings() },
                                        onOpenAutomation = { openAutomationConsistent() },
                                        onStepDelayChange = { delayMs ->
                                            UssdExecutorService.stepDelayMs = delayMs
                                            scope.launch { appPreferences.setStepDelayMs(delayMs) }
                                        },
                                        onThemeModeChange = { mode ->
                                            scope.launch { appPreferences.setThemeMode(mode) }
                                        },
                                        onHighContrastChange = { enabled ->
                                            scope.launch { appPreferences.setHighContrastMode(enabled) }
                                        },
                                        onPreferredSimChange = { mccMnc, subId ->
                                            scope.launch { appPreferences.setPreferredSim(mccMnc, subId) }
                                        },
                                        onPinWidget = { requestPinWidget() },
                                        onOpenDisclosure = { showDisclosureReview = true },
                                    )
                                }
                            }

                            RootDestination.TABS -> {
                                Scaffold(
                                    containerColor = colors.canvas,
                                    bottomBar = {
                                        Column(modifier = Modifier.fillMaxWidth()) {
                                            HorizontalDivider(
                                                modifier = Modifier.height(0.6.dp),
                                                color = colors.cardBorder.copy(alpha = if (colors.isHighContrast) 0.9f else 0.55f),
                                            )
                                            NavigationBar(
                                                containerColor = if (colors.isHighContrast) {
                                                    colors.card
                                                } else {
                                                    colors.card.copy(alpha = 0.92f)
                                                },
                                                contentColor = colors.textPrimary,
                                                tonalElevation = 0.dp,
                                            ) {
                                                AppTab.entries.forEach { tab ->
                                                    val selected = uiState.activeTab == tab
                                                    NavigationBarItem(
                                                        selected = selected,
                                                        onClick = {
                                                            if (!selected) {
                                                                haptics.tick()
                                                                viewModel.selectTab(tab)
                                                            }
                                                        },
                                                        icon = {
                                                            Icon(
                                                                imageVector = tab.icon(),
                                                                contentDescription = tab.label,
                                                            )
                                                        },
                                                        label = {
                                                            Text(
                                                                text = tab.label,
                                                                style = HandsfreeTypography.Caption,
                                                            )
                                                        },
                                                        colors = NavigationBarItemDefaults.colors(
                                                            selectedIconColor = colors.brandPrimary,
                                                            selectedTextColor = colors.brandPrimary,
                                                            indicatorColor = colors.brandContainer,
                                                            unselectedIconColor = colors.textSecondary,
                                                            unselectedTextColor = colors.textSecondary,
                                                        ),
                                                    )
                                                }
                                            }
                                        }
                                    },
                                ) { innerPadding ->
                                    AnimatedContent(
                                        targetState = uiState.activeTab,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(innerPadding),
                                        transitionSpec = {
                                            if (reduceMotion) {
                                                fadeIn(snap()) togetherWith fadeOut(snap())
                                            } else {
                                                val forward = targetState.ordinal >= initialState.ordinal
                                                (slideInHorizontally(HandsfreeMotion.offsetSpring()) { w ->
                                                    if (forward) w / 10 else -w / 10
                                                } + fadeIn()) togetherWith
                                                    (slideOutHorizontally(HandsfreeMotion.offsetSpring()) { w ->
                                                        if (forward) -w / 10 else w / 10
                                                    } + fadeOut())
                                            }
                                        },
                                        label = "tab_content",
                                    ) { tab ->
                                        when (tab) {
                                            AppTab.HOME -> HomeScreen(
                                                automationEnabled = automationEnabled,
                                                isRunning = runnerState.isRunning,
                                                availableSims = uiState.availableSims,
                                                savedFlowsCount = uiState.savedFlows.count {
                                                    SimRoutingPolicy.isFlowVisibleForSims(uiState.availableSims, it.mccMnc)
                                                },
                                                latestHistory = uiState.history.firstOrNull(),
                                                onOpenSettings = { viewModel.openSettings() },
                                                onFixAutomation = { openAutomationConsistent() },
                                                onLaunchFlow = { flow -> triggerFlow(flow) },
                                                onNavigateTab = { viewModel.selectTab(it) },
                                            )
                                            AppTab.FLOWS -> FlowsScreen(
                                                selectedFilterMccMnc = uiState.flowFilterMccMnc,
                                                availableSims = uiState.availableSims,
                                                savedFlows = uiState.savedFlows,
                                                isRunning = runnerState.isRunning,
                                                libraryMessage = uiState.flowLibraryMessage,
                                                onSelectFilter = { viewModel.setFlowFilter(it) },
                                                onLaunchFlow = { flow -> triggerFlow(flow) },
                                                onImportFlowJson = {
                                                    importFlowLauncher.launch(arrayOf("application/json", "*/*"))
                                                },
                                                onDeleteSavedFlow = { viewModel.deleteSavedFlow(it) },
                                                onDismissLibraryMessage = { viewModel.clearFlowLibraryMessage() },
                                            )
                                            AppTab.HISTORY -> HistoryScreen(
                                                history = uiState.history,
                                                availableSims = uiState.availableSims,
                                                isRunning = runnerState.isRunning,
                                                onRunAgain = { entry ->
                                                    val targetFlow = (FlowCatalog.allBuiltIn + uiState.savedFlows)
                                                        .firstOrNull { it.id == entry.flowId }
                                                    if (targetFlow != null) {
                                                        triggerFlow(
                                                            flow = targetFlow,
                                                            prefillEntryCode = entry.entryCode,
                                                            prefillAmountText = entry.amountGhs?.let { amt ->
                                                                if (amt % 1.0 == 0.0) amt.toInt().toString() else amt.toString()
                                                            },
                                                        )
                                                    }
                                                },
                                                onExportCsv = { shareHistoryCsv(uiState.history) },
                                                onDeleteEntry = { viewModel.deleteHistoryEntry(it) },
                                                onClearAll = { viewModel.clearHistory() },
                                                onBrowseFlows = { viewModel.selectTab(AppTab.FLOWS) },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (showCallRationale) {
                        AlertDialog(
                            onDismissRequest = {
                                showCallRationale = false
                                pendingAction = null
                            },
                            containerColor = colors.card,
                            shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
                            titleContentColor = colors.textPrimary,
                            textContentColor = colors.textSecondary,
                            title = { Text("Phone permission", style = HandsfreeTypography.Headline) },
                            text = {
                                Text(
                                    text = "Needed to dial USSD codes for you.",
                                    style = HandsfreeTypography.Body,
                                )
                            },
                            confirmButton = {
                                TextButton(
                                    onClick = {
                                        showCallRationale = false
                                        callPermissionLauncher.launch(Manifest.permission.CALL_PHONE)
                                    },
                                ) {
                                    Text("Continue", color = colors.brandPrimary, style = HandsfreeTypography.Title)
                                }
                            },
                            dismissButton = {
                                TextButton(
                                    onClick = {
                                        showCallRationale = false
                                        pendingAction = null
                                    },
                                ) {
                                    Text("Cancel", color = colors.textSecondary, style = HandsfreeTypography.Title)
                                }
                            },
                        )
                    }

                    pendingAutomationOffDial?.let { dialManually ->
                        AlertDialog(
                            onDismissRequest = { pendingAutomationOffDial = null },
                            containerColor = colors.card,
                            shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
                            titleContentColor = colors.textPrimary,
                            textContentColor = colors.textSecondary,
                            title = { Text("Automation is off", style = HandsfreeTypography.Headline) },
                            text = {
                                Text(
                                    text = "Turn it on to step through menus automatically.",
                                    style = HandsfreeTypography.Body,
                                )
                            },
                            confirmButton = {
                                TextButton(
                                    onClick = {
                                        pendingAutomationOffDial = null
                                        openAutomationConsistent()
                                    },
                                ) {
                                    Text("Turn on", color = colors.brandPrimary, style = HandsfreeTypography.Title)
                                }
                            },
                            dismissButton = {
                                TextButton(
                                    onClick = {
                                        pendingAutomationOffDial = null
                                        dialManually()
                                    },
                                ) {
                                    Text("Dial manually", color = colors.textSecondary, style = HandsfreeTypography.Title)
                                }
                            },
                        )
                    }

                    pendingCarrierMismatch?.let { (title, message, proceedAnyway) ->
                        AlertDialog(
                            onDismissRequest = { pendingCarrierMismatch = null },
                            containerColor = colors.card,
                            shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
                            titleContentColor = colors.textPrimary,
                            textContentColor = colors.textSecondary,
                            title = { Text(title, style = HandsfreeTypography.Headline) },
                            text = { Text(text = message, style = HandsfreeTypography.Body) },
                            confirmButton = {
                                TextButton(onClick = { pendingCarrierMismatch = null }) {
                                    Text("Cancel", color = colors.brandPrimary, style = HandsfreeTypography.Title)
                                }
                            },
                            dismissButton = {
                                TextButton(
                                    onClick = {
                                        pendingCarrierMismatch = null
                                        proceedAnyway()
                                    },
                                ) {
                                    Text("Dial anyway", color = colors.textSecondary, style = HandsfreeTypography.Title)
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    private fun openAccessibilitySettings() {
        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }

    private fun requestPinWidget() {
        val manager = getSystemService(AppWidgetManager::class.java)
        val provider = ComponentName(this, HandsfreeWidgetProvider::class.java)
        if (manager != null && manager.isRequestPinAppWidgetSupported) {
            manager.requestPinAppWidget(provider, null, null)
        } else {
            Toast.makeText(this, "Long-press your home screen to add the widget.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun hasCallPhonePermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE) ==
            PackageManager.PERMISSION_GRANTED

    private fun hasReadPhoneStatePermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.READ_PHONE_STATE) ==
            PackageManager.PERMISSION_GRANTED

    private fun isAutomationServiceEnabled(): Boolean {
        val am = getSystemService(AccessibilityManager::class.java) ?: return false
        val enabled = am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
        val expectedClass = UssdExecutorService::class.java.name
        return enabled.any { info ->
            val serviceInfo = info.resolveInfo?.serviceInfo ?: return@any false
            serviceInfo.packageName == packageName && serviceInfo.name == expectedClass
        }
    }

    private fun shareHistoryCsv(entries: List<HistoryEntry>) {
        if (entries.isEmpty()) return
        runCatching {
            val csv = CsvExporter.exportHistory(entries)
            val exportDir = File(filesDir, "exports").apply { mkdirs() }
            val outFile = File(exportDir, "handsfree-history.csv")
            outFile.writeText(csv, Charsets.UTF_8)
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", outFile)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/csv"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, "Export history"))
        }
    }
}

private fun AppTab.icon(): ImageVector = when (this) {
    AppTab.HOME -> Icons.Rounded.Home
    AppTab.FLOWS -> Icons.Rounded.Apps
    AppTab.HISTORY -> Icons.Rounded.History
}
