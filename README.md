# NEO FILES

An Android file manager built with Kotlin, Jetpack Compose and Material 3.

## Implemented

- Home, Files, Settings and Storage Analysis sections
- User-selected folder access through Android Storage Access Framework
- Nested folder navigation
- Search in the current folder
- Image, video, music, document and folder filters
- Persistent favorites and a recently opened filter
- Name and size sorting, folders-first/files-first sorting
- List and grid layouts
- Hidden-file visibility toggle
- Multi-select items
- Create folders, rename and delete items
- Copy and move selected files/folders to another user-selected destination
- Create ZIP archives from selected items
- File details (name, type, size and modified date)
- Storage scan with file/folder counts and largest-file list (up to 10,000 entries per scan)
- Open files with compatible Android apps and share through Android Sharesheet
- Light, dark and system theme options
- GitHub Actions workflow for debug APK builds

## Storage access

Android restricts access to shared storage. NEO FILES supports two access modes: user-selected folders through the Storage Access Framework, and the Android special "All files access" permission (`MANAGE_EXTERNAL_STORAGE`) requested from the app's Settings screen. The user must grant this permission manually in Android settings. It allows access to shared storage, but not other apps' private data or protected system partitions. Distribution through Google Play is subject to Google's restricted-permission policy for `MANAGE_EXTERNAL_STORAGE`.

## Build

Open **Actions** and select **Android CI**. The workflow builds a debug APK and uploads it as an artifact when the build succeeds.

## Requirements

- Android 7.0 (API 24) or newer
- Java 17 for the build

## Current status

The app is under active development. A successful CI build of the latest commit and real-device testing are required before treating it as a release.
