# Requests approval service

This Google Apps Script Web App is the email approval backend for TestDPC Requests. It is separate from Cloudflare and does not require an extra Android app.

## Deploy

1. Open [Google Apps Script](https://script.google.com/) and create a standalone project.
2. Replace the contents of `Code.gs` with this repository's `scripts/requests-approval/Code.gs`.
3. In **Project Settings → Script properties**, add:
   - `ADMIN_EMAIL`: the administrator's email address.
   - `API_KEY`: a randomly generated value of at least 32 characters. Use the same value in TestDPC settings. Do not commit it to GitHub or send it in chat.
4. Select **Deploy → New deployment → Web app**:
   - Execute as: **Me**
   - Who has access: **Anyone** (the endpoint checks the API key; policy changes still require administrator email approval and the one-time code).
5. Deploy and copy the URL ending in `/exec`.
6. In TestDPC → Quick access settings, enter the exact administrator email, the Web App URL, and the same API key. Then enable Requests.

## Approval flow

- The user submits a request; the administrator receives the exact requested app/restriction/VPN actions by email.
- The administrator opens the review link and confirms the decision.
- On approval, an 8-digit one-time code is emailed to the administrator. The administrator relays it to the requester.
- The code is tied to the request, expires after 15 minutes, is single-use, and allows at most five attempts.
- Requests expire after 24 hours. The backend caps active requests and prunes terminal records to stay within Apps Script Properties storage limits.

Email delivery uses Google's Apps Script Mail service and is subject to the Google account's mail quotas. No SMS service or paid SMS dependency is used.

## Updating the deployment

After changing `Code.gs`, use **Deploy → Manage deployments → Edit → New version → Deploy**. The existing `/exec` URL normally remains the same.
