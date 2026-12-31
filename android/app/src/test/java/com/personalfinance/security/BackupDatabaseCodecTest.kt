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
}
