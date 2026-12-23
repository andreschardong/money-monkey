using Folio.Api.Data;
using Folio.Core;

namespace Folio.Api.Endpoints;

/// <param name="Country">ISO 3166-1 alpha-2, such as CA or US; null for none.</param>
/// <param name="Kind">Investment (the default) or RealEstate.</param>
public sealed record CreatePortfolioRequest(
    string Name, string BaseCurrency, string? Description, string? Country = null, PortfolioKind Kind = PortfolioKind.Investment);

public sealed record UpdatePortfolioRequest(
    string Name, string BaseCurrency, string? Description, string? Country = null, PortfolioKind Kind = PortfolioKind.Investment);

public sealed record PortfolioSummaryDto(
    Guid Id,
    string Name,
    string BaseCurrency,
    string? Description,
    decimal TotalValue,
    decimal HoldingsValue,
    decimal CashValue,
    decimal DayChange,
    decimal? DayChangePercent,
    decimal? TotalReturn,
    decimal? TotalReturnPercent,
    double? AnnualizedReturn,
    decimal NetContributions,
    int HoldingsCount,
    int TransactionsCount,
    DateOnly? PricesAsOf,
    DateOnly? FirstTransactionDate,
    string Access,
    string? OwnerEmail,
    int SharedWith,
    DateOnly? DayChangeDate,
    string? Country = null,
    PortfolioKind Kind = PortfolioKind.Investment);

public sealed record PortfolioDetailDto(
    PortfolioSummaryDto Summary,
    decimal CostBasis,
    decimal UnrealizedGain,
    decimal? UnrealizedGainPercent,
    decimal RealizedGain,
    decimal Dividends,
    decimal Interest,
    decimal Fees,
    decimal TaxWithheld,
    IReadOnlyList<HoldingDto> Holdings,
    IReadOnlyList<CashBalanceDto> Cash,
    IReadOnlyList<string> Warnings);

public sealed record HoldingDto(
    Guid SecurityId,
    string Symbol,
    string Name,
    string? Exchange,
    AssetType AssetType,
    string Currency,
    decimal Quantity,
    decimal AverageCost,
    decimal CostBasis,
    decimal? Price,
    DateOnly? PriceDate,
    decimal? PreviousClose,
    decimal? DayChangePercent,
    decimal MarketValue,
    decimal MarketValueLocal,
    decimal DayChange,
    decimal UnrealizedGain,
    decimal? UnrealizedGainPercent,
    decimal RealizedGain,
    decimal Dividends,
    decimal Weight,
    decimal FxRate,
    bool PriceMissing);

public sealed record CashBalanceDto(string Currency, decimal Balance, DateOnly AsOf, decimal FxRate, decimal Value);

/// <summary>One entered cash balance, as kept for history.</summary>
public sealed record CashEntryDto(string Currency, DateOnly Date, decimal Balance, string? Note);

public sealed record SetCashRequest(string Currency, decimal Balance, DateOnly? Date, string? Note);

public sealed record TransactionDto(
    Guid Id,
    TransactionType Type,
    DateOnly Date,
    Guid? SecurityId,
    string? Symbol,
    string? SecurityName,
    string Currency,
    decimal Quantity,
    decimal Price,
    decimal Amount,
    decimal Fee,
    decimal FxRate,
    decimal SplitFrom,
    decimal SplitTo,
    string? Note,
    decimal Total,
    DateTimeOffset CreatedAt);

/// <summary>
/// A transaction to record. Securities are given by <see cref="SecurityId"/> or by a quote <see cref="Symbol"/>;
/// <see cref="FxRate"/> is looked up for the trade date when omitted.
/// </summary>
public sealed record TransactionRequest(
    TransactionType Type,
    DateOnly Date,
    Guid? SecurityId = null,
    string? Symbol = null,
    string? Currency = null,
    decimal? Quantity = null,
    decimal? Price = null,
    decimal? Amount = null,
    decimal? Fee = null,
    decimal? FxRate = null,
    decimal? SplitFrom = null,
    decimal? SplitTo = null,
    string? Note = null);

public sealed record HistoryPointDto(DateOnly Date, decimal Value, decimal NetContributions);

public sealed record HistoryDto(string Currency, string Range, IReadOnlyList<HistoryPointDto> Points);

/// <summary>
/// What investments and cash did in one month. <c>From</c> and <c>AsOf</c> are the first and last days counted: the
/// records may start partway through the first month, and the running one ends today. <c>NetInvested</c> is money put
/// in less money taken out.
/// </summary>
public sealed record MonthPerformanceDto(
    DateOnly Month,
    DateOnly From,
    DateOnly AsOf,
    decimal StartValue,
    decimal NetInvested,
    decimal Income,
    decimal EndValue,
    decimal Gain,
    decimal? GainPercent);

