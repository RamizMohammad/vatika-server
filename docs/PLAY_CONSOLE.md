# Play Console: what to fill in

Everything Google asks for before the app can go to production. The public pages live on the EventFlow
website (eventflow.mohammadramiz.in); its forms post to this API. The same pages are also served by
this API at `/legal/*` as a plain-HTML fallback.

| Play Console field | Value |
|---|---|
| Privacy policy URL | `https://eventflow.mohammadramiz.in/privacy` |
| Terms of service (store listing / website) | `https://eventflow.mohammadramiz.in/terms` |
| Delete account URL (Data safety → Data deletion) | `https://eventflow.mohammadramiz.in/delete-account` |
| Website | `https://eventflow.mohammadramiz.in` |
| Support page | `https://eventflow.mohammadramiz.in/support` |
| Contact email | `LEGAL_CONTACT_EMAIL` (default `support@loopax.online`) |
| App category | Business |
| Target audience | 18 and over (business tool) |
| Ads | No ads |
| App access (for the review team) | Give a test **admin** phone/email with a fixed OTP on a staging venue, a **worker** code + PIN, and a **family** booking code. Reviewers cannot receive your SMS. |

Deletion requests from either form (website → `POST /api/v1/public/account-deletion`, or `/legal/delete-account`) are saved in `audit_log` (`action = 'data_deletion.requested'`)
and emailed to `LEGAL_CONTACT_EMAIL`. Verify the person with an OTP and finish within 30 days.

## Data safety form

**Does your app collect or share user data?** Yes, collects. **Shared with third parties?** No (service
providers that process data for you do not count as sharing).
**Encrypted in transit?** Yes (HTTPS only; cleartext is blocked in the release build).
**Can users request deletion?** Yes (URL above).

| Data type | Collected | Optional? | Purpose |
|---|---|---|---|
| Personal info → Name | Yes | Required | App functionality, Account management |
| Personal info → Email address | Yes | Optional | Account management (sign-in codes) |
| Personal info → Phone number | Yes | Required | Account management (sign-in codes), App functionality |
| Personal info → User IDs | Yes | Required | Account management (worker / booking codes) |
| Financial info → Purchase history / Other financial info | Yes | Required for the venue team | App functionality (bills, payments, venue accounts) |
| Photos and videos → Photos | Yes | Required for full-time workers; optional otherwise | App functionality (worker photo, task proof, bill photos) |
| App activity → Other user-generated content | Yes | Optional | App functionality (task notes, stuck reasons) |
| Device or other IDs | Yes | Required | Account management, Security (sign-in tied to the phone) |
| Location, contacts, messages, health, web history, audio | **No** | | |

No data is used for advertising or analytics, and nothing is sold.

## Permissions declarations

- **CAMERA**: worker live photo at first sign-in, task proof photos, bill photos. Used only while the
  person is taking a photo.
- **USE_BIOMETRIC**: optional app lock; handled by Android, nothing leaves the phone.
- No location, SMS, call log, contacts, storage or background permissions.

## Content rating questionnaire

Category: Utility / Productivity / Business. No violence, sexual content, gambling, drugs or
user-to-user public chat. Users can share photos with their own venue only (not public). Result: "Everyone"
/ "3+", with the target audience still set to 18+.

## Before each upload

- `versionCode` +1 (`gradle.properties`), release build signed with the upload key.
- Run the release build on a real phone for a full day (docs/LAUNCH.md, section 6).
- Rooted / emulator check is on in release builds: test on a normal phone, and expect the
  "can't run on this phone" screen on a rooted one.
