package compress.joshattic.us.ui.screens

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
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
fun EmptyScreen(
    totalSaved: String,
    showStorageSaved: Boolean = true,
    onPick: () -> Unit,
    onPickPhoto: () -> Unit,
    onPickPdf: () -> Unit,
    onRemoveBackground: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("Choose a tool", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text("Compress media and remove image backgrounds", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(24.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ToolCard(
                modifier = Modifier.weight(1f),
                title = "Video",
                subtitle = "Compress video",
                icon = { Icon(Icons.Default.Movie, contentDescription = null, modifier = Modifier.size(30.dp)) },
                onClick = onPick
            )
            ToolCard(
                modifier = Modifier.weight(1f),
                title = "Photo",
                subtitle = "JPG and PNG",
                icon = { Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(30.dp)) },
                onClick = onPickPhoto
            )
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ToolCard(
                modifier = Modifier.weight(1f),
                title = "PDF",
                subtitle = "Reduce file size",
                icon = { Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(30.dp)) },
                onClick = onPickPdf
            )
            ToolCard(
                modifier = Modifier.weight(1f),
                title = "Background",
                subtitle = "Transparent PNG",
                icon = { Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(30.dp)) },
                onClick = onRemoveBackground
            )
        }
        if (showStorageSaved && totalSaved != "0.0 MB" && totalSaved != "0 MB") {
            Spacer(Modifier.height(32.dp))
            Text("Video compression saved $totalSaved", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ToolCard(
    modifier: Modifier,
    title: String,
    subtitle: String,
    icon: @Composable () -> Unit,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        modifier = modifier.height(156.dp),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
    ) {
        Column(
            Modifier.fillMaxSize().padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.Start
        ) {
            icon()
            Column {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
