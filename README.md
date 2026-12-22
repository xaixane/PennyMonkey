# PennyMonkey for Android

A personal money tracker: categories with monthly budgets, cards, and fast entry. Everything stays on the phone. No account, no server, no sample data.

## Build

Needs Android 11 or newer on the phone, and JDK 17+ with the Android SDK (Android Studio has both) on the computer.

    ./gradlew testDebugUnitTest assembleRelease

The APK is `app/build/outputs/apk/release/app-release.apk`. With the phone connected and USB debugging on:

    ./gradlew installRelease

The APK is signed with the build computer's debug key (`~/.android/debug.keystore`). Keep that file: an APK signed with a different key will not install over the app, and uninstalling erases your entries. Settings has CSV export and a backup file; take one before uninstalling.

## Quick add

- Long-press the app icon, or add the Quick Settings tile from Settings.
- Tap the back of the phone: choose the separate "Add Money" app as the gesture action.
- Shake: switch it on in Settings. It needs "Display over other apps".
