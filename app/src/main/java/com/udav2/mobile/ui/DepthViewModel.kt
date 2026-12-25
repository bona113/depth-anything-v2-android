package com.udav2.mobile.ui

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.udav2.mobile.engine.AutoCleanPrecompute
import com.udav2.mobile.engine.AutoReliefEnhancer
import com.udav2.mobile.engine.ColormapRegistry
import com.udav2.mobile.engine.DepthEngine
import com.udav2.mobile.engine.MediaExporter
import com.udav2.mobile.engine.Png16Encoder
import com.udav2.mobile.engine.ReliefProcessor
import com.udav2.mobile.engine.StlExporter
import com.udav2.mobile.engine.VideoDepthProcessor
import com.udav2.mobile.model.AutoCleanPreset
import com.udav2.mobile.model.BatchProgress
import com.udav2.mobile.model.ColormapInfo
import com.udav2.mobile.model.DepthModelVariant
import com.udav2.mobile.model.DepthResult
import com.udav2.mobile.model.DepthViewMode
import com.udav2.mobile.model.InferenceResolution
import com.udav2.mobile.model.ModelDownloadState
import com.udav2.mobile.model.ReliefMaterial
import com.udav2.mobile.model.ReliefSettings
import com.udav2.mobile.model.SculptBrushMode
import com.udav2.mobile.model.VideoLayoutMode
import com.udav2.mobile.model.VideoProgress
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class PhotoUiState(
    val sourceUri: Uri? = null,
    val sourceName: String = "photo",
    val originalBitmap: Bitmap? = null,
    val depthResult: DepthResult? = null,
    val colorizedBitmap: Bitmap? = null,
    val grayscaleBitmap: Bitmap? = null,
    val viewMode: DepthViewMode = DepthViewMode.SLIDER,
    val resolution: InferenceResolution = InferenceResolution.BALANCED,
    val invertDepth: Boolean = false,
    val isProcessing: Boolean = false,
    val processingStage: String? = null,
    val isExporting: Boolean = false,
    val statusMessage: String? = null
)

data class ReliefStudioState(
    val settings: ReliefSettings = ReliefSettings(),
    val processedHeightMap: FloatArray? = null,
    val shadedBitmap: Bitmap? = null,
    val material: ReliefMaterial = ReliefMaterial.GOLD_RELIEF,
    val lightAngleDeg: Float = 42f,
    val brushMode: SculptBrushMode = SculptBrushMode.NONE,
    val brushSizeNorm: Float = 0.08f,
    val brushStrength: Float = 0.55f,
    val meshVersionKey: Int = 0,
    val canUndoSculpt: Boolean = false,
    val hasSculptEdits: Boolean = false
)

class DepthViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    val colormapRegistry = ColormapRegistry(appContext)
    private val depthEngine = DepthEngine(appContext)
    private val videoProcessor = VideoDepthProcessor(appContext, depthEngine, colormapRegistry)

    private val _modelReady = MutableStateFlow(false)
    val modelReady: StateFlow<Boolean> = _modelReady.asStateFlow()

    private val _modelError = MutableStateFlow<String?>(null)
    val modelError: StateFlow<String?> = _modelError.asStateFlow()

    private val _activeModel = MutableStateFlow(DepthModelVariant.VITS_Q8)
    val activeModel: StateFlow<DepthModelVariant> = _activeModel.asStateFlow()

    private val _installedModels = MutableStateFlow(refreshInstalledModels())
    val installedModels: StateFlow<Set<DepthModelVariant>> = _installedModels.asStateFlow()

    private val _modelDownloadState = MutableStateFlow(ModelDownloadState())
    val modelDownloadState: StateFlow<ModelDownloadState> = _modelDownloadState.asStateFlow()

    private val _hdFusionEnabled = MutableStateFlow(false)
    val hdFusionEnabled: StateFlow<Boolean> = _hdFusionEnabled.asStateFlow()

    private val _selectedColormap = MutableStateFlow(colormapRegistry.getDefaultColormap())
    val selectedColormap: StateFlow<ColormapInfo> = _selectedColormap.asStateFlow()

    private val _photoState = MutableStateFlow(PhotoUiState())
    val photoState: StateFlow<PhotoUiState> = _photoState.asStateFlow()

    private val _reliefState = MutableStateFlow(ReliefStudioState())
    val reliefState: StateFlow<ReliefStudioState> = _reliefState.asStateFlow()

    private val _batchUris = MutableStateFlow<List<Uri>>(emptyList())
    val batchUris: StateFlow<List<Uri>> = _batchUris.asStateFlow()

    private val _batchProgress = MutableStateFlow(BatchProgress())
    val batchProgress: StateFlow<BatchProgress> = _batchProgress.asStateFlow()

    private val _selectedVideoUri = MutableStateFlow<Uri?>(null)
    val selectedVideoUri: StateFlow<Uri?> = _selectedVideoUri.asStateFlow()

    private val _selectedVideoName = MutableStateFlow<String?>(null)
    val selectedVideoName: StateFlow<String?> = _selectedVideoName.asStateFlow()

    private val _videoProgress = MutableStateFlow(VideoProgress())
    val videoProgress: StateFlow<VideoProgress> = _videoProgress.asStateFlow()

    // Cached relief buffers (kept off Compose state diffing for performance)
    private var cachedMicroDetail: FloatArray? = null
    private var cachedAutoCleanPre: AutoCleanPrecompute? = null
    private var cachedBaseHeight: FloatArray? = null
    private var sculptDelta: FloatArray? = null
    private val sculptUndoStack = ArrayDeque<FloatArray>()
    private var activeFlattenTarget = 0f

    private var photoJob: Job? = null
    private var reliefRecomputeJob: Job? = null
    private var downloadJob: Job? = null
    private var batchJob: Job? = null
    private var videoJob: Job? = null

    init {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                depthEngine.ensureLoaded(DepthModelVariant.VITS_Q8)
                _modelReady.value = true
            } catch (e: Exception) {
                _modelError.value = e.message ?: "Failed to load ONNX model"
            }
        }
    }

    private fun refreshInstalledModels(): Set<DepthModelVariant> =
        DepthModelVariant.entries.filter { depthEngine.modelManager.isInstalled(it) }.toSet()

    // --- Model Manager & HD Fusion ---

    fun selectModelVariant(variant: DepthModelVariant) {
        if (!depthEngine.modelManager.isInstalled(variant)) return
        viewModelScope.launch {
            _modelReady.value = false
            _modelError.value = null
            try {
                withContext(Dispatchers.IO) {
                    depthEngine.ensureLoaded(variant)
                }
                _activeModel.value = variant
                _modelReady.value = true
                _photoState.update { it.copy(statusMessage = "Switched AI to ${variant.displayName}") }
                _photoState.value.originalBitmap?.let { bmp ->
                    runPhotoInference(bmp, _photoState.value.resolution)
                }
            } catch (e: Exception) {
                _modelError.value = e.message
                _photoState.update { it.copy(statusMessage = "Failed to load ${variant.displayName}: ${e.message}") }
            }
        }
    }

    fun downloadModelVariant(variant: DepthModelVariant) {
        downloadJob?.cancel()
        downloadJob = viewModelScope.launch(Dispatchers.IO) {
            _modelDownloadState.value = ModelDownloadState(
                downloadingVariant = variant,
                progress = 0f,
                totalMb = variant.sizeMb.toFloat()
            )
            try {
                depthEngine.modelManager.downloadModel(variant) { frac, dlMb, totMb ->
                    _modelDownloadState.value = ModelDownloadState(
                        downloadingVariant = variant,
                        progress = frac,
                        downloadedMb = dlMb,
                        totalMb = totMb
                    )
                }
                _installedModels.value = refreshInstalledModels()
                _modelDownloadState.value = ModelDownloadState()
                withContext(Dispatchers.Main) {
                    selectModelVariant(variant)
                }
            } catch (e: CancellationException) {
                _modelDownloadState.value = ModelDownloadState()
            } catch (e: Exception) {
                _modelDownloadState.value = ModelDownloadState(
                    error = "Download failed: ${e.message}"
                )
            }
        }
    }

    fun cancelModelDownload() {
        downloadJob?.cancel()
        _modelDownloadState.value = ModelDownloadState()
    }

    fun deleteModelVariant(variant: DepthModelVariant) {
        if (variant.isBundled) return
        viewModelScope.launch(Dispatchers.IO) {
            if (_activeModel.value == variant) {
                depthEngine.ensureLoaded(DepthModelVariant.VITS_Q8)
                _activeModel.value = DepthModelVariant.VITS_Q8
            }
            depthEngine.modelManager.deleteModel(variant)
            _installedModels.value = refreshInstalledModels()
        }
    }

    fun setHdFusionEnabled(enabled: Boolean) {
        if (_hdFusionEnabled.value == enabled) return
        _hdFusionEnabled.value = enabled
        _photoState.value.originalBitmap?.let { bmp ->
            runPhotoInference(bmp, _photoState.value.resolution)
        }
    }

    // --- Photo & Colormap ---

    fun selectColormap(cmap: ColormapInfo) {
        _selectedColormap.value = cmap
        rerenderCurrentPhoto()
    }

    fun setViewMode(mode: DepthViewMode) {
        _photoState.update { it.copy(viewMode = mode) }
    }

    fun toggleInvertDepth() {
        _photoState.update { it.copy(invertDepth = !it.invertDepth) }
        rerenderCurrentPhoto()
    }

    fun setPhotoResolution(res: InferenceResolution) {
        val current = _photoState.value
        if (current.resolution == res) return
        _photoState.update { it.copy(resolution = res) }
        current.originalBitmap?.let { runPhotoInference(it, res) }
    }

    fun clearPhotoStatus() {
        _photoState.update { it.copy(statusMessage = null) }
    }

    fun loadPhotoUri(uri: Uri) {
        photoJob?.cancel()
        photoJob = viewModelScope.launch {
            _photoState.update {
                it.copy(
                    sourceUri = uri,
                    isProcessing = true,
                    processingStage = "Loading photo...",
                    statusMessage = null
                )
            }
            val loaded = withContext(Dispatchers.IO) {
                val name = MediaExporter.getDisplayName(appContext, uri)
                val bmp = MediaExporter.loadOrientedBitmap(appContext, uri, maxDimension = 2048)
                name to bmp
            }
            val (name, bmp) = loaded
            if (bmp == null) {
                _photoState.update {
                    it.copy(isProcessing = false, processingStage = null, statusMessage = "Could not decode image")
                }
                return@launch
            }
            sculptDelta = null
            sculptUndoStack.clear()
            cachedMicroDetail = null
            cachedAutoCleanPre = null
            cachedBaseHeight = null
            _photoState.update {
                it.copy(
                    sourceName = name,
                    originalBitmap = bmp,
                    depthResult = null,
                    colorizedBitmap = null,
                    grayscaleBitmap = null
                )
            }
            _reliefState.update {
                it.copy(
                    processedHeightMap = null,
                    shadedBitmap = null,
                    canUndoSculpt = false,
                    hasSculptEdits = false
                )
            }
            runPhotoInference(bmp, _photoState.value.resolution)
        }
    }

    private fun runPhotoInference(bitmap: Bitmap, resolution: InferenceResolution) {
        photoJob?.cancel()
        photoJob = viewModelScope.launch {
            val useHd = _hdFusionEnabled.value
            _photoState.update {
                it.copy(
                    isProcessing = true,
                    processingStage = if (useHd) "Starting Multi-Scale HD Fusion..." else "Running ${_activeModel.value.displayName}...",
                    statusMessage = null
                )
            }
            try {
                val cmap = _selectedColormap.value
                val invert = _photoState.value.invertDepth
                val reliefSettings = _reliefState.value.settings
                val mat = _reliefState.value.material
                val lightDeg = _reliefState.value.lightAngleDeg

                val computed = withContext(Dispatchers.Default) {
                    val result = depthEngine.estimateDepth(
                        bitmap = bitmap,
                        targetSize = resolution.size,
                        hdTiledFusion = useHd
                    ) { stage ->
                        _photoState.update { it.copy(processingStage = stage) }
                    }

                    val micro = ReliefProcessor.extractMicroDetail(bitmap, result.depthWidth, result.depthHeight)
                    val autoPre = AutoReliefEnhancer.precomputeFromPhoto(bitmap, result.depthWidth, result.depthHeight)
                    val delta = FloatArray(result.depthWidth * result.depthHeight)
                    val heightMap = ReliefProcessor.processRelief(result, micro, delta, reliefSettings, autoPre)
                    val shaded = ReliefProcessor.renderShadedReliefBitmap(heightMap, result.depthWidth, result.depthHeight, mat, lightDeg)

                    val photoDepth = if (reliefSettings.autoCleanEnabled) {
                        result.copy(normalizedDepth = heightMap)
                    } else {
                        result
                    }
                    val previewScale = minOf(1f, 1280f / maxOf(bitmap.width, bitmap.height).toFloat())
                    val pw = (bitmap.width * previewScale).toInt().coerceAtLeast(1)
                    val ph = (bitmap.height * previewScale).toInt().coerceAtLeast(1)
                    val cBmp = colormapRegistry.renderDepthBitmap(photoDepth, cmap.index, invert, false, pw, ph)
                    val gBmp = colormapRegistry.renderDepthBitmap(photoDepth, cmap.index, invert, true, pw, ph)

                    listOf(result, cBmp, gBmp, micro, autoPre, delta, heightMap, shaded)
                }

                val result = computed[0] as DepthResult
                val cBmp = computed[1] as Bitmap
                val gBmp = computed[2] as Bitmap
                cachedMicroDetail = computed[3] as FloatArray
                cachedAutoCleanPre = computed[4] as AutoCleanPrecompute
                sculptDelta = computed[5] as FloatArray
                val heightMap = computed[6] as FloatArray
                cachedBaseHeight = heightMap.copyOf()
                val shadedBmp = computed[7] as Bitmap
                sculptUndoStack.clear()

                _modelReady.value = true
                _photoState.update {
                    it.copy(
                        depthResult = result,
                        colorizedBitmap = cBmp,
                        grayscaleBitmap = gBmp,
                        isProcessing = false,
                        processingStage = null
                    )
                }
                _reliefState.update {
                    it.copy(
                        processedHeightMap = heightMap,
                        shadedBitmap = shadedBmp,
                        meshVersionKey = it.meshVersionKey + 1,
                        canUndoSculpt = false,
                        hasSculptEdits = false
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _photoState.update {
                    it.copy(
                        isProcessing = false,
                        processingStage = null,
                        statusMessage = "Inference error: ${e.message}"
                    )
                }
            }
        }
    }

    private fun activePhotoDepthResult(): DepthResult? {
        val raw = _photoState.value.depthResult ?: return null
        val rState = _reliefState.value
        val cleaned = rState.processedHeightMap
        return if (rState.settings.autoCleanEnabled && cleaned != null && cleaned.size == raw.normalizedDepth.size) {
            raw.copy(normalizedDepth = cleaned)
        } else {
            raw
        }
    }

    private fun rerenderCurrentPhoto() {
        val state = _photoState.value
        val depth = activePhotoDepthResult() ?: return
        val cmap = _selectedColormap.value
        val invert = state.invertDepth
        viewModelScope.launch {
            val (colored, gray) = withContext(Dispatchers.Default) {
                val previewScale = minOf(1f, 1280f / maxOf(depth.origWidth, depth.origHeight).toFloat())
                val pw = (depth.origWidth * previewScale).toInt().coerceAtLeast(1)
                val ph = (depth.origHeight * previewScale).toInt().coerceAtLeast(1)
                val cBmp = colormapRegistry.renderDepthBitmap(depth, cmap.index, invert, false, pw, ph)
                val gBmp = colormapRegistry.renderDepthBitmap(depth, cmap.index, invert, true, pw, ph)
                cBmp to gBmp
            }
            _photoState.update { it.copy(colorizedBitmap = colored, grayscaleBitmap = gray) }
        }
    }

    // --- AI Auto Detail & Clean ---

    fun runAiAutoDetailAndClean(preset: AutoCleanPreset = _reliefState.value.settings.autoCleanPreset) {
        val dr = _photoState.value.depthResult ?: return
        val current = _reliefState.value.settings
        val recommended = AutoReliefEnhancer.computeRecommendedSettings(dr.normalizedDepth, current, preset)
        _reliefState.update { it.copy(settings = recommended) }
        val zPct = (recommended.zLimit * 100).toInt()
        _photoState.update {
            it.copy(statusMessage = "AI Auto Detail & Clean (${preset.label} • Auto Z-Limit ${zPct}%)")
        }
        scheduleReliefRecompute(debounceMs = 0L, syncPhotoTab = true)
    }

    fun toggleAutoClean(enabled: Boolean) {
        val dr = _photoState.value.depthResult
        if (enabled && dr != null) {
            runAiAutoDetailAndClean(_reliefState.value.settings.autoCleanPreset)
        } else {
            _reliefState.update { it.copy(settings = it.settings.copy(autoCleanEnabled = false)) }
            _photoState.update { it.copy(statusMessage = "AI Auto Clean paused (comparing raw depth)") }
            scheduleReliefRecompute(debounceMs = 0L, syncPhotoTab = true)
        }
    }

    // --- 3D Relief Studio Controls & Finger Sculpting ---

    fun updateReliefSettings(transform: (ReliefSettings) -> ReliefSettings) {
        val old = _reliefState.value.settings
        val updated = transform(old)
        _reliefState.update { it.copy(settings = updated) }

        val geometryChanged = old.autoCleanEnabled != updated.autoCleanEnabled ||
            old.autoCleanPreset != updated.autoCleanPreset ||
            old.vqPolish != updated.vqPolish ||
            old.zLimit != updated.zLimit ||
            old.gamma != updated.gamma ||
            old.contrast != updated.contrast ||
            old.smoothStrength != updated.smoothStrength ||
            old.fineDetail != updated.fineDetail ||
            old.frameMode != updated.frameMode ||
            old.frameMargin != updated.frameMargin ||
            old.invertDepth != updated.invertDepth

        if (geometryChanged) {
            scheduleReliefRecompute(debounceMs = 45L, syncPhotoTab = updated.autoCleanEnabled != old.autoCleanEnabled)
        }
    }

    fun resetReliefSettings() {
        _reliefState.update { it.copy(settings = ReliefSettings()) }
        scheduleReliefRecompute(debounceMs = 0L, syncPhotoTab = true)
    }

    fun setReliefMaterial(material: ReliefMaterial) {
        _reliefState.update { it.copy(material = material) }
        rerenderShaded2D()
    }

    fun setReliefLightAngle(deg: Float) {
        _reliefState.update { it.copy(lightAngleDeg = deg) }
        if (_reliefState.value.brushMode != SculptBrushMode.NONE) {
            rerenderShaded2D()
        }
    }

    fun setSculptBrushMode(mode: SculptBrushMode) {
        _reliefState.update { it.copy(brushMode = mode) }
        if (mode != SculptBrushMode.NONE) {
            rerenderShaded2D()
        }
    }

    fun setSculptBrushSize(norm: Float) {
        _reliefState.update { it.copy(brushSizeNorm = norm) }
    }

    fun setSculptBrushStrength(strength: Float) {
        _reliefState.update { it.copy(brushStrength = strength) }
    }

    fun onSculptStroke(normX: Float, normY: Float, isStrokeStart: Boolean) {
        val dr = _photoState.value.depthResult ?: return
        val delta = sculptDelta ?: return
        val currentMap = _reliefState.value.processedHeightMap ?: return
        val rState = _reliefState.value
        val mode = rState.brushMode
        if (mode == SculptBrushMode.NONE) return

        val w = dr.depthWidth
        val h = dr.depthHeight

        if (isStrokeStart) {
            if (sculptUndoStack.size >= 15) sculptUndoStack.removeFirst()
            sculptUndoStack.addLast(delta.copyOf())
            val sx = (normX * (w - 1)).toInt().coerceIn(0, w - 1)
            val sy = (normY * (h - 1)).toInt().coerceIn(0, h - 1)
            activeFlattenTarget = currentMap[sy * w + sx]
        }

        ReliefProcessor.applySculptBrush(
            sculptDelta = delta,
            workingHeight = currentMap,
            w = w,
            h = h,
            normX = normX,
            normY = normY,
            radiusNorm = rState.brushSizeNorm,
            strength = rState.brushStrength,
            mode = mode,
            flattenTargetHeight = activeFlattenTarget
        )

        // Fast 60fps preview update during drag using cachedBaseHeight + sculptDelta
        val base = cachedBaseHeight
        val updatedMap = if (base != null && base.size == delta.size) {
            FloatArray(base.size) { i -> (base[i] + delta[i]).coerceIn(0f, 1f) }
        } else {
            ReliefProcessor.processRelief(dr, cachedMicroDetail, delta, rState.settings, cachedAutoCleanPre)
        }
        val shaded = ReliefProcessor.renderShadedReliefBitmap(
            updatedMap, w, h, rState.material, rState.lightAngleDeg
        )
        _reliefState.update {
            it.copy(
                processedHeightMap = updatedMap,
                shadedBitmap = shaded,
                canUndoSculpt = sculptUndoStack.isNotEmpty(),
                hasSculptEdits = true
            )
        }
    }

    fun onSculptStrokeFinished() {
        // Re-apply full pipeline (including frame mask) & bump 3D mesh version
        scheduleReliefRecompute(debounceMs = 0L, syncPhotoTab = false)
    }

    fun undoSculpt() {
        if (sculptUndoStack.isEmpty()) return
        sculptDelta = sculptUndoStack.removeLast()
        val hasAny = sculptDelta?.any { it != 0f } == true
        _reliefState.update {
            it.copy(canUndoSculpt = sculptUndoStack.isNotEmpty(), hasSculptEdits = hasAny)
        }
        scheduleReliefRecompute(debounceMs = 0L, syncPhotoTab = false)
    }

    fun resetSculpt() {
        val dr = _photoState.value.depthResult ?: return
        sculptDelta = FloatArray(dr.depthWidth * dr.depthHeight)
        sculptUndoStack.clear()
        _reliefState.update { it.copy(canUndoSculpt = false, hasSculptEdits = false) }
        scheduleReliefRecompute(debounceMs = 0L, syncPhotoTab = false)
    }

    private fun scheduleReliefRecompute(debounceMs: Long, syncPhotoTab: Boolean = false) {
        reliefRecomputeJob?.cancel()
        reliefRecomputeJob = viewModelScope.launch {
            if (debounceMs > 0L) delay(debounceMs)
            val dr = _photoState.value.depthResult ?: return@launch
            val rState = _reliefState.value
            val (baseMap, heightMap, shaded) = withContext(Dispatchers.Default) {
                val base = ReliefProcessor.processRelief(dr, cachedMicroDetail, null, rState.settings, cachedAutoCleanPre)
                val full = if (sculptDelta?.any { it != 0f } == true) {
                    ReliefProcessor.processRelief(dr, cachedMicroDetail, sculptDelta, rState.settings, cachedAutoCleanPre)
                } else {
                    base
                }
                val bmp = ReliefProcessor.renderShadedReliefBitmap(
                    full, dr.depthWidth, dr.depthHeight, rState.material, rState.lightAngleDeg
                )
                Triple(base, full, bmp)
            }
            cachedBaseHeight = baseMap
            _reliefState.update {
                it.copy(
                    processedHeightMap = heightMap,
                    shadedBitmap = shaded,
                    meshVersionKey = it.meshVersionKey + 1
                )
            }
            if (syncPhotoTab || rState.settings.autoCleanEnabled) {
                rerenderCurrentPhoto()
            }
        }
    }

    private fun rerenderShaded2D() {
        val dr = _photoState.value.depthResult ?: return
        val hMap = _reliefState.value.processedHeightMap ?: return
        val mat = _reliefState.value.material
        val lightDeg = _reliefState.value.lightAngleDeg
        viewModelScope.launch {
            val bmp = withContext(Dispatchers.Default) {
                ReliefProcessor.renderShadedReliefBitmap(hMap, dr.depthWidth, dr.depthHeight, mat, lightDeg)
            }
            _reliefState.update { it.copy(shadedBitmap = bmp) }
        }
    }

    // --- CNC Exports (STL + Sculpted 16-bit PNG) ---

    fun exportReliefStl(share: Boolean) {
        val dr = _photoState.value.depthResult ?: return
        val hMap = _reliefState.value.processedHeightMap ?: return
        val s = _reliefState.value.settings
        val baseName = _photoState.value.sourceName
        viewModelScope.launch {
            _photoState.update { it.copy(isExporting = true) }
            val msg = withContext(Dispatchers.IO) {
                try {
                    val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                    val fileName = "${baseName}_cnc_${s.widthMm.toInt()}mm_${s.reliefDepthMm.toInt()}z_$stamp.stl"
                    if (share) {
                        var triCount = 0
                        MediaExporter.shareStl(appContext, fileName) { out ->
                            val stats = StlExporter.writeWatertightBinaryStl(
                                heightMap = hMap,
                                srcWidth = dr.depthWidth,
                                srcHeight = dr.depthHeight,
                                widthMm = s.widthMm,
                                reliefDepthMm = s.reliefDepthMm,
                                baseThicknessMm = s.baseThicknessMm,
                                maxGridDim = s.stlDensity.maxGrid,
                                output = out
                            )
                            triCount = stats.triangleCount
                        }
                        "Sharing watertight STL (${triCount / 1000}k tris)"
                    } else {
                        var statsLabel = ""
                        MediaExporter.saveStlToDownloads(appContext, fileName) { out ->
                            val stats = StlExporter.writeWatertightBinaryStl(
                                heightMap = hMap,
                                srcWidth = dr.depthWidth,
                                srcHeight = dr.depthHeight,
                                widthMm = s.widthMm,
                                reliefDepthMm = s.reliefDepthMm,
                                baseThicknessMm = s.baseThicknessMm,
                                maxGridDim = s.stlDensity.maxGrid,
                                output = out
                            )
                            statsLabel = "${stats.widthMm.toInt()}×${stats.heightMm.toInt()}×${stats.maxZMm.toInt()}mm, ${stats.triangleCount / 1000}k tris"
                        }
                        "Saved CNC STL ($statsLabel) to Downloads/DepthAnythingV2"
                    }
                } catch (e: Exception) {
                    "STL export failed: ${e.message}"
                }
            }
            _photoState.update { it.copy(isExporting = false, statusMessage = msg) }
        }
    }

    fun exportSculpted16BitPng() {
        val dr = _photoState.value.depthResult ?: return
        val hMap = _reliefState.value.processedHeightMap ?: return
        val baseName = _photoState.value.sourceName
        viewModelScope.launch {
            _photoState.update { it.copy(isExporting = true) }
            val msg = withContext(Dispatchers.IO) {
                try {
                    val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                    val fileName = "${baseName}_cnc_relief_16bit_$stamp.png"
                    MediaExporter.savePngToGallery(appContext, fileName) { out ->
                        Png16Encoder.encode16BitGrayscalePng(
                            normalizedDepth = hMap,
                            srcWidth = dr.depthWidth,
                            srcHeight = dr.depthHeight,
                            outWidth = dr.origWidth,
                            outHeight = dr.origHeight,
                            invert = false, // Already applied inside processedHeightMap
                            output = out
                        )
                    }
                    "Saved CNC 16-bit Relief PNG (${dr.origWidth}×${dr.origHeight}) to Pictures/DepthAnythingV2"
                } catch (e: Exception) {
                    "16-bit relief export failed: ${e.message}"
                }
            }
            _photoState.update { it.copy(isExporting = false, statusMessage = msg) }
        }
    }

    // --- Standard Photo Exports ---

    fun exportPhoto8BitColor() {
        val state = _photoState.value
        val depth = activePhotoDepthResult() ?: return
        val cmap = _selectedColormap.value
        viewModelScope.launch {
            _photoState.update { it.copy(isExporting = true) }
            val msg = withContext(Dispatchers.IO) {
                try {
                    val fullBmp = colormapRegistry.renderDepthBitmap(
                        depth = depth,
                        colormapIndex = cmap.index,
                        invert = state.invertDepth,
                        grayscaleOnly = false,
                        outWidth = depth.origWidth,
                        outHeight = depth.origHeight
                    )
                    MediaExporter.saveBitmapPngToGallery(
                        appContext, fullBmp, state.sourceName, "depth_${cmap.name}"
                    )
                    fullBmp.recycle()
                    "Saved 8-bit ${cmap.name} PNG to Pictures/DepthAnythingV2"
                } catch (e: Exception) {
                    "Export failed: ${e.message}"
                }
            }
            _photoState.update { it.copy(isExporting = false, statusMessage = msg) }
        }
    }

    fun exportPhoto8BitGrayscale() {
        val state = _photoState.value
        val depth = activePhotoDepthResult() ?: return
        viewModelScope.launch {
            _photoState.update { it.copy(isExporting = true) }
            val msg = withContext(Dispatchers.IO) {
                try {
                    val fullBmp = colormapRegistry.renderDepthBitmap(
                        depth = depth,
                        colormapIndex = 0,
                        invert = state.invertDepth,
                        grayscaleOnly = true,
                        outWidth = depth.origWidth,
                        outHeight = depth.origHeight
                    )
                    MediaExporter.saveBitmapPngToGallery(
                        appContext, fullBmp, state.sourceName, "depth_gray8"
                    )
                    fullBmp.recycle()
                    "Saved 8-bit Grayscale PNG to Pictures/DepthAnythingV2"
                } catch (e: Exception) {
                    "Export failed: ${e.message}"
                }
            }
            _photoState.update { it.copy(isExporting = false, statusMessage = msg) }
        }
    }

    fun exportPhoto16BitBasRelief() {
        val state = _photoState.value
        val depth = activePhotoDepthResult() ?: return
        viewModelScope.launch {
            _photoState.update { it.copy(isExporting = true) }
            val msg = withContext(Dispatchers.IO) {
                try {
                    val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                    val fileName = "${state.sourceName}_depth_16bit_basrelief_$stamp.png"
                    MediaExporter.savePngToGallery(appContext, fileName) { out ->
                        Png16Encoder.encode16BitGrayscalePng(
                            normalizedDepth = depth.normalizedDepth,
                            srcWidth = depth.depthWidth,
                            srcHeight = depth.depthHeight,
                            outWidth = depth.origWidth,
                            outHeight = depth.origHeight,
                            invert = state.invertDepth,
                            output = out
                        )
                    }
                    "Saved true 16-bit PNG (${depth.origWidth}×${depth.origHeight}) to Pictures/DepthAnythingV2"
                } catch (e: Exception) {
                    "16-bit export failed: ${e.message}"
                }
            }
            _photoState.update { it.copy(isExporting = false, statusMessage = msg) }
        }
    }

    fun exportAllDefaultColormaps() {
        val state = _photoState.value
        val depth = activePhotoDepthResult() ?: return
        viewModelScope.launch {
            _photoState.update { it.copy(isExporting = true) }
            val msg = withContext(Dispatchers.IO) {
                try {
                    val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                    val folder = "DepthAnythingV2/AllPalettes_$stamp"
                    val defaults = colormapRegistry.defaultColormaps
                    for (cmap in defaults) {
                        val fullBmp = colormapRegistry.renderDepthBitmap(
                            depth = depth,
                            colormapIndex = cmap.index,
                            invert = state.invertDepth,
                            grayscaleOnly = false,
                            outWidth = depth.origWidth,
                            outHeight = depth.origHeight
                        )
                        MediaExporter.saveBitmapPngToGallery(
                            appContext, fullBmp, state.sourceName, "depth_${cmap.name}", folder
                        )
                        fullBmp.recycle()
                    }
                    "Exported all ${defaults.size} default palettes to Pictures/$folder"
                } catch (e: Exception) {
                    "Palette export failed: ${e.message}"
                }
            }
            _photoState.update { it.copy(isExporting = false, statusMessage = msg) }
        }
    }

    fun shareCurrentPhotoDepth(as16Bit: Boolean = false) {
        val state = _photoState.value
        val depth = activePhotoDepthResult() ?: return
        val cmap = _selectedColormap.value
        viewModelScope.launch {
            _photoState.update { it.copy(isExporting = true) }
            withContext(Dispatchers.IO) {
                try {
                    if (as16Bit) {
                        MediaExporter.sharePng(appContext, "${state.sourceName}_16bit_depth.png") { out ->
                            Png16Encoder.encode16BitGrayscalePng(
                                normalizedDepth = depth.normalizedDepth,
                                srcWidth = depth.depthWidth,
                                srcHeight = depth.depthHeight,
                                outWidth = depth.origWidth,
                                outHeight = depth.origHeight,
                                invert = state.invertDepth,
                                output = out
                            )
                        }
                    } else {
                        val isGray = state.viewMode == DepthViewMode.GRAYSCALE
                        val fullBmp = colormapRegistry.renderDepthBitmap(
                            depth = depth,
                            colormapIndex = cmap.index,
                            invert = state.invertDepth,
                            grayscaleOnly = isGray,
                            outWidth = depth.origWidth,
                            outHeight = depth.origHeight
                        )
                        val name = if (isGray) "${state.sourceName}_gray8.png" else "${state.sourceName}_${cmap.name}.png"
                        MediaExporter.sharePng(appContext, name) { out ->
                            fullBmp.compress(Bitmap.CompressFormat.PNG, 100, out)
                        }
                        fullBmp.recycle()
                    }
                } catch (e: Exception) {
                    _photoState.update { it.copy(statusMessage = "Share failed: ${e.message}") }
                }
            }
            _photoState.update { it.copy(isExporting = false) }
        }
    }

    // --- Batch Processing ---

    fun setBatchUris(uris: List<Uri>) {
        _batchUris.value = uris
        _batchProgress.value = BatchProgress(totalCount = uris.size)
    }

    fun startBatchProcessing(
        resolution: InferenceResolution,
        saveColor: Boolean,
        saveGray8: Boolean,
        saveGray16: Boolean,
        invertDepth: Boolean
    ) {
        val uris = _batchUris.value
        if (uris.isEmpty()) return
        val cmap = _selectedColormap.value

        batchJob?.cancel()
        batchJob = viewModelScope.launch(Dispatchers.IO) {
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val subFolder = "DepthAnythingV2/Batch_$stamp"
            val logs = mutableListOf<String>()
            var savedFiles = 0

            _batchProgress.value = BatchProgress(
                isRunning = true,
                currentIndex = 0,
                totalCount = uris.size,
                logs = listOf("Starting batch of ${uris.size} images (${_activeModel.value.displayName}, ${cmap.name}, ${resolution.label})...")
            )

            try {
                depthEngine.ensureLoaded(_activeModel.value)
                _modelReady.value = true

                for ((idx, uri) in uris.withIndex()) {
                    val displayName = MediaExporter.getDisplayName(appContext, uri)
                    _batchProgress.update {
                        it.copy(currentIndex = idx + 1, currentFileName = displayName)
                    }

                    val bmp = MediaExporter.loadOrientedBitmap(appContext, uri, maxDimension = 2048)
                    if (bmp == null) {
                        logs.add("⚠ Skipped $displayName (unreadable)")
                        _batchProgress.update { it.copy(logs = logs.toList()) }
                        continue
                    }

                    val depth = depthEngine.estimateDepth(bmp, targetSize = resolution.size)
                    val preview = colormapRegistry.renderDepthBitmap(
                        depth, cmap.index, invertDepth, false,
                        outWidth = minOf(512, depth.origWidth),
                        outHeight = minOf(512, depth.origHeight)
                    )
                    _batchProgress.update { it.copy(previewBitmap = preview) }

                    val createdTags = mutableListOf<String>()
                    if (saveColor) {
                        val colorBmp = colormapRegistry.renderDepthBitmap(
                            depth, cmap.index, invertDepth, false, depth.origWidth, depth.origHeight
                        )
                        MediaExporter.saveBitmapPngToGallery(appContext, colorBmp, displayName, "depth_${cmap.name}", subFolder)
                        colorBmp.recycle()
                        savedFiles++
                        createdTags.add(cmap.name)
                    }
                    if (saveGray8) {
                        val grayBmp = colormapRegistry.renderDepthBitmap(
                            depth, cmap.index, invertDepth, true, depth.origWidth, depth.origHeight
                        )
                        MediaExporter.saveBitmapPngToGallery(appContext, grayBmp, displayName, "depth_gray8", subFolder)
                        grayBmp.recycle()
                        savedFiles++
                        createdTags.add("8-bit")
                    }
                    if (saveGray16) {
                        val name16 = "${displayName}_depth_16bit.png"
                        MediaExporter.savePngToGallery(appContext, name16, subFolder) { out ->
                            Png16Encoder.encode16BitGrayscalePng(
                                depth.normalizedDepth, depth.depthWidth, depth.depthHeight,
                                depth.origWidth, depth.origHeight, invertDepth, out
                            )
                        }
                        savedFiles++
                        createdTags.add("16-bit")
                    }
                    bmp.recycle()

                    logs.add("✓ [${idx + 1}/${uris.size}] $displayName (${depth.inferenceTimeMs}ms) → ${createdTags.joinToString(", ")}")
                    _batchProgress.update {
                        it.copy(logs = logs.toList(), savedCount = savedFiles)
                    }
                }

                logs.add("Done! Saved $savedFiles files to Pictures/$subFolder")
                _batchProgress.update {
                    it.copy(isRunning = false, isDone = true, logs = logs.toList(), savedCount = savedFiles)
                }
            } catch (e: CancellationException) {
                logs.add("Cancelled by user after $savedFiles saved files.")
                _batchProgress.update { it.copy(isRunning = false, logs = logs.toList()) }
            } catch (e: Exception) {
                logs.add("Error: ${e.message}")
                _batchProgress.update { it.copy(isRunning = false, logs = logs.toList()) }
            }
        }
    }

    fun cancelBatch() {
        batchJob?.cancel()
    }

    // --- Video Processing ---

    fun selectVideoUri(uri: Uri) {
        _selectedVideoUri.value = uri
        _selectedVideoName.value = MediaExporter.getDisplayName(appContext, uri)
        _videoProgress.value = VideoProgress()
    }

    fun startVideoProcessing(
        layoutMode: VideoLayoutMode,
        targetFps: Int,
        resolution: InferenceResolution,
        invertDepth: Boolean,
        temporalSmoothing: Boolean
    ) {
        val uri = _selectedVideoUri.value ?: return
        val cmap = _selectedColormap.value

        videoJob?.cancel()
        videoJob = viewModelScope.launch(Dispatchers.Default) {
            _videoProgress.value = VideoProgress(isRunning = true)
            try {
                val result = videoProcessor.processVideo(
                    videoUri = uri,
                    colormapIndex = cmap.index,
                    colormapName = cmap.name,
                    layoutMode = layoutMode,
                    targetFps = targetFps,
                    inferenceSize = resolution.size,
                    invertDepth = invertDepth,
                    temporalSmoothing = temporalSmoothing
                ) { frameIdx, totalFrames, fps, preview, firstOrig, firstDepth ->
                    _videoProgress.update {
                        it.copy(
                            isRunning = true,
                            currentFrame = frameIdx,
                            totalFrames = totalFrames,
                            fpsEstimate = fps,
                            previewBitmap = preview,
                            firstOriginalFrame = firstOrig,
                            firstDepthFrame = firstDepth
                        )
                    }
                }
                _modelReady.value = true
                _videoProgress.update {
                    it.copy(
                        isRunning = false,
                        isDone = true,
                        outputUri = result.galleryUri,
                        outputDisplayName = result.displayName,
                        firstOriginalFrame = result.firstOriginal,
                        firstDepthFrame = result.firstDepth
                    )
                }
            } catch (e: CancellationException) {
                _videoProgress.update {
                    it.copy(isRunning = false, errorMessage = "Video processing cancelled")
                }
            } catch (e: Exception) {
                _videoProgress.update {
                    it.copy(isRunning = false, errorMessage = "Video error: ${e.message}")
                }
            }
        }
    }

    fun cancelVideo() {
        videoJob?.cancel()
    }

    fun openVideo(share: Boolean) {
        val uri = _videoProgress.value.outputUri ?: return
        MediaExporter.shareOrOpenVideo(appContext, uri, share)
    }

    override fun onCleared() {
        super.onCleared()
        depthEngine.close()
    }
}
