# Releasing HTML Viewer & Editor

Releases are built and signed by GitHub Actions
([.github/workflows/release.yml](.github/workflows/release.yml)).
Pressing **Run workflow** or pushing a `v*` tag builds the APK and publishes a
GitHub release. You do not need the keystore or its password to release.

## Before you start

- Release only when the user asks for a release. Both the button and the tag
  publish it at once.
- Follow the version rules in [AGENTS.md](AGENTS.md).
- You need push access to `worlon-code/HtmlViewer` and a signed-in GitHub CLI
  (`gh auth status`).

## Release with the button

1. Raise `versionName` and `versionCode` in `app/build.gradle.kts` and get that
   change onto `main`.
2. On GitHub, open **Actions**, choose **Release** on the left, then press
   **Run workflow**.
3. Leave the branch on `main` and press the green **Run workflow** button.

The run takes the version from `app/build.gradle.kts`, builds and signs the
APK, makes the tag `vX.Y.Z` and publishes the release. It stops before building
if the branch is not `main` or the tag already exists.

## Release with a tag

Run these from the repository root, on `main`. Replace `X.Y.Z` with the new
version.

1. Check that the working tree has no unrelated changes and `main` is current:

   ```powershell
   git status
   git pull --ff-only origin main
   git tag --list
   ```

2. In `app/build.gradle.kts`, set `versionName` to `X.Y.Z` and increase
   `versionCode` by at least 1.

3. Check that the app compiles:

   ```powershell
   .\gradlew.bat assembleDebug
   ```

4. Commit and push `main`. Add any other files that belong in this release.

   ```powershell
   git add app/build.gradle.kts
   git commit -m "Bump version to X.Y.Z"
   git push origin main
   ```

5. Tag that commit and push the tag:

   ```powershell
   git tag vX.Y.Z
   git push origin vX.Y.Z
   ```

6. Watch the run, then confirm the release has the APK. Get `<run-id>` from the
   first command, and check that it belongs to your tag.

   ```powershell
   gh run list --workflow release.yml --limit 1
   gh run watch <run-id> --exit-status
   gh release view vX.Y.Z
   ```

The release is titled `HTML Viewer & Editor vX.Y.Z` and carries
`HtmlViewer-vX.Y.Z.apk`.

## If the run fails

Read the log with `gh run view <run-id> --log-failed`.

| Failure | Fix |
|---|---|
| Tag does not match `versionName` | The tag and `app/build.gradle.kts` disagree. |
| `KEYSTORE_BASE64` secret is not set, or "keystore password was incorrect" | The repository owner has to set the secrets again (see below). |
| Releases come from main | The button was pressed for another branch. Run it again with `main`. |
| The tag already exists | That version is out already. Raise `versionName` and `versionCode` first. |
| Compile or lint error | Fix it on `main`. |
| Network or runner problem | `gh run rerun <run-id> --failed` |

A rerun uses the same commit. If the fix needs a new commit, ask the
user before deleting or moving the tag.

## Signing

- The workflow reads four repository secrets: `KEYSTORE_BASE64`,
  `KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD`.
- The keystore is `%USERPROFILE%\.android\htmlviewer-release.jks` on the
  owner's PC, with the alias `htmlviewer`.
- Release certificate SHA-256:
  `a2f7e2146a0148300ce7ff61cb8b0b395e307b026353cdd80dcc554d6ce97283`.
  The "Verify the signature" step in the run log must show this value.
- To set the secrets again, the owner runs
  `scripts/set-release-secrets.ps1` and types the password.
- Never commit the keystore, `key.properties` or a password, and do not print
  them in logs or chat.
- Do not create a new release key. Installed apps could not update to an APK
  signed with a different one.

## Local release build (optional)

With `key.properties` in the repository root (Git ignores it),
`.\gradlew.bat assembleRelease` produces a signed APK. Its keys are
`storeFile`, `storePassword`, `keyAlias` and `keyPassword`. Without it, the
release APK is unsigned.

## Installing on a device

Debug and release builds are signed with different keys, so one cannot be
installed over the other. Uninstalling deletes app data: ask the user first.
