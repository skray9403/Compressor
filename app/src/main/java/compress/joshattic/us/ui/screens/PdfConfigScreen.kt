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
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Compress
import androidx.compose.material.icons.outlined.PictureAsPdf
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
import compress.joshattic.us.engine.PdfCompressionEngine
import compress.joshattic.us.model.CompressorUiState
import compress.joshattic.us.model.PdfCompressionMode
import compress.joshattic.us.model.TargetSizeUnit
import compress.joshattic.us.utils.expressiveScale
import compress.joshattic.us.utils.formatDetailedFileSize
import compress.joshattic.us.viewmodel.CompressorViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun PdfConfigScreen(
    state: CompressorUiState,
    viewModel: CompressorViewModel,
    context: Context
) {
    val haptics = LocalHapticFeedback.current
    var firstPagePreview by remember(state.selectedUri) { mutableStateOf<ImageBitmap?>(null) }
    var customSizeText by remember(state.pdfTargetSizeValue, state.pdfTargetSizeUnit) {
        mutableStateOf(
            if (state.pdfTargetSizeValue % 1f == 0f) {
                state.pdfTargetSizeValue.toInt().toString()
            } else {
                state.pdfTargetSizeValue.toString()
            }
        )
    }

    LaunchedEffect(state.selectedUri) {
        val uri = state.selectedUri ?: return@LaunchedEffect
        withContext(Dispatchers.IO) {
            val bmp = PdfCompressionEngine.renderFirstPagePreview(context, uri, maxWidthPx = 480)
            firstPagePreview = bmp?.asImageBitmap()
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
                // Header PDF Summary Card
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
                                .size(width = 64.dp, height = 84.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                            contentAlignment = Alignment.Center
                        ) {
                            if (firstPagePreview != null) {
                                Image(
                                    bitmap = firstPagePreview!!,
                                    contentDescription = null,
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop
                                )
                            } else {
                                Icon(
                                    Icons.Outlined.PictureAsPdf,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = state.originalName ?: stringResource(R.string.pdf_label),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = buildString {
                                    append(formatDetailedFileSize(state.originalSize))
                                    if (state.pdfPageCount > 0) {
                                        append(" • ${state.pdfPageCount} ${if (state.pdfPageCount == 1) "page" else "pages"}")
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

                // PDF Compression Mode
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
                            selected = state.pdfCompressionMode == PdfCompressionMode.BALANCED,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.setPdfCompressionMode(PdfCompressionMode.BALANCED)
                            },
                            label = { Text(stringResource(R.string.slider_balanced), fontWeight = FontWeight.Bold) }
                        )
                        FilterChip(
                            selected = state.pdfCompressionMode == PdfCompressionMode.TARGET_SIZE,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.setPdfCompressionMode(PdfCompressionMode.TARGET_SIZE)
                            },
                            label = { Text(stringResource(R.string.target_size), fontWeight = FontWeight.Bold) }
                        )
                        FilterChip(
                            selected = state.pdfCompressionMode == PdfCompressionMode.LOSSLESS,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.setPdfCompressionMode(PdfCompressionMode.LOSSLESS)
                            },
                            label = { Text(stringResource(R.string.mode_lossless), fontWeight = FontWeight.Bold) }
                        )
                    }
                }

                when (state.pdfCompressionMode) {
                    PdfCompressionMode.BALANCED -> {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    stringResource(R.string.pdf_quality_label),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    "${state.pdfQuality}%",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Slider(
                                value = state.pdfQuality.toFloat(),
                                onValueChange = { viewModel.setPdfQuality(it.toInt()) },
                                valueRange = 20f..95f
                            )
                        }
                    }

                    PdfCompressionMode.TARGET_SIZE -> {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                stringResource(R.string.target_size_presets_pdf),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
                            val presets = listOf(
                                500f to TargetSizeUnit.KB,
                                1f to TargetSizeUnit.MB,
                                2f to TargetSizeUnit.MB,
                                5f to TargetSizeUnit.MB,
                                10f to TargetSizeUnit.MB
                            )
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                presets.forEach { (value, unit) ->
                                    val selected = state.pdfTargetSizeValue == value && state.pdfTargetSizeUnit == unit
                                    FilterChip(
                                        selected = selected,
                                        onClick = {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            viewModel.setPdfTargetSize(value, unit)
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
                                            viewModel.setPdfTargetSize(it, state.pdfTargetSizeUnit)
                                        }
                                    },
                                    label = { Text(stringResource(R.string.custom_target_size)) },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.weight(1f)
                                )
                                TargetSizeUnit.entries.forEach { unit ->
                                    FilterChip(
                                        selected = state.pdfTargetSizeUnit == unit,
                                        onClick = {
                                            viewModel.setPdfTargetSize(state.pdfTargetSizeValue, unit)
                                        },
                                        label = { Text(unit.label, fontWeight = FontWeight.Bold) }
                                    )
                                }
                            }
                        }
                    }

                    PdfCompressionMode.LOSSLESS -> {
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
                                    text = stringResource(R.string.pdf_lossless_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }
                    }
                }

                // Page Resolution (DPI) — applicable for Balanced & Lossless
                if (state.pdfCompressionMode != PdfCompressionMode.TARGET_SIZE) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            stringResource(R.string.pdf_dpi_label),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                        val dpis = listOf(72, 96, 120, 150, 200)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            dpis.forEach { dpi ->
                                FilterChip(
                                    selected = state.pdfDpi == dpi,
                                    onClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        viewModel.setPdfDpi(dpi)
                                    },
                                    label = { Text("$dpi DPI", fontWeight = FontWeight.Bold) }
                                )
                            }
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
                        stringResource(R.string.start_compression),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
