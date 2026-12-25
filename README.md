# Depth Anything V2 Mobile — CNC Relief Studio (Android v2.0)

Native Android (Kotlin + Jetpack Compose + OpenGL ES + ONNX Runtime Mobile) port of [MackinationsAi/Upgraded-Depth-Anything-V2](https://github.com/MackinationsAi/Upgraded-Depth-Anything-V2), upgraded with a **VistaSculpt-style 3D CNC Relief Studio** for wood/stone carving (VCarve, Aspire, ArtCAM), laser engraving, and 3D printing.

## What's New in v2.0 (CNC Relief Studio)

- **Upgradeable On-Device AI Models**: Bundled offline `ViT-Small INT8` (26 MB) + in-app Model Manager to download `ViT-Small FP16` (47 MB), **`ViT-Base INT8` (98 MB — recommended for CNC)**, or **`ViT-Large INT8` (331 MB — Studio Max)** over Wi-Fi.
- **Multi-Scale 2×2 Tiled HD Fusion**: Combines a global structural depth pass with 4 overlapping detail tiles (affine-aligned + raised-cosine feathered) for up to 2× sharper carvings on faces, filigree, foliage, and lettering.
- **Interactive 60 FPS OpenGL 3D Relief Viewer**: Orbit & pinch-zoom a real displaced 3D mesh with raking light angle control and 6 CNC preview materials (**Walnut**, **Oak Wood**, **Sculpt Clay**, **Marble**, **Bronze**, **Silver**).
- **VistaSculpt-Style Relief Shaping Controls**:
  - **Z-Limit (Background Cut / Flatten)** — clamps noisy backgrounds to a clean zero-plane
  - **Fine Micro-Detail Boost** — shadow-safe high-pass luminance detail fusion (prevents dark eye/shadow craters)
  - **Edge-Preserving Bilateral Smooth** — eliminates CNC chatter while keeping sharp edges
  - **Depth Curve (Gamma)** & **Relief Contrast**
  - **CNC Plaque / Medallion Borders** (`Full`, `Soft Edge`, `Plaque`, `Oval`, `Coin`) & **Intaglio Invert**
- **Finger Sculpt Brushes**: Paint directly on the shaded relief with **Raise (+)**, **Lower (-)**, **Smooth**, and **Flatten** brushes + 15-step **Undo**.
- **Watertight Binary `.STL` Export**: Exact millimeter sizing (**Width mm**, **Relief Height Z mm**, **Base Plate mm**), strictly manifold with T-junction-free bottom plate, ready for **Vectric VCarve Pro, Aspire, ArtCAM, Carveco, and Blender** (saved to `Downloads/DepthAnythingV2` or shared directly).
- **Full v1.0 Suite Included**: All **147 Matplotlib Colormaps**, before/after wipe slider, true **16-bit Grayscale PNG**, CameraX capture, batch photo processing (up to 50 photos), and H.264 MP4 video depth with temporal anti-flicker smoothing.

## Build from Source

```bash
gradle testDebugUnitTest assembleRelease
```