/// <summary>Months from the first purchase or cash balance to today, oldest first, and the return over all of them compounded.</summary>
public sealed record MonthlyPerformanceDto(string Currency, decimal? TotalPercent, IReadOnlyList<MonthPerformanceDto> Months);

public sealed record RealizedGainDto(
    Guid TransactionId,
    DateOnly Date,
    Guid SecurityId,
    string Symbol,
    string Name,
    decimal Quantity,
    string Currency,
    decimal ProceedsLocal,
    decimal CostLocal,
    decimal GainLocal,
    decimal Proceeds,
    decimal CostBasis,
    decimal Gain);

public sealed record IncomeYearDto(int Year, decimal Proceeds, decimal CostBasis, decimal Gain, decimal Dividends, decimal Interest, decimal TaxWithheld);

public sealed record RealizedReportDto(string Currency, IReadOnlyList<IncomeYearDto> Years, IReadOnlyList<RealizedGainDto> Sales);

public sealed record HoldingDetailDto(
    string BaseCurrency,
    SecurityDto Security,
    HoldingDto? Holding,
    decimal RealizedGain,
    decimal Dividends,
    IReadOnlyList<TransactionDto> Transactions);

public sealed record SuggestionDto(
    CorporateActionKind Kind,
    Guid SecurityId,
    string Symbol,
    string Name,
    DateOnly Date,
    string Currency,
    decimal? SplitFrom,
    decimal? SplitTo,
    decimal? PerShare,
    decimal? Quantity,
    decimal? Amount);

public sealed record DismissSuggestionRequest(Guid SecurityId, DateOnly Date, CorporateActionKind Kind);

public sealed record SecurityDto(
    Guid Id,
    string Symbol,
    string Name,
    string Currency,
    string? Exchange,
    AssetType AssetType,
    PriceSource PriceSource,
    decimal? LastPrice,
    DateOnly? LastPriceDate,
    decimal? PreviousClose,
    decimal? DayChangePercent,
    DateTimeOffset? LastRefreshAt,
    string? LastRefreshError,
    bool InUse);

public sealed record SymbolMatchDto(string Symbol, string Name, string? Exchange, AssetType AssetType, Guid? SecurityId);

public sealed record ResolveSecurityRequest(string Symbol, DateOnly? HistoryFrom);

public sealed record ManualSecurityRequest(string Symbol, string Name, string Currency, AssetType AssetType, decimal? Price, DateOnly? Date);

public sealed record ManualPriceRequest(DateOnly Date, decimal Close);

/// <summary>A property bought on <paramref name="PurchaseDate"/>; <paramref name="CurrentValue"/> is as of today.</summary>
public sealed record PropertyRequest(
    string Name,
    string? Description,
    DateOnly PurchaseDate,
    decimal PurchasePrice,
    decimal? ClosingCosts = null,
    decimal? CurrentValue = null);

public sealed record PricePointDto(DateOnly Date, decimal Close);

public sealed record ExportTransactionDto(
    DateOnly Date,
    TransactionType Type,
    string? Symbol,
    string? SecurityName,
    string? PriceSource,
    string Currency,
    decimal Quantity,
    decimal Price,
    decimal Amount,
    decimal Fee,
    decimal FxRate,
    decimal SplitFrom,
    decimal SplitTo,
    string? Note);

public sealed record ExportPortfolioDto(
    Guid Id,
    string Name,
    string BaseCurrency,
    string? Description,
    DateTimeOffset CreatedAt,
    IReadOnlyList<ExportTransactionDto> Transactions,
    IReadOnlyList<CashEntryDto> CashBalances,
    string? Country = null,
    PortfolioKind Kind = PortfolioKind.Investment);

/// <summary>
/// A manually priced security the transactions refer to (a property, a GIC, a private fund), with every price typed
/// for it. Without these a restore would carry each one at cost and lose its kind.
/// </summary>
public sealed record ExportSecurityDto(string Symbol, string Name, string Currency, AssetType AssetType, IReadOnlyList<PricePointDto> Prices);

/// <summary>Everything the account entered; what a restore or another tool would need.</summary>
/// <param name="ManualSecurities">Absent from files exported before 1.4.2; those restore manual securities as before.</param>
public sealed record ExportDto(
    DateTimeOffset ExportedAt,
    IReadOnlyList<ExportPortfolioDto> Portfolios,
    IReadOnlyList<ExportSecurityDto>? ManualSecurities = null);

