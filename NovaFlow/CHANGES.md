# Version 1.1: change and bug-fix report

## Added
- Calls placed directly after you confirm (dialer if you refuse the permission)
- SMS sent by Nova after read-back and confirmation; "sent" only when Android confirms it
- "Send a message to Ali" asks for the text, then reads it back
- Relatives ("my father", ابو, امی) and Urdu-script names matched to contacts; unsure matches ask you to pick
- Urdu as default, spoken replies in Urdu, more Urdu and mixed commands, more Urdu app names
- Wake word: live status, beep, stays awake with screen off, further-away option, earbud-mic option,
  restart reminder, battery-optimization button
- Calls and SMS blocked on a locked phone unless you allow it
- AI Settings validation and clearer errors; browser health check in the backend

## Fixed
- Wake word could stay paused if speech recognition or text-to-speech never answered
- Wake word did not retry after a microphone error
- A missing Urdu voice failed silently
- AI Settings said "Saved" without a password
- "Send a message to X" forgot the request
- An old pending confirmation could be accepted much later
- Each new GitHub build was signed differently (now a fixed debug key; keep your repository private)

"AI chat isn't set up yet" is expected until the backend is deployed: see BACKEND_SETUP.md.

## Tested
- Command understanding and contact-name matching: 68 checks, compiled and run
- Backend code: health check, Urdu and English pass-through, wrong password (with a fake AI provider)
- XML files parse

## NOT tested
The Android app was not compiled or run. No APK was built. Nothing involving a phone, microphone,
Bluetooth, calls, SMS or a real AI service has been tried.

## Your test list
1. "Hey Nova" with the app closed (swiped away)
2. "Hey Nova" with earbuds, with the earbud-mic option off, then on
3. ٹک ٹاک کھولو
4. Open YouTube
5. Call a contact: try "no" first, then "yes"
6. SMS to your own second number: cancel once, then confirm
7. Urdu commands
8. English commands (switch language if recognition is poor)
9. Screen off and phone locked
10. Turn earbuds off while listening; deny the microphone permission
