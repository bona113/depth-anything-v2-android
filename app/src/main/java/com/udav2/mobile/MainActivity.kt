package com.udav2.mobile

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.udav2.mobile.ui.DepthViewModel
import com.udav2.mobile.ui.components.ModelManagerSheet
import com.udav2.mobile.ui.screens.BatchScreen
import com.udav2.mobile.ui.screens.CameraScreen
import com.udav2.mobile.ui.screens.PhotoScreen
import com.udav2.mobile.ui.screens.ReliefStudioScreen
import com.udav2.mobile.ui.screens.VideoScreen
import com.udav2.mobile.ui.theme.DepthAnythingTheme
import com.udav2.mobile.ui.theme.StudioBg
import com.udav2.mobile.ui.theme.StudioSurface
import com.udav2.mobile.ui.theme.StudioTextPrimary
import com.udav2.mobile.ui.theme.StudioTextSecondary
import com.udav2.mobile.ui.theme.UdavGold
import com.udav2.mobile.ui.theme.UdavOrange
import com.udav2.mobile.ui.theme.UdavTeal

private data class NavTab(val label: String, val icon: ImageVector)

class MainActivity : ComponentActivity() {

    private val viewModel: DepthViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            DepthAnythingTheme {
                DepthAnythingApp(viewModel)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DepthAnythingApp(viewModel: DepthViewModel) {
    val tabs = remember {
        listOf(
            NavTab("Relief 3D", Icons.Default.ViewInAr),
            NavTab("Photo", Icons.Default.Image),
            NavTab("Camera", Icons.Default.CameraAlt),
            NavTab("Batch", Icons.Default.Collections),
            NavTab("Video", Icons.Default.Movie)
        )
    }

    var activeTab by remember { mutableIntStateOf(0) }
    var showModelManager by remember { mutableStateOf(false) }

    val modelReady by viewModel.modelReady.collectAsState()
    val modelError by viewModel.modelError.collectAsState()
    val activeModel by viewModel.activeModel.collectAsState()
    val installedModels by viewModel.installedModels.collectAsState()
    val downloadState by viewModel.modelDownloadState.collectAsState()
    val hdFusionEnabled by viewModel.hdFusionEnabled.collectAsState()

    val selectedColormap by viewModel.selectedColormap.collectAsState()
    val photoState by viewModel.photoState.collectAsState()
    val reliefState by viewModel.reliefState.collectAsState()
    val batchUris by viewModel.batchUris.collectAsState()
    val batchProgress by viewModel.batchProgress.collectAsState()
    val videoUri by viewModel.selectedVideoUri.collectAsState()
    val videoName by viewModel.selectedVideoName.collectAsState()
    val videoProgress by viewModel.videoProgress.collectAsState()

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(photoState.statusMessage) {
        val msg = photoState.statusMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearPhotoStatus()
        }
    }

    if (showModelManager) {
        ModelManagerSheet(
            activeVariant = activeModel,
            installedVariants = installedModels,
            downloadState = downloadState,
            onSelectVariant = { viewModel.selectModelVariant(it) },
            onDownloadVariant = { viewModel.downloadModelVariant(it) },
            onCancelDownload = { viewModel.cancelModelDownload() },
            onDeleteVariant = { viewModel.deleteModelVariant(it) },
            onDismiss = { showModelManager = false }
        )
    }

    Scaffold(
        containerColor = StudioBg,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            if (activeTab != 2) { // Hide top bar in full-bleed Camera tab
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = StudioSurface,
                        titleContentColor = StudioTextPrimary
                    ),
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = if (activeTab == 0) "CNC Relief Studio" else "Depth Anything V2",
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    },
                    actions = {
                        val badgeColor = when {
                            modelError != null -> UdavOrange
                            downloadState.downloadingVariant != null -> UdavGold
                            modelReady -> UdavTeal
                            else -> UdavGold
                        }
                        val badgeText = when {
                            modelError != null -> "Model Error"
                            downloadState.downloadingVariant != null -> "Downloading ${(downloadState.progress * 100).toInt()}%"
                            modelReady -> "${activeModel.displayName} ▾"
                            else -> "Loading AI…"
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .padding(end = 12.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(badgeColor.copy(alpha = 0.16f))
                                .clickable { showModelManager = true }
                                .padding(horizontal = 9.dp, vertical = 5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(badgeColor)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = badgeText,
                                color = badgeColor,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                )
            }
        },
        bottomBar = {
            NavigationBar(
                containerColor = StudioSurface,
                contentColor = StudioTextPrimary
            ) {
                tabs.forEachIndexed { idx, tab ->
                    NavigationBarItem(
                        selected = activeTab == idx,
                        onClick = { activeTab = idx },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label, fontSize = 10.sp) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Color.White,
                            selectedTextColor = if (idx == 0) UdavTeal else UdavOrange,
                            indicatorColor = if (idx == 0) UdavTeal else UdavOrange,
                            unselectedIconColor = StudioTextSecondary,
                            unselectedTextColor = StudioTextSecondary
                        )
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (activeTab) {
                0 -> ReliefStudioScreen(
                    photoState = photoState,
                    reliefState = reliefState,
                    activeModel = activeModel,
                    hdFusionEnabled = hdFusionEnabled,
                    onPickPhoto = { viewModel.loadPhotoUri(it) },
                    onOpenCameraTab = { activeTab = 2 },
                    onOpenModelManager = { showModelManager = true },
                    onToggleHdFusion = { viewModel.setHdFusionEnabled(it) },
                    onRunAutoClean = { preset -> viewModel.runAiAutoDetailAndClean(preset) },
                    onToggleAutoClean = { enabled -> viewModel.toggleAutoClean(enabled) },
                    onUpdateSettings = { viewModel.updateReliefSettings(it) },
                    onSetMaterial = { viewModel.setReliefMaterial(it) },
                    onSetLightAngle = { viewModel.setReliefLightAngle(it) },
                    onSetBrushMode = { viewModel.setSculptBrushMode(it) },
                    onSetBrushSize = { viewModel.setSculptBrushSize(it) },
                    onSetBrushStrength = { viewModel.setSculptBrushStrength(it) },
                    onSculptStroke = { x, y, start -> viewModel.onSculptStroke(x, y, start) },
                    onSculptStrokeFinished = { viewModel.onSculptStrokeFinished() },
                    onUndoSculpt = { viewModel.undoSculpt() },
                    onResetSculpt = { viewModel.resetSculpt() },
                    onResetSettings = { viewModel.resetReliefSettings() },
                    onExportStl = { share -> viewModel.exportReliefStl(share) },
                    onExportSculpted16Bit = { viewModel.exportSculpted16BitPng() }
                )

                1 -> PhotoScreen(
                    state = photoState,
                    selectedColormap = selectedColormap,
                    defaultColormaps = viewModel.colormapRegistry.defaultColormaps,
                    allColormaps = viewModel.colormapRegistry.allColormaps,
                    onPickPhoto = { viewModel.loadPhotoUri(it) },
                    onOpenCameraTab = { activeTab = 2 },
                    onSelectColormap = { viewModel.selectColormap(it) },
                    onSetViewMode = { viewModel.setViewMode(it) },
                    onSetResolution = { viewModel.setPhotoResolution(it) },
                    onToggleInvert = { viewModel.toggleInvertDepth() },
                    autoCleanEnabled = reliefState.settings.autoCleanEnabled,
                    onToggleAutoClean = { enabled -> viewModel.toggleAutoClean(enabled) },
                    onExport8BitColor = { viewModel.exportPhoto8BitColor() },
                    onExport8BitGray = { viewModel.exportPhoto8BitGrayscale() },
                    onExport16Bit = { viewModel.exportPhoto16BitBasRelief() },
                    onExportAllDefault = { viewModel.exportAllDefaultColormaps() },
                    onShare = { viewModel.shareCurrentPhotoDepth(it) }
                )

                2 -> CameraScreen(
                    onPhotoCaptured = { uri ->
                        viewModel.loadPhotoUri(uri)
                        activeTab = 0
                    }
                )

                3 -> BatchScreen(
                    selectedUris = batchUris,
                    progress = batchProgress,
                    selectedColormap = selectedColormap,
                    defaultColormaps = viewModel.colormapRegistry.defaultColormaps,
                    allColormaps = viewModel.colormapRegistry.allColormaps,
                    onSelectUris = { viewModel.setBatchUris(it) },
                    onSelectColormap = { viewModel.selectColormap(it) },
                    onStartBatch = { res, c, g8, g16, inv ->
                        viewModel.startBatchProcessing(res, c, g8, g16, inv)
                    },
                    onCancelBatch = { viewModel.cancelBatch() }
                )

                4 -> VideoScreen(
                    selectedVideoUri = videoUri,
                    selectedVideoName = videoName,
                    progress = videoProgress,
                    selectedColormap = selectedColormap,
                    defaultColormaps = viewModel.colormapRegistry.defaultColormaps,
                    allColormaps = viewModel.colormapRegistry.allColormaps,
                    onSelectVideo = { viewModel.selectVideoUri(it) },
                    onSelectColormap = { viewModel.selectColormap(it) },
                    onStartVideo = { layout, fps, res, inv, smooth ->
                        viewModel.startVideoProcessing(layout, fps, res, inv, smooth)
                    },
                    onCancelVideo = { viewModel.cancelVideo() },
                    onPlayOutput = { viewModel.openVideo(share = false) },
                    onShareOutput = { viewModel.openVideo(share = true) }
                )
            }
        }
    }
}
