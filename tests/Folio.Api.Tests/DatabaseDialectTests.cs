using Folio.Api.Data;
using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.DependencyInjection;

namespace Folio.Api.Tests;

/// <summary>
/// The statements written separately for each database, run against whichever one this test run uses
/// (see <see cref="FolioApiFactory.UsesSqlite"/>): both have to behave the same.
/// </summary>
[Collection(FolioApiCollection.Name)]
public class DatabaseDialectTests(FolioApiFactory factory)
{
    private static readonly DateOnly Jan2 = new(2026, 1, 2);

    private static CancellationToken Ct => TestContext.Current.CancellationToken;

    private async Task<T> WithDialectAsync<T>(Func<IDatabaseDialect, Task<T>> work)
    {
        using var scope = factory.Services.CreateScope();
        return await work(scope.ServiceProvider.GetRequiredService<IDatabaseDialect>());
    }

    private Task WithDialectAsync(Func<IDatabaseDialect, Task> work) =>
        WithDialectAsync(async dialect =>
        {
            await work(dialect);
            return 0;
        });

    private static PriceBar Bar(Guid securityId, DateOnly date, decimal close, PriceSource source = PriceSource.Yahoo) =>
        new() { SecurityId = securityId, Date = date, Close = close, Source = source };

    [Fact]
    public async Task WhenBarsAreUpsertedAgain_ShouldAddTheNewOnesAndCorrectTheChangedOnes()
    {
        var security = await factory.SeedSecurityAsync();
        await WithDialectAsync(d => d.UpsertPriceBarsAsync([Bar(security.Id, Jan2, 10.25m), Bar(security.Id, Jan2.AddDays(1), 11m)], Ct));

        await WithDialectAsync(d => d.UpsertPriceBarsAsync(
            [Bar(security.Id, Jan2, 10.5m, PriceSource.Manual), Bar(security.Id, Jan2.AddDays(1), 11m), Bar(security.Id, Jan2.AddDays(2), 12.1234567891m)], Ct));

        var stored = await factory.WithDbAsync(db => db.PriceBars.Where(b => b.SecurityId == security.Id).OrderBy(b => b.Date).ToListAsync(Ct));
        stored.Select(b => (b.Date, b.Close, b.Source)).ShouldBe(
        [
            (Jan2, 10.5m, PriceSource.Manual),
            (Jan2.AddDays(1), 11m, PriceSource.Yahoo),
            (Jan2.AddDays(2), 12.1234567891m, PriceSource.Yahoo),
        ]);
    }

    [Fact]
    public async Task WhenABatchIsLargerThanOneStatementCanCarry_ShouldStoreEveryBar()
    {
        var security = await factory.SeedSecurityAsync();
        var first = new DateOnly(1990, 1, 1);
        // More rows than SQLite takes in one statement (four values each against its limit of 32 766 parameters).
        var bars = Enumerable.Range(0, 9_000).Select(day => Bar(security.Id, first.AddDays(day), 1m + day)).ToList();

        await WithDialectAsync(d => d.UpsertPriceBarsAsync(bars, Ct));

        var stored = await factory.WithDbAsync(db => db.PriceBars.Where(b => b.SecurityId == security.Id).ToListAsync(Ct));
        stored.Count.ShouldBe(9_000);
        stored.Single(b => b.Date == first.AddDays(8_999)).Close.ShouldBe(9_000m);
    }

    [Fact]
    public async Task WhenRatesAreUpsertedAgain_ShouldCountOnlyTheNewAndChangedOnes()
    {
        // A currency and years no other test uses, so nothing else sees these rates.
        const string currency = "ZZD";
        var day = new DateOnly(1985, 3, 4);
        FxRate Rate(int offset, decimal cadPerUnit) => new() { Currency = currency, Date = day.AddDays(offset), CadPerUnit = cadPerUnit, Source = "Test" };
        try
        {
            var added = await WithDialectAsync(d => d.UpsertFxRatesAsync([Rate(0, 1.25m), Rate(1, 1.26m)], Ct));
            var unchanged = await WithDialectAsync(d => d.UpsertFxRatesAsync([Rate(0, 1.25m), Rate(1, 1.26m)], Ct));
            var corrected = await WithDialectAsync(d => d.UpsertFxRatesAsync([Rate(0, 1.25m), Rate(1, 1.27m), Rate(2, 1.28m)], Ct));

            added.ShouldBe(2);
            unchanged.ShouldBe(0);
            corrected.ShouldBe(2);
            var stored = await factory.WithDbAsync(db => db.FxRates.Where(r => r.Currency == currency).OrderBy(r => r.Date).Select(r => r.CadPerUnit).ToListAsync(Ct));
            stored.ShouldBe([1.25m, 1.27m, 1.28m]);
        }
        finally
        {
            await factory.WithDbAsync(db => db.FxRates.Where(r => r.Currency == currency).ExecuteDeleteAsync(Ct));
        }
    }

    [Fact]
    public async Task WhenActionsAreUpsertedAgain_ShouldKeepOnePerDateAndKindWithTheLatestFigures()
    {
        var security = await factory.SeedSecurityAsync();
        CorporateAction Split(decimal numerator) => new() { SecurityId = security.Id, Date = Jan2, Kind = CorporateActionKind.Split, Numerator = numerator, Denominator = 1m };
        CorporateAction Dividend(decimal amount) => new() { SecurityId = security.Id, Date = Jan2, Kind = CorporateActionKind.Dividend, Amount = amount };
        await WithDialectAsync(d => d.UpsertCorporateActionsAsync([Split(2m), Dividend(0.5m)], Ct));

        await WithDialectAsync(d => d.UpsertCorporateActionsAsync([Split(3m), Dividend(0.75m)], Ct));

        var stored = await factory.WithDbAsync(db => db.CorporateActions.Where(a => a.SecurityId == security.Id).ToListAsync(Ct));
        stored.Count.ShouldBe(2);
        stored.Single(a => a.Kind == CorporateActionKind.Split).Numerator.ShouldBe(3m);
        stored.Single(a => a.Kind == CorporateActionKind.Dividend).Amount.ShouldBe(0.75m);
    }

    [Fact]
    public async Task WhenASaveBreaksAUniqueIndex_ShouldRecogniseItAsAUniqueViolation()
    {
        var existing = await factory.SeedSecurityAsync();
        await using var db = factory.NewDbContext();
        db.Securities.Add(new Security
        {
            Id = Guid.CreateVersion7(), Symbol = existing.Symbol, Name = "Same symbol", Currency = "CAD", CreatedAt = factory.Time.GetUtcNow(),
        });

        var failure = await Should.ThrowAsync<DbUpdateException>(() => db.SaveChangesAsync(Ct));

        (await WithDialectAsync(d => Task.FromResult(d.IsUniqueViolation(failure)))).ShouldBeTrue();
    }

    [Fact]
    public async Task WhenASaveFailsForAnotherReason_ShouldNotCallItAUniqueViolation()
    {
        await using var db = factory.NewDbContext();
        // No such security: the foreign key refuses the bar.
        db.PriceBars.Add(Bar(Guid.CreateVersion7(), Jan2, 1m));

        var refused = await Should.ThrowAsync<DbUpdateException>(() => db.SaveChangesAsync(Ct));

        (await WithDialectAsync(d => Task.FromResult(d.IsUniqueViolation(refused)))).ShouldBeFalse();
        (await WithDialectAsync(d => Task.FromResult(d.IsUniqueViolation(new DbUpdateException("Lost the connection."))))).ShouldBeFalse();
    }
}
