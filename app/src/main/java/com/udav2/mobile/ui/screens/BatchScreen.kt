package com.udav2.mobile.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.udav2.mobile.model.BatchProgress
import com.udav2.mobile.model.ColormapInfo
import com.udav2.mobile.model.InferenceResolution
import com.udav2.mobile.ui.components.ColormapPickerSheet
import com.udav2.mobile.ui.components.ColormapStrip
import com.udav2.mobile.ui.theme.StudioBorder
import com.udav2.mobile.ui.theme.StudioSurface
import com.udav2.mobile.ui.theme.StudioSurfaceElevated
import com.udav2.mobile.ui.theme.StudioTextPrimary
import com.udav2.mobile.ui.theme.StudioTextSecondary
import com.udav2.mobile.ui.theme.UdavOrange
import com.udav2.mobile.ui.theme.UdavTeal

@Composable
fun BatchScreen(
    selectedUris: List<Uri>,
    progress: BatchProgress,
    selectedColormap: ColormapInfo,
    defaultColormaps: List<ColormapInfo>,
    allColormaps: List<ColormapInfo>,
    onSelectUris: (List<Uri>) -> Unit,
    onSelectColormap: (ColormapInfo) -> Unit,
    onStartBatch: (InferenceResolution, Boolean, Boolean, Boolean, Boolean) -> Unit,
    onCancelBatch: () -> Unit,
    modifier: Modifier = Modifier
) {
    var resolution by remember { mutableStateOf(InferenceResolution.BALANCED) }
    var saveColor by remember { mutableStateOf(true) }
    var saveGray8 by remember { mutableStateOf(true) }
    var saveGray16 by remember { mutableStateOf(true) }
    var invertDepth by remember { mutableStateOf(false) }
    var showAllColormaps by remember { mutableStateOf(false) }

    val multiPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 50)
    ) { uris ->
        if (uris.isNotEmpty()) onSelectUris(uris)
    }

    if (showAllColormaps) {
        ColormapPickerSheet(
            allColormaps = allColormaps,
            defaultColormaps = defaultColormaps,
            selectedColormap = selectedColormap,
            onSelect = onSelectColormap,
            onDismiss = { showAllColormaps = false }
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Picker card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(StudioSurface)
                .border(1.dp, StudioBorder, RoundedCornerShape(14.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Batch Image Depth",
                        color = StudioTextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (selectedUris.isEmpty()) "Select up to 50 photos to process offline"
                        else "${selectedUris.size} photos queued",
                        color = if (selectedUris.isEmpty()) StudioTextSecondary else UdavTeal,
                        fontSize = 12.sp
                    )
                }

                Button(
                    onClick = {
                        multiPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    enabled = !progress.isRunning,
                    colors = ButtonDefaults.buttonColors(containerColor = UdavOrange),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Default.Collections, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (selectedUris.isEmpty()) "Select Photos" else "Change")
                }
            }
        }

        // Colormap + Resolution + Formats card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(StudioSurface)
                .border(1.dp, StudioBorder, RoundedCornerShape(14.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ColormapStrip(
                defaultColormaps = defaultColormaps,
                selectedColormap = selectedColormap,
                totalCount = allColormaps.size,
                onSelect = onSelectColormap,
                onOpenAllSheet = { showAllColormaps = true }
            )

            Text("Inference Size", color = StudioTextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                InferenceResolution.entries.forEach { res ->
                    FilterChip(
                        selected = resolution == res,
                        onClick = { resolution = res },
                        enabled = !progress.isRunning,
                        label = { Text(res.label, fontSize = 11.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = UdavOrange,
                            selectedLabelColor = Color.White
                        )
                    )
                }
            }

            Text("Output Formats (saved to Pictures/DepthAnythingV2)", color = StudioTextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            BatchCheckboxRow("8-bit Colorized PNG (${selectedColormap.name})", saveColor, !progress.isRunning) { saveColor = it }
            BatchCheckboxRow("8-bit Grayscale PNG", saveGray8, !progress.isRunning) { saveGray8 = it }
            BatchCheckboxRow("16-bit Grayscale PNG (3D Bas-Relief / Blender)", saveGray16, !progress.isRunning) { saveGray16 = it }
            BatchCheckboxRow("Invert Depth (Near ↔ Far)", invertDepth, !progress.isRunning) { invertDepth = it }
        }

        // Start / Cancel button
        val canRun = selectedUris.isNotEmpty() && (saveColor || saveGray8 || saveGray16)
        if (progress.isRunning) {
            OutlinedButton(
                onClick = onCancelBatch,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Icon(Icons.Default.Cancel, contentDescription = null, tint = UdavOrange)
                Spacer(Modifier.width(8.dp))
                Text("Cancel Batch (${progress.currentIndex}/${progress.totalCount})", color = UdavOrange)
            }
        } else {
            Button(
                onClick = { onStartBatch(resolution, saveColor, saveGray8, saveGray16, invertDepth) },
                enabled = canRun,
                colors = ButtonDefaults.buttonColors(containerColor = UdavOrange),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Compute Depth for Batch (${selectedUris.size})", fontWeight = FontWeight.Bold)
            }
        }

        // Live Progress & Preview
        if (progress.isRunning || progress.logs.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(StudioSurface)
                    .border(1.dp, StudioBorder, RoundedCornerShape(14.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (progress.totalCount > 0) {
                    val fraction = progress.currentIndex.toFloat() / progress.totalCount.toFloat()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = if (progress.isRunning) "Processing ${progress.currentFileName}..."
                            else "Batch finished (${progress.savedCount} files saved)",
                            color = StudioTextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "${progress.currentIndex}/${progress.totalCount}",
                            color = UdavTeal,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    LinearProgressIndicator(
                        progress = { fraction.coerceIn(0f, 1f) },
                        color = UdavOrange,
                        trackColor = StudioSurfaceElevated,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                    )
                }

                progress.previewBitmap?.let { bmp ->
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Latest batch depth preview",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(180.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.Black)
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(StudioSurfaceElevated)
                        .padding(10.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        progress.logs.takeLast(12).forEach { line ->
                            Text(
                                text = line,
                                color = StudioTextSecondary,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BatchCheckboxRow(
    label: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            colors = CheckboxDefaults.colors(checkedColor = UdavTeal, checkmarkColor = Color.Black)
        )
        Text(text = label, color = StudioTextPrimary, fontSize = 13.sp)
    }
}
