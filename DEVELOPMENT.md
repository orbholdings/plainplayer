# PlainPlayer development

[Project overview](README.md) · [User guide](USER-GUIDE.md) · [Publishing checklist](PUBLISHING.md)

## Build and test

Install JDK 17 or newer, Gradle 8.13, Android SDK Platform 36 and Build Tools 36.1.0. Set `ANDROID_HOME` or `ANDROID_SDK_ROOT`. Open the repository as an existing Android project in Android Studio, or run:

```sh
gradle :app:assembleDebug
gradle :app:testReleaseUnitTest :tubehaus-native:testReleaseUnitTest
```

The debug APK is in `app/build/outputs/apk/debug/`. To build a release, run `bash build-apk.sh`. Without signing credentials this produces an unsigned APK under `app/build/outputs/apk/release/`.

For private release signing, supply all four variables: `PLAINPLAYER_KEYSTORE_FILE`, `PLAINPLAYER_KEYSTORE_PASSWORD`, `PLAINPLAYER_KEY_ALIAS` and `PLAINPLAYER_KEY_PASSWORD`. Keep them out of Git and public logs. The public release can only be updated in place by a compatible signer.

## How the project is organised

- `app/`: Android app, library, playback, navigation and sharing.
- `tubehaus-native/`: modified TubeHaus Android module. See [upstream attribution and integration notes](TUBEHAUS.md).
- [TorBox](TORBOX.md), [WireGuard](VPN.md), [automatic subtitles](SUBTITLES-UPDATE.md), and [playlist examples](playlists/) document optional integrations and formats.

## Help improve PlainPlayer

Before opening a pull request, run the relevant tests and include the steps to verify your change. For playback or navigation changes, record what you checked on a phone and, if available, Android TV. Don't include signing files, provider credentials, backups or private playback URLs.

File handling uses Android's picker for local media. The optional music scan requests audio access. Online sources and discovery require network access. PlainPlayer's password-protected backup is opt-in and excludes provider credentials. See the user guide for feature-specific limits.

Source is available under [GPLv3](LICENSE); third-party notices and licences remain with their components.
