# TestDPC Requests approval service (Google Apps Script)

This is a free-to-run, server-side approval endpoint for the TestDPC Requests feature. It does not install anything on Android. Cloudflare is not used by this service.

## What it does

1. The app submits a structured request.
2. The service emails the administrator the exact requested app actions, restriction ON/OFF choices, VPN action, and duration.
3. The administrator opens the email link and explicitly confirms approval or rejection.
4. On approval, the service emails the administrator an 8-digit code to relay to the device user.
5. The app submits the request ID, original payload hash, and code. The server checks expiry, attempt count, request identity, and one-time use before returning the exact approved payload.

A code is valid for 15 minutes, can be used once, and is locked after five failed attempts. Pending requests expire after 24 hours. The server does not apply policy itself; the Android app must verify the returned payload exactly matches the request it submitted and then apply only supported operations.

## Setup (administrator)

1. Open https://script.google.com/ and create a new project.
2. Replace the editor contents with `Code.gs` from this folder.
3. Open **Project Settings → Script Properties** and add:
   - `ADMIN_EMAIL`: the administrator email address.
   - `API_KEY`: a randomly generated secret of at least 32 characters. Keep it private.
4. Save, then choose **Deploy → New deployment → Web app**.
5. Set **Execute as: Me**. Set access to **Anyone** (anonymous device requests must not require a Google sign-in). If your Google account does not offer anonymous access, stop and tell us; do not choose a less secure workaround.
6. Deploy and authorize the requested email/property permissions. Copy the Web app URL ending in `/exec`.
7. Enter that URL and the same API key in TestDPC's Requests service settings once those app fields are available.

Do not paste the API key into chat, a GitHub issue, source code, or a public repository. Do not share the admin approval links. The API key is a shared bearer secret stored in the app's private preferences; it is not hardware-backed device identity.

## Important deployment notes

- Google Apps Script quotas and Gmail sending limits apply. This is designed for low-volume personal use, not a public multi-tenant service.
- A public endpoint with a shared app key can be abused if that key is extracted from a rooted/compromised device. Use a unique key and rotate it if exposed.
- Approval links are bearer links. Anyone possessing one can confirm that request; protect the administrator mailbox.
- Apps Script Web Apps may change redirect behavior; the Android client must support redirects and parse JSON responses.
- This service does not depend on Cloudflare. The Waze Device Updates R2 bucket remains a separate update-download path.
- No policy change should occur merely because a request was submitted or an email was sent. Only a verified, unexpired, one-time code response may authorize the exact immutable payload.
