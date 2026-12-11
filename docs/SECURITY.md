# Security review and hardening (December 2026)

A bug-bounty style pass over the API, the Super Admin console and the deployment. Each finding
has a test in `tests/test_security.py` that fails without the fix.

## Findings fixed

| # | Severity | Finding | Fix |
|---|----------|---------|-----|
| 1 | High | `POST /auth/admin/password-login` had no limit on wrong passwords: unlimited guessing of owner/manager passwords. | Wrong tries are counted per account (shared across workers, in `audit_log`); after `LOGIN_MAX_FAILURES` (8) in 15 minutes sign-in answers `429 login_locked`. Unknown accounts are counted too, so the lock does not reveal which accounts exist. |
| 2 | High | `POST /auth/platform/login` gave a full Super Admin token with only a password, skipping the console's email code (2-step), and had no guess limit. | Off in staging/prod (`404`) unless `PLATFORM_API_LOGIN=true`; same lockout as #1. A launch warning is logged when it is on. |
| 3 | High | uvicorn ran with `--forwarded-allow-ips='*'` and the website form read `X-Forwarded-For` itself, so anyone could fake their IP and get around the per-IP enquiry limit (and every IP in logs could be forged). | Proxy headers are trusted only from `FORWARDED_ALLOW_IPS` (localhost and the Docker bridge nginx uses). The form uses the client address uvicorn resolved. |
| 4 | High | No request-rate limit at all: floods of OTP requests (SMS/WhatsApp cost, "SMS pumping"), sign-in attempts and API calls. | `RateLimitMiddleware`: per-IP sliding windows. Sign-in (`/auth/*`, console sign-in): 60/min (venue staff share one Wi-Fi IP; OTPs also have per-number limits). Public website form and deletion form: 6/min. Everything else: 240/min. Memory stays bounded under an IP flood. `/health` is never limited. |
| 5 | Medium | Request bodies were read into memory with no size cap (`await file.read()`), so one large upload could exhaust memory. | `BodySizeLimitMiddleware`: uploads up to `MAX_UPLOAD_MB + 1`, other bodies 1 MB, checked against `Content-Length` *and* while streaming. |
| 6 | Medium | Image "decompression bombs": a small PNG that decodes to hundreds of megapixels. | Images over `MAX_IMAGE_PIXELS` (40 MP) are refused before decoding. |
| 7 | Medium | No browser security headers. | `nosniff`, `X-Frame-Options: DENY`, `Referrer-Policy: no-referrer`, `Permissions-Policy`, HSTS outside dev, a CSP for the console (`frame-ancestors 'none'`, `object-src 'none'`, `form-action 'self'`), a locked-down CSP and `Cache-Control: no-store` on every API answer (they carry personal data). |
| 8 | Low | CORS allowed every method and header. | Only the methods and headers the website uses. Prod refuses `CORS_ORIGINS=*`. |
| 9 | Low | Prod accepted the same value for `JWT_SECRET` and `OTP_SECRET`. | Refused at start. |
| 10 | Low | uvicorn answered with a `server` header and unlimited keep-alive/concurrency. | `--no-server-header`, `--timeout-keep-alive 5`, `--limit-concurrency` (200). |

## Checked and found sound

- **SQL injection**: every query goes through SQLAlchemy with bound parameters; the one `text()` with
  values (`set_config`) uses bind parameters. Injection strings in sign-in are tested.
- **Cross-venue data leaks**: PostgreSQL row-level security with `FORCE ROW LEVEL SECURITY` and a
  non-superuser app role; the API refuses to start in prod as a superuser (`tests/test_isolation.py`).
- **XSS**: Jinja2 autoescaping on all console and legal templates; no `|safe` or `Markup`. Tested.
- **CSRF (console)**: per-session HMAC token on every POST, `SameSite=Strict` HttpOnly cookies, Origin check.
- **Tokens**: HS256 only (the `none` algorithm and forged keys are refused, tested), 30-minute access
  tokens, rotating refresh tokens bound to the device id, session revocation checked on every request.
