package com.personalfinance.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.personalfinance.database.dao.AccountDao
import com.personalfinance.database.dao.BankDao
import com.personalfinance.database.dao.CategoryDao
import com.personalfinance.database.dao.ClassificationRuleDao
import com.personalfinance.database.dao.ImportDao
import com.personalfinance.database.dao.PendingNotificationEventDao
import com.personalfinance.database.dao.ReconciliationDao
import com.personalfinance.database.dao.SettingDao
import com.personalfinance.database.dao.TransactionDao
import com.personalfinance.database.dao.TransactionSourceDao
import com.personalfinance.database.dao.TransferDao
import com.personalfinance.database.entities.AccountEntity
import com.personalfinance.database.entities.BankEntity
import com.personalfinance.database.entities.CategoryEntity
import com.personalfinance.database.entities.ClassificationRuleEntity
import com.personalfinance.database.entities.ImportEntity
import com.personalfinance.database.entities.PendingNotificationEventEntity
import com.personalfinance.database.entities.ReconciliationEntity
import com.personalfinance.database.entities.SettingEntity
import com.personalfinance.database.entities.TransactionEntity
import com.personalfinance.database.entities.TransactionSourceEntity
import com.personalfinance.database.entities.TransferEntity
import com.personalfinance.database.migrations.DatabaseMigrations
import com.personalfinance.security.DatabaseKeyManager
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

@Database(
    entities = [
        BankEntity::class,
        AccountEntity::class,
        CategoryEntity::class,
        TransactionEntity::class,
        TransactionSourceEntity::class,
        ClassificationRuleEntity::class,
        TransferEntity::class,
        ImportEntity::class,
        ReconciliationEntity::class,
        SettingEntity::class,
        PendingNotificationEventEntity::class,
    ],
    version = FinanceDatabase.SCHEMA_VERSION,
    exportSchema = true,
)
abstract class FinanceDatabase : RoomDatabase() {
    abstract fun bankDao(): BankDao
    abstract fun accountDao(): AccountDao
    abstract fun categoryDao(): CategoryDao
    abstract fun transactionDao(): TransactionDao
    abstract fun transactionSourceDao(): TransactionSourceDao
    abstract fun classificationRuleDao(): ClassificationRuleDao
    abstract fun transferDao(): TransferDao
    abstract fun importDao(): ImportDao
    abstract fun reconciliationDao(): ReconciliationDao
    abstract fun settingDao(): SettingDao
    abstract fun pendingNotificationEventDao(): PendingNotificationEventDao

