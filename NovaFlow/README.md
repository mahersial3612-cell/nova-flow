# Nova Flow

Personal voice assistant for Android (8.0 and newer), English and Urdu. Kotlin, Jetpack Compose, MVVM.

**Status (v1.1):** this project has not been compiled or run by its author. Only command understanding
and the backend code were tested. See CHANGES.md. The first build may report errors. If it does, copy the red error lines into the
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

Updating from 1.0: uninstall the old app first (it was signed with another key; this erases its notes).
From 1.1 on, new builds install over the old one.

For SMS you may need **Allow restricted settings** (above) before Android offers the permission.

## AI setup (optional)
Follow [BACKEND_SETUP.md](BACKEND_SETUP.md).

## First-time phone setup
| What | Where |
|---|---|
| "Hey Nova" | Wake Word Settings: download model (40 MB), switch on, allow background running and display over apps |
| Calls and SMS | Wake Word Settings > Allow contacts, calls and SMS. Turn on the locked-phone option for screen-off use |
| Reminders | Privacy Settings > Allow reminders |
| Urdu voice | AI Settings > Choose voices / install Urdu |
| Urdu offline speech | Google app > Settings > Voice > Offline speech recognition (availability varies) |
| Offline translation | Translate once while online |
| Emergency contact | Phone Tools |

## What it can and cannot do
| Area | How it really works |
|---|---|
| Calls | Places the call after you say yes; opens the dialer if permission is refused |
| SMS | Sends after you confirm. Carrier charges apply. If the app PIN lock is on, unlock the app first |
| WhatsApp | Opens WhatsApp with text filled in; you press send. Text only |
| Opening apps with screen locked | Android keeps the app behind the lock screen until you unlock |
| WhatsApp numbers | Numbers starting with 0 are treated as Pakistani (+92). Change in `DeviceActions.whatsApp` |
| Music | Asks your music app to play or search; some apps only open and search |
| Wake word | English model, uses battery; distance depends on your phone and noise; after reboot tap the notification |
| Urdu commands | Common phrasings are understood offline; others go to AI chat |
| Voice notes | Speech turned into text notes (no audio files are saved) |
| Web search | Opens your browser |
| Find my phone | Only when the phone can hear "Hey Nova"; no remote tracking |
| Location reminders | Current place only, needs "Allow all the time"; may fire a few minutes late |
| Alarms and timers | Handled by your Clock app |
| Lock | Protects the app screen; the database is not separately encrypted |

## Permissions
Microphone, phone calls, SMS, contacts, location (including background), notifications, nearby devices, display over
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