- **OTP**: 6 digits from `secrets`, HMAC-stored, 5 minutes, 5 tries, 5 per destination per hour,
  30-second resend cooldown. `OTP_DEBUG_ECHO` cannot be on in prod.
- **Worker PIN**: argon2-hashed, locked after 5 wrong tries, tied to one phone.
- **Uploads**: re-encoded (PNG/JPEG only), EXIF and location removed, path traversal blocked in local storage.
- **Exports / data leaving the server**: reports and Excel/PDF downloads need `money.view` /
  `reports.download`; shared PDF links are signed, venue-bound and expire in 15 days; API docs
  (`/docs`, `/openapi.json`) are off in prod.

## Edge protection (do this on the VPS)

The in-app limits are the second line. Large floods (DDoS) must be stopped before they reach Python.

1. **Cloudflare** (free plan) in front of `api.eventflow.loopax.online`: proxied DNS, "Always use HTTPS",
   a rate-limiting rule on `/api/v1/auth/*`, Bot Fight Mode. Then allow only Cloudflare IPs to port 443.
2. **nginx** (central proxy) in the `server` block for the API:

   ```nginx
   # http { } level
   limit_req_zone  $binary_remote_addr zone=ef_api:10m  rate=10r/s;
   limit_req_zone  $binary_remote_addr zone=ef_auth:10m rate=60r/m;
   limit_conn_zone $binary_remote_addr zone=ef_conn:10m;

   # server { } for the API
   client_max_body_size 10m;
   client_body_timeout 10s;
   client_header_timeout 10s;
   limit_conn ef_conn 30;
   location /api/v1/auth/ { limit_req zone=ef_auth burst=10 nodelay; proxy_pass http://127.0.0.1:8001; include proxy_params; }
   location /            { limit_req zone=ef_api  burst=40 nodelay; proxy_pass http://127.0.0.1:8001; include proxy_params; }
   ```

   `proxy_params` must set `X-Forwarded-For $remote_addr` (overwrite, do not append what the client sent) and
   `X-Forwarded-Proto $scheme`.

   **With Cloudflare in front** nginx sees Cloudflare's addresses, not the visitor's. Without the lines
   below, every visitor coming through the same Cloudflare edge shares one rate-limit bucket (nginx and
   the API), and real people get `429`. Restore the real IP first (http level):

   ```nginx
   # https://www.cloudflare.com/ips-v4 and ips-v6 (refresh now and then)
   set_real_ip_from 173.245.48.0/20;  set_real_ip_from 103.21.244.0/22;  set_real_ip_from 103.22.200.0/22;
   set_real_ip_from 103.31.4.0/22;    set_real_ip_from 141.101.64.0/18;  set_real_ip_from 108.162.192.0/18;
   set_real_ip_from 190.93.240.0/20;  set_real_ip_from 188.114.96.0/20;  set_real_ip_from 197.234.240.0/22;
   set_real_ip_from 198.41.128.0/17;  set_real_ip_from 162.158.0.0/15;   set_real_ip_from 104.16.0.0/13;
   set_real_ip_from 104.24.0.0/14;    set_real_ip_from 172.64.0.0/13;    set_real_ip_from 131.0.72.0/22;
   set_real_ip_from 2400:cb00::/32;   set_real_ip_from 2606:4700::/32;   set_real_ip_from 2803:f800::/32;
   set_real_ip_from 2405:b500::/32;   set_real_ip_from 2405:8100::/32;   set_real_ip_from 2a06:98c0::/29;
   set_real_ip_from 2c0f:f248::/32;
   real_ip_header CF-Connecting-IP;
   ```

   Then `$remote_addr`, `$binary_remote_addr` and the `X-Forwarded-For $remote_addr` sent to the API are the visitor.
3. TLS 1.2+ only, HSTS is sent by the API.
4. PostgreSQL listens only on the Docker network, never on a public interface.

## Known limits

- Rate-limit counters are per worker process (2 workers → up to 2× the numbers above). Enough as a
  second line; use the edge limits above as the first.
- Refresh tokens rotate, but reuse of an old one is not yet treated as theft (it simply fails).
