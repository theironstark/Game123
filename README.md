# Game (Native Android Puzzle)

Clean, instant-play native Android arrow puzzle built with Kotlin and Jetpack Compose.

## Build APK via GitHub Actions

1. Push this repository to GitHub (`main` or `master` branch).
2. Open the **Actions** tab and select **Build Android APK** (runs automatically on push or via **Run workflow**).
3. Download the installable `game-debug-apk` artifact from the completed workflow run.

### Optional Signed Release APK
To also produce a signed release APK in GitHub Actions, add these three Repository Secrets under **Settings → Secrets and variables → Actions**:
- `KEYSTORE_BASE64`: Base64-encoded upload keystore (`.jks`, alias `upload`)
- `STORE_PASSWORD`: Keystore password
- `KEY_PASSWORD`: Key password
