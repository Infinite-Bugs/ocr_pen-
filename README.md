# OCR Pen

An Android app that reads text through a USB endoscope. It shows the live video from the
endoscope, freezes a frame when you tap **Capture**, recognizes the English text in it with
on-device OCR, lets you edit the result, copy it, or have it read aloud.

* Works with any standard USB Video Class (UVC) endoscope, powered from the phone over a USB-C OTG adapter.
* Android 12 (API 31) or newer, any manufacturer. No vendor-specific code.
* Fully offline. No accounts, no analytics, no network permission. The captured image and the text
  are kept in memory only and are never saved or sent anywhere.

> **Status:** the code builds in CI and the pure logic has unit tests. The camera path (USB
> permission, preview, frame capture) could not be exercised without hardware and still needs a
> manual check on a real phone with a real endoscope. See [Manual test checklist](#manual-test-checklist).

## How it works

1. Open the app. With no camera attached it says so.
2. Plug in the endoscope. Android asks for permission to use the USB device; tap **Allow**.
3. The live preview appears.
4. Tap **Capture**. The current frame is frozen and OCR runs on it.
5. The recognized text appears in an editable box (or "No text found").
6. **Copy** puts the box's text on the clipboard. **Read aloud** speaks it; the same button turns
   into **Stop**. The gear button next to Capture opens Settings: **Reading voice** (pick one of the English
   voices installed on the phone; the app speaks a sample) and **Camera resolution**.
7. **Retake** returns to the live preview.

Next to the text, the app shows the image size, the recognizer's average confidence, and a warning
when the image is low resolution or the recognizer is unsure. Endoscopes are low-resolution and
fixed-focus, so small print will often be misread; the app makes that visible rather than hiding it.

## Setup

Requirements: Android Studio (current stable) or just a JDK 17+, and the Android SDK with
platform 37 (Android Studio and the Gradle build download it for you if the licenses are accepted).

```sh
git clone https://github.com/Infinite-Bugs/ocr_pen-.git
cd ocr_pen-
```

Open the folder in Android Studio and let Gradle sync, or use the command line below.

## Build

```sh
./gradlew :app:testDebugUnitTest   # unit tests
./gradlew :app:assembleDebug       # builds app/build/outputs/apk/debug/app-debug.apk
```

The first build downloads the Gradle distribution, the Android Gradle Plugin and the dependencies.

### Continuous integration

`.github/workflows/build-debug-apk.yml` runs on every push and pull request. It runs the unit
tests, builds the debug APK, checks that the merged manifest has no `INTERNET` permission, and
uploads the APK as the workflow artifact **ocr-pen-debug-apk** (Actions tab → the run → Artifacts).

## Install the APK on a phone

1. Download the **ocr-pen-debug-apk** artifact from the latest successful run of the *Build debug
   APK* workflow and unzip it. GitHub wraps artifacts in a zip.
2. Copy `app-debug.apk` to the phone (or open the download on the phone) and tap it. Android will ask
   you to allow installs from that source ("Install unknown apps"); allow it for the app you used to
   open the file.
   Or, with USB debugging enabled and the phone connected to a computer:
   ```sh
   adb install -r app-debug.apk
   ```
3. Plug the endoscope into the phone through a USB-C OTG adapter and open **OCR Pen**.

The debug APK is signed with the standard debug key. It is meant for your own phone, not for
publishing.

## Choices

### UVC library: UVCAndroid (`com.herohan:UVCAndroid:1.0.13`)

Android has no public API for UVC cameras that are not exposed through Camera2, so an app needs a
library that speaks the UVC protocol over `UsbManager`. I compared the open-source options by
reading their repositories (checked December 2026):

| Library | Last commit | Notes |
|---|---|---|
| **shiyinghan/UVCAndroid** (chosen) | 2026-11-28, at least 10 commits in 2026 | On Maven Central, Apache-2.0, 16 KB page-size support since 1.0.10, Android 14+ USB-permission fix, `StateCallback`-style API, frame callback that delivers NV21 in memory |
| saki4510t/UVCCamera (the original) | 2018 | Unmaintained, not on Maven Central, native code predates 16 KB pages |
| jiangdongguo/AndroidUSBCamera (AUSBC) | 2024-09 | Built on the original; JitPack only; no recent activity |
| alexey-pelykh/UVCCamera (`org.uvccamera:lib`) | 2026-03 | Active hard fork, on Maven Central; a close second, but a younger API with a Flutter focus |

UVCAndroid was the only one that was both actively maintained and ready for current Android
(16 KB pages, recent target SDKs). It is pulled from Maven Central, so no extra repository is needed.

How the app uses it: `UvcCameraController` wraps `CameraHelper`. It opens the camera in the library's
default mode (640×480 MJPEG) because many endoscopes advertise high-resolution modes that their
USB link cannot carry cleanly; the picture arrives torn into shifted blocks. An early version picked
the largest mode automatically and produced exactly that on a 1/9" sensor endoscope that lists up to
2592×1944. Higher modes read small print better, so **Settings → Camera resolution** lists
what your camera offers; pick one, and step back down if the image glitches. The choice is saved. If
opening a chosen mode fails, "Try again" falls back to the default. For capture it registers a frame
callback that copies one NV21 frame only when you tap Capture, then converts it to a bitmap in memory.

The library's manifest adds permissions this app does not want (audio recording, external storage,
foreground service) and marks USB host as a required hardware feature. The app's manifest removes
the permissions and relaxes the feature so the app can install on any phone and explain clearly when
USB host is missing.

### ML Kit model: bundled (`com.google.mlkit:text-recognition:16.0.1`)

