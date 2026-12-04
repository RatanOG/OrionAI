package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.media.LocalCropRatio
import com.example.media.LocalPhotoEditParams
import com.example.media.LocalPhotoFilter
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElectricCyan
import kotlin.math.roundToInt

@Composable
fun LocalPhotoEditorSection(
    params: LocalPhotoEditParams,
    hasSourceBitmap: Boolean,
    isBusy: Boolean,
    onUpdateParams: ((LocalPhotoEditParams) -> LocalPhotoEditParams) -> Unit,
    onReset: () -> Unit,
    onApplyRender: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.35f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Unlimited On-Device Photo Studio",
                        style = MaterialTheme.typography.titleSmall,
                        color = ElectricCyan
                    )
                    Text(
                        text = "100% offline filters, crop, color grading & text overlays. Zero cloud quota.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(
                    onClick = onReset,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.testTag("local_photo_reset_button")
                ) {
                    Icon(Icons.Default.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Reset")
                }
            }

            Text("Filter Preset", style = MaterialTheme.typography.labelLarge)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(LocalPhotoFilter.entries) { filter ->
                    FilterChip(
                        selected = params.filter == filter,
                        onClick = { onUpdateParams { it.copy(filter = filter) } },
                        label = { Text(filter.label) }
                    )
                }
            }

            Text("Crop Aspect Ratio", style = MaterialTheme.typography.labelLarge)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(LocalCropRatio.entries) { ratio ->
                    FilterChip(
                        selected = params.cropRatio == ratio,
                        onClick = { onUpdateParams { it.copy(cropRatio = ratio) } },
                        label = { Text(ratio.label) }
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Brightness: ${params.brightness.roundToInt()}",
                    style = MaterialTheme.typography.labelMedium
                )
                Slider(
                    value = params.brightness,
                    onValueChange = { v -> onUpdateParams { it.copy(brightness = v) } },
                    valueRange = -60f..60f
                )

                Text(
                    text = "Contrast: ${String.format("%.2fx", params.contrast)}",
                    style = MaterialTheme.typography.labelMedium
                )
                Slider(
                    value = params.contrast,
                    onValueChange = { v -> onUpdateParams { it.copy(contrast = v) } },
                    valueRange = 0.5f..1.8f
                )

                Text(
                    text = "Saturation: ${String.format("%.2fx", params.saturation)}",
                    style = MaterialTheme.typography.labelMedium
                )
                Slider(
                    value = params.saturation,
                    onValueChange = { v -> onUpdateParams { it.copy(saturation = v) } },
                    valueRange = 0f..2f
                )

                Text(
                    text = "Vignette: ${(params.vignette * 100).roundToInt()}%",
                    style = MaterialTheme.typography.labelMedium
                )
                Slider(
                    value = params.vignette,
                    onValueChange = { v -> onUpdateParams { it.copy(vignette = v) } },
                    valueRange = 0f..1f
                )
            }

            OutlinedTextField(
                value = params.titleOverlay,
                onValueChange = { txt -> onUpdateParams { it.copy(titleOverlay = txt.take(60)) } },
                label = { Text("Poster Title Overlay (optional)") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("local_photo_title_input")
            )

            OutlinedTextField(
                value = params.subtitleOverlay,
                onValueChange = { txt -> onUpdateParams { it.copy(subtitleOverlay = txt.take(80)) } },
                label = { Text("Subtitle / Watermark (optional)") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("local_photo_subtitle_input")
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("TOP", "CENTER", "BOTTOM").forEach { pos ->
                    FilterChip(
                        selected = params.overlayPosition == pos,
                        onClick = { onUpdateParams { it.copy(overlayPosition = pos) } },
                        label = { Text(pos.lowercase().replaceFirstChar { it.uppercase() }) }
                    )
                }
            }

            Button(
                onClick = onApplyRender,
                enabled = hasSourceBitmap && !isBusy,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue, contentColor = Color.White),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("local_photo_apply_button")
            ) {
                Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (isBusy) "Rendering..." else "Render Local Edit (Unlimited)")
            }
        }
    }
}
