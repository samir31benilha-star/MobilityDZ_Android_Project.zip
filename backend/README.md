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
- `GET /v1/rides/me` — ride history.
## Production limitations
- Verify sender registration, country permissions, pricing, and delivery on Mobilis, Djezzy, and Ooredoo before launch.
- Add distributed per-phone throttling, abuse detection, monitoring, HTTPS deployment, backups, key rotation, privacy policy, and security review.
- Android is not yet connected to these endpoints; the settings screen displays status only.
- CI type-checks the backend; it does not send real SMS.
