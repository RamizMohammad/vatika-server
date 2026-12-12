# EventFlow go-live checklist (Vrindavan Vatika)

Work top to bottom. Each box is one thing to do or check. The backend README explains the parts; this is the order.

## 1. Server (vatika-api)

- [ ] `.env` on the VPS:
  - [ ] `ENVIRONMENT=prod` (turns off `/docs`, makes start-up checks strict).
  - [ ] `JWT_SECRET` and `OTP_SECRET`: 32+ characters each, different from each other (`python -c "import secrets; print(secrets.token_urlsafe(48))"`). Changing `JWT_SECRET` later signs everyone out.
  - [ ] `OTP_DEBUG_ECHO=false`.
  - [ ] `PUBLIC_BASE_URL=https://api.eventflow.loopax.online` (the address phones open WhatsApp PDF links on).
  - [ ] `CORS_ORIGINS` = the real website(s) only, e.g. `["https://vrindavanvatika.co.in"]`.
  - [ ] `DATABASE_URL` = `eventflow_app` (not a superuser), `MIGRATION_DATABASE_URL` = `eventflow`, `DB_NETWORK` set.
  - [ ] `STORAGE_BACKEND=pixelvault`, `PIXELVAULT_URL` set.
- [ ] OTP delivery:
  - [ ] Twilio SMS: `SMS_PROVIDER=twilio`, `TWILIO_ACCOUNT_SID`, `TWILIO_AUTH_TOKEN`, `TWILIO_SMS_FROM`. For Indian numbers, register the sender / DLT template with Twilio first.
  - [ ] WhatsApp OTP: `WHATSAPP_PROVIDER=twilio`, `TWILIO_WHATSAPP_FROM`, and an **approved** template in `TWILIO_WHATSAPP_OTP_CONTENT_SID`. Without it, OTPs fall back to SMS.
  - [ ] Email: `EMAIL_PROVIDER=smtp` and the `SMTP_*` values (owner invites by email, email OTP).
- [ ] `docker compose up -d --build`, then `docker compose logs api`:
  - [ ] migrations reached `0006`;
  - [ ] no `eventflow.launch` warnings (each one names what is still missing).
- [ ] `create-superadmin` done once (see README).
- [ ] nginx server block with the `/api/v1/auth/` rate limit, HTTPS certificate, `client_max_body_size 10m`. `curl https://api.eventflow.loopax.online/api/v1/health` answers `ok`.
- [ ] Backups: the `eventflow` database is in the nightly PostgreSQL backup; PixelVault's storage is backed up; the old `storage` volume too.
- [ ] Monitoring: add the health URL to Beszel / uptime checks.

## 2. PixelVault

- [ ] Upload one photo from the app (e.g. a hisaab bill photo) and open it again. If it fails, `docker compose logs api` shows PixelVault's answer: the code expects `file_id` (or `id`) back from `POST /files`.
- [ ] Decide on access: PixelVault has no key now, so anyone with a file id can read the file there. Add a key on PixelVault and set `PIXELVAULT_API_KEY` when it supports one.

## 3. EventFlow Console (Super Admin)

- [ ] `CONSOLE_URL=https://eventflow.saas.mohammadramiz.in` and an nginx server block for that domain proxying to vatika-api with `proxy_set_header Host $host;` (the API redirects `/console` on its own domain there).
- [ ] Sign in at `https://eventflow.saas.mohammadramiz.in`.
- [ ] Platform settings: support phone / WhatsApp (shown in the app's Help), plans.
- [ ] Vrindavan Vatika: plan, brand colour, logo, address and phone (the family app's "Call the venue" and directions use them). Send the owner invite.

## 4. Venue set-up (owner, in the app)

- [ ] Owner signs in with OTP, sets name and password, turns on app lock.
- [ ] Venue profile, spaces (halls, lawns, rooms with room count), departments with heads.
- [ ] Booking rules (hold days, set-up gap, hold reminder), bill settings (GST, terms, bank details), task rules.
- [ ] Who can do what; invite the manager and the accountant.
- [ ] Add full-time workers; each signs in once with the code, takes the photo and sets a PIN.
- [ ] Check the ready-made task lists (More → Task lists) and adjust them to how the venue works.
- [ ] Website form: point the "Plan your event" form at `/public/venues/vrindavan-vatika/enquiries` (README → Connecting the website form).

## 5. Android app

- [ ] `secret.properties`:
  - [ ] `eventflow.apiUrl.release=https://api.eventflow.loopax.online/api/v1/`
  - [ ] upload key: `eventflow.signing.storeFile`, passwords, alias. Keep the `.jks` and its passwords safe and outside git; losing it means a new Play listing.
- [ ] `gradle.properties`: `eventflow.versionCode` (+1 for every upload) and `eventflow.versionName`.
- [ ] Build: `./gradlew bundleRelease`. Install the release build on a phone and walk one full day (section 6) on it, because release builds are shrunk by R8.
- [ ] Play Console (see the app README → Play Store):
  - [ ] Store listing text and graphics (`tools/assets/play-store-icon-512.png`; screenshots from a real phone).
  - [ ] Privacy policy URL: `/legal/privacy`; account deletion URL: `/legal/delete-account` (see `docs/PLAY_CONSOLE.md`).
  - [ ] Data safety form: answers in `docs/PLAY_CONSOLE.md`.
  - [ ] Content rating, target audience 18+ (business app).
  - [ ] Internal testing track first with the owner and two workers, then production.

## 6. One full day on real phones

Owner, manager, one worker, one family phone. Tick when it works end to end:

- [ ] New booking with two events and rooms; clash warning on a taken lawn.
- [ ] Bill lines, payment with receipt; receipt on WhatsApp opens the PDF; the family sees the payment and an update.
- [ ] Event: use the Wedding list; give tasks to the worker; set a schedule time.
- [ ] Worker: sees the task, cannot start a waiting one, marks stuck (owner bell shows it), takes photos, finishes, gets "Well done".
- [ ] Family: home countdown, progress moves, the photo appears, "Time changed" update.
- [ ] Hisaab: diesel entry, vendor bill and payment, a report as Excel and PDF.
- [ ] DG: test run, diesel bought (also in Hisaab), problem marked fixed.
- [ ] Language switch to Hindi on each app; sign out and sign back in (worker with PIN).
- [ ] Airplane mode: calm "no internet" states, nothing crashes.

## Not in version 1

Push notifications (needs a Firebase project and `google-services.json`), worker voice notes, keeping worker photos offline and sending later, menu / dress notes in the family app, a DG test interval setting (fixed 7 days), WhatsApp Business API messages (links open WhatsApp with the text ready instead).
