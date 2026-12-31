package com.personalfinance.security

import com.personalfinance.database.entities.BankEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupDatabaseCodecTest {

    @Test
    fun `ensureRequiredBanks appends CASH bank when restoring pre-v4 backup without CASH`() {
        val preV4Banks = listOf(
            BankEntity(code = "NEQUI", name = "Nequi", active = true),
            BankEntity(code = "NU", name = "Nu", active = true),
            BankEntity(code = "CAJA_SOCIAL", name = "Banco Caja Social", active = true),
        )

        val restoredBanks = BackupDatabaseCodec.ensureRequiredBanks(preV4Banks)

        assertEquals(4, restoredBanks.size)
        val cash = restoredBanks.firstOrNull { it.code == "CASH" }
        assertTrue("Expected CASH bank to be seeded during restore", cash != null)
        assertEquals("Efectivo", cash!!.name)
        assertTrue(cash.active)
    }

    @Test
    fun `ensureRequiredBanks does not duplicate CASH when already present in backup`() {
        val v4Banks = listOf(
            BankEntity(code = "NEQUI", name = "Nequi", active = true),
            BankEntity(code = "NU", name = "Nu", active = true),
            BankEntity(code = "CAJA_SOCIAL", name = "Banco Caja Social", active = true),
            BankEntity(code = "CASH", name = "Efectivo", active = true),
        )

        val restoredBanks = BackupDatabaseCodec.ensureRequiredBanks(v4Banks)

        assertEquals(4, restoredBanks.size)
        assertEquals(1, restoredBanks.count { it.code.equals("CASH", ignoreCase = true) })
    }

    @Test
    fun `ensureRequiredBanks checks CASH case-insensitively`() {
        val lowercaseCashBanks = listOf(
            BankEntity(code = "NEQUI", name = "Nequi", active = true),
            BankEntity(code = "cash", name = "Efectivo", active = true),
        )

        val restoredBanks = BackupDatabaseCodec.ensureRequiredBanks(lowercaseCashBanks)

        assertEquals(2, restoredBanks.size)
        assertEquals(1, restoredBanks.count { it.code.equals("CASH", ignoreCase = true) })
    }

    @Test
    fun `snapshotVersion 1 and 2 are accepted and upgraded idempotently to v2`() {
        assertEquals(2, BackupDatabaseCodec.SNAPSHOT_VERSION)
        assertTrue(BackupDatabaseCodec.isSnapshotVersionSupported(1))
        assertTrue(BackupDatabaseCodec.isSnapshotVersionSupported(2))
        assertEquals(2, BackupDatabaseCodec.upgradeSnapshotVersion(1))
        assertEquals(2, BackupDatabaseCodec.upgradeSnapshotVersion(2))
        assertTrue(!BackupDatabaseCodec.isSnapshotVersionSupported(0))
        assertTrue(!BackupDatabaseCodec.isSnapshotVersionSupported(99))
    }

    @Test
    fun `validateBillingDay accepts 1 to 31 and defaults invalid or missing values to null`() {
        assertEquals(null, BackupDatabaseCodec.validateBillingDay(null))
        assertEquals(null, BackupDatabaseCodec.validateBillingDay(0))
        assertEquals(null, BackupDatabaseCodec.validateBillingDay(32))
        assertEquals(1, BackupDatabaseCodec.validateBillingDay(1))
        assertEquals(15, BackupDatabaseCodec.validateBillingDay(15))
        assertEquals(31, BackupDatabaseCodec.validateBillingDay(31))
    }
}
