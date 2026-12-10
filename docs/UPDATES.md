# Android updates

The launcher checks the latest GitHub Release when it starts. To publish an
update, push a version tag such as `v1.0.1`; the Android release workflow builds
and attaches `app-release.apk` to that GitHub Release.

## Configure release signing

Android only installs an update when it is signed with the same key as the
installed app. Create a release keystore and keep a secure backup; never commit
the keystore or its passwords.

Add these repository Actions secrets under **Settings → Secrets and variables
→ Actions**:

- `ANDROID_SIGNING_KEY`: base64-encoded keystore file
- `ANDROID_KEYSTORE_PASSWORD`: keystore password
- `ANDROID_KEY_ALIAS`: signing key alias
- `ANDROID_KEY_PASSWORD`: signing key password

For example, PowerShell can encode a local keystore without adding it to the
repository:

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("launcher-release.jks"))
```

Paste the output directly into the `ANDROID_SIGNING_KEY` secret. Do not send
the keystore or secret values in chat or commit them to the repository.

The app downloads a newer APK and opens Android's installer. Android requires
the user to approve installation; ordinary apps cannot silently install their
own updates. The first update from an APK signed with a different debug key
must be installed manually after uninstalling the old build.
