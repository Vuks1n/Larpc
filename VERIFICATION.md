# LARP RPC 1.6.0 verification

This update keeps the existing Android package `app.larp.rpc` and signing identity. Version code 10 targets Android 15 (API 35) and supports Android 8.0 and up.

## Package

- Android v2 and v3 signatures and ZIP alignment passed. A second build from the release checkout reproduced all 166 ZIP entries. Signing and ZIP timestamps can change the file digest between builds.
- The package contains the production Wavelet authority and the v1 request. The test client, instrumentation and lab identifiers are absent.
- The Android 9 emulator accepted the signed update over LARP RPC 1.5.0 and launched version 1.6.0.

## Automated checks

| Suite | Coverage |
| --- | --- |
| Java, 3,477 assertions | Cover ID validation, the Wavelet-only second button, activity payloads, icon and text fallbacks, app matching and release selection |
| Android framework, 155 tests | Android 14, 15 and 16, including Spotify media image URIs, player changes, artwork arriving after the title, a rejected cover retry, both button destinations, direct setup, notification controls and privacy checks |
| Android 9 paired integration | Two isolated test APKs with distinct UIDs and local test signing identities. The Wavelet provider and LARP RPC reader exchanged synthetic playback through Android with Notification access disabled. The test verified title, artist, duration, position, public link, two different public covers, player badge, both project buttons, private image fallback, next track, seeking, pause, ads, a 12.5-second stall, recovery, sign-out and opt-out. |
| Roblox reader | Synthetic responses for the signed-in user, no game, offline and rate limits |

The paired test substitutes local test package names and certificates. Production apps verify each other’s real release certificates. The test did not use an account or record or play any audio.

## Live service limits

Tests use a local Discord receiver and synthetic metadata. They cannot establish how a particular Discord client renders activity, or whether the phone permits the apps to stay active in the background. **Check playback** verifies the current title locally. A local Discord acknowledgment does not guarantee visibility on a profile.

## SHA-256

Official APK

```
cd4d37b4d65beb645cfb7fab99b1889ad8028641d1ab5b76970a5b2eae09dddb
```

Android signing certificate

```
fb8720ec226f53c5fb900de16cf0b74cfa4339fcab21e50c8c56f7b601eded3b
```
