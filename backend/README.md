# Mobility DZ API — SMS OTP integration

Independent API starter. Not deployed; no SMS is sent until Twilio credentials are configured.
## Requirements
- Node.js 22+
- PostgreSQL 15+ with `db/schema.sql` applied
- Twilio Verify SMS service enabled for Algeria
- RS256 public/private PEM key pair, base64-encoded in environment variables
## Configure
Copy `.env.example` to `.env` locally, or set values as hosting secrets. Keep `JWT_PRIVATE_KEY_BASE64`, `TWILIO_AUTH_TOKEN`, and provider credentials on the server only. Never put them in the APK or commit real values.
## OTP endpoints
- `POST /v1/auth/otp/start` body: `{ "phone": "0550123456" }` or `+213...`; normalizes Algerian 05/06/07 mobile numbers.
- `POST /v1/auth/otp/verify` body: `{ "phone": "+213550123456", "code": "123456" }`; after Twilio approval, creates/loads a customer profile and returns a short-lived RS256 API token.
- Start limit: 3 requests per 10 minutes per IP. Verify limit: 5 requests per 10 minutes per IP.
## Other endpoints
- `GET /health` — database and SMS configuration status.
- `GET /v1/me` — authenticated profile.
- `POST /v1/rides` — authenticated ride request.
- `GET /v1/rides/me` — ride history for the authenticated customer or driver.
- `POST /v1/driver/applications` — submit a driver application; approval is not automatic.
- `GET /v1/driver/applications/me` — current driver application status.
- `GET /v1/admin/driver-applications` — admin-only pending applications.
- `POST /v1/admin/driver-applications/:id/review` — admin approves or rejects an application; approval changes the account role to driver.
- `GET /v1/driver/rides/available` — list unassigned requests for approved drivers.
- `POST /v1/driver/rides/:id/accept` — transactionally accept one available ride.
- `POST /v1/driver/rides/:id/status` — transition accepted → driver_arrived → in_progress → completed.
- `POST /v1/rides/:id/cancel` — customer can cancel a ride while it is still requested.
- `POST /v1/driver/location` — approved driver submits a validated GPS location.
- `GET /v1/rides/:id/location` — ride participants can retrieve the assigned driver's latest location.
- `POST /v1/services/requests` — submit an intercity, parcel, marketplace, or support request.
- `GET /v1/services/requests/me` — list the authenticated customer's service requests.
- `GET /v1/admin/services/requests` and `POST /v1/admin/services/requests/:id/status` — admin processing.
## Production limitations
- Verify sender registration, country permissions, pricing, and delivery on Mobilis, Djezzy, and Ooredoo before launch.
- Add distributed per-phone throttling, abuse detection, monitoring, HTTPS deployment, backups, key rotation, privacy policy, and security review.
- Android supports customer OTP, authenticated ride creation, driver applications, and an authenticated driver ride inbox/lifecycle. Approved drivers can share GPS while the driver screen is open and the customer/driver API can retrieve the latest assigned location. A customer-facing live map, background location service, driver document upload, automatic dispatch/matching, payment processing, wallet ledger, real store catalogue/checkout, and push notifications are not implemented yet. Intercity, parcel, marketplace, and support requests currently submit to an admin queue and are not yet fulfilled by automated providers.
- Driver application approval requires a separately provisioned administrator account; no default admin account is created.
- CI type-checks the backend; it does not send real SMS.

## Initial administrator setup

1. First sign in to the Android app using the phone number that should own the administrator account. OTP verification creates the profile.
2. In the backend hosting environment, set the secret/environment variable `ADMIN_PHONE_E164` to that verified number in `+213...` format.
3. Run `npm run promote-admin` from the backend directory in a secure one-off command environment.
4. Sign out and sign in again to receive a fresh token with the admin role.
5. Admin APIs can then review pending driver applications.

Never promote an unverified number. Do not commit the phone number or database credentials.
