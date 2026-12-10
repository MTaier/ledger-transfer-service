package com.springboot.accounts_service.migration;

import com.springboot.accounts_service.TestcontainersConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.UncategorizedSQLException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// Estes testes não usam a entidade nem o repository: perguntam direto ao MySQL
// como a tabela ficou depois de TODAS as migrations (V1, V2, V3...).
// O MySQL descreve as próprias tabelas no schema INFORMATION_SCHEMA,
// que pode ser consultado com SELECT como qualquer outra tabela.
@Import(TestcontainersConfiguration.class)
@SpringBootTest
// Os testes que tentam inserir linhas rodam numa transacao desfeita no fim,
// para nao deixar usuarios ou contas para os outros testes.
@Transactional
class FlywayMigrationTest {

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("Flyway creates the accounts table")
    void accountsTableIsCreatedByFlyway() {
        Integer count = jdbcTemplate.queryForObject("""
            SELECT COUNT(*)
            FROM INFORMATION_SCHEMA.TABLES
            WHERE TABLE_SCHEMA = DATABASE()
            AND TABLE_NAME = 'accounts'
            """, Integer.class);

        assertThat(count).isEqualTo(1);
    }

    @Test
    @DisplayName("accounts.id is BIGINT AUTO_INCREMENT")
    void idShouldBeBigintAutoIncrement() {
        // INFORMATION_SCHEMA.COLUMNS tem uma linha por coluna de cada tabela.
        // TABLE_SCHEMA = DATABASE() limita ao banco atual: no Testcontainers ele se chama "test",
        // não "digital_account", e o MySQL tem outros schemas com tabelas próprias.
        String columnType = jdbcTemplate.queryForObject("""
                SELECT COLUMN_TYPE FROM INFORMATION_SCHEMA.COLUMNS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'accounts' AND COLUMN_NAME = 'id'
                """, String.class);

        // A coluna EXTRA guarda propriedades especiais, como "auto_increment".
        String extra = jdbcTemplate.queryForObject("""
                SELECT EXTRA FROM INFORMATION_SCHEMA.COLUMNS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'accounts' AND COLUMN_NAME = 'id'
                """, String.class);

        assertThat(columnType).isEqualTo("bigint");
        assertThat(extra).contains("auto_increment");
    }

    @Test
    @DisplayName("accounts.document has a unique index")
    void documentShouldHaveUniqueIndex() {
        // INFORMATION_SCHEMA.STATISTICS tem uma linha por coluna de cada índice.
        String indexedColumn = jdbcTemplate.queryForObject("""
                SELECT COLUMN_NAME FROM INFORMATION_SCHEMA.STATISTICS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'accounts' AND INDEX_NAME = 'uk_document'
                """, String.class);

        // NON_UNIQUE = 0 significa que o índice NÃO aceita valores repetidos, ou seja, é único.
        Integer nonUnique = jdbcTemplate.queryForObject("""
                SELECT NON_UNIQUE FROM INFORMATION_SCHEMA.STATISTICS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'accounts' AND INDEX_NAME = 'uk_document'
                """, Integer.class);

        assertThat(indexedColumn).isEqualTo("document");
        assertThat(nonUnique).isZero();
    }

    @Test
    @DisplayName("All accounts columns are NOT NULL")
    void allColumnsShouldBeNotNull() {
        // Busca todas as colunas que NÃO aceitam nulo (IS_NULLABLE = 'NO').
        List<String> notNullColumns = jdbcTemplate.queryForList("""
                SELECT COLUMN_NAME FROM INFORMATION_SCHEMA.COLUMNS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'accounts' AND IS_NULLABLE = 'NO'
                """, String.class);

        // containsExactlyInAnyOrder falha se alguma dessas colunas passar a aceitar nulo
        // ou se surgir outra coluna NOT NULL que não esteja na lista.
        assertThat(notNullColumns)
                .containsExactlyInAnyOrder("id", "owner_name", "account_type", "status", "created_at");
    }

