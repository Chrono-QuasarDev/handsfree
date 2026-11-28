package com.handsfree

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.handsfree.capture.CaptureState
import java.io.File
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CaptureState.init(applicationContext)
        setContent {
            val uiState by CaptureState.state.collectAsState()
            LaunchedEffect(uiState.isArmed) {
                while (uiState.isArmed) {
                    delay(1_000L)
                    CaptureState.isArmed()
                }
            }
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(text = "Project Handsfree", style = MaterialTheme.typography.headlineSmall)
                        Text(text = uiState.statusText)
                        Button(
                            onClick = {
                                if (uiState.isArmed) CaptureState.disarm() else CaptureState.arm()
                            },
                        ) {
                            Text(text = if (uiState.isArmed) "Disarm capture" else "Arm capture")
                        }
                        uiState.lastCaptureFile?.let { file ->
                            OutlinedButton(onClick = { shareCapture(file) }) {
                                Text(text = "Share last capture")
                            }
                        }
                    }
                }
            }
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
