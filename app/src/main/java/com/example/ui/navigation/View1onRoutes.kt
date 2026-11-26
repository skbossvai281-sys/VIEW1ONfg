package com.example.ui.navigation

import kotlinx.serialization.Serializable

@Serializable
data object LoginRoute

@Serializable
data object SignUpRoute

@Serializable
data object ForgotPasswordRoute

@Serializable
data object HomeRoute

@Serializable
data object ShortsRoute

@Serializable
data class UploadRoute(
    val initialMediaUri: String? = null,
    val initialIsVideo: Boolean = true
)

@Serializable
data class VideoEditorRoute(
    val initialVideoUri: String? = null
)

@Serializable
data object SubscriptionsRoute

@Serializable
data object ProfileRoute

@Serializable
data class WatchRoute(val videoId: String)

@Serializable
data object SearchRoute

@Serializable
data object NotificationsRoute

@Serializable
data class CreatorChannelRoute(val channelUid: String)

@Serializable
data object CreateChannelRoute

@Serializable
data object EditChannelRoute

@Serializable
data object EditProfileRoute

@Serializable
data object SettingsRoute

@Serializable
data object MonetizationRoute

@Serializable
data class AdminPanelRoute(val initialTab: Int = 0)
