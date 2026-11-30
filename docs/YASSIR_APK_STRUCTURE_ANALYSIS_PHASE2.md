# Yassir APK — Phase 2 structural analysis

**Input:** uploaded `base.apk` (approximately 187 MB).

**Method and limits:** ZIP inventory plus static scanning of DEX class-descriptor byte patterns. This is not JADX decompilation, method-body recovery, source-code extraction, runtime analysis, or proof that every feature is active in every market. Counts below are descriptor-pattern matches and may include compiler-generated classes.

## APK inventory

- ZIP entries: 17,043
- DEX files: 15
- `res/` entries: 15,000
- `assets/` entries: 941
- Binary `AndroidManifest.xml` and `resources.arsc` are present; they were not decoded in this pass.

## Identified application packages

The following descriptor counts were found under `com/yassir/<module>/`:

| Package | Matches | Evidence-based functional area |
|---|---:|---|
| rider | 6,308 | Passenger ride booking, fare estimates, driver arrival/location, trip history, cancellation |
| mobility | 627 | Cross-feature navigation, location handling and destinations for rider/intercity/parcel |
| intercity | 1,456 | Wilaya trip search, seats, price ranges, booking, active trips and history |
| parcel_delivery | 1,655 | Parcel addresses, estimation, pricing, active delivery, cancellation and rating |
| darkstore | 3,850 | Product browsing/details, quantities and local product/cart storage |
| marketplace | 2,011 | Store/product categories, discovery, recommendations and search |
| express_cart | 2,757 | Cart item add/update/delete, product/store models and cart UI |
| express_common | 2,404 | Shared Express feature code |
| express_store_explore | 1,671 | Store discovery, categories and dynamic sections |
| express_store_details | 1,664 | Store detail feature and API/interactors |
| express_search | 636 | Global search and search history/filter repositories |
| express_orders | 1,215 | Order details, cancellation, courier location, receipts and ratings |
| express_payment | 123 | Express checkout/payment integration |
| express_account | 251 | Express account/profile |
| express_address | 267 | Saved/selected delivery addresses |
| express_favorites | 287 | Favorites |
| express_tipping | 236 | Tipping |
| wallet | 936 | Wallet module and entry points |
| payment | 1,014 | Payment sessions/details and payment listener |
| auth | 534 | Authentication interceptors, tokens and user profile models |
| account | 782 | Account profile and address data |
| dashboard | 908 | Dashboard and account deletion models |
| notification_center | 323 | Notifications, promotions and active service information |
| subscription | 1,397 | Subscription state and actions |
| airtime | 1,578 | Airtime/top-up checkout, pricing and payment finalization |
| billpayment | 704 | Billers, categories, customer fields and checkout |
| home | 1,773 | Home service cards, banners, coupons and active trip/delivery activity |
| storage | 578 | Local profile, auth, location and active-service persistence |
| useractivity | 596 | Unified ride, intercity, package and Express activity history |
| security | 113 | App integrity, remote config, secure preferences and encryption interfaces |
| assistance | 70 | Support center: FAQ, chat, report, tickets and ticket detail |
| referral | 343 | Referral links, registration bridge, rewards/status |
| client | 375 | Client integration package |
| mobile_services | 226 | Additional mobile services |
| banner | 151 | Banner feature |
| analytics | 148 | Analytics feature |
| webmodule | 143 | Web integration |
| review | 104 | Review/rating feature |
| prompts | 92 | Prompts feature |
| onboarding | 88 | Onboarding |
| zendesk | 27 | Zendesk support integration |

## Readable class-level examples

Examples recovered from descriptor strings (names only; method bodies were not decompiled):

