using System;
using Microsoft.EntityFrameworkCore.Migrations;

#nullable disable

namespace Folio.Api.Data.Migrations.Sqlite;

/// <inheritdoc />
public partial class Initial : Migration
{
    /// <inheritdoc />
    protected override void Up(MigrationBuilder migrationBuilder)
    {
        migrationBuilder.CreateTable(
            name: "AspNetRoles",
            columns: table => new
            {
                id = table.Column<string>(type: "TEXT", nullable: false),
                name = table.Column<string>(type: "TEXT", maxLength: 256, nullable: true),
                normalized_name = table.Column<string>(type: "TEXT", maxLength: 256, nullable: true),
                concurrency_stamp = table.Column<string>(type: "TEXT", nullable: true)
            },
            constraints: table =>
            {
                table.PrimaryKey("pk_asp_net_roles", x => x.id);
            });

        migrationBuilder.CreateTable(
            name: "AspNetUsers",
            columns: table => new
            {
                id = table.Column<string>(type: "TEXT", nullable: false),
                created_at = table.Column<DateTime>(type: "TEXT", nullable: false),
                hide_gains = table.Column<bool>(type: "INTEGER", nullable: false),
                user_name = table.Column<string>(type: "TEXT", maxLength: 256, nullable: true),
                normalized_user_name = table.Column<string>(type: "TEXT", maxLength: 256, nullable: true),
                email = table.Column<string>(type: "TEXT", maxLength: 256, nullable: true),
                normalized_email = table.Column<string>(type: "TEXT", maxLength: 256, nullable: true),
                email_confirmed = table.Column<bool>(type: "INTEGER", nullable: false),
                password_hash = table.Column<string>(type: "TEXT", nullable: true),
                security_stamp = table.Column<string>(type: "TEXT", nullable: true),
                concurrency_stamp = table.Column<string>(type: "TEXT", nullable: true),
                phone_number = table.Column<string>(type: "TEXT", maxLength: 256, nullable: true),
                phone_number_confirmed = table.Column<bool>(type: "INTEGER", nullable: false),
                two_factor_enabled = table.Column<bool>(type: "INTEGER", nullable: false),
                lockout_end = table.Column<DateTime>(type: "TEXT", nullable: true),
                lockout_enabled = table.Column<bool>(type: "INTEGER", nullable: false),
                access_failed_count = table.Column<int>(type: "INTEGER", nullable: false)
            },
            constraints: table =>
            {
                table.PrimaryKey("pk_asp_net_users", x => x.id);
            });

        migrationBuilder.CreateTable(
            name: "data_protection_keys",
            columns: table => new
            {
                id = table.Column<int>(type: "INTEGER", nullable: false)
                    .Annotation("Sqlite:Autoincrement", true),
                friendly_name = table.Column<string>(type: "TEXT", nullable: true),
                xml = table.Column<string>(type: "TEXT", nullable: true)
            },
            constraints: table =>
            {
                table.PrimaryKey("pk_data_protection_keys", x => x.id);
            });

        migrationBuilder.CreateTable(
            name: "fx_rates",
            columns: table => new
            {
                currency = table.Column<string>(type: "TEXT", maxLength: 3, nullable: false),
                date = table.Column<DateOnly>(type: "TEXT", nullable: false),
                cad_per_unit = table.Column<decimal>(type: "TEXT", precision: 28, scale: 10, nullable: false),
                source = table.Column<string>(type: "TEXT", maxLength: 20, nullable: false)
            },
            constraints: table =>
            {
                table.PrimaryKey("pk_fx_rates", x => new { x.currency, x.date });
            });

        migrationBuilder.CreateTable(
            name: "refresh_runs",
            columns: table => new
            {
                id = table.Column<long>(type: "INTEGER", nullable: false)
                    .Annotation("Sqlite:Autoincrement", true),
                started_at = table.Column<DateTime>(type: "TEXT", nullable: false),
                finished_at = table.Column<DateTime>(type: "TEXT", nullable: true),
                trigger = table.Column<string>(type: "TEXT", maxLength: 20, nullable: false),
                status = table.Column<string>(type: "TEXT", maxLength: 20, nullable: false),
                securities_updated = table.Column<int>(type: "INTEGER", nullable: false),
                securities_failed = table.Column<int>(type: "INTEGER", nullable: false),
                fx_rates_stored = table.Column<int>(type: "INTEGER", nullable: false),
                log = table.Column<string>(type: "TEXT", nullable: true)
            },
            constraints: table =>
            {
                table.PrimaryKey("pk_refresh_runs", x => x.id);
            });

        migrationBuilder.CreateTable(
            name: "AspNetRoleClaims",
            columns: table => new
            {
                id = table.Column<int>(type: "INTEGER", nullable: false)
                    .Annotation("Sqlite:Autoincrement", true),
                role_id = table.Column<string>(type: "TEXT", nullable: false),
                claim_type = table.Column<string>(type: "TEXT", nullable: true),
                claim_value = table.Column<string>(type: "TEXT", nullable: true)
            },
            constraints: table =>
            {
                table.PrimaryKey("pk_asp_net_role_claims", x => x.id);
                table.ForeignKey(
                    name: "fk_asp_net_role_claims_asp_net_roles_role_id",
                    column: x => x.role_id,
                    principalTable: "AspNetRoles",
                    principalColumn: "id",
                    onDelete: ReferentialAction.Cascade);
            });

        migrationBuilder.CreateTable(
            name: "AspNetUserClaims",
            columns: table => new
            {
                id = table.Column<int>(type: "INTEGER", nullable: false)
                    .Annotation("Sqlite:Autoincrement", true),
                user_id = table.Column<string>(type: "TEXT", nullable: false),
                claim_type = table.Column<string>(type: "TEXT", nullable: true),
                claim_value = table.Column<string>(type: "TEXT", nullable: true)
            },
            constraints: table =>
            {
                table.PrimaryKey("pk_asp_net_user_claims", x => x.id);
                table.ForeignKey(
                    name: "fk_asp_net_user_claims_asp_net_users_user_id",
                    column: x => x.user_id,
                    principalTable: "AspNetUsers",
                    principalColumn: "id",
                    onDelete: ReferentialAction.Cascade);
            });

        migrationBuilder.CreateTable(
            name: "AspNetUserLogins",
            columns: table => new
            {
                login_provider = table.Column<string>(type: "TEXT", maxLength: 128, nullable: false),
                provider_key = table.Column<string>(type: "TEXT", maxLength: 128, nullable: false),
                provider_display_name = table.Column<string>(type: "TEXT", nullable: true),
                user_id = table.Column<string>(type: "TEXT", nullable: false)
            },
            constraints: table =>
            {
                table.PrimaryKey("pk_asp_net_user_logins", x => new { x.login_provider, x.provider_key });
                table.ForeignKey(
                    name: "fk_asp_net_user_logins_asp_net_users_user_id",
                    column: x => x.user_id,
                    principalTable: "AspNetUsers",
                    principalColumn: "id",
                    onDelete: ReferentialAction.Cascade);
            });

        migrationBuilder.CreateTable(
            name: "AspNetUserPasskeys",
            columns: table => new
            {
                credential_id = table.Column<byte[]>(type: "BLOB", maxLength: 1024, nullable: false),
                user_id = table.Column<string>(type: "TEXT", nullable: false),
                data = table.Column<string>(type: "TEXT", nullable: false)
            },
            constraints: table =>
            {
                table.PrimaryKey("pk_asp_net_user_passkeys", x => x.credential_id);
                table.ForeignKey(
                    name: "fk_asp_net_user_passkeys_asp_net_users_user_id",
                    column: x => x.user_id,
                    principalTable: "AspNetUsers",
                    principalColumn: "id",
                    onDelete: ReferentialAction.Cascade);
            });

        migrationBuilder.CreateTable(
            name: "AspNetUserRoles",
            columns: table => new
            {
                user_id = table.Column<string>(type: "TEXT", nullable: false),
                role_id = table.Column<string>(type: "TEXT", nullable: false)
            },
            constraints: table =>
            {
                table.PrimaryKey("pk_asp_net_user_roles", x => new { x.user_id, x.role_id });
                table.ForeignKey(
                    name: "fk_asp_net_user_roles_asp_net_roles_role_id",
                    column: x => x.role_id,
                    principalTable: "AspNetRoles",
                    principalColumn: "id",
                    onDelete: ReferentialAction.Cascade);
                table.ForeignKey(
                    name: "fk_asp_net_user_roles_asp_net_users_user_id",
                    column: x => x.user_id,
                    principalTable: "AspNetUsers",
                    principalColumn: "id",
                    onDelete: ReferentialAction.Cascade);
            });

        migrationBuilder.CreateTable(
            name: "AspNetUserTokens",
            columns: table => new
            {
                user_id = table.Column<string>(type: "TEXT", nullable: false),
                login_provider = table.Column<string>(type: "TEXT", maxLength: 128, nullable: false),
                name = table.Column<string>(type: "TEXT", maxLength: 128, nullable: false),
                value = table.Column<string>(type: "TEXT", nullable: true)
            },
            constraints: table =>
            {
                table.PrimaryKey("pk_asp_net_user_tokens", x => new { x.user_id, x.login_provider, x.name });
                table.ForeignKey(
                    name: "fk_asp_net_user_tokens_asp_net_users_user_id",
                    column: x => x.user_id,
                    principalTable: "AspNetUsers",
                    principalColumn: "id",
                    onDelete: ReferentialAction.Cascade);
            });

        migrationBuilder.CreateTable(
            name: "email_links",
            columns: table => new
            {
                id = table.Column<Guid>(type: "TEXT", nullable: false),
                user_id = table.Column<string>(type: "TEXT", nullable: false),
                purpose = table.Column<string>(type: "TEXT", maxLength: 10, nullable: false),
                token_hash = table.Column<string>(type: "TEXT", maxLength: 64, nullable: false),
                created_at = table.Column<DateTime>(type: "TEXT", nullable: false),
                expires_at = table.Column<DateTime>(type: "TEXT", nullable: false),
                used_at = table.Column<DateTime>(type: "TEXT", nullable: true)
            },
            constraints: table =>
            {
                table.PrimaryKey("pk_email_links", x => x.id);
                table.ForeignKey(
                    name: "fk_email_links_asp_net_users_user_id",
                    column: x => x.user_id,
                    principalTable: "AspNetUsers",
                    principalColumn: "id",
                    onDelete: ReferentialAction.Cascade);
            });

        migrationBuilder.CreateTable(
            name: "portfolios",
            columns: table => new
            {
                id = table.Column<Guid>(type: "TEXT", nullable: false),
                owner_id = table.Column<string>(type: "TEXT", nullable: true),
                name = table.Column<string>(type: "TEXT", maxLength: 100, nullable: false),
                base_currency = table.Column<string>(type: "TEXT", maxLength: 3, nullable: false),
                description = table.Column<string>(type: "TEXT", maxLength: 500, nullable: true),
                country = table.Column<string>(type: "TEXT", maxLength: 2, nullable: true),
                kind = table.Column<string>(type: "TEXT", maxLength: 20, nullable: false, defaultValue: "Investment"),
                created_at = table.Column<DateTime>(type: "TEXT", nullable: false),
                updated_at = table.Column<DateTime>(type: "TEXT", nullable: false)
            },
            constraints: table =>
            {
                table.PrimaryKey("pk_portfolios", x => x.id);
                table.ForeignKey(
                    name: "fk_portfolios_asp_net_users_owner_id",
                    column: x => x.owner_id,
                    principalTable: "AspNetUsers",
                    principalColumn: "id",
                    onDelete: ReferentialAction.Cascade);
            });

        migrationBuilder.CreateTable(
            name: "securities",
            columns: table => new
            {
                id = table.Column<Guid>(type: "TEXT", nullable: false),
                owner_id = table.Column<string>(type: "TEXT", nullable: true),
                symbol = table.Column<string>(type: "TEXT", maxLength: 32, nullable: false),
                name = table.Column<string>(type: "TEXT", maxLength: 200, nullable: false),
                currency = table.Column<string>(type: "TEXT", maxLength: 3, nullable: false),
                exchange = table.Column<string>(type: "TEXT", maxLength: 40, nullable: true),
                asset_type = table.Column<string>(type: "TEXT", maxLength: 10, nullable: false),
                price_source = table.Column<string>(type: "TEXT", maxLength: 20, nullable: false),
                history_start = table.Column<DateOnly>(type: "TEXT", nullable: true),
                last_refresh_at = table.Column<DateTime>(type: "TEXT", nullable: true),
                last_refresh_error = table.Column<string>(type: "TEXT", maxLength: 500, nullable: true),
                created_at = table.Column<DateTime>(type: "TEXT", nullable: false)
            },
            constraints: table =>
            {
                table.PrimaryKey("pk_securities", x => x.id);
                table.ForeignKey(
                    name: "fk_securities_asp_net_users_owner_id",
                    column: x => x.owner_id,
                    principalTable: "AspNetUsers",
                    principalColumn: "id",
                    onDelete: ReferentialAction.Restrict);
            });

        migrationBuilder.CreateTable(
            name: "cash_balances",
            columns: table => new
            {
                portfolio_id = table.Column<Guid>(type: "TEXT", nullable: false),
                currency = table.Column<string>(type: "TEXT", maxLength: 3, nullable: false),
                date = table.Column<DateOnly>(type: "TEXT", nullable: false),
                balance = table.Column<decimal>(type: "TEXT", precision: 28, scale: 10, nullable: false),
                note = table.Column<string>(type: "TEXT", maxLength: 200, nullable: true),
                updated_at = table.Column<DateTime>(type: "TEXT", nullable: false)
            },
            constraints: table =>
            {
                table.PrimaryKey("pk_cash_balances", x => new { x.portfolio_id, x.currency, x.date });
                table.ForeignKey(
                    name: "fk_cash_balances_portfolios_portfolio_id",
                    column: x => x.portfolio_id,
                    principalTable: "portfolios",
                    principalColumn: "id",
                    onDelete: ReferentialAction.Cascade);
            });

        migrationBuilder.CreateTable(
            name: "portfolio_shares",
            columns: table => new
            {
                portfolio_id = table.Column<Guid>(type: "TEXT", nullable: false),
                user_id = table.Column<string>(type: "TEXT", nullable: false),
                can_edit = table.Column<bool>(type: "INTEGER", nullable: false),
                created_at = table.Column<DateTime>(type: "TEXT", nullable: false)
            },
            constraints: table =>
            {
                table.PrimaryKey("pk_portfolio_shares", x => new { x.portfolio_id, x.user_id });
                table.ForeignKey(
                    name: "fk_portfolio_shares_asp_net_users_user_id",
                    column: x => x.user_id,
                    principalTable: "AspNetUsers",
                    principalColumn: "id",
                    onDelete: ReferentialAction.Cascade);
                table.ForeignKey(
                    name: "fk_portfolio_shares_portfolios_portfolio_id",
                    column: x => x.portfolio_id,
                    principalTable: "portfolios",
                    principalColumn: "id",
                    onDelete: ReferentialAction.Cascade);
            });

        migrationBuilder.CreateTable(
            name: "corporate_actions",
            columns: table => new
            {
                security_id = table.Column<Guid>(type: "TEXT", nullable: false),
                date = table.Column<DateOnly>(type: "TEXT", nullable: false),
                kind = table.Column<string>(type: "TEXT", maxLength: 10, nullable: false),
                numerator = table.Column<decimal>(type: "TEXT", precision: 28, scale: 10, nullable: false),
                denominator = table.Column<decimal>(type: "TEXT", precision: 28, scale: 10, nullable: false),
                amount = table.Column<decimal>(type: "TEXT", precision: 28, scale: 10, nullable: false)
            },
            constraints: table =>
            {
                table.PrimaryKey("pk_corporate_actions", x => new { x.security_id, x.date, x.kind });
                table.ForeignKey(
                    name: "fk_corporate_actions_securities_security_id",
                    column: x => x.security_id,
                    principalTable: "securities",
                    principalColumn: "id",
                    onDelete: ReferentialAction.Cascade);
            });

        migrationBuilder.CreateTable(
            name: "dismissed_suggestions",
            columns: table => new
            {
                portfolio_id = table.Column<Guid>(type: "TEXT", nullable: false),
                security_id = table.Column<Guid>(type: "TEXT", nullable: false),
                date = table.Column<DateOnly>(type: "TEXT", nullable: false),
                kind = table.Column<string>(type: "TEXT", maxLength: 10, nullable: false),
                dismissed_at = table.Column<DateTime>(type: "TEXT", nullable: false)
            },
            constraints: table =>
            {
                table.PrimaryKey("pk_dismissed_suggestions", x => new { x.portfolio_id, x.security_id, x.date, x.kind });
                table.ForeignKey(
                    name: "fk_dismissed_suggestions_portfolios_portfolio_id",
                    column: x => x.portfolio_id,
                    principalTable: "portfolios",
                    principalColumn: "id",
                    onDelete: ReferentialAction.Cascade);
                table.ForeignKey(
                    name: "fk_dismissed_suggestions_securities_security_id",
                    column: x => x.security_id,
                    principalTable: "securities",
                    principalColumn: "id",
                    onDelete: ReferentialAction.Cascade);
            });

        migrationBuilder.CreateTable(
            name: "price_bars",
            columns: table => new
            {
                security_id = table.Column<Guid>(type: "TEXT", nullable: false),
                date = table.Column<DateOnly>(type: "TEXT", nullable: false),
                close = table.Column<decimal>(type: "TEXT", precision: 28, scale: 10, nullable: false),
                source = table.Column<string>(type: "TEXT", maxLength: 20, nullable: false)
            },
            constraints: table =>
            {
                table.PrimaryKey("pk_price_bars", x => new { x.security_id, x.date });
                table.ForeignKey(
                    name: "fk_price_bars_securities_security_id",
                    column: x => x.security_id,
                    principalTable: "securities",
                    principalColumn: "id",
                    onDelete: ReferentialAction.Cascade);
            });

        migrationBuilder.CreateTable(
            name: "transactions",
            columns: table => new
            {
                id = table.Column<Guid>(type: "TEXT", nullable: false),
                portfolio_id = table.Column<Guid>(type: "TEXT", nullable: false),
                type = table.Column<string>(type: "TEXT", maxLength: 20, nullable: false),
                date = table.Column<DateOnly>(type: "TEXT", nullable: false),
                sequence = table.Column<long>(type: "INTEGER", nullable: false),
                security_id = table.Column<Guid>(type: "TEXT", nullable: true),
                currency = table.Column<string>(type: "TEXT", maxLength: 3, nullable: false),
                quantity = table.Column<decimal>(type: "TEXT", precision: 28, scale: 10, nullable: false),
                price = table.Column<decimal>(type: "TEXT", precision: 28, scale: 10, nullable: false),
                amount = table.Column<decimal>(type: "TEXT", precision: 28, scale: 10, nullable: false),
                fee = table.Column<decimal>(type: "TEXT", precision: 28, scale: 10, nullable: false),
                fx_rate = table.Column<decimal>(type: "TEXT", precision: 28, scale: 10, nullable: false),
                split_from = table.Column<decimal>(type: "TEXT", precision: 28, scale: 10, nullable: false),
                split_to = table.Column<decimal>(type: "TEXT", precision: 28, scale: 10, nullable: false),
                note = table.Column<string>(type: "TEXT", maxLength: 500, nullable: true),
                created_at = table.Column<DateTime>(type: "TEXT", nullable: false),
                updated_at = table.Column<DateTime>(type: "TEXT", nullable: false)
            },
            constraints: table =>
            {
                table.PrimaryKey("pk_transactions", x => x.id);
                table.ForeignKey(
                    name: "fk_transactions_portfolios_portfolio_id",
                    column: x => x.portfolio_id,
                    principalTable: "portfolios",
                    principalColumn: "id",
                    onDelete: ReferentialAction.Cascade);
                table.ForeignKey(
                    name: "fk_transactions_securities_security_id",
                    column: x => x.security_id,
                    principalTable: "securities",
                    principalColumn: "id",
                    onDelete: ReferentialAction.Restrict);
            });

        migrationBuilder.CreateIndex(
            name: "ix_asp_net_role_claims_role_id",
            table: "AspNetRoleClaims",
            column: "role_id");

        migrationBuilder.CreateIndex(
            name: "RoleNameIndex",
            table: "AspNetRoles",
            column: "normalized_name",
            unique: true);

        migrationBuilder.CreateIndex(
            name: "ix_asp_net_user_claims_user_id",
            table: "AspNetUserClaims",
            column: "user_id");

        migrationBuilder.CreateIndex(
            name: "ix_asp_net_user_logins_user_id",
            table: "AspNetUserLogins",
            column: "user_id");

        migrationBuilder.CreateIndex(
            name: "ix_asp_net_user_passkeys_user_id",
            table: "AspNetUserPasskeys",
            column: "user_id");

        migrationBuilder.CreateIndex(
            name: "ix_asp_net_user_roles_role_id",
            table: "AspNetUserRoles",
            column: "role_id");

        migrationBuilder.CreateIndex(
            name: "EmailIndex",
            table: "AspNetUsers",
            column: "normalized_email");

        migrationBuilder.CreateIndex(
            name: "UserNameIndex",
            table: "AspNetUsers",
            column: "normalized_user_name",
            unique: true);

        migrationBuilder.CreateIndex(
            name: "ix_dismissed_suggestions_security_id",
            table: "dismissed_suggestions",
            column: "security_id");

        migrationBuilder.CreateIndex(
            name: "ix_email_links_token_hash",
            table: "email_links",
            column: "token_hash",
            unique: true);

        migrationBuilder.CreateIndex(
            name: "ix_email_links_user_id",
            table: "email_links",
            column: "user_id");

        migrationBuilder.CreateIndex(
            name: "ix_portfolio_shares_user_id",
            table: "portfolio_shares",
            column: "user_id");

        migrationBuilder.CreateIndex(
            name: "ix_portfolios_owner_id",
            table: "portfolios",
            column: "owner_id");

        migrationBuilder.CreateIndex(
            name: "ix_refresh_runs_started_at",
            table: "refresh_runs",
            column: "started_at");

        migrationBuilder.CreateIndex(
            name: "ix_securities_owner_id_symbol",
            table: "securities",
            columns: new[] { "owner_id", "symbol" },
            unique: true,
            filter: "owner_id IS NOT NULL");

        migrationBuilder.CreateIndex(
            name: "ix_securities_symbol",
            table: "securities",
            column: "symbol",
            unique: true,
            filter: "owner_id IS NULL");

        migrationBuilder.CreateIndex(
            name: "ix_transactions_portfolio_id_date",
            table: "transactions",
            columns: new[] { "portfolio_id", "date" });

        migrationBuilder.CreateIndex(
            name: "ix_transactions_portfolio_id_sequence",
            table: "transactions",
            columns: new[] { "portfolio_id", "sequence" },
            unique: true);

        migrationBuilder.CreateIndex(
            name: "ix_transactions_security_id",
            table: "transactions",
            column: "security_id");
    }

