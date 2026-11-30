# Yassir APK — Phase 3: resource and screen-name catalogue

**Source:** uploaded `base.apk`. This pass inspects ZIP entry names only. Binary Android XML files are not decoded and no visual screenshot comparison is claimed.

## Resource directory totals

- Layout XML files: 569
- Raw resource files: 80
- Font resources: 51
- Arabic drawable resources: 607

## Layout resource names with product/feature clues

Selected resource paths found:
- `res/layout/activity_ride_hailing.xml`
- `res/layout/activity_location_alert_dialog.xml`
- `res/layout/activity_receipt_layout.xml`
- `res/layout/activity_transaction.xml`
- `res/layout/activity_web_view_payment.xml`
- `res/layout/bottom_sheet_add_card.xml`
- `res/layout/bottom_sheet_card_details.xml`
- `res/layout/bottom_sheet_cib_dahabya_otp_validation.xml`
- `res/layout/bottom_sheet_payment_selection.xml`
- `res/layout/bottom_sheet_request_location.xml`
- `res/layout/bottom_sheet_start_payment.xml`
- `res/layout/custom_info_contents.xml`
- `res/layout/custom_info_contents_driver_to_rider.xml`
- `res/layout/custom_info_contents_driver_to_rider_multistop.xml`
- `res/layout/custom_search_marker_multistop.xml`
- `res/layout/custom_search_pickup_marker.xml`
- `res/layout/driver_nearest_estimation_info_contents.xml`
- `res/layout/driver_nearest_estimation_info_contents_multipstop.xml`
- `res/layout/activity_card_management.xml`
- `res/layout/activity_fetch_contact.xml`
- `res/layout/activity_qr.xml`
- `res/layout/activity_voucher.xml`
- `res/layout/fragment_payment_list_component.xml`
- `res/layout/generic_bottom_sheet_layout.xml`

These filenames are evidence of included UI resource assets, not proof that each layout is used in the current production navigation. Many layouts are third-party SDK or legacy resources.

## Raw resources with product/feature clues

Selected paths:
- `res/raw/current_yassir_map_style.json`
- `res/raw/empty_map_style.json`
- `res/raw/grey_yassir_map_style.json`
- `res/raw/orange_yassir_map_style.json`
- `res/raw/driver_request.json`
- `res/raw/support_chat.json`
- `res/raw/foodpromo.mp4`
- `res/raw/supported_countries.json`
- `res/raw/countries.json`
- `res/raw/other_countries.json`
- `res/raw/sefar_car_map_goes_in.json`
- `res/raw/sefar_car_map_goes_out.json`
- `res/raw/sefar_checkmark.json`
- `res/raw/sefar_crossmark.json`
- `res/raw/sefar_load_process.json`
- `res/raw/sefar_load_update.json`
- `res/raw/sefar_wallet_money_coins.json`
- `res/raw/sefar_wallet_picture_coins.json`
- `res/raw/sefar_wallet_wings.json`
- `res/raw/sefar_wallet_yassir_services.json`

These names indicate map styling, a driver-request animation/resource, support-chat media, country configuration and wallet/vehicle animations. Their presence alone does not reveal private server endpoints or live business logic.

## Font resources

The APK includes Gellix, Inter, Noto Arabic and The Sans Arabic font families. This is useful for independently matching typographic hierarchy and Arabic readability; proprietary font files should not be redistributed unless licensing permits.

## Rebuild implications

- Build a map-first passenger booking screen with a map layer and persistent bottom sheet, not a generic form-only home screen.
- Provide a separate driver flow: incoming request, accept/reject, navigation, arrival, start trip, finish trip and earnings.
- Model parcel and Express commerce as separate journeys with their own address, pricing, checkout and tracking states.
- Treat all names above as clues only. Exact visual composition and navigation still require binary XML/resource-table decoding and runtime screenshots.

---
Static resource-name catalogue; not source-code recovery or visual decompilation.
