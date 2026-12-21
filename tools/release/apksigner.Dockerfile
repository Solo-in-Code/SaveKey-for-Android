# SPDX-License-Identifier: AGPL-3.0-or-later
# Android's apksigner, Java's keytool and apksigcopier (the tool F-Droid uses), from Debian's
# signed packages, for tools/release/sign-release.sh. It runs with no network while the release
# key is in it.
FROM debian:trixie-slim
RUN apt-get update \
 && apt-get install -y --no-install-recommends apksigner apksigcopier \
 && rm -rf /var/lib/apt/lists/*
