package org.olcbox.app.ui.features.home.components

/** Тип уведомления в колокольчике (влияет на иконку и действие по тапу). */
enum class HomeNotificationKind { Update, Battery, Subscription, Announcement }

/**
 * Пункт списка уведомлений в колокольчике на верхней панели.
 * Список собирается выше (платформенный слой) и передаётся в [HomeScreenAppBar].
 */
data class HomeNotification(
    val id: String,
    val kind: HomeNotificationKind,
    val title: String,
    val subtitle: String? = null
)
