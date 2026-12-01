<div align="center">

  # BNM Loader

  [![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=flat&logo=android&logoColor=white)](#prerequisites)
  [![ABI](https://img.shields.io/badge/ABI-arm64--v8a-blue?style=flat)](#prerequisites)
  [![BNM Explorer](https://img.shields.io/github/v/release/SilentErased/BNMExplorer.svg?label=BNM%20Explorer)](https://github.com/SilentErased/BNMExplorer/releases/latest)

  <img src="assets/showcase.jpg" alt="BNM Loader" width="300">

</div>

<br>

An Android app that patches installed Unity IL2CPP games and injects `libBNMExplorer.so` from [BNM Explorer](https://github.com/SilentErased/BNMExplorer). It runs entirely on your phone or VR headset, no PC needed.

The app adds the library to `lib/arm64-v8a/`, hooks `System.loadLibrary` into the Unity player class dex, signs the APK, and installs it.

> [!WARNING]
> Works only with IL2CPP games built for `arm64-v8a`. The patched APK replaces the original app on install.

## Prerequisites

* Android 8.0 or newer (`minSdk 26`)
* A Unity IL2CPP game with an `arm64-v8a` build
* Internet access (the library is downloaded from GitHub on every patch)
* Permission to install unknown apps

## Quick Start

Clone the repo, open it in Android Studio, wait for the Gradle sync, and press Run.

```bash
git clone https://github.com/SilentErased/BNMLoader.git
cd BNMLoader
```

## Usage

1. Open the **APPS** tab and pick a game.
2. Press **PATCH**. A log screen opens and shows every step.
3. Confirm the install of the patched APK.
4. Launch the game.

Find the device IP:

```bash
adb shell ip addr show wlan0
```

Look for the `inet` line (for example `inet 192.168.1.101/24`), then open this in a browser on any device on the same Wi-Fi network:

```
http://192.168.1.101:8080
```

> [!TIP]
> On a standalone VR headset, open `http://127.0.0.1:8080` in the headset's own browser.

## Configuration

All options live in the **SETTINGS** tab.

| Option | What it does |
|--------|--------------|
| BNM Explorer version | `auto` uses the latest release. You can also pick any release that ships `libBNMExplorer.so` |
| Signing key | Embedded debug key by default, or your own keystore |

The **PERMISSIONS** tab holds the install-unknown-apps switch.

## Support

If this project helped you, you can support the author.

| Platform  | Link | Address |
|-----------|------|---------|
| Solana    | [![SOL](https://img.shields.io/badge/Solana-Donate-9945FF?style=for-the-badge&logo=solana&logoColor=white)](solana:8Nkp3V4p4meuyx1VRyjhVQnx2A7kSat4qy3MKRu8n1ym) | [8Nkp3V4p4meuyx1VRyjhVQnx2A7kSat4qy3MKRu8n1ym](solana:8Nkp3V4p4meuyx1VRyjhVQnx2A7kSat4qy3MKRu8n1ym) |
| Ethereum  | [![ETH](https://img.shields.io/badge/Ethereum-Donate-blue?style=for-the-badge&logo=ethereum)](ethereum:0x41D43B7A5b9Fb3cBb548476bD670d4Fb801c611A) | [0x41D43B7A5b9Fb3cBb548476bD670d4Fb801c611A](ethereum:0x41D43B7A5b9Fb3cBb548476bD670d4Fb801c611A) |
| Litecoin  | [![LTC](https://img.shields.io/badge/Litecoin-Donate-lightgrey?style=for-the-badge&logo=litecoin)](litecoin:ltc1q4cdf02pgq2lx64jp5dsk922jnzdlvt780rqms3) | [ltc1q4cdf02pgq2lx64jp5dsk922jnzdlvt780rqms3](litecoin:ltc1q4cdf02pgq2lx64jp5dsk922jnzdlvt780rqms3) |

## Credits

* [BNM Explorer](https://github.com/SilentErased/BNMExplorer) - the library this patcher injects
* [UnityPatcher](https://github.com/SilentErased/UnityPatcher) - the patching approach