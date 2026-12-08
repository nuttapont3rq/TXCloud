# TXCloud

TXCloud is an Android dual-pane file manager project.

## Initial scope
- Cloud Files pane and Local Files pane.
- Local folder access through Android Storage Access Framework (SAF).
- File/folder listing and navigation.
- GitHub Actions workflow to build a debug APK.
- Cloud provider integration and real upload/download operations will be added after selecting the cloud API.

## Build
Open this project in Android Studio (JDK 17, Android SDK 35), or run:

```bash
gradle assembleDebug
```

The debug APK is generated at `app/build/outputs/apk/debug/app-debug.apk`.

## Current status
This is the first application scaffold. The cloud pane is a connection placeholder; it does not claim to upload or download until a cloud service/API is configured.
