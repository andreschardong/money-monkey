namespace Folio.Core;

/// <summary>How the investments did in one calendar month, in the display currency.</summary>
/// <param name="Month">The first day of the month.</param>
/// <param name="AsOf">The last day counted: the month's end, or today in the running month.</param>
/// <param name="NetInvested">Buys and transfers in, minus sales.</param>
/// <param name="Income">Dividends received, after tax withheld.</param>
/// <param name="Return">Time-weighted return as a fraction; null when nothing was held.</param>
public sealed record MonthPerformance(
    DateOnly Month,
    DateOnly AsOf,
    decimal StartValue,
    decimal NetInvested,
    decimal Income,
    decimal EndValue,
    decimal? Return)
{
    public decimal Gain => EndValue - StartValue - NetInvested + Income;
}

/// <summary>
/// Month-by-month performance of what is invested. Cash is left out on purpose: its balance is typed in rather than
/// followed day by day (see <see cref="CashLedger"/>), so counting it would show a gain or a loss on every entry.
/// </summary>
public static class MonthlyPerformance
{
    /// <summary>One line per month from the first purchase to <paramref name="to"/>, oldest first.</summary>
    public static IReadOnlyList<MonthPerformance> Build(
        IReadOnlyList<LedgerInput> portfolios, string displayCurrency, DateOnly to, IPriceSource prices, IFxSource fx)
    {
        if (FirstPurchase(portfolios.SelectMany(p => p.Entries)) is not { } first)
            return [];

        var replays = portfolios.Select(p => new Replay(p, displayCurrency, prices, fx)).ToList();
        var months = new List<MonthPerformance>();
        decimal previous = 0, start = 0, invested = 0, income = 0;
        decimal? growth = null;

        for (var day = first; day <= to; day = day.AddDays(1))
        {
            var flows = replays.Select(r => r.Advance(day)).ToList();
            var value = flows.Sum(f => f.Value);
            var bought = flows.Sum(f => f.Bought);
            var sold = flows.Sum(f => f.Sold);
            var received = flows.Sum(f => f.Income);

            // Purchases work from the start of their day and sales until the end of theirs, so there is something to
            // measure against on the first day of a holding and on its last.
            if (previous + bought is > 0 and var atWork)
                growth = (growth ?? 1m) * (value + sold + received) / atWork;

            invested += bought - sold;
            income += received;
            previous = value;

            if (day == to || day.AddDays(1).Day == 1)
            {
                months.Add(new MonthPerformance(new DateOnly(day.Year, day.Month, 1), day, start, invested, income, value, growth - 1m));
                (start, invested, income, growth) = (value, 0m, 0m, null);
            }
        }

        return months;
    }

    /// <summary>The return over all the months together; null when none of them has one.</summary>
    public static decimal? Compound(IEnumerable<MonthPerformance> months) =>
        months.Select(m => m.Return).OfType<decimal>().Aggregate((decimal?)null, (total, r) => ((total ?? 0m) + 1m) * (1m + r) - 1m);

    /// <summary>The day the first shares came in, which is where performance starts; null when there never were any.</summary>
    public static DateOnly? FirstPurchase(IEnumerable<LedgerEntry> entries) =>
        entries.Where(e => e.Type is TransactionType.Buy or TransactionType.TransferIn).Select(e => (DateOnly?)e.Date).Min();

    private readonly record struct DayFlows(decimal Value, decimal Bought, decimal Sold, decimal Income);

    private sealed class Replay(LedgerInput input, string displayCurrency, IPriceSource prices, IFxSource fx)
    {
        private readonly LedgerEntry[] _entries = [.. LedgerOrder.Sort(input.Entries)];
        private readonly PortfolioLedger _ledger = new(input.BaseCurrency);
        private int _next;

        public DayFlows Advance(DateOnly day)
        {
            decimal bought = 0, sold = 0, income = 0;
            while (_next < _entries.Length && _entries[_next].Date <= day)
            {
                var entry = _entries[_next++];
                var amount = entry.Total * entry.FxRate;
                var before = entry.Type == TransactionType.TransferIn ? HoldingsValue(entry.Date) : 0m;
                _ledger.Apply(entry);

                // Shares transferred in arrive with whatever they had already gained, which is not this month's doing:
                // they count at their market value on the day, not at the book value they are recorded at.
                if (entry.Type == TransactionType.TransferIn)
                    bought += HoldingsValue(entry.Date) - before;
                else if (entry.Type == TransactionType.Buy)
                    bought += amount;
                else if (entry.Type == TransactionType.Sell)
                    sold += amount;
                else if (entry.Type == TransactionType.Dividend)
                    income += amount;
            }

            var rate = fx.GetRate(input.BaseCurrency, displayCurrency, day) ?? 1m;
            return new DayFlows(HoldingsValue(day) * rate, bought * rate, sold * rate, income * rate);
        }

        private decimal HoldingsValue(DateOnly day) => PortfolioValuator.TotalValue(_ledger, day, prices, fx, CashLedger.Empty);
    }
}