public sealed record ImportResultDto(int Portfolios, int Transactions, int CashBalances, IReadOnlyList<string> Warnings);

public sealed record ShareDto(string Email, bool CanEdit, DateTimeOffset CreatedAt);

public sealed record ShareRequest(string Email, bool CanEdit);

/// <summary>A split (<see cref="Denominator"/> old shares became <see cref="Numerator"/>) or a dividend per share.</summary>
public sealed record CorporateActionDto(DateOnly Date, CorporateActionKind Kind, decimal Numerator, decimal Denominator, decimal Amount);

public sealed record PriceOnDto(Guid SecurityId, DateOnly RequestedDate, DateOnly? Date, decimal? Close);

public sealed record FxRateDto(string From, string To, decimal Rate);

public sealed record FxRatesDto(DateOnly Date, DateOnly? RatesDate, IReadOnlyList<FxRateDto> Rates);

public sealed record RefreshRunDto(
    long Id,
    DateTimeOffset StartedAt,
    DateTimeOffset? FinishedAt,
    string Trigger,
    RefreshStatus Status,
    int SecuritiesUpdated,
    int SecuritiesFailed,
    int FxRatesStored,
    string? Log);

public sealed record MarketStatusDto(
    bool Running,
    RefreshRunDto? LastRun,
    DateTimeOffset NextScheduledRun,
    bool SchedulerEnabled,
    DateOnly? FxAsOf,
    DateOnly? PricesAsOf,
    int SecuritiesTracked,
    int SecuritiesWithErrors,
    bool FallbackConfigured,
    DateOnly Today);

public sealed record OverviewPortfolioDto(
    Guid Id,
    string Name,
    string BaseCurrency,
    decimal Value,
    decimal ValueInDisplay,
    decimal DayChangeInDisplay,
    decimal? DayChangePercent,
    decimal? TotalReturnInDisplay,
    decimal? TotalReturnPercent,
    int HoldingsCount,
    string Access,
    string? OwnerEmail,
    string? Country = null,
    PortfolioKind Kind = PortfolioKind.Investment);

public sealed record AllocationDto(string Key, string Label, decimal Value, decimal Weight);

public sealed record MoverDto(Guid SecurityId, string Symbol, string Name, string Currency, decimal Price, decimal DayChangePercent);

public sealed record OverviewDto(
    string Currency,
    decimal TotalValue,
    decimal DayChange,
    decimal? DayChangePercent,
    decimal? TotalReturn,
    decimal? TotalReturnPercent,
    decimal NetContributions,
    decimal CashValue,
    DateOnly? PricesAsOf,
    IReadOnlyList<OverviewPortfolioDto> Portfolios,
    IReadOnlyList<AllocationDto> ByCurrency,
    IReadOnlyList<AllocationDto> ByAssetType,
    IReadOnlyList<AllocationDto> ByCountry,
    IReadOnlyList<MoverDto> Movers,
    IReadOnlyList<string> Warnings,
    DateOnly? DayChangeDate);

/// <summary>One portfolio's share of a consolidated holding (shares) or cash balance (amount).</summary>
public sealed record AssetSliceDto(Guid PortfolioId, string PortfolioName, decimal Quantity, decimal Value);

public sealed record AssetHoldingDto(
    Guid SecurityId,
    string Symbol,
    string Name,
    string? Exchange,
    AssetType AssetType,
    string Currency,
    decimal Quantity,
    decimal AverageCost,
    decimal CostBasis,
    decimal? Price,
    DateOnly? PriceDate,
    decimal? DayChangePercent,
    decimal MarketValue,
    decimal MarketValueLocal,
    decimal DayChange,
    decimal UnrealizedGain,
    decimal? UnrealizedGainPercent,
    decimal Weight,
    bool PriceMissing,
    IReadOnlyList<AssetSliceDto> Portfolios);

public sealed record AssetCashDto(string Currency, decimal Balance, decimal Value, decimal Weight, IReadOnlyList<AssetSliceDto> Portfolios);

/// <summary>Everything held across all portfolios, consolidated per security and per cash currency.</summary>
public sealed record AssetsDto(
    string Currency,
    int PortfolioCount,
    decimal TotalValue,
    decimal HoldingsValue,
    decimal CashValue,
    decimal DayChange,
    decimal? DayChangePercent,
    decimal CostBasis,
    decimal UnrealizedGain,
    decimal? UnrealizedGainPercent,
    DateOnly? PricesAsOf,
    IReadOnlyList<AssetHoldingDto> Holdings,
    IReadOnlyList<AssetCashDto> Cash,
    IReadOnlyList<string> Warnings,
    DateOnly? DayChangeDate);
