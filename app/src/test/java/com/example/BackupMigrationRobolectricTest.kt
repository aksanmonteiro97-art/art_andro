package com.example

import com.example.domain.DompetEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BackupMigrationRobolectricTest {

    @Test
    fun parseBackupReportsSkippedCountsAndCapsSamples() {
        val json = """
            {
              "schemaVersion": 2,
              "categories": [
                { "id": "c1", "name": "Gaji", "type": "in" },
                { "id": "c1", "name": "Duplikat", "type": "in" },
                { "id": "c-bad", "name": "Aneh", "type": "invalid" }
              ],
              "accounts": [
                { "id": "a1", "name": "BCA", "type": "bank", "initialBalance": 100000 },
                { "id": "a1", "name": "Duplikat", "type": "cash", "initialBalance": 0 }
              ],
              "transactions": [
                { "id": "t1", "type": "in", "amount": 50000, "categoryId": "c1", "accountId": "a1", "date": "2026-12-30" },
                { "id": "t-dup", "type": "in", "amount": 10000, "categoryId": "c1", "accountId": "a1", "date": "2026-12-30" },
                { "id": "t-dup", "type": "in", "amount": 10000, "categoryId": "c1", "accountId": "a1", "date": "2026-12-30" },
                { "id": "t-dangling", "type": "in", "amount": 10000, "categoryId": "c-missing", "accountId": "a1", "date": "2026-12-30" },
                { "id": "t-type", "type": "bogus", "amount": 10000, "categoryId": "c1", "accountId": "a1", "date": "2026-12-30" }
              ],
              "recurring": [
                { "id": "r1", "txType": "out", "amount": 25000, "categoryId": "c-missing", "accountId": "a1", "frequency": "monthly", "nextDate": "2027-01-01" }
              ]
            }
        """.trimIndent()

        val payload = DompetEngine.parseAndMigrateBackupJson(json)
        assertEquals("v2", payload.migratedFrom)
        assertEquals(1, payload.accounts.size)
        assertEquals(100_000L * 100L, payload.accounts[0].initialBalance)
        assertEquals(2, payload.transactions.size)
        assertEquals(50_000L * 100L, payload.transactions[0].amount)
        assertEquals(0, payload.recurring.size)

        val skipped = payload.skippedSummary
        assertEquals(2, skipped.categories)
        assertEquals(1, skipped.accounts)
        assertEquals(3, skipped.transactions)
        assertEquals(1, skipped.recurring)
        assertEquals(7, skipped.total)
        assertTrue(skipped.samples.isNotEmpty())
        assertTrue(skipped.samples.size <= 4)
    }

    @Test
    fun parseBackupMigratesV1BalancesAccountingForTransferAndFee() {
        val v1Json = """
            {
              "schemaVersion": 1,
              "categories": [
                { "id": "c-in", "name": "Gaji", "type": "in" }
              ],
              "accounts": [
                { "id": "a1", "name": "BCA", "type": "bank", "balance": 895000 },
                { "id": "a2", "name": "Cash", "type": "cash", "balance": 600000 }
              ],
              "transactions": [
                { "id": "tx-trf", "type": "transfer", "amount": 100000, "fromAccountId": "a1", "toAccountId": "a2", "fee": 5000, "date": "2026-12-30" }
              ]
            }
        """.trimIndent()

        val payload = DompetEngine.parseAndMigrateBackupJson(v1Json)
        assertEquals("v1", payload.migratedFrom)
        assertEquals(0, payload.skippedSummary.total)

        val a1 = payload.accounts.first { it.id == "a1" }
        val a2 = payload.accounts.first { it.id == "a2" }
        assertEquals(1_000_000L * 100L, a1.initialBalance)
        assertEquals(500_000L * 100L, a2.initialBalance)

        val recomputed = DompetEngine.computeBalances(payload.accounts, payload.transactions)
        assertEquals(895_000L * 100L, recomputed["a1"])
        assertEquals(600_000L * 100L, recomputed["a2"])
    }

    @Test
    fun parseBackupPreservesShowDecimalsAndInstallmentProgress() {
        val json = """
            {
              "schemaVersion": 2,
              "settings": { "allowNegative": false, "showDecimals": true },
              "categories": [{ "id": "c1", "name": "Cicilan", "type": "out" }],
              "accounts": [{ "id": "a1", "name": "BCA", "type": "bank", "initialBalance": 1000000 }],
              "transactions": [],
              "recurring": [
                {
                  "id": "r-ok",
                  "txType": "out",
                  "amount": 500000,
                  "categoryId": "c1",
                  "accountId": "a1",
                  "frequency": "monthly",
                  "nextDate": "2027-01-01",
                  "active": true,
                  "totalCount": 12,
                  "completedCount": 12
                },
                {
                  "id": "r-bad-tenor",
                  "txType": "out",
                  "amount": 500000,
                  "categoryId": "c1",
                  "accountId": "a1",
                  "frequency": "monthly",
                  "nextDate": "2027-01-01",
                  "active": true,
                  "totalCount": 999
                }
              ]
            }
        """.trimIndent()

        val payload = DompetEngine.parseAndMigrateBackupJson(json)
        assertTrue(payload.settings.showDecimals)
        assertEquals(1, payload.recurring.size)
        assertEquals(500_000L * 100L, payload.recurring[0].amount)
        assertEquals(12L, payload.recurring[0].totalCount)
        assertEquals(12L, payload.recurring[0].completedCount)
        assertEquals(false, payload.recurring[0].active)
        assertEquals(1, payload.skippedSummary.recurring)
    }

    @Test
    fun parseBackupV3PreservesSenAccruedInterestAndTaxWithheld() {
        val json = """
            {
              "schemaVersion": 3,
              "categories": [{ "id": "c1", "name": "Bunga", "type": "in" }],
              "accounts": [
                {
                  "id": "a-jago",
                  "name": "GoPay Tabungan",
                  "type": "ewallet",
                  "initialBalance": 100000045,
                  "interest": 0.006849,
                  "interestPeriod": "daily_monthly_28",
                  "accruedInterest": 12345,
                  "taxWithheld": true
                }
              ],
              "transactions": [
                { "id": "t-sen", "type": "in", "amount": 5000075, "categoryId": "c1", "accountId": "a-jago", "date": "2026-12-30" }
              ]
            }
        """.trimIndent()

        val payload = DompetEngine.parseAndMigrateBackupJson(json)
        assertEquals(null, payload.migratedFrom)
        assertEquals(0, payload.skippedSummary.total)
        val acc = payload.accounts[0]
        assertEquals(100_000_045L, acc.initialBalance)
        assertEquals("daily_monthly_28", acc.interestPeriod)
        assertEquals(12_345L, acc.accruedInterest)
        assertTrue(acc.taxWithheld)
        assertEquals(5_000_075L, payload.transactions[0].amount)
    }
}
