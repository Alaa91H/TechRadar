# Release signing

Release builds are signed with one fixed key so every update of `com.techradar.app`
shares the same signing identity and can be installed over the previous build. The key
itself never enters the repository: it is stored in GitHub Actions secrets and, for local
builds, in a git-ignored `keystore.properties`.

## Where the key lives

| Location | Contents | Committed |
| --- | --- | --- |
| `signing/techradar-release.jks` | PKCS#12 keystore, RSA 4096, valid 10,000 days | No (git-ignored) |
| `keystore.properties` | Store path, passwords and alias for local builds | No (git-ignored) |
| GitHub repository secrets | Base64 keystore plus password, alias and key password | No |

`signing/`, `*.jks`, `*.keystore`, `keystore.properties` and `key.properties` are all in
`.gitignore`, so a stray `git add .` cannot leak the key. Keep at least one offline copy
of `signing/techradar-release.jks` and its passwords: if the key is lost, the app can
never be updated in place again — only published under a new application id.

## Repository secrets

| Secret | Value |
| --- | --- |
| `TECHRADAR_KEYSTORE_BASE64` | `base64 -w 0 signing/techradar-release.jks` |
| `TECHRADAR_KEYSTORE_PASSWORD` | Keystore password |
| `TECHRADAR_KEY_ALIAS` | `techradar` |
| `TECHRADAR_KEY_PASSWORD` | Key password (identical to the store password for PKCS#12) |

Set or update them from the repository with:

```bash
gh secret set TECHRADAR_KEYSTORE_BASE64 -R Alaa91H/TechRadar < <(base64 -w 0 signing/techradar-release.jks)
gh secret set TECHRADAR_KEYSTORE_PASSWORD -R Alaa91H/TechRadar
gh secret set TECHRADAR_KEY_ALIAS -R Alaa91H/TechRadar --body techradar
gh secret set TECHRADAR_KEY_PASSWORD -R Alaa91H/TechRadar
```

## How Gradle reads it

`app/build.gradle.kts` looks for the same four values, environment variable first and
`keystore.properties` second:

| Environment variable | `keystore.properties` key |
| --- | --- |
| `TECHRADAR_KEYSTORE_PATH` | `storeFile` |
| `TECHRADAR_KEYSTORE_PASSWORD` | `storePassword` |
| `TECHRADAR_KEY_ALIAS` | `keyAlias` |
| `TECHRADAR_KEY_PASSWORD` | `keyPassword` |

If the keystore file is absent, no `release` signing config is created and
`:app:assembleRelease` keeps producing `app-release-unsigned.apk`. That is deliberate:
forks, pull requests and clean clones build without access to the key.

Local `keystore.properties`:

```properties
storeFile=signing/techradar-release.jks
storePassword=<store password>
keyAlias=techradar
keyPassword=<store password>
```

## Building

```bash
./gradlew :app:assembleRelease    # app-release.apk, signed when the key is available
./gradlew :app:bundleRelease      # app-release.aab for Play upload
```

## CI behaviour

`.github/workflows/android.yml` runs on every push and pull request: `:core:test`,
`:app:testDebugUnitTest`, `:app:lintDebug`, `:app:assembleDebug`, and uploads the debug
APK. A pushed tag matching `v*` additionally decodes the keystore into the runner's
temporary directory, builds the signed APK and AAB, verifies the signature with
`apksigner`, fails if an unsigned artifact appears, uploads both artifacts and creates a
GitHub release.

```bash
git tag v1.0.0
git push origin v1.0.0
```

## Verifying a build

```bash
apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk
```

The certificate SHA-256 must match the one printed when the key was created. Compare it
with the Play Console upload certificate if Play App Signing is enabled.

## Rotating the key

Rotation breaks in-place updates: Android only accepts an update signed by the same
certificate (or by the Play App Signing upload key registered for the app). Rotate only
if the key is compromised, and only through Play Console's upload-key reset flow, then
replace the four secrets above and keep the old keystore archived for forensic checks.

## Recreating the keystore (only if lost on purpose)

```bash
keytool -genkeypair -v \
  -keystore signing/techradar-release.jks \
  -storetype PKCS12 \
  -alias techradar \
  -keyalg RSA -keysize 4096 -validity 10000 \
  -dname "CN=TechRadar, OU=Android, O=TechRadar, C=SA"
```
