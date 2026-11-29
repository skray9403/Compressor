package compress.joshattic.us.tools

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfCompressorScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var uri by remember { mutableStateOf<Uri?>(null) }
    var info by remember { mutableStateOf<PdfInfo?>(null) }
    var output by remember { mutableStateOf<PdfCompressionResult?>(null) }
    var outputForSave by remember { mutableStateOf<File?>(null) }
    var dpi by remember { mutableIntStateOf(144) }
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableIntStateOf(0) }
    var total by remember { mutableIntStateOf(0) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { selected ->
        if (selected != null) {
            uri = selected
            output?.file?.delete()
            output = null
            info = null
            errorMessage = null
            scope.launch {
                try {
                    val inspected = withContext(Dispatchers.IO) { PdfCompressionEngine.inspect(context, selected) }
                    info = inspected
                } catch (e: Exception) {
                    errorMessage = e.message ?: "Could not read this PDF."
                }
            }
        }
    }

    fun saveTo(destination: Uri, file: File) {
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(destination, "w")?.use { out ->
                        file.inputStream().use { input -> input.copyTo(out, 128 * 1024) }
                    } ?: error("Could not open the destination.")
                }
                Toast.makeText(context, "Compressed PDF saved", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(context, e.message ?: "Could not save PDF.", Toast.LENGTH_LONG).show()
            }
        }
    }
    val latestOutput = rememberUpdatedState(output)
    DisposableEffect(Unit) {
        onDispose { latestOutput.value?.file?.delete() }
    }

    val savePicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { destination ->
        val file = outputForSave
        if (destination != null && file != null) saveTo(destination, file)
    }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text("PDF compressor", fontWeight = FontWeight.SemiBold) },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } }
        )
    }) { insets ->
        Column(
            modifier = Modifier.fillMaxSize().padding(insets).verticalScroll(rememberScrollState()).padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Card(
                modifier = Modifier.fillMaxWidth().height(150.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
            ) {
                Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Icon(Icons.Default.Description, contentDescription = null, modifier = Modifier.size(44.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    Text(info?.displayName ?: "Choose a PDF", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    info?.let { Text("${it.pageCount} pages • ${formatPdfBytes(it.sizeBytes)}", style = MaterialTheme.typography.bodySmall) }
                }
            }
            Spacer(Modifier.height(14.dp))
            OutlinedButton(onClick = { picker.launch(arrayOf("application/pdf")) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Description, contentDescription = null)
                Text(if (uri == null) "Choose PDF" else "Choose another PDF", modifier = Modifier.padding(start = 8.dp))
            }

            Spacer(Modifier.height(22.dp))
            Text("Output resolution", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(96, 144, 200).forEach { value ->
                    FilterChip(selected = dpi == value, onClick = { dpi = value }, enabled = !busy, label = { Text("$value DPI") })
                }
            }

            Spacer(Modifier.height(14.dp))
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)) {
                Column(Modifier.padding(14.dp)) {
                    Text("Important: visual compression", fontWeight = FontWeight.SemiBold)
                    Text(
                        "Pages are rendered as images to reduce file size. The result keeps the page appearance, but text will no longer be selectable or searchable, and links, forms and accessibility structure are removed.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            errorMessage?.let {
                Spacer(Modifier.height(12.dp))
                Text(it, color = MaterialTheme.colorScheme.error)
            }

            if (busy) {
                Spacer(Modifier.height(18.dp))
                LinearProgressIndicator(
                    progress = { if (total > 0) progress.toFloat() / total else 0f },
                    modifier = Modifier.fillMaxWidth()
                )
                Text(if (total > 0) "Processing page $progress of $total" else "Preparing PDF…")
            }

            output?.let { result ->
                Spacer(Modifier.height(16.dp))
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Text("Compression complete", fontWeight = FontWeight.SemiBold)
                        Text("${formatPdfBytes(result.originalBytes)} → ${formatPdfBytes(result.outputBytes)}")
                        Text("${result.pageCount} pages • ${result.dpi} DPI")
                        if (result.outputBytes >= result.originalBytes) {
                            Text("This file is not smaller than the source. Try 96 DPI.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Button(onClick = {
                    outputForSave = result.file
                    savePicker.launch("compressed-document.pdf")
                }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.SaveAlt, contentDescription = null)
                    Text("Save compressed PDF", modifier = Modifier.padding(start = 8.dp))
                }
            } else {
                Spacer(Modifier.height(18.dp))
                Button(
                    onClick = {
                        val selected = uri ?: return@Button
                        busy = true
                        error = null
                        output = null
                        progress = 0
                        total = info?.pageCount ?: 0
                        scope.launch {
                            try {
                                output = PdfCompressionEngine.compress(context, selected, dpi) { current, count ->
                                    progress = current
                                    total = count
                                }
                            } catch (e: Exception) {
                                error = e.message ?: "PDF compression failed."
                            } finally {
                                busy = false
                            }
                        }
                    },
                    enabled = uri != null && info != null && !busy,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (busy) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text("Compressing…", modifier = Modifier.padding(start = 8.dp))
                    } else Text("Compress PDF")
                }
            }
        }
    }
}

private fun formatPdfBytes(bytes: Long): String {
    val mb = bytes / (1024f * 1024f)
    return if (mb >= 1f) String.format("%.2f MB", mb) else String.format("%.0f KB", bytes / 1024f)
}
