# AVENZA Delivery Android

Native Android host for AVENZA delivery exports. It imports the actual order HTML (or a ZIP containing it), preserves the existing AVENZA page and its local delivery logic in a restricted WebView, scans QR codes with the bundled ML Kit model, and saves the original `cutflow.delivery.v2` receipt through Android's document picker.

Persian setup, operation, and ERP handoff instructions are in [`docs/README_FA.md`](docs/README_FA.md), [`docs/INSTALL_FA.md`](docs/INSTALL_FA.md), and [`docs/ERP_INTEGRATION_FA.md`](docs/ERP_INTEGRATION_FA.md).

## Build

Run `./gradlew --no-daemon testDebugUnitTest lintDebug assembleDebug`. The installable debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

GitHub Actions workflow **AVENZA Delivery Android Build** runs on pushes to `main`, pull requests, and manual dispatch; it uploads artifact **AVENZA-Delivery-APK**.

## Input and integration

The ERP source `AVENZA_ERP_4.3.6.py` and the original delivery HTML are not included in this repository. No ERP code or sample order is used by the app. Use a real AVENZA export containing the original `ITEMS`, `META`, full `qr` values, matching logic, and `cutflow.delivery.v2` receipt implementation; see the integration guide for the expected handoff.
