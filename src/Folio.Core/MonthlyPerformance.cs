namespace Folio.Core;

/// <summary>How the money did in one calendar month, investments and cash together, in the display currency.</summary>
/// <param name="Month">The first day of the month.</param>
/// <param name="From">The first day counted: the month's first, or the day the records start in the first month.</param>
/// <param name="AsOf">The last day counted: the month's end, or today in the running month.</param>
/// <param name="NetInvested">Money put in, minus money taken out.</param>
/// <param name="Income">Dividends and interest recorded, less tax withheld and account fees.</param>
/// <param name="Return">Time-weighted return as a fraction; null when nothing was held.</param>
public sealed record MonthPerformance(
    DateOnly Month,
    DateOnly From,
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
/// Month-by-month performance of everything held. A cash balance is typed in rather than followed day by day (see
/// <see cref="CashLedger"/>), so nothing says where a change in it came from: it counts as money moved in or out,
/// never as a gain or a loss. Trades count as money moved too, and the two cancel out when cash paid for a purchase.
/// </summary>
public static class MonthlyPerformance
{
    /// <summary>One line per month from <see cref="Start"/> to <paramref name="to"/>, oldest first.</summary>
    public static IReadOnlyList<MonthPerformance> Build(
        IReadOnlyList<LedgerInput> portfolios, string displayCurrency, DateOnly to, IPriceSource prices, IFxSource fx)
    {
        if (Start(portfolios) is not { } first)
            return [];

        var replays = portfolios.Select(p => new Replay(p, displayCurrency, prices, fx)).ToList();
        var months = new List<MonthPerformance>();
        var from = first;
        decimal previous = 0, start = 0, invested = 0, income = 0;
        decimal? growth = null;

        for (var day = first; day <= to; day = day.AddDays(1))
        {
            var flows = replays.Select(r => r.Advance(day)).ToList();
            var value = flows.Sum(f => f.Value);
            var received = flows.Sum(f => f.Income);
            var (added, removed) = MoneyMoved(flows.Sum(f => f.Bought), flows.Sum(f => f.Sold), flows.Sum(f => f.CashChange));

            // Money put in works from the start of its day and money taken out until the end of its day, so there is
            // something to measure against on the first day of a holding and on its last. Income that went straight into
            // the balance was earned that day, so it was not at work from the start of it.
            var kept = Math.Max(Math.Min(received, added), 0m);
            if (previous + added - kept is > 0 and var atWork)
                growth = (growth ?? 1m) * (value + removed + received - kept) / atWork;

            invested += added - removed;
            income += received;
            previous = value;

            if (day == to || day.AddDays(1).Day == 1)
            {
                months.Add(new MonthPerformance(new DateOnly(day.Year, day.Month, 1), from, day, start, invested, income, value, growth - 1m));
                (from, start, invested, income, growth) = (day.AddDays(1), value, 0m, 0m, null);
            }
        }

        return months;
    }

    /// <summary>The return over all the months together; null when none of them has one.</summary>
    public static decimal? Compound(IEnumerable<MonthPerformance> months) =>
        months.Select(m => m.Return).OfType<decimal>().Aggregate((decimal?)null, (total, r) => ((total ?? 0m) + 1m) * (1m + r) - 1m);

    /// <summary>The day the first shares came in or the first cash balance was entered; null when there is neither.</summary>
    public static DateOnly? Start(IReadOnlyList<LedgerInput> portfolios) =>
        portfolios
            .SelectMany(p => p.Entries)
            .Where(e => e.Type is TransactionType.Buy or TransactionType.TransferIn)
            .Select(e => (DateOnly?)e.Date)
            .Concat(portfolios.Select(p => p.Cash.FirstDate))
            .Min();

    /// <summary>
    /// What came in from outside and what left in one day. Cash that went down paid for that day's purchases, and cash
    /// that went up took in that day's sales, as far as the amounts go; only the rest is money put in or taken out.
    /// </summary>
    private static (decimal Added, decimal Removed) MoneyMoved(decimal bought, decimal sold, decimal cashChange)
    {
        var fromCash = Math.Min(bought, Math.Max(-cashChange, 0m));
        var intoCash = Math.Min(sold, Math.Max(cashChange, 0m));
        return (bought - fromCash + Math.Max(cashChange, 0m) - intoCash, sold - intoCash + Math.Max(-cashChange, 0m) - fromCash);
    }

    private readonly record struct DayFlows(decimal Value, decimal Bought, decimal Sold, decimal Income, decimal CashChange);

    private sealed class Replay(LedgerInput input, string displayCurrency, IPriceSource prices, IFxSource fx)
    {
        private readonly LedgerEntry[] _entries = [.. LedgerOrder.Sort(input.Entries)];
        private readonly PortfolioLedger _ledger = new(input.BaseCurrency);
        private readonly Dictionary<string, decimal> _balances = new(StringComparer.Ordinal);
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
                else if (entry.Type is TransactionType.Dividend or TransactionType.Interest)
                    income += amount;
                else if (entry.Type == TransactionType.Fee)
                    income -= amount;
            }

            var rate = fx.GetRate(input.BaseCurrency, displayCurrency, day) ?? 1m;
            var value = PortfolioValuator.TotalValue(_ledger, day, prices, fx, input.Cash);
            return new DayFlows(value * rate, bought * rate, sold * rate, income * rate, CashChange(day) * rate);
        }

        /// <summary>How far the balances entered moved, at the day's rates, so a currency's own move stays a gain or a loss.</summary>
        private decimal CashChange(DateOnly day)
        {
            var change = 0m;
            foreach (var position in input.Cash.BalancesOn(day))
            {
                var moved = position.Balance - _balances.GetValueOrDefault(position.Currency);
                _balances[position.Currency] = position.Balance;
                change += moved * (fx.GetRate(position.Currency, input.BaseCurrency, day) ?? 1m);
            }

            return change;
        }

        private decimal HoldingsValue(DateOnly day) => PortfolioValuator.TotalValue(_ledger, day, prices, fx, CashLedger.Empty);
    }
}