    @Test
    @DisplayName("Flyway creates the transfers table")
    void transfersTableIsCreatedByFlyway() {
        Integer count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM transfers", Integer.class);

        assertThat(count).isZero();
    }

    @Test
    @DisplayName("transfers table has exactly the expected columns")
    void transfersTableHasExpectedColumns() {
        var columns = jdbcTemplate.queryForList(
                """
                SELECT column_name
                FROM information_schema.columns
                WHERE table_schema = DATABASE()
                    AND table_name = 'transfers'
                """,
                String.class
        );

        assertThat(columns).containsExactlyInAnyOrder(
               "id",
               "idempotency_key",
               "request_hash",
               "from_account_id",
               "to_account_id",
               "amount",
               "status",
               "created_at"
        );
    }

    @Test
    @DisplayName("transfers.idempotency_key has a unique index")
    void idempotencyKeyShouldHaveUniqueIndex() {
        String indexedColumn = jdbcTemplate.queryForObject("""
                SELECT COLUMN_NAME FROM INFORMATION_SCHEMA.STATISTICS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'transfers' AND INDEX_NAME = 'uk_idempotency_key'
                """, String.class);

        Integer nonUnique = jdbcTemplate.queryForObject("""
                SELECT NON_UNIQUE FROM INFORMATION_SCHEMA.STATISTICS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'transfers' AND INDEX_NAME = 'uk_idempotency_key'
                """, Integer.class);

        assertThat(indexedColumn).isEqualTo("idempotency_key");
        assertThat(nonUnique).isZero();
    }

    @Test
    @DisplayName("ledger_entries has a unique index on (transfer_id, direction)")
    void ledgerEntriesShouldHaveUniqueTransferIdAndDirectionIndex() {
        List<String> indexedColumns = jdbcTemplate.queryForList(
                """
                SELECT COLUMN_NAME
                FROM INFORMATION_SCHEMA.STATISTICS
                WHERE TABLE_SCHEMA = DATABASE()
                    AND TABLE_NAME = 'ledger_entries'
                    AND INDEX_NAME = 'uk_ledger_entries_transfer_direction'
                ORDER BY SEQ_IN_INDEX
                """,
                String.class
        );

        Integer nonUnique = jdbcTemplate.queryForObject(
                """
                SELECT NON_UNIQUE
                FROM INFORMATION_SCHEMA.STATISTICS
                WHERE TABLE_SCHEMA = DATABASE()
                    AND TABLE_NAME = 'ledger_entries'
                    AND INDEX_NAME = 'uk_ledger_entries_transfer_direction'
                LIMIT 1
                """,
                Integer.class
        );

        assertThat(indexedColumns)
                .containsExactly("transfer_id", "direction");

        assertThat(nonUnique).isZero();
    }

    @Test
    @DisplayName("ledger_entries has a CHECK constraint for positive amounts")
    void ledgerEntriesShouldHavePositiveAmountCheckConstraint() {
        List<String> constraints = jdbcTemplate.queryForList(
                """
                SELECT CONSTRAINT_NAME
                FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS
                WHERE TABLE_SCHEMA = DATABASE()
                    AND TABLE_NAME = 'ledger_entries'
                    AND CONSTRAINT_TYPE = 'CHECK'
                """,
                String.class
        );

        assertThat(constraints).contains("ck_ledger_entries_amount_positive");
    }

    @Test
    @DisplayName("All foreign keys of accounts, transfers and ledger_entries exist")
    void allForeignKeysShouldBeCreatedByFlyway() {
        List<String> foreignKeys = jdbcTemplate.queryForList(
                """
                SELECT CONSTRAINT_NAME
                FROM INFORMATION_SCHEMA.KEY_COLUMN_USAGE
                WHERE TABLE_SCHEMA = DATABASE()
                    AND REFERENCED_TABLE_NAME IS NOT NULL
                    AND CONSTRAINT_NAME IN (
                        'fk_accounts_user',
                        'fk_transfers_from_account',
                        'fk_transfers_to_account',
                        'fk_ledger_entries_transfer',
                        'fk_ledger_entries_account'
                    )
                """,
                String.class
        );

        assertThat(foreignKeys).containsExactlyInAnyOrder(
                "fk_accounts_user",
                "fk_transfers_from_account",
                "fk_transfers_to_account",
                "fk_ledger_entries_transfer",
                "fk_ledger_entries_account"
        );
    }

