package com.udav2.mobile.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Hd
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.udav2.mobile.model.AutoCleanPreset
import com.udav2.mobile.model.DepthModelVariant
import com.udav2.mobile.model.ReliefFrameMode
import com.udav2.mobile.model.ReliefMaterial
import com.udav2.mobile.model.ReliefSettings
import com.udav2.mobile.model.SculptBrushMode
import com.udav2.mobile.model.StlMeshDensity
import com.udav2.mobile.ui.PhotoUiState
import com.udav2.mobile.ui.ReliefStudioState
import com.udav2.mobile.ui.components.Relief3DView
import com.udav2.mobile.ui.components.SculptCanvas
import com.udav2.mobile.ui.theme.StudioBorder
import com.udav2.mobile.ui.theme.StudioSurface
import com.udav2.mobile.ui.theme.StudioSurfaceElevated
import com.udav2.mobile.ui.theme.StudioTextPrimary
import com.udav2.mobile.ui.theme.StudioTextSecondary
import com.udav2.mobile.ui.theme.UdavGold
import com.udav2.mobile.ui.theme.UdavOrange
import com.udav2.mobile.ui.theme.UdavTeal
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun ReliefStudioScreen(
    photoState: PhotoUiState,
    reliefState: ReliefStudioState,
    activeModel: DepthModelVariant,
    hdFusionEnabled: Boolean,
    onPickPhoto: (Uri) -> Unit,
    onOpenCameraTab: () -> Unit,
    onOpenModelManager: () -> Unit,
    onToggleHdFusion: (Boolean) -> Unit,
    onRunAutoClean: (AutoCleanPreset) -> Unit,
    onToggleAutoClean: (Boolean) -> Unit,
    onUpdateSettings: ((ReliefSettings) -> ReliefSettings) -> Unit,
    onSetMaterial: (ReliefMaterial) -> Unit,
    onSetLightAngle: (Float) -> Unit,
    onSetBrushMode: (SculptBrushMode) -> Unit,
    onSetBrushSize: (Float) -> Unit,
    onSetBrushStrength: (Float) -> Unit,
    onSculptStroke: (Float, Float, Boolean) -> Unit,
    onSculptStrokeFinished: () -> Unit,
    onUndoSculpt: () -> Unit,
    onResetSculpt: () -> Unit,
    onResetSettings: () -> Unit,
    onExportStl: (share: Boolean) -> Unit,
    onExportSculpted16Bit: () -> Unit,
    modifier: Modifier = Modifier
) {
    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onPickPhoto(uri)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // AI Engine Quality Bar (Model picker + Multi-Scale HD Fusion toggle)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(StudioSurface)
                .border(1.dp, StudioBorder, RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(StudioSurfaceElevated)
                    .clickable(onClick = onOpenModelManager)
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Icon(Icons.Default.Memory, contentDescription = null, tint = UdavTeal, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(6.dp))
                Column {
                    Text(
                        text = activeModel.displayName,
                        color = StudioTextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text("Tap for Base/Large ▾", color = UdavTeal, fontSize = 10.sp)
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Hd, contentDescription = null, tint = if (hdFusionEnabled) UdavOrange else StudioTextSecondary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Column {
                    Text("HD Fusion", color = StudioTextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Text("2×2 Detail Tiles", color = StudioTextSecondary, fontSize = 10.sp)
                }
                Spacer(Modifier.width(6.dp))
                Switch(
                    checked = hdFusionEnabled,
                    onCheckedChange = onToggleHdFusion,
                    colors = SwitchDefaults.colors(checkedTrackColor = UdavOrange)
                )
            }
        }

        if (photoState.originalBitmap == null) {
            EmptyReliefHero(
                onPickGallery = {
                    photoPicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                onOpenCamera = onOpenCameraTab,
                onOpenModels = onOpenModelManager
            )
            return@Column
        }

        // Source quick buttons + resolution telemetry
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        photoPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Photo", fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = onOpenCameraTab,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Camera", fontSize = 12.sp)
                }
            }

            photoState.depthResult?.let { dr ->
                Text(
                    text = "${dr.depthWidth}×${dr.depthHeight} • ${dr.modelLabel}",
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

        // --- 3D Interactive Viewport OR Live Finger Sculpt Canvas ---
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(340.dp),
            contentAlignment = Alignment.Center
        ) {
            val hMap = reliefState.processedHeightMap
            val dr = photoState.depthResult
            if (hMap != null && dr != null) {
                if (reliefState.brushMode == SculptBrushMode.NONE) {
                    val ratio = (reliefState.settings.reliefDepthMm / reliefState.settings.widthMm.coerceAtLeast(10f))
                    Relief3DView(
                        heightMap = hMap,
                        mapWidth = dr.depthWidth,
                        mapHeight = dr.depthHeight,
                        material = reliefState.material,
                        lightAngleDeg = reliefState.lightAngleDeg,
                        reliefDepthRatio = ratio,
                        versionKey = reliefState.meshVersionKey,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    val shaded = reliefState.shadedBitmap
                    if (shaded != null) {
                        SculptCanvas(
                            shadedBitmap = shaded,
                            brushMode = reliefState.brushMode,
                            brushRadiusNorm = reliefState.brushSizeNorm,
                            onBrushStroke = onSculptStroke,
                            onStrokeFinished = onSculptStrokeFinished,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(16.dp))
                        .background(StudioSurface)
                        .border(1.dp, StudioBorder, RoundedCornerShape(16.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Text("Computing 3D relief...", color = StudioTextSecondary, fontSize = 13.sp)
                }
            }

            if (photoState.isProcessing) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.Black.copy(alpha = 0.65f)),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = UdavOrange, strokeWidth = 3.dp)
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = photoState.processingStage ?: "Running AI Depth...",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        // --- AI Auto Detail & Clean Card ---
        val autoOn = reliefState.settings.autoCleanEnabled
        val activePreset = reliefState.settings.autoCleanPreset
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(if (autoOn) Color(0xFF152524) else StudioSurface)
                .border(
                    width = if (autoOn) 1.5.dp else 1.dp,
                    color = if (autoOn) UdavTeal else StudioBorder,
                    shape = RoundedCornerShape(14.dp)
                )
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = if (autoOn) UdavTeal else UdavGold,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Column {
                        Text(
                            text = "VQ Smooth & AI Auto Clean",
                            color = StudioTextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Domain-transform polish • anti-zipper bevel • zero pitting",
                            color = StudioTextSecondary,
                            fontSize = 10.sp
                        )
                    }
                }
                Switch(
                    checked = autoOn,
                    enabled = photoState.depthResult != null && !photoState.isProcessing,
                    onCheckedChange = onToggleAutoClean,
                    colors = SwitchDefaults.colors(checkedTrackColor = UdavTeal)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AutoCleanPreset.entries.forEach { preset ->
                    val isSelected = autoOn && activePreset == preset
                    FilterChip(
                        selected = isSelected,
                        enabled = photoState.depthResult != null && !photoState.isProcessing,
                        onClick = { onRunAutoClean(preset) },
                        label = {
                            Text(
                                text = preset.label,
                                fontSize = 11.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = UdavTeal,
                            selectedLabelColor = Color(0xFF042F2E)
                        ),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // --- Orbit 3D vs Finger Sculpt Brushes ---
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(StudioSurface)
                .border(1.dp, StudioBorder, RoundedCornerShape(14.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (reliefState.brushMode == SculptBrushMode.NONE) Icons.Default.ViewInAr else Icons.Default.Brush,
                        contentDescription = null,
                        tint = UdavOrange,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("3D View & Finger Sculpt", color = StudioTextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }

                if (reliefState.canUndoSculpt || reliefState.hasSculptEdits) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(
                            onClick = onUndoSculpt,
                            enabled = reliefState.canUndoSculpt,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.height(30.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo", modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Undo", fontSize = 11.sp)
                        }
                        OutlinedButton(
                            onClick = onResetSculpt,
                            enabled = reliefState.hasSculptEdits,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.height(30.dp)
                        ) {
                            Text("Clear", fontSize = 11.sp)
                        }
                    }
                }
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(SculptBrushMode.entries) { mode ->
                    FilterChip(
                        selected = reliefState.brushMode == mode,
                        onClick = { onSetBrushMode(mode) },
                        label = { Text(mode.label, fontSize = 11.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = if (mode == SculptBrushMode.NONE) UdavTeal else UdavOrange,
                            selectedLabelColor = if (mode == SculptBrushMode.NONE) Color(0xFF042F2E) else Color.White
                        )
                    )
                }
            }

            if (reliefState.brushMode != SculptBrushMode.NONE) {
                LabeledSlider(
                    label = "Brush Size",
                    valueText = "${(reliefState.brushSizeNorm * 100).roundToInt()}%",
                    value = reliefState.brushSizeNorm,
                    range = 0.03f..0.22f,
                    onValueChange = onSetBrushSize
                )
                LabeledSlider(
                    label = "Brush Strength",
                    valueText = "${(reliefState.brushStrength * 100).roundToInt()}%",
                    value = reliefState.brushStrength,
                    range = 0.15f..1.0f,
                    onValueChange = onSetBrushStrength
                )
            }

            // Material Swatches + Raking Light Slider
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(ReliefMaterial.entries) { mat ->
                    val isSel = reliefState.material == mat
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isSel) Color(0xFF281C1C) else StudioSurfaceElevated)
                            .border(1.dp, if (isSel) UdavOrange else StudioBorder, RoundedCornerShape(10.dp))
                            .clickable { onSetMaterial(mat) }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .background(Color(mat.baseR, mat.baseG, mat.baseB))
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = mat.label,
                            color = if (isSel) Color.White else StudioTextSecondary,
                            fontSize = 11.sp,
                            fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }

            LabeledSlider(
                label = "Raking Light Angle",
                valueText = "${reliefState.lightAngleDeg.roundToInt()}°",
                value = reliefState.lightAngleDeg,
                range = 0f..360f,
                accentColor = UdavGold,
                onValueChange = onSetLightAngle
            )
        }

        // --- VistaSculpt CNC Relief Shaping Controls ---
        val s = reliefState.settings
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(StudioSurface)
                .border(1.dp, StudioBorder, RoundedCornerShape(14.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Relief Shaping (VistaSculpt Controls)", color = StudioTextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onResetSettings)
                        .padding(horizontal = 6.dp, vertical = 3.dp)
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = "Reset", tint = StudioTextSecondary, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Reset", color = StudioTextSecondary, fontSize = 11.sp)
                }
            }

            LabeledSlider(
                label = "VQ Smooth Polish (Creamy CNC Surface)",
                valueText = "${(s.vqPolish * 100).roundToInt()}%",
                value = s.vqPolish,
                range = 0f..1.0f,
                accentColor = UdavTeal,
                onValueChange = { v -> onUpdateSettings { it.copy(vqPolish = v) } }
            )
            LabeledSlider(
                label = "Z-Limit (Flatten Background)",
                valueText = "${(s.zLimit * 100).roundToInt()}%",
                value = s.zLimit,
                range = 0f..0.75f,
                onValueChange = { v -> onUpdateSettings { it.copy(zLimit = v) } }
            )
            LabeledSlider(
                label = "Fine Micro-Detail (Safe Sculpt Boost)",
                valueText = "${(s.fineDetail * 100).roundToInt()}%",
                value = s.fineDetail,
                range = 0f..1.0f,
                accentColor = UdavTeal,
                onValueChange = { v -> onUpdateSettings { it.copy(fineDetail = v) } }
            )
            LabeledSlider(
                label = "Final Ball-Nose Polish",
                valueText = "${(s.smoothStrength * 100).roundToInt()}%",
                value = s.smoothStrength,
                range = 0f..1.0f,
                onValueChange = { v -> onUpdateSettings { it.copy(smoothStrength = v) } }
            )
            LabeledSlider(
                label = "Depth Curve (Gamma)",
                valueText = String.format(Locale.US, "%.2f", s.gamma),
                value = s.gamma,
                range = 0.35f..2.40f,
                onValueChange = { v -> onUpdateSettings { it.copy(gamma = v) } }
            )
            LabeledSlider(
                label = "Relief Contrast",
                valueText = String.format(Locale.US, "%.2f", s.contrast),
                value = s.contrast,
                range = 0.55f..1.85f,
                onValueChange = { v -> onUpdateSettings { it.copy(contrast = v) } }
            )

            Spacer(Modifier.height(2.dp))
            Text("CNC Plaque / Medallion Border", color = StudioTextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(ReliefFrameMode.entries) { fm ->
                    FilterChip(
                        selected = s.frameMode == fm,
                        onClick = { onUpdateSettings { it.copy(frameMode = fm) } },
                        label = { Text(fm.label, fontSize = 11.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = UdavTeal,
                            selectedLabelColor = Color(0xFF042F2E)
                        )
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Invert Relief (Intaglio / Mold)", color = StudioTextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                Switch(
                    checked = s.invertDepth,
                    onCheckedChange = { inv -> onUpdateSettings { it.copy(invertDepth = inv) } },
                    colors = SwitchDefaults.colors(checkedTrackColor = UdavTeal)
                )
            }
        }

        // --- CNC Millimeter Sizing & Watertight STL Export ---
        val aspect = photoState.depthResult?.let { it.origWidth.toFloat() / it.origHeight.coerceAtLeast(1) } ?: 1f
        val computedHeightMm = s.widthMm / aspect

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(StudioSurface)
                .border(1.dp, UdavTeal.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "CNC Export (VCarve • Aspire • ArtCAM)",
                color = UdavTeal,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )

            LabeledSlider(
                label = "Carving Size (W × H)",
                valueText = "${s.widthMm.roundToInt()} × ${computedHeightMm.roundToInt()} mm",
                value = s.widthMm,
                range = 50f..400f,
                accentColor = UdavTeal,
                onValueChange = { v -> onUpdateSettings { it.copy(widthMm = v) } }
            )
            LabeledSlider(
                label = "Relief Height (Z-Depth)",
                valueText = "${s.reliefDepthMm.roundToInt()} mm",
                value = s.reliefDepthMm,
                range = 3f..40f,
                accentColor = UdavOrange,
                onValueChange = { v -> onUpdateSettings { it.copy(reliefDepthMm = v) } }
            )
            LabeledSlider(
                label = "Base Plate Thickness",
                valueText = "${s.baseThicknessMm.roundToInt()} mm",
                value = s.baseThicknessMm,
                range = 1f..20f,
                onValueChange = { v -> onUpdateSettings { it.copy(baseThicknessMm = v) } }
            )

            Text("STL Mesh Resolution", color = StudioTextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                StlMeshDensity.entries.forEach { d ->
                    FilterChip(
                        selected = s.stlDensity == d,
                        onClick = { onUpdateSettings { it.copy(stlDensity = d) } },
                        label = { Text(d.name.lowercase().replaceFirstChar { it.uppercase() }, fontSize = 11.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = StudioSurfaceElevated,
                            selectedLabelColor = UdavTeal
                        ),
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            val canExport = reliefState.processedHeightMap != null && !photoState.isProcessing && !photoState.isExporting

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { onExportStl(false) },
                    enabled = canExport,
                    colors = ButtonDefaults.buttonColors(containerColor = UdavTeal, contentColor = Color(0xFF042F2E)),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1.3f)
                ) {
                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Save CNC .STL", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }

                OutlinedButton(
                    onClick = { onExportStl(true) },
                    enabled = canExport,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Share .STL", fontSize = 12.sp)
                }
            }

            Button(
                onClick = onExportSculpted16Bit,
                enabled = canExport,
                colors = ButtonDefaults.buttonColors(containerColor = UdavOrange),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Layers, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(6.dp))
                Text("Save Shaped 16-bit PNG (Aspire / ArtCAM)", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }

            if (photoState.isExporting) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CircularProgressIndicator(color = UdavTeal, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                    Text("Generating watertight CNC file...", color = StudioTextSecondary, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun LabeledSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    accentColor: Color = UdavOrange,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, color = StudioTextSecondary, fontSize = 12.sp)
            Text(valueText, color = StudioTextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = accentColor,
                activeTrackColor = accentColor,
                inactiveTrackColor = StudioSurfaceElevated
            ),
            modifier = Modifier.height(30.dp)
        )
    }
}

@Composable
private fun EmptyReliefHero(
    onPickGallery: () -> Unit,
    onOpenCamera: () -> Unit,
    onOpenModels: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(StudioSurface)
            .border(1.dp, StudioBorder, RoundedCornerShape(20.dp))
            .padding(22.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF102A28)),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Default.ViewInAr, contentDescription = null, tint = UdavTeal, modifier = Modifier.size(34.dp))
        }
        Spacer(Modifier.height(14.dp))
        Text(
            text = "3D CNC Relief Studio",
            color = StudioTextPrimary,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Turn any photo into a carved 3D wood or stone bas-relief with Z-Limit background cut, micro-detail boost, finger sculpting, 3D orbit preview, and watertight .STL export for VCarve, Aspire & ArtCAM.",
            color = StudioTextSecondary,
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
            lineHeight = 19.sp
        )
        Spacer(Modifier.height(18.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = onPickGallery,
                colors = ButtonDefaults.buttonColors(containerColor = UdavTeal, contentColor = Color(0xFF042F2E)),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
            ) {
                Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Pick Photo", fontWeight = FontWeight.Bold)
            }
            OutlinedButton(
                onClick = onOpenCamera,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
            ) {
                Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Camera", fontWeight = FontWeight.SemiBold)
            }
        }
        Spacer(Modifier.height(10.dp))
        OutlinedButton(
            onClick = onOpenModels,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = UdavOrange, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Upgrade AI Model (Base 98MB / Large 331MB)", fontSize = 12.sp)
        }
    }
}
