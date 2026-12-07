# Releasing SaveKey

Releases are built, signed and published by GitHub Actions
([Release](.github/workflows/release.yml)) when a version tag is pushed. Each release is the
reproducible unsigned build plus a signature made with SaveKey's private key, so F-Droid and anyone
else can check it (see [REPRODUCIBLE_BUILDS.md](REPRODUCIBLE_BUILDS.md)).

## Once: the signing key

The key identifies SaveKey to Android: every update must be signed with it, or Android refuses to
install the update. **Make it on your own computer, keep a backup in two safe places (for example
your password manager and an offline drive), and never put it in the repository.** If it is lost,
SaveKey can never be updated again under the same app ID. If someone else gets it, they can publish
fake updates.

1. **Make the key.** You need `keytool`, which comes with every JDK:
   - **Arch Linux:** `sudo pacman -S jdk17-openjdk`
   - **Debian/Ubuntu:** `sudo apt install openjdk-17-jdk-headless`
   - **Mac with Android Studio:** it's in `/Applications/Android Studio.app/Contents/jbr/Contents/Home/bin/keytool`

   Use a long, random password, and save it in your password manager.

   ```
   keytool -genkeypair -v -keystore savekey-release.jks -alias savekey \
     -keyalg RSA -keysize 4096 -validity 36500 -dname "CN=Solo-in-Code"
   ```

   It asks for the password twice. This is a PKCS12 key store, so the key has the same password.

2. **Show its fingerprint** (the SHA-256 line). This is what gets published:

   ```
   keytool -list -v -keystore savekey-release.jks -alias savekey | grep SHA256
   ```

3. **Give the key to GitHub** as three repository secrets. GitHub keeps secrets encrypted. They are
   only used by the release workflow, and never shown in logs.

   | Name | Value |
   |---|---|
   | `SAVEKEY_KEYSTORE_BASE64` | the key store file as Base64 |
   | `SAVEKEY_KEYSTORE_PASSWORD` | the password |
   | `SAVEKEY_KEY_ALIAS` | `savekey` |
   | `SAVEKEY_KEY_PASSWORD` | only if the key has its own password (an older JKS key store); otherwise leave it out |

   **With the GitHub CLI** (Arch: `sudo pacman -S github-cli`, then `gh auth login`), from the folder
   with the key. Nothing is copied by hand, and the password is typed at a prompt:

   ```
   base64 -w0 savekey-release.jks | gh secret set SAVEKEY_KEYSTORE_BASE64 -R Solo-in-Code/SaveKey-for-Android
   gh secret set SAVEKEY_KEYSTORE_PASSWORD -R Solo-in-Code/SaveKey-for-Android
   gh secret set SAVEKEY_KEY_ALIAS -R Solo-in-Code/SaveKey-for-Android --body savekey
   ```

   **Or on the website:** the repository → Settings → Secrets and variables → Actions → New
   repository secret, three times. For the first one, paste the output of
   `base64 -w0 savekey-release.jks` (on a Mac: `base64 -i savekey-release.jks`).

4. **Publish the fingerprint:** put it in `.github/signing-certificate-sha256.txt`, in the README
   and in REPRODUCIBLE_BUILDS.md. From then on, the release workflow refuses to publish an APK
   signed with any other key.

## Every release

1. In `app/build.gradle.kts`, raise `versionCode` by one and set `versionName` (for example 1.0.1).
2. Write `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt` (500 characters at most; F-Droid
   shows it).
3. Merge to `main`, then tag that commit and push the tag:

   ```
   git tag v1.0.1
   git push origin v1.0.1
   ```

The workflow checks that the tag matches `versionName`, then:
- builds and signs the APK
- checks the signature and that the signed APK is the unsigned build plus the signature
- publishes the GitHub Release with `SaveKey-<version>.apk`, the unsigned APK, the SHA-256 values
  and the certificate fingerprint

F-Droid notices the new tag by itself (see [fdroid/README.md](fdroid/README.md)). When you update
`fdroid/io.github.soloincode.savekey.yml` here, `commit:` is the tag's full commit hash
(`git rev-parse v1.0.1^{commit}`).
