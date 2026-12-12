# EventFlow backend

FastAPI + PostgreSQL API for **EventFlow** (Loopax Technologies), the venue operations app. The first venue is **Vrindavan Vatika**.
It serves the one Android app (Admin, Worker and Family modes) and hosts the **EventFlow Console**, the Super Admin web panel at `/console`.

Version 1.0.0. Every phase (0–10) is built. Going live: follow [`docs/LAUNCH.md`](docs/LAUNCH.md).

## What is in here

| Area | What it does |
| --- | --- |
| Venues | Many venues on one database, kept apart by PostgreSQL row-level security. Console: add a venue, plan, logo, brand colours, owner invite, pause. |
| Sign-in | Admin: OTP (WhatsApp/SMS/email), then password and fingerprint. Worker: employee code + OTP, live photo, PIN on one phone. Family: booking code + OTP. Rotating refresh tokens tied to the phone. |
| People | Owner invites managers and accountants, switches for who can do what, full-time and one-time workers with codes, departments, spaces. |
| Bookings | Several events per booking, hall/lawn clash checks, rooms per night, tentative holds, calendar and day view, family access. |
| Bills | Lines, GST, discount, payments with receipt numbers, cancelling with a reason, invoice / receipt / confirmation PDFs, WhatsApp links. |
| Enquiries | Website form and manual leads, notes, convert to booking. |
| Hisaab | Day book, cash in hand, customer dues, vendors and their bills (oldest settled first), staff pay, 8 reports as Excel or PDF. |
| Events and tasks | Event readiness, schedule, team, task board, "must finish first" order, stuck with a reason, proof photos, ready-made task lists, who is busy, task rules. |
| Worker app | My work today/tomorrow, start / done (waiting and photo rules enforced), I am stuck, proof photos, alerts, me. |
| Family app | Home with countdown, progress per team (no worker names or internal notes), approved photos, payments if shared, your days, updates. |
| Updates | The venue team's bell (payment, enquiry, task stuck, hold ending, DG problem) and the family's updates (photos, payment, time changed). |
| DG and diesel | Test runs, event runs, diesel bought (also a Hisaab entry), problems. |
| Files | PixelVault (`STORAGE_BACKEND=pixelvault`) or local disk; older local files stay readable. |

## Security and Play Store pages

- Abuse protection (per-IP rate limits, body-size caps, sign-in lockouts, security headers): `app/core/hardening.py`, findings and the nginx/Cloudflare setup in [`docs/SECURITY.md`](docs/SECURITY.md).
- Public legal pages for the Play listing: `/legal/privacy`, `/legal/terms`, `/legal/delete-account`. What to put in each Play Console field: [`docs/PLAY_CONSOLE.md`](docs/PLAY_CONSOLE.md).
- Task assign: `POST/PATCH /admin/tasks` accept `new_assignee: {name, phone}` instead of `assignee_id`. The person is added as a one-time worker (or found by phone) and the answer's `new_worker` has the code and WhatsApp link to send.

## How venues are kept apart

Every venue table has a `tenant_id`. PostgreSQL **row-level security** hides rows of other venues:

- Each request runs in one transaction that sets `app.tenant_id` to the caller's venue (`app/core/db.py`).
- Policies allow a row only when `tenant_id = app.tenant_id`, or when `app.system = 'on'` (Super Admin panel and login lookups).
- The API connects as `eventflow_app`, a **non-superuser** role, and tables use `FORCE ROW LEVEL SECURITY`. A missing `WHERE` in the code still cannot leak another venue's data. `tests/test_isolation.py` proves this.
- Do not `commit()` in the middle of a request (it would drop the venue setting); use `flush()`.

## Sign-in flows

All three app modes are one Android app. The first screen has Continue as Admin, Worker or Client.

**Admin (owner, manager, accountant)**
1. `POST /auth/admin/otp/request` with a phone or email. If one person is admin at two venues, the API answers `409 choose_venue` with the list; send again with `venue`.
2. `POST /auth/admin/otp/verify` returns `next_step`:
   - `setup_profile`: the token's scope is `setup`. Call `POST /auth/admin/setup` (name, password) to get a full session.
   - `home`: signed in.
3. After that: `POST /auth/admin/password-login`. Fingerprint or face unlock stays on the phone (it unlocks the saved refresh token).

