# Testing Guide: AI Depth Loader & SBS DIBR Shader (No NPU Required)

## 1. Testing the SBS Shader Without Model Weights
1. Install and launch **StereoXR 3D** on any Android 8.0+ phone or emulator.
2. On first launch, no `.onnx` model file is required: `DepthPipelineController` automatically activates `FallbackHeuristicDepthEstimator` (`CPU (Fallback)`), which generates deterministic smooth depth maps from frame luminance, vertical perspective, and center focus.
3. Open **Local Media** and pick a static image or 2D video (or use **Web Stream** to load YouTube).
4. Tap the bottom-right **Tune** button to open the glassmorphic bottom sheet:
   - Slide **3D Intensity / Separation** between `0%` and `200%` — verify horizontal parallax shift between the Left and Right halves of the preview.
   - Adjust **Convergence** (`-0.50` to `+0.50`) — verify the zero-parallax plane moves in/out.
   - Toggle **Swap Eyes (L/R)** and **Invert Depth Map** — verify disparity flips immediately.
   - Toggle **Native SBS Bypass** — verify original left/right halves pass straight through with zero DIBR distortion (`AI: 0.0 ms`).
   - Switch **Aspect Ratio Lock** (`Fit`, `16:9`, `Stretch`) and verify letterboxing behavior.

## 2. Testing the AI Model Loader & Delegate Fallback
1. Open the **Tune** bottom sheet and scroll to **AI Depth Engine**.
2. Tap **Download** next to **Depth Anything V2 Small (INT8)** or **MiDaS v2.1 Small**.
   - While downloading, progress updates smoothly and writes to a `.part` temp file before atomic rename.
   - If offline or download fails, the app catches the exception safely and stays on `FallbackHeuristicDepthEstimator`.
3. Switch **Hardware Acceleration Delegate** between **NPU (QNN/NNAPI)**, **GPU (OpenGL/Vulkan)**, and **CPU (Multi-thread)**:
   - On devices lacking an NPU or NNAPI driver, `OnnxDepthEstimator` catches initialization errors and falls back automatically to `CPU (NNAPI fallback)` or `CPU (GPU fallback)` while displaying the active delegate in the Performance HUD.

## 3. Verifying External XREAL Display Output
1. Connect **XREAL Air 2 / Air 2 Pro / XREAL One** via USB-C DisplayPort Alt Mode.
2. Verify the header switches from `No external XR display (Preview mode)` to `XR Glasses: <display name>`, and the HUD shows `● XR OUT`.
3. Switch your glasses into **3D SBS mode** (hold brightness `+` on Air 2 series or toggle SBS in OSD on XREAL One) and choose **Half-SBS (1920x1080)** or **Full-SBS (3840x1080)** to match.