    @Test
    @DisplayName("accounts.account_type defaults to CUSTOMER")
    void shouldDefaultAccountTypeToCustomer() {
        String defaultValue = jdbcTemplate.queryForObject(
                """
                SELECT COLUMN_DEFAULT
                FROM INFORMATION_SCHEMA.COLUMNS
                WHERE TABLE_SCHEMA = DATABASE()
                    AND TABLE_NAME = 'accounts'
                    AND COLUMN_NAME = 'account_type'
                """,
                String.class
        );

        assertThat(defaultValue).isEqualTo("CUSTOMER");
    }

    @Test
    @DisplayName("The migration creates exactly one active CASH account")
    void shouldCreateExactlyOneActiveCashAccount() {
        Integer count = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM accounts
                WHERE account_type = 'CASH'
                    AND status = 'ACTIVE'
                """,
                Integer.class
        );

        assertThat(count).isEqualTo(1);
    }

    @Test
    @DisplayName("The database rejects a CUSTOMER account without a CPF")
    void shouldRejectCustomerAccountWithoutDocument() {
        assertThatThrownBy(() -> jdbcTemplate.update(
                """
                INSERT INTO accounts (user_id, owner_name, status, account_type)
                VALUES (?, 'Test Customer', 'ACTIVE', 'CUSTOMER')
                """,
                insertUser("no-document@test.com")
        )).isInstanceOf(UncategorizedSQLException.class)
                .hasMessageContaining("ck_accounts_customer_has_document");
    }

    @Test
    @DisplayName("The database rejects an account type other than CUSTOMER or CASH")
    void shouldRejectUnknownAccountType() {
        assertThatThrownBy(() -> jdbcTemplate.update(
                """
                INSERT INTO accounts (owner_name, status, account_type)
                VALUES ('Invalid Account', 'ACTIVE', 'UNKNOWN')
                """
        )).isInstanceOf(UncategorizedSQLException.class)
                .hasMessageContaining("Check constraint");

        // Desde a V8 um tipo desconhecido tambem viola a ck_accounts_owner, e o MySQL
        // pode citar qualquer uma das duas no erro. Por isso a regra do tipo e conferida aqui.
        String clause = jdbcTemplate.queryForObject("""
                SELECT CHECK_CLAUSE FROM INFORMATION_SCHEMA.CHECK_CONSTRAINTS
                WHERE CONSTRAINT_SCHEMA = DATABASE() AND CONSTRAINT_NAME = 'ck_accounts_type'
                """, String.class);

        assertThat(clause).contains("CUSTOMER").contains("CASH");
    }

    @Test
    @DisplayName("users table has exactly the expected columns, all NOT NULL")
    void usersTableHasExpectedColumns() {
        List<String> columns = jdbcTemplate.queryForList("""
                SELECT COLUMN_NAME FROM INFORMATION_SCHEMA.COLUMNS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'users'
                """, String.class);

        List<String> notNullColumns = jdbcTemplate.queryForList("""
                SELECT COLUMN_NAME FROM INFORMATION_SCHEMA.COLUMNS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'users' AND IS_NULLABLE = 'NO'
                """, String.class);

        assertThat(columns).containsExactlyInAnyOrder("id", "email", "hash_password", "created_at");
        assertThat(notNullColumns).containsExactlyInAnyOrder("id", "email", "hash_password", "created_at");
    }

    @Test
    @DisplayName("users.email has a unique index")
    void emailShouldHaveUniqueIndex() {
        String indexedColumn = jdbcTemplate.queryForObject("""
                SELECT COLUMN_NAME FROM INFORMATION_SCHEMA.STATISTICS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'users' AND INDEX_NAME = 'uk_users_email'
                """, String.class);

        Integer nonUnique = jdbcTemplate.queryForObject("""
                SELECT NON_UNIQUE FROM INFORMATION_SCHEMA.STATISTICS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'users' AND INDEX_NAME = 'uk_users_email'
                """, Integer.class);

        assertThat(indexedColumn).isEqualTo("email");
        assertThat(nonUnique).isZero();
    }

    @Test
    @DisplayName("accounts.user_id is a nullable BIGINT with a unique index")
    void userIdShouldBeNullableAndUnique() {
        String columnType = jdbcTemplate.queryForObject("""
                SELECT COLUMN_TYPE FROM INFORMATION_SCHEMA.COLUMNS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'accounts' AND COLUMN_NAME = 'user_id'
                """, String.class);

        String nullable = jdbcTemplate.queryForObject("""
                SELECT IS_NULLABLE FROM INFORMATION_SCHEMA.COLUMNS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'accounts' AND COLUMN_NAME = 'user_id'
                """, String.class);

        Integer nonUnique = jdbcTemplate.queryForObject("""
                SELECT NON_UNIQUE FROM INFORMATION_SCHEMA.STATISTICS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'accounts' AND INDEX_NAME = 'uk_accounts_user'
                """, Integer.class);

        // Nulo so para a conta caixa: a CHECK ck_accounts_owner garante o resto.
        assertThat(columnType).isEqualTo("bigint");
        assertThat(nullable).isEqualTo("YES");
        assertThat(nonUnique).isZero();
    }

    @Test
    @DisplayName("The CASH account created by the migration has no owner")
    void cashAccountShouldHaveNoOwner() {
        Integer cashWithOwner = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM accounts
                WHERE account_type = 'CASH' AND user_id IS NOT NULL
                """, Integer.class);