**Worker**
1. Admin: `POST /admin/workers`. Full-time, or one-time with `booking_id` or `valid_until_date`. The response has the code (`VV-4821`) and a `whatsapp_url` that opens WhatsApp with the message ready.
2. Worker: `POST /auth/worker/otp/request` with code + phone (must be the phone the admin entered), then `/otp/verify`.
3. `next_step`: `register_photo` (full-time only) → `PUT /worker/me/photo` with `consent=true`, then `set_pin` → `PUT /worker/me/pin`, then `home`.
4. Next time: `POST /auth/worker/pin-login`. This works only on the phone that did the OTP. An OTP login on a new phone signs the old phone out. 5 wrong PINs means the worker must use OTP again.
5. One-time codes stop at 23:59 (venue time) on the booking's last day or the chosen date. Expired workers are blocked at every request.

**Client**
1. `POST /admin/bookings` creates the booking, its client code (`VVC-7310`) and the main family number. Add more numbers with `POST /admin/bookings/{id}/contacts`.
2. `GET /admin/bookings/{id}/client-access` gives the WhatsApp invite.
3. Client: `POST /auth/client/otp/request` with code + one of the booking's numbers, then `/otp/verify`.
4. The code works until 30 days after the last day. Change this with `client_grace_days` in `PUT /admin/settings/venue`.

**Tokens**: the access token lasts 30 minutes. `POST /auth/refresh` with `refresh_token` and `device_id` returns a new pair, and the old refresh token stops working. `POST /auth/logout` ends the session.

## API map

Base path `/api/v1`. In dev, `/docs` has the full schema (it is switched off when `ENVIRONMENT=prod`).

**public** (5): `GET /public/venues/{slug}` · `GET /public/venues/{slug}/logo` · `GET /health` · `POST /public/venues/{slug}/enquiries` · `GET /public/docs/{token}.pdf`

**auth_common** (3): `POST /auth/refresh` · `POST /auth/logout` · `POST /auth/platform/login`

**auth_admin** (4): `POST /auth/admin/otp/request` · `POST /auth/admin/otp/verify` · `POST /auth/admin/password-login` · `POST /auth/admin/setup`

**auth_worker** (3): `POST /auth/worker/otp/request` · `POST /auth/worker/otp/verify` · `POST /auth/worker/pin-login`

**auth_client** (2): `POST /auth/client/otp/request` · `POST /auth/client/otp/verify`

**platform** (7): `GET /platform/color-check` · `GET /platform/tenants` · `POST /platform/tenants` · `GET /platform/tenants/{tenant_id}` · `PATCH /platform/tenants/{tenant_id}` · `PUT /platform/tenants/{tenant_id}/logo` · `POST /platform/tenants/{tenant_id}/owner-invite`

**admin_me** (13): `GET /admin/me` · `PUT /admin/me/photo` · `GET /admin/me/photo` · `GET /admin/departments` · `POST /admin/departments` · `PATCH /admin/departments/{dept_id}` · `GET /admin/spaces` · `POST /admin/spaces` · `PATCH /admin/spaces/{space_id}` · `GET /admin/settings/permissions` · `PUT /admin/settings/permissions` · `GET /admin/settings/venue` · `PUT /admin/settings/venue`

**admin_staff** (5): `GET /admin/staff` · `POST /admin/staff` · `PATCH /admin/staff/{user_id}` · `POST /admin/staff/{user_id}/invite` · `GET /admin/staff/{user_id}/photo`

**admin_workers** (7): `GET /admin/workers` · `POST /admin/workers` · `GET /admin/workers/{worker_id}` · `PATCH /admin/workers/{worker_id}` · `GET /admin/workers/{worker_id}/invite` · `POST /admin/workers/{worker_id}/new-code` · `GET /admin/workers/{worker_id}/photo`

**admin_bookings** (15): `GET /admin/bookings` · `GET /admin/bookings/cards` · `POST /admin/bookings` · `GET /admin/bookings/{booking_id}` · `PATCH /admin/bookings/{booking_id}` · `POST /admin/bookings/{booking_id}/hold` · `POST /admin/bookings/{booking_id}/events` · `PATCH /admin/bookings/{booking_id}/events/{event_id}` · `DELETE /admin/bookings/{booking_id}/events/{event_id}` · `POST /admin/bookings/{booking_id}/rooms` · `DELETE /admin/bookings/{booking_id}/rooms/{block_id}` · `GET /admin/bookings/{booking_id}/client-access` · `POST /admin/bookings/{booking_id}/contacts` · `DELETE /admin/bookings/{booking_id}/contacts/{contact_id}` · `POST /admin/bookings/{booking_id}/client-code/new`

