# Drift — a to-do list that lets go

- **Hold the mic** and speak → your words become a task (English or Malayalam: tap the chip at the top right).
- **Or type** a line and press Enter.
- **Tap a task** when it's done → it floats up and becomes a star in your sky. (Undo is offered for a few seconds.)
- **Long-press a task** to remove it without a star.
- Unfinished tasks **fade over 3 days** and then disappear. Stars also clear after 3 days.
- Everything is stored only on your phone. No account, no internet needed (voice uses your phone's Google speech service).

## Get the APK without a computer (GitHub, from your phone)

1. Create a free account at github.com and make a new **empty** repository named `drift`.
2. Upload all the files from this folder, keeping the folders as they are (`app/`, `gradle/`, `.github/`…).
   Easiest: ask Claude to push it for you after connecting GitHub in Claude's settings.
3. GitHub builds the app automatically (tab **Actions**, about 3–5 minutes).
4. Open the **Releases** section of the repo and download **Drift.apk** on your phone.
5. Tap it → allow "Install unknown apps" for your browser → Install.

## Or build on a computer

Open this folder in **Android Studio** → wait for sync → **Build ▸ Build APK(s)**, or run `./gradlew assembleRelease`.
The APK appears in `app/build/outputs/apk/release/`.

## Changing the app

The whole look and behaviour is in `app/src/main/assets/index.html`.
`MainActivity.java` only hosts that page and provides voice-to-text.
`app/drift.keystore` (password `driftapp`) signs every build the same way, so new versions install over old ones and keep your tasks.

Fonts: DM Sans and Lora, SIL Open Font License.
