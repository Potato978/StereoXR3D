# StereoXR 3D

Real-time 2D-to-Stereoscopic Side-by-Side (SBS) 3D Android app built with **Kotlin + Jetpack Compose + Material 3**, designed for **XREAL Air 2 / Air 2 Pro** and **XREAL One** XR glasses.

## Modes
- **Web Stream Mode (`WebView`)**: Persistent cookies for streaming logins (YouTube, Crunchyroll), desktop-site user-agent toggle, fullscreen video hook (`WebChromeClient.onShowCustomView`), and throttled frame capture into the 3D pipeline.
- **Screen Capture Mode (`MediaProjection` + optional Shizuku)**: Foreground service capturing live screen at 30fps or 60fps. Automatically detects running Shizuku/Sui via `ShizukuHelper` and degrades gracefully to standard `MediaProjection` when unavailable.
- **Local Media Mode (`Media3 ExoPlayer`)**: Opens local 2D videos/images or native SBS 3D files (with an AI bypass toggle) and feeds frames straight into the OpenGL ES DIBR shader.

## AI Depth Engine
- Abstracted `DepthEstimator` interface supporting runtime model swapping.
- Descriptors for **Depth Anything V2 Small (INT8)** and **MiDaS v2.1 Small** (`ONNX` and `LiteRT` descriptor types).
- Runtime `ModelDownloader` with progress updates and atomic file replacement.
- Deterministic **`FallbackHeuristicDepthEstimator`** runs automatically when weights aren't downloaded or a delegate fails, ensuring zero crashes on devices without an NPU.
- Live tunable parameters: FPS cap (`15 / 30 / 60`), resolution (`256 / 384 / 518 px`), EMA temporal smoothing, depth inversion, edge blur / hole-fill strength.

## Stereoscopic Output & Controls
- Real-time **OpenGL ES 2.0 DIBR fragment shader** (`res/raw/dibr_fragment.glsl`) with two-pass backward warping refinement and disocclusion edge filling.
- **Half-SBS (1920x1080)** and **Full-SBS (3840x1080)** output routed to connected USB-C XREAL glasses via Android's `Presentation` API (`DisplayManager`).
- Live tuning bottom sheet with presets: **Anime / Sharp**, **Live Action / Smooth**, **Low-Power 30fps**.
- All settings persisted via **Jetpack DataStore (Preferences)**.

## Building the APK in GitHub Actions
The included `.github/workflows/build-apk.yml` installs JDK 17, Android SDK, and Gradle `8.11.1`, compiles the debug APK, and uploads `StereoXR3D-debug-apk` as a workflow artifact.