**admin_billing** (11): `GET /admin/bookings/{booking_id}/bill` · `POST /admin/bookings/{booking_id}/items` · `PATCH /admin/bookings/{booking_id}/items/{item_id}` · `DELETE /admin/bookings/{booking_id}/items/{item_id}` · `PUT /admin/bookings/{booking_id}/discount` · `POST /admin/bookings/{booking_id}/payments` · `POST /admin/bookings/{booking_id}/payments/{payment_id}/void` · `GET /admin/bookings/{booking_id}/invoice.pdf` · `GET /admin/bookings/{booking_id}/payments/{payment_id}/receipt.pdf` · `GET /admin/bookings/{booking_id}/confirmation.pdf` · `GET /admin/bookings/{booking_id}/share/{kind}`

**admin_availability** (2): `GET /admin/availability` · `GET /admin/availability/check`

**admin_enquiries** (7): `GET /admin/enquiries/summary` · `GET /admin/enquiries` · `POST /admin/enquiries` · `GET /admin/enquiries/{enquiry_id}` · `PATCH /admin/enquiries/{enquiry_id}` · `POST /admin/enquiries/{enquiry_id}/notes` · `POST /admin/enquiries/{enquiry_id}/convert`

**admin_home** (1): `GET /admin/home`

**admin_settings** (7): `PATCH /admin/me` · `POST /admin/me/password` · `GET /admin/me/devices` · `POST /admin/me/sign-out-others` · `GET /admin/venue` · `PATCH /admin/venue` · `GET /admin/help`

**admin_hisaab** (20): `GET /admin/hisaab/summary` · `POST /admin/hisaab/entries` · `GET /admin/hisaab/entries/{entry_id}` · `POST /admin/hisaab/entries/{entry_id}/void` · `PUT /admin/hisaab/entries/{entry_id}/photo` · `GET /admin/hisaab/entries/{entry_id}/photo` · `GET /admin/hisaab/dues` · `GET /admin/hisaab/vendors` · `POST /admin/hisaab/vendors` · `GET /admin/hisaab/vendors/{vendor_id}` · `PATCH /admin/hisaab/vendors/{vendor_id}` · `POST /admin/hisaab/vendors/{vendor_id}/bills` · `POST /admin/hisaab/vendors/{vendor_id}/bills/{bill_id}/void` · `PUT /admin/hisaab/vendors/{vendor_id}/bills/{bill_id}/photo` · `GET /admin/hisaab/vendors/{vendor_id}/bills/{bill_id}/photo` · `POST /admin/hisaab/vendors/{vendor_id}/payments` · `GET /admin/hisaab/staff` · `POST /admin/hisaab/staff` · `GET /admin/hisaab/staff/{worker_id}/share` · `GET /admin/hisaab/vendors/{vendor_id}/statement.pdf`

**admin_reports** (3): `GET /admin/reports/{kind}` · `GET /admin/reports/{kind}/file` · `GET /admin/reports/{kind}/share`

**admin_events** (10): `GET /admin/events` · `GET /admin/events/{event_id}` · `GET /admin/events/{event_id}/schedule` · `POST /admin/events/{event_id}/schedule` · `PATCH /admin/events/{event_id}/schedule/{item_id}` · `DELETE /admin/events/{event_id}/schedule/{item_id}` · `GET /admin/events/{event_id}/team` · `POST /admin/events/{event_id}/team` · `DELETE /admin/events/{event_id}/team/{worker_id}` · `POST /admin/events/{event_id}/apply-list`

**admin_tasks** (21): `GET /admin/tasks` · `POST /admin/tasks` · `GET /admin/tasks/{task_id}` · `PATCH /admin/tasks/{task_id}` · `DELETE /admin/tasks/{task_id}` · `POST /admin/tasks/{task_id}/status` · `POST /admin/tasks/{task_id}/notes` · `POST /admin/tasks/{task_id}/links` · `DELETE /admin/tasks/{task_id}/links/{before_id}` · `POST /admin/tasks/{task_id}/photos` · `GET /admin/tasks/{task_id}/photos/{photo_id}` · `PATCH /admin/tasks/{task_id}/photos/{photo_id}` · `DELETE /admin/tasks/{task_id}/photos/{photo_id}` · `GET /admin/task-lists` · `POST /admin/task-lists` · `GET /admin/task-lists/{list_id}` · `PUT /admin/task-lists/{list_id}` · `DELETE /admin/task-lists/{list_id}` · `GET /admin/busy` · `GET /admin/settings/tasks` · `PUT /admin/settings/tasks`

