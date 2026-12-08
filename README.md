# TXCloud

TXCloud is an Android dual-pane file manager built with Kotlin and Jetpack Compose.

## Current features
- Two-pane layout: Cloud Files (GitHub) and Local Files.
- Browse the public `nuttapont3rq/TXCloud` GitHub repository and navigate folders.
- Download GitHub files through Android's document picker.
- Select a local folder with Android Storage Access Framework.
- Browse local folders, create folders, rename items, and delete items.
- GitHub Actions builds a debug APK.

## Telegram integration (in progress)
The intended Telegram provider is a normal user-account client using Telegram Client API / TDLib (MTProto), not a bot. The planned layout is a selectable Telegram chat on the cloud side and local files on the other side, with file upload/download and virtual folders represented by chat messages/captions.

TDLib Android runtime dependencies have been added. Account login, API credential setup, chat selection, and file transfer are not implemented yet. The app must not claim Telegram is connected until those steps are completed and tested.

Telegram API credentials and the user's login/session data must be entered and stored locally on the device. Never commit credentials or ask the user to paste login codes/passwords into chat.

## Build
Use JDK 17 and Android SDK 35:

```bash
gradle assembleDebug
```

The debug APK is generated at `app/build/outputs/apk/debug/app-debug.apk`.
