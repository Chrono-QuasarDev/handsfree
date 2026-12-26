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
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.handsfree.capture.CaptureState
import com.handsfree.core.engine.FlowParseResult
import com.handsfree.core.engine.FsmParseResult
import com.handsfree.core.engine.GhanaShortcodes
import com.handsfree.core.engine.Tier1Shortcode
import com.handsfree.core.parse.CaptureJson
import com.handsfree.core.parse.CaptureToFlowGenerator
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
import com.handsfree.telecom.SilentUssdClient
import com.handsfree.telecom.SilentUssdResult
import com.handsfree.telecom.SimRouter
import com.handsfree.telecom.SimRoutingPolicy
import com.handsfree.ui.AppTab
import com.handsfree.ui.FlowsScreen
import com.handsfree.ui.HandsfreeViewModel
import com.handsfree.ui.HistoryScreen
import com.handsfree.ui.HomeScreen
import com.handsfree.ui.OnboardingHost
import com.handsfree.ui.OnboardingStep
import com.handsfree.ui.PreFlightSheet
import com.handsfree.ui.SettingsScreen
import com.handsfree.widget.HandsfreeWidgetProvider
import com.handsfree.widget.WidgetAction
import com.handsfree.widget.WidgetActionRouter
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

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
        CaptureState.init(applicationContext)
        pendingWidgetAction.value = WidgetActionRouter.parse(
            intent?.getStringExtra(WidgetActionRouter.EXTRA_WIDGET_ACTION),
        )
        val appPreferences = AppPreferences(applicationContext)
        val database = HandsfreeDatabase.getInstance(applicationContext)
        val repository = HandsfreeRepository(database)

        setContent {
            val viewModel: HandsfreeViewModel = viewModel(factory = HandsfreeViewModel.factory(repository))
            val scope = rememberCoroutineScope()

            val userPrefs by appPreferences.prefs.collectAsStateWithLifecycle(initialValue = UserPrefs())
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            val captureState by CaptureState.state.collectAsStateWithLifecycle()
            val runnerState by FlowCoordinator.state.collectAsStateWithLifecycle()
            val widgetAction by pendingWidgetAction.collectAsStateWithLifecycle()

            var automationEnabled by remember { mutableStateOf(isAutomationServiceEnabled()) }
            var hasCallPermission by remember { mutableStateOf(hasCallPhonePermission()) }
            var showCallRationale by remember { mutableStateOf(false) }
            var showDisclosureReview by remember { mutableStateOf(false) }
            var pendingAction by remember { mutableStateOf<(() -> Unit)?>(null) }
            var pendingAutomationOffDial by remember { mutableStateOf<(() -> Unit)?>(null) }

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

            LaunchedEffect(captureState.isArmed) {
                while (captureState.isArmed) {
                    delay(1_000L)
                    CaptureState.isArmed()
                }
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
                if (granted && action != null) {
                    action()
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
                    }.onFailure { err ->
                        viewModel.setGeneratedFlowSummary("Failed to read file: ${err.message ?: "unknown error"}")
                    }
                }
            }

            val contactPickerLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.StartActivityForResult(),
            ) { result ->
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
                                }
                            }
                        }
                    }
                }
            }

            fun runWithCallPermission(action: () -> Unit) {
                if (hasCallPermission) {
                    action()
                } else {
                    pendingAction = action
                    showCallRationale = true
                }
            }

            fun runSilentShortcode(shortcode: Tier1Shortcode) {
                runWithCallPermission {
                    val targetMccMnc = shortcode.mccMnc ?: "620-01"
                    val bestSim = SimRoutingPolicy.chooseBestSim(
                        sims = uiState.availableSims,
                        targetMccMnc = targetMccMnc,
                        preferredSubId = userPrefs.preferredSimByCarrier[targetMccMnc],
                    )
                    viewModel.setCheckingBalance(true)
                    scope.launch {
                        when (
                            val result = SilentUssdClient.sendRequest(
                                context = this@MainActivity,
                                ussdCode = shortcode.code,
                                subscriptionId = bestSim?.subscriptionId,
                            )
                        ) {
                            is SilentUssdResult.Success -> {
                                appPreferences.saveLastBalance(
                                    label = shortcode.label,
                                    code = result.code,
                                    text = result.responseText,
                                    timestampMs = result.timestampMs,
                                )
                                viewModel.recordSilentResult(
                                    label = shortcode.label,
                                    code = result.code,
                                    mccMnc = bestSim?.mccMnc ?: shortcode.mccMnc ?: "620-01",
                                    responseText = result.responseText,
                                    timestampMs = result.timestampMs,
                                    simLabel = bestSim?.label,
                                )
                            }
                            is SilentUssdResult.Failure -> {
                                viewModel.setSilentBalanceError(result.reason)
                            }
                        }
                    }
                }
            }

            LaunchedEffect(widgetAction, userPrefs.onboardingCompleted) {
                val action = widgetAction ?: return@LaunchedEffect
                if (!userPrefs.onboardingCompleted) return@LaunchedEffect
                pendingWidgetAction.value = null
                viewModel.selectTab(AppTab.HOME)
                when (action) {
                    WidgetAction.OPEN_TELECEL_FLEXI ->
                        FlowCatalog.byId("telecel-gh-buy-flexi-data")?.let {
                            viewModel.openPreFlight(it, userPrefs.preferredSimByCarrier)
                        }
                    WidgetAction.OPEN_MTN_DATA_BALANCE ->
                        FlowCatalog.byId("mtn-gh-data-balance")?.let {
                            viewModel.openPreFlight(it, userPrefs.preferredSimByCarrier)
                        }
                    WidgetAction.CHECK_AIRTIME_BALANCE ->
                        GhanaShortcodes.byId("gh-airtime-balance")?.let {
                            runSilentShortcode(it)
                        }
                }
            }

            fun launchCatalogFlow(
                flow: CatalogFlow,
                entryCode: String,
                variables: Map<String, String>,
                subscriptionId: Int?,
                simLabel: String?,
            ) {
                val phoneAccountHandle = SimRouter.resolvePhoneAccountHandle(this@MainActivity, subscriptionId)
                when (flow.kind) {
                    FlowKind.TELECEL_FLEXI_FSM -> when (val result = FlowLoader.loadFsmFromAssets(this@MainActivity)) {
                        is FsmParseResult.Failure -> {
                            val reason = result.errors.joinToString("; ") { "${it.path}: ${it.reason}" }
                            FlowCoordinator.stop("Flow load error: $reason", allowDismiss = false)
                        }
                        is FsmParseResult.Success -> {
                            val started = FlowCoordinator.startFsm(
                                flow = result.flow,
                                variables = variables,
                                entryOverride = entryCode.trim(),
                            ) { entry ->
                                UssdDialer().dial(this@MainActivity, entry, phoneAccountHandle)
                            }
                            if (started) viewModel.markRunStarted(flow, entryCode.trim(), simLabel)
                        }
                    }
                    FlowKind.MTN_DATA_BALANCE_LEGACY -> when (val result = FlowLoader.loadFromAssets(this@MainActivity)) {
                        is FlowParseResult.Failure -> {
                            val reason = result.errors.joinToString("; ") { "${it.path}: ${it.reason}" }
                            FlowCoordinator.stop("Flow load error: $reason", allowDismiss = false)
                        }
                        is FlowParseResult.Success -> {
                            val started = FlowCoordinator.start(result.flow) { entry ->
                                UssdDialer().dial(this@MainActivity, entry, phoneAccountHandle)
                            }
                            if (started) viewModel.markRunStarted(flow, entryCode.trim(), simLabel)
                        }
                    }
                    FlowKind.CUSTOM_FSM -> {
                        scope.launch {
                            val rawJson = repository.getSavedFlowJson(flow.id)
                            if (rawJson.isNullOrBlank()) {
                                FlowCoordinator.stop("Saved flow not found locally.", allowDismiss = false)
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
                                    if (started) viewModel.markRunStarted(flow, entryCode.trim(), simLabel)
                                }
                            }
                        }
                    }
                }
            }

            HandsfreeTheme(
                darkTheme = darkTheme,
                highContrast = userPrefs.highContrastMode,
            ) {
                val colors = HandsfreeTheme.colors

                if (!userPrefs.onboardingCompleted || showDisclosureReview) {
                    Box(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
                        OnboardingHost(
                            step = if (showDisclosureReview) OnboardingStep.DISCLOSURE else uiState.onboardingStep,
                            availableSims = uiState.availableSims,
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
                } else {
                    Scaffold(
                        containerColor = colors.canvas,
                        bottomBar = {
                            NavigationBar(
                                containerColor = colors.card,
                                contentColor = colors.textPrimary,
                            ) {
                                AppTab.entries.forEach { tab ->
                                    val selected = uiState.activeTab == tab
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { viewModel.selectTab(tab) },
                                        icon = { Icon(imageVector = tab.icon(), contentDescription = tab.label) },
                                        label = { Text(text = tab.label, style = HandsfreeTypography.Caption) },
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
                        },
                    ) { innerPadding ->
                        AnimatedContent(
                            targetState = uiState.activeTab,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding),
                            label = "tab_content",
                        ) { tab ->
                            when (tab) {
                                AppTab.HOME -> HomeScreen(
                                    automationEnabled = automationEnabled,
                                    stepDelayMs = userPrefs.stepDelayMs,
                                    runnerState = runnerState,
                                    savedFlowsCount = uiState.savedFlows.size,
                                    favorites = uiState.favorites,
                                    activeFavoritePhone = uiState.activeFavoritePhone,
                                    lastBalance = userPrefs.lastBalance,
                                    isCheckingBalance = uiState.isCheckingBalance,
                                    silentBalanceError = uiState.silentBalanceError,
                                    onFixAutomation = { openAccessibilitySettings() },
                                    onRunSilentShortcode = { shortcode -> runSilentShortcode(shortcode) },
                                    onLaunchFlow = { flow ->
                                        viewModel.openPreFlight(flow, userPrefs.preferredSimByCarrier)
                                    },
                                    onStopFlow = { FlowCoordinator.stop() },
                                    onPickContact = {
                                        val intent = Intent(
                                            Intent.ACTION_PICK,
                                            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                                        )
                                        contactPickerLauncher.launch(intent)
                                    },
                                    onSelectFavorite = { viewModel.selectFavoriteForNextFlow(it) },
                                    onDeleteFavorite = { fav ->
                                        viewModel.deleteFavorite(fav.id)
                                        viewModel.clearActiveFavorite()
                                    },
                                    onClearActiveFavorite = { viewModel.clearActiveFavorite() },
                                    onShareLog = { shareSessionLog(it) },
                                    onNavigateTab = { viewModel.selectTab(it) },
                                )
                                AppTab.FLOWS -> FlowsScreen(
                                    selectedFilterMccMnc = uiState.flowFilterMccMnc,
                                    savedFlows = uiState.savedFlows,
                                    isRunning = runnerState.isRunning,
                                    captureState = captureState,
                                    generatedSummary = uiState.generatedFlowSummary,
                                    libraryMessage = uiState.flowLibraryMessage,
                                    onSelectFilter = { viewModel.setFlowFilter(it) },
                                    onLaunchFlow = { flow ->
                                        viewModel.openPreFlight(flow, userPrefs.preferredSimByCarrier)
                                    },
                                    onImportFlowJson = {
                                        importFlowLauncher.launch(arrayOf("application/json", "*/*"))
                                    },
                                    onDeleteSavedFlow = { viewModel.deleteSavedFlow(it) },
                                    onDismissLibraryMessage = { viewModel.clearFlowLibraryMessage() },
                                    onToggleCapture = {
                                        if (captureState.isArmed) CaptureState.disarm() else CaptureState.arm()
                                    },
                                    onShareCapture = { shareCapture(it) },
                                    onGenerateFlow = { file ->
                                        viewModel.setGeneratedFlowSummary(generateAndShareFlow(file))
                                    },
                                    onSaveCapturedFlow = { file ->
                                        val summary = saveCapturedFlowLocally(file) { rawJson ->
                                            viewModel.saveFlowFromJson(rawJson, source = "USER_CAPTURED")
                                        }
                                        viewModel.setGeneratedFlowSummary(summary)
                                    },
                                )
                                AppTab.HISTORY -> HistoryScreen(
                                    history = uiState.history,
                                    isRunning = runnerState.isRunning,
                                    onRunAgain = { entry ->
                                        if (entry.flowId.startsWith("tier1-")) {
                                            val sc = GhanaShortcodes.all.firstOrNull { it.code == entry.entryCode }
                                                ?: GhanaShortcodes.byId("gh-airtime-balance")
                                            if (sc != null) {
                                                viewModel.selectTab(AppTab.HOME)
                                                runSilentShortcode(sc)
                                            }
                                        } else {
                                            val targetFlow = (FlowCatalog.bundled + uiState.savedFlows)
                                                .firstOrNull { it.id == entry.flowId }
                                            if (targetFlow != null) {
                                                viewModel.openPreFlight(
                                                    flow = targetFlow,
                                                    preferredSimByCarrier = userPrefs.preferredSimByCarrier,
                                                    prefillEntryCode = entry.entryCode,
                                                    prefillAmountText = entry.amountGhs?.let { amt ->
                                                        if (amt % 1.0 == 0.0) amt.toInt().toString() else amt.toString()
                                                    },
                                                )
                                            }
                                        }
                                    },
                                    onExportCsv = { shareHistoryCsv(uiState.history) },
                                    onDeleteEntry = { viewModel.deleteHistoryEntry(it) },
                                    onClearAll = { viewModel.clearHistory() },
                                )
                                AppTab.SETTINGS -> SettingsScreen(
                                    automationEnabled = automationEnabled,
                                    userPrefs = userPrefs,
                                    availableSims = uiState.availableSims,
                                    onOpenAccessibilitySettings = { openAccessibilitySettings() },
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
                    }

                    uiState.preFlight?.let { preFlight ->
                        PreFlightSheet(
                            state = preFlight,
                            availableSims = uiState.availableSims,
                            stepDelayMs = userPrefs.stepDelayMs,
                            isRunning = runnerState.isRunning,
                            onEntryChange = { viewModel.updatePreFlightEntry(it) },
                            onAmountChange = { viewModel.updatePreFlightAmount(it) },
                            onVariableChange = { name, value ->
                                viewModel.updatePreFlightVariable(name, value)
                            },
                            onSimSelect = { viewModel.updatePreFlightSim(it) },
                            onStepDelayChange = { delayMs ->
                                UssdExecutorService.stepDelayMs = delayMs
                                scope.launch { appPreferences.setStepDelayMs(delayMs) }
                            },
                            onConfirm = {
                                val flow = preFlight.flow
                                val entry = preFlight.entryCode.trim()
                                val vars = preFlight.resolvedVariables()
                                val subId = preFlight.selectedSim?.subscriptionId
                                val simLabel = preFlight.selectedSim?.label
                                viewModel.dismissPreFlight()
                                val proceed: () -> Unit = {
                                    runWithCallPermission {
                                        launchCatalogFlow(flow, entry, vars, subId, simLabel)
                                    }
                                }
                                if (automationEnabled) {
                                    proceed()
                                } else {
                                    pendingAutomationOffDial = proceed
                                }
                            },
                            onDismiss = { viewModel.dismissPreFlight() },
                        )
                    }
                }

                if (showCallRationale) {
                    AlertDialog(
                        onDismissRequest = {
                            showCallRationale = false
                            pendingAction = null
                        },
                        containerColor = colors.card,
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
                                    openAccessibilitySettings()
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

    private fun isAutomationServiceEnabled(): Boolean {
        val am = getSystemService(AccessibilityManager::class.java) ?: return false
        val enabled = am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
        val expectedClass = UssdExecutorService::class.java.name
        return enabled.any { info ->
            val serviceInfo = info.resolveInfo?.serviceInfo ?: return@any false
            serviceInfo.packageName == packageName && serviceInfo.name == expectedClass
        }
    }

    private fun saveCapturedFlowLocally(captureFile: File, onJsonReady: (String) -> Unit): String = try {
        val dump = CaptureJson.decode(captureFile.readText(Charsets.UTF_8))
        val draft = CaptureToFlowGenerator.generate(dump)
        onJsonReady(draft.json)
        "Generated & saving ${draft.stateCount} states (${draft.networkMccMnc})"
    } catch (e: Exception) {
        "Failed to generate flow: ${e.message ?: "unknown error"}"
    }

    private fun generateAndShareFlow(captureFile: File): String = try {
        val dump = CaptureJson.decode(captureFile.readText(Charsets.UTF_8))
        val draft = CaptureToFlowGenerator.generate(dump)
        val flowsDir = File(filesDir, "captures").apply { mkdirs() }
        val outFile = File(flowsDir, captureFile.nameWithoutExtension + ".fsm.json")
        outFile.writeText(draft.json, Charsets.UTF_8)
        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", outFile)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/json"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(intent, "Share generated FSM flow"))
        val unresolved = if (draft.unresolvedMenuStates.isEmpty()) {
            "all choices resolved"
        } else {
            "review states: ${draft.unresolvedMenuStates.joinToString(", ")}"
        }
        "Generated ${draft.stateCount} states (${draft.networkMccMnc}) — $unresolved"
    } catch (e: Exception) {
        "Failed to generate flow: ${e.message ?: "unknown error"}"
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
            startActivity(Intent.createChooser(intent, "Export Handsfree history CSV"))
        }
    }

    private fun shareSessionLog(lines: List<String>) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, lines.joinToString("\n"))
        }
        startActivity(Intent.createChooser(intent, "Share session log"))
    }

    private fun shareCapture(file: File) {
        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/json"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(intent, "Share USSD capture"))
    }
}

private fun AppTab.icon(): ImageVector = when (this) {
    AppTab.HOME -> Icons.Rounded.Home
    AppTab.FLOWS -> Icons.Rounded.Apps
    AppTab.HISTORY -> Icons.Rounded.History
    AppTab.SETTINGS -> Icons.Rounded.Settings
}
