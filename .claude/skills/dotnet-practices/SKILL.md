---
name: dotnet-practices
description: Conventions for Money Monkey's .NET 10 API and ledger engine (src/): minimal APIs with TypedResults, EF Core tenancy through query filters and PortfolioAccess, the Core engine's invariants, auth and rate-limit rules, market-data providers, Serilog, and how to test with the xunit v3 executables and Testcontainers. Use before adding or changing anything under src/ or tests/.
---

# .NET practices for this app

## Shape of the API

- Minimal APIs, one static class per area under `Endpoints/`, mapped on the `/api` group that already requires a
  session. Handlers are static methods returning `Results<Ok<T>, NotFound, ProblemHttpResult>` with
  `TypedResults`; errors through `Problems.BadRequest/Forbidden/Conflict/Unavailable` with a sentence a person can
  act on. DTOs are sealed records in `Endpoints/Contracts.cs`, mirrored in `web/src/app/core/models.ts`.
- Configuration through options classes bound from `appsettings.json` and environment variables
  (`Auth__*`, `Email__*`, `MarketData__*`); secrets never in appsettings. Read values that may change at runtime
  through `IOptionsMonitor<T>` (the allowed email list does).
- Style: file-scoped namespaces, primary constructors, `sealed` by default, `async` with a `CancellationToken`
  on every I/O path, XML summaries that say why rather than what, no regions.

## Data and tenancy

- EF Core 10 on PostgreSQL with snake_case names. Tenancy lives in global query filters on `FolioDbContext`:
  portfolios are mine or shared with me; securities are public, mine, or held in a portfolio shared with me.
  User-facing reads never bypass them (`IgnoreQueryFilters` is for migrations and admin-only code).
- Authorization beyond visibility goes through `PortfolioAccess` (`IsOwner`, `CanEditAsync`): owners rename,
  share and delete; "can edit" shares record transactions and cash; everything else is view-only and answers 403.
- Writes to a portfolio go through `TransactionWriter`, which replays the whole ledger
  (`PortfolioLedger.Replay`) and refuses a change that would sell more than is held, with the reason.
- Two engines, picked by `Database:Provider` in `Data/DatabaseSetup.cs`: PostgreSQL (the default) as
  `FolioDbContext`, SQLite as `SqliteFolioDbContext`, a subclass that exists because EF Core keeps one set of
  migrations per context type. Code asks for `FolioDbContext` and gets whichever was registered. Keep queries to
  what both translate: no provider functions such as `EF.Functions.ILike`. SQLite has no native `decimal` or
  `DateTimeOffset`: both are text there (the latter converted to UTC so it compares and sorts), and EF Core may
  refuse a query that sorts or computes on a decimal column in SQL, so run the API tests on SQLite for any new
  query. SQLite enforces neither column lengths nor the ten decimal places, so validate in code, not by the database.
- Migrations, applied at start-up, are added to both sets:
  `dotnet ef migrations add <Name> --project src/Folio.Api --context FolioDbContext --output-dir Data/Migrations`,
  then with `$env:Database__Provider='Sqlite'` the same with `--context SqliteFolioDbContext --output-dir
  Data/Migrations/Sqlite`. `dotnet ef migrations has-pending-model-changes --context <either>` confirms a set is
  current. Identity tables keep their PascalCase names (`"AspNetUsers"`, lower-case columns).
- SQL written by hand lives behind `IDatabaseDialect` (`PostgresDialect`, `SqliteDialect`): the price, rate and
  corporate-action upserts (`unnest ... ON CONFLICT` on PostgreSQL, multi-row `VALUES ... ON CONFLICT` on SQLite),
  the portfolio lock (`FOR UPDATE`; SQLite's single write lock, taken when a transaction begins, does the job
  there) and recognising a unique violation. A new engine-specific statement is a new member with both
  implementations and a test in `DatabaseDialectTests`.

## The engine (`src/Folio.Core`)

