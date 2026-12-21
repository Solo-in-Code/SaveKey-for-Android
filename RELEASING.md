# Releasing SaveKey

GitHub Actions ([Release](.github/workflows/release.yml)) builds a release from a version tag and
puts it on a **draft** release page. The keys never go to GitHub: on your own computer,
`tools/release/sign-release.sh` signs the APK and the checksum list and uploads them to the draft.
Then you publish it. Nothing is published by itself.

Each release is the reproducible unsigned build plus your signature, so F-Droid and anyone else can
check it (see [REPRODUCIBLE_BUILDS.md](REPRODUCIBLE_BUILDS.md)).

Two keys, both kept only by you:

| Key | Signs | Expires |
|---|---|---|
| **Solo-in-Code release key** (OpenPGP, the one SeedLock's and InLines' releases use), fingerprint `E435 21D9 44AE 9BAA 9FB2  D11D 08B6 5FB6 5CB1 D806` | `SHA256SUMS`, so anyone can check that every download comes from you | 9 October 2028: extend it before then (see InLines' [RELEASING.md](https://github.com/Solo-in-Code/InLines/blob/main/docs/RELEASING.md)), and put the new `release-key.asc` in `docs/` here too |
| **SaveKey's Android key** (`savekey-release.jks`, certificate `99:EE:F6:…:53:AB`) | The APK; Android installs an update only with the same key | Never in practice (100 years) |

SaveKey for Desktop has a release key of its own; it is not the one used here.

## Once: move the Android key off GitHub

Releases up to 1.2.0 were signed on GitHub, from repository secrets. The key itself stays the same,
so updates keep installing; only where it is used changes.

1. **Keep the key store on your computer**, outside the SaveKey folder (for example on the
   encrypted USB stick that keeps SeedLock's and InLines' keys), with a second copy in your
   password manager together with its password. If it is lost, SaveKey can never be updated again
   under the same app ID; if someone else gets it, they can sign fake updates.
2. **Check it is the right key:**

   ```sh
   sh tools/release/sign-release.sh fingerprint /path/to/savekey-release.jks
   ```

   It asks for the key store's password and must say "It is the one in
   .github/signing-certificate-sha256.txt".
3. **Delete the secrets on GitHub:** the repository → Settings → Secrets and variables → Actions,
   and delete `SAVEKEY_KEYSTORE_BASE64`, `SAVEKEY_KEYSTORE_PASSWORD`, `SAVEKEY_KEY_ALIAS` and, if it
   is there, `SAVEKEY_KEY_PASSWORD`. Or with the GitHub CLI:

   ```sh
   for s in SAVEKEY_KEYSTORE_BASE64 SAVEKEY_KEYSTORE_PASSWORD SAVEKEY_KEY_ALIAS SAVEKEY_KEY_PASSWORD; do
     gh secret delete "$s" -R Solo-in-Code/SaveKey-for-Android
   done
   ```

4. **Sign the checksums of the releases GitHub signed**, so they can be checked like the new ones.
   For each of them (the key store is needed on the command line but not used: these APKs are
   already signed, so the script only checks them):

   ```sh
   sh tools/release/sign-release.sh 1.2.0 /path/to/savekey-release.jks
   sh tools/release/sign-release.sh 1.1.0 /path/to/savekey-release.jks
   sh tools/release/sign-release.sh 1.0.0 /path/to/savekey-release.jks
   ```

   Each one checks the published APK (SaveKey's certificate, and the unsigned build plus the
   signature), then adds `SHA256SUMS` and `SHA256SUMS.asc` to that release. Delete
   `release-signing/` afterwards.

### What the signing script needs

Docker or Podman (it runs `apksigner`, `keytool` and `apksigcopier` from Debian's packages, with
no network while the key is there), GitHub's `gh` signed in (`gh auth login`), and GnuPG with the
release key. Arch: `sudo pacman -S github-cli gnupg` and `docker` or `podman`. With the Android SDK
and apksigcopier installed, it can use them instead of a container: set `APKSIGNER` to the SDK's
`apksigner`, `KEYTOOL` to `keytool` and `APKSIGCOPIER` to `apksigcopier`.

If the key store has another alias than `savekey`, set `SAVEKEY_KEY_ALIAS`.

## Every release

1. In `app/build.gradle.kts`, raise `versionCode` by one and set `versionName` (for example 1.3.0).
2. Write `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt` (500 characters at most;
   F-Droid shows it).
3. Open a pull request, let the checks pass, merge.
4. Tag the merge and push the tag:

   ```sh
   git checkout main && git pull
   git tag v1.3.0 && git push origin v1.3.0
   ```

5. *Actions › Release* checks that the tag matches `versionName`, builds the unsigned APK
   reproducibly, and makes the draft with `SaveKey-1.3.0-unsigned.apk`, `SHA256SUMS` and the notes
   from the changelog (a few minutes).
6. Sign it on your computer, with the USB stick in:

   ```sh
   sh tools/release/sign-release.sh 1.3.0 /path/to/savekey-release.jks
   ```

   It downloads the draft and checks it, signs the APK (`apksigner` asks for the key store's
   password), refuses any certificate but SaveKey's and any APK that is not the unsigned build plus
   the signature, signs `SHA256SUMS` (`gpg` asks for the Solo-in-Code release key's passphrase),
   and uploads `SaveKey-1.3.0.apk`, `SHA256SUMS` and `SHA256SUMS.asc` to the draft. Its working
   folder, `release-signing/`, is never committed; delete it afterwards.
7. Open the draft on the *Releases* page, check it, and press **Publish**.

F-Droid notices the new tag by itself (see [fdroid/README.md](fdroid/README.md)). When you update
`fdroid/io.github.soloincode.savekey.yml` here, `commit:` is the tag's full commit hash
(`git rev-parse v1.3.0^{commit}`).
