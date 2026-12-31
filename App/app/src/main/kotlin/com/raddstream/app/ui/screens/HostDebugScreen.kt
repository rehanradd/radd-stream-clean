package com.raddstream.app.ui.screens

import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.raddstream.app.diagnostics.hostDebugAutoUploadInitial
import com.raddstream.app.ui.theme.brandSp
import com.raddstream.app.viewmodel.HostDebugViewModel

/** Hidden testing page: raw per-host mint log + share report. */
@Composable
fun HostDebugScreen(
    onBackClick: () -> Unit,
    viewModel: HostDebugViewModel = hiltViewModel(),
) {
    val log by viewModel.log.collectAsState()
    val running by viewModel.running.collectAsState()
    val uploadStatus by viewModel.uploadStatus.collectAsState()
    val testDeviceLine by viewModel.testDeviceLine.collectAsState()
    val backendAutoUploadDefault by viewModel.autoUploadDefault.collectAsState()
    var autoUpload by remember { mutableStateOf(false) }
    var autoUploadTouched by remember { mutableStateOf(false) }
    // Backend default pre-ticks the visible checkbox; an operator
    // touch wins over a late config load (never flip it back).
    LaunchedEffect(backendAutoUploadDefault) {
        autoUpload = hostDebugAutoUploadInitial(
            backendAutoUploadDefault, autoUploadTouched, autoUpload,
        )
    }
    var count by remember { mutableStateOf("100") }
    val context = LocalContext.current
    // Edge-to-edge window: without the bar insets the header sat under the
    // status bar, and the unweighted Titles field pushed Run offscreen.
    Column(
        Modifier.fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = onBackClick) { Text("Back") }
            Spacer(Modifier.width(8.dp))
            OutlinedTextField(
                value = count, onValueChange = { count = it.filter(Char::isDigit) },
                label = { Text("Titles") }, modifier = Modifier.weight(1f),
                singleLine = true,
            )
        }
        Spacer(Modifier.height(12.dp))
        // Run first and full width: it is the page's main action and must
        // never be squeezed offscreen by the header row again.
        Button(
            onClick = { viewModel.run(count.toIntOrNull() ?: 100, autoUpload) },
            enabled = !running,
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (running) "Running…" else "Run") }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = autoUpload, onCheckedChange = { autoUploadTouched = true; autoUpload = it })
            Text("Auto-upload report to backend after Run (consent)")
        }
        Row {
            Button(
                onClick = { viewModel.upload() },
                enabled = !running,
            ) { Text("Upload to backend") }
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = {
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, "Radd Debug Report")
                        putExtra(
                            Intent.EXTRA_TEXT,
                            com.raddstream.app.diagnostics.HostDebugUploader.sanitize(log),
                        )
                    }
                    context.startActivity(Intent.createChooser(intent, "Send report"))
                },
                enabled = log.isNotBlank(),
            ) { Text("Send report") }
        }
        if (uploadStatus.isNotBlank()) {
            Text(uploadStatus, modifier = Modifier.padding(vertical = 8.dp))
        }
        // Internal Diagnostics only: selectable so the operator
        // can copy the exact id into panel cfg_test_device_ids.
        SelectionContainer {
            Text(
                testDeviceLine,
                fontFamily = FontFamily.Monospace, fontSize = brandSp(11),
                modifier = Modifier.padding(vertical = 4.dp),
            )
        }
        Spacer(Modifier.height(8.dp))
        // Log takes the remaining space and scrolls inside it, so the
        // controls above stay visible however long the report grows.
        SelectionContainer(modifier = Modifier.weight(1f)) {
            Text(
                log,
                fontFamily = FontFamily.Monospace, fontSize = brandSp(11),
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
            )
        }
    }
}