ML Kit offers the Latin text model in two ways:

| | Bundled in the app (chosen) | Via Google Play services |
|---|---|---|
| Dependency | `com.google.mlkit:text-recognition` | `com.google.android.gms:play-services-mlkit-text-recognition` |
| Works offline immediately | Yes | Only after the model has been downloaded once (needs a network and Play services) |
| Needs Google Play services | No | Yes |
| App size | About 4 MB more per CPU architecture | About 260 KB more |
| Model updates | With app updates | Delivered by Google Play services |

The brief asks for something that works offline on any Android phone with no manufacturer
dependence, and some Android phones ship without Google Play services. Bundling the model is the
only option that always works, so the extra APK size is the price. If you only ever install on phones with
Play services and want a smaller APK, swap the dependency in `gradle/libs.versions.toml` and add the
`com.google.mlkit.vision.DEPENDENCIES` meta-data from the ML Kit docs; the app code does not change.

### Other decisions

* **Settings:** the voice and the camera resolution are the only things the app stores (private
  preferences). Captured images and text are never stored.
* **Voice setting:** the picker lists English voices that work offline (voices that need a network are
  hidden), grouped by region and numbered. The choice is saved in the app's private preferences (the
  only thing the app stores) and falls back to the default English voice if that voice is later
  removed. More voices can be installed in the phone's own text-to-speech settings.
* **Text to speech:** Android's `TextToSpeech`, language `Locale.ENGLISH`. Created on first use. If no
  engine or no English voice is installed, a message says what to install. Long text is split at
  sentence boundaries to stay under the engine's input limit.
* **Camera permission:** Android requires the `CAMERA` runtime permission before any app can open a
  USB video device, even though the phone's own cameras are never used. The app asks for it when it
  sees a USB camera, and explains why if you decline.
* **Rotation:** the activity handles orientation changes itself instead of being recreated, so the
  USB camera keeps streaming. The layout switches between stacked (portrait) and side by side
  (landscape). State (still, text) also survives activity recreation through a `ViewModel`.
* **Privacy:** no `INTERNET` permission (CI fails if it comes back), no file I/O for captured data,
  `allowBackup=false`.
* **SDK levels:** `minSdk 31`, `compileSdk`/`targetSdk 37` (Android 17), Android Gradle Plugin 9.5
  with its built-in Kotlin support.

## Project layout

```
app/src/main/java/com/infinitebugs/ocrpen/
  MainActivity.kt          the single screen; permissions, buttons, rendering
  MainViewModel.kt         state that survives recreation; capture -> bitmap -> OCR
  OcrApplication.kt        initialises the UVC library
  camera/                  UvcCameraController, Nv21Frame, ResolutionChooser
  ocr/                     OcrEngine (ML Kit), OcrTextFormatter, QualityAssessor
  speech/                  SpeechController (TextToSpeech), TextChunker, VoiceChooser
  SettingsStore.kt         saved voice and resolution choices
app/src/test/              unit tests for the pure logic
```

## Known limitations

* **Accuracy is limited by the endoscope.** Fixed focus, low resolution (often 640×480), uneven
  lighting and a curved lens all hurt. Expect to get usable text from larger print held at the
  focus distance, and errors on small print. Hold the tip steady and square to the page, and avoid
  glare from the built-in LEDs. Endoscopes are usually sharpest at a fixed distance (the one tested
  here is specified for 2-10 cm), so move it closer or further until the text is crisp.
* **Not yet verified on hardware.** See the checklist below.
* One camera at a time; if several are attached, the last one detected is used.
* No image rotation or mirroring control. If your endoscope's image is upside down, OCR is unlikely
  to work well until it is held the right way up.
* English (Latin script) only. No saving, history or sharing, by design.
* Phones with 32-bit or 64-bit ARM CPUs only (`arm64-v8a`, `armeabi-v7a`); x86 emulators are not
  supported, and emulators cannot pass through a USB camera anyway.
* USB permission for the camera is handled by the library with a broadcast receiver that Android
  treats as exported. This is how the library works; it only carries USB permission results.
* The debug build is not minified or optimised, and is not meant for store distribution.

## Manual test checklist

Run on an Android 12+ phone with a USB-C OTG adapter and a UVC endoscope:

- [ ] Launch with nothing plugged in: "No USB camera connected" message.
- [ ] Plug in: Camera permission prompt (first time), then the USB permission prompt, then live preview.
- [ ] Deny the USB permission: message and a *Try again* button; no crash.
- [ ] Deny the Camera permission: message and a way to retry or open settings; no crash.
- [ ] Settings → Camera resolution: pick a higher mode; the preview restarts. Step up until the image tears, then go back one.
- [ ] Capture a printed English paragraph: text appears in the box with the size/confidence notes.
- [ ] Capture a blank surface: the box says "No text found".
- [ ] Edit the text, then **Copy**, paste somewhere: pasted text is the edited text.
- [ ] **Read aloud** speaks the edited text; **Stop** stops it.
- [ ] Gear button: pick a different voice, hear the sample, then **Read aloud** uses it (also after restarting the app).
- [ ] **Retake** returns to a live preview.
- [ ] Rotate the phone in each state (live, captured, speaking): no crash, preview and text intact.
- [ ] Unplug during live preview and during the captured state: no crash; message appears when you retake.
- [ ] Unplug and re-plug: preview resumes.
- [ ] Switch to another app and back during preview: preview resumes.

## Licenses

The app code is provided as is. Libraries: UVCAndroid (Apache-2.0, with its bundled libuvc, libusb
and libjpeg-turbo under their own licenses), ML Kit (Google APIs terms), AndroidX and Material
Components (Apache-2.0).
