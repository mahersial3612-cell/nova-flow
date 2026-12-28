# Nova Flow

Personal voice assistant for Android (8.0 and newer), English and Urdu. Kotlin, Jetpack Compose, MVVM.

**Status:** this project has not been compiled or run on a phone yet. Only the command parser was
compiled and tested. The first build may report errors. If it does, copy the red error lines into the
chat where you got this project and ask for a fix.

## Get the APK

### Option A: GitHub builds it (no Android Studio, free)
1. Create an account at github.com, then **New repository** (choose Private).
2. Unzip NovaFlow.zip on your computer.
3. Upload everything *inside* the `NovaFlow` folder (**Add file > Upload files**, drag it all in, Commit).
4. The `.github` folder is hidden on some computers and may be skipped. Check that
   `.github/workflows/build.yml` is in the repository. If not: **Add file > Create new file**,
   type that path as the name, paste the file's contents, Commit.
5. Open the **Actions** tab and wait for **Build APK** to get a green tick.
6. Open that run, download **NovaFlow-debug-apk**, unzip it to get `app-debug.apk`.

### Option B: Android Studio
1. Install Android Studio from developer.android.com/studio.
2. **File > Open** and select the `NovaFlow` folder. Wait for "Gradle sync" (first time is slow, needs internet).
3. **Build > Build App Bundle(s) / APK(s) > Build APK(s)**.
4. The APK is at `app/build/outputs/apk/debug/app-debug.apk`.

## Install on your phone
1. Send `app-debug.apk` to the phone (USB, Drive, or WhatsApp to yourself).
2. Tap it. Allow "Install unknown apps" for the app you opened it from.
3. Open **Nova Flow**.

Android may block "restricted settings" (notification access, display over apps) for sideloaded apps:
Settings > Apps > Nova Flow > ⋮ > **Allow restricted settings**.

A GitHub-built debug APK is signed with a new key each time, so uninstall the old version before
installing a newer one (this erases your notes).

## AI setup (optional; everything else works without it)
You need a free Cloudflare account and a Google AI Studio API key.
1. Get a key at aistudio.google.com > **Get API key**. Check the current free limits and terms there.
2. At dash.cloudflare.com: **Workers & Pages > Create > Worker** (Hello World). Deploy it.
3. **Edit code**, replace everything with `backend/worker.js`, **Deploy**.
4. Worker **Settings > Variables and Secrets**, add two *Secrets*:
   - `GEMINI_API_KEY`: the key from step 1
   - `APP_TOKEN`: a long random password you make up (30+ characters)
5. In the app: **AI Settings**, paste the Worker URL (`https://...workers.dev`) and the same APP_TOKEN,
   **Save**, then **Test connection**.

If the test says the model was not found, add a variable `GEMINI_MODEL` with a model name shown in AI Studio.
Never put the Gemini key in the app or upload it to GitHub.

## First-time phone setup
| What | Where |
|---|---|
| "Hey Nova" | Wake Word Settings: download model (40 MB), switch on |
| Reminders | Privacy Settings > Allow reminders |
| Urdu voice | AI Settings > Choose voices / install Urdu |
| Urdu offline speech | Google app > Settings > Voice > Offline speech recognition (availability varies) |
| Offline translation | Translate once while online |
| Emergency contact | Phone Tools |

## What it can and cannot do
| Area | How it really works |
|---|---|
| Calls | Opens the dialer with the number; you press call |
| WhatsApp / SMS | Opens the app with text filled in; you press send. Text only, not audio voice notes |
| WhatsApp numbers | Numbers starting with 0 are treated as Pakistani (+92). Change in `DeviceActions.whatsApp` |
| Music | Asks your music app to play or search; some apps only open and search |
| Wake word | English model, phone microphone, uses battery; stops after reboot until you open Nova |
| Urdu commands | Common phrasings are understood offline; others go to AI chat |
| Voice notes | Speech turned into text notes (no audio files are saved) |
| Web search | Opens your browser |
| Find my phone | Only when the phone can hear "Hey Nova"; no remote tracking |
| Location reminders | Current place only, needs "Allow all the time"; may fire a few minutes late |
| Alarms and timers | Handled by your Clock app |
| Lock | Protects the app screen; the database is not separately encrypted |

## Permissions
Microphone, contacts, location (including background), notifications, nearby devices, display over
other apps, Do Not Disturb access, notification access. Each is optional and only needed for its feature.

## Project layout
```
app/src/main/java/com/novaflow/assistant/
  core/        command understanding (pure Kotlin, tested)
  assistant/   decides what to do, confirmations
  voice/       speech, text-to-speech, Bluetooth, wake word
  actions/     phone control, reminders, location, notifications, find phone
  ai/          backend client, weather, translation, online status
  data/        Room database, settings, encryption
  ui/          Compose screens and ViewModels
backend/       AI server for Cloudflare Workers
.github/       APK build on GitHub
```

## Real-phone test checklist
- [ ] App opens; every tile on Home opens its screen
- [ ] Mic in English and Urdu; spoken reply
- [ ] "Open WhatsApp / YouTube / Chrome / camera / gallery / calculator / settings"
- [ ] Flashlight, volume, alarm, timer, Do Not Disturb
- [ ] Reminder fires with the screen off, and after a restart
- [ ] Place reminder (walk 300 m away and back)
- [ ] Wake word: app open, app closed, screen off, for 30 minutes (watch battery)
- [ ] Earbuds: status, microphone, reply audio, long-press button
- [ ] Call, WhatsApp, emergency SMS: preview, cancel, confirm
- [ ] Notification reading
- [ ] PIN and fingerprint lock
- [ ] Translation online, then in airplane mode
- [ ] AI chat, a follow-up question, and airplane mode message
- [ ] Music play / pause / next
- [ ] Find my phone, and Stop
