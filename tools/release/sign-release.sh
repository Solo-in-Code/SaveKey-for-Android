#!/bin/sh
# SPDX-License-Identifier: AGPL-3.0-or-later
# Signs a release on the owner's computer, so that no key is ever on GitHub (RELEASING.md).
# After the Release workflow made the draft for vVERSION:
#
#   sh tools/release/sign-release.sh 1.3.0 /path/to/savekey-android.jks
#
#   1. downloads the draft's files and checks them against its SHA256SUMS;
#   2. signs SaveKey-1.3.0-unsigned.apk with SaveKey's key (apksigner in a container with no
#      network; the key store is only read, and its password is typed when apksigner asks),
#      checks that the certificate is the one in .github/signing-certificate-sha256.txt, and that
#      the signed APK is the unsigned build plus the signature (apksigcopier, as F-Droid checks);
#   3. writes SHA256SUMS with both APKs, and signs it with the Solo-in-Code OpenPGP release key
#      (gpg asks for its passphrase);
#   4. uploads SaveKey-1.3.0.apk, SHA256SUMS and SHA256SUMS.asc to the draft.
#
# Then check the draft on GitHub and press Publish.
#
# A release that GitHub signed before this script existed (1.0.0, 1.1.0, 1.2.0) already has
# SaveKey-VERSION.apk: then nothing is signed again; the APK is checked the same way (its
# certificate may also be a previous key, from .github/previous-signing-certificates-sha256.txt),
# and SHA256SUMS and SHA256SUMS.asc are added to the published release.
#
#   sh tools/release/sign-release.sh fingerprint /path/to/savekey-android.jks
#
# prints the key's certificate fingerprint.
#
# Needs: gh (signed in), gpg with the release key, and Docker or Podman (or set APKSIGNER,
# KEYTOOL and APKSIGCOPIER to the Android SDK's apksigner, Java's keytool and apksigcopier).
set -eu
cd "$(dirname "$0")/../.."

PGP_KEY=${SAVEKEY_PGP_KEY:-E43521D944AE9BAA9FB2D11D08B65FB65CB1D806}  # the Solo-in-Code release key
REPO=Solo-in-Code/SaveKey-for-Android
ALIAS=${SAVEKEY_KEY_ALIAS:-savekey}

die() { echo "$*" >&2; exit 1; }

