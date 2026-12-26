# HTML Viewer & Editor Agent Rules

These rules apply to all coding agents working in this repository.

## Project Goal

Build a native Android app named **HTML Viewer & Editor**.

The app should open, manage, edit, and preview local files, including:

- `.html`, `.htm`
- `.css`
- `.js`, `.mjs`
- `.srt`, `.vtt`
- `.csv`
- `.txt`, `.json`, `.xml`, `.md`
- `.dbml`

HTML files must open in rendered preview mode by default. Other supported text/code files should open in editor mode by default, unless a preview mode exists, such as CSV table preview, Markdown preview, the JSON tree or the DBML diagram.

## Design Source

Use the approved `HtmlViewer-design` picture boards (13 boards, 36 screens). Its `screens.mjs` and `style.css` hold the exact texts, sizes and colours. The same screens are at:

```text
https://claude.ai/artifact/Xc9xVhc1BYZ91fPGU4sfho
```

The design files are not kept in the repository. Ask the owner for the unzipped folder's path if you cannot find it, and do not commit them unless the owner says so.

Follow these designs as the visual reference, but implement them as a real Android app using native Android patterns.

## Recommended Stack

- Kotlin
- Jetpack Compose
- Material 3
- Android WebView
- Android Storage Access Framework
- MVVM-style state management

Prefer native Android APIs for file access, open-with intents, WebView preview, update install flow, and APK installation behavior.

## Android Device And ADB

ADB is located at:

```text
D:\idm\platform-tools-latest-windows\platform-tools\adb.exe
```

When installing a debug APK to the connected Android device, use this exact ADB path.

Debug install workflow:

```powershell
.\gradlew.bat assembleDebug
& "D:\idm\platform-tools-latest-windows\platform-tools\adb.exe" devices
& "D:\idm\platform-tools-latest-windows\platform-tools\adb.exe" install -r ".\app\build\outputs\apk\debug\app-debug.apk"
```

Rules:

- Before installing, confirm one Android device is connected and visible in `adb devices`.
- If multiple devices are connected, ask which device serial to use.
- Use `adb install -r` for normal debug updates.
- Use `adb install -r -d` only when intentionally downgrading.
- Do not use wireless ADB unless the user explicitly asks.
- Do not uninstall the app unless the user explicitly asks, because uninstalling can delete app data.

## GitHub Release Version Rules

Versioning starts at:

```text
0.0.1
```

Patch releases should continue as:

```text
0.0.1, 0.0.2, 0.0.3, ... 0.0.99
```

After `0.0.99`, do not automatically choose the next major/minor version. Wait for the user to explicitly say to increase the version.

When the user says to increase the version after the `0.0.x` series, continue with:

```text
1.1.0, 1.1.1, 1.1.2, ...
```

To build and publish a release, follow [RELEASING.md](RELEASING.md).

Release rules:

- Android `versionName` must match the GitHub release version.
- Android `versionCode` must increase for every APK release.
- Git tags should use the format `v0.0.1`, `v0.0.2`, etc.
- GitHub release titles should use the format `HTML Viewer & Editor v0.0.1`.
- Do not create a GitHub release unless the debug or release APK build has completed successfully.
- For release APKs, attach the APK artifact to the GitHub release when requested.
- Do not bump the version unless the user asks for a version increase or release.

## App Behavior Rules

- The Home screen is a file/folder browser for device folders and the app library.
- Tapping HTML opens rendered WebView preview by default.
- The rendered preview screen must have a three-dot menu with:
  - Edit code
  - Rename
  - Details
  - Save copy
  - Share
  - Open with
  - Delete
- The editor must support line numbers, save, undo, redo, find/search, and status information.
- Settings must include a **Check for updates** section with:
  - Current version
  - Last checked time
  - Check for updates action
  - Download update action
  - Download progress state
  - Install update action
  - Up-to-date state
- Support phones, AMOLED dark mode, foldables, and tablets.
- Tablet layouts should use two-pane UI where appropriate.

## Implementation Quality Rules

- Keep the app practical and utility-focused.
- Use Material 3 components and Android design conventions.
- Avoid marketing-style screens.
- Keep file access compatible with Android scoped storage using the Storage Access Framework.
- Register Android intent filters for supported file types.
- Use `ContentResolver` for external file URIs.
- Persist URI permissions for selected folders when possible.
- Do not hardcode user file paths in app runtime code, except for developer-only documentation or scripts.
