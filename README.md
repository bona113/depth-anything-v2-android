# Depth Anything V2 Mobile (Android)

Native Android (Kotlin + Jetpack Compose + ONNX Runtime Mobile) port of [MackinationsAi/Upgraded-Depth-Anything-V2](https://github.com/MackinationsAi/Upgraded-Depth-Anything-V2), running **100% offline on-device**.

## Features

- **On-Device AI (Offline)**: Bundled quantized `Depth-Anything-V2-Small` (`ViT-S`, ~26 MB ONNX) running directly on your phone via ONNX Runtime Mobile with aspect-ratio-preserving dynamic sizing (`252px`, `336px`, `518px`, `672px`).
- **Photo Depth & Interactive Slider**: Pick from gallery or shoot directly with CameraX, compare Original vs Depth with a touch-drag wipe slider, invert depth, and switch between view modes (`Slider`, `Depth`, `Grayscale`, `Original`).
- **All 147 Matplotlib Colormaps**: Exact precomputed 256-entry RGB lookup tables for all 147 colormaps (Default 20 curated + Full 147 searchable sheet with live gradient swatches). Switching colormaps re-renders instantaneously without re-running the model.
- **8-bit & True 16-bit PNG Export**:
  - 8-bit Colorized PNG (active colormap or one-tap **Save All 20 Default Palettes**)
  - 8-bit Grayscale PNG
  - **True 16-bit Grayscale PNG** (pure Kotlin RFC-2083 encoder, `bitDepth=16, colorType=0`, bilinearly upscaled to original photo resolution) for 3D Bas-Relief, Blender displacement, and CNC heightmaps.
- **Direct Phone Camera (CameraX)**: Built-in viewfinder with rear/front lens flip, flash cycle, rule-of-thirds grid, and instant depth estimation on capture.
- **Batch Image Processing**: Queue up to 50 photos at once and export 8-bit color, 8-bit grayscale, and/or 16-bit Bas-Relief PNGs automatically to `Pictures/DepthAnythingV2/Batch_<timestamp>`.
- **On-Device Video Depth (MP4)**: Frame-by-frame depth estimation with optional **Temporal Anti-Flicker Stabilization** (EMA min/max smoothing), supporting `Side-by-Side Combined`, `Depth Color`, and `Depth Gray` layouts encoded to H.264 MP4 (`Movies/DepthAnythingV2`).

## Build from Source

```bash
gradle testDebugUnitTest assembleRelease
```

The signed, installable APK is written to:
`app/build/outputs/apk/release/app-release.apk`
