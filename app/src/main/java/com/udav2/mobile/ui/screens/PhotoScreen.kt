package com.udav2.mobile.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Gradient
import androidx.compose.material.icons.filled.InvertColors
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.udav2.mobile.model.ColormapInfo
import com.udav2.mobile.model.DepthViewMode
import com.udav2.mobile.model.InferenceResolution
import com.udav2.mobile.ui.PhotoUiState
import com.udav2.mobile.ui.components.ColormapPickerSheet
import com.udav2.mobile.ui.components.ColormapStrip
import com.udav2.mobile.ui.components.DepthComparisonSlider
import com.udav2.mobile.ui.theme.StudioBorder
import com.udav2.mobile.ui.theme.StudioSurface
import com.udav2.mobile.ui.theme.StudioSurfaceElevated
import com.udav2.mobile.ui.theme.StudioTextPrimary
import com.udav2.mobile.ui.theme.StudioTextSecondary
import com.udav2.mobile.ui.theme.UdavOrange
import com.udav2.mobile.ui.theme.UdavTeal

@Composable
fun PhotoScreen(
    state: PhotoUiState,
    selectedColormap: ColormapInfo,
    defaultColormaps: List<ColormapInfo>,
    allColormaps: List<ColormapInfo>,
    onPickPhoto: (Uri) -> Unit,
    onOpenCameraTab: () -> Unit,
    onSelectColormap: (ColormapInfo) -> Unit,
    onSetViewMode: (DepthViewMode) -> Unit,
    onSetResolution: (InferenceResolution) -> Unit,
    onToggleInvert: () -> Unit,
    autoCleanEnabled: Boolean,
    onToggleAutoClean: (Boolean) -> Unit,
    onExport8BitColor: () -> Unit,
    onExport8BitGray: () -> Unit,
    onExport16Bit: () -> Unit,
    onExportAllDefault: () -> Unit,
    onShare: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    var showAllColormaps by remember { mutableStateOf(false) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onPickPhoto(uri)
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
        if (state.originalBitmap == null) {
            EmptyPhotoHero(
                onPickGallery = {
                    photoPickerLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                onOpenCamera = onOpenCameraTab
            )
        } else {
            // Top source action bar + timing telemetry
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Gallery", fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = onOpenCameraTab,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Camera", fontSize = 12.sp)
                    }
                }

                state.depthResult?.let { dr ->
                    Text(
                        text = "${dr.depthWidth}×${dr.depthHeight} • ${dr.inferenceTimeMs}ms",
                        color = UdavTeal,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF102A28))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            // Interactive comparison canvas
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(340.dp),
                contentAlignment = Alignment.Center
            ) {
                DepthComparisonSlider(
                    originalBitmap = state.originalBitmap,
                    depthBitmap = state.colorizedBitmap,
                    grayscaleBitmap = state.grayscaleBitmap,
                    viewMode = state.viewMode,
                    colormapName = selectedColormap.name,
                    modifier = Modifier.fillMaxSize()
                )

                if (state.isProcessing) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.Black.copy(alpha = 0.58f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(color = UdavOrange, strokeWidth = 3.dp)
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = "Running Depth Anything V2...",
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            // View mode + invert chips
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                DepthViewMode.entries.forEach { mode ->
                    FilterChip(
                        selected = state.viewMode == mode,
                        onClick = { onSetViewMode(mode) },
                        label = { Text(mode.label, fontSize = 11.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = UdavOrange,
                            selectedLabelColor = Color.White
                        ),
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Colormap strip
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(StudioSurface)
                    .border(1.dp, StudioBorder, RoundedCornerShape(14.dp))
                    .padding(12.dp)
            ) {
                ColormapStrip(
                    defaultColormaps = defaultColormaps,
                    selectedColormap = selectedColormap,
                    totalCount = allColormaps.size,
                    onSelect = onSelectColormap,
                    onOpenAllSheet = { showAllColormaps = true }
                )

                Spacer(Modifier.height(10.dp))

                // Resolution + Invert row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        InferenceResolution.entries.forEach { res ->
                            FilterChip(
                                selected = state.resolution == res,
                                onClick = { onSetResolution(res) },
                                label = { Text(res.label, fontSize = 11.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = StudioSurfaceElevated,
                                    selectedLabelColor = UdavTeal
                                )
                            )
                        }
                    }
                    FilterChip(
                        selected = state.invertDepth,
                        onClick = onToggleInvert,
                        leadingIcon = {
                            Icon(Icons.Default.InvertColors, contentDescription = null, modifier = Modifier.size(14.dp))
                        },
                        label = { Text("Invert", fontSize = 11.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = UdavTeal,
                            selectedLabelColor = Color.Black
                        )
                    )
                }

                Spacer(Modifier.height(6.dp))

                FilterChip(
                    selected = autoCleanEnabled,
                    enabled = state.depthResult != null && !state.isProcessing,
                    onClick = { onToggleAutoClean(!autoCleanEnabled) },
                    leadingIcon = {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(15.dp))
                    },
                    label = {
                        Text(
                            text = if (autoCleanEnabled) "AI Auto Detail & Clean: ON (Tap to compare raw)"
                            else "AI Auto Detail & Clean (Edge-Snap + Despeckle)",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = UdavTeal,
                        selectedLabelColor = Color(0xFF042F2E)
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Export Actions Card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(StudioSurface)
                    .border(1.dp, StudioBorder, RoundedCornerShape(14.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Export Depth Map",
                    color = StudioTextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )

                val canExport = state.depthResult != null && !state.isProcessing && !state.isExporting

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onExport8BitColor,
                        enabled = canExport,
                        colors = ButtonDefaults.buttonColors(containerColor = UdavOrange),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("8-bit Color", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }

                    OutlinedButton(
                        onClick = onExport8BitGray,
                        enabled = canExport,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Gradient, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("8-bit Gray", fontSize = 12.sp)
                    }
                }

                // True 16-bit Bas-Relief Export Button
                Button(
                    onClick = onExport16Bit,
                    enabled = canExport,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = UdavTeal,
                        contentColor = Color(0xFF042F2E)
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Layers, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Save True 16-bit PNG (3D Bas-Relief / Blender)",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { onShare(false) },
                        enabled = canExport,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Share Image", fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = onExportAllDefault,
                        enabled = canExport,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Collections, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Save All 20", fontSize = 12.sp)
                    }
                }

                if (state.isExporting) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(
                            color = UdavTeal,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                        Text("Writing PNG to Gallery...", color = StudioTextSecondary, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyPhotoHero(
    onPickGallery: () -> Unit,
    onOpenCamera: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(StudioSurface)
            .border(1.dp, StudioBorder, RoundedCornerShape(20.dp))
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF2B1B18)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.AutoAwesome,
                contentDescription = null,
                tint = UdavOrange,
                modifier = Modifier.size(34.dp)
            )
        }
        Spacer(Modifier.height(16.dp))
        Text(
            text = "Upgraded Depth Anything V2",
            color = StudioTextPrimary,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "On-device monocular depth estimation running 100% offline on your phone. Pick a photo or shoot with your camera to get started.",
            color = StudioTextSecondary,
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
            lineHeight = 19.sp
        )

        Spacer(Modifier.height(20.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = onPickGallery,
                colors = ButtonDefaults.buttonColors(containerColor = UdavOrange),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
            ) {
                Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Pick Photo", fontWeight = FontWeight.SemiBold)
            }

            OutlinedButton(
                onClick = onOpenCamera,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
            ) {
                Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Camera", fontWeight = FontWeight.SemiBold)
            }
        }

        Spacer(Modifier.height(20.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FeatureChipBadge("147 Palettes", Modifier.weight(1f))
            FeatureChipBadge("16-bit PNG", Modifier.weight(1f))
            FeatureChipBadge("Offline AI", Modifier.weight(1f))
        }
    }
}

@Composable
private fun FeatureChipBadge(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(StudioSurfaceElevated)
            .border(1.dp, StudioBorder, RoundedCornerShape(10.dp))
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = UdavTeal,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}
