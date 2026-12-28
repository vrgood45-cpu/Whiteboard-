HOW TO GET THE APK (needs internet once)

Option 1: GitHub, nothing to install
1. Create a free account at github.com and a new repository.
2. Unzip this project. Use "Add file > Upload files" and upload everything inside the folder.
3. The .github folder is hidden and may be skipped. If so, use "Add file > Create new file",
   name it .github/workflows/build.yml and paste in the contents of that file.
4. Open the "Actions" tab, wait for "Build APK" to turn green, open that run,
   and download "whiteboard-apk". Unzip it to get RightIAS-Whiteboard.apk.

Option 2: Android Studio
Open the folder, wait for sync, then Build > Build APK(s).

INSTALL
Copy RightIAS-Whiteboard.apk to the phone or tablet (Android 10 or newer), tap it,
and allow "install unknown apps" when asked.

Automatic person detection is added by the GitHub build. If you build in Android Studio,
run the "Add person detection files" commands from .github/workflows/build.yml first.

This is a test (debug) build, not for the Play Store. A newer build may ask you to
uninstall the old one first, which erases the board: use "Save file" before that.
