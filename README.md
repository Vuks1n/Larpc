![LARP RPC — a headphone-wearing cat above a purple city at dusk](app/src/main/assets/banner.png)

<p align="center">
  <strong><a href="https://github.com/Vuks1n/Larpc/releases/latest/download/LARP-RPC.apk">Download the Android APK</a></strong>
  · <a href="https://github.com/Vuks1n/Larpc/releases/latest">Release notes</a>
  · <a href="VERIFICATION.md">Build verification</a>
  · <a href="LICENSE">Personal use license</a>
</p>

# LARP RPC for Android

Show friends what you’re playing, watching or listening to on Discord. Pick the apps you want to share, choose a caption and preview the card before it goes live. **Sharing is off until you start it.**

- **54 presets and 231 captions** for apps and games. Give other launchable apps two lines of your own.
- **[Wavelet and Spotify](#share-music-from-wavelet-or-spotify)** can share a song, artist, cover art and playback progress while Discord runs in the background.
- **[Roblox](#show-your-roblox-game)** can show your current experience or launch one game you choose.
- **[Automatic or timed sharing](#choose-what-friends-see)** with a stop control in the notification.

Requires Android 8.0 or above and a compatible, signed-in Discord app. Setup uses your public Discord Application ID. No Discord password or account token is needed.

<p align="center">
  <img src="docs/home.png" width="23%" alt="Previewing a TikTok activity on the home screen">
  <img src="docs/game.png" width="23%" alt="Roblox activity with the current game title">
  <img src="docs/wavelet.png" width="23%" alt="Wavelet activity with a track and progress bar">
  <img src="docs/spotify.png" width="23%" alt="Spotify activity with artist and playback progress">
  <br>
  <sub>Android previews with sample activity data</sub>
</p>

## Install and update

Download **[LARP-RPC.apk](https://github.com/Vuks1n/Larpc/releases/latest/download/LARP-RPC.apk)** and open it on Android. If Android asks, allow installation from the browser or file manager you used. If you have v1.3.0 or earlier, install the latest official APK over your existing app once to get update prompts and keep your settings.

- Use the **GitHub** tab to open [Vuks1n/Larpc](https://github.com/Vuks1n/Larpc).
- From v1.4.0, LARP RPC checks for a newer stable release when you open the app, at most once a day after a successful check. If a check fails it can retry after an hour. Turn off **Settings → App updates → Check on launch** to disable automatic checks.
- Use **Settings → App updates → Check for updates** at any time. When there’s a new build, review the release notes and choose **Download APK**, **Later** or **Skip this version**. A manual check can still show a version you skipped.
- The download opens in your browser. Android checks the signing certificate on upgrades and asks you to confirm installation. LARP RPC never silently downloads or installs an APK.

## Set up once

1. Install the signed APK on Android 8.0 or newer. Open the **official Discord Android app**, sign in and enable **Share your detected activities with others** under Activity Privacy or Activity Settings.
2. Open the [Discord Developer Portal](https://discord.com/developers/applications). Choose **New Application**, name it **LARP RPC** and create it. Copy the numeric **Application ID** under **General Information**. The optional profile icon in this project is `art/larp.png`.
3. In LARP RPC, tap **Connect**, paste that public number and tap **Save Application ID**. This is the only field in setup. Use the ID of your application.
4. To check the connection, tap the timer beside **Start sharing** and choose **1 minute · test**. This publishes the selected preview with its saved fields for up to one minute. Ask a friend to look at your profile. The **Sent to Discord** label means that the local Discord app acknowledged the request. LARP RPC cannot see the activity card on your profile. Your privacy settings and Discord client decide what others see.

If Discord rejects the ID, verify the number, check [Social SDK setup](https://docs.discord.com/developers/discord-social-sdk/getting-started) for your application and update Discord. Complete any applicable Discord enrollment requirements accurately. Discord controls access. A compatible client must expose the local RPC service.

## Share music from Wavelet or Spotify

### Direct Wavelet sync

Install **[Wavelet 1.2 or later](https://github.com/Vuks1n/wavelet/releases/latest)** and **[LARP RPC 1.6 or later](https://github.com/Vuks1n/Larpc/releases/latest)** on the same phone. The signed apps can share playback directly, without Notification access. Discord must be signed in and able to run in the background.

1. In Wavelet, open **Settings** and turn on **Discord via LARP RPC**. Tap **Open LARP RPC**.
2. Finish Discord setup if needed. In **Settings → Wavelet** tap **Connect Wavelet** if prompted. Connection alone does not publish an activity.
3. Play a song in Wavelet. Tap **Check playback** in LARP RPC. The private check should show the song, artist and **Direct from Wavelet**.
4. Choose **Start Wavelet sharing** to share only the player, or use **Home → Start sharing** for automatic app switching. If automatic sharing is already active, return to Wavelet. Music-only sharing requires no Usage Access.
5. Turn on **Keep sharing while locked** if you want to share with the screen off. To end sharing, tap **Stop sharing** in LARP RPC.

**Album art.** Leave **Settings → App artwork** on. When **Check playback** says **Album cover available**, LARP RPC uses the song’s cover as the main Discord image and Wavelet’s W as a small badge. Switching songs replaces the cover. If the next song has no public cover, the W takes its place. Earlier direct versions of Wavelet still share song details without the cover.

**Get Wavelet.** During Wavelet playback, friends see a second activity button that opens the [latest stable Wavelet release](https://github.com/Vuks1n/wavelet/releases/latest). The track title still opens the song. The extra button disappears when you switch to Spotify, a game or any other app. An ordinary Wavelet app caption has only **Get LARP RPC**.

The link uses the verified `dev.wavelet.player` provider. Wavelet 1.0 installs separately from 0.5.x, which used different signing keys. Open the new W icon and sign in once. If both editions are installed, LARP RPC opens the stable one first and ignores the earlier player for song sharing. Wavelet checks the calling UID and the official LARP RPC signing certificate. LARP RPC verifies the provider package and certificate before requesting the current title, artist, playback position, duration and optional public track and cover IDs. The activity requests **Listening to Wavelet** with a link to the public song when available. It sends no account credentials, audio, local file paths or cover files.

The switch starts off. A pause, ad, expired update, sign-out or disabled connection clears the song on the next read. On a direct-capable version, LARP RPC never falls back to Wavelet notifications or media sessions. Install official builds in the same Android profile. Local builds signed with different keys cannot pair with the official releases.

<details>
<summary>Show direct sync in LARP RPC</summary>
<img src="docs/wavelet-direct.png" width="360" alt="Direct from Wavelet with private playback check">
</details>

### Spotify and older Wavelet releases

In **Settings → Spotify** or, when only the old Wavelet is installed, **Settings → Wavelet**, choose **Connect**, allow Android **Notification access**, then return to LARP RPC. Start a song, tap **Check playback** and choose the player’s sharing button. Each player needs separate consent. Android’s permission is shared by the legacy players. The direct Wavelet connection remains independent of this permission.

Connected music takes priority over foreground apps in automatic mode. A direct Wavelet song takes priority if Spotify is also playing. Legacy sources use Android’s session order. Timed activity and one-game Roblox sharing keep their own status.

### Troubleshoot an older Wavelet player

LARP RPC checks the available player sessions for a usable track. This helps when Wavelet and its embedded web player appear separately. If the title is visible in Android’s playback controls and the private check still can’t find it, try the optional fallback.

1. Open **Settings → Wavelet** and turn on **Use player notification**. This option starts off.
2. While the song plays, tap **Check playback**. The result names the song or explains what Android reported. A notification-based result is labeled as such.
3. Tap **Start Wavelet sharing** to share only Wavelet. If you already started automatic sharing on Home, leave it running and return to the player.

If Android reports disconnected controls, open **Manage access**, switch LARP RPC’s Notification access off and back on, then pause and resume the song. Make sure Wavelet can display its playback notification on the same Android profile. The fallback can show a title and artist without a progress bar when the player supplies no timing.

<details>
<summary>Show the Wavelet controls</summary>
<img src="docs/wavelet-settings.png" width="360" alt="Check playback and Use player notification in Wavelet settings">
</details>

### Player options and privacy

**Spotify** and **Spotify Lite** request **Listening to Spotify** with the track title and artist. When the player supplies a valid public track URI, tap the track title to open it. The public track link goes in the activity details. Turn off **Settings → Elapsed time** to omit progress for either player. If the media session supplies a public Spotify cover ID or image URL, LARP RPC uses that cover with the Spotify badge. For a local picture or missing link, it sends the player icon. It never uploads an image file.

**Privacy.** Android grants broad [Notification access](https://developer.android.com/reference/android/service/notification/NotificationListenerService) to let an app query [media sessions](https://developer.android.com/reference/android/media/session/MediaSessionManager). LARP RPC filters media sessions by the enabled player packages. The optional fallback for older Wavelet versions requests the ongoing category on supported versions. When enabled, it checks active notification headers during a Wavelet check or sharing session if the normal query cannot find a track. It reads playback details only from the Wavelet music player in this profile, on the `playback` channel with notification ID 7. It uses the media token, play/pause state, title and artist. It never clicks controls or stores notifications. Turning the option off or disconnecting Wavelet disables this lookup. It does not request music account credentials, capture audio or save listening history. Players can expose podcasts, local track titles, ads or private-session tracks. Stop sharing before listening privately.

**Disconnecting.** Stop sharing, open the player’s panel and tap **Disconnect** for that player. The other player’s settings stay intact. **Manage access** opens Android settings. Revoking the system grant affects Spotify and legacy Wavelet detection. Resetting preferences cannot revoke Android permissions.

**Troubleshooting.** If the private check cannot find a song, verify the Wavelet switch or the older player’s Notification access. Play through the selected player on this phone. If it finds a song and Discord shows nothing, confirm Discord is signed in, check activity privacy and allow both apps to run in the background. [Discord’s own Spotify connection](https://support.discord.com/hc/en-us/articles/360000167212-Discord-Spotify-Connection) is managed separately and may show another card when enabled alongside LARP RPC.

## Show your Roblox game

LARP RPC supports two ways to show your game. Finish Discord setup first. Both use Android Usage Access to check when Roblox is on screen.

### Live game sync (experimental)

1. Open **Settings → Roblox → Connect Roblox**. You can also tap the Roblox row under Apps and choose **Roblox games**.
2. Tap **Sign in on Roblox**. Sign in to the same account you play on, on Roblox’s website inside Android WebView. Tap **Finish linking**. This checks that the account and presence endpoints respond and enables Roblox under My apps.
3. **Check connection** makes a private lookup. It can show which game Roblox currently reports without publishing it.
4. Tap **Start sharing**, review the enabled apps, grant Usage Access and confirm. Open the Roblox app and join a game. The sharing notification displays the current title after Discord acknowledges it. Ask a friend to check the artwork and the **Get LARP RPC** button.

When LARP RPC detects a game, it sends **Playing** as the activity type, your game title as the name and **Roblox via LARP RPC** as the description. A custom second line takes precedence over a custom caption. The automatic jokes stay in the lobby. The details text links to the public game page. A cover and small Roblox icon are included when artwork is enabled and available.

For example, the default activity for RoChess! uses these fields.

| Discord field | Value |
| --- | --- |
| Type | Playing |
| Name | RoChess! |
| Details | Roblox via LARP RPC |
| Button | Get LARP RPC |

**If Discord still shows the lobby caption**, keep the game open, expand the LARP RPC notification and tap **Resend as text**. The app clears the old activity, waits for the local Discord response and sends **Playing RoChess! via LARP RPC** as a single description using your actual game title. This removes the artwork and project button for this game and keeps the original timer. The action appears once per rich game activity. Allow Android notifications to use it. If Discord returns a different title or description in its response, LARP RPC tries this fallback automatically. Some clients acknowledge a request without returning any activity fields. Acknowledgment alone cannot verify what someone sees.

The first game lookup gets a 10-second head start before the regular Roblox caption appears. If Roblox reports no game at first, LARP RPC checks again after four seconds up to twice. Subsequent checks normally start 15 seconds after the last lookup completes. Changing games clears the previous activity before sending the next one, so you may see a brief gap. Network delays, client caching and rate limits can add time. Leaving Roblox, locking the phone or stopping sharing ends the checks. The timer only shares the saved Roblox caption. When a game is hidden, the session expires or a lookup fails, LARP RPC falls back to the regular activity and backs off on errors. Disconnect and reconnect if your session expires.

**Choose who sees your game.** This checks the signed-in account. Even a game hidden from other Roblox users could be visible to you and therefore shared with Discord. Only enable live sync if that is what you want. Playing on a different device with that same account could affect the title. LARP RPC never sends the account ID, username, server identifier or private invite to Discord. Use **Settings → Roblox → Disconnect Roblox** to stop sharing, disable the Roblox switch and clear the local web session.

Roblox’s [presence API](https://create.roblox.com/docs/cloud/reference/domains/presence) currently requires a browser session. Roblox labels it a legacy API and discourages production reliance on it. LARP RPC uses Android WebView for this experimental integration. The website sign-in screen runs without app-injected scripts. A separate reader only runs [the bundled script](app/src/main/assets/roblox-presence.js) on the official HTTPS Roblox home page to request the authenticated account and its own presence. WebView manages the signed-in session. The app does not extract cookies, read form fields, install a JavaScript bridge or use an intermediary server. Linking can stop working if Roblox changes the site, restricts web sign-in or limits activity access. Keep Android System WebView current and only sign in using a build you trust.

### Play one game without linking

Use **Settings → Roblox → Find a game**. Search by title, paste a public link such as `https://www.roblox.com/games/2753915549/Blox-Fruits`, or enter the numeric place ID. Pick the right creator and tap **Play & share**. Allow Usage Access if prompted and confirm again. LARP RPC asks the official Android Roblox client to launch the game. It waits up to one minute for Roblox to appear and doesn't publish other enabled apps during this session.

This mode displays the selected title while Roblox stays in front. It cannot confirm you joined, detect an in-app game switch or tell when you return to the Roblox lobby. Leave Roblox to stop, then choose another game. Share codes and private servers aren't supported. If title search is unavailable, try a public game URL or numeric place ID.

## Choose what friends see

- **Automatic mode** uses Android Usage Access. Check **Apps → Enabled** first. TikTok, Instagram and YouTube are preselected. Nothing is sent until you start sharing. Turn off anything you don't want to broadcast. Some presets group multiple versions of one app, such as TikTok and TikTok Lite.
- Tap **Start sharing**, review the list, grant Usage Access to LARP RPC and confirm. Allow notifications for a stop control. Open an enabled app and leave it in front for a few seconds. Going home or opening an unselected app clears foreground activity. Connected music players can continue in the background.
- Tap an app row to edit it. Choose Playing, Watching or Listening. Type a caption, pick a fixed one or choose a new random line each session. Save it to see a local preview. If the second line is empty and there is no profile handle, the regular activity includes **via LARP RPC**. The switches control automatic sharing independently.
- For TikTok, Instagram and ten other supported services, add a public handle or full profile URL. Check **Preview profile** before saving. The handle replaces the optional second line. Tap the handle to open that profile. LARP RPC also attaches this link to your handle on Discord. The handle is unverified. No social login or access to watch history is involved.
- **Timed activity** publishes one saved preview for a minute, 15 minutes, 30 minutes or an hour. It works without Usage Access and continues across app switches. The automatic switches do not restrict this explicit manual action.
- Stop with **Stop sharing** in the app or notification. Removing the task from recents requests a stop. Locking the phone clears foreground presence and ends timed activities. Music can continue if you enable **Keep sharing while locked**. Automatic monitoring can resume after unlock until you stop it.

## Activity links and animation

Rich activities include **Get LARP RPC**, which opens the [official GitHub repository](https://github.com/Vuks1n/Larpc). Wavelet songs also include **Get Wavelet**. Discord [shows activity buttons to other people viewing your profile](https://docs.discord.com/developers/discord-social-sdk/development-guides/setting-rich-presence#setting-buttons). Discord may hide these buttons on your own profile.

The public game, track and profile links are attached to the activity text. Tap the purple game description, song title or handle in the preview to check the destination. Discord decides which links it displays on each client.

TikTok, Instagram, YouTube, Discord, Twitch, Facebook and X have animated artwork. Tap the icon with sparkles on Home to preview its GIF in your browser. The [Discord Rich Presence guide](https://docs.discord.com/developers/discord-social-sdk/development-guides/setting-rich-presence) covers external animated artwork and the two-button limit. Client settings and Discord's image proxy affect playback.

Turn off **Settings → Animated icons** to send still images only. Turn off **App artwork** to omit all artwork URLs. Both apply to the next activity. The rooftop cat runs locally when Home is visible. Turn it off with **Animate cat** or Android’s animation setting.

## Privacy and limitations

Only enable apps you are comfortable disclosing publicly. Android grants broad usage access. LARP RPC reads recent foreground changes during automatic sharing and keeps no activity log. It stores preferences, profile handles, app choices, Application ID and captions privately on the device. Update checks request [public release metadata](https://api.github.com/repos/Vuks1n/Larpc/releases/latest) from GitHub over HTTPS. GitHub receives the connection’s IP address and an app user agent. The request sends no Discord Application ID, activity, app list, music metadata or Roblox account information.

The optional Roblox features also use internet access. Roblox receives your catalog query and requests for public experience details and artwork. If linked, the Roblox web session and your account ID and username are kept locally. No microphone, contacts, location or accessibility permission is requested. Handing off a profile link opens your browser or the relevant app.

The local Discord app receives the public activity fields, process ID and Application ID. For music, LARP RPC accepts only a 40-character hexadecimal Spotify image ID and builds a public URL under `https://i.scdn.co/image/`. No query string, private path or arbitrary image address is forwarded. Discord retrieves the Wavelet icon from this repository on GitHub, Roblox game covers from Roblox’s image CDN and other artwork from jsDelivr. Other PNGs come from [selfh.st Icons](https://github.com/selfhst/icons). The GIF links in [art.txt](app/src/main/assets/art.txt) point to specific revisions of [NapoII’s GIF collection](https://github.com/NapoII/My_gif_Icon_collection) and a [TikTok logo animation](https://github.com/tankztz/viral-asia-landing-page/blob/74bea71a87105f60917f34a4ce70b9f35533d2e3/public/images/tiktok-logo.gif). Only the URLs ship in the APK. External hosts can remove files. If Discord explicitly rejects a rich activity with a cover or GIF, LARP RPC retries with the player or app icon and keeps the links. A second rejection triggers a text-only retry. If Discord accepts an activity but hides an image, the app cannot detect that. Images, buttons, the displayed name and timing may vary by client.

Discord [supports Android Rich Presence](https://docs.discord.com/developers/discord-social-sdk/development-guides/setting-rich-presence#rich-presence-without-authentication). This independent app uses an open-source Android Binder interface to the installed client's service. Discord does not publish that interface as a stable API. An update could change or remove it. The APK contains no proprietary Social SDK binary. It does not automate your Discord account through the Gateway.

Foreground detection is best effort. Android may delay or omit events, particularly in split screen, work profiles or on devices with aggressive battery management. A network interruption or forced shutdown can delay removal on Discord. This app cannot inspect videos, messages, in-game statistics or which account you are using inside another app. The Roblox link uses the separately verified web account. Settings includes troubleshooting, privacy controls and a reset.

## License

Copyright © 2026 Vuks1n. All rights reserved. The [LARP RPC Personal Use License](LICENSE) permits inspection, private builds of the unmodified source and personal, non-commercial use. Modification, redistribution, rebranding and commercial use require prior written permission, subject to applicable law, GitHub’s terms and [third-party licenses](app/src/main/assets/licenses). Share the official release link if someone wants a copy.

## Build from source

The dependency-free app uses Java and the Android platform UI. Use Linux with Bash, JDK 21, the Android SDK platform 35 and Build Tools 35.0.0, plus zip and OpenSSL. Set `ANDROID_HOME` to the SDK root. Run the following in the project directory.

```sh
./build.sh
./tests/run.sh
```

The signed release is `dist/LARP-RPC.apk`. The build verifies the APK signature and alignment. The first run creates signing files under `~/.larp-rpc` unless you provide `LARP_KEYSTORE` and `LARP_KEY_PASSWORD`. Keep your signing materials private and back them up for future updates. Source builds with a new key cannot update a differently signed APK in place. The distributed source omits the signing key.

## Verification

- `tests/run.sh` exercises the catalog, foreground policy, profile link validation, ID validation, Unicode, RPC frame structure, version comparisons and trusted release URLs. It downloads the standalone JSON test library from Maven Central unless `JSON_JAR` is set.
- `node tests/presence.cjs` exercises the browser reader with synthetic Roblox responses. `tests/catalog.sh` optionally checks live public search, place resolution, title and cover retrieval without signing in.
- `tests/artwork.sh` uses curl and ffprobe to download and decode every public icon, including multi-frame checks for GIFs. It stores results in an ignored build directory.
- `python3 tests/host.py` runs the Android 14, 15 and 16 Robolectric tests and renders the app screens. This optional suite uses curl and downloads checksum-pinned JVM test dependencies, including three large Android framework jars. Set `TEST_CACHE` to reuse a cache. Rendered screens go into a new `build-host-*` directory.
- For Android Binder, media session and usage detection tests, use a fresh, disposable emulator with no personal data. The separate `app.larp.testrig` APK contains an isolated test responder, a silent synthetic media session, a synthetic Wavelet playback notification and an offline WebView check. The script temporarily grants the test package Usage Access and Notification access, then removes both grants on exit. Only the test package logs synthetic payloads.

```sh
LARP_TEST_BUILD=yes LARP_TEST_PLAYER=wavelet ./build.sh
ANDROID_SERIAL=emulator-5554 ./tests/device.sh
LARP_TEST_BUILD=yes LARP_TEST_PLAYER=spotify ./build.sh
ANDROID_SERIAL=emulator-5554 ./tests/device.sh
```

All local artwork is included. To redraw the original skyline, the 72-frame cat animation and headset mark, install pngjs 7 and run `node art/night.cjs` from the project directory. The native renderer checks each frame in `tests/Screens.java`. Open-source notices are included in the APK under Settings and in `app/src/main/assets/licenses`. App trademarks remain with their owners. LARP RPC is unaffiliated with Discord or any other service shown.
