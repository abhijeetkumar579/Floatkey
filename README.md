# Floating Keyboard

A floating ball that opens a text box together with your normal system keyboard (Gboard, Samsung Keyboard, etc.) on top of any app. It does not replace your keyboard and contains no keyboard of its own.

## What Android allows (honest limits)

- Android only shows the keyboard for a window that has a focused text field. `InputMethodManager.showSoftInput()` cannot open the keyboard over a game that has no focused field, and there is no supported API that forces it.
- Because of that, the ball opens a small overlay window with its own text box. That window really has focus, so your default keyboard appears over any app, including games.
- Text typed there goes into the overlay box, not directly into the game. To get it into the other app:
  - With the optional Accessibility service on, Send inserts the text into the other app's focused text field. This works in apps with standard text fields. Most games draw their own UI and do not expose fields, so it usually will not work there.
  - Otherwise Send copies the text to the clipboard so you can paste it.
- While the panel is open, the overlay holds input focus. Some games pause or lose focus when that happens.
- "Focus mode" (optional) uses the Accessibility service to tap a text field in the current app so the app opens the keyboard itself. It falls back to the panel if no field is found.
- Android 13+ may grey out the Accessibility switch for apps installed from outside the Play Store. Open the app info page, tap the three dots, choose "Allow restricted settings", then enable it.
- No hidden APIs, no root.

## Features

- Draggable floating ball, remembers its position, adjustable size and opacity
- Taps are ignored while dragging
- Foreground service with notification (actions: Keyboard, Hide ball)
- Quick Settings tile to turn the ball on or off
- The ball only appears when you enable it; the service is not restarted aggressively. If Android stops it, it is restored when you reopen the app
- Target: Android 12 to 16 (minSdk 31, targetSdk 35)

## Build the APK from your phone

1. Create a GitHub repository (github.com or the GitHub app) with a `main` branch and add files (see below).
2. Open the repository, tap Actions, choose "Build APK", tap Run workflow, then Run workflow again.
3. Wait about 3 to 6 minutes until the run shows a green check.
4. Open the run, scroll to Artifacts, tap `FloatingKeyboard-debug-apk` to download a zip.
5. Unzip it with your Files app, tap `app-debug.apk`, and allow installing from this source if asked.
6. Open Floating Keyboard and follow the in-app setup.

The workflow runs automatically on every push to `main` and can be started manually.

## Notes

- There is no `gradle-wrapper.jar` (a binary file that cannot be created by typing text). The workflow installs Gradle 8.9 directly instead, so no wrapper is needed.
- The debug APK is signed with the standard debug key, which is fine for personal use.
- If a build fails, open the failed run, copy the red error lines, and ask Claude to fix them.
