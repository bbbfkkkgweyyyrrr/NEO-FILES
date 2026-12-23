# NEO FILES

A modern Android file manager built with Kotlin, Jetpack Compose and Material 3.

## Current implementation

- Home dashboard with storage overview and quick categories
- Browse a folder selected by the user through Android's Storage Access Framework
- Search, sort and switch between list/grid layouts
- Create folders, rename, delete and share files
- Light, dark and system theme settings
- Responsive Material 3 interface with subtle motion
- GitHub Actions workflow for building a debug APK

## Storage access

Android restricts access to shared storage. NEO FILES asks the user to select a folder using the system folder picker and persists that permission. It does not bypass Android sandboxing or access other apps' private data.

## Build

Open **Actions** in GitHub and run **Android CI**. The workflow builds a debug APK and uploads it as an artifact.

## Requirements

- Android 7.0 (API 24) or newer
- Java 17 for the build
