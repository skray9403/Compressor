package compress.joshattic.us.backgroundremoval

import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackgroundRemoverScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedUri by remember { mutableStateOf<Uri?>(null) }
    var preview by remember { mutableStateOf<Bitmap?>(null) }
    var output by remember { mutableStateOf<Bitmap?>(null) }
    var pendingSave by remember { mutableStateOf<Bitmap?>(null) }
    var progress by remember { mutableStateOf(BackgroundRemovalProgress(0, "Ready")) }
    var busy by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            val previousPreview = preview
            val previousOutput = output
            preview = null
            output = null
            selectedUri = uri
            errorMessage = null
            scope.launch {
                androidx.compose.runtime.withFrameNanos { }
                previousPreview?.recycle()
                previousOutput?.recycle()
                try {
                    preview = withContext(Dispatchers.IO) {
                        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        context.contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, bounds) }
                        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "Unsupported image." }
                        val sample = maxOf(1, kotlin.math.ceil(maxOf(bounds.outWidth, bounds.outHeight) / 1200.0).toInt())
                        val options = android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
                        context.contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, options) }
                            ?: error("Could not read selected photo.")
                    }
                } catch (e: Exception) { errorMessage = e.message ?: "Could not read this photo." }
            }
        }
    }

    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { destination ->
        val bitmap = pendingSave
        if (destination != null && bitmap != null) scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(destination, "w")?.use { stream ->
                        check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)) { "PNG encoding failed." }
                    } ?: error("Could not create output file.")
                }
                Toast.makeText(context, "Transparent PNG saved", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(context, e.message ?: "Could not save image.", Toast.LENGTH_LONG).show()
            }
        }
    }

    val latestPreview = rememberUpdatedState(preview)
    val latestOutput = rememberUpdatedState(output)
    DisposableEffect(Unit) {
        onDispose {
            latestPreview.value?.recycle()
            latestOutput.value?.recycle()
        }
    }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text("Background remover", fontWeight = FontWeight.SemiBold) },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } }
        )
    }) { insets ->
        Column(
            Modifier.fillMaxSize().padding(insets).verticalScroll(rememberScrollState()).padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("Remove image background", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text("Runs locally on your device. No photo uploads.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("First use downloads a one-time, verified 4.4 MB AI model.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(18.dp))
            Box(
                Modifier.fillMaxWidth().height(320.dp).clip(RoundedCornerShape(24.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center
            ) {
                Checkerboard(Modifier.fillMaxSize())
                val displayed = output ?: preview
                if (displayed != null) {
                    Image(displayed.asImageBitmap(), contentDescription = "Selected image preview", modifier = Modifier.fillMaxSize().padding(12.dp), contentScale = ContentScale.Fit)
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(48.dp))
                        Text("Choose a photo")
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            if (busy) {
                Text(progress.message)
                LinearProgressIndicator(progress = { progress.percent / 100f }, modifier = Modifier.fillMaxWidth())
                Text("${progress.percent}%")
            }
            errorMessage?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (output != null) {
                Button(onClick = { pendingSave = output; save.launch("background-removed.png") }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.SaveAlt, contentDescription = null)
                    Text("Save transparent PNG", modifier = Modifier.padding(start = 8.dp))
                }
                TextButton(
                    onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Remove another background") }
            } else {
                OutlinedButton(onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Image, contentDescription = null)
                    Text(if (selectedUri == null) "Choose photo" else "Choose another photo", modifier = Modifier.padding(start = 8.dp))
                }
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        val uri = selectedUri ?: return@Button
                        busy = true
                        error = null
                        progress = BackgroundRemovalProgress(2, "Starting…")
                        scope.launch {
                            try {
                                output = BackgroundRemovalEngine.remove(context, uri) { progress = it }
                            } catch (e: Exception) {
                                error = e.message ?: "Background removal failed."
                            } finally { busy = false }
                        }
                    },
                    enabled = selectedUri != null && !busy,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    else Icon(Icons.Default.CheckCircle, contentDescription = null)
                    Text(if (busy) "Processing…" else "Remove background", modifier = Modifier.padding(start = 8.dp))
                }
            }
            Spacer(Modifier.height(18.dp))
        }
    }
}

@Composable
private fun Checkerboard(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val cell = 16.dp.toPx()
        val columns = (size.width / cell).toInt() + 1
        val rows = (size.height / cell).toInt() + 1
        for (y in 0 until rows) for (x in 0 until columns) {
            drawRect(
                if ((x + y) % 2 == 0) Color(0xFFF5F5F5) else Color(0xFFE2E2E2),
                Offset(x * cell, y * cell), Size(cell, cell)
            )
        }
    }
}
