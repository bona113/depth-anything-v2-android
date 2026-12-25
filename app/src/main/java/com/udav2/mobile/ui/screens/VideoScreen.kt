package com.udav2.mobile.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.udav2.mobile.model.ColormapInfo
import com.udav2.mobile.model.DepthViewMode
import com.udav2.mobile.model.InferenceResolution
import com.udav2.mobile.model.VideoLayoutMode
import com.udav2.mobile.model.VideoProgress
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
import java.util.Locale

@Composable
fun VideoScreen(
    selectedVideoUri: Uri?,
    selectedVideoName: String?,
    progress: VideoProgress,
    selectedColormap: ColormapInfo,
    defaultColormaps: List<ColormapInfo>,
    allColormaps: List<ColormapInfo>,
    onSelectVideo: (Uri) -> Unit,
    onSelectColormap: (ColormapInfo) -> Unit,
    onStartVideo: (VideoLayoutMode, Int, InferenceResolution, Boolean, Boolean) -> Unit,
    onCancelVideo: () -> Unit,
    onPlayOutput: () -> Unit,
    onShareOutput: () -> Unit,
    modifier: Modifier = Modifier
) {
    var layoutMode by remember { mutableStateOf(VideoLayoutMode.COMBINED) }
    var targetFps by remember { mutableIntStateOf(15) }
    var resolution by remember { mutableStateOf(InferenceResolution.STANDARD) }
    var invertDepth by remember { mutableStateOf(false) }
    var temporalSmoothing by remember { mutableStateOf(true) }
    var showAllColormaps by remember { mutableStateOf(false) }

    val videoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onSelectVideo(uri)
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
        // Video picker card
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(StudioSurface)
                .border(1.dp, StudioBorder, RoundedCornerShape(14.dp))
                .padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Video Depth Processing",
                    color = StudioTextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = selectedVideoName ?: "Pick an MP4/MOV video from your phone",
                    color = if (selectedVideoUri == null) StudioTextSecondary else UdavTeal,
                    fontSize = 12.sp
                )
            }
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = {
                    videoPicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                    )
                },
                enabled = !progress.isRunning,
                colors = ButtonDefaults.buttonColors(containerColor = UdavOrange),
                shape = RoundedCornerShape(10.dp)
            ) {
                Icon(Icons.Default.VideoFile, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (selectedVideoUri == null) "Pick Video" else "Change")
            }
        }

        // Settings card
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

            Text("Video Output Layout", color = StudioTextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                VideoLayoutMode.entries.forEach { mode ->
                    FilterChip(
                        selected = layoutMode == mode,
                        onClick = { layoutMode = mode },
                        enabled = !progress.isRunning,
                        label = { Text(mode.label, fontSize = 11.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = UdavOrange,
                            selectedLabelColor = Color.White
                        ),
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Output FPS", color = StudioTextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(10, 15, 24).forEach { fps ->
                            FilterChip(
                                selected = targetFps == fps,
                                onClick = { targetFps = fps },
                                enabled = !progress.isRunning,
                                label = { Text("${fps}fps", fontSize = 11.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = StudioSurfaceElevated,
                                    selectedLabelColor = UdavTeal
                                )
                            )
                        }
                    }
                }
            }

            Text("AI Inference Size", color = StudioTextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(InferenceResolution.FAST, InferenceResolution.STANDARD, InferenceResolution.BALANCED).forEach { res ->
                    FilterChip(
                        selected = resolution == res,
                        onClick = { resolution = res },
                        enabled = !progress.isRunning,
                        label = { Text("${res.label} (${res.subtitle})", fontSize = 11.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = StudioSurfaceElevated,
                            selectedLabelColor = UdavTeal
                        )
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Temporal Anti-Flicker", color = StudioTextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text("Smooths depth min/max across frames", color = StudioTextSecondary, fontSize = 11.sp)
                }
                Switch(
                    checked = temporalSmoothing,
                    enabled = !progress.isRunning,
                    onCheckedChange = { temporalSmoothing = it },
                    colors = SwitchDefaults.colors(checkedTrackColor = UdavTeal)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Invert Depth", color = StudioTextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Switch(
                    checked = invertDepth,
                    enabled = !progress.isRunning,
                    onCheckedChange = { invertDepth = it },
                    colors = SwitchDefaults.colors(checkedTrackColor = UdavTeal)
                )
            }
        }

        // Start / Cancel
        if (progress.isRunning) {
            OutlinedButton(
                onClick = onCancelVideo,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Icon(Icons.Default.Cancel, contentDescription = null, tint = UdavOrange)
                Spacer(Modifier.width(8.dp))
                Text("Cancel Video Encoding", color = UdavOrange)
            }
        } else {
            Button(
                onClick = {
                    onStartVideo(layoutMode, targetFps, resolution, invertDepth, temporalSmoothing)
                },
                enabled = selectedVideoUri != null,
                colors = ButtonDefaults.buttonColors(containerColor = UdavOrange),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Icon(Icons.Default.Movie, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Render Depth Video (MP4)", fontWeight = FontWeight.Bold)
            }
        }

        progress.errorMessage?.let { err ->
            Text(
                text = err,
                color = UdavOrange,
                fontSize = 12.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF2B1414))
                    .padding(10.dp)
            )
        }

        // Live progress card
        if (progress.isRunning) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(StudioSurface)
                    .border(1.dp, StudioBorder, RoundedCornerShape(14.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val frac = if (progress.totalFrames > 0) progress.currentFrame.toFloat() / progress.totalFrames else 0f
                val fpsTxt = String.format(Locale.US, "%.1f", progress.fpsEstimate)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Frame ${progress.currentFrame} / ${progress.totalFrames}",
                        color = StudioTextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "$fpsTxt frames/s",
                        color = UdavTeal,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                LinearProgressIndicator(
                    progress = { frac.coerceIn(0f, 1f) },
                    color = UdavOrange,
                    trackColor = StudioSurfaceElevated,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                )
                progress.previewBitmap?.let { bmp ->
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Current video depth frame",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(210.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.Black)
                    )
                }
            }
        }

        // Completed video result with First-Frame Comparison Slider + Play/Share
        if (progress.isDone && progress.outputUri != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(StudioSurface)
                    .border(1.dp, UdavTeal, RoundedCornerShape(14.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Saved to Movies/DepthAnythingV2",
                    color = UdavTeal,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = progress.outputDisplayName ?: "depth_video.mp4",
                    color = StudioTextSecondary,
                    fontSize = 12.sp
                )

                if (progress.firstOriginalFrame != null && progress.firstDepthFrame != null) {
                    DepthComparisonSlider(
                        originalBitmap = progress.firstOriginalFrame,
                        depthBitmap = progress.firstDepthFrame,
                        grayscaleBitmap = null,
                        viewMode = DepthViewMode.SLIDER,
                        colormapName = selectedColormap.name,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(230.dp)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onPlayOutput,
                        colors = ButtonDefaults.buttonColors(containerColor = UdavTeal, contentColor = Color(0xFF042F2E)),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Play MP4", fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = onShareOutput,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Share MP4")
                    }
                }
            }
        }
    }
}