    /// <inheritdoc />
    protected override void Down(MigrationBuilder migrationBuilder)
    {
        migrationBuilder.DropTable(
            name: "AspNetRoleClaims");

        migrationBuilder.DropTable(
            name: "AspNetUserClaims");

        migrationBuilder.DropTable(
            name: "AspNetUserLogins");

        migrationBuilder.DropTable(
            name: "AspNetUserPasskeys");

        migrationBuilder.DropTable(
            name: "AspNetUserRoles");

        migrationBuilder.DropTable(
            name: "AspNetUserTokens");

        migrationBuilder.DropTable(
            name: "cash_balances");

        migrationBuilder.DropTable(
            name: "corporate_actions");

        migrationBuilder.DropTable(
            name: "data_protection_keys");

        migrationBuilder.DropTable(
            name: "dismissed_suggestions");

        migrationBuilder.DropTable(
            name: "email_links");

        migrationBuilder.DropTable(
            name: "fx_rates");

        migrationBuilder.DropTable(
            name: "portfolio_shares");

        migrationBuilder.DropTable(
            name: "price_bars");

        migrationBuilder.DropTable(
            name: "refresh_runs");

        migrationBuilder.DropTable(
            name: "transactions");

        migrationBuilder.DropTable(
            name: "AspNetRoles");

        migrationBuilder.DropTable(
            name: "portfolios");

        migrationBuilder.DropTable(
            name: "securities");

        migrationBuilder.DropTable(
            name: "AspNetUsers");
    }
}
