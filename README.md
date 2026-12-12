# EventFlow (Android)

One Android app for venues (Loopax Technologies). First venue: **Vrindavan Vatika**. Kotlin + XML views, single activity.
The API and the Super Admin web panel are in the `EventFlowBackend` project. Going live: `EventFlowBackend/docs/LAUNCH.md`.

Package `in.loopax.ramiz.eventflow` · minSdk 24 · targetSdk 37 · English and हिन्दी (only the chosen language is shown).

## Three apps in one

The welcome screen asks how the person uses the app.

| Mode | Who | Look | Main screens |
| --- | --- | --- | --- |
| **Admin** | Owner, manager, accountant | Venue colour | Home, Bookings, Events, Hisaab, More; bell for updates |
| **Worker** | Decorators, electricians, cooks, cleaners | Saffron buttons, big text | Home, My work, Alerts, Me |
| **Family** | The people who booked | Photo-led, gold accents | Home, Progress, Photos, Payments, Me |

What each person may see and do is decided by the API (permissions, row-level security); the app hides what they cannot use.

## Set up

1. Android Studio (AGP 9, JDK 17).
2. Copy `secret.properties.example` to `secret.properties` and fill in what you need. It is never committed.
   - `eventflow.apiUrl.debug`: your dev API (`http://10.0.2.2:8001/api/v1/` from the emulator, or the laptop's Wi-Fi IP from a phone).
   - `eventflow.apiUrl.release`: the live API.
   - Release signing: `eventflow.signing.*` (the Play upload key).
3. Run the `app` configuration. Debug builds allow plain `http` to your dev server; release builds are HTTPS only.

## Versions and release build

- Version: `gradle.properties` → `eventflow.versionCode` (raise by 1 for every Play upload) and `eventflow.versionName`.
- `./gradlew bundleRelease` → `app/build/outputs/bundle/release/app-release.aab`.
- Release builds are optimised by R8. Always install the release build on a phone and go through sign-in, a booking, a task with a photo and the family app before uploading.
- Sign-in data and the phone id are left out of Android backups (`res/xml/backup_rules.xml`, `data_extraction_rules.xml`), because tokens are tied to the phone.

## Security (release builds)

- **Rooted or hooked phones are refused.** `core/security/DeviceIntegrity.kt` looks for su binaries, Magisk / KernelSU / APatch / SuperSU and similar apps, test-keys builds, insecure system properties, Frida / Xposed hooks and an attached debugger. If anything is found the app signs out and shows "This phone is not safe for EventFlow" with only a Close button. Debug builds skip the check (emulator, USB debugging). These are local checks; the server never trusts the phone for permissions. Play Integrity can be added later for a server-verified check.
- **Certificate pinning.** The API host is pinned to the certificate authorities' public keys in `BuildConfig.CERT_PINS` (Let's Encrypt ISRG Root X1/X2 and Google Trust Services R1–R4 by default), so a fake or user-installed certificate cannot read the traffic. Override with `eventflow.certPins` in `secret.properties` (instructions there). If the API moves to a certificate authority outside the list, update the pins **before** switching, or released apps stop connecting.
- HTTPS only, and only the phone's built-in certificate authorities (`res/xml/network_security_config.xml`).
- Tokens are encrypted with an Android Keystore key (`SecureBox`) and left out of backups; network logging is off in release.

## Look and feel

- `ui/widget/EfDialog.kt`: the app's own popup (rounded card, venue colours, full-width buttons, tidy lists with a tick or check boxes) and `EfMenu`, the ⋮ drop-down. Use these instead of Material dialogs and `PopupMenu`.
- Progress bars use `TaskUi.progressRow` (label left, value right, bar underneath on the same edges) and the theme's flat style (no Material 3 gap or end dot).
- More (settings) shows cards; the 1 · 2 · 3 switch at the top sets how many in a row, remembered on the phone (`Kit2.cardGrid`).

## Code map

```
app/src/main/java/in/loopax/ramiz/eventflow/
  MainActivity.kt          the one activity; bottom tabs switch between admin, worker and family menus
  AppContainer.kt          API clients (authFlowApi, adminApi, hisaabApi, taskApi, workerApi, clientApi, updatesApi), prefs, sessions
  core/                    net (Retrofit, errors, apiCall), session and tokens, prefs, security (app lock), format (Dates, Money), i18n, ui helpers
  ui/                      theme (VenueTheme: Entry / Venue / Worker looks), widgets (BrandButton, StatusPillView, StateView, charts)
  feature/entry/           splash, language, welcome
  feature/auth/            admin OTP / password / profile / app lock, worker code + photo + PIN, family code
  feature/admin/           home, bookings, new booking, booking detail, bill, enquiries, people, settings, more
    events/                events, event (overview, schedule, team, tasks), task create / details / order, lists, who is busy, task rules
    hisaab/                day book, dues, vendors, staff pay, reports
    updates/               the bell (Updates), DG and diesel
    Kit.kt, Kit2.kt, Rows.kt   screen builders used everywhere (cards, rows, inputs, chips, steppers)
  feature/worker/          worker home, my work, task, photos, done, stuck, alerts, me
  feature/client/          family home, event, progress, photos, payments, your days, updates, me
app/src/main/res/
  navigation/nav_graph.xml   every screen (labels carry the design numbers: A27, W08, C04 ...)
  values*/strings*.xml       English and Hindi, one file per area
  drawable*/                 icons, line drawings (ill_*), characters (char_*), venue photos
tools/assets/              gen.py (line art, icons, launcher, console images), scenes.py, source photos, 512 px Play icon
```

Most screens use `fragment_simple_list.xml` (top bar, state view, a column of content, one fixed main button) and build their content with the helpers in `Kit.kt`. Screens reload when you come back to them, so there are few result listeners.

## Play Store

**App name**: EventFlow (or the venue's name if published per venue)

**Short description** (80 characters)
- EN: Bookings, bills, tasks and your event team for wedding venues, in one app.
- HI: शादी वेन्यू के लिए बुकिंग, बिल, काम और टीम, एक ही ऐप में।

**Full description**
> EventFlow runs a wedding venue from one phone.
> Owners and managers: bookings with events and rooms, clash checks, bills with GST, receipts and invoices on WhatsApp, Hisaab (day book, vendors, staff pay, reports), events with a task board and photos of the work, DG and diesel.
> Workers: today's work in big, simple screens in Hindi or English. Start, done, photo, or "I am stuck" in one tap.
> Families: see your celebration getting ready, setup photos, the plan for each day and payments, with a code from your venue.
> Works with a code from your venue. No sign-up.

**Data safety** (what the app sends to the venue's EventFlow server):
- Name and phone number (sign-in, staff and family lists). Email for admins who sign in with email.
- Photos: a worker's own photo (with consent, taken once), photos of work, bills and DG meters. Stored privately, location data removed.
- App activity inside the venue: bookings, payments entered, tasks.
- Not collected: location, contacts, advertising id. No ads, no selling of data. Data is encrypted in transit (HTTPS).
- Users can ask the venue to remove them; signing out removes the session from the phone.

**Permissions**: Internet; Camera (worker photo and work photos, asked when first used); Biometric (optional admin app lock).

## Not in version 1

Push notifications (needs Firebase and `google-services.json`; the bell and updates show when the app is opened), worker voice notes, keeping worker photos offline to send later, menu / dress notes in the family app.
