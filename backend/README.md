# Mobility DZ API — Phase 5

This is an independent backend starter, not a deployed service.

## Requirements
- Node.js 22 or newer
- PostgreSQL 15+
- An external identity provider that issues RS256 JWT access tokens

## Local setup
1. Create a PostgreSQL database.
2. Apply `db/schema.sql`.
3. Copy `.env.example` to `.env` and fill in the database URL, JWT issuer, audience, and base64-encoded public key.
4. Run `npm install`.
5. Run `npm run dev`.
6. Check `GET /health`.

## Routes in this phase
- `GET /health` — database readiness check.
- `GET /v1/me` — authenticated profile lookup.
- `POST /v1/rides` — authenticated customer ride request.
- `GET /v1/rides/me` — authenticated customer's recent rides.

All `/v1/*` routes require a valid RS256 bearer token with `iss`, `aud`, `sub`, and `role` claims. The `sub` must match a `user_profiles.id` UUID. Never disable this check in production.

## Not included yet
OTP/SMS delivery, identity-provider integration, driver dispatch, live GPS, maps/routing, fare estimates, payments, push notifications, intercity, parcels, shops, admin tools, deployment, and production security review.

The Android app is not connected to this API yet. Do not expose a production endpoint until HTTPS, secrets, database backups, provider configuration, and security testing are complete.
