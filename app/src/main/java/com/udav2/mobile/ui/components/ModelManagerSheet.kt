package com.udav2.mobile.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.udav2.mobile.model.DepthModelVariant
import com.udav2.mobile.model.ModelDownloadState
import com.udav2.mobile.ui.theme.StudioBorder
import com.udav2.mobile.ui.theme.StudioSurface
import com.udav2.mobile.ui.theme.StudioSurfaceElevated
import com.udav2.mobile.ui.theme.StudioTextPrimary
import com.udav2.mobile.ui.theme.StudioTextSecondary
import com.udav2.mobile.ui.theme.UdavOrange
import com.udav2.mobile.ui.theme.UdavTeal
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelManagerSheet(
    activeVariant: DepthModelVariant,
    installedVariants: Set<DepthModelVariant>,
    downloadState: ModelDownloadState,
    onSelectVariant: (DepthModelVariant) -> Unit,
    onDownloadVariant: (DepthModelVariant) -> Unit,
    onCancelDownload: () -> Unit,
    onDeleteVariant: (DepthModelVariant) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = StudioSurface,
        contentColor = StudioTextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "AI Depth Model Manager",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = StudioTextPrimary
                    )
                    Text(
                        text = "Download Base or Large on Wi-Fi for studio CNC quality",
                        fontSize = 12.sp,
                        color = StudioTextSecondary
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = StudioTextSecondary)
                }
            }

            downloadState.error?.let { err ->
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

            DepthModelVariant.entries.forEach { variant ->
                val isInstalled = variant in installedVariants
                val isActive = variant == activeVariant
                val isDownloading = downloadState.downloadingVariant == variant

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isActive) Color(0xFF1A2827) else StudioSurfaceElevated)
                        .border(
                            width = if (isActive) 1.5.dp else 1.dp,
                            color = if (isActive) UdavTeal else StudioBorder,
                            shape = RoundedCornerShape(12.dp)
                        )
                        .clickable(enabled = isInstalled && !isDownloading) {
                            onSelectVariant(variant)
                            onDismiss()
                        }
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "Depth Anything V2 ${variant.displayName}",
                                    color = StudioTextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                if (isActive) {
                                    Spacer(Modifier.width(6.dp))
                                    Icon(
                                        Icons.Default.CheckCircle,
                                        contentDescription = "Active",
                                        tint = UdavTeal,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                            Text(
                                text = variant.badge,
                                color = if (variant == DepthModelVariant.VITB_Q8) UdavTeal else UdavOrange,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = variant.description,
                                color = StudioTextSecondary,
                                fontSize = 11.sp
                            )
                        }

                        Spacer(Modifier.width(8.dp))

                        when {
                            isDownloading -> {
                                IconButton(onClick = onCancelDownload) {
                                    Icon(Icons.Default.Cancel, contentDescription = "Cancel", tint = UdavOrange)
                                }
                            }
                            isInstalled -> {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (!isActive) {
                                        Button(
                                            onClick = {
                                                onSelectVariant(variant)
                                                onDismiss()
                                            },
                                            colors = ButtonDefaults.buttonColors(containerColor = UdavTeal, contentColor = Color(0xFF042F2E)),
                                            shape = RoundedCornerShape(8.dp)
                                        ) {
                                            Text("Use", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                    if (!variant.isBundled) {
                                        IconButton(onClick = { onDeleteVariant(variant) }) {
                                            Icon(Icons.Default.Delete, contentDescription = "Delete", tint = StudioTextSecondary)
                                        }
                                    }
                                }
                            }
                            else -> {
                                Button(
                                    onClick = { onDownloadVariant(variant) },
                                    enabled = downloadState.downloadingVariant == null,
                                    colors = ButtonDefaults.buttonColors(containerColor = UdavOrange),
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Get", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    if (isDownloading) {
                        val dlTxt = String.format(Locale.US, "%.1f / %.1f MB", downloadState.downloadedMb, downloadState.totalMb)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Downloading ONNX model...", color = UdavTeal, fontSize = 11.sp)
                            Text(dlTxt, color = StudioTextSecondary, fontSize = 11.sp)
                        }
                        LinearProgressIndicator(
                            progress = { downloadState.progress.coerceIn(0f, 1f) },
                            color = UdavTeal,
                            trackColor = StudioSurface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                        )
                    }
                }
            }
        }
    }
}
