# GlowCall Light — Android Video Call Screen Light Overlay

**GlowCall Light** is a native Kotlin Android app that draws a customizable, touch-passthrough color light overlay on top of any video call app (WhatsApp, Zoom, Google Meet, Discord, Instagram, etc.) so your face stays clearly lit when video calling in the dark.

## Key Features

- **Touch-Passthrough Overlay (`TYPE_APPLICATION_OVERLAY`)**: Illuminates your face while letting all taps and gestures pass right through to the video call app underneath.
- **3 Video-Call Lighting Modes**:
  - **Ring Frame**: Bright glowing border around the display edges with adjustable thickness and feathered inner softness, keeping the call video in the center unobstructed.
  - **Studio Top**: Softbox light strip near the front camera that fades gently downward.
  - **Full Soft Glow**: Translucent full-screen color tint (automatically capped to keep the call visible).
- **Color Temperature & Custom Tint**:
  - Presets: *Warm Studio*, *Daylight*, *Cool Ring*, *Soft Peach*, *Beauty Pink*, and *Sunset Glow*.
  - Real-time sliders for **Light Intensity**, **Warmth (2500K–8000K)**, **Custom Color Hue & Mix**, **Frame Thickness**, and **Edge Softness**.
- **Floating Mini Controller Pill**: Optional draggable pill over your call to one-tap toggle the light, cycle brightness, cycle color presets, or close the overlay.
- **Optional Display Brightness Boost**: With `WRITE_SETTINGS` access, raises system screen brightness when the light is turned on and automatically restores your previous brightness and auto-brightness mode when turned off.
- **Quick Settings Tile & Notification Controls**: Toggle or stop the light directly from Android's Quick Settings shade or notification actions.

## Project Structure

- `app/src/main/java/com/glowcall/lightoverlay/MainActivity.kt` — Studio control UI, live phone-frame preview, and permission flow.
- `app/src/main/java/com/glowcall/lightoverlay/overlay/LightOverlayService.kt` — `specialUse` foreground service managing the overlay window, floating pill, and notification.
- `app/src/main/java/com/glowcall/lightoverlay/overlay/ScreenLightView.kt` — Custom view rendering Ring Frame, Studio Top, and Full Soft Glow with cached quarter-scale feathering.
- `app/src/main/java/com/glowcall/lightoverlay/overlay/DraggablePillLayout.kt` — Touch-intercepting container for dragging the floating controller.
- `app/src/main/java/com/glowcall/lightoverlay/overlay/BrightnessController.kt` — Safe system brightness boost & restore helper.
- `app/src/main/java/com/glowcall/lightoverlay/tile/GlowTileService.kt` — Quick Settings tile integration.
- `app/src/main/java/com/glowcall/lightoverlay/util/ColorMath.kt` — Kelvin-to-RGB and HSV tint blending math.
- `app/src/main/java/com/glowcall/lightoverlay/data/OverlayRepository.kt` — `SharedPreferences` + `StateFlow` state sync.

## Building & Running

1. Open the `overlay app` folder in **Android Studio** (JDK 17 / Android SDK 35).
2. Let Gradle sync (`AGP 8.7.3`, `Kotlin 2.0.21`, `minSdk 26`, `targetSdk 35`).
3. Run the `app` configuration on an Android device or emulator (`Android 8.0+`).
4. On first launch, tap **Grant Overlay Access** (and optionally **Allow Brightness Control**), pick your style/color, and tap **Turn On Call Light**.

### Cloud Build (GitHub Actions)

A workflow is included at `.github/workflows/build-apk.yml`. Push this repository to GitHub (on `main` or `master`, or trigger **Build Android APK** manually from the **Actions** tab) to run `testDebugUnitTest` and `assembleDebug`, then download `glowcall-debug-apk` (`app-debug.apk`) from the workflow run's **Artifacts** section.

### Unit Tests

Run local JVM unit tests in Android Studio or via Gradle:
```bash
gradle testDebugUnitTest
```
