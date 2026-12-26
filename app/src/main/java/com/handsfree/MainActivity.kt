package com.handsfree

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.activity.ComponentActivity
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
import com.handsfree.core.parse.CaptureJson
import com.handsfree.core.parse.CaptureToFlowGenerator
import com.handsfree.data.AppPreferences
import com.handsfree.data.CatalogFlow
import com.handsfree.data.FlowKind
import com.handsfree.data.ThemeMode
import com.handsfree.data.UserPrefs
import com.handsfree.designsystem.theme.HandsfreeTheme
import com.handsfree.designsystem.theme.HandsfreeTypography
import com.handsfree.exec.FlowCoordinator
import com.handsfree.exec.FlowLoader
import com.handsfree.exec.UssdDialer
import com.handsfree.exec.UssdExecutorService
import com.handsfree.telecom.SimRouter
import com.handsfree.ui.AppTab
import com.handsfree.ui.FlowsScreen
import com.handsfree.ui.HandsfreeViewModel
import com.handsfree.ui.HistoryScreen
import com.handsfree.ui.HomeScreen
import com.handsfree.ui.OnboardingHost
import com.handsfree.ui.OnboardingStep
import com.handsfree.ui.PreFlightSheet
import com.handsfree.ui.SettingsScreen
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        CaptureState.init(applicationContext)
        val appPreferences = AppPreferences(applicationContext)

        setContent {
            val viewModel: HandsfreeViewModel = viewModel()
            val scope = rememberCoroutineScope()

            val userPrefs by appPreferences.prefs.collectAsStateWithLifecycle(initialValue = UserPrefs())
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            val captureState by CaptureState.state.collectAsStateWithLifecycle()
            val runnerState by FlowCoordinator.state.collectAsStateWithLifecycle()

            var automationEnabled by remember { mutableStateOf(isAutomationServiceEnabled()) }
            var hasCallPermission by remember { mutableStateOf(hasCallPhonePermission()) }
            var showCallRationale by remember { mutableStateOf(false) }
            var showDisclosureReview by remember { mutableStateOf(false) }
            var pendingAction by remember { mutableStateOf<(() -> Unit)?>(null) }

            val darkTheme = when (userPrefs.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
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

            fun runWithCallPermission(action: () -> Unit) {
                if (hasCallPermission) {
                    action()
                } else {
                    pendingAction = action
                    showCallRationale = true
                }
            }

            fun launchCatalogFlow(
                flow: CatalogFlow,
                entryCode: String,
                amountGhs: String,
                subscriptionId: Int?,
            ) {
                val phoneAccountHandle = SimRouter.resolvePhoneAccountHandle(this@MainActivity, subscriptionId)
                val started = when (flow.kind) {
                    FlowKind.TELECEL_FLEXI_FSM -> when (val result = FlowLoader.loadFsmFromAssets(this@MainActivity)) {
                        is FsmParseResult.Failure -> {
                            val reason = result.errors.joinToString("; ") { "${it.path}: ${it.reason}" }
                            FlowCoordinator.stop("Flow load error: $reason", allowDismiss = false)
                            false
                        }
                        is FsmParseResult.Success -> FlowCoordinator.startFsm(
                            flow = result.flow,
                            variables = mapOf("amount_ghs" to amountGhs.trim()),
                            entryOverride = entryCode.trim(),
                        ) { entry ->
                            UssdDialer().dial(this@MainActivity, entry, phoneAccountHandle)
                        }
                    }
                    FlowKind.MTN_DATA_BALANCE_LEGACY -> when (val result = FlowLoader.loadFromAssets(this@MainActivity)) {
                        is FlowParseResult.Failure -> {
                            val reason = result.errors.joinToString("; ") { "${it.path}: ${it.reason}" }
                            FlowCoordinator.stop("Flow load error: $reason", allowDismiss = false)
                            false
                        }
                        is FlowParseResult.Success -> FlowCoordinator.start(result.flow) { entry ->
                            UssdDialer().dial(this@MainActivity, entry, phoneAccountHandle)
                        }
                    }
                }
                if (started) {
                    viewModel.markRunStarted(flow, entryCode.trim())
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
                                    onFixAutomation = { openAccessibilitySettings() },
                                    onLaunchFlow = { flow ->
                                        viewModel.openPreFlight(flow, userPrefs.preferredSimByCarrier)
                                    },
                                    onStopFlow = { FlowCoordinator.stop() },
                                    onShareLog = { shareSessionLog(it) },
                                    onNavigateTab = { viewModel.selectTab(it) },
                                )
                                AppTab.FLOWS -> FlowsScreen(
                                    selectedFilterMccMnc = uiState.flowFilterMccMnc,
                                    isRunning = runnerState.isRunning,
                                    captureState = captureState,
                                    generatedSummary = uiState.generatedFlowSummary,
                                    onSelectFilter = { viewModel.setFlowFilter(it) },
                                    onLaunchFlow = { flow ->
                                        viewModel.openPreFlight(flow, userPrefs.preferredSimByCarrier)
                                    },
                                    onToggleCapture = {
                                        if (captureState.isArmed) CaptureState.disarm() else CaptureState.arm()
                                    },
                                    onShareCapture = { shareCapture(it) },
                                    onGenerateFlow = { file ->
                                        viewModel.setGeneratedFlowSummary(generateAndShareFlow(file))
                                    },
                                )
                                AppTab.HISTORY -> HistoryScreen(history = uiState.history)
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
                            onSimSelect = { viewModel.updatePreFlightSim(it) },
                            onStepDelayChange = { delayMs ->
                                UssdExecutorService.stepDelayMs = delayMs
                                scope.launch { appPreferences.setStepDelayMs(delayMs) }
                            },
                            onConfirm = {
                                val flow = preFlight.flow
                                val entry = preFlight.entryCode.trim()
                                val amount = preFlight.amountText.trim()
                                val subId = preFlight.selectedSim?.subscriptionId
                                viewModel.dismissPreFlight()
                                runWithCallPermission {
                                    launchCatalogFlow(flow, entry, amount, subId)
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
                        title = { Text("Phone Call Permission", style = HandsfreeTypography.Headline) },
                        text = {
                            Text(
                                text = "Handsfree needs Phone permission to dial USSD codes (such as *700# or *138#) on your behalf.",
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
            }
        }
    }

    private fun openAccessibilitySettings() {
        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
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
