<div align="center">

# Spend Guard

**A budget that says no before you pay, not after.**

An offline Android app that checks each payment against your budget, then opens Google Pay with the amount filled in.

![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.2-7F52FF?logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white)
![No internet permission](https://img.shields.io/badge/Internet%20permission-none-c8ff3d)

<img src="docs/images/demo.gif" width="260" alt="Demo: the Today rings, paying, a blocked payment, fixed payments, the EMI form and setting up a plan">

**[Download the app](https://github.com/swast735/android-expense-tracker-with-gpay-redirect/releases/latest)**

[What it does](#what-it-does) · [Screens](#screens) · [Install](#install) · [Get started](#get-started) · [Your plan](#your-plan) · [Privacy](#privacy) · [Questions](#questions) · [For developers](#for-developers)

</div>

## What it does

| | |
|---|---|
| **Rings for every category** | See what's left this month, and what is safe to spend today. |
| **Limits that hold** | A payment over the limit is blocked. An emergency needs a reason and a 30-second wait. |
| **Scan & pay** | Scan a UPI QR code, pick a category, and Google Pay opens with the amount. |
| **EMIs** | Tracks each loan to its last instalment, and works out an EMI from the loan amount and interest. |
| **Fixed payments and insurance** | Rent, support and premiums stay separate from your spending money. |
| **App lock** | Opens with your fingerprint or phone PIN, and hides your amounts in recent apps. |
| **Pauses spending apps** (full edition) | Opening Google Pay or a shopping app directly shows what you have left first. |
| **Counts spending elsewhere** (full edition) | Reads bank and UPI alerts on the phone, and asks you to check them. |

### What happens when you pay

```mermaid
flowchart TD
    A[Enter an amount or scan a QR code] --> B{Within the month's limit?}
    B -- No --> X[Blocked]
    B -- Yes --> C{Enough in the category?}
    C -- No --> D[Move money from another category]
    D --> C
    C -- Yes --> E[Google Pay opens with the amount]
    X --> F[Emergency: give a reason and wait 30 seconds]
    F --> E
    E --> G{Did it go through?}
    G -- Yes --> H[Counted in your budget]
    G -- No --> I[Money goes back to the category]
    G -- Not sure --> J[The app asks you]
```

## Screens

| Today | Pay | Blocked |
|:---:|:---:|:---:|
| <img src="docs/images/today.png" width="230" alt="Today: one ring per category and the amount left this month"> | <img src="docs/images/pay.png" width="230" alt="Pay: number pad, categories and what is left after this payment"> | <img src="docs/images/blocked.png" width="230" alt="Blocked: the category is short, with ways to move money"> |

<details>
<summary><b>Show more screens</b></summary>
<br>

| Set up | Fixed payments | EMI form |
|:---:|:---:|:---:|
| <img src="docs/images/setup.png" width="230" alt="Set up: fill in a form or paste JSON"> | <img src="docs/images/fixed.png" width="230" alt="Fixed: insurance, EMI, rent and savings for the month"> | <img src="docs/images/emi-form.png" width="230" alt="EMI form with the calculator"> |

| App lock settings | Locked |
|:---:|:---:|
| <img src="docs/images/app-lock.png" width="230" alt="Settings: app lock is on, set to lock right away"> | <img src="docs/images/locked.png" width="230" alt="Locked: the app asks for your fingerprint or PIN"> |

</details>

All figures in the pictures are made up.

## Install

You need Android 8.0 or later. Both editions are on the [releases page](https://github.com/swast735/android-expense-tracker-with-gpay-redirect/releases/latest).

| | Standard | Full |
|---|:---:|:---:|
| File | `SpendGuard-x.y.apk` | `SpendGuard-x.y-full.apk` |
| Limits, Scan & pay, EMIs, fixed payments | Yes | Yes |
| Pauses other apps | No | Yes |
| Reads payment alerts | No | Yes |
| Installs from a browser download | Yes, with a prompt | Play Protect may block it |

**Most people should choose Standard.** Either edition installs over the other and keeps your data.

1. Download the APK on your phone and open it.
2. If Android asks, allow your browser or file manager to install unknown apps.
3. If Play Protect offers to scan the app, let it. This is normal for an app that isn't on the Play Store.

<details>
<summary><b>Why Play Protect may block the full edition</b></summary>
<br>

The full edition needs accessibility access to pause apps, and notification access to read payment alerts. Scam apps misuse the same two permissions, so in some countries, including India, Play Protect blocks apps that declare them when they come from a browser, a chat app or a file manager.

If you have a computer, you can install it with [adb](https://developer.android.com/tools/adb) instead:

```bash
adb install -r SpendGuard-x.y-full.apk
```

Please don't turn Play Protect off to install it. Use the standard edition.

</details>

<details>
<summary><b>"App not installed"</b></summary>
<br>

This usually means the phone has a copy signed with a different key, such as one you built yourself, or a newer version. Uninstalling the old copy fixes it but **erases your plan and history**, so copy your plan's JSON and export your history first.

</details>

<details>
<summary><b>Android asks for a verified developer</b></summary>
<br>

Google is starting to require registered developers for apps from outside the Play Store. It began in a few countries in September 2026 and is due to expand worldwide from 2027. This app isn't registered yet. Where the rule applies, Android's advanced flow or `adb` can still install it.

</details>

## Get started

1. [Install the app](#install).
2. Open it and tap **Fill in a form**, or paste your plan as JSON. Tap **Show sample** to see an example first.
3. In the full edition, turn on **Pause spending apps** and **Read payment alerts** in **Settings** if you want them. Both are optional, and the app explains each one before you agree.
4. If you want, turn on **App lock** in **Settings**. Your phone needs a screen lock first.
5. Make a small payment first, such as ₹1, to check that Google Pay accepts it.

> [!IMPORTANT]
> Google Pay may refuse payments to personal UPI IDs that are started by another app. If it does, tap **Google Pay refused it** on Today. The app copies the UPI ID and opens Google Pay, and you enter the amount there.

<details>
<summary><b>Android says "App was denied access" or "Restricted setting"</b></summary>
<br>

This is about **Pause spending apps** and **Read payment alerts** in the full edition. Android blocks both permissions for apps installed from an APK. To allow them:

1. Close the message.
2. Open the phone's **Settings > Apps > Spend Guard**.
3. Tap the three dots at the top right, then **Allow restricted settings**.
4. Go back and turn the permission on again.

The menu item only appears after Android has refused once.

</details>

## Your plan

The app has no budget of its own. Everything comes from your plan, which you can change in **Settings > Your plan**. The form and the JSON edit the same plan.

```mermaid
flowchart LR
    F[Form] <--> P[(Your plan)]
    J[JSON] <--> P
    P --> T[Limits and rings]
    P --> X[Fixed payments and EMIs]
    P --> S[Savings]
```

<details open>
<summary><b>Smallest plan that works</b></summary>
<br>

Copy this and paste it into the app:

```json
{
  "monthly_breakdown": [
    {
      "month": "Jan 2027",
      "income": 50000,
      "expenses": { "rent": 12000, "living_essentials": 10000 }
    }
  ]
}
```

`living_essentials` is the month's spending limit. Any other name under `expenses` becomes a fixed payment. After the last month, its amounts repeat.

</details>

<details>
<summary><b>Add spending categories</b></summary>
<br>

Each category gets a ring. Keep each one inside a group.

```json
"adjusted_living_essentials": {
  "groceries": { "staples": 4000, "vegetables": 2000 },
  "commute": { "daily_transit": 1500 }
},
"alert_keywords": {
  "daily_transit": ["metro", "bus", "uber"]
}
```

`alert_keywords` is optional. It holds words in a shop's name that put a payment alert into that category.

</details>

<details>
<summary><b>Add an EMI</b></summary>
<br>

```json
"emis": [
  {
    "name": "Phone",
    "amount": 2694,
    "first_month": "Dec 2026",
    "instalments": 12,
    "due_day": 5,
    "auto_pay": "Auto debit"
  }
]
```

`first_month` is the month of the first instalment, even if it is before the plan starts. `due_day` and `auto_pay` are optional. With `auto_pay`, the app hides the Pay button so you don't pay twice.

</details>

<details>
<summary><b>Add insurance and a fund for it</b></summary>
<br>

See the full example in [`sample_plan.json`](app/src/main/assets/sample_plan.json), which explains each part.

</details>

> [!WARNING]
> Your real plan holds private details such as your salary. Don't commit it. Git ignores files named `my-plan*.json`.

## Privacy

- **No internet permission.** Android itself stops the app from going online, and [a test](app/src/test/java/app/spendguard/ScreensTest.kt) checks that it stays that way.
- **Pausing apps** (full edition) only sees which app was opened, not what is on the screen.
- **Payment alerts** (full edition) are read on the phone. The app keeps only what it recognises as a payment.
- **App lock** is optional. Turn it on in **Settings** to ask for your fingerprint or phone PIN when you come back, either right away or after a minute. It also blocks screenshots and hides your amounts in recent apps. Android does the check, so the app never sees your fingerprint or PIN.
- **You agree first** (full edition). Reading alerts and pausing apps do nothing until you tap **I agree**, and stop when you tap **Turn off**.
- **Your data** stays in the app's private storage. **Settings > Delete all my data** or uninstalling erases it.

Read the full [privacy notice](PRIVACY.md).

## Questions

<details>
<summary><b>Does the app move money?</b></summary>
<br>

No. It opens Google Pay with the details filled in. You check them and enter your PIN there.

</details>

<details>
<summary><b>What if Google Pay isn't installed?</b></summary>
<br>

The app opens another UPI app if you have one.

</details>

<details>
<summary><b>Can I back up my history?</b></summary>
<br>

**Settings > Export history** saves a CSV file to read or open in a spreadsheet. The app can't load it back.

</details>

<details>
<summary><b>What happens to my history if I rename a category?</b></summary>
<br>

Rename it in the form and its spending moves with it. If you rename it in the JSON, its past spending in the month shows under "Everything else".

</details>

## For developers

You need JDK 17 or later and Android SDK 36, with `sdk.dir` set in `local.properties`.

```bash
git clone https://github.com/swast735/android-expense-tracker-with-gpay-redirect.git
cd android-expense-tracker-with-gpay-redirect
./gradlew :app:testStandardDebugUnitTest :app:testFullDebugUnitTest    # run the tests
./gradlew :app:assembleRelease    # both editions, in app/build/outputs/apk
```

<details>
<summary><b>Signing with your own key</b></summary>
<br>

An update only installs over the existing app when it is signed with the same key. Put your key at `app/personal.keystore` and create `keystore.properties` in the project root:

```properties
storeFile=app/personal.keystore
storePassword=...
keyAlias=...
keyPassword=...
```

Git ignores both files, so keep your own backup. Without them, builds use your computer's debug key.

</details>

<details>
<summary><b>Where things are</b></summary>
<br>

Code for both editions is under [`app/src/main/java/app/spendguard`](app/src/main/java/app/spendguard):

| Folder | What it holds |
|---|---|
| [`model/`](app/src/main/java/app/spendguard/model) | The plan, the form's data and the budget rules |
| [`ui/`](app/src/main/java/app/spendguard/ui) | Screens, in Jetpack Compose |
| [`upi/`](app/src/main/java/app/spendguard/upi) | UPI links, QR codes and replies |
| [`capture/`](app/src/main/java/app/spendguard/capture) | Turns bank and UPI alerts into expenses |
| [`data/`](app/src/main/java/app/spendguard/data) | Storage |

Only the full edition has [`app/src/full`](app/src/full), which pauses apps and listens for payment alerts. [`app/src/standard`](app/src/standard) replaces that part of Settings.

</details>

The [Saira](https://github.com/Omnibus-Type/Saira) font is under the [SIL Open Font License](app/src/main/assets/saira_font_license.txt).