    companion object {
        const val DATABASE_NAME = "personal_finance_encrypted.db"
        const val SCHEMA_VERSION = 6

        @Volatile
        private var instance: FinanceDatabase? = null

        fun getInstance(context: Context): FinanceDatabase =
            instance ?: synchronized(this) {
                instance ?: buildDatabase(context.applicationContext).also { instance = it }
            }

        private fun buildDatabase(context: Context): FinanceDatabase {
            System.loadLibrary("sqlcipher")
            val keyManager = DatabaseKeyManager(context)
            val passphrase = keyManager.getOrCreatePassphrase()
            val factory = SupportOpenHelperFactory(passphrase)

            return Room.databaseBuilder(
                context,
                FinanceDatabase::class.java,
                DATABASE_NAME,
            )
                .openHelperFactory(factory)
                .addMigrations(*DatabaseMigrations.ALL)
                .addCallback(SeedCallback())
                .build()
        }

        private class SeedCallback : Callback() {
            override fun onCreate(db: SupportSQLiteDatabase) {
                super.onCreate(db)
                val now = System.currentTimeMillis()

                // Supported banks and manual cash wallet
                db.execSQL("INSERT OR IGNORE INTO banks (code, name, active) VALUES ('NEQUI', 'Nequi', 1)")
                db.execSQL("INSERT OR IGNORE INTO banks (code, name, active) VALUES ('NU', 'Nu', 1)")
                db.execSQL("INSERT OR IGNORE INTO banks (code, name, active) VALUES ('CAJA_SOCIAL', 'Banco Caja Social', 1)")
                db.execSQL("INSERT OR IGNORE INTO banks (code, name, active) VALUES ('CASH', 'Efectivo', 1)")

                // Seeded income categories
                val incomeCategories = listOf(
                    Triple("inc-salario", "Salario", "cash-outline") to "#15803d",
                    Triple("inc-adicionales", "Ingresos adicionales", "add-circle-outline") to "#0d9488",
                    Triple("inc-rendimientos", "Rendimientos", "trending-up-outline") to "#0284c7",
                    Triple("inc-ventas", "Ventas", "storefront-outline") to "#7c3aed",
                    Triple("inc-regalos", "Regalos", "gift-outline") to "#db2777",
                    Triple("inc-otros", "Otros ingresos", "wallet-outline") to "#475569",
                )

                // Seeded expense categories
                val expenseCategories = listOf(
                    Triple("exp-alimentacion", "Alimentación", "restaurant-outline") to "#ea580c",
                    Triple("exp-transporte", "Transporte", "car-outline") to "#2563eb",
                    Triple("exp-vivienda", "Vivienda", "home-outline") to "#7c3aed",
                    Triple("exp-servicios", "Servicios", "flash-outline") to "#ca8a04",
                    Triple("exp-salud", "Salud", "medkit-outline") to "#dc2626",
                    Triple("exp-educacion", "Educación", "school-outline") to "#0891b2",
                    Triple("exp-entretenimiento", "Entretenimiento", "game-controller-outline") to "#c026d3",
                    Triple("exp-suscripciones", "Suscripciones", "repeat-outline") to "#4f46e5",
                    Triple("exp-compras", "Compras", "bag-handle-outline") to "#be185d",
                    Triple("exp-gmf-4x1000", "Impuestos / 4x1000", "receipt-outline") to "#d97706",
                    Triple("exp-otros", "Otros gastos", "ellipsis-horizontal-circle-outline") to "#64748b",
                )

                incomeCategories.forEach { (meta, color) ->
                    db.execSQL(
                        "INSERT OR IGNORE INTO categories (id, name, type, icon, color, is_system, created_at, updated_at) VALUES (?, ?, 'INCOME', ?, ?, 1, ?, ?)",
                        arrayOf(meta.first, meta.second, meta.third, color, now, now),
                    )
                }
                expenseCategories.forEach { (meta, color) ->
                    db.execSQL(
                        "INSERT OR IGNORE INTO categories (id, name, type, icon, color, is_system, created_at, updated_at) VALUES (?, ?, 'EXPENSE', ?, ?, 1, ?, ?)",
                        arrayOf(meta.first, meta.second, meta.third, color, now, now),
                    )
                }

                // Default classification rules (PLAN_DESARROLLO.md Fase 3.4)
                val defaultRules = listOf(
                    arrayOf("rule-netflix", "Netflix", "CONTAINS", "exp-suscripciones", 100, 1, now, now),
                    arrayOf("rule-spotify", "Spotify", "CONTAINS", "exp-suscripciones", 100, 1, now, now),
                    arrayOf("rule-d1", "D1", "CONTAINS", "exp-alimentacion", 90, 1, now, now),
                    arrayOf("rule-ara", "Ara", "CONTAINS", "exp-alimentacion", 90, 1, now, now),
                    arrayOf("rule-uber", "Uber", "CONTAINS", "exp-transporte", 90, 1, now, now),
                    arrayOf("rule-gasolina", "Gasolina", "CONTAINS", "exp-transporte", 80, 1, now, now),
                    arrayOf("rule-nomina", "Nómina", "CONTAINS", "inc-salario", 90, 1, now, now),
                    arrayOf("rule-rendimientos", "Rendimientos", "CONTAINS", "inc-rendimientos", 90, 1, now, now),
                    arrayOf("rule-farmacia", "Farmacia", "CONTAINS", "exp-salud", 80, 1, now, now),
                )
                defaultRules.forEach { args ->
                    db.execSQL(
                        "INSERT OR IGNORE INTO classification_rules (id, pattern, match_type, category_id, priority, enabled, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                        args,
                    )
                }
            }
        }
    }
}
