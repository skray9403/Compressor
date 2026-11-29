package compress.joshattic.us.tools

import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Image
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
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhotoCompressorScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedUri by remember { mutableStateOf<Uri?>(null) }
    var sourceInfo by remember { mutableStateOf<PhotoSourceInfo?>(null) }
    var preview by remember { mutableStateOf<Bitmap?>(null) }
    var result by remember { mutableStateOf<PhotoCompressionResult?>(null) }
    var isBusy by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var quality by remember { mutableIntStateOf(78) }
    var maxLongEdge by remember { mutableIntStateOf(2560) }
    var format by remember { mutableStateOf(PhotoOutputFormat.JPEG) }
    var outputFileForSave by remember { mutableStateOf<File?>(null) }

    fun clearResult() {
        result?.file?.delete()
        result = null
        outputFileForSave = null
    }

    fun copyToDestination(source: File, destination: Uri) {
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(destination, "w")?.use { output ->
                        source.inputStream().use { input -> input.copyTo(output, 64 * 1024) }
                    } ?: error("Android could not create the output file.")
                }
                Toast.makeText(context, "Compressed photo saved", Toast.LENGTH_SHORT).show()
            } catch (error: Exception) {
                Toast.makeText(context, error.message ?: "Could not save the photo.", Toast.LENGTH_LONG).show()
            }
        }
    }

    val saveJpeg = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/jpeg")) { destination ->
        val file = outputFileForSave
        if (destination != null && file != null) copyToDestination(file, destination)
    }
    val savePng = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { destination ->
        val file = outputFileForSave
        if (destination != null && file != null) copyToDestination(file, destination)
    }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            val previousPreview = preview
            selectedUri = uri
            sourceInfo = null
            result?.file?.delete()
            result = null
            outputFileForSave = null
            preview = null
            errorMessage = null
            scope.launch {
                withFrameNanos { }
                previousPreview?.recycle()
                try {
                    val info = withContext(Dispatchers.IO) { PhotoCompressionEngine.inspect(context, uri) }
                    val imagePreview = withContext(Dispatchers.IO) { PhotoCompressionEngine.decodePreview(context, uri) }
                    sourceInfo = info
                    preview = imagePreview
                    format = if (info.mimeType == "image/png") PhotoOutputFormat.PNG else PhotoOutputFormat.JPEG
                } catch (error: Exception) {
                    errorMessage = error.message ?: "Could not open this photo."
                }
            }
        }
    }

    val latestPreview = rememberUpdatedState(preview)
    val latestResult = rememberUpdatedState(result)
    DisposableEffect(Unit) {
        onDispose {
            latestPreview.value?.recycle()
            latestResult.value?.file?.delete()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Photo compressor", fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { insets ->
        Column(
            modifier = Modifier.fillMaxSize().padding(insets)
                .verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Card(
                modifier = Modifier.fillMaxWidth().height(250.dp),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
            ) {
                if (preview != null) {
                    Image(
                        bitmap = preview!!.asImageBitmap(),
                        contentDescription = "Selected photo preview",
                        modifier = Modifier.fillMaxSize().padding(8.dp),
                        contentScale = ContentScale.Fit
                    )
                } else {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(8.dp))
                        Text("Choose a photo to compress", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            OutlinedButton(
                onClick = { imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                enabled = !isBusy, modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Image, contentDescription = null)
                Text(if (selectedUri == null) "Choose photo" else "Choose another photo", modifier = Modifier.padding(start = 8.dp))
            }

            sourceInfo?.let { info ->
                Spacer(Modifier.height(12.dp))
                Text(info.displayName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text("${info.width} × ${info.height} • ${formatBytes(info.sizeBytes)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            Spacer(Modifier.height(20.dp))
            Text("Output format", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = format == PhotoOutputFormat.JPEG, onClick = { clearResult(); format = PhotoOutputFormat.JPEG }, label = { Text("JPEG · smaller") })
                FilterChip(selected = format == PhotoOutputFormat.PNG, onClick = { clearResult(); format = PhotoOutputFormat.PNG }, label = { Text("PNG · lossless") })
            }

            Spacer(Modifier.height(14.dp))
            Text("Maximum image size", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(1920, 2560, 4096).forEach { edge ->
                    FilterChip(
                        selected = maxLongEdge == edge, onClick = { clearResult(); maxLongEdge = edge },
                        label = { Text(if (edge == 4096) "Original*" else "${edge}px") }
                    )
                }
            }
            Text("*Original is capped at 4096 px on the long edge.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("JPEG quality", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text("$quality%", style = MaterialTheme.typography.labelLarge)
            }
            Slider(
                value = quality.toFloat(), onValueChange = { clearResult(); quality = it.toInt() },
                valueRange = 25f..95f, enabled = format == PhotoOutputFormat.JPEG && !isBusy
            )
            Text(
                if (format == PhotoOutputFormat.PNG) "PNG keeps transparency and uses lossless encoding; the quality slider does not apply."
                else "Lower quality and smaller dimensions usually produce smaller files.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            errorMessage?.let {
                Spacer(Modifier.height(12.dp))
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }

            result?.let { compressed ->
                Spacer(Modifier.height(16.dp))
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Text("Compression complete", fontWeight = FontWeight.SemiBold)
                        Text("${formatBytes(compressed.originalBytes)} → ${formatBytes(compressed.outputBytes)}")
                        Text("${compressed.width} × ${compressed.height} • ${compressed.format.name}")
                        if (compressed.outputBytes >= compressed.originalBytes && compressed.originalBytes > 0L) {
                            Text("This output is not smaller. Try a lower quality or smaller dimensions.", color = MaterialTheme.colorScheme.onSecondaryContainer, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = {
                        outputFileForSave = compressed.file
                        val base = sourceInfo?.displayName?.substringBeforeLast('.', sourceInfo?.displayName ?: "photo") ?: "photo"
                        val name = "$base-compressed.${compressed.format.extension}"
                        if (compressed.format == PhotoOutputFormat.PNG) savePng.launch(name) else saveJpeg.launch(name)
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.SaveAlt, contentDescription = null)
                    Text("Save compressed photo", modifier = Modifier.padding(start = 8.dp))
                }
            } ?: run {
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = {
                        val uri = selectedUri ?: return@Button
                        isBusy = true
                        errorMessage = null
                        scope.launch {
                            try {
                                val processed = withContext(Dispatchers.IO) {
                                    PhotoCompressionEngine.compress(context, uri, quality, maxLongEdge, format)
                                }
                                result?.file?.delete()
                                result = processed
                            } catch (error: Exception) {
                                errorMessage = error.message ?: "Photo compression failed."
                            } finally {
                                isBusy = false
                            }
                        }
                    },
                    enabled = selectedUri != null && sourceInfo != null && !isBusy,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text("Compressing…", modifier = Modifier.padding(start = 8.dp))
                    } else Text("Compress photo")
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "Unknown size"
    val mb = bytes / (1024f * 1024f)
    return if (mb >= 1f) String.format("%.2f MB", mb) else String.format("%.0f KB", bytes / 1024f)
}
