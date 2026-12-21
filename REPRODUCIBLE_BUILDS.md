# Reproducible builds

Anyone can build SaveKey from this source code and get **exactly the same app**, byte for byte,
as the one that is published. So you don't have to trust the published APK: you can check that it
was made from this code and nothing else.

Every push checks this on GitHub Actions ([Reproducible build](.github/workflows/reproducible.yml)).
The release app is built twice, on two Ubuntu versions and in two different folders, and the two
APKs must have the same SHA-256.

## What is the same, and what isn't

- **The APK contents** (code, resources, native library) are identical for everyone who builds the
  same version.
- **The signature** is the one part you can't reproduce. Only the maintainer has the private
  signing key, and it is what lets Android install an update over the previous version. The
  published APK is the unsigned APK plus a signature block, nothing else.
- **The signing certificate fingerprint** (SHA-256) tells you the APK was signed by SaveKey's key.
  It is also listed in every release:

  ```
  6C:CE:DF:6E:94:68:7D:1D:A0:C2:74:70:A8:1B:18:B8:C0:EB:A1:9A:50:78:97:43:74:65:74:D8:C2:8F:63:AE
  ```

  SaveKey 1.0.0 to 1.2.0 were signed with a previous key, `99:EE:F6:…:53:AB`
  (`.github/previous-signing-certificates-sha256.txt`).

## Build it yourself

You need:

- **JDK 17 or 21** (for example [Eclipse Temurin](https://adoptium.net/temurin/releases/)); both give the same app
- the **Android SDK** command-line tools, with the licences accepted
  (`sdkmanager --licenses`). Gradle downloads the exact versions it needs: build tools 35.0.0,
  NDK 27.0.12077973 and CMake 3.22.1.
- Linux is what the check uses. macOS and Windows should give the same result. If they don't,
  please open an issue.

```
git clone https://github.com/Solo-in-Code/SaveKey-for-Android.git
cd SaveKey-for-Android
git checkout v1.0.0          # the version you want to check
./gradlew --no-daemon --no-build-cache :app:assembleRelease
sha256sum app/build/outputs/apk/release/app-release-unsigned.apk
```

The Gradle download is checked against its SHA-256 (`gradle/wrapper/gradle-wrapper.properties`).

## Check a published APK

Each release lists the SHA-256 of its **unsigned** APK. If your `sha256sum` above gives the same
value, your build matches the published app.

To compare with the signed APK itself, use
[apksigcopier](https://github.com/obfusk/apksigcopier) (the tool F-Droid uses). It copies the
signature from the published APK onto your build and checks that the result is identical:

```
pip install apksigcopier
apksigcopier compare SaveKey-1.0.0.apk --unsigned app/build/outputs/apk/release/app-release-unsigned.apk \
  && echo "Same app"
```

To check who signed it, compare the certificate's SHA-256 with the fingerprint listed in the
release:

```
apksigner verify --print-certs SaveKey-1.0.0.apk     # from the Android SDK build tools
```

## What keeps the build reproducible

- **Pinned versions:** Gradle (checked by SHA-256, wrapper validated), Android Gradle Plugin,
  Kotlin, every library, build tools, NDK and CMake.
- **Nothing in the APK depends on the build:**
  - no build time, Git commit (`vcsInfo`) or Google-encrypted dependency list (`dependenciesInfo`)
  - the native Argon2 library is built with relative paths (`-ffile-prefix-map`) and no build ID
- **Same files on every checkout:** `.gitattributes` fixes line endings, so a Windows checkout has
  the same bytes.
