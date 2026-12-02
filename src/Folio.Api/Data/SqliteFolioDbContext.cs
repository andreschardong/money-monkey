using Folio.Api.Auth;
using Microsoft.EntityFrameworkCore;
using Microsoft.EntityFrameworkCore.Storage.ValueConversion;

namespace Folio.Api.Data;

/// <summary>
/// The same model on SQLite. It is a type of its own because EF Core finds a context's migrations by its type:
/// the ones in <c>Data/Migrations/Sqlite</c> belong to this class, the PostgreSQL ones to <see cref="FolioDbContext"/>.
/// </summary>
public sealed class SqliteFolioDbContext(DbContextOptions<SqliteFolioDbContext> options, ICurrentUser currentUser)
    : FolioDbContext(options, currentUser)
{
    protected override void ConfigureConventions(ModelConfigurationBuilder builder)
    {
        base.ConfigureConventions(builder);

        // SQLite has no date-and-time type, and EF Core cannot compare or sort a DateTimeOffset kept as text with
        // its offset. Every instant the app stores is UTC, so it is kept as a UTC date and time, which does sort.
        builder.Properties<DateTimeOffset>().HaveConversion<UtcInstantConverter>();
    }

    private sealed class UtcInstantConverter() : ValueConverter<DateTimeOffset, DateTime>(
        instant => instant.UtcDateTime,
        stored => new DateTimeOffset(DateTime.SpecifyKind(stored, DateTimeKind.Utc)));
}