[ $# -eq 2 ] || die "Usage: sh tools/release/sign-release.sh VERSION KEYSTORE   or   sh tools/release/sign-release.sh fingerprint KEYSTORE"
mode=$1
keystore=$2
[ -f "$keystore" ] || die "The key store is not there: $keystore"
key_folder=$(cd "$(dirname "$keystore")" && pwd)
key_file=$(basename "$keystore")
case "$key_folder" in
    "$PWD"|"$PWD"/*) die "Keep the key store outside the SaveKey folder, where it could be committed by mistake." ;;
esac

# apksigner, keytool and apksigcopier: from APKSIGNER/KEYTOOL/APKSIGCOPIER, or in a container with
# no network that sees the key store's folder (read only) as /key and the work folder as /work.
engine=""
in_container() {  # in_container WORKDIR COMMAND ARGS...
    work_dir=$1; shift
    if [ -z "$engine" ]; then
        if command -v podman >/dev/null 2>&1; then engine=podman
        elif command -v docker >/dev/null 2>&1; then engine=docker
        else die "Install Docker or Podman, or set APKSIGNER, KEYTOOL and APKSIGCOPIER (RELEASING.md)."
        fi
        echo "Preparing apksigner ($engine) ..." >&2
        "$engine" build -q -t savekey-apksigner -f tools/release/apksigner.Dockerfile tools/release >/dev/null
    fi
    if [ "$engine" = docker ] && [ "$(uname -s)" = Linux ]; then
        "$engine" run --rm -it --network none --user "$(id -u):$(id -g)" -e HOME=/tmp \
            -v "$key_folder:/key:ro" -v "$work_dir:/work" savekey-apksigner "$@"
    else
        "$engine" run --rm -it --network none -e HOME=/tmp \
            -v "$key_folder:/key:ro" -v "$work_dir:/work" savekey-apksigner "$@"
    fi
}
host_tools() { [ -n "${APKSIGNER:-}" ]; }
# v2 and v3 signatures only (SaveKey needs Android 8+), as the earlier releases.
sign_apk() {  # sign_apk WORKDIR IN OUT
    if host_tools; then
        "$APKSIGNER" sign --ks "$key_folder/$key_file" --ks-key-alias "$ALIAS" \
            --v1-signing-enabled false --v2-signing-enabled true --v3-signing-enabled true \
            --v4-signing-enabled false --out "$1/$3" "$1/$2"
    else
        in_container "$1" apksigner sign --ks "/key/$key_file" --ks-key-alias "$ALIAS" \
            --v1-signing-enabled false --v2-signing-enabled true --v3-signing-enabled true \
            --v4-signing-enabled false --out "/work/$3" "/work/$2"
    fi
}
apk_certificate() {  # apk_certificate WORKDIR APK -> the signer's SHA-256 fingerprint
    if host_tools; then
        "$APKSIGNER" verify --print-certs "$1/$2"
    else
        in_container "$1" apksigner verify --print-certs "/work/$2"
    fi | sed -n 's/.*certificate SHA-256 digest: *//p' | head -n 1 | tr -d ': \r' | tr 'A-F' 'a-f'
}
same_build() {  # same_build WORKDIR SIGNED UNSIGNED: the signed APK is the unsigned build plus the signature
    if host_tools; then
        "${APKSIGCOPIER:-apksigcopier}" compare "$1/$2" --unsigned "$1/$3"
    else
        in_container "$1" apksigcopier compare "/work/$2" --unsigned "/work/$3"
    fi
}
key_certificate() {  # the key store's certificate fingerprint (keytool asks for the password; it stays visible)
    out=$(mktemp)
    if [ -n "${KEYTOOL:-}" ]; then
        "$KEYTOOL" -list -v -keystore "$key_folder/$key_file" -alias "$ALIAS" | tee "$out"
    else
        in_container "$PWD" keytool -list -v -keystore "/key/$key_file" -alias "$ALIAS" | tee "$out"
    fi >&2
    sed -n 's/^[[:space:]]*SHA256: *//p' "$out" | tr -d ': \r' | tr 'A-F' 'a-f'
    rm -f "$out"
}
colons() { echo "$1" | tr 'a-f' 'A-F' | sed 's/../&:/g; s/:$//'; }

expected=$(grep -v '^#' .github/signing-certificate-sha256.txt | tr -d ': \n\r' | tr 'A-F' 'a-f')
[ -n "$expected" ] || die ".github/signing-certificate-sha256.txt has no fingerprint."
# Keys that signed earlier releases and sign nothing any more: only accepted for an APK that is
# already signed.
previous=$(grep -v '^#' .github/previous-signing-certificates-sha256.txt 2>/dev/null | tr -d ': \r' | tr 'A-F' 'a-f')
is_previous() { [ -n "$1" ] && printf '%s\n' "$previous" | grep -qx "$1"; }

if [ "$mode" = fingerprint ]; then
    fp=$(key_certificate)
    [ -n "$fp" ] || die "No certificate found for the key \"$ALIAS\"."
    echo
    echo "The certificate's SHA-256 fingerprint:"
    colons "$fp"
    if [ "$fp" = "$expected" ]; then
        echo "It is the one in .github/signing-certificate-sha256.txt."
    elif is_previous "$fp"; then
        echo "It is a previous key (.github/previous-signing-certificates-sha256.txt), not the one releases are signed with now ($(colons "$expected"))."
    else
        echo "It is NOT the one in .github/signing-certificate-sha256.txt ($(colons "$expected"))."
    fi
    exit 0
fi

