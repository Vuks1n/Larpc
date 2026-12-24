# LARP RPC v1.4.1 verification

This release updates `app.larp.rpc` to version code 7. It supports Android 8.0 and up, targets Android 15 (API 35) and adds no new permissions over v1.4.0.

## Package and upgrade

- An Android 9 emulator installed and launched the signed v1.4.0 APK, accepted v1.4.1 as an in-place update and launched the new version.
- Android signature schemes v2 and v3 and ZIP alignment checks passed. Both versions use the same signing certificate. A clean rebuild from the staged sources matched the uncompressed contents of all 166 APK entries.
- The APK contains the new banner, in-app license, GitHub links and production package names. It excludes the test responder, device instrumentation, sample player and signing key.

## Automated checks

| Suite | Result | Coverage |
| --- | --- | --- |
| Java | 3,455 assertions passed | Version ordering, draft and prerelease filtering, download validation, RPC fields, captions, titles, handles and timing |
| Android framework | 128 tests passed | Robolectric on Android 14, 15 and 16, including update prompts, connection screens, permissions, service behavior, media priority and activity changes |
| Android 9 emulator | 41 checks per player passed | Installation details, app switching, local RPC responses, Roblox game changes, WebView reader and separate Wavelet and Spotify media sessions |
| Roblox browser reader | Passed | Synthetic self-only requests, origin restrictions, idle and missing game data, offline and rate limits |

Update tests used simulated GitHub responses. They covered opening the repository, checking the installed version, choosing Later, skipping one version, opening release notes, requesting a download, disabling checks, network errors and returning to a completed check after leaving the app. No download opened before the simulated user chose it.

The isolated test APK used a separate process as a Discord receiver and a silent Android MediaSession as the player. The receiver got the selected game title, **Roblox via LARP RPC** in the details, the public game URL on that text and exactly one **Get LARP RPC** button. Tests checked the single project button on all 231 preset captions, a custom app, linked profiles, Wavelet, Spotify, Roblox and the still-image retry. The text fallback has no buttons. Two runs simulated the players separately. Both verified the app name, song and artist fields, playback position, skipping in the background, pausing, resuming, isolation from the other player and clearing after player removal. The Spotify fixture supplied a public track URI. The Wavelet fixture supplied no URI and its activity contained no track link. Usage Access and Notification access for this test package were removed afterward.

## Live service limits

The tests did not publish to a signed-in Discord account or use personal Roblox, Wavelet or Spotify accounts. A local Discord acknowledgment cannot establish what someone else sees. Discord controls the profile layout and may hide buttons from the account owner. A force-stopped Discord app or device background restrictions can prevent publishing.

To check the activity with your own account, start a one-minute test and ask a friend to check your profile. For music, open Wavelet or Spotify under Settings and compare **Check playback** with the player, start sharing, then skip and pause. For Roblox, compare **Check connection** with the game and use **Resend as text** in the sharing notification if Discord keeps the lobby caption.

## Download fingerprints

SHA-256 of `LARP-RPC.apk`

```
34cbf2e731bf7571c401bb09e543edbf89e23993422825ba0a4b62ffb0f739e1
```

SHA-256 of the signing certificate

```
fb8720ec226f53c5fb900de16cf0b74cfa4339fcab21e50c8c56f7b601eded3b
```