**admin_updates** (9): `GET /admin/updates` · `GET /admin/updates/unread` · `POST /admin/updates/read-all` · `POST /admin/updates/{update_id}/read` · `GET /admin/dg` · `POST /admin/dg` · `PUT /admin/dg/{entry_id}/photo` · `GET /admin/dg/{entry_id}/photo` · `POST /admin/dg/{entry_id}/resolve`

**worker_me** (4): `GET /worker/me` · `PUT /worker/me/photo` · `GET /worker/me/photo` · `PUT /worker/me/pin`

**worker_tasks** (9): `GET /worker/home` · `GET /worker/tasks` · `GET /worker/tasks/{task_id}` · `POST /worker/tasks/{task_id}/status` · `POST /worker/tasks/{task_id}/stuck` · `POST /worker/tasks/{task_id}/photos` · `GET /worker/tasks/{task_id}/photos/{photo_id}` · `DELETE /worker/tasks/{task_id}/photos/{photo_id}` · `GET /worker/alerts`

**client_me** (2): `GET /client/me` · `GET /client/bill`

**client_app** (10): `GET /client/home` · `GET /client/events/{event_id}` · `GET /client/progress` · `GET /client/photos` · `GET /client/photos/{photo_id}` · `GET /client/days` · `GET /client/updates` · `POST /client/updates/read-all` · `GET /client/family` · `GET /client/venue`


### Errors

Every error has the same shape. The app shows its own English or Hindi text for each `code`:

```json
{"error": {"code": "code_ended", "message": "This code has ended. Ask your manager."}}
```

Main codes: `space_clash` (with `clashes`), `rooms_full` (with `nights`), `reference_needed`, `refund_too_big`, `enquiry_limit`, `link_expired`, `account_not_found`, `choose_venue`, `otp_invalid` (with `attempts_left`), `otp_expired`, `otp_attempts`, `otp_wait` (with `retry_after`), `otp_limit`, `finish_setup`, `wrong_password`, `code_not_found`, `phone_mismatch`, `code_ended`, `phone_not_on_booking`, `new_phone`, `wrong_pin`, `pin_locked`, `pin_too_easy`, `consent_needed`, `not_allowed`, `venue_paused`, `session_ended`, `wrong_device`, `invalid_phone`, `invalid_input`.

### Permissions

| Role | Default |
| --- | --- |
| Owner | Everything, fixed |
| Manager | bookings.view, bookings.create, tasks.manage, workers.manage |
| Accountant | bookings.view, money.view, money.edit, money.pay, reports.download |

The owner changes Manager and Accountant switches for the whole venue (`PUT /admin/settings/permissions`) or for one person (`permission_overrides` on staff). `staff.manage` and `permissions.manage` are always owner-only. Use `Depends(admin_ctx(Perm.x))` on new routes.

## Booking and billing rules

- **A booking holds events.** Each event has its own date, start and end time (an end time earlier than the start means after midnight), guests and halls/lawns. Rooms are added as blocks: N rooms from check-in to check-out.
- **Clash checks.** A hall or lawn cannot have two events at once. The venue's set-up gap (`slot_buffer_minutes`, default 60) is kept free between events of different bookings. Events in the same booking only need to not overlap. Every check locks the space, so two people saving at the same second cannot both win. A clash answers `409 space_clash` with the clashing bookings.
- **Rooms are counted stock.** Rooms are counted per night against the space's `room_count`. `409 rooms_full` lists the nights and how many rooms are free.
- **Which bookings hold their dates.** Confirmed bookings hold them. Tentative bookings hold them until `hold_until` (now + `tentative_hold_days`, default 7). After that the dates are free again automatically, with no background job. Confirming or extending a lapsed hold checks again. Cancelling frees the dates at once.
- **Dates follow the events.** The booking's start and end dates follow its events and rooms. The client code expiry and one-time worker codes follow the end date.
- **Bill.**
  - Line = quantity × rate, plus GST if `gst_enabled` is on (venue default rate `default_tax_rate`, or a rate per line), minus the booking discount.
  - Received = payments − refunds, ignoring cancelled ones. A UPI, bank or cheque payment needs a reference number.
  - Payments are never deleted: a wrong entry is cancelled with a reason, and its receipt number stays used.
