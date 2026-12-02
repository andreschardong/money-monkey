using Microsoft.EntityFrameworkCore;
using Npgsql;

namespace Folio.Api.Data;

/// <summary>PostgreSQL: whole batches travel as arrays in one statement, and a portfolio is locked by its row.</summary>
public sealed class PostgresDialect(FolioDbContext db) : IDatabaseDialect
{
    public async Task UpsertPriceBarsAsync(IReadOnlyList<PriceBar> bars, CancellationToken ct = default)
    {
        await db.Database.ExecuteSqlRawAsync(
            """
            INSERT INTO price_bars (security_id, date, close, source)
            SELECT t.security_id, t.date, t.close, t.source
            FROM unnest(@security_ids, @dates, @closes, @sources) AS t(security_id, date, close, source)
            ON CONFLICT (security_id, date) DO UPDATE
            SET close = EXCLUDED.close, source = EXCLUDED.source
            WHERE price_bars.close IS DISTINCT FROM EXCLUDED.close OR price_bars.source IS DISTINCT FROM EXCLUDED.source
            """,
            [
                new NpgsqlParameter("security_ids", bars.Select(b => b.SecurityId).ToArray()),
                new NpgsqlParameter("dates", bars.Select(b => b.Date).ToArray()),
                new NpgsqlParameter("closes", bars.Select(b => b.Close).ToArray()),
                new NpgsqlParameter("sources", bars.Select(b => b.Source.ToString()).ToArray()),
            ],
            ct);
    }

    public async Task UpsertCorporateActionsAsync(IReadOnlyList<CorporateAction> actions, CancellationToken ct = default)
    {
        await db.Database.ExecuteSqlRawAsync(
            """
            INSERT INTO corporate_actions (security_id, date, kind, numerator, denominator, amount)
            SELECT t.security_id, t.date, t.kind, t.numerator, t.denominator, t.amount
            FROM unnest(@security_ids, @dates, @kinds, @numerators, @denominators, @amounts)
                AS t(security_id, date, kind, numerator, denominator, amount)
            ON CONFLICT (security_id, date, kind) DO UPDATE
            SET numerator = EXCLUDED.numerator, denominator = EXCLUDED.denominator, amount = EXCLUDED.amount
            """,
            [
                new NpgsqlParameter("security_ids", actions.Select(a => a.SecurityId).ToArray()),
                new NpgsqlParameter("dates", actions.Select(a => a.Date).ToArray()),
                new NpgsqlParameter("kinds", actions.Select(a => a.Kind.ToString()).ToArray()),
                new NpgsqlParameter("numerators", actions.Select(a => a.Numerator).ToArray()),
                new NpgsqlParameter("denominators", actions.Select(a => a.Denominator).ToArray()),
                new NpgsqlParameter("amounts", actions.Select(a => a.Amount).ToArray()),
            ],
            ct);
    }

    public async Task<int> UpsertFxRatesAsync(IReadOnlyList<FxRate> rates, CancellationToken ct = default)
    {
        return await db.Database.ExecuteSqlRawAsync(
            """
            INSERT INTO fx_rates (currency, date, cad_per_unit, source)
            SELECT t.currency, t.date, t.rate, t.source
            FROM unnest(@currencies, @dates, @rates, @sources) AS t(currency, date, rate, source)
            ON CONFLICT (currency, date) DO UPDATE
            SET cad_per_unit = EXCLUDED.cad_per_unit, source = EXCLUDED.source
            WHERE fx_rates.cad_per_unit IS DISTINCT FROM EXCLUDED.cad_per_unit
            """,
            [
                new NpgsqlParameter("currencies", rates.Select(r => r.Currency).ToArray()),
                new NpgsqlParameter("dates", rates.Select(r => r.Date).ToArray()),
                new NpgsqlParameter("rates", rates.Select(r => r.CadPerUnit).ToArray()),
                new NpgsqlParameter("sources", rates.Select(r => r.Source).ToArray()),
            ],
            ct);
    }

    /// <summary>The portfolio's row lock: a second writer waits here until the first one commits.</summary>
    public async Task LockPortfolioAsync(Guid portfolioId, CancellationToken ct = default) =>
        await db.Database.ExecuteSqlAsync($"SELECT 1 FROM portfolios WHERE id = {portfolioId} FOR UPDATE", ct);

    public bool IsUniqueViolation(DbUpdateException exception) =>
        exception.InnerException is PostgresException { SqlState: PostgresErrorCodes.UniqueViolation };
}
