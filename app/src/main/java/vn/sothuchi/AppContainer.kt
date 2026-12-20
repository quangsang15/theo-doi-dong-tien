package vn.sothuchi

import android.content.Context
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.sync.Mutex
import vn.sothuchi.data.AccountDao
import vn.sothuchi.data.AppDatabase
import vn.sothuchi.data.DraftDao
import vn.sothuchi.data.DraftRepository
import vn.sothuchi.data.FileSnapshotStore
import vn.sothuchi.data.LedgerDao
import vn.sothuchi.data.LedgerReadRepository
import vn.sothuchi.data.PersonDao
import vn.sothuchi.data.RoomBackupStore
import vn.sothuchi.data.RoomDebtTransferStore
import vn.sothuchi.data.RoomLedgerStore
import vn.sothuchi.domain.BackupRepository
import vn.sothuchi.domain.BackupStore
import vn.sothuchi.domain.DebtTransferRepository
import vn.sothuchi.domain.DebtTransferStore
import vn.sothuchi.domain.LedgerRepository
import vn.sothuchi.domain.LedgerStore
import vn.sothuchi.domain.NotificationProcessor
import vn.sothuchi.domain.SnapshotStore
import vn.sothuchi.domain.parse.ParserRegistry

class AppContainer(context: Context) {
    val database: AppDatabase = AppDatabase.create(context)
    val draftDao: DraftDao = database.draftDao()
    val accountDao: AccountDao = database.accountDao()
    val ledgerDao: LedgerDao = database.ledgerDao()
    val personDao: PersonDao = database.personDao()
    val writeMutex: Mutex = Mutex()
    val draftRepository: DraftRepository = DraftRepository(draftDao, writeMutex)
    val ledgerStore: LedgerStore = RoomLedgerStore(database, draftDao, accountDao, ledgerDao)
    val ledgerRepository: LedgerRepository = LedgerRepository(ledgerStore)
    val debtTransferStore: DebtTransferStore =
        RoomDebtTransferStore(database, accountDao, draftDao, ledgerDao, personDao)
    val debtTransferRepository: DebtTransferRepository = DebtTransferRepository(debtTransferStore)
    val ledgerReadRepository: LedgerReadRepository =
        LedgerReadRepository(accountDao, ledgerDao, draftDao, personDao)
    val backupStore: BackupStore = RoomBackupStore(database, accountDao, draftDao, ledgerDao, personDao)
    val snapshotStore: SnapshotStore =
        FileSnapshotStore(File(context.applicationContext.filesDir, FileSnapshotStore.DIRECTORY_NAME))
    val backupRepository: BackupRepository =
        BackupRepository(backupStore, snapshotStore, { System.currentTimeMillis() }, writeMutex)
    val parserRegistry: ParserRegistry = ParserRegistry.default()
    val processor: NotificationProcessor = NotificationProcessor(parserRegistry)
    val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
}