- **Document numbers.** Numbers run per venue and Indian financial year: `VV/RCP/2026-27/001` for receipts. An invoice gets `VV/INV/2026-27/001` the first time it is made and keeps it.
- **PDFs.**
  - Built with fpdf2 and the bundled Poppins font (`app/assets/fonts`), which covers English, Hindi and ₹.
  - Amounts are in Indian format (₹18,50,000), with the amount in words on invoices and receipts.
  - The confirmation letter shows money only to people with `money.view`.
- **WhatsApp sharing.** `share/...` returns a wa.me message to the main family number with a signed link that opens the PDF for 15 days without signing in.
- **Venue settings** (`PUT /admin/settings/venue`): `slot_buffer_minutes`, `tentative_hold_days`, `client_grace_days`, `gst_enabled`, `default_tax_rate`, `invoice_terms` (list of lines), `bank_details`.

## Hisaab rules

- Booking payments come from the bill; everything else (diesel, electricity, vendor and staff payments, other money in) is a **money entry**. Entries are never deleted, only cancelled with a reason.
- Cash in hand = all cash in − all cash out, from the first entry.
- Vendor payments settle the **oldest unpaid bills first**. The vendor statement PDF shows the running balance.
- Reports (`/admin/reports/{kind}`, then `/file?format=xlsx|pdf` or `/share`): income and expenses, profit per event, customer dues, vendor dues, staff payments, bookings, day book, DG and diesel.

## Task rules

- Status is `todo`, `doing`, `stuck` or `done`. **Waiting** is not stored: a to-do task whose "must finish first" tasks are not done shows as waiting. Links that would loop are refused.
- **Late** = due time + `late_after_minutes` (task rules, default 15) has passed and the task is not done.
- **Stuck** needs a reason. With "Tell the manager when a task is stuck" on, it goes to the bell.
- **Workers are strict**: they cannot start a waiting task or finish a "photo needed" task without a photo. The admin app can override both; the override is in the task's updates.
- **Family photos**: only from tasks marked "Family can see this", never hidden, and approved. With "Check photos before the family sees them" on, worker photos wait for approval.
- **Ready-made lists** (Wedding, Reception, Mehendi, Haldi, Birthday) are created the first time lists are opened, matched to departments by name. Using a list sets times from the event start and links the order; tasks the event already has are skipped.
- Task rules live in venue settings: `GET/PUT /admin/settings/tasks`.

## Files (PixelVault)

With `STORAGE_BACKEND=pixelvault` every new upload (logos, profile and worker photos, task proof, bill and DG photos) goes to `POST {PIXELVAULT_URL}/files` with the venue id as `user_id`, and is kept as-is. The database stores `pv/<file_id>`. The API always sits in between: apps never talk to PixelVault, and every photo is checked against the caller's venue and permissions first.

- Keys saved before the switch (plain paths) are still read from `STORAGE_DIR`.
- If PixelVault is down, uploads answer `502 storage_unavailable`.
- PixelVault has no API key yet. Anyone holding a file id can read that file there; set `PIXELVAULT_API_KEY` (sent as `X-API-Key`) once PixelVault checks one.
- Tests always use local disk.

## Updates and notifications

Updates are rows in `notifications` (`app/services/inapp.py`); the apps show them when opened. Push notifications (FCM) are not set up yet: they need a Firebase project and can send the same rows later. OTPs and invites go through `app/services/notify.py` (Twilio SMS / WhatsApp, SMTP).

## Connecting the website form

The "Plan your event" form on vrindavanvatika.co.in can post straight into the inbox. Add the site to `CORS_ORIGINS` in `.env`, then:

```js
await fetch("https://api.eventflow.loopax.online/api/v1/public/venues/vrindavan-vatika/enquiries", {
  method: "POST",
  headers: { "Content-Type": "application/json" },
  body: JSON.stringify({
    name, phone, email, occasion, event_date /* "2027-02-22" */, guests, space_pref, message,
    website: "" // hidden honeypot field: keep it in the form, hidden with CSS, and leave it empty
  }),
});
// 201 {"ok": true, "message": "Thank you! ..."}  |  429 enquiry_limit (same phone 3 times in an hour)
```

Keep the existing WhatsApp button as well: people who prefer WhatsApp still use it. Add those leads with `POST /admin/enquiries` (source `whatsapp`).

## Database

EventFlow uses **your existing PostgreSQL** (version 13 or newer). It does not start its own database, and it does not use Redis yet.

