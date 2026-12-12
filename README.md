<h1 align="center"><img src="branding/savekey-banner.svg" alt="SaveKey" width="480"></h1>

**SaveKey for Android** is the Android version of [SaveKey](https://github.com/Solo-in-Code/SaveKey-for-Iphone),
the KeePass password manager for iPhone. It opens the same standard KeePass `.kdbx` files, so one
database works on both phones and with KeePass, KeePassXC and KeePassDX on computers.

Version 1.0.0 is on [GitHub Releases](https://github.com/Solo-in-Code/SaveKey-for-Android/releases).
The KeePass engine reads KDBX 3.1, 4.0 and 4.1, writes KDBX 4, and passes every test database of
the iPhone app. Databases that live in a synced folder (InLines, Syncthing, rclone, Nextcloud…) can
be opened from that folder: SaveKey then finds the file by its name, and offers to merge the
conflict copies that sync tools leave when two devices changed the database at the same time.

Like the iPhone app, SaveKey has no accounts, no servers, no tracking and no ads.

## How the project is built

| Folder | What it is |
|---|---|
| `core/` | The KeePass engine in plain Kotlin, with no Android code, so its tests run on any computer. A port of the iPhone app's `KeePassCore`. |
| `app/` | The Android app: Kotlin, Jetpack Compose, Material 3. Minimum Android 8.0 (API 26). |
| `core/src/test/resources/fixtures/` | Test databases copied from the iPhone repo, each with a `.json` dump of what it contains. |
| `tools/localization/tables/` | The translation tables of the iPhone app (7 languages). The Android string generator is still to be written. |
| `branding/` | The SaveKey logo and banners (not open source; see below). |

The engine uses Android's built-in AES, SHA and HMAC, and [Bouncy Castle](https://www.bouncycastle.org/)
for ChaCha20, Salsa20 and Argon2. Argon2 can later be swapped for faster native code through
`Argon2.implementation` without touching the rest of the engine.

Icons are [Material Symbols](https://github.com/google/material-design-icons) (Apache License 2.0,
see `third_party/material-symbols/`), matched one by one to the iPhone app's icons. The iPhone
app uses Apple's SF Symbols, which Apple allows only in apps for Apple devices.

Passphrases use the [EFF Large Wordlist](https://www.eff.org/dice), © Electronic Frontier
Foundation, licensed [CC BY 3.0 US](https://creativecommons.org/licenses/by/3.0/us/)
(`core/src/main/resources/io/github/soloincode/savekey/core/eff_large_wordlist.txt`).

## Building

Open the folder in Android Studio, or from a terminal:

```
./gradlew :core:test           # engine tests: every fixture must match its .json dump
./gradlew :app:assembleDebug   # debug app in app/build/outputs/apk/debug/
```

Every push runs both on GitHub Actions; the debug APK is attached to each run.

SaveKey builds are **reproducible**: building the release app from this source gives exactly the
published app, byte for byte. See [REPRODUCIBLE_BUILDS.md](REPRODUCIBLE_BUILDS.md) to build it
yourself and check a published APK.

Releases are signed with this certificate (SHA-256):

```
99:EE:F6:EE:F4:20:A8:84:20:EF:5C:8A:55:4D:D1:8A:C7:12:45:D9:55:4F:80:C0:B1:C1:EC:50:BB:AD:53:AB
```

## Keeping in step with the iPhone app

These files were copied from [SaveKey](https://github.com/Solo-in-Code/SaveKey-for-Iphone) at commit `23ae4e4`:

- `core/src/test/resources/fixtures/` from `Packages/KeePassCore/Tests/KeePassCoreTests/Fixtures/`
- `tools/localization/tables/` from `Tools/Localization/strings_*.py`
- `branding/` from `Branding/`
- `core/src/main/resources/.../eff_large_wordlist.txt` from `Packages/KeePassCore/Sources/KeePassCore/Resources/`

When the iPhone repo adds a test database or translations, copy them here too, so both apps keep
reading files the same way and use the same words. The iPhone ↔ Android check
(`tools/crosscheck/`) also runs every week against the latest iPhone app.

## License

SaveKey for Android is free software: you can redistribute it and/or modify it under the terms of
the [GNU Affero General Public License v3.0 or later](LICENSE), like the iPhone app.

**The SaveKey logo is not open source.** The logo (the app icon, the logo shown inside the app, and
the files in `branding/`) is Copyright © 2026 the SaveKey project, all rights reserved, and is not
covered by the GNU AGPL. See [branding/README.md](branding/README.md).
