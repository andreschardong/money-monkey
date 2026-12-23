using Folio.Core;
using static Folio.Core.Tests.LedgerBuilder;

namespace Folio.Core.Tests;

public class MonthlyPerformanceTests
{
    private static readonly Guid Shop = Guid.NewGuid();

    private static PriceTable Prices(params (string Date, decimal Close)[] closes)
    {
        var table = new PriceTable();
        foreach (var (date, close) in closes)
            table.Add(Shop, D(date), close);
        return table;
    }

    private static IReadOnlyList<MonthPerformance> Build(LedgerBuilder ledger, string to, PriceTable prices, CashLedger? cash = null) =>
        MonthlyPerformance.Build([new LedgerInput("CAD", ledger.Entries, cash ?? CashLedger.Empty)], "CAD", D(to), prices, new FxTable());

    private static decimal Rounded(decimal? value) => Math.Round(value.ShouldNotBeNull(), 6);

    [Fact]
    public void WhenAHoldingMovesOverSeveralMonths_ShouldMeasureEachMonthFromTheOneBefore()
    {
        var b = new LedgerBuilder();
        b.Buy("2025-01-15", Shop, 10, 100m);

        var months = Build(b, "2025-03-10", Prices(("2025-01-15", 100m), ("2025-01-31", 110m), ("2025-02-28", 99m), ("2025-03-10", 108.9m)));

        months.Select(m => (m.Month, m.AsOf)).ShouldBe(
        [
            (D("2025-01-01"), D("2025-01-31")),
            (D("2025-02-01"), D("2025-02-28")),
            (D("2025-03-01"), D("2025-03-10")),
        ]);
        months.Select(m => (m.StartValue, m.NetInvested, m.EndValue, m.Gain)).ShouldBe(
            [(0m, 1_000m, 1_100m, 100m), (1_100m, 0m, 990m, -110m), (990m, 0m, 1_089m, 99m)]);
        months.Select(m => Rounded(m.Return)).ShouldBe([0.1m, -0.1m, 0.1m]);
        Rounded(MonthlyPerformance.Compound(months)).ShouldBe(0.089m);
    }

    [Fact]
    public void WhenMoreIsBoughtMidMonth_ShouldNotCountThePurchaseAsAGain()
    {
        var b = new LedgerBuilder();
        b.Buy("2025-01-02", Shop, 10, 100m);
        b.Buy("2025-02-10", Shop, 90, 100m);

        var february = Build(b, "2025-02-28", Prices(("2025-01-02", 100m), ("2025-02-20", 110m)))[1];

        (february.StartValue, february.NetInvested, february.EndValue, february.Gain).ShouldBe((1_000m, 9_000m, 11_000m, 1_000m));
        Rounded(february.Return).ShouldBe(0.1m);
    }

    [Fact]
    public void WhenEverythingIsSoldEarlyInTheMonth_ShouldReportTheReturnUntilTheSaleAndNothingAfter()
    {
        var b = new LedgerBuilder();
        b.Buy("2025-01-02", Shop, 10, 100m);
        b.Sell("2025-02-03", Shop, 10, 102m);

        var months = Build(b, "2025-03-31", Prices(("2025-01-02", 100m)));

        (months[1].NetInvested, months[1].EndValue, months[1].Gain).ShouldBe((-1_020m, 0m, 20m));
        Rounded(months[1].Return).ShouldBe(0.02m);
        (months[2].Gain, months[2].Return).ShouldBe((0m, null));
        Rounded(MonthlyPerformance.Compound(months)).ShouldBe(0.02m);
    }

    [Fact]
    public void WhenSharesAreTransferredIn_ShouldCountThemAtMarketValueRatherThanAtTheirOldCost()
    {
        var b = new LedgerBuilder();
        b.TransferIn("2025-01-10", Shop, 10, 20m);

        var january = Build(b, "2025-01-31", Prices(("2025-01-10", 100m), ("2025-01-31", 105m))).ShouldHaveSingleItem();

        (january.NetInvested, january.EndValue, january.Gain).ShouldBe((1_000m, 1_050m, 50m));
        Rounded(january.Return).ShouldBe(0.05m);
    }

    [Fact]
    public void WhenADividendIsPaid_ShouldCountWhatWasReceivedAfterTax()
    {
        var b = new LedgerBuilder();
        b.Buy("2025-01-02", Shop, 10, 100m);
        b.Dividend("2025-02-14", Shop, 20m, withheld: 3m);

        var february = Build(b, "2025-02-28", Prices(("2025-01-02", 100m)))[1];

        (february.Income, february.Gain).ShouldBe((17m, 17m));
        Rounded(february.Return).ShouldBe(0.017m);
    }

    [Fact]
    public void WhenCashAndDepositsAreRecorded_ShouldLeaveThemOut()
    {
        var b = new LedgerBuilder();
        b.Deposit("2025-01-02", 50_000m);
        b.Buy("2025-01-15", Shop, 10, 100m);

        var january = Build(b, "2025-01-31", Prices(("2025-01-15", 100m)), Cash(("CAD", "2025-01-20", 49_000m))).ShouldHaveSingleItem();

        (january.NetInvested, january.EndValue, january.Gain, january.Return).ShouldBe((1_000m, 1_000m, 0m, 0m));
    }

    [Fact]
    public void WhenAStockSplits_ShouldNotShowAGainOrALoss()
    {
        var b = new LedgerBuilder();
        b.Buy("2025-01-02", Shop, 10, 100m);
        b.Split("2025-02-10", Shop, 1, 10);

        var february = Build(b, "2025-02-28", Prices(("2025-01-02", 100m), ("2025-02-10", 10m)))[1];

        (february.EndValue, february.Gain, february.Return).ShouldBe((1_000m, 0m, 0m));
    }

    [Fact]
    public void WhenPortfoliosHaveOtherCurrencies_ShouldCountTheCurrencyMove()
    {
        var usd = new LedgerBuilder();
        usd.Buy("2025-01-02", Shop, 10, 100m, currency: "USD");
        var fx = new FxTable();
        fx.Add("USD", D("2025-01-02"), 1.40m);
        fx.Add("USD", D("2025-02-03"), 1.47m);

        var months = MonthlyPerformance.Build([new LedgerInput("USD", usd.Entries, CashLedger.Empty)], "CAD", D("2025-02-28"),
            Prices(("2025-01-02", 100m)), fx);

        months[0].EndValue.ShouldBe(1_400m);
        months[1].Gain.ShouldBe(70m);
        Rounded(months[1].Return).ShouldBe(0.05m);
    }

    [Fact]
    public void WhenAnExchangeRateIsMissing_ShouldCountOneToOne()
    {
        var usd = new LedgerBuilder();
        usd.Buy("2025-01-02", Shop, 10, 100m, currency: "USD");

        MonthlyPerformance.Build([new LedgerInput("USD", usd.Entries, CashLedger.Empty)], "CAD", D("2025-01-31"), Prices(("2025-01-02", 100m)), new FxTable())
            .ShouldHaveSingleItem().EndValue.ShouldBe(1_000m);
    }

    [Fact]
    public void WhenNothingWasEverBought_ShouldBeEmptyWithNoReturn()
    {
        var b = new LedgerBuilder();
        b.Deposit("2025-01-02", 1_000m);

        var months = Build(b, "2025-02-28", new PriceTable());

        months.ShouldBeEmpty();
        MonthlyPerformance.Compound(months).ShouldBeNull();
    }
}
