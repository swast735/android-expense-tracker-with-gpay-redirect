# android-expense-tracker-with-gpay-redirect

Spend Guard: an offline Android budget app. You fill in a budget form or paste it as JSON. The app checks each payment against the budget, then opens Google Pay with the amount filled in. It has no internet permission, so everything stays on the phone.

- Shows what is left this month and what is safe to spend today, with one ring per category
- Keeps track of EMIs until the last instalment, and works out an EMI from the loan amount and interest
- Blocks payments that go over the month's limit, with a reason and a wait for emergencies
- Can pause or block payment and shopping apps when you open them directly
- Can count spending elsewhere by reading payment alerts on the phone

Google Pay may refuse payments to personal UPI IDs that are started by another app. The app then copies the UPI ID and opens Google Pay for you.

## Build

    ./gradlew :app:testDebugUnitTest      # tests
    ./gradlew :app:assembleRelease        # app/build/outputs/apk/release/app-release.apk

Needs JDK 17+ and Android SDK 36 (`sdk.dir` in `local.properties`).

## Your plan

The app ships with no plan. Fill in the form or paste JSON on first launch, or later in Settings > Your plan. Both edit the same plan. `app/src/main/assets/sample_plan.json` documents the format. All figures in this repository are made up; don't commit your real plan.

## Signing

An update only installs over the existing app when signed with the same key. Put your key at `app/personal.keystore` and create `keystore.properties` in the project root. Git ignores both, so keep your own backup.

    storeFile=app/personal.keystore
    storePassword=...
    keyAlias=...
    keyPassword=...

## Code

- `model/` plan parsing and budget rules
- `upi/` UPI links, QR codes and replies
- `capture/` turns bank and UPI notifications into expenses
- `guard/` pauses or blocks chosen apps
- `data/Store.kt` storage

The Saira font is under the SIL Open Font License: `app/src/main/assets/saira_font_license.txt`.
