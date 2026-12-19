package vn.sothuchi.data

import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import vn.sothuchi.domain.TransactionSource

/**
 * Single source of the 3 seeded accounts (one per allowlisted source), applied both on the
 * fresh-install path ([callback]) and on the v1 -> v2 upgrade path ([MIGRATION_1_2_STATEMENTS]).
 */
object DatabaseSeed {
    val SEED_ACCOUNTS_SQL: List<String> = TransactionSource.entries.map { source ->
        "INSERT INTO accounts (id, sourceKey, openingBalanceVnd) " +
            "VALUES (${source.ordinal + 1}, '${source.storageKey}', 0)"
    }

    val callback: RoomDatabase.Callback = object : RoomDatabase.Callback() {
        override fun onCreate(db: SupportSQLiteDatabase) {
            super.onCreate(db)
            for (statement in SEED_ACCOUNTS_SQL) {
                db.execSQL(statement)
            }
        }
    }
}

/**
 * Explicit non-destructive v1 -> v2 migration. Statements match the generated v2
 * createAllTables DDL/indexes. Existing drafts become status 'DRAFT', note NULL. No table/row is
 * dropped or deleted.
 */
val MIGRATION_1_2_STATEMENTS: List<String> = buildList {
    add("ALTER TABLE drafts ADD COLUMN note TEXT")
    add("ALTER TABLE drafts ADD COLUMN status TEXT NOT NULL DEFAULT 'DRAFT'")
    add(
        "CREATE TABLE accounts (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
            "`sourceKey` TEXT NOT NULL, `openingBalanceVnd` INTEGER NOT NULL)",
    )
    add("CREATE UNIQUE INDEX `index_accounts_sourceKey` ON `accounts` (`sourceKey`)")
    addAll(DatabaseSeed.SEED_ACCOUNTS_SQL)
    add(
        "CREATE TABLE ledger_entries (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
            "`accountId` INTEGER NOT NULL, `amountVnd` INTEGER NOT NULL, " +
            "`direction` TEXT NOT NULL, `occurredAtEpochMs` INTEGER NOT NULL, " +
            "`note` TEXT, `draftId` INTEGER)",
    )
    add("CREATE UNIQUE INDEX `index_ledger_entries_draftId` ON `ledger_entries` (`draftId`)")
    add("CREATE INDEX `index_ledger_entries_accountId` ON `ledger_entries` (`accountId`)")
}

val MIGRATION_1_2: Migration = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        for (statement in MIGRATION_1_2_STATEMENTS) {
            db.execSQL(statement)
        }
    }
}

/**
 * Explicit non-destructive v2 -> v3 migration: adds the single nullable `category` column to
 * `ledger_entries`. Existing rows keep all values and get `category = NULL`.
 */
val MIGRATION_2_3_STATEMENTS: List<String> = listOf(
    "ALTER TABLE ledger_entries ADD COLUMN category TEXT",
)

val MIGRATION_2_3: Migration = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        for (statement in MIGRATION_2_3_STATEMENTS) {
            db.execSQL(statement)
        }
    }
}

/**
 * Explicit non-destructive v3 -> v4 migration: appends `kind` (default 'EXPENSE', then legacy
 * IN rows are backfilled to 'INCOME'), nullable `personId`/`transferId` with their indexes, and
 * creates the `persons` table with a unique normalized `name` index. Existing drafts/accounts
 * and ledger rows (category included) are preserved; no row is dropped or deleted.
 */
val MIGRATION_3_4_STATEMENTS: List<String> = listOf(
    "ALTER TABLE ledger_entries ADD COLUMN kind TEXT NOT NULL DEFAULT 'EXPENSE'",
    "UPDATE ledger_entries SET kind = 'INCOME' WHERE direction = 'IN'",
    "ALTER TABLE ledger_entries ADD COLUMN personId INTEGER",
    "ALTER TABLE ledger_entries ADD COLUMN transferId INTEGER",
    "CREATE INDEX `index_ledger_entries_personId` ON `ledger_entries` (`personId`)",
    "CREATE INDEX `index_ledger_entries_transferId` ON `ledger_entries` (`transferId`)",
    "CREATE TABLE `persons` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL)",
    "CREATE UNIQUE INDEX `index_persons_name` ON `persons` (`name`)",
)

val MIGRATION_3_4: Migration = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        for (statement in MIGRATION_3_4_STATEMENTS) {
            db.execSQL(statement)
        }
    }
}

/**
 * Registered migration chain in version order. There is no destructive fallback.
 */
val ALL_MIGRATIONS: Array<Migration> = arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
