# Mobility DZ — Android prototype

Independent Arabic RTL Android starter built with Kotlin and Jetpack Compose. It does not copy Yassir source code, branding, private APIs, or credentials.

## Included
- Arabic ride request screen, pickup/destination inputs
- Economy, comfort, and family categories
- Local demo confirmation; trips and account placeholder tabs
- GitHub Actions workflow to compile a debug APK

## Not implemented yet
Live driver dispatch, GPS/map routing, fare calculation, OTP login, payments, delivery operations, intercity booking, and production backend. These require authorized providers, API keys, backend services, and security testing.

## Build
GitHub Actions runs on pushes to main or master. Open the Actions tab and download the mobility-dz-debug-apk artifact after a successful run. Build command: gradle :app:assembleDebug.
