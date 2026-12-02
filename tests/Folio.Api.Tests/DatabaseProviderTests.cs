using Folio.Api.Data;
using Microsoft.Data.Sqlite;
using Microsoft.Extensions.Configuration;
using Microsoft.Extensions.DependencyInjection;

namespace Folio.Api.Tests;

public class DatabaseProviderTests
{
    private static IConfiguration Config(string? provider, string? sqliteFile = null) =>
        new ConfigurationBuilder().AddInMemoryCollection(new Dictionary<string, string?>
        {
            [DatabaseProviders.Setting] = provider,
            ["Database:SqliteFile"] = sqliteFile,
            ["ConnectionStrings:Folio"] = "Host=local;Database=folio",
        }).Build();

    [Theory]
    [InlineData(null)]
    [InlineData("")]
    [InlineData("   ")]
    [InlineData("Postgres")]
    [InlineData("postgresql")]
    [InlineData(" POSTGRES ")]
    public void WhenTheProviderIsUnsetOrPostgres_ShouldChoosePostgres(string? value) =>
        DatabaseProviders.Parse(value).ShouldBe(DatabaseProvider.Postgres);

    [Theory]
    [InlineData("Sqlite")]
    [InlineData("sqlite")]
    [InlineData(" SQLITE ")]
    public void WhenTheProviderIsSqlite_ShouldChooseSqlite(string value) =>
        DatabaseProviders.Parse(value).ShouldBe(DatabaseProvider.Sqlite);

    [Fact]
    public void WhenTheProviderIsUnknown_ShouldRefuseAndNameTheChoices()
    {
        var ex = Should.Throw<InvalidOperationException>(() => DatabaseProviders.Parse("MySql"));

        ex.Message.ShouldBe("Database:Provider must be Postgres or Sqlite, not 'MySql'.");
    }

    [Theory]
    [InlineData(null)]
    [InlineData("  ")]
    public void WhenNoSqliteFileIsSet_ShouldUseTheDefaultUnderTheWorkingDirectory(string? configured) =>
        DatabaseSetup.SqliteFile(configured).ShouldBe(Path.GetFullPath(DatabaseSetup.DefaultSqliteFile));

    [Fact]
    public void WhenASqliteFileIsSet_ShouldUseItsFullPath()
    {
        var file = Path.Combine(Path.GetTempPath(), "folio-tests", "somewhere", "portfolio.db");

        DatabaseSetup.SqliteFile($"  {file} ").ShouldBe(file);
    }

    [Fact]
    public void WhenTheSqliteFolderIsMissing_ShouldCreateItAndPointTheConnectionAtTheFile()
    {
        var folder = Path.Combine(Path.GetTempPath(), "folio-tests", Guid.NewGuid().ToString("N"), "nested");
        var file = Path.Combine(folder, "folio.db");
        try
        {
            var connectionString = DatabaseSetup.SqliteConnectionString(file);

            Directory.Exists(folder).ShouldBeTrue();
            new SqliteConnectionStringBuilder(connectionString).DataSource.ShouldBe(file);
        }
        finally
        {
            Directory.Delete(Path.GetDirectoryName(folder)!, recursive: true);
        }
    }

    [Fact]
    public void WhenTheProviderIsSqlite_ShouldRegisterTheSqliteContextAndDialect()
    {
        var folder = Path.Combine(Path.GetTempPath(), "folio-tests", Guid.NewGuid().ToString("N"));
        try
        {
            var services = new ServiceCollection().AddFolioDatabase(Config("Sqlite", Path.Combine(folder, "folio.db")));

            services.ShouldContain(d => d.ServiceType == typeof(FolioDbContext) && d.ImplementationType == typeof(SqliteFolioDbContext));
            services.ShouldContain(d => d.ServiceType == typeof(IDatabaseDialect) && d.ImplementationType == typeof(SqliteDialect));
        }
        finally
        {
            Directory.Delete(folder, recursive: true);
        }
    }

    [Fact]
    public void WhenNoProviderIsSet_ShouldRegisterThePostgresContextAndDialect()
    {
        var services = new ServiceCollection().AddFolioDatabase(Config(provider: null));

        services.ShouldContain(d => d.ServiceType == typeof(FolioDbContext) && d.ImplementationType == typeof(FolioDbContext));
        services.ShouldContain(d => d.ServiceType == typeof(IDatabaseDialect) && d.ImplementationType == typeof(PostgresDialect));
    }

    [Fact]
    public void WhenTheProviderIsUnknown_ShouldNotRegisterADatabase() =>
        Should.Throw<InvalidOperationException>(() => new ServiceCollection().AddFolioDatabase(Config("Oracle")));
}
