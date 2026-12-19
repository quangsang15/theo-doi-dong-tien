package vn.sothuchi.data

import androidx.sqlite.db.SupportSQLiteDatabase
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.sothuchi.domain.TransactionSource

class MigrationSqlTest {

    private fun recordingDatabase(executed: MutableList<String>): SupportSQLiteDatabase {
        return Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java),
        ) { _, method, args ->
            if (method.name == "execSQL" && args != null && args.isNotEmpty()) {
                executed.add(args[0] as String)
            }
            defaultValue(method.returnType)
        } as SupportSQLiteDatabase
    }

    private fun defaultValue(type: Class<*>): Any? = when (type) {
        Void.TYPE -> null
        java.lang.Boolean.TYPE -> false
        java.lang.Integer.TYPE -> 0
        java.lang.Long.TYPE -> 0L
        else -> null
    }

    @Test
    fun databaseVersionIsFourWithSequentialNonDestructiveMigrationChain() {
        assertEquals(4, DATABASE_VERSION)
        assertEquals(1, MIGRATION_1_2.startVersion)
        assertEquals(2, MIGRATION_1_2.endVersion)
        assertEquals(2, MIGRATION_2_3.startVersion)
        assertEquals(3, MIGRATION_2_3.endVersion)
        assertEquals(3, MIGRATION_3_4.startVersion)
        assertEquals(4, MIGRATION_3_4.endVersion)
        assertEquals(3, ALL_MIGRATIONS.size)
        assertEquals(1, ALL_MIGRATIONS[0].startVersion)
        assertEquals(2, ALL_MIGRATIONS[0].endVersion)
        assertEquals(2, ALL_MIGRATIONS[1].startVersion)
        assertEquals(3, ALL_MIGRATIONS[1].endVersion)
        assertEquals(3, ALL_MIGRATIONS[2].startVersion)
        assertEquals(4, ALL_MIGRATIONS[2].endVersion)
    }

    @Test
    fun migration2To3AddsOnlyNullableCategoryColumn() {
        assertEquals(
            listOf("ALTER TABLE ledger_entries ADD COLUMN category TEXT"),
            MIGRATION_2_3_STATEMENTS,
        )
        val executed = ArrayList<String>()
        MIGRATION_2_3.migrate(recordingDatabase(executed))
        assertEquals(MIGRATION_2_3_STATEMENTS, executed)
        for (statement in MIGRATION_2_3_STATEMENTS) {
            val upper = statement.uppercase()
            assertFalse(upper.contains("DROP "))
            assertFalse(upper.contains("DELETE "))
            assertFalse(upper.contains("TRUNCATE"))
            assertFalse(upper.contains("FALLBACK"))
            assertFalse(upper.contains("NOT NULL"))
            assertFalse(upper.contains("DEFAULT"))
        }
    }

    @Test
    fun migrationStatementsMatchV2SchemaRequirements() {
        val joined = MIGRATION_1_2_STATEMENTS.joinToString("\n")
        assertTrue(joined.contains("ALTER TABLE drafts ADD COLUMN note TEXT"))
        assertTrue(joined.contains("ALTER TABLE drafts ADD COLUMN status TEXT NOT NULL DEFAULT 'DRAFT'"))
        assertTrue(joined.contains("CREATE TABLE accounts"))
        assertTrue(joined.contains("CREATE TABLE ledger_entries"))
        assertTrue(joined.contains("CREATE UNIQUE INDEX `index_accounts_sourceKey` ON `accounts` (`sourceKey`)"))
        assertTrue(joined.contains("CREATE UNIQUE INDEX `index_ledger_entries_draftId` ON `ledger_entries` (`draftId`)"))
        assertTrue(joined.contains("CREATE INDEX `index_ledger_entries_accountId` ON `ledger_entries` (`accountId`)"))
        assertTrue(joined.contains("`openingBalanceVnd` INTEGER NOT NULL"))
        assertTrue(joined.contains("`draftId` INTEGER)"))
    }

    @Test
    fun migrationStatementsAreNonDestructive() {
        for (statement in MIGRATION_1_2_STATEMENTS) {
            val upper = statement.uppercase()
            assertFalse("destructive statement: $statement", upper.contains("DROP "))
            assertFalse("destructive statement: $statement", upper.contains("DELETE "))
            assertFalse("destructive statement: $statement", upper.contains("TRUNCATE"))
            assertFalse("destructive statement: $statement", upper.contains("FALLBACK"))
        }
    }

    @Test
    fun migration3To4AddsKindLinksIndexesAndPersonsNonDestructively() {
        assertEquals(
            listOf(
                "ALTER TABLE ledger_entries ADD COLUMN kind TEXT NOT NULL DEFAULT 'EXPENSE'",
                "UPDATE ledger_entries SET kind = 'INCOME' WHERE direction = 'IN'",
                "ALTER TABLE ledger_entries ADD COLUMN personId INTEGER",
                "ALTER TABLE ledger_entries ADD COLUMN transferId INTEGER",
                "CREATE INDEX `index_ledger_entries_personId` ON `ledger_entries` (`personId`)",
                "CREATE INDEX `index_ledger_entries_transferId` ON `ledger_entries` (`transferId`)",
                "CREATE TABLE `persons` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL)",
                "CREATE UNIQUE INDEX `index_persons_name` ON `persons` (`name`)",
            ),
            MIGRATION_3_4_STATEMENTS,
        )
        val executed = ArrayList<String>()
        MIGRATION_3_4.migrate(recordingDatabase(executed))
        assertEquals(MIGRATION_3_4_STATEMENTS, executed)
        for (statement in MIGRATION_3_4_STATEMENTS) {
            val upper = statement.uppercase()
            assertFalse("destructive statement: $statement", upper.contains("DROP "))
            assertFalse("destructive statement: $statement", upper.contains("DELETE "))
            assertFalse("destructive statement: $statement", upper.contains("TRUNCATE"))
            assertFalse("destructive statement: $statement", upper.contains("FALLBACK"))
        }
        val joined = MIGRATION_3_4_STATEMENTS.joinToString("\n")
        assertTrue(joined.contains("kind TEXT NOT NULL DEFAULT 'EXPENSE'"))
        assertTrue(joined.contains("UPDATE ledger_entries SET kind = 'INCOME' WHERE direction = 'IN'"))
        assertTrue(joined.contains("CREATE TABLE `persons`"))
        assertTrue(joined.contains("CREATE UNIQUE INDEX `index_persons_name`"))
    }

    @Test
    fun migrationExecutesAllStatementsInOrder() {
        val executed = ArrayList<String>()
        val db = recordingDatabase(executed)
        MIGRATION_1_2.migrate(db)
        assertEquals(MIGRATION_1_2_STATEMENTS, executed)
    }

    @Test
    fun seedHasExactlyThreeAccountsMatchingTransactionSources() {
        assertEquals(3, DatabaseSeed.SEED_ACCOUNTS_SQL.size)
        assertEquals(3, TransactionSource.entries.size)
        TransactionSource.entries.forEachIndexed { index, source ->
            val statement = DatabaseSeed.SEED_ACCOUNTS_SQL[index]
            assertTrue(statement.contains("accounts"))
            assertTrue(statement.contains("VALUES (${index + 1}, '${source.storageKey}', 0)"))
        }
        val keys = TransactionSource.entries.map { it.storageKey }
        assertEquals(listOf("VCB", "BIDV", "ZALOPAY"), keys)
    }

    @Test
    fun migrationIncludesSeedStatements() {
        for (seed in DatabaseSeed.SEED_ACCOUNTS_SQL) {
            assertTrue(MIGRATION_1_2_STATEMENTS.contains(seed))
        }
    }

    @Test
    fun freshInstallCallbackSeedsSameAccounts() {
        val executed = ArrayList<String>()
        val db = recordingDatabase(executed)
        DatabaseSeed.callback.onCreate(db)
        assertEquals(DatabaseSeed.SEED_ACCOUNTS_SQL, executed)
    }
}
