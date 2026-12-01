# BNMLoader

Android patcher for unity il2cpp arm64-v8a games. Injects `libBNMExplorer.so`
from [BNMExplorer](https://github.com/SilentErased/BNMExplorer) into an installed
game: adds the library to `lib/arm64-v8a/`, hooks `System.loadLibrary` into the
unity player class dex, signs the apk and installs it. Runs on the device.

## Build

Open the project in Android Studio, let it sync and press Run.

## Interface

- APPS tab lists unity games. Pick one and press PATCH. A patch screen opens with
  the app header on top and the log console below. Every step is logged there.
- PERMISSIONS tab holds the install-unknown-apps switch.
- SETTINGS tab picks the bnmexplorer version (auto or any release that ships
  libBNMExplorer.so) and the signing key (default embedded debug key or a custom
  keystore).

## Notes

The library is downloaded fresh on every patch run. After launching a patched game
open `http://<device-ip>:8080` in a browser on the same Wi-Fi network.
