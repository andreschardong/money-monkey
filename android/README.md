# Money Monkey for Android

A native Android client for the Money Monkey server, in Kotlin with Jetpack Compose. It signs in the same two ways
as the website (a one-time email link, or a passkey) and does what the website does, on the same API. Five tabs:

- **Overview:** the net worth in CAD, USD or EUR, with or without real estate, the day's move, total return and
  net deposits, the value chart (1M to All, or as a table of month ends), a line per portfolio, the splits by
  currency, asset type and country, and the day's movers. New portfolios are created here. **Monthly performance**,
  under the chart, shows what investments and cash did each month, with advice not to judge them by it; it needs server
  1.8.0 or newer to count cash (1.7 leaves it out).
- **Assets:** every holding and cash balance across the portfolios, with the portfolios each one sits in.
- **Quotes:** look a symbol up, then its price chart, the range's change, high and low, the recent closes, and
  its dividends and splits.
- **Prices:** when quotes and exchange rates were last refreshed, a button to refresh them now, the refresh log,
  the exchange rates, and the securities, with a price or value to update on the ones priced by hand.
- **Account:** show or hide gains and losses, passkeys, the JSON and CSV exports, importing an export, signing
  out here or everywhere.

A portfolio opens to its value and returns, its chart, and three tabs: holdings, transactions, and income and
gains by year. From there:

- **Transactions:** add, edit and delete buys, sells, dividends, interest, fees, deposits, withdrawals, transfers
  and splits. The form finds securities by name or symbol, fills in the day's close and exchange rate, and offers
  "Sell all". Dividends and splits the market reported are suggested, to record in two taps or dismiss.
- **Cash:** a balance per currency as of a date, with the earlier balances to remove.
- **A holding:** its position, its price chart with the buys and sells marked, and its own transactions.
- **Real estate:** a portfolio of properties, each with a purchase and a value you update.
- **Sharing:** give someone else's account the portfolio to view or to edit, and take it back.
- **The portfolio itself:** rename it, set its currency, description and country, or delete it.

A shared portfolio shows only what its owner allowed. Pull down on any screen to load it again; numbers more than
five minutes old, or older than the last thing you saved, reload when you come back to the screen. A **home-screen
widget** shows the net worth and the day's move, refreshed every half hour, and follows the "hide gains and
losses" preference like the rest of the app.

## Set-up

1. Install Android Studio and open the `android/` folder (not the repository root).
2. Create `android/local.properties` (it is not committed):

   ```properties
   sdk.dir=C\:\\Users\\you\\AppData\\Local\\Android\\Sdk
   moneymonkey.host=moneymonkey.example.com
   ```

   `moneymonkey.host` is the server the app talks to. Sign-in links to that host open the app, and its passkeys
   work in the app once the server trusts the app (next section).
3. Run the `app` configuration on an emulator or a phone (Android 9 or newer).

From a terminal: `.\gradlew.bat :app:assembleDebug` builds `app/build/outputs/apk/debug/app-debug.apk`, and
`.\gradlew.bat :app:testDebugUnitTest` runs the unit tests.

To try a debug build against an API running on the development machine instead (the emulator reaches it at
`10.0.2.2`), pass its address: `.\gradlew.bat :app:installDebug "-Pmoneymonkey.url=http://10.0.2.2:5099/"`.
Email links sign in there; passkeys need the real domain over HTTPS.

## Letting the server trust the app

Passkeys and sign-in links are tied to the server's domain. Android only lets an app use them when the domain says
so, in `https://<host>/.well-known/assetlinks.json`, which lists the app's package name and the SHA-256 fingerprint
of the certificate it is signed with. The server builds that file from one setting:

```text
FOLIO_ANDROID_APPS=com.andreschardong.moneymonkey=AA:BB:...:FF
```

(`Auth__AndroidApps` as the server reads it; several fingerprints comma-separated, for example debug and release.)

1. Find the fingerprint. Debug builds are signed with the debug key Android Studio creates on first build:

   ```powershell
   keytool -list -v -keystore $env:USERPROFILE\.android\debug.keystore -alias androiddebugkey -storepass android -keypass android
   ```

   Copy the `SHA256:` line.
2. Give it to the server. The local container reads `FOLIO_ANDROID_APPS` from `.env`. A server of your own reads
   `Auth__AndroidApps` from `/etc/folio/folio.env`, which a deploy never replaces: edit it there, then
   `sudo systemctl restart folio`. Either way `https://<host>/.well-known/assetlinks.json` should now list it.
3. On the phone or emulator, have Android check the links again:

   ```powershell
   adb shell pm verify-app-links --re-verify com.andreschardong.moneymonkey
   adb shell pm get-app-links com.andreschardong.moneymonkey
   ```

   The domain should show `verified`. From then on a sign-in link opens the app, and **Account → Add a passkey**
   creates a passkey that also works on the website (same domain).

Each computer has its own debug key, so a second development machine adds its fingerprint to the same setting.

## How it's built

| Part | Where |
| --- | --- |
| API client (OkHttp, kotlinx.serialization; amounts as `BigDecimal`) | `data/ApiClient.kt`, `data/Models.kt`, `data/Json.kt` |
| Session cookie kept across restarts | `data/SessionCookieJar.kt` |
| Email links and passkeys (Credential Manager) | `auth/AuthRepository.kt` |
| Object wiring | `AppContainer.kt` |
| Sign-in, Account, navigation (five tabs, and every other screen pushed on top) | `ui/signin`, `ui/account`, `ui/MoneyMonkeyRoot.kt` |
| Loading, failing and reloading, shared by the data screens | `ui/LoadingViewModel.kt`, `ui/components/LoadedBox.kt` |
| Overview, monthly performance, all assets, quotes, prices and rates | `ui/overview`, `ui/monthly`, `ui/assets`, `ui/quotes`, `ui/market` |
| One portfolio with its cash, property, sharing and details forms; one holding | `ui/portfolio`, `ui/holding` |
| The transaction form, the security search and the transaction list | `ui/transaction` |
| Charts drawn on a Compose canvas (no chart library) | `ui/components/Charts.kt`, `ValueChart.kt`, `PriceChart.kt`, `MonthlyChart.kt` |
| Figures, rows, form fields and their formatting | `ui/components`, `ui/Format.kt` |
| Home-screen widget (Glance), refreshed in the background (WorkManager) | `widget/` |

Each form is a screen of its own with a view model that validates, saves and reports back; the client counts what
it has written, and the data screens load again when that count has moved since they last read. The unit tests
run the view models against a local fake server (`app/src/test/.../ui/FakeServer.kt`).

The overview, the monthly performance and the portfolio screen have previews with made-up numbers. Android Studio shows them beside the
code, and a debug build can open one on a device without signing in:

```powershell
adb shell am start -n com.andreschardong.moneymonkey/androidx.compose.ui.tooling.PreviewActivity --es composable com.andreschardong.moneymonkey.ui.overview.OverviewScreenKt.OverviewPreview
```

The build uses AGP 9 with its built-in Kotlin support (no `org.jetbrains.kotlin.android` plugin), Kotlin 2.4,
Compose with Material 3, Glance for the widget, and Gradle 9.8 through the wrapper. Versions live in
`gradle/libs.versions.toml`.