- No framework references. Money is `decimal`, dates are `DateOnly`, currencies go through `Currencies`.
  Cash is an entered balance per currency and date (`CashLedger`); trades, dividends and fees never change it.
  Closes are stored as traded, never split-adjusted; a recorded split restates them for the chart.
- Every behaviour change gets a test: `LedgerBuilder` in `tests/Folio.Core.Tests` for the engine, or an API test.

## Accounts and abuse controls

- Identity with passkeys (schema v3) and one-time email links (random, stored hashed, single use). The allowed
  email list is enforced in the cookie validator on every request, on every link request and on passkey sign-in;
  taking an address off the list signs it out at its next request.
- Rate-limit policies `email` and `verify` by client address; add `RequireRateLimiting` to any new endpoint that
  sends mail or could be brute-forced. The forgery guard refuses unsafe `/api` methods whose `Sec-Fetch-Site`
  isn't `same-origin`. Security headers and the content security policy are in `Program.cs`; `/scalar` and
  `/openapi` stay exempt.
- Behind the platform proxy (`Auth:BehindProxy=true`) the client address comes from forwarded headers; the proxy
  appends the real address, which the live check confirmed can't be spoofed.

## Market data

- Providers sit behind `IQuoteProvider`, `IFallbackQuoteProvider` and `IFxProvider`; `MarketDataErrors.IsTransient`
  decides what is retried. Quoted securities are shared by everyone; manually priced ones belong to an account.
  The daily refresh runs once per process after the Toronto close and catches up at start-up.

## Logging

- Serilog to console (and daily files locally). Mask addresses with `EmailMasking.Mask`; never log tokens,
  connection strings or request bodies. Client cancellations are 499 at Debug, not errors. EF logs one harmless
  error on a brand-new database while it checks the migrations table.

## Tests

- xunit v3 on Microsoft.Testing.Platform. Run the executables:
  `tests\Folio.Api.Tests\bin\Debug\net10.0\Folio.Api.Tests.exe -class Folio.Api.Tests.SharingApiTests` (or
  `dotnet run --project tests/Folio.Api.Tests`); `dotnet test` has reported zero tests with this SDK.
- The API suite runs on both engines: PostgreSQL by default, SQLite with `$env:FOLIO_TEST_DATABASE='sqlite'`
  (a throwaway file, no Docker needed); `coverage.ps1` does both and gates on the merged report. A test that only
  one engine can provoke says so with `Assert.SkipWhen(FolioApiFactory.UsesSqlite, reason)`; match SQL text with
  `CommandHook.Runs`, and open a second connection with `factory.NewDbContext()`, never with a provider's own types.
- `FolioApiFactory` starts PostgreSQL in Docker (or creates the SQLite file), replaces quotes, rates and mail with fakes, fixes the clock at
  `FolioApiFactory.Today`, signs clients in with `CreateSignedInClientAsync(email)`, and lets a test change
  configuration at runtime with `Settings.Set(...)`. `RestrictedFolioApiFactory` has an allowed list set.
- Name new tests `When<Condition>_Should<Outcome>`, assert on status codes and the problem text people see, and cover the
  refusal path as well as the happy path. New tests use xunit v3 + NSubstitute + Shouldly and pass
  `TestContext.Current.CancellationToken` wherever a token is taken.
- **Coverage is gated at 100 % lines and branches**: `.\coverage.ps1` (Docker running) builds, runs both suites under
  `dotnet-coverage` and fails below the threshold; `coverage\Cobertura.xml` shows the uncovered lines and branches per
  file. Only EF's generated migrations and source-generator output are excluded (`coverage.settings.xml`); code that
  cannot run is deleted, not excluded, and anything else needs `[ExcludeFromCodeCoverage(Justification = ...)]`.
  External services (Yahoo, Alpha Vantage, the FX source, SMTP) are always faked; helpers live in `ApiClient`,
  `ApiSeeding`, `TestSupport`, `TestHooks` and `IdentityScript`.
- Format and lint with `dotnet format Folio.slnx --verify-no-changes` (rules in the root `.editorconfig`: file-scoped
  namespaces, ordered usings, no stored procedures; CI runs it).
