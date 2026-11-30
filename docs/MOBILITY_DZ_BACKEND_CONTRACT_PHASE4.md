# Mobility DZ — Phase 4: backend contract and service lifecycle

## Purpose
This document translates the APK structural evidence into an independently implemented service contract. It is a build specification, not a claim that these services are already deployed.

## Roles
- `RIDER`: requests rides, parcels and commerce orders; manages own profile, addresses, payment references and ratings.
- `DRIVER`: publishes availability/location, receives ride offers, accepts/rejects, updates trip lifecycle and views own earnings.
- `COURIER`: handles parcel/commerce delivery tasks.
- `ADMIN`: reviews users/drivers, service configuration, disputes, pricing rules and operational reports.

All role checks must be enforced on the server. A client-side role selector is not authorization.

## Ride lifecycle
`REQUESTED -> SEARCHING -> ACCEPTED -> DRIVER_ARRIVING -> DRIVER_ARRIVED -> IN_PROGRESS -> COMPLETED`

Terminal alternatives: `CANCELLED_BY_RIDER`, `CANCELLED_BY_DRIVER`, `CANCELLED_BY_SYSTEM`, `NO_DRIVER_FOUND`.

Rules:
- Only an eligible available driver can accept an offer.
- Accept must be atomic so two drivers cannot win the same request.
- Driver location updates are accepted only for the assigned active trip.
- Pickup confirmation is required before `IN_PROGRESS`.
- Completion records actual timestamps and final price breakdown.
- Cancellation records actor, reason, time and any applicable fee.

## Core REST API (versioned)

### Authentication and profile
- `POST /v1/auth/otp/request` — request phone verification code.
- `POST /v1/auth/otp/verify` — verify code and issue short-lived access token plus refresh token.
- `POST /v1/auth/token/refresh` — rotate refresh token.
- `GET /v1/me` — current user profile and roles.
- `PATCH /v1/me` — update permitted profile fields.
- `GET /v1/me/addresses` / `POST /v1/me/addresses` / `PATCH /v1/me/addresses/{id}` / `DELETE /v1/me/addresses/{id}`.

### Passenger mobility
- `POST /v1/rides/estimates` — quote service classes and estimated fare/ETA.
- `POST /v1/rides` — create ride request using validated coordinates and quote reference.
- `GET /v1/rides/{id}` — current ride state.
- `POST /v1/rides/{id}/cancel` — cancel with reason.
- `POST /v1/rides/{id}/rate` — submit rating/comment after completion.
- `GET /v1/rides/history` — paginated ride history.

### Driver
- `PUT /v1/driver/availability` — online/offline state.
- `PUT /v1/driver/location` — current location/heading/accuracy.
- `GET /v1/driver/offers` — active offers for the authenticated driver.
- `POST /v1/driver/offers/{id}/accept` and `/reject`.
- `POST /v1/driver/trips/{id}/arrived`.
- `POST /v1/driver/trips/{id}/start`.
- `POST /v1/driver/trips/{id}/complete`.
- `GET /v1/driver/earnings` — paginated settlement summary.

### Intercity
- `GET /v1/intercity/wilayas`.
- `GET /v1/intercity/trips?origin=&destination=&date=&seats=`.
- `POST /v1/intercity/bookings`.
- `GET /v1/intercity/bookings/{id}` and `POST /v1/intercity/bookings/{id}/cancel`.

### Parcel delivery
- `POST /v1/parcels/estimates`.
- `POST /v1/parcels`.
- `GET /v1/parcels/{id}`.
- `POST /v1/parcels/{id}/cancel` and `/rate`.

### Express commerce
- `GET /v1/stores` / `GET /v1/stores/{id}`.
- `GET /v1/products?storeId=&query=&categoryId=`.
- `GET /v1/products/{id}`.
- `GET /v1/cart` / `POST /v1/cart/items` / `PATCH /v1/cart/items/{id}` / `DELETE /v1/cart/items/{id}`.
- `POST /v1/orders/estimate` / `POST /v1/orders`.
- `GET /v1/orders/{id}` / `POST /v1/orders/{id}/cancel` / `POST /v1/orders/{id}/rate`.

