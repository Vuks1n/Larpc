# LARP RPC v1.4.0 verification

This release updates `app.larp.rpc` to version code 6. It supports Android 8.0 and up, targets Android 15 (API 35) and adds no new permissions over v1.3.0.

## Package and upgrade

- An Android 9 emulator installed and launched the signed v1.3.0 APK, accepted v1.4.0 as an in-place update and launched the new version.
- Android signature schemes v2 and v3 and ZIP alignment checks passed. Both versions use the same signing certificate. A clean rebuild from the staged sources matched the uncompressed contents of all 165 APK entries.
- The APK contains the new banner, in-app license, GitHub links and production package names. It excludes the test responder, device instrumentation, sample player and signing key.

## Automated checks

| Suite | Result | Coverage |
| --- | --- | --- |
| Java | 2,993 assertions passed | Version ordering, draft and prerelease filtering, download validation, RPC fields, captions, titles, handles and timing |
| Android framework | 116 tests passed | Robolectric on Android 14, 15 and 16, including update prompts, connection screens, permissions, service behavior, media priority and activity changes |
| Android 9 emulator | 38 checks passed | Installation details, app switching, local RPC responses, Roblox game changes, WebView reader and Spotify media sessions |
| Roblox browser reader | Passed | Synthetic self-only requests, origin restrictions, idle and missing game data, offline and rate limits |

Update tests used simulated GitHub responses. They covered opening the repository, checking the installed version, choosing Later, skipping one version, opening release notes, requesting a download, disabling checks, network errors and returning to a completed check after leaving the app. No download opened before the simulated user chose it.

The isolated test APK used a separate process as a Discord receiver and a silent Android MediaSession as the player. The receiver got the selected game title and the project link. The player test verified track and artist fields, a public track URL, playback position, skipping in the background, pausing, resuming and clearing after player removal. Usage Access and Notification access for this test package were removed afterward.

## Live service limits

The tests did not publish to a signed-in Discord account or use personal Roblox or Spotify accounts. A local Discord acknowledgment cannot establish what someone else sees. Discord controls the profile layout and may hide buttons from the account owner. A force-stopped Discord app or device background restrictions can prevent publishing.

To check the activity with your own account, start a one-minute test and ask a friend to check your profile. For Spotify, compare **Settings → Spotify → Check playback** with the player, start sharing, then skip and pause. For Roblox, compare **Check connection** with the game and use **Resend as text** in the sharing notification if Discord keeps the lobby caption.

## Download fingerprints

SHA-256 of `LARP-RPC.apk`

```
e7bbdc443efb136be1a14c29eecf73545c95ec0ff7c58dbbffda7ff2f36e77a3
```

SHA-256 of the signing certificate

```
fb8720ec226f53c5fb900de16cf0b74cfa4339fcab21e50c8c56f7b601eded3b
```
