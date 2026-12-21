<h1 align="center"><img src="branding/savekey-banner.svg" alt="SaveKey" width="480"></h1>

**SaveKey for Android** is the Android version of [SaveKey](https://github.com/Solo-in-Code/SaveKey-for-Iphone),
the KeePass password manager for iPhone. It opens the same standard KeePass `.kdbx` files, so one
database works on both phones and with KeePass, KeePassXC and KeePassDX on computers.

Releases are on [GitHub Releases](https://github.com/Solo-in-Code/SaveKey-for-Android/releases).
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

## Checking a download

SaveKey keeps your passwords, so check that a download really comes from its maintainer before you
install it. Every release has a list of checksums, `SHA256SUMS`, signed with the **Solo-in-Code
release key**, the OpenPGP key that signs all of Solo-in-Code's projects (InLines' and SeedLock's
releases too). Its fingerprint is:

```
E435 21D9 44AE 9BAA 9FB2  D11D 08B6 5FB6 5CB1 D806
```

It is also on [keys.openpgp.org](https://keys.openpgp.org/search?q=E43521D944AE9BAA9FB2D11D08B65FB65CB1D806).
No key is on GitHub: the maintainer signs each release on their own computer, so even someone who
took over this GitHub page could not sign a download.

1. Install GnuPG: usually there on Linux (`gpg`; Arch: `sudo pacman -S gnupg`), `brew install
   gnupg` on a Mac, [Gpg4win](https://gpg4win.org) on Windows.
2. Download the release's APK, `SHA256SUMS`, `SHA256SUMS.asc`, and the key
   [`docs/release-key.asc`](docs/release-key.asc), into one folder.
3. In a terminal in that folder:

   ```sh
   gpg --import release-key.asc
   gpg --verify SHA256SUMS.asc SHA256SUMS
   sha256sum -c --ignore-missing SHA256SUMS     # Mac: shasum -a 256 -c --ignore-missing SHA256SUMS
   ```

4. `gpg` must say **Good signature** and show the fingerprint above (a warning that the key "is not
   certified with a trusted signature" is normal: the fingerprint is what counts). The APK you
   downloaded must say **OK**. If not, do not install it.

**Android** also checks every update by itself: it installs one only when it is signed with the
same key as the app already there. The SHA-256 fingerprint of SaveKey's signing certificate, from
1.3.0 on, is:

```
6C:CE:DF:6E:94:68:7D:1D:A0:C2:74:70:A8:1B:18:B8:C0:EB:A1:9A:50:78:97:43:74:65:74:D8:C2:8F:63:AE
```

(also in [`.github/signing-certificate-sha256.txt`](.github/signing-certificate-sha256.txt)).
`apksigner verify --print-certs SaveKey-….apk` shows it for a download; apps such as AppVerifier
and Obtainium can check it on the phone.

### Coming from SaveKey 1.2.0 or earlier

SaveKey 1.0.0 to 1.2.0 were signed with a previous key, `99:EE:F6:…:53:AB`, that can no longer be
used. Android installs 1.3.0 and later only after the earlier version is uninstalled, once:

1. Note which databases SaveKey shows, and where each file is. Your database files are your own
   files (in Files, Downloads, a synced folder…), and uninstalling SaveKey does not touch them.
2. Uninstall SaveKey, install the new version, and add your databases again.

SaveKey's own settings, fingerprint unlock and the backups it keeps before each save are removed
with the old version, so set them up again.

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
