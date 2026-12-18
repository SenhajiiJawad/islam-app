# Salah

A free, open-source prayer app for Android that holds you to your five daily prayers. At prayer time the full adhan plays, and your phone pauses on a prayer screen until you tap **I prayed** or **Remind me later**. It also walks you through the whole Quran, a little every day.

No account, no ads, no tracking. Everything is calculated and stored on your phone.

<p>
  <img src="docs/screenshots/today.png" width="200" alt="Today: next prayer and the day's five prayers">
  <img src="docs/screenshots/quran.png" width="200" alt="Quran: khatm progress and surah list">
  <img src="docs/screenshots/reader.png" width="200" alt="Quran reader with translation">
  <img src="docs/screenshots/progress.png" width="200" alt="Progress: four-week prayer grid and on-time rates">
</p>

## What it does

- **Prayer times & Iqamah** calculated on the phone. The calculation method is picked automatically from your country (for example Egyptian General Authority in Libya and Egypt, Umm al-Qura in Saudi Arabia, ISNA in North America), or choose one of 13 yourself. Standard or Hanafi Asr, any time zone, **minute adjustments per prayer**, and **customizable mosque Iqamah times** (defaults: Fajr +30, Dhuhr +25, Asr +20, Maghrib +7, Isha +20) with a reminder before Iqamah (default 10 min before, configurable). Verified against aladhan.com to within 2 minutes.
- **The full adhan, uninterrupted.** It plays through to the end on the alarm channel at full volume — screen timeouts and incoming notifications never cut it short. Press a volume key or tap **Stop adhan** in the notification to silence it.
- **Persistent phone block at prayer time.** A prayer screen sits on top of every app, the home screen and the app switcher, so Home, Back and switching apps can't leave it. It persists all the way until you tap **I prayed**, snooze it (**Remind me later**), or the next prayer arrives (automatically switching to the new prayer). Calls always get through, and an **Emergency call** button opens the dialer.
- **Morning & Evening Adhkar (أذكار الصباح والمساء).** The complete authentic set from start to finish in Arabic and English with tap counters for repeatable sayings (~5 minutes). Includes an optional phone block during Morning (Fajr–Dhuhr) and Evening (Asr–end of day) so reciting them daily becomes a habit.
- **Prayer log.** Mark each prayer on time, late (with a reason), missed or excused. Includes streaks, a four-week grid, on-time rate per prayer and a calendar.
- **Read the Quran cover to cover (with optional Khatm block).** Onboarding offers a 30-day or 90-day challenge, or pick any pace (15 to 120 days) later. Salah keeps your place, logs the ayahs you read each day, reminds you daily, and offers an optional **Quran Khatm phone block** — scheduled either at a **specific time** or at a **random time across the day** — that opens your daily portion right inside the block screen until today's goal is reached.
- **Quran reader** with the Uthmani text, Pickthall's English translation and recitation audio.
- **Always in sight:** an always-on notification with the next prayer and a countdown, and a home-screen widget that onboarding offers to add.
- **Qibla compass**, dark mode, and **English and Arabic**, following your phone or chosen in Settings.

<p>
  <img src="docs/screenshots/today-arabic.png" width="200" alt="Today screen in Arabic">
  <img src="docs/screenshots/settings.png" width="200" alt="Settings">
</p>

## Install

**[Download page with install steps](https://rdn91.github.io/salah-app)** (English and Arabic), or grab the APK straight from [the latest release](https://github.com/rdn91/salah-app/releases/latest/download/salah.apk).

Google Play Protect may block the install, because the block screen uses an Accessibility service and Google blocks sideloaded apps that ask for one. The download page shows how to pause Play Protect for the install and turn it back on afterwards.

Requires Android 8.0 or newer.

## Permissions and why

| Permission | Why |
|---|---|
| Location | To calculate prayer times for where you are. You can type a city instead. |
| Notifications | For the adhan, the reminder before prayer, the daily Quran reminder and the next-prayer notification. |
| Alarms (exact) | So the adhan starts on the minute, not a few minutes late. |
| Accessibility service | Only for the phone block: it draws the prayer screen above other apps and sees which app is in front, so calls and the dialer can get through. It reads no screen content. You can leave it off and use everything else. |
| Internet | Only to stream Quran recitation audio. |
| Wake lock | Keeps the screen on while the adhan plays, so only the power button stops it. |

On Android 13 and newer, apps installed from outside the Play Store must have **Allow restricted settings** turned on (App info → ⋮) before their accessibility service can be switched on. The app's onboarding walks you through it.

## Build from source

You need JDK 17 and the Android SDK.

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

The APK is in `app/build/outputs/apk/debug/`.

To sign release builds with your own key, create `keystore.properties` in the project root (it is git-ignored):

```properties
storeFile=release.jks
storePassword=...
keyAlias=salah
keyPassword=...
```

The bundled Quran data is rebuilt from its original sources with:

```bash
python3 tools/build_data.py
```

## Contributing

Issues and pull requests are welcome, for example bug reports, prayer-time checks for your city, new translations (`app/src/main/res/values-*/strings.xml`) or openly licensed adhan recordings.

## License

Salah is free software under the [GNU General Public License v3](LICENSE). The Quran text, translation, font and adhan recordings come from other sources under their own licenses, listed in [CREDITS.md](CREDITS.md).
