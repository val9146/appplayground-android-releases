# App Playground — native Android

A 100% native Android client for [appplayground.space](https://appplayground.space): no WebView, no Gradle, no AndroidX. It was built for the Galaxy Z Fold, with a navigation rail when unfolded (≥600dp) and a bottom bar on the cover screen.

- **Package:** `space.appplayground.app`
- **Current version:** 2.6.0 (versionCode 10), minSdk 26, targetSdk 35, compiled against android-36

## What it does

- Password sign-in to the App Playground server. The session cookie is encrypted on-device with Android Keystore (AES-256-GCM).
- Native renderers for all 10 report lanes: StockBot, Return Track, Credit Card Max, Health Summary, United, Claims & Payouts, Settlements, Privacy, Usage and Travel Reports (month calendar, trip briefs archive, trip timelines and attachments). Charts are drawn on Canvas, and the 2,800+ card offers use a virtualized list.
- Search across lanes, home-screen widgets with live unread badges, and SSO handoff to companion apps.
- Raw JSON never reaches the UI. `DisplayText` converts any JSON value into readable text, and the Health "Data Sources (N)" drawer is collapsed by default.
- Android Autofill and 1Password support. The password field has autofill hints, and the app links to the site through Digital Asset Links (`asset_statements` → `https://appplayground.space/.well-known/assetlinks.json`).

## In-app updates (GitHub Releases)

**Settings → Updates** shows the installed version (read from PackageManager) and has a **Check for Updates** button.

1. The app calls `GET https://api.github.com/repos/<RELEASES_REPO>/releases/latest` with `Accept: application/vnd.github+json` and a User-Agent header.
2. It strips the leading `v` from `tag_name` and does a semantic-version compare against the installed `versionName`.
3. If a newer version exists, it shows the version, the release notes and a **Download & Install** button. The first `.apk` asset (`browser_download_url`) is streamed into the app cache.
4. The APK is served to the system installer through `ApkFileProvider`. This is a tiny non-exported ContentProvider with `grantUriPermissions`, serving only that one cached file as `application/vnd.android.package-archive`.
5. If "install unknown apps" isn't allowed yet, the app explains why and opens `Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES`. The installer launches automatically when you return.

The app shows friendly messages for 404 / no releases, rate limits and network errors.

The repo is set in one constant: `UpdateChecker.RELEASES_REPO` (`val9146/appplayground-android-releases`).

**Publishing an update:**
1. Bump `--version-code` / `--version-name` in the build script.
2. Build and sign with the **same release key**, since updates must install over the existing app.
3. Attach the signed APK to a GitHub release tagged `vX.Y.Z`. See `publish-release.ps1`.

## Build (Windows / PowerShell)

Requirements: JDK 17 and an Android SDK with `build-tools\36.0.0` and `platforms\android-36`.

```powershell
.\build-v2.ps1 -Keystore C:\path\to\appplayground-release.jks -KeystorePassFile C:\path\to\keystore.pass
```

The script runs aapt2 compile/link, then javac, d8, adds `classes.dex`, runs `zipalign -p 4`, and finishes with `apksigner` (v1/v2/v3). It then runs the unit tests. The keystore password is read into a process environment variable only for the signing step, and is never printed. `build-v2.sh` is the bash equivalent.

## Tests

`native-v2/test/ParserTest.java` is a plain JVM test with no Android dependencies. It covers:
- API parsers and charts
- Return status
- Health `sources_checked` formatting, checking that the output contains no braces or brackets
- Generic JSON-to-text rendering
- Update version comparison and release JSON parsing

## Secrets

Keystores, `*.pass` files, `local.properties`, build outputs and APKs are excluded by `.gitignore`. Never commit them.
