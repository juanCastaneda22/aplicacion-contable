package com.personalfinance.bridge

import android.content.Intent
import android.provider.Settings
import com.getcapacitor.JSArray
import com.getcapacitor.JSObject
import com.getcapacitor.Plugin
import com.getcapacitor.PluginCall
import com.getcapacitor.PluginMethod
import com.getcapacitor.annotation.CapacitorPlugin
import com.personalfinance.notifications.AuthorizedBankRegistry
import com.personalfinance.notifications.BankCode
import com.personalfinance.notifications.BankNotificationListenerService
import com.personalfinance.repositories.AccountRecord
import com.personalfinance.repositories.CreateTransactionInput
import com.personalfinance.repositories.DashboardQuery
import com.personalfinance.repositories.FinanceRepository
import com.personalfinance.repositories.InMemoryFinanceRepository
import com.personalfinance.repositories.TransactionDirection
import com.personalfinance.repositories.TransactionQuery
import com.personalfinance.repositories.TransactionRecord
import com.personalfinance.repositories.TransactionStatus
import com.personalfinance.repositories.TransactionType
import com.personalfinance.repositories.UpdateTransactionInput
import java.lang.ref.WeakReference
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Native Capacitor bridge exposing permission state, integration status,
 * accounts, transactions, and dashboard queries to Angular/Ionic.
 *
 * Never logs sensitive financial amounts, descriptions, or references.
 */
@CapacitorPlugin(name = "FinanceBridge")
class FinanceBridgePlugin : Plugin() {

    private lateinit var registry: AuthorizedBankRegistry
    private var repository: FinanceRepository = sharedRepository

    override fun load() {
        super.load()
        registry = AuthorizedBankRegistry.createDefault(context)
        activeInstances.add(WeakReference(this))
    }

    override fun handleOnDestroy() {
        activeInstances.removeAll { it.get() == null || it.get() === this }
        super.handleOnDestroy()
    }

    @PluginMethod
    fun getNotificationAccessStatus(call: PluginCall) {
        val granted = BankNotificationListenerService.isNotificationAccessGranted(context)
        val connected = granted && BankNotificationListenerService.isConnected()
        val result = JSObject()
            .put("granted", granted)
            .put("connected", connected)
        call.resolve(result)
    }

    @PluginMethod
    fun openNotificationSettings(call: PluginCall) {
        val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        call.resolve()
    }

    @PluginMethod
    fun getIntegrationStatus(call: PluginCall) {
        call.resolve(buildIntegrationStatus())
    }

    @PluginMethod
    fun setEnabledBanks(call: PluginCall) {
        val banksArray = call.getArray("banks")
        if (banksArray == null) {
            call.reject("Missing required array parameter: banks")
            return
        }

        val parsed = mutableSetOf<BankCode>()
        for (i in 0 until banksArray.length()) {
            val raw = banksArray.optString(i, "")
            val code = BankCode.fromCode(raw)
            if (code == null) {
                call.reject("Invalid bank code: $raw")
                return
            }
            parsed.add(code)
        }

        AuthorizedBankRegistry.saveEnabledBanks(context, parsed)
        call.resolve(buildIntegrationStatus())
    }

    @PluginMethod
    fun getAccounts(call: PluginCall) {
        val arr = JSArray()
        repository.getAccounts().forEach { arr.put(it.toJsObject()) }
        call.resolve(JSObject().put("accounts", arr))
    }

    @PluginMethod
    fun getTransactions(call: PluginCall) {
        runCatching {
            val query = TransactionQuery(
                accountId = call.getString("accountId"),
                categoryId = call.getString("categoryId"),
                type = call.getString("type")?.let { TransactionType.valueOf(it.uppercase()) },
                status = call.getString("status")?.let { TransactionStatus.valueOf(it.uppercase()) },
                fromUtcMillis = call.getLong("fromUtcMillis"),
                toUtcMillis = call.getLong("toUtcMillis"),
                search = call.getString("search"),
            )
            val arr = JSArray()
            repository.getTransactions(query).forEach { arr.put(it.toJsObject()) }
            JSObject().put("transactions", arr)
        }.onSuccess { call.resolve(it) }
            .onFailure { call.reject(it.message ?: "Invalid transaction filter") }
    }

