using Microsoft.Data.Sqlite;
using Microsoft.EntityFrameworkCore;
using Microsoft.EntityFrameworkCore.Diagnostics;

namespace Folio.Api.Data;

/// <summary>Registers the database: PostgreSQL unless <c>Database:Provider</c> says SQLite.</summary>
public static class DatabaseSetup
{
    /// <summary>Where the SQLite file goes when <c>Database:SqliteFile</c> is not set, relative to the working directory.</summary>
    public const string DefaultSqliteFile = "data/folio.db";

    public static IServiceCollection AddFolioDatabase(this IServiceCollection services, IConfiguration configuration)
    {
        if (DatabaseProviders.Parse(configuration[DatabaseProviders.Setting]) == DatabaseProvider.Sqlite)
        {
            var connectionString = SqliteConnectionString(SqliteFile(configuration["Database:SqliteFile"]));
            services.AddDbContext<FolioDbContext, SqliteFolioDbContext>(options => Shared(options.UseSqlite(connectionString)));
            services.AddScoped<IDatabaseDialect, SqliteDialect>();
        }
        else
        {
            services.AddDbContext<FolioDbContext>((provider, options) => Shared(options
                // DATABASE_URL (the form cloud hosts hand out) wins over the appsettings default when both are present.
                .UseNpgsql(DatabaseUrl.Resolve(provider.GetRequiredService<IConfiguration>()))));
            services.AddScoped<IDatabaseDialect, PostgresDialect>();
        }

        return services;
    }

    /// <summary>The full path of the SQLite file: <c>Database:SqliteFile</c>, or <see cref="DefaultSqliteFile"/> when that is not set.</summary>
    public static string SqliteFile(string? configured) =>
        Path.GetFullPath(string.IsNullOrWhiteSpace(configured) ? DefaultSqliteFile : configured.Trim());

    /// <summary>
    /// The connection to the SQLite file at <paramref name="path"/>, creating its folder when that is missing:
    /// SQLite creates the file itself but not the folders above it.
    /// </summary>
    public static string SqliteConnectionString(string path)
    {
        Directory.CreateDirectory(Path.GetDirectoryName(path)!);
        return new SqliteConnectionStringBuilder { DataSource = path }.ToString();
    }

    private static void Shared(DbContextOptionsBuilder options) => options
        .UseSnakeCaseNamingConvention()
        // Transactions and suggestions are reached through an already-checked portfolio, so the portfolio filter suffices.
        .ConfigureWarnings(w => w.Ignore(CoreEventId.PossibleIncorrectRequiredNavigationWithQueryFilterInteractionWarning));
}
