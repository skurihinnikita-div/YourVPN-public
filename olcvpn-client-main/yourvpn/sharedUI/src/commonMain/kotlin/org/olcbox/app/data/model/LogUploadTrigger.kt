package org.olcbox.app.data.model

/**
 * Межплатформенный хук для принудительной выгрузки журнала диагностики по событию «обновление
 * подписки». Общий код (HomeScreenModel) не знает про ntfy, поэтому вызывает [subscriptionUpdated],
 * а платформа (Android) подписывается и выполняет фактическую отправку. На платформах без ntfy —
 * no-op.
 */
object LogUploadTrigger {

    @Volatile
    var onSubscriptionUpdated: (() -> Unit)? = null

    fun subscriptionUpdated() {
        runCatching { onSubscriptionUpdated?.invoke() }
    }
}
