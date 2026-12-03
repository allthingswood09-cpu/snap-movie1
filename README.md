# Snap Movie

An Android movie maker: pick photos and clips, add music, and type or say what to change
("Add 'Happy birthday' on the second photo in big pink letters", "make it square",
"make each photo 2 seconds", "undo"). Export plays the movie once while it records,
then **Save to gallery** puts it in *Movies › Snap Movie*.

Works on Android 10 and newer.

## What's inside

| Part | Where |
|---|---|
| Editor screen (preview, commands, film strip, music, export) | `app/src/main/assets/index.html` |
| Android app: file picker, microphone / voice commands, saving to the gallery, back button | `app/src/main/java/com/snapmovie/app/MainActivity.java` |
| App name, icon, theme | `app/src/main/res/` |
| Automatic APK build on GitHub | `.github/workflows/build.yml` |

## Get the APK — option 1: GitHub (no software to install)

1. Create a new repository on github.com and upload everything in this folder
   (including the hidden `.github` folder and `gradlew`).
2. Open the repository's **Actions** tab. The "Build Snap Movie APK" run starts on its own;
   it takes about 4 minutes.
3. Open the finished run and download **SnapMovie-apk** (a zip with `app-debug.apk` inside).
4. On your phone, open the APK and allow your browser or Files app to install unknown apps
   when Android asks.

## Get the APK — option 2: Android Studio

1. Install Android Studio and choose **Open**, then select this folder.
2. Let it finish syncing, then choose **Build › Build App Bundle(s) / APK(s) › Build APK(s)**.
3. Or plug in your phone with USB debugging on and press **Run ▶**.

## Notes

- Movies are saved as WebM (or MP4 where the phone supports recording it). Google Photos
  and most Android players open both.
- Voice commands use the phone's own speech recognizer (Google app). The first tap on the
  mic asks for microphone permission.
- Commands are understood on the phone itself; no account or internet is needed except to
  load the fonts.
- The APK from these steps is a debug build, fine for your own phone. Publishing to the
  Play Store needs a signed release build and a Play developer account.
