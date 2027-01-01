# Story Link

Turn a YouTube link into an Instagram Story card on Android.

Story Link accepts a YouTube watch link, `youtu.be` short link, or Shorts link (paste it or share it from YouTube). It downloads the video's real thumbnail and title/channel from YouTube's keyless oEmbed endpoint, renders one 1080 × 1920 JPEG card with the thumbnail centered, the title and channel, and the normalized video link on a visible pill, and lets you save the image, copy the normalized video URL, or hand the card to Instagram's Story composer. In Instagram, add the Link sticker and paste the copied URL, then publish.

## Quick checks

- SDK-free URL/timestamp check (JDK 17 `javac`/`java` only; offline, uses a temporary directory and cleans up):
  ```bash
  ./scripts/check-fast.sh
  ```
- Full local build/check (JDK 17 and Android SDK platform 36 required):
  ```bash
  ./gradlew --no-daemon lint testDebugUnitTest assembleDebug
  ```

## CI and APK

`.github/workflows/android-ci.yml` runs on pull requests, pushes to `main`, and manual dispatches. It validates the Gradle wrapper, runs the quick check, lints, runs host JVM tests, assembles the debug APK in one Gradle invocation, verifies its signature and size (under 5 MiB), prints the runtime dependency tree, and uploads:

- `story-link-debug-apk` — installable debug APK
- `story-link-test-lint-reports` — unit-test and lint reports

Download the APK from the workflow run's **Artifacts** section. Without a configured project debug keystore, each fresh CI runner uses its own standard debug signature, so an upgrade over a build from a different runner may require uninstalling `com.belacca.storylink` first.

Optional project debug keystore secrets for trusted same-repository runs: `STORY_LINK_DEBUG_KEYSTORE_BASE64` (base64 of the keystore), `STORY_LINK_DEBUG_KEYSTORE_PASSWORD`, `STORY_LINK_DEBUG_KEY_ALIAS`, and `STORY_LINK_DEBUG_KEY_PASSWORD`. The temporary keystore stays outside the workspace and artifacts and is deleted after the job.

### Sideload on a Pixel

1. Download `story-link-debug.apk` from the CI run.
2. Enable USB debugging on the phone and install with `adb install -r story-link-debug.apk`, or open the APK on the phone and allow install from that source.
3. If Android reports a signature mismatch, uninstall `com.belacca.storylink` once and install again.
4. Share a YouTube video to **Story Link**, or open Story Link and paste a link. Verify the preview, **Save Image** (`Pictures/StoryLink`), and **Copy Link**.
5. Tap **Open Instagram Story** (when built with a Meta App ID). In Instagram: tap **Stickers → Link → Paste**, place the sticker, and publish. If the direct handoff is unavailable, use **Save Image** and **Copy Link** manually.

## Meta App ID

The direct Instagram handoff is optional. Provide the public Meta App ID as a Gradle property:

```bash
./gradlew assembleDebug -PSTORY_SHARE_META_APP_ID=123456789012345
```

In GitHub Actions, set the repository variable `STORY_SHARE_META_APP_ID`. The build validates that it is 10–20 digits and passes only that ID into the app. With no value, the APK still builds and shows a clear manual fallback using **Save Image** and **Copy Link**.

The handoff uses `com.instagram.share.ADD_TO_STORY` targeting `com.instagram.android` with a `content://` JPEG from a non-exported FileProvider, `image/jpeg`, `source_application`, and a temporary read grant. Publishing and the Link sticker are completed in Instagram.

## Emulator smoke check

If the Debian host has no KVM/container path for an accelerated emulator, run the manually triggered **Android emulator smoke** workflow. It verifies KVM on a GitHub-hosted Linux runner, downloads the selected (or latest successful) Android CI APK, boots one headless API 36 AOSP x86_64 AVD, installs the APK, verifies launcher resolution and normal launcher startup without naming `MainActivity`, checks manual YouTube URL entry, verifies the share target, and sends two `ACTION_SEND` text shares (cold start and one into the running app) with deterministic invalid links. It does not call live YouTube or use a real Instagram account.

## Release AAB and Google Play

The **Android release** workflow (`.github/workflows/android-release.yml`) is manually triggered. It builds a signed release App Bundle using the upload key secrets, verifies and uploads it as the `story-link-release-aab` artifact, and optionally publishes it to a Google Play track.

Repository secrets required:

- `STORY_LINK_UPLOAD_KEYSTORE_BASE64` — base64-encoded PKCS12 upload keystore
- `STORY_LINK_UPLOAD_KEYSTORE_PASSWORD` — keystore/key password
- `PLAY_SERVICE_ACCOUNT_JSON` — Google Play service account JSON key, only needed when publishing to Play

Repository variables required/optional:

- `STORY_LINK_UPLOAD_KEY_ALIAS` — upload key alias
- `STORY_LINK_UPLOAD_CERT_PEM` — public upload certificate PEM
- `STORY_LINK_UPLOAD_CERT_SHA256` — upload certificate SHA-256 fingerprint
- `STORY_SHARE_META_APP_ID` — optional Meta App ID

The release build enables R8 minification and resource shrinking. The generated `mapping.txt` is embedded in the AAB (`BUNDLE-METADATA/com.android.tools.build.obfuscation/proguard.map`) so Google Play deobfuscates crashes automatically, and is also uploaded with the workflow as the `story-link-release-mapping` artifact. The app has no native libraries, so there are no native debug symbols to upload. The workflow also inspects the final release AAB manifest with bundletool to verify the exported `MainActivity` keeps both the separate `MAIN`/`LAUNCHER` filter and the `SEND` `text/plain` filter.

Run the workflow manually from the Actions tab. By default it builds the signed AAB, uploads it as an artifact, and publishes it to the `production` track. Set **publish** to false to only download the signed AAB, or choose another track (`internal`, `alpha`, or `beta`) for a staged release. The version code defaults to the workflow run number and can be overridden with the `version_code` input.

Before the first Play API publish, link the GCP project `story-link-publishing` under Play Console **Setup → API access** and invite `play-publisher@story-link-publishing.iam.gserviceaccount.com` in **Users & permissions** with release permissions for `com.belacca.storylink`.

## Store screenshots

The manually triggered **Store screenshots** workflow (`.github/workflows/store-screenshots.yml`) boots a 1080 × 1920 Android 16 emulator, installs the latest Android CI debug APK, drives Story Link through link entry and two live previews, and uploads `story-link-store-screenshots` as an artifact. The script is `scripts/capture-store-screenshots.sh`. The workflow validates that every PNG is 9:16, between 320 px and 3,840 px per side, and under 8 MB.

## Known limitations

- Preview metadata comes from YouTube's keyless oEmbed endpoint; videos that do not expose oEmbed preview data show an actionable error. YouTube is contacted only after an intentional paste submission or share.
- V1 does not publish Stories, create Link stickers, download videos, or provide a backend/account system.
- Live endpoint and real Pixel/Instagram handoff checks are manual and are not run in CI.
- Test fixtures are synthetic. Keep personal account data, credentials, and signing material out of commits, issues, and logs.
