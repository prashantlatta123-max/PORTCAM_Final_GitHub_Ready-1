# PORTCAM — Sarotech (Prashant latta)

Complete graphical DSLR & Portrait Camera Android app tuned for Moto G31 (MediaTek Helio G85):
- **Full Graphical DSLR Interface:** Mode switcher (`PORTRAIT`, `DSLR PRO`, `PHOTO`), Rule-of-Thirds grid toggle, Flash torch toggle, Tap-to-Focus reticle, Gallery thumbnail viewer, and Front/Back camera flip.
- **Built-in Processing Engines:**
  - `IphoneVivoHybridEngine`: iPhone-style natural skin tone presets (`iPhone Natural`, `iPhone Warm Skin`, `DSLR Leica`, `Vivo Zeiss`) + MediaPipe hair/subject segmentation + Vivo-style bokeh light bloom.
  - `ProDslrCameraEngine`: CameraX + Camera2 Interop manual ISO (`100–3200`), Shutter Speed (`1/1000s–0.5s`), EV compensation, and crash-safe memory handling (`largeHeap="true"`).
  - `ZoomDetailEnhancer`: `1x / 2x / 3x` zoom selector with edge-aware detail sharpening.
  - `GallerySaver`: Saves 98% quality JPEGs into `Pictures/PORTCAM`.
- **GitHub Actions Ready:** `.github/workflows/build-apk.yml` bootstraps Gradle Wrapper automatically if needed, downloads the MediaPipe model, and builds the APK.
