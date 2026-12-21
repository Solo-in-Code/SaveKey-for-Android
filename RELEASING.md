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
| **SaveKey's Android key** (`savekey-android.jks`, alias `savekey`, certificate `6C:CE:DF:…:63:AE`, made on 21 December 2026) | The APK; Android installs an update only with the same key | Never in practice (100 years) |

SaveKey for Desktop has a release key of its own; it is not the one used here.

## The previous Android key

SaveKey 1.0.0 to 1.2.0 were signed on GitHub with an earlier key (certificate `99:EE:F6:…:53:AB`),
kept as repository secrets. Its password was never saved anywhere else and is lost, so it can't
sign anything any more; SaveKey 1.3.0 is the first release with the new key, and people who have
1.2.0 or earlier uninstall it once (README, *Coming from SaveKey 1.2.0 or earlier*). Its
fingerprint stays in `.github/previous-signing-certificates-sha256.txt`, so the signing script can
still check those three releases.

Once, after the new key is in place:

1. **Delete the old key's secrets on GitHub:** the repository → Settings → Secrets and variables →
   Actions, and delete `SAVEKEY_KEYSTORE_BASE64`, `SAVEKEY_KEYSTORE_PASSWORD`, `SAVEKEY_KEY_ALIAS`
   and, if it is there, `SAVEKEY_KEY_PASSWORD`. Or with the GitHub CLI:

   ```sh
   for s in SAVEKEY_KEYSTORE_BASE64 SAVEKEY_KEYSTORE_PASSWORD SAVEKEY_KEY_ALIAS SAVEKEY_KEY_PASSWORD; do
     gh secret delete "$s" -R Solo-in-Code/SaveKey-for-Android
   done
   ```

   As long as they are there, a workflow could still sign updates that phones with 1.2.0 accept.
2. **Sign the checksums of the releases GitHub signed**, so they can be checked like the new ones:

   ```sh
   sh tools/release/sign-release.sh 1.2.0 /path/to/savekey-android.jks
   sh tools/release/sign-release.sh 1.1.0 /path/to/savekey-android.jks
   sh tools/release/sign-release.sh 1.0.0 /path/to/savekey-android.jks
   ```

   The key store is needed on the command line but not used: these APKs are already signed. The
   script checks each one (the previous key's certificate, and the unsigned build plus the
   signature), then asks for the Solo-in-Code release key's passphrase and adds `SHA256SUMS` and
   `SHA256SUMS.asc` to that release. Delete `release-signing/` afterwards.

## Keeping the Android key safe

Keep `savekey-android.jks` outside the SaveKey folder (for example on the encrypted USB stick that
keeps SeedLock's and InLines' keys), with a second copy in your password manager together with its
password. If either the file or its password is lost, SaveKey can't be updated again without
everyone reinstalling; if someone else gets both, they can sign fake updates. To check the file
and its password at any time:

```sh
sh tools/release/sign-release.sh fingerprint /path/to/savekey-android.jks
```

It must say "It is the one in .github/signing-certificate-sha256.txt".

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
   sh tools/release/sign-release.sh 1.3.0 /path/to/savekey-android.jks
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
