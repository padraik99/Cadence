# Cadence

A clean, offline workout timer that runs in the browser and installs to your phone's home screen.

**Timer types**
- **Save** keeps you in the editor (it reads *Saved* until you change something), so you can save and tap **Run** straight away. **‹ Timers** goes back to the list; unsaved changes ask first.
- **Intervals:** each step is a work with its rest (named after it, e.g. "Front plank rest"). Set a rest to 0:00 for back-to-back work. Tap **L R** for a both-sides exercise: one side, a short switch, the other side, then the rest. Tap again for **R L** (right first), once more to turn it off. Rest after the last interval, warm-up, cool-down, sets and rest between sets are all optional. Exercise names offer suggestions (Front plank, Side plank, Copenhagen plank short/long lever, and names you've used before).
- **Countdown** and **Count up**: repeat a set number of times or forever.
- Any routine with more than one exercise is an interval timer. The built-in **Planks** runs Front plank 0:40 · rest 0:06 · Side plank right 0:25 · switch 0:06 · Side plank left 0:25 · rest 0:40, for 3 sets. Countdown timers saved with the old "second exercise" (2.2–2.8) are converted to the same layout automatically.

**During a workout**
- Large digits fill most of the screen; in the last minute only the seconds show, at double size.
- Tap the timer (the outlined middle of the screen) to pause or resume; the edges and the area around the buttons don't pause it. Hold ✕ to end, so a stray tap can't stop the workout.
- Voice guidance ("Begin. Burpees", "Relax for 20 seconds", "Rest in three… two… one"), with a choice of voice, pace and tone.
- Chimes, vibration and keep-screen-on. Sounds play over your own music.
- **+15 s** button during a timed rest, for when you're not ready yet.
- Optional **playful phrases** (Settings): on every other rest of 15 s or more, never repeated within a workout, and last workout's lines are held back. Each timer's **Effort** sets the tone: Easy keeps the voice plain, Moderate is encouraging, Hard gets the jokes.
- Optional **halfway chime** (Settings) on intervals of a minute or more.
- **Keeps time in the background.** The clock runs on real time, so if Android pauses the app while you check another one, the workout is at the right moment when you come back. If Android closes the app while a workout is running, reopening it (within 3 hours) jumps straight back in at the live position; tap once to turn sound back on. A workout that was paused asks before resuming.
- If the timer moved on while you were in another app, it says where you are when you come back.
- **Background report** (Settings → Help): a step-by-step log of the last workout — when the app was in the background, whether Chrome froze it, gaps in the clock, the audio engine's state and each line spoken — to copy and send if something goes wrong.
- For the fewest interruptions on Android, set the browser the app runs in (Chrome or Edge) to **Unrestricted** battery use.
- **History** (clock icon): every finished workout, plus any stopped after a minute, with a 7-day total. Included in Export.

**Managing timers**
- Name each interval, or leave it blank for automatic numbering.
- Duplicate an interval or the whole list.
- Reorder intervals by dragging the ⠿ grip; each rest moves with its work, and unnamed steps renumber themselves. **Lock order** hides the grips once it's settled (remembered per timer).
- Swipe a timer left to delete it or right to duplicate it.
- Hold a timer for a moment, then drag to reorder the list.
- Turn voice guidance off for a single timer in its editor (chimes and pips still play), or tap the speaker button during a workout to mute or unmute it for that run.
- Export or import timers to back them up or share them.

## Install on Android
1. Turn on GitHub Pages for this repo (Settings → Pages → deploy from `main`, root folder).
2. Open the Pages URL in Chrome, then choose **⋮ → Add to Home screen**.

The app lives in `index.html`; there's no build step. Timers are saved on the device. `sw.js` keeps a copy of the app so it opens with no signal.

## Natural voice
Settings → Voice quality → **Natural** swaps the phone's built-in voice for a neural one that runs on the device ([Piper](https://github.com/rhasspy/piper), via WebAssembly in `piper-worker.js`).

- Voices: British (Cori, female), Northern English (male), Scottish (Alba, female), Irish (Dublin and Tipperary male, Cork female), New Zealand (female), Australian (male).
- Piper's English voices are British or American only. The Irish, New Zealand and Australian voices are individual speakers inside Piper's `en_GB-vctk` model, which was trained on the VCTK corpus; their accents come from that corpus's speaker list. Piper has no Pacific Islander English voice.
- Each voice is downloaded once and then works offline: 63 MB for each of the first three; the five VCTK voices share a single 77 MB download. The first download also fetches the speech engine (about 30 MB).
- Every line a timer will say is synthesized ahead of time and saved, so cues land on the beat. Saved timers are prepared in the background; a timer that isn't ready yet shows "Preparing voice" for a few seconds before it starts.
- If a line isn't ready in time, or the voice can't run on the device, the phone's voice says it instead.

Downloaded on demand, not included in this repo:
- Voice models from [rhasspy/piper-voices](https://huggingface.co/rhasspy/piper-voices). Each has its own licence (see its `MODEL_CARD`).
- [onnxruntime-web](https://www.npmjs.com/package/onnxruntime-web) (MIT) and [piper-wasm](https://www.npmjs.com/package/@diffusionstudio/piper-wasm), which contains espeak-ng (GPL-3.0), from jsDelivr.

## Android app
`android/` is a small native app that runs Cadence reliably on Android. A browser tab can be closed by the phone mid-workout; the app can't be.

- It shows the live site (cached for offline use) in a WebView, so web updates reach it without reinstalling.
- During a workout a foreground service shows a notification with the current step, a countdown, **Pause** and **Skip**. Android treats it like a music player and keeps it running with another app in front or the screen off.
- Voice cues duck other apps' music instead of pausing it. The phone voice is Android's own text-to-speech; the natural voices work as on the web.
- Timers don't carry over from the browser by themselves: in the browser, Settings → **Export**; in the app, Settings → **Import**.

**Install:** add `https://github.com/padraik99/Cadence` to [Obtainium](https://github.com/ImranR98/Obtainium), which installs it and picks up each new build. Or download `Cadence.apk` from the [latest release](https://github.com/padraik99/Cadence/releases/latest) and open it (allow your browser or Files app to install apps when asked). Updates install over the top, keeping your timers.

**Build:** GitHub Actions (`.github/workflows/android.yml`) builds it on every push to `android/` and publishes it as a new release, tagged with the app's version (`v1.0.<build number>`). It's signed with `android/cadence.p12`; the key's password is the `CADENCE_KEY_PASSWORD` repository secret. Every build must use that same key, or the phone refuses it as an update.
