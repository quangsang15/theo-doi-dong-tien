package vn.sothuchi.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

const val DATABASE_VERSION = 4

@Database(
    entities = [DraftEntity::class, AccountEntity::class, LedgerEntryEntity::class, PersonEntity::class],
    version = DATABASE_VERSION,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun draftDao(): DraftDao

    abstract fun accountDao(): AccountDao

    abstract fun ledgerDao(): LedgerDao

    abstract fun personDao(): PersonDao

    companion object {
        const val DATABASE_NAME = "sothuchi.db"

        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, DATABASE_NAME)
                .addMigrations(*ALL_MIGRATIONS)
                .addCallback(DatabaseSeed.callback)
                .build()
    }
}
