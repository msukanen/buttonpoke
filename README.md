# buttonpoke

Android accessibility service that taps the screen when a saved text or something that looks like a saved picture shows up, and does nothing otherwise.

## Use

1. `.\gradlew.bat installDebug`
2. Enable **ButtonPoke** under Settings > Accessibility. If Android 13+ greys it out for a sideloaded APK, open the app's info page and choose "Allow restricted settings".
3. In the target app press **+** on the floating bar and drag a box around the thing to tap.
4. Press **▶**. **■** stops.

Text targets are added in the ButtonPoke app instead of step 3. Each is a case-insensitive regex (like `grep -i`), checked against the visible text and content descriptions of the app in front. When several views match, the smallest is tapped. Text is checked before pictures.

Each target is either searched for near where it was captured ("Same spot", default) or over the whole screen ("Anywhere"); switch in the ButtonPoke app.

## Limits

- Needs Android 11 (API 30) or newer.
- Picture targets match pixels, not meaning: a different size, theme or font will not match.
- Text targets only see text the app exposes to accessibility. Text drawn by games, canvases or inside images is invisible to them (no OCR); use a picture for those.
- Screens marked secure by their app (banking, some video) capture as black, so nothing is found there.
- Checks about every 0.7 s and waits 3 s after a tap (constants in `PokeService.kt`).
- Taps once per appearance: nothing more is tapped until a check finds no target at all (or you press ■ and ▶ again). If a tap leads to a screen that also matches, that one is left alone.
