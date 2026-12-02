namespace Folio.Api.Data;

/// <summary>The database engines the app can keep its data in.</summary>
public enum DatabaseProvider
{
    /// <summary>A PostgreSQL server: the default, and what the cloud deployment uses.</summary>
    Postgres,

    /// <summary>One SQLite file on the machine's own disk: nothing else to install or run.</summary>
    Sqlite,
}

public static class DatabaseProviders
{
    /// <summary>The configuration key that picks the engine.</summary>
    public const string Setting = "Database:Provider";

    /// <summary>Reads <c>Database:Provider</c>; unset means PostgreSQL, so existing installations are unaffected.</summary>
    /// <exception cref="InvalidOperationException">The value names no supported engine.</exception>
    public static DatabaseProvider Parse(string? value) => value?.Trim().ToLowerInvariant() switch
    {
        null or "" or "postgres" or "postgresql" => DatabaseProvider.Postgres,
        "sqlite" => DatabaseProvider.Sqlite,
        _ => throw new InvalidOperationException($"{Setting} must be Postgres or Sqlite, not '{value}'."),
    };
}