1. Run `sql/setup-app-role.sql` once on your server as an admin. It creates:
   - `eventflow`: owns the tables and runs migrations;
   - `eventflow_app`: the restricted login the API uses (not a superuser, no BYPASSRLS);
   - the `eventflow` database.
2. Put two URLs in `.env`. Plain `postgres://...` URLs and `?sslmode=require` both work.
   - `MIGRATION_DATABASE_URL`: the `eventflow` owner login.
   - `DATABASE_URL`: the `eventflow_app` login.

Why two logins: PostgreSQL skips row-level security for superusers. If `DATABASE_URL` points at a superuser, the API logs a warning in dev and **refuses to start in staging or prod**.

## Run locally

Needs Python 3.12+.

```bash
python -m venv .venv && source .venv/bin/activate      # Windows: .venv\Scripts\activate
pip install -r requirements-dev.txt
cp .env.example .env      # set the two DB URLs, JWT_SECRET, OTP_SECRET, OTP_DEBUG_ECHO=true

alembic upgrade head
python -m app.cli create-superadmin --email ramiz@loopax.online --name "Mohammad Ramiz"
uvicorn app.main:app --reload
```

With `OTP_DEBUG_ECHO=true` and the console providers, codes are printed in the server log and returned as `dev_code`. Never turn this on in production; the app refuses to start if you do.

### Tests

The tests need a separate, empty database on the same server, because they wipe it on every run:

```sql
create database eventflow_test owner eventflow;
```

```bash
TEST_DATABASE_URL=postgresql+asyncpg://eventflow_app:...@host:5432/eventflow_test \
TEST_MIGRATION_DATABASE_URL=postgresql+asyncpg://eventflow:...@host:5432/eventflow_test \
pytest
```

Never point the test URLs at the real `eventflow` database.

## Deploy on the VPS

The API runs as `vatika-api` behind the central nginx and uses the existing `central-postgres`. No database or Redis container is started here.

```bash
cp .env.example .env          # real secrets, the two DB URLs, DB_NETWORK, ENVIRONMENT=prod
docker compose up -d --build
docker compose exec api python -m app.cli create-superadmin --email ramiz@loopax.online --name "Mohammad Ramiz"
```

- On every start the container waits for PostgreSQL, applies only new migrations (`app/migrate.py`), then starts the API on `127.0.0.1:8001`. If a migration fails, the API does not start.
- `DB_NETWORK` in `.env` is the Docker network `central-postgres` is on (`docker inspect central-postgres -f '{{range $k, $v := .NetworkSettings.Networks}}{{$k}} {{end}}'`).
- In `prod` and `staging` the API logs a warning at start for anything not ready for real venues (console SMS/email, localhost links, local storage, localhost CORS). It refuses to start with weak secrets, `OTP_DEBUG_ECHO=true` or a superuser `DATABASE_URL`.

nginx server block (rate-limits sign-in):

```nginx
limit_req_zone $binary_remote_addr zone=eventflow_auth:10m rate=10r/m;   # in http { }

server {
    server_name api.eventflow.loopax.online;
    client_max_body_size 10m;
    location /api/v1/auth/ {
        limit_req zone=eventflow_auth burst=10 nodelay;
        proxy_pass http://127.0.0.1:8001;
        proxy_set_header Host $host;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
    }
    location / {
        proxy_pass http://127.0.0.1:8001;
        proxy_set_header Host $host;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
    }
}
```

Backups: the `eventflow` database with your PostgreSQL backups, PixelVault's own storage, and the `storage` volume (older local files).

## Layout

```
app/
  main.py               app, routers, error format, start-up checks
  migrate.py            wait for the database, apply new migrations
  cli.py                create-superadmin
  core/                 config, db (venue context), security, permissions, storage (PixelVault / disk), errors
  models/               tables.py (core), bookings, hisaab, tasks, updates (notifications, DG)
  schemas/              request / response models
  services/             otp, notify (SMS/WhatsApp/email), inapp (updates), billing, pdf, reports, hisaab, tasks, ...
  api/deps.py           platform_ctx, admin_ctx(perms), worker_ctx, client_ctx
  api/routes/           one file per area (admin_*, worker_*, client_*, auth_*, platform, public)
  console/              EventFlow Console (Super Admin web panel): pages, templates, static
migrations/             Alembic 0001-0006, each with row-level security for its tables
sql/setup-app-role.sql  one-time roles + database on your PostgreSQL
tests/                  end-to-end flows, isolation, tasks, worker, family app, updates, storage
docs/LAUNCH.md          go-live checklist
```
