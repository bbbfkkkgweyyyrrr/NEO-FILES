# NEO FILES

An Android file-manager foundation built with Kotlin, Jetpack Compose and Material 3.

## Implemented in the current baseline

- Home screen and three-section navigation
- User-selected folder access through Android Storage Access Framework
- Persistent URI permission for the selected folder during normal app use
- Browse folders and files, including nested folders
- Name search within the current folder
- Folder-first alphabetical ordering
- List and grid layouts
- Create folders, delete items, open files and share files
- Light, dark and system theme choices
- GitHub Actions workflow configured to build a debug APK

## Not yet implemented

Rename and move operations, multi-select, archive tools, duplicate detection, trash, storage analysis, media-specific views, persistent settings, and a signed release APK are not part of this initial baseline.

## Storage access

Android restricts access to shared storage. NEO FILES asks the user to select a folder using the system folder picker. It does not bypass Android sandboxing or access other apps' private data.

## Build

Open **Actions** in GitHub and select **Android CI**. The workflow is configured to build a debug APK and upload it as an artifact. A successful build has not yet been confirmed.

## Requirements

- Android 7.0 (API 24) or newer
- Java 17 for the build