### Wallet, payment, notifications and support
- `GET /v1/wallet` / `GET /v1/wallet/transactions`.
- `POST /v1/payment-intents` — create provider-side payment intent; never accept raw card data in this API.
- `POST /v1/payment-webhooks/{provider}` — signed provider webhook.
- `GET /v1/notifications` / `POST /v1/devices/push-token`.
- `POST /v1/support/tickets` / `GET /v1/support/tickets` / `GET /v1/support/tickets/{id}`.

## Real-time events
Use authenticated WebSocket channels or an equivalent managed realtime service. Suggested events:
- `ride.searching`, `ride.driver_assigned`, `ride.driver_location`, `ride.driver_arrived`, `ride.started`, `ride.completed`, `ride.cancelled`.
- `driver.offer_created`, `driver.offer_expired`, `driver.offer_cancelled`.
- `parcel.status_changed`, `order.status_changed`, `courier.location`.

Events must be authorized by user/driver relationship; do not broadcast all active locations publicly.

## Minimum data model
- `users(id, phone_e164, display_name, status, created_at)`
- `user_roles(user_id, role)`
- `driver_profiles(user_id, verification_status, vehicle_id, rating_average, is_available)`
- `vehicles(id, driver_id, make, model, color, plate_number, service_class)`
- `saved_addresses(id, user_id, label, address_text, latitude, longitude)`
- `ride_quotes(id, rider_id, pickup_lat, pickup_lng, dropoff_lat, dropoff_lng, service_class, currency, estimated_fare, expires_at)`
- `rides(id, rider_id, driver_id, quote_id, status, pickup/dropoff coordinates, requested_at, accepted_at, started_at, completed_at, cancellation_actor, cancellation_reason, final_fare)`
- `driver_locations(driver_id, point, heading, accuracy, recorded_at)`
- `ride_events(id, ride_id, actor_id, event_type, payload_json, created_at)`
- `intercity_trips(id, driver_id, origin_wilaya, destination_wilaya, departure_at, seats_total, seats_available, price)`
- `intercity_bookings(id, trip_id, rider_id, seats, status, payment_status)`
- `parcels(id, sender_id, recipient_name, recipient_phone, pickup_point, dropoff_point, size, status, price)`
- `stores(id, name, service_area, is_open)`
- `products(id, store_id, name, description, price, stock_status)`
- `carts(id, user_id, store_id)` and `cart_items(id, cart_id, product_id, quantity, unit_price_snapshot)`
- `orders(id, user_id, store_id, status, delivery_address, subtotal, delivery_fee, total, payment_status)`
- `payments(id, user_id, provider, provider_reference, amount, currency, status)`
- `wallet_transactions(id, user_id, amount, currency, type, reference, created_at)`
- `ratings(id, author_id, subject_user_id, ride_id/order_id, score, comment)`
- `device_tokens(id, user_id, token, platform)`
- `support_tickets(id, user_id, category, status, subject)`

Use PostgreSQL with PostGIS for geospatial queries. Use Redis or a managed queue for expiring offers and dispatch coordination. Persist all money as integer minor units (e.g. centimes) plus ISO currency code; never use floating-point for amounts.

## Security and production gates
- OTP must use an authorized SMS provider and rate limiting; do not hard-code OTP values.
- Driver identity, vehicle and documents require verification before dispatch eligibility.
- Payment data must be tokenized by a compliant payment provider; the app/backend must not store raw card numbers or CVV.
- Secrets live in server environment/secret manager, never in APK source or GitHub commits.
- Apply server-side ownership checks, request validation, audit events, abuse controls and location retention limits.
- Define legal/operational rules for driver onboarding, pricing, insurance, tax, refunds and customer support before public launch.

## Current status
The existing Android APK is only the earlier demo prototype. This document specifies the backend needed for real operation; none of the endpoints, database tables, dispatch workers, OTP provider or payment integrations above should be considered implemented until source code, deployment and tests prove them.
