# Fit Width

Fit Width is a small Android app that picks a photo from the gallery, shows its file size and pixel dimensions, and saves a new copy whose width is 1024 px. The original file is never overwritten.

## Requirements

- JDK 17 or newer (the project targets Java 17 bytecode; JDK 21 is fine)
- Android SDK Platform 35 and Build-Tools 35.0.0
- A device or emulator running Android 8.0 (API 26) or newer

Point Gradle at the SDK with either `ANDROID_HOME` or a `local.properties` file in the project root (this file is gitignored):

```
sdk.dir=/path/to/Android/Sdk
```

## Build and run

```
./gradlew assembleDebug
./gradlew testDebugUnitTest
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

In Android Studio, open this directory and run the `app` configuration. On a device:

```
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

`minSdk` is 26, `compileSdk` and `targetSdk` are 35.

## What the screen does

One screen:

1. **Choose photo** opens the system photo picker (`PickVisualMedia`, images only). On Android 13+ that is the platform picker. On older versions AndroidX uses the photo picker backport when Play services provides it, and otherwise falls back to the document picker. The chosen URI is read with the temporary grant from the picker.
2. The preview shows the oriented image, a human-readable file size (KB/MB), and the pixel width and height after EXIF orientation.
3. **Resize to 1024 px** writes a new image to `Pictures/FitWidth` and shows that copy’s size and dimensions.

If the oriented width is already 1024 px or less, the resize button stays disabled and the screen explains that the photo was not enlarged. Nothing is saved in that case.

The screen is in English and Simplified Chinese. The header chips are Auto / EN / 中文 (系统 / EN / 中文 in Chinese). Auto follows the system language and is the default. Choosing a language calls `AppCompatDelegate.setApplicationLocales`, which persists the choice (`autoStoreLocales` below Android 13, and the system per-app language list on Android 13+). Strings live in `values/` and `values-zh-rCN/`.

## Resize

Work runs on `Dispatchers.IO`.

1. Read bounds with `inJustDecodeBounds` and the EXIF orientation (file descriptor, then stream). Quarter-turns swap width and height before the 1024 px check.
2. `inSampleSize` is the largest power of two whose decoded width and height are still at least the target. That keeps the decode at or above 1024 px instead of jumping to the next smaller power of two.
3. The bitmap is rotated with a filtered matrix so the saved file is upright, then `Bitmap.createScaledBitmap(..., filter = true)` lands on a width of 1024 px and a proportional height.
4. The copy is JPEG quality 92, PNG when the source is PNG, or WebP when the source is WebP. The name is the original base name plus `_fit1024_` and a timestamp, so a second run does not replace the first copy or the original.

On Android 10 (API 29) and newer the file is inserted with `MediaStore` into `Pictures/FitWidth` using `IS_PENDING`, then published. On Android 8–9 the app writes `Pictures/FitWidth` on shared storage and scans it into the gallery. That older path is the only one that needs `WRITE_EXTERNAL_STORAGE`.

## Permissions

| Android | Permission | When it is requested |
| --- | --- | --- |
| 13+ (API 33+) | `READ_MEDIA_IMAGES` | Only if the picked URI cannot be read. API 34+ also requests `READ_MEDIA_VISUAL_USER_SELECTED` so a partial photo grant counts. |
| 8–12 (API 26–32) | `READ_EXTERNAL_STORAGE` (`maxSdkVersion` 32) | Same fallback. The picker grant is usually enough. |
| 8–9 (API 26–28) | `WRITE_EXTERNAL_STORAGE` (`maxSdkVersion` 28) | Before saving the copy. |
| 10+ | none for the save | Scoped `MediaStore` insert. |

## Layout

```
app/src/main/java/app/fitwidth/MainActivity.kt      picker, permission requests
app/src/main/java/app/fitwidth/EditorScreen.kt      the only screen
app/src/main/java/app/fitwidth/EditorViewModel.kt   coroutine boundary
app/src/main/java/app/fitwidth/ImageEditor.kt       decode, resize, MediaStore save
app/src/main/java/app/fitwidth/ImageScale.kt        sample-size math (unit tested)
app/src/main/java/app/fitwidth/MediaPermissions.kt  version-specific permissions
```
