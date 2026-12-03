# iPhone ↔ Android check

Makes sure SaveKey for Android and SaveKey for iPhone read each other's databases exactly.

1. The Android engine saves five test databases (`CrossCheck.kt`): AES and ChaCha20, AES-KDF,
   Argon2d and Argon2id, with and without compression, password, password + key file, key file
   only, and empty password + key file. The content has Unicode, XML characters, protected and
   empty fields, tags, history, shared and binary attachments, nested groups, an Android app link
   and the recycle bin.
2. The iPhone engine saves the same five (`ios/Sources/CrossCheck/main.swift`).
3. Each engine opens the other's files and compares a dump of every entry with the dump the
   saving engine wrote.
4. Both engines merge an Android-saved and an iPhone-saved database both ways (and one with
   itself), the way KeePassXC merges. The results (every entry, the content fingerprint and the
   counts of what changed) must be identical (`compare_merges.py`).
5. pykeepass (`pykeepass_verify.py`) and KeePassXC (`keepassxc_verify.py`) open all ten files
   as independent readers.

It runs on GitHub for every pull request, on main and weekly (`.github/workflows/crosscheck.yml`),
against the latest iPhone app.

To run it on a Linux machine with Swift, Java 17, KeePassXC and pykeepass, with the iPhone app
checked out next to this repository as `ios-app`:

```sh
CROSSCHECK_WRITE=$PWD/out/android ./gradlew :core:test --tests '*CrossCheckTest.writeForOtherEngines' --rerun
(cd tools/crosscheck/ios && swift build -c release)
tools/crosscheck/ios/.build/release/CrossCheck write $PWD/out/iphone
tools/crosscheck/ios/.build/release/CrossCheck verify $PWD/out/android
CROSSCHECK_VERIFY=$PWD/out/iphone ./gradlew :core:test --tests '*CrossCheckTest.verifyIphoneFiles' --rerun
CROSSCHECK_MERGE="$PWD/out/android|$PWD/out/iphone|$PWD/out/merges-android.json" ./gradlew :core:test --tests '*CrossCheckTest.mergeForComparison' --rerun
tools/crosscheck/ios/.build/release/CrossCheck merge $PWD/out/android $PWD/out/iphone $PWD/out/merges-iphone.json
python3 tools/crosscheck/compare_merges.py out/merges-android.json out/merges-iphone.json
python3 tools/crosscheck/pykeepass_verify.py out/android out/iphone
python3 tools/crosscheck/keepassxc_verify.py out/android out/iphone
```
