# Me dá um Download for Android

Native Android version of the desktop app. Copy a media link in any app and a
notification suggests the download, with the same actions the desktop offers.
Opening the app also picks up a copied link, and the app is a share target.

Kotlin + Jetpack Compose. Downloads use [youtubedl-android](https://github.com/yausername/youtubedl-android)
(bundled Python, yt-dlp, ffmpeg and QuickJS). yt-dlp updates itself in the
background at most once a day. Files go to `Download/Me dá um Download` through
MediaStore, without any storage permission.

## Build

Requirements: JDK 17+ (Android Studio's bundled JBR works), Android SDK with
platform `android-37.0`.

```sh
cd android
export JAVA_HOME="$HOME/Applications/Android Studio.app/Contents/jbr/Contents/Home"
export ANDROID_HOME="$HOME/Library/Android/sdk"
./gradlew :app:testDebugUnitTest   # JVM unit tests
./gradlew :app:assembleDebug       # app/build/outputs/apk/debug/app-debug.apk
./gradlew --stop                   # stop the Gradle daemon when done
```

Debug builds include only `arm64-v8a` to keep the APK smaller (~70 MB, mostly
Python and ffmpeg).

## Install

```sh
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

On Xiaomi/HyperOS the phone asks to confirm "Instalar via USB".

## Turn on "Detectar links copiados"

The app guides this from its home screen ("Ativar"). By hand:

1. Settings › Accessibility › Downloaded apps › **Me dá um Download** › on.
   HyperOS first shows its own "Perigo" warning: tick "Estou ciente…" and
   wait for the OK countdown.
2. If Android says "Restricted setting" (APKs installed from a browser or
   file manager): App info › ⋮ › **Allow restricted settings**, then step 1
   again. APKs installed with `adb install` are not restricted, so this step
   was not exercised on the test phone.
3. Allow notifications when the app asks.
4. **Battery: no restrictions.** HyperOS (SmartPower) freezes background
   processes about 3 minutes after they leave the screen, accessibility
   service included; a frozen service still receives the copy event but
   cannot finish reading the clipboard. The app's "Ajustar" tip opens
   HyperOS's battery page for the app: choose **Nenhuma restrição**.

For development the service can be enabled over adb. Read the current value
first and append, so other accessibility services stay on:

```sh
adb shell settings get secure enabled_accessibility_services
adb shell settings put secure enabled_accessibility_services \
  "<current value>:com.medaumexemplo.downloader/com.medaumexemplo.downloader.clipboard.ClipboardWatchService"
adb shell appops set com.medaumexemplo.downloader ACCESS_RESTRICTED_SETTINGS allow
```

## How the copy detection works

Android 10+ only lets the focused app (or the keyboard) read the clipboard.
The accessibility service listens only to clicks, toasts, announcements and
window-state events, and never reads window content. A click on a control
labelled "Copiar"/"Copy link", or a "Link copiado" toast, counts as a copy
(`clipboard/CopySignal.kt`). The service then adds a 1×1 px, 1 % opacity
focusable overlay window, reads the clip when it gains focus (~100 ms) and
removes it. Non-links and links suggested in the last 5 minutes produce
nothing.

Known limits:

- Android shows its own "Me dá um Download colou conteúdo da sua área de
  transferência" toast on each new clip read. Users can turn it off in
  Settings › Privacy (clipboard access notifications).
- Copies made without a labelled control (keyboard shortcuts, icon-only
  buttons without a description) are not noticed. Opening the app or using
  Share still works for those.

## Debug helpers

Debug builds register a broadcast that reads the clipboard on demand:

```sh
adb shell am broadcast -a com.medaumexemplo.downloader.PROBE_READ -p com.medaumexemplo.downloader
adb logcat -s MDD.Watch MDD.Clip MDD.Service MDD.Download MDD.Engine
```

## Layout

| Package | What it holds |
|---|---|
| `detect` | Link detector ported from `src/main/detect.js`, plus what v1 offers |
| `clipboard` | Accessibility service, copy signal, clipboard readers, setup state |
| `notify` | Notification channels and the "copied" suggestion |
| `download` | Foreground download service, yt-dlp runner and args, MediaStore |
| `transcript` | YouTube subtitles → `.txt` paragraphs and `.srt` |
| `ui` | Home screen with setup flow, translucent bottom sheet, theme |