        assertThat(cashWithOwner).isZero();
    }

    @Test
    @DisplayName("The database rejects a CUSTOMER account without an owner")
    void shouldRejectCustomerAccountWithoutOwner() {
        assertThatThrownBy(() -> jdbcTemplate.update(
                """
                INSERT INTO accounts (owner_name, document, status, account_type)
                VALUES ('Test Customer', '88461276094', 'ACTIVE', 'CUSTOMER')
                """
        )).isInstanceOf(UncategorizedSQLException.class)
                .hasMessageContaining("ck_accounts_owner");
    }

    @Test
    @DisplayName("The database rejects a CASH account with an owner")
    void shouldRejectCashAccountWithOwner() {
        assertThatThrownBy(() -> jdbcTemplate.update(
                """
                INSERT INTO accounts (user_id, owner_name, status, account_type)
                VALUES (?, 'Second Cash', 'ACTIVE', 'CASH')
                """,
                insertUser("cash-owner@test.com")
        )).isInstanceOf(UncategorizedSQLException.class)
                .hasMessageContaining("ck_accounts_owner");
    }

    @Test
    @DisplayName("The database rejects an account whose owner does not exist")
    void shouldRejectAccountWithUnknownOwner() {
        assertThatThrownBy(() -> jdbcTemplate.update(
                """
                INSERT INTO accounts (user_id, owner_name, document, status, account_type)
                VALUES (999999, 'Test Customer', '88461276094', 'ACTIVE', 'CUSTOMER')
                """
        )).hasMessageContaining("fk_accounts_user");
    }

    @Test
    @DisplayName("The database rejects two users with the same email")
    void shouldRejectDuplicateEmail() {
        insertUser("same@test.com");

        assertThatThrownBy(() -> insertUser("same@test.com"))
                .hasMessageContaining("uk_users_email");
    }

    // Insere um usuario direto pelo SQL e devolve o id gerado.
    private Long insertUser(String email) {
        jdbcTemplate.update("INSERT INTO users (email, hash_password) VALUES (?, 'hash')", email);
        return jdbcTemplate.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
    }
}
