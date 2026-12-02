using Microsoft.EntityFrameworkCore;

namespace Folio.Api.Data;

/// <summary>
/// The few statements PostgreSQL and SQLite spell differently. Everything else goes through EF Core and is the
/// same on both, so a feature that needs engine-specific SQL adds a member here and implements it twice.
/// </summary>
public interface IDatabaseDialect
{
    /// <summary>
    /// Inserts or corrects daily closes. An upsert (rather than read-then-insert) keeps a refresh and a transaction
    /// that loads the same history at the same moment from colliding on the primary key.
    /// </summary>
    /// <param name="bars">At most one bar per security and date.</param>
    Task UpsertPriceBarsAsync(IReadOnlyList<PriceBar> bars, CancellationToken ct = default);

    /// <summary>Inserts or corrects reported splits and dividends.</summary>
    /// <param name="actions">At most one action per security, date and kind.</param>
    Task UpsertCorporateActionsAsync(IReadOnlyList<CorporateAction> actions, CancellationToken ct = default);

    /// <summary>Inserts or corrects exchange rates.</summary>
    /// <param name="rates">At most one rate per currency and date.</param>
    /// <returns>How many rates were new or changed.</returns>
    Task<int> UpsertFxRatesAsync(IReadOnlyList<FxRate> rates, CancellationToken ct = default);

    /// <summary>
    /// Makes the current transaction the only one writing to the portfolio until it ends, so two writes to one
    /// portfolio replay and save one after the other. Call it inside a transaction, before reading the ledger.
    /// </summary>
    Task LockPortfolioAsync(Guid portfolioId, CancellationToken ct = default);

    /// <summary>Whether a failed save was refused by a unique index, i.e. someone else stored the same row first.</summary>
    bool IsUniqueViolation(DbUpdateException exception);
}
