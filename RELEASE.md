# Media Pluse Release Signing

Media Pluse v1.0.0 is the first signed release (versionName `1.0.0`,
versionCode `1`). Every future release must be signed with the same
keystore so Android accepts it as an update of the same app.

## Keystore

- File: `media-pulse-release.jks` (kept outside this repository)
- Key alias: `mediapulse`
- Certificate: CN=Gifted Tech, O=Gifted Tech, C=KE

**Back up the keystore file and its password privately in at least two
safe places. Never commit them to GitHub or share them publicly.**
Losing either means future updates can no longer be signed as the same
app. `.gitignore` already excludes `*.jks`, `*.keystore`,
`keystore.properties` and credential text files.

## Building a signed release

```bash
export KEYSTORE_PATH=/path/to/media-pulse-release.jks
export KEY_ALIAS=mediapulse
export STORE_PASSWORD=<keystore password>
export KEY_PASSWORD=<key password>
./gradlew assembleRelease
```

Output: `app/build/outputs/apk/release/app-release.apk`

Verify before publishing:

```bash
apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk
```

## Versioning

Bump `versionCode` by 1 and update `versionName` in
`app/build.gradle.kts` for every release (1.0.0 → 1.0.1 → 1.1.0 …),
then tag the GitHub release `v<versionName>` and attach the signed APK.
