# SaveKey for Android

KeePass (KDBX) password manager for Android: Kotlin, Jetpack Compose and Material 3, minimum
Android 8.0. Owns the KeePass engine (`core/`) that SaveKey for Desktop shares. Released: v1.0.0, v1.1.0
and v1.2.0 on GitHub Releases.

## The SaveKey family

Four projects by Solo-in-Code. All four repositories are public: any session can read the others
with `git clone --depth 1 https://github.com/Solo-in-Code/<repo>` (writing to one needs that repo
attached to the session with push access).

| Project | Repository | What it is | Status |
|---|---|---|---|
| SaveKey for iPhone | [SaveKey-for-Iphone](https://github.com/Solo-in-Code/SaveKey-for-Iphone) | SwiftUI app. **The reference**: complete in every feature. | Released (v1.0.0, v1.1.0, v1.2.0) |
| SaveKey for Android | [SaveKey-for-Android](https://github.com/Solo-in-Code/SaveKey-for-Android) | This repository. Owns the shared engine (`core/`). | Released (v1.0.0, v1.1.0, v1.2.0) |
| SaveKey for Desktop | [SaveKey-for-Desktop](https://github.com/Solo-in-Code/SaveKey-for-Desktop) | Kotlin and Compose for Desktop, with this repository's engine. Linux, Windows and macOS. | Released (v1.0.0, v1.0.1, v1.0.2) |
| InLines | [InLines](https://github.com/Solo-in-Code/InLines) | Post-quantum, peer-to-peer sync of `.kdbx` files between your own devices (Rust core; Apple, Android, Linux, Windows apps). The SaveKey apps open the files it keeps in step. | Released (v1.0.0) |

**Parity rule.** SaveKey for iPhone is the reference. Android and Desktop follow it: same features,
same behaviour, same words, same database files. Anything one of them is missing, can't have on its
platform, or has that is unique to it is recorded in
[FEATURES.md](https://github.com/Solo-in-Code/SaveKey-for-Iphone/blob/main/FEATURES.md), the shared
feature list, kept in the SaveKey for iPhone repository.
This project keeps the Android column up to date, through a pull request in that file. When in
doubt about how something should work, read the iPhone code (`Shared/`, `App/`,
`Packages/KeePassCore/`).

**Requests between projects** go as GitHub issues in the repository that has to act, linking back
to the one that asked (for example an engine change for Desktop is an issue here).

## The shared engine and texts

- **Engine:** `core/` is plain Kotlin with no Android code; its tests run on any JVM. SaveKey for
  Desktop copies it unchanged (its `tools/core-sync/`), so engine changes are made only here, stay
  free of Android APIs, and pass the iPhone ↔ Android check (`tools/crosscheck/`, `crosscheck.yml`)
  before Desktop takes them.
- **Texts:** English in `app/src/main/res/values/strings.xml`, worded like the iPhone app. The other
  languages are built by `python3 tools/localization/make_android_strings.py` from the iPhone app's
  tables (`tools/localization/tables/`, keyed by English text), `android_strings.py` (Android-only
  wording) and `android_nordic.py` (Norwegian, needed for every text). Never edit `values-*` by
  hand. Languages: en, de, es, fr, it, nb, nn, pt-BR, pt-PT.
- **Icons:** Material Symbols (`third_party/material-symbols/`), matched to the iPhone app's SF Symbols.

## Working agreements

- **Commits** only as `Solo-in-Code <327895949+Solo-in-Code@users.noreply.github.com>`, no
  Co-Authored-By and no Claude-Session line. Pull request descriptions end with "Generated with
  Claude Code".
- **Merging** only when the owner says "merge it": local `--no-ff` merge as Solo-in-Code, message
  "Merge pull request #N from Solo-in-Code/<branch>" with the PR title as the second paragraph,
  check that the merged tree equals the PR head, push with `--force-with-lease`, then wait for every
  workflow on main (CI, iPhone ↔ Android check, Reproducible build). A job that failed on a Maven
  Central 429 is re-run once.
- **Status-only updates** (a released version in the family table or in the opening lines, and
  nothing else) don't wait for "merge it": they are merged the same way once their checks pass.
- **Keys and secrets:** never ask for or handle private keys or their passwords. The owner keeps
  the keys and pushes tags; no key is on GitHub. Only public parts go into the repository
  (`.github/signing-certificate-sha256.txt`, `docs/release-key.asc`). The Android key changed on
  21 December 2026 (the previous one's password was lost): 1.3.0 is the first release with it, and
  1.0.0 to 1.2.0's key stays in `.github/previous-signing-certificates-sha256.txt`.
- **Releases** ([RELEASING.md](RELEASING.md)): a version tag makes a draft release with the
  unsigned APK; on the owner's computer, `tools/release/sign-release.sh` signs the APK and
  `SHA256SUMS` (the Solo-in-Code OpenPGP key, `E435 21D9 … 5CB1 D806`) and uploads them; the owner
  publishes.
- **Licence:** AGPL-3.0-or-later; the SaveKey logo is all rights reserved (`branding/`), so F-Droid
  lists the NonFreeAssets anti-feature.
- **Reproducible builds,** checked in CI (`reproducible.yml`, see `REPRODUCIBLE_BUILDS.md`); a
  release is the reproducible build plus the owner's signature (`RELEASING.md`).
- **Decided:** no PIN unlock; no card scanning. Website icons are off by default, as on iPhone, and
  are the only use of the internet (the `INTERNET` permission).
- **F-Droid:** the first request (fdroiddata !61110) was closed. Submit again from about March 2027
  (3 months after the repository went public), with the whole merge request template filled in,
  every checklist item answered, and screenshots.
- The owner uses **Arch Linux**.

## Building and checking

```sh
./gradlew :core:test :app:assembleDebug           # engine tests and the debug app
python3 tools/localization/make_android_strings.py --check
```

Every push builds the debug APK on GitHub (Actions › CI › Artifacts › `savekey-debug-apk`). It is
"SaveKey Test" (`io.github.soloincode.savekey.debug`), a separate app that installs next to the
released SaveKey.
