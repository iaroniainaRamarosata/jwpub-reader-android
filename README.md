# JWPUB Reader for Android 4.0+ (API 14+)

A lightweight, offline-first Android reader project built to run smoothly on older **Android 4.0+ (Ice Cream Sandwich / Jelly Bean / KitKat)** devices.

## Features
- **Android 4.0+ Compatible (`minSdkVersion 14`)**: Uses `androidx.appcompat:1.3.1`, `androidx.recyclerview:1.2.1`, and built-in Android `ZipInputStream`, `SQLiteDatabase`, and `WebView` with zero heavy dependencies.
- **JWPUB Container & SQLite Parser**: Unpacks `.jwpub` ZIP archives, reads `manifest.json`, extracts the inner `contents` archive, and queries the embedded SQLite `Document` table.
- **Fast Offline Reader**: Displays HTML documents in a lightweight `WebView` with font size controls (`A-` / `A+`) and Light / Sepia / Dark reading themes.
- **Local Bookmarks & Study Notes**: Saves imported publications and personal notes in a local SQLite database (`library_app.db`).
- **Note on Encrypted `.jwpub` Content**: Unencrypted and Deflate-compressed HTML `.jwpub` documents render directly. Official `.jwpub` files whose `Content` blobs are MEPS/AES-encrypted cannot be decrypted without proprietary keys; the reader still displays the publication metadata and table of contents and clearly flags encrypted blobs.

## How to Build the APK
1. Open this folder (`jwpub-reader-android4`) in **Android Studio**.
2. Let Gradle sync (uses `compileSdkVersion 30`, `minSdkVersion 14`, `targetSdkVersion 30`).
3. Click **Build > Build Bundle(s) / APK(s) > Build APK(s)** (or run `./gradlew assembleDebug` in the terminal).
4. Copy `app/build/outputs/apk/debug/app-debug.apk` to your Android 4+ device and install it (enable **Unknown sources** in Android Settings > Security).