version=$mode
tag="v$version"
command -v gh >/dev/null 2>&1 || die "Install GitHub's gh and sign in (gh auth login)."
command -v gpg >/dev/null 2>&1 || die "Install GnuPG."
gpg --list-secret-keys "$PGP_KEY" >/dev/null 2>&1 || die "The release key $PGP_KEY is not in this computer's GnuPG."
# Let GnuPG ask for the passphrase in this terminal: without GPG_TTY its prompt may never show,
# and signing stops with "Operation cancelled".
if [ -z "${GPG_TTY:-}" ] && tty -s; then GPG_TTY=$(tty); export GPG_TTY; fi
gpg-connect-agent updatestartuptty /bye >/dev/null 2>&1 || true
if command -v sha256sum >/dev/null 2>&1; then sha() { sha256sum "$@"; }; else sha() { shasum -a 256 "$@"; }; fi

work="$PWD/release-signing/$version"
[ ! -e "$work" ] || die "$work is there already: move it away first."
mkdir -p "$work"
echo "1. Downloading the release $tag ..."
gh release download "$tag" --repo "$REPO" --dir "$work"
unsigned="SaveKey-$version-unsigned.apk"
signed="SaveKey-$version.apk"
[ -f "$work/$unsigned" ] || die "The release has no $unsigned."
# Releases made on GitHub before this script called the list SHA256SUMS.txt.
if [ -f "$work/SHA256SUMS" ]; then sums=SHA256SUMS
elif [ -f "$work/SHA256SUMS.txt" ]; then sums=SHA256SUMS.txt
else die "The release has no SHA256SUMS."
fi
(cd "$work" && sha -c "$sums") || die "A download does not match the release's $sums: stop here."
[ ! -f "$work/SHA256SUMS.asc" ] || die "The release already has SHA256SUMS.asc: nothing to do."

echo
already_signed=""
if [ -f "$work/$signed" ]; then
    already_signed=yes
    echo "2. $signed was signed on GitHub already: checking it, not signing it again ..."
    set -- "$work/SHA256SUMS" "$work/SHA256SUMS.asc"
else
    echo "2. Signing $unsigned (apksigner asks for the key store's password) ..."
    sign_apk "$work" "$unsigned" "$signed"
    set -- "$work/$signed" "$work/SHA256SUMS" "$work/SHA256SUMS.asc"
fi
got=$(apk_certificate "$work" "$signed")
if [ "$got" = "$expected" ]; then
    echo "   Signed with SaveKey's key: $(colons "$got")"
elif [ -n "$already_signed" ] && is_previous "$got"; then
    echo "   Signed with SaveKey's previous key: $(colons "$got")"
else
    [ -n "$already_signed" ] || rm -f "$work/$signed"
    die "Signed with another key ($(colons "$got")), not SaveKey's ($(colons "$expected")): nothing uploaded."
fi
same_build "$work" "$signed" "$unsigned" ||
    die "$signed is not exactly $unsigned plus a signature, so F-Droid would refuse it: nothing uploaded."
echo "   It is the unsigned build plus the signature, as F-Droid checks."

echo
echo "3. Signing the checksum list with the Solo-in-Code release key (gpg asks for its passphrase:"
echo "   SeedLock's and InLines' release key, $PGP_KEY,"
echo "   not SaveKey for Desktop's) ..."
(cd "$work" && rm -f SHA256SUMS && sha SaveKey-*.apk > SHA256SUMS && cat SHA256SUMS)
gpg --local-user "$PGP_KEY" --armor --detach-sign --output "$work/SHA256SUMS.asc" "$work/SHA256SUMS" ||
    die "GnuPG did not sign (wrong passphrase, or its prompt was closed): nothing uploaded. Move $work away and run this again."
gpg --verify "$work/SHA256SUMS.asc" "$work/SHA256SUMS"

echo
echo "4. Uploading to the release ..."
gh release upload "$tag" --repo "$REPO" --clobber "$@"
echo
if [ "$(gh release view "$tag" --repo "$REPO" --json isDraft --jq .isDraft)" = true ]; then
    echo "Done. Check the draft at https://github.com/$REPO/releases and press Publish."
else
    echo "Done: the signed SHA256SUMS is on the published release $tag."
fi
