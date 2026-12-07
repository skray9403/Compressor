package compress.joshattic.us.ui.screens

import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Compress
import androidx.compose.material.icons.outlined.Photo
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import compress.joshattic.us.R
import compress.joshattic.us.engine.PhotoCompressionEngine
import compress.joshattic.us.model.CompressorUiState
import compress.joshattic.us.model.PhotoBackgroundMode
import compress.joshattic.us.model.PhotoCompressionMode
import compress.joshattic.us.model.PhotoOutputFormat
import compress.joshattic.us.model.TargetSizeUnit
import compress.joshattic.us.utils.expressiveScale
import compress.joshattic.us.utils.formatDetailedFileSize
import compress.joshattic.us.viewmodel.CompressorViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun PhotoConfigScreen(
    state: CompressorUiState,
    viewModel: CompressorViewModel,
    context: Context
) {
    val haptics = LocalHapticFeedback.current
    var previewBitmap by remember(state.selectedUri) { mutableStateOf<ImageBitmap?>(null) }
    var customSizeText by remember(state.photoTargetSizeValue, state.photoTargetSizeUnit) {
        mutableStateOf(
            if (state.photoTargetSizeValue % 1f == 0f) {
                state.photoTargetSizeValue.toInt().toString()
            } else {
                state.photoTargetSizeValue.toString()
            }
        )
    }

    LaunchedEffect(state.selectedUri) {
        val uri = state.selectedUri ?: return@LaunchedEffect
        withContext(Dispatchers.IO) {
            val bmp = PhotoCompressionEngine.decodeBitmap(context, uri, maxDimension = 900)
            previewBitmap = bmp?.asImageBitmap()
        }
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .widthIn(max = 600.dp)
                .fillMaxSize()
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                // Header Preview Card
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(76.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                            contentAlignment = Alignment.Center
                        ) {
                            if (previewBitmap != null) {
                                Image(
                                    bitmap = previewBitmap!!,
                                    contentDescription = null,
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop
                                )
                            } else {
                                Icon(
                                    Icons.Outlined.Photo,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = state.originalName ?: stringResource(R.string.photo_label),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = buildString {
                                    append(formatDetailedFileSize(state.originalSize))
                                    if (state.originalWidth > 0 && state.originalHeight > 0) {
                                        append(" • ${state.originalWidth}×${state.originalHeight}")
                                    }
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = stringResource(R.string.on_device_native_badge),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                // Compression Mode
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(R.string.compression_mode_title),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = state.photoCompressionMode == PhotoCompressionMode.QUALITY,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.setPhotoCompressionMode(PhotoCompressionMode.QUALITY)
                            },
                            label = { Text(stringResource(R.string.mode_quality), fontWeight = FontWeight.Bold) }
                        )
                        FilterChip(
                            selected = state.photoCompressionMode == PhotoCompressionMode.TARGET_SIZE,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.setPhotoCompressionMode(PhotoCompressionMode.TARGET_SIZE)
                            },
                            label = { Text(stringResource(R.string.target_size), fontWeight = FontWeight.Bold) }
                        )
                        FilterChip(
                            selected = state.photoCompressionMode == PhotoCompressionMode.LOSSLESS,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.setPhotoCompressionMode(PhotoCompressionMode.LOSSLESS)
                            },
                            label = { Text(stringResource(R.string.mode_lossless), fontWeight = FontWeight.Bold) }
                        )
                    }
                }

                // Mode-specific controls
                when (state.photoCompressionMode) {
                    PhotoCompressionMode.QUALITY -> {
                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    stringResource(R.string.photo_quality_label),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    "${state.photoQuality}%",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Slider(
                                value = state.photoQuality.toFloat(),
                                onValueChange = { viewModel.setPhotoQuality(it.toInt()) },
                                valueRange = 10f..100f
                            )
                        }
                    }

                    PhotoCompressionMode.TARGET_SIZE -> {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                stringResource(R.string.target_size_presets_photo),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
                            val presets = listOf(
                                100f to TargetSizeUnit.KB,
                                250f to TargetSizeUnit.KB,
                                500f to TargetSizeUnit.KB,
                                1f to TargetSizeUnit.MB,
                                2f to TargetSizeUnit.MB,
                                5f to TargetSizeUnit.MB
                            )
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                presets.forEach { (value, unit) ->
                                    val selected = state.photoTargetSizeValue == value && state.photoTargetSizeUnit == unit
                                    FilterChip(
                                        selected = selected,
                                        onClick = {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            viewModel.setPhotoTargetSize(value, unit)
                                        },
                                        label = {
                                            Text(
                                                "${value.toInt()} ${unit.label}",
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = customSizeText,
                                    onValueChange = { input ->
                                        customSizeText = input
                                        input.toFloatOrNull()?.takeIf { it > 0f }?.let {
                                            viewModel.setPhotoTargetSize(it, state.photoTargetSizeUnit)
                                        }
                                    },
                                    label = { Text(stringResource(R.string.custom_target_size)) },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.weight(1f)
                                )
                                TargetSizeUnit.entries.forEach { unit ->
                                    FilterChip(
                                        selected = state.photoTargetSizeUnit == unit,
                                        onClick = {
                                            viewModel.setPhotoTargetSize(state.photoTargetSizeValue, unit)
                                        },
                                        label = { Text(unit.label, fontWeight = FontWeight.Bold) }
                                    )
                                }
                            }
                        }
                    }

                    PhotoCompressionMode.LOSSLESS -> {
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    Icons.Outlined.CheckCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                                Text(
                                    text = stringResource(R.string.photo_lossless_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }
                    }
                }

                // Output Format
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(R.string.output_format_label),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                    val formats = when (state.photoCompressionMode) {
                        PhotoCompressionMode.LOSSLESS -> listOf(PhotoOutputFormat.WEBP_LOSSLESS, PhotoOutputFormat.PNG)
                        PhotoCompressionMode.TARGET_SIZE -> listOf(PhotoOutputFormat.JPEG, PhotoOutputFormat.WEBP_LOSSY)
                        PhotoCompressionMode.QUALITY -> PhotoOutputFormat.entries
                    }
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        formats.forEach { fmt ->
                            FilterChip(
                                selected = state.photoOutputFormat == fmt,
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    viewModel.setPhotoOutputFormat(fmt)
                                },
                                label = { Text(fmt.displayName, fontWeight = FontWeight.Bold) }
                            )
                        }
                    }
                }

                // On-Device Photo Background Remover
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            Icons.Outlined.AutoFixHigh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            stringResource(R.string.background_remover_title),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PhotoBackgroundMode.entries.forEach { bgMode ->
                            FilterChip(
                                selected = state.photoBackgroundMode == bgMode,
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    viewModel.setPhotoBackgroundMode(bgMode)
                                },
                                label = { Text(bgMode.displayName, fontWeight = FontWeight.Bold) }
                            )
                        }
                    }
                }

                // Max Resolution
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(R.string.max_resolution_label),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                    val dims = listOf(0 to "Original", 2048 to "2048px", 1600 to "1600px", 1080 to "1080px", 720 to "720px")
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        dims.forEach { (dim, label) ->
                            FilterChip(
                                selected = state.photoMaxDimension == dim,
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    viewModel.setPhotoMaxDimension(dim)
                                },
                                label = { Text(label, fontWeight = FontWeight.Bold) }
                            )
                        }
                    }
                }
            }

            // Bottom Action Bar
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                val interactionSource = remember { MutableInteractionSource() }
                Button(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        viewModel.startCompression(context)
                    },
                    interactionSource = interactionSource,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .expressiveScale(interactionSource),
                    shape = RoundedCornerShape(24.dp)
                ) {
                    Icon(Icons.Outlined.Compress, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (state.photoBackgroundMode != PhotoBackgroundMode.KEEP) {
                            stringResource(R.string.process_photo_action)
                        } else {
                            stringResource(R.string.start_compression)
                        },
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
