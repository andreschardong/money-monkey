using Microsoft.Data.Sqlite;
using Microsoft.EntityFrameworkCore;

namespace Folio.Api.Data;

/// <summary>SQLite: batches are multi-row inserts, and the database's single write lock stands in for row locks.</summary>
public sealed class SqliteDialect(FolioDbContext db) : IDatabaseDialect
{
    /// <summary>SQLite refuses a statement with more than 32 766 parameters; larger batches are split to stay under it.</summary>
    internal const int MaxParametersPerStatement = 30_000;

    public Task UpsertPriceBarsAsync(IReadOnlyList<PriceBar> bars, CancellationToken ct = default) =>
        UpsertAsync(
            "INSERT INTO price_bars (security_id, date, close, source)",
            columns: 4,
            """
            ON CONFLICT (security_id, date) DO UPDATE
            SET close = excluded.close, source = excluded.source
            WHERE price_bars.close IS NOT excluded.close OR price_bars.source IS NOT excluded.source
            """,
            bars,
            bar => [bar.SecurityId, bar.Date, bar.Close, bar.Source.ToString()],
            ct);

    public Task UpsertCorporateActionsAsync(IReadOnlyList<CorporateAction> actions, CancellationToken ct = default) =>
        UpsertAsync(
            "INSERT INTO corporate_actions (security_id, date, kind, numerator, denominator, amount)",
            columns: 6,
            """
            ON CONFLICT (security_id, date, kind) DO UPDATE
            SET numerator = excluded.numerator, denominator = excluded.denominator, amount = excluded.amount
            """,
            actions,
            action => [action.SecurityId, action.Date, action.Kind.ToString(), action.Numerator, action.Denominator, action.Amount],
            ct);

    public Task<int> UpsertFxRatesAsync(IReadOnlyList<FxRate> rates, CancellationToken ct = default) =>
        UpsertAsync(
            "INSERT INTO fx_rates (currency, date, cad_per_unit, source)",
            columns: 4,
            """
            ON CONFLICT (currency, date) DO UPDATE
            SET cad_per_unit = excluded.cad_per_unit, source = excluded.source
            WHERE fx_rates.cad_per_unit IS NOT excluded.cad_per_unit
            """,
            rates,
            rate => [rate.Currency, rate.Date, rate.CadPerUnit, rate.Source],
            ct);

    /// <summary>
    /// Nothing to do. SQLite lets one transaction write at a time, and the transactions EF Core opens take that
    /// write lock as they begin (<c>BEGIN IMMEDIATE</c>), so the caller's transaction already keeps every other
    /// writer waiting until it ends.
    /// </summary>
    public Task LockPortfolioAsync(Guid portfolioId, CancellationToken ct = default) => Task.CompletedTask;

    public bool IsUniqueViolation(DbUpdateException exception) =>
        exception.InnerException is SqliteException { SqliteExtendedErrorCode: SQLitePCL.raw.SQLITE_CONSTRAINT_UNIQUE };

    /// <summary>
    /// Runs <paramref name="insert"/> with one <c>VALUES</c> row per item. The values go as parameters, typed by
    /// EF Core exactly as it stores those types itself (a decimal as text, for one), so a row written here and a
    /// row saved through the context read the same.
    /// </summary>
    /// <returns>How many rows were inserted or changed.</returns>
    private async Task<int> UpsertAsync<T>(
        string insert, int columns, string onConflict, IReadOnlyList<T> rows, Func<T, object[]> values, CancellationToken ct)
    {
        var changed = 0;
        foreach (var batch in rows.Chunk(MaxParametersPerStatement / columns))
        {
            var tuples = batch.Select((_, row) =>
                $"({string.Join(", ", Enumerable.Range(row * columns, columns).Select(index => $"{{{index}}}"))})");
            var sql = string.Join(' ', insert, "VALUES", string.Join(", ", tuples), onConflict);
            changed += await db.Database.ExecuteSqlRawAsync(sql, batch.SelectMany(values).ToArray(), ct);
        }

        return changed;
    }
}
