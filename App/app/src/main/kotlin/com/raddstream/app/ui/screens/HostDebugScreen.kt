package com.raddstream.app.ui.screens

import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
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
    var autoUpload by remember { mutableStateOf(false) }
    var count by remember { mutableStateOf("100") }
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row {
            Button(onClick = onBackClick) { Text("Back") }
            OutlinedTextField(
                value = count, onValueChange = { count = it.filter(Char::isDigit) },
                label = { Text("Titles") }, modifier = Modifier.padding(horizontal = 8.dp),
            )
            Button(
                onClick = { viewModel.run(count.toIntOrNull() ?: 100, autoUpload) },
                enabled = !running,
            ) { Text(if (running) "Running…" else "Run") }
        }
        Row {
            Checkbox(checked = autoUpload, onCheckedChange = { autoUpload = it })
            Text("Auto-upload report to backend after Run (consent)")
        }
        Row {
            Button(
                onClick = { viewModel.upload() },
                enabled = !running,
            ) { Text("Upload to backend") }
            Text(uploadStatus, modifier = Modifier.padding(horizontal = 8.dp))
        }
        Button(
            onClick = {
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, "Radd Debug Report")
                    putExtra(Intent.EXTRA_TEXT, log)
                }
                context.startActivity(Intent.createChooser(intent, "Send report"))
            },
            enabled = log.isNotBlank(),
            modifier = Modifier.padding(vertical = 8.dp),
        ) { Text("Send report") }
        SelectionContainer {
            Text(
                log,
                fontFamily = FontFamily.Monospace, fontSize = brandSp(11),
                modifier = Modifier.verticalScroll(rememberScrollState()),
            )
        }
    }
}
