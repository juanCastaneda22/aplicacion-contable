package com.personalfinance.notifications

/**
 * Raw notification payload extracted in memory from Android's NotificationListenerService.
 * Never log [title], [text], or [subText] because they may contain sensitive financial data.
 */
data class RawBankNotification(
    val packageName: String,
    val title: String,
    val text: String,
    val subText: String? = null,
    val postedAtUtcMillis: Long,
    val notificationKey: String? = null,
    val textLines: List<String> = emptyList(),
    val isGroupSummary: Boolean = false,
)
