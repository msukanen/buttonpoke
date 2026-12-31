# buttonpoke

Android accessibility service that taps the screen when something that looks like a saved picture shows up, and does nothing otherwise.

## Use

1. `.\gradlew.bat installDebug`
2. Open the **ButtonPoke** app once and allow notifications. The service runs as a foreground service and needs its notification, so without that permission the app closes and the service switches itself off. The foreground service is deliberate: as a plain background service it was killed for low memory on a busy phone (Android Auto, video, the app being tapped), and a foreground one is not. If a phone's battery manager still kills it, exempt ButtonPoke from battery optimization.
3. Enable **ButtonPoke** under Settings > Accessibility. If Android 13+ greys it out for a sideloaded APK, open the app's info page and choose "Allow restricted settings".
4. In the target app press **+** on the floating bar and drag a box around the thing to tap (handles let you fine-tune small boxes).
5. Press **▶**. **■** stops.

Each target is either searched for near where it was captured ("Same spot", default) or over the whole screen ("Anywhere"); switch in the ButtonPoke app.

## Settings

In the app:

- **Scan interval** (200-3000 ms): how often the screen is checked.
- **Slow down when not charging** (off by default) with its own **unplugged scan interval** (200-3000 ms, default 2000): while the phone is not charging, scans use this slower interval instead, to save battery. Plugged in, the normal interval applies. A slower scan can miss a target that is only on screen briefly.
- **Max tap attempts** (1-10): after a tap the target should disappear. If it is still there it is tapped again, up to this many times in total, then the service waits 3 s before trying again.

## Limits

- Needs Android 11 (API 30) or newer.
- Targets are pictures and match pixels, not meaning: a different size, theme or font will not match.
- Screens marked secure by their app (banking, some video) capture as black, so nothing is found there.
- Taps once per appearance: nothing more is tapped until a check finds no target at all (or you press ■ and ▶ again).
- Google Play restricts apps that use the accessibility API; sideloading is the expected way to install this.
