# SaveKey on F-Droid

F-Droid builds every app from source on its own servers. SaveKey's builds are reproducible, so
F-Droid can check that its build is identical to the APK on GitHub Releases. It then distributes
**SaveKey's own signed APK**. This means:
- people can switch between the GitHub and F-Droid versions without reinstalling;
- updates come from both places.

## What F-Droid uses from this repository

- `fastlane/metadata/android/` — the app's title, descriptions, icon, changelogs and, later,
  screenshots (`en-US/images/phoneScreenshots/1.png`, `2.png`…)
- `fdroid/io.github.soloincode.savekey.yml` — how to build SaveKey. It goes in F-Droid's own
  repository, fdroiddata. Copy it unchanged: F-Droid's checks expect this exact layout, with no
  comments.

## Submitting SaveKey (once, after the first GitHub Release)

1. Make a free account on [gitlab.com](https://gitlab.com) and fork
   [fdroid/fdroiddata](https://gitlab.com/fdroid/fdroiddata).
2. In your fork, add `metadata/io.github.soloincode.savekey.yml`, a copy of the file in this folder.
   It already has the signing certificate (`AllowedAPKSigningKeys`) and the "Non-Free Assets"
   label for the logo. Its build entry must be **1.3.0 or later** (`versionName`, `versionCode`,
   and the tag's `commit:`): SaveKey 1.0.0 to 1.2.0 were signed with a previous key, which F-Droid
   would refuse.
3. Open a merge request to fdroiddata, titled "New app: SaveKey". F-Droid's checks build the app.
   A reviewer may ask questions in the merge request.

GitLab runs CI pipelines only for accounts that have verified their identity. Without that, a
pipeline in your fork fails at once with "yaml invalid" and 0 jobs; this has nothing to do with the
file. Either verify your account with a phone number (then the checks run in your fork), or, as
F-Droid suggests if you'd rather not, leave a note in the merge request and F-Droid's maintainers
start the checks themselves.

Before merging, F-Droid also wants:
- `commit:` to be the tag's full commit hash, not the tag name;
- the source branch of your fork not to be protected, so maintainers can push fixes to it. Your fork's
  `master` is protected by default: unprotect it in Settings → Repository → Protected branches, or
  submit from another branch.

After it is merged, new versions appear on F-Droid automatically when a `v…` tag is pushed. This
usually takes a few days, because F-Droid builds and checks each version first.