- Rider: `TripCategory`, `RiderCancelReason`, `TripHistoryAddress`, `ActiveTripMapper`, `BookingConfigMapper`, `DriverArrivalInfoMapper`, `DriverLocationMapper`, `EstimationsMapper`, `NearbyDriversMapper`, `RequestTripRequestMapper`.
- Mobility: `ModuleInitData`, `RiderInitData`, `IntercityInitData`, `PDInitData`, `RiderAction`, `RiderDestination`, `ParcelDeliveryDestination`, `IntercitySearchData`, `LocationHandlerKt`.
- Intercity: `SearchTripsV2Request`, `SearchTripsV2Response`, `BookingTripRequestBody`, `ActiveTripDTO`, `WilayaDTO`, `ActiveTripRepositoryImpl`, `RiderHistoryRepositoryImpl`.
- Parcel: `ActiveDeliveryDTO`, `DeliveryEstimationMapperKt`, `RequestedDeliveryMapperKt`, `DeliverySummaryMapperKt`.
- Darkstore: `YassirExpressDarkStore`, `ProductCardView`, `ProductQuantityStepper`, `ProductDao`.
- Cart: `YassirExpressCart`, `ExpressCartContract`, `AddItemToCartParam`, `CartItem`, `ExpressProductModel`.
- Orders: `YassirExpressOrders`, `OrderDetailsUIData`, `PaymentDetails`, `CourierLocationSseDto`, `CancelOrderRequest`.
- Unified activity: `ActivityApiService`, `DriverDto`, `OngoingTripDto`, `OrderDto`, `PackageTripDto`.
- Support: routes/types for `Chat`, `Faq`, `Report`, `Tickets`, and `TicketDetail`.
- Security: `AppIntegrityHandlerImpl`, `AppRemoteConfigImpl`, `SecureSharedPrefManagerImpl`, `YassirEncryptionManager`.

## Resource inventory

Top resource directory counts include:
- `res/drawable`: 11,411
- `res/drawable-anydpi-v24`: 1,654
- `res/drawable-ar`: 607
- `res/layout`: 569
- `res/color`: 237
- `res/anim`: 80
- `res/raw`: 80
- `res/font`: 51
- `res/animator`: 46

Assets include `assets/addressinfo/` country-code JSON files and libraries under `assets/io/` and `assets/com/`.

## Rebuild implications

An independent implementation needs distinct domains, not one generic screen:

1. Passenger rides: pickup/dropoff search, recent/saved addresses, service/vehicle choice, estimate, booking, driver matching, driver/vehicle details, live trip status, cancellation, payment and rating.
2. Intercity: wilaya origin/destination, date/seats, search, price range, booking, active trip and history.
3. Parcel delivery: sender/receiver, parcel details/size, pickup/dropoff, estimate, payment, live status and rating.
4. Express commerce: stores/categories, product search/details, quantities, cart, checkout, courier tracking, cancellation and rating.
5. Platform: OTP/auth, profile, addresses, wallet/payment, notifications, subscriptions, offers/referrals, support and unified activity history.

## Boundaries

- DEX class-name scanning does not recover full Kotlin/Java source. Obfuscation and generated classes affect accuracy.
- No private backend source, database contents, credentials, payment secrets or proprietary server APIs are claimed to have been recovered.
- This pass did not decode the binary manifest/resource table, inspect runtime screens, intercept network traffic or decompile method bodies.
- Real service operation needs authorized backend infrastructure, dispatch logic, map/geocoding/routing, OTP, payment, push notifications, driver workflows and operational onboarding. APK alone does not contain all of that.
- The rebuild will use independently written code and authorized services, not copied proprietary source, branding, credentials or private APIs.

## Next engineering stages

1. Decode manifest/resources and catalogue screen/resource identifiers.
2. Define modular Android client boundaries for passenger, driver, intercity, parcel and commerce.
3. Define backend API contracts and database schema.
4. Implement and test passenger/driver ride lifecycle end-to-end against a controlled backend.
5. Add intercity, parcel and commerce separately.
6. Integrate map, OTP, payment and push providers after credentials are configured securely.
7. Run automated and on-device tests; publish a release APK only after verifying the flows.

---
Generated by static inventory of the uploaded APK. This report is not a source-code decompilation.
