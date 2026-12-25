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
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.handsfree.capture.CaptureState
import com.handsfree.core.engine.FlowParseResult
import com.handsfree.core.engine.FsmParseResult
import com.handsfree.core.parse.CaptureJson
import com.handsfree.core.parse.CaptureToFlowGenerator
import com.handsfree.exec.FlowCoordinator
import com.handsfree.exec.FlowLoader
import com.handsfree.exec.UssdDialer
import com.handsfree.exec.UssdExecutorService
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CaptureState.init(applicationContext)
        setContent {
            val captureState by CaptureState.state.collectAsState()
            val runnerState by FlowCoordinator.state.collectAsState()
            var automationEnabled by remember { mutableStateOf(isAutomationServiceEnabled()) }
            var hasCallPermission by remember {
                mutableStateOf(
                    ContextCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE) ==
                        PackageManager.PERMISSION_GRANTED
                )
            }
            var showCallRationale by remember { mutableStateOf(false) }
            var pendingAction by remember { mutableStateOf<(() -> Unit)?>(null) }
            var showTelecelReview by remember { mutableStateOf(false) }
            var telecelEntry by remember { mutableStateOf("*700#") }
            var telecelAmount by remember { mutableStateOf("0.1") }
            var stepDelayMs by remember { mutableLongStateOf(UssdExecutorService.stepDelayMs) }
            var generatedSummary by remember { mutableStateOf<String?>(null) }

            DisposableEffect(lifecycle) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) {
                        automationEnabled = isAutomationServiceEnabled()
                        hasCallPermission = ContextCompat.checkSelfPermission(
                            this@MainActivity,
                            Manifest.permission.CALL_PHONE,
                        ) == PackageManager.PERMISSION_GRANTED
                    }
                }
                lifecycle.addObserver(observer)
                onDispose { lifecycle.removeObserver(observer) }
            }

            fun launchTelecelFlexiFlow(entryCode: String, amountGhs: String) {
                when (val result = FlowLoader.loadFsmFromAssets(this@MainActivity)) {
                    is FsmParseResult.Failure -> {
                        val reason = result.errors.joinToString("; ") { "${it.path}: ${it.reason}" }
                        FlowCoordinator.stop("Flow load error: $reason", allowDismiss = false)
                    }
                    is FsmParseResult.Success -> {
                        FlowCoordinator.startFsm(
                            flow = result.flow,
                            variables = mapOf("amount_ghs" to amountGhs.trim()),
                            entryOverride = entryCode.trim(),
                        ) { entry ->
                            UssdDialer().dial(this@MainActivity, entry)
                        }
                    }
                }
            }

            DisposableEffect(lifecycle) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) {
                        automationEnabled = isAutomationServiceEnabled()
                        hasCallPermission = ContextCompat.checkSelfPermission(
                            this@MainActivity,
                            Manifest.permission.CALL_PHONE,
                        ) == PackageManager.PERMISSION_GRANTED
                    }
                }
                lifecycle.addObserver(observer)
                onDispose { lifecycle.removeObserver(observer) }
            }

            fun launchDataBalanceFlow() {
                when (val result = FlowLoader.loadFromAssets(this@MainActivity)) {
                    is FlowParseResult.Failure -> {
                        val reason = result.errors.joinToString("; ") { "${it.path}: ${it.reason}" }
                        FlowCoordinator.stop("Flow load error: $reason", allowDismiss = false)
                    }
                    is FlowParseResult.Success -> {
                        FlowCoordinator.start(result.flow) { entry ->
                            UssdDialer().dial(this@MainActivity, entry)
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

            val callPermissionLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission()
            ) { granted ->
                hasCallPermission = granted
                val action = pendingAction
                pendingAction = null
                if (granted && action != null) {
                    action()
                }
            }

            LaunchedEffect(captureState.isArmed) {
                while (captureState.isArmed) {
                    delay(1_000L)
                    CaptureState.isArmed()
                }
            }
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(text = "Project Handsfree", style = MaterialTheme.typography.headlineSmall)
                        Text(
                            text = if (automationEnabled) {
                                "Automation service: ON"
                            } else {
                                "Automation service: OFF — enable 'Handsfree — automation' in Accessibility settings"
                            },
                            color = if (automationEnabled) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.error
                            },
                            style = MaterialTheme.typography.bodySmall,
                        )
                        if (!automationEnabled) {
                            OutlinedButton(
                                onClick = { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                            ) {
                                Text(text = "Open Accessibility settings")
                            }
                        }
                        Text(text = runnerState.statusText)

                        runnerState.lastResultText?.let { receipt ->
                            val timeLabel = runnerState.lastResultTimestampMs?.let { ts ->
                                DateTimeFormatter.ofPattern("HH:mm:ss")
                                    .withZone(ZoneId.systemDefault())
                                    .format(Instant.ofEpochMilli(ts))
                            }
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        text = if (timeLabel != null) "Result ($timeLabel)" else "Result",
                                        style = MaterialTheme.typography.labelLarge,
                                    )
                                    Text(text = receipt, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }

                        Button(
                            enabled = !runnerState.isRunning,
                            onClick = { showTelecelReview = true },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(text = "Telecel Flexi Data ($telecelEntry)")
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            OutlinedButton(
                                enabled = !runnerState.isRunning,
                                onClick = { runWithCallPermission { launchDataBalanceFlow() } },
                            ) {
                                Text(text = "MTN data balance (*138#)")
                            }

                            if (runnerState.isRunning) {
                                OutlinedButton(onClick = { FlowCoordinator.stop() }) {
                                    Text(text = "Stop")
                                }
                            }
                        }

                        if (runnerState.logLines.isNotEmpty()) {
                            Text(
                                text = runnerState.logLines.joinToString("\n"),
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedButton(onClick = { shareSessionLog(runnerState.logLines) }) {
                                Text(text = "Share session log")
                            }
                        }

                        if (BuildConfig.DEBUG) {
                            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                            Text(text = captureState.statusText, style = MaterialTheme.typography.bodySmall)
                            OutlinedButton(
                                onClick = {
                                    if (captureState.isArmed) CaptureState.disarm() else CaptureState.arm()
                                },
                            ) {
                                Text(text = if (captureState.isArmed) "Disarm capture" else "Arm capture")
                            }
                            captureState.lastCaptureFile?.let { file ->
                                OutlinedButton(onClick = { shareCapture(file) }) {
                                    Text(text = "Share last capture")
                                }
                                OutlinedButton(onClick = {
                                    generatedSummary = generateAndShareFlow(file)
                                }) {
                                    Text(text = "Generate FSM flow from capture")
                                }
                            }
                            generatedSummary?.let { msg ->
                                Text(text = msg, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }

                if (showTelecelReview) {
                    val amountValue = telecelAmount.trim().toDoubleOrNull()
                    val amountValid = amountValue != null && amountValue in 0.02..999.99
                    val entryValid = telecelEntry.trim().matches(Regex("^[*#][0-9*#]{1,23}#$"))
                    AlertDialog(
                        onDismissRequest = { showTelecelReview = false },
                        title = { Text("Telecel Flexi Data") },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = "Independent utility — not affiliated with Telecel Ghana. Payment source: Airtime (completes without a PIN prompt). The final receipt dialog stays open for you to read.",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                OutlinedTextField(
                                    value = telecelEntry,
                                    onValueChange = { telecelEntry = it },
                                    label = { Text("USSD dial code") },
                                    singleLine = true,
                                    isError = !entryValid,
                                )
                                OutlinedTextField(
                                    value = telecelAmount,
                                    onValueChange = { telecelAmount = it },
                                    label = { Text("Amount GHS (0.02 - 999.99)") },
                                    singleLine = true,
                                    isError = !amountValid,
                                )
                                Text(
                                    text = "Step delay: ${stepDelayMs / 1000.0}s",
                                    style = MaterialTheme.typography.labelMedium,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf(0L to "Fast", 1_000L to "Normal", 2_000L to "Slow").forEach { (delayVal, label) ->
                                        if (stepDelayMs == delayVal) {
                                            Button(onClick = { stepDelayMs = delayVal }) {
                                                Text(label)
                                            }
                                        } else {
                                            OutlinedButton(onClick = { stepDelayMs = delayVal }) {
                                                Text(label)
                                            }
                                        }
                                    }
                                }
                            }
                        },
                        confirmButton = {
                            TextButton(
                                enabled = entryValid && amountValid,
                                onClick = {
                                    showTelecelReview = false
                                    UssdExecutorService.stepDelayMs = stepDelayMs
                                    val entry = telecelEntry.trim()
                                    val amount = telecelAmount.trim()
                                    runWithCallPermission { launchTelecelFlexiFlow(entry, amount) }
                                },
                            ) {
                                Text("Dial & Run")
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { showTelecelReview = false }) {
                                Text("Cancel")
                            }
                        },
                    )
                }

                if (showCallRationale) {
                    AlertDialog(
                        onDismissRequest = {
                            showCallRationale = false
                            pendingAction = null
                        },
                        title = { Text("Phone Call Permission") },
                        text = {
                            Text("Handsfree needs Phone permission to dial USSD codes (such as *700# or *138#) on your behalf.")
                        },
                        confirmButton = {
                            TextButton(
                                onClick = {
                                    showCallRationale = false
                                    callPermissionLauncher.launch(Manifest.permission.CALL_PHONE)
                                }
                            ) {
                                Text("Continue")
                            }
                        },
                        dismissButton = {
                            TextButton(
                                onClick = {
                                    showCallRationale = false
                                    pendingAction = null
                                }
                            ) {
                                Text("Cancel")
                            }
                        },
                    )
                }
            }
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

    private fun isAutomationServiceEnabled(): Boolean {
        val am = getSystemService(AccessibilityManager::class.java) ?: return false
        val enabled = am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
        val expectedClass = UssdExecutorService::class.java.name
        return enabled.any { info ->
            val serviceInfo = info.resolveInfo?.serviceInfo ?: return@any false
            serviceInfo.packageName == packageName && serviceInfo.name == expectedClass
        }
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
