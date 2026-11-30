# Mobility DZ — Android app and API starter

Independent Arabic RTL mobility-services project. It is not copied Yassir source code and does not use Yassir branding, private APIs, or credentials.

## Android app
- Kotlin + Jetpack Compose prototype.
- Passenger home, local demo ride request, driver demo mode, activity, services, and account screens.
- GitHub Actions builds a debug APK.

## Backend — Phase 5 starter
- Node.js 22 + Fastify + TypeScript.
- PostgreSQL schema for profiles and ride requests.
- RS256 JWT verification for protected `/v1/*` routes.
- Health, profile, create ride, and customer ride-history endpoints.
- Backend type-check is part of GitHub Actions.

See [`backend/README.md`](backend/README.md) for setup and required environment variables.

## Not yet production-ready
The Android app is not connected to the API. OTP/SMS provider, identity-provider setup, driver dispatch, live GPS/maps, routing and fares, payment gateway, notifications, delivery/intercity/shops operations, admin portal, deployment, and security review remain to be implemented. No production credentials or live services are configured.

## Build Android APK
Open the repository Actions tab and download the `mobility-dz-debug-apk` artifact from a successful run.
