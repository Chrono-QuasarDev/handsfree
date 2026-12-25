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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import com.handsfree.exec.FlowCoordinator
import com.handsfree.exec.FlowLoader
import com.handsfree.exec.UssdDialer
import com.handsfree.exec.UssdExecutorService
import java.io.File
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
            var startAfterGrant by remember { mutableStateOf(false) }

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

            val callPermissionLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission()
            ) { granted ->
                hasCallPermission = granted
                if (granted && startAfterGrant) {
                    startAfterGrant = false
                    launchDataBalanceFlow()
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
                                "Automation service: OFF"
                            },
                            style = MaterialTheme.typography.bodySmall,
                        )
                        if (!automationEnabled) {
                            OutlinedButton(
                                onClick = {
                                    startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                                },
                            ) {
                                Text(text = "Open Accessibility settings")
                            }
                        }
                        Text(text = runnerState.statusText)

                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Button(
                                enabled = !runnerState.isRunning,
                                onClick = {
                                    if (hasCallPermission) {
                                        launchDataBalanceFlow()
                                    } else {
                                        startAfterGrant = true
                                        showCallRationale = true
                                    }
                                },
                            ) {
                                Text(text = "Check data balance (*138#)")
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
                        }
                    }
                }

                if (showCallRationale) {
                    AlertDialog(
                        onDismissRequest = {
                            showCallRationale = false
                            startAfterGrant = false
                        },
                        title = { Text("Phone Call Permission") },
                        text = {
                            Text("Handsfree needs Phone permission to dial USSD codes (such as *138#) on your behalf.")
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
                                    startAfterGrant = false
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

    private fun isAutomationServiceEnabled(): Boolean {
        val am = getSystemService(ACCESSIBILITY_SERVICE) as? AccessibilityManager ?: return false
        val enabled = am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
        return enabled.any { info ->
            val svc = info.resolveInfo?.serviceInfo
            svc?.packageName == packageName && svc.name == UssdExecutorService::class.java.name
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
