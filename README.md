# EventFlow backend

FastAPI + PostgreSQL API for EventFlow (Loopax Technologies). This covers **Phase 2 (foundations)**, **Phase 3 (onboarding)** and **Phase 4 (bookings and billing)** from `../docs/phase-0-scope-draft.md`.

## What is in here

| Area | Status |
| --- | --- |
| Multi-venue database with row-level security | Done |
| Super Admin: add venue, logo, brand colour, owner invite | Done |
| Admin sign-in: OTP (phone on WhatsApp/SMS, or email), profile setup, password login | Done |
| Owner invites Manager / Accountant, permission switches (screen 74) | Done |
| Workers: full-time / one-time, employee code, WhatsApp invite, OTP, live photo, PIN | Done |
| Bookings (minimum) with client code, family numbers, WhatsApp invite | Done |
| Client sign-in: booking code + OTP | Done |
| Refresh tokens (rotating, tied to the phone), sign out, audit log | Done |
| Departments and spaces (hall, lawn, rooms) | Done |
| Bookings with several events, hall/lawn clash checks, rooms per night, calendar | Done (Phase 4) |
| Bill lines, discount, GST switch, payments with receipt numbers, cancelling a payment | Done (Phase 4) |
| Invoice, receipt and confirmation letter PDFs, WhatsApp links to them | Done (Phase 4) |
| Website enquiry form → Enquiries inbox → booking | Done (Phase 4) |
| Hisaab (Phase 5), tasks and departments work (Phase 6), WhatsApp API (v2) | Next |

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

Base path `/api/v1`. Open `/docs` in dev for the full schema.

| Screen | Endpoint |
| --- | --- |
| 47 Choose role, venue theme | `GET /public/venues/{slug}`, `GET /public/venues/{slug}/logo` |
| 48–51 Admin sign-in | `/auth/admin/otp/request`, `/otp/verify`, `/setup`, `/password-login`, `GET /admin/me` |
| 52 Invite manager / accountant | `GET/POST /admin/staff`, `PATCH /admin/staff/{id}`, `POST /admin/staff/{id}/invite` |
| 53–54 Add worker, code | `GET/POST /admin/workers`, `GET/PATCH /admin/workers/{id}`, `GET .../invite`, `POST .../new-code`, `GET .../photo` |
| 67 Departments | `GET/POST /admin/departments`, `PATCH /admin/departments/{id}` |
| 27 / 73 Spaces | `GET/POST /admin/spaces`, `PATCH /admin/spaces/{id}` |
| 74 Who can do what | `GET/PUT /admin/settings/permissions` |
| 76 Client code | `POST /admin/bookings`, `GET .../client-access`, `POST/DELETE .../contacts`, `POST .../client-code/new` |
| 77–80 Worker sign-in | `/auth/worker/otp/request`, `/otp/verify`, `/pin-login`, `GET /worker/me`, `PUT /worker/me/photo`, `PUT /worker/me/pin` |
| 81 Client sign-in | `/auth/client/otp/request`, `/otp/verify`, `GET /client/me` |
| 82–85 Super Admin add venue | `POST /auth/platform/login`, `GET/POST /platform/tenants`, `GET/PATCH /platform/tenants/{id}`, `PUT .../logo`, `POST .../owner-invite`, `GET /platform/color-check` |

| 9 Calendar / 73 Rooms | `GET /admin/availability?start=&end=`, `GET /admin/availability/check` |
| 11 Create booking (events + rooms) | `POST /admin/bookings` |
| 12 Booking details | `GET/PATCH /admin/bookings/{id}`, `POST .../hold`, `POST/PATCH/DELETE .../events[/{id}]`, `POST/DELETE .../rooms[/{id}]` |
| 62 Booking bill | `GET .../bill`, `POST/PATCH/DELETE .../items[/{id}]`, `PUT .../discount` |
| 63 Record payment | `POST .../payments`, `POST .../payments/{id}/void` |
| 64 Documents | `GET .../invoice.pdf`, `GET .../payments/{id}/receipt.pdf`, `GET .../confirmation.pdf`, `GET .../share/{invoice\|receipt\|confirmation}` |
| 71–72 Enquiries | `GET/POST /admin/enquiries`, `GET .../summary`, `GET/PATCH /admin/enquiries/{id}`, `POST .../notes`, `POST .../convert` |
| Website form | `POST /public/venues/{slug}/enquiries` (no sign-in) |
| Client payments | `GET /client/bill` |
| Shared PDF link | `GET /public/docs/{token}.pdf` |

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


## Booking and billing rules (Phase 4)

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

```bash
cp .env.example .env   # real secrets and your two DB URLs
docker compose up -d --build
docker compose exec api python -m app.cli create-superadmin --email ramiz@loopax.online --name "Mohammad Ramiz"
```

The API container runs migrations, then serves on `127.0.0.1:8010`.

How the container reaches your database:
- **PostgreSQL on the VPS host:** use `host.docker.internal` as the host in both URLs. It is already mapped in `docker-compose.yml`. PostgreSQL must listen on the Docker bridge, and `pg_hba.conf` must allow it.
- **PostgreSQL in another container:** uncomment `networks` in `docker-compose.yml`, set your network name, and use that container's name as the host.
- **Managed or remote database:** use its host and add `?sslmode=require`.

Add a server block to the central nginx:

```nginx
server {
    server_name api.eventflow.loopax.online;
    client_max_body_size 10m;
    location /api/v1/auth/ {
        limit_req zone=eventflow_auth burst=10 nodelay;   # define: limit_req_zone $binary_remote_addr zone=eventflow_auth:10m rate=10r/m;
        proxy_pass http://127.0.0.1:8010;
        proxy_set_header Host $host;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
    }
    location / {
        proxy_pass http://127.0.0.1:8010;
        proxy_set_header Host $host;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
    }
}
```

Back up the `eventflow` database with your existing PostgreSQL backups. Also back up the `storage` volume, which holds photos and logos.

## Before going live

- Set strong `JWT_SECRET` and `OTP_SECRET`, `ENVIRONMENT=prod`, `OTP_DEBUG_ECHO=false`.
- Twilio: an SMS sender, plus a WhatsApp sender with an approved OTP template (`TWILIO_WHATSAPP_OTP_CONTENT_SID`). Without the template, OTPs go by SMS.
- Rate-limit `/api/v1/auth/` at nginx (above). OTPs are already limited per number (5 an hour, 30 s between), and each code allows 5 tries.
- Worker photos are personal data. They are stored privately, re-encoded without EXIF, and consent time is recorded. Only admins with `workers.manage` and the worker can open them.
- Super Admin sign-in is email + password. Add 2FA before more people get platform access.

## Layout

```
app/
  main.py               app, routers, error format
  cli.py                create-superadmin
  core/                 config, db (venue context), security, permissions, storage, errors, text helpers
  models/tables.py      all tables
  schemas/              request / response models
  services/             otp, notify (SMS/WhatsApp/email), sessions, codes, messages, branding, audit
  api/deps.py           platform_ctx, admin_ctx(perms), worker_ctx, client_ctx
  api/routes/           one file per area
migrations/             Alembic; 0001 creates tables + row-level security
sql/setup-app-role.sql  one-time roles + database on your PostgreSQL
tests/                  end-to-end flows and isolation tests
```
