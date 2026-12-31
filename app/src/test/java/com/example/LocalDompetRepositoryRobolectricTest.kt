package com.example

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.AccountDoc
import com.example.data.InterestPeriod
import com.example.data.LocalDompetRepository
import com.example.data.RecurringDoc
import com.example.data.TransactionDoc
import com.example.data.local.DompetDatabase
import com.example.domain.DompetEngine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LocalDompetRepositoryRobolectricTest {

    private lateinit var db: DompetDatabase
    private lateinit var repo: LocalDompetRepository

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            DompetDatabase::class.java,
        ).allowMainThreadQueries().build()
        repo = LocalDompetRepository(db.dompetDao())
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun ensureInitializedSeedsSettingsSystemAndStarterCategories() = runTest {
        assertTrue(repo.ensureInitialized().isSuccess)
        val snap = repo.observeSnapshot().first()
        assertTrue(snap.settings.initialized)
        assertEquals(DompetEngine.SCHEMA_VERSION, snap.settings.schemaVersion)
        assertTrue(snap.categories.any { it.id == "sys-in-bunga-bank" && it.systemCategory })
        assertTrue(snap.categories.any { it.id == "c-gaji" && !it.systemCategory })
    }

    @Test
    fun accountInterestAccrualAndPayoutCommitAtomically() = runTest {
        repo.ensureInitialized()
        val acc = AccountDoc(
            id = "a-jago",
            type = "ewallet",
            name = "GoPay Tabungan",
            initialBalance = 1_000_000_000L,
            interestRate = 0.01,
            interestPeriod = InterestPeriod.DAILY_MONTHLY_28.wireValue,
            accruedInterest = 0L,
            taxWithheld = true,
            lastAdminMonth = "2026-12",
            lastInterestMonth = "2026-11",
            lastInterestDate = "2026-12-26",
        )
        val accId = repo.saveAccount(acc, isNew = true).getOrThrow()

        assertTrue(
            repo.commitInterestAccrualStep(accId, "2026-12-27", 10_000L).isSuccess
        )
        val mid = repo.observeSnapshot().first().accounts.first { it.id == accId }
        assertEquals(10_000L, mid.accruedInterest)
        assertEquals("2026-12-27", mid.lastInterestDate)

        val payoutTx = TransactionDoc(
            id = "int-$accId-2026-12-28",
            type = "in",
            amount = 16_000L,
            categoryId = "sys-in-bunga-bank",
            accountId = accId,
            date = "2026-12-28",
            note = "Bunga cair tgl 28 2026-12 (stlh est. PPh 20%)",
            createdAtIso = "2026-12-28T00:00:00Z",
        )
        assertTrue(
            repo.commitInterestAccrualStep(accId, "2026-12-28", 0L, "2026-12", payoutTx).isSuccess
        )
        val after = repo.observeSnapshot().first()
        val afterAcc = after.accounts.first { it.id == accId }
        assertEquals(0L, afterAcc.accruedInterest)
        assertEquals("2026-12", afterAcc.lastInterestMonth)
        assertTrue(after.transactions.any { it.id == payoutTx.id && it.amount == 16_000L })
    }

    @Test
    fun installmentCommitUpdatesProgressAndDeactivatesWhenPaidOff() = runTest {
        repo.ensureInitialized()
        val accId = repo.saveAccount(
            AccountDoc(
                id = "a-bca",
                type = "bank",
                name = "BCA",
                initialBalance = 500_000_000L,
                lastAdminMonth = "2026-12",
                lastInterestMonth = "2026-12",
                lastInterestDate = "2026-12-30",
            ),
            isNew = true,
        ).getOrThrow()
        val rule = RecurringDoc(
            id = "r-1",
            txType = "out",
            amount = 50_000_000L,
            categoryId = "c-belanja",
            accountId = accId,
            note = "Cicilan HP",
            frequency = "monthly",
            nextDate = "2026-12-30",
            active = true,
            totalCount = 1L,
            completedCount = 0L,
        )
        assertTrue(repo.addRecurring(rule).isSuccess)
        val tx = TransactionDoc(
            id = "rec-r-1-2026-12-30",
            type = "out",
            amount = 50_000_000L,
            categoryId = "c-belanja",
            accountId = accId,
            date = "2026-12-30",
            note = "Cicilan HP (cicilan 1/1)",
            recurringId = "r-1",
            createdAtIso = "2026-12-30T00:00:00Z",
        )
        assertTrue(
            repo.commitRecurringStep("r-1", "2027-01-30", "2026-12-30", tx, 1L, false).isSuccess
        )
        val updated = repo.observeSnapshot().first().recurring.first { it.id == "r-1" }
        assertEquals(1L, updated.completedCount)
        assertFalse(updated.active)
    }

    @Test
    fun replaceAllFromBackupRestoresSenDataAtomically() = runTest {
        repo.ensureInitialized()
        val json = """
            {
              "schemaVersion": 3,
              "settings": { "allowNegative": true, "showDecimals": true },
              "categories": [{ "id": "c1", "name": "Bunga", "type": "in" }],
              "accounts": [
                {
                  "id": "a1",
                  "name": "OVO Nabung",
                  "type": "ewallet",
                  "initialBalance": 12500045,
                  "interest": 0.01,
                  "interestPeriod": "daily_monthly_28",
                  "accruedInterest": 350,
                  "taxWithheld": true
                }
              ],
              "transactions": [
                { "id": "t1", "type": "in", "amount": 500025, "categoryId": "c1", "accountId": "a1", "date": "2026-12-30" }
              ]
            }
        """.trimIndent()

        val payload = DompetEngine.parseAndMigrateBackupJson(json)
        assertTrue(repo.replaceAllFromBackup(payload).isSuccess)

        val snap = repo.observeSnapshot().first()
        assertTrue(snap.settings.allowNegative)
        assertTrue(snap.settings.showDecimals)
        assertEquals(1, snap.accounts.size)
        assertEquals(12_500_045L, snap.accounts[0].initialBalance)
        assertEquals(350L, snap.accounts[0].accruedInterest)
        assertTrue(snap.accounts[0].taxWithheld)
        assertEquals(1, snap.transactions.size)
        assertEquals(500_025L, snap.transactions[0].amount)
    }
}