    @PluginMethod
    fun createTransaction(call: PluginCall) {
        runCatching {
            val accountId = call.getString("accountId")
                ?: throw IllegalArgumentException("accountId is required")
            val description = call.getString("description")
                ?: throw IllegalArgumentException("description is required")
            val amountMinor = call.getLong("amountMinor")
                ?: throw IllegalArgumentException("amountMinor is required")
            val directionRaw = call.getString("direction")
                ?: throw IllegalArgumentException("direction is required")
            val typeRaw = call.getString("type")
                ?: throw IllegalArgumentException("type is required")
            val transactionAt = call.getLong("transactionAt")
                ?: throw IllegalArgumentException("transactionAt is required")
            val statusRaw = call.getString("status") ?: TransactionStatus.CONFIRMED.name

            val input = CreateTransactionInput(
                accountId = accountId,
                categoryId = call.getString("categoryId"),
                direction = TransactionDirection.valueOf(directionRaw.uppercase()),
                type = TransactionType.valueOf(typeRaw.uppercase()),
                amountMinor = amountMinor,
                currency = call.getString("currency") ?: "COP",
                description = description,
                reference = call.getString("reference"),
                transactionAt = transactionAt,
                status = TransactionStatus.valueOf(statusRaw.uppercase()),
            )
            repository.createTransaction(input)
        }.onSuccess { created ->
            emitTransactionsChanged()
            call.resolve(created.toJsObject())
        }.onFailure { call.reject(it.message ?: "Could not create transaction") }
    }

    @PluginMethod
    fun updateTransaction(call: PluginCall) {
        runCatching {
            val id = call.getString("id") ?: throw IllegalArgumentException("id is required")
            val input = UpdateTransactionInput(
                id = id,
                categoryId = call.getString("categoryId"),
                description = call.getString("description"),
                status = call.getString("status")?.let { TransactionStatus.valueOf(it.uppercase()) },
                amountMinor = call.getLong("amountMinor"),
                reference = call.getString("reference"),
            )
            repository.updateTransaction(input)
        }.onSuccess { updated ->
            emitTransactionsChanged()
            call.resolve(updated.toJsObject())
        }.onFailure { call.reject(it.message ?: "Could not update transaction") }
    }

    @PluginMethod
    fun getDashboard(call: PluginCall) {
        val query = DashboardQuery(
            fromUtcMillis = call.getLong("fromUtcMillis"),
            toUtcMillis = call.getLong("toUtcMillis"),
        )
        val data = repository.getDashboard(query)
        call.resolve(
            JSObject()
                .put("availableCashMinor", data.availableCashMinor)
                .put("totalDebtMinor", data.totalDebtMinor)
                .put("incomeMinor", data.incomeMinor)
                .put("expenseMinor", data.expenseMinor)
                .put("netFlowMinor", data.netFlowMinor)
                .put("savingsRatePercent", data.savingsRatePercent)
                .put("assetsMinor", data.assetsMinor)
                .put("liabilitiesMinor", data.liabilitiesMinor)
                .put("netWorthMinor", data.netWorthMinor)
                .put("balanceLabel", data.balanceLabel),
        )
    }

    internal fun emitTransactionsChanged() {
        notifyListeners(EVENT_TRANSACTIONS_CHANGED, JSObject())
    }

    private fun buildIntegrationStatus(): JSObject {
        val enabled = AuthorizedBankRegistry.loadEnabledBanks(context)
        val banks = JSArray()
        BankCode.entries.forEach { bank ->
            val verified = registry.isBankVerified(bank)
            banks.put(
                JSObject()
                    .put("code", bank.name)
                    .put("name", bank.displayName)
                    .put("enabled", enabled.contains(bank))
                    .put("packageVerified", verified)
                    .put("validationStatus", if (verified) "VERIFIED" else "PENDING_SAMPLES"),
            )
        }
        return JSObject().put("banks", banks)
    }

    private fun AccountRecord.toJsObject(): JSObject =
        JSObject()
            .put("id", id)
            .put("bankCode", bankCode)
            .put("name", name)
            .put("type", type.name)
            .put("initialBalanceMinor", initialBalanceMinor)
            .put("currentBalanceMinor", currentBalanceMinor)
            .put("currency", currency)
            .put("archived", archived)

    private fun TransactionRecord.toJsObject(): JSObject =
        JSObject()
            .put("id", id)
            .put("accountId", accountId)
            .put("categoryId", categoryId)
            .put("direction", direction.name)
            .put("type", type.name)
            .put("amountMinor", amountMinor)
            .put("currency", currency)
            .put("description", description)
            .put("reference", reference)
            .put("transactionAt", transactionAt)
            .put("status", status.name)
            .put("createdAt", createdAt)
            .put("updatedAt", updatedAt)

    companion object {
        const val EVENT_TRANSACTIONS_CHANGED = "transactionsChanged"

        private val sharedRepository: FinanceRepository = InMemoryFinanceRepository()
        private val activeInstances = CopyOnWriteArrayList<WeakReference<FinanceBridgePlugin>>()

        fun notifyTransactionsChanged() {
            activeInstances.forEach { ref ->
                val plugin = ref.get()
                if (plugin != null) {
                    plugin.emitTransactionsChanged()
                }
            }
        }
    }
}
