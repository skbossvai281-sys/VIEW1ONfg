package com.example.data.model

import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val email: String? = null,
    val phone: String? = null,
    val displayName: String = "",
    val username: String = "",
    val photoUrl: String? = null,
    val bio: String? = null,
    val channelId: String? = null,
    val role: String = "user",
    val accountStatus: String = "active",
    val recentSearches: List<String> = emptyList(),
    val savedVideoIds: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@IgnoreExtraProperties
data class CreatorChannel(
    @DocumentId val id: String = "",
    val userId: String = "",
    val ownerUid: String = "",
    val channelName: String = "",
    val username: String = "",
    val handle: String = "",
    val description: String? = null,
    val profilePhoto: String? = null,
    val avatarUrl: String? = null,
    val coverPhoto: String? = null,
    val bannerUrl: String? = null,
    val category: String = "Entertainment",
    val subscribers: Long = 0L,
    val subscriberCount: Long = 0L,
    val totalViews: Long = 0L,
    val totalVideos: Long = 0L,
    val videoCount: Long = 0L,
    val isVerified: Boolean = false,
    val status: String = "active",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val resolvedOwnerUid: String
        get() = ownerUid.ifBlank { userId }.ifBlank { id }

    val resolvedUsername: String
        get() = username.ifBlank { handle }.ifBlank { "@creator" }

    val resolvedProfilePhoto: String?
        get() = profilePhoto?.takeIf { it.isNotBlank() } ?: avatarUrl?.takeIf { it.isNotBlank() }

    val resolvedCoverPhoto: String?
        get() = coverPhoto?.takeIf { it.isNotBlank() } ?: bannerUrl?.takeIf { it.isNotBlank() }

    val resolvedSubscribers: Long
        get() = maxOf(subscriberCount, subscribers)

    val resolvedTotalVideos: Long
        get() = maxOf(videoCount, totalVideos)
}

data class ChannelAnalyticsSummary(
    val subscribersCount: Long = 0L,
    val totalViews: Long = 0L,
    val totalVideosCount: Int = 0,
    val longVideosCount: Int = 0,
    val shortsCount: Int = 0,
    val totalPostsCount: Int = 0,
    val totalLikes: Long = 0L,
    val totalComments: Long = 0L,
    val totalShares: Long = 0L,
    val topVideos: List<Video> = emptyList()
)

@IgnoreExtraProperties
data class Video(
    @DocumentId val id: String = "",
    val videoId: String? = null,
    val userId: String? = null,
    val uid: String? = null,
    val ownerUid: String = "",
    val publicUserId: String? = null,
    val creatorName: String = "",
    val creatorAvatarUrl: String? = null,
    val title: String = "",
    val description: String? = null,
    val caption: String? = null,
    val videoUrl: String = "",
    val optimizedVideoUrl: String? = null,
    val hlsUrl: String? = null,
    val thumbnailUrl: String? = null,
    val subtitleUrl: String? = null,
    val publicId: String? = null,
    val uploadProvider: String? = null,
    val uploadIntentId: String? = null,
    val category: String = "General",
    val tags: List<String> = emptyList(),
    val visibility: String = "public",
    val isShort: Boolean = false,
    val duration: Long? = null,
    val durationSeconds: Long = 0L,
    val width: Long? = null,
    val height: Long? = null,
    val resolution: String? = null,
    val musicTitle: String? = null,
    val fileSizeBytes: Long? = null,
    val mimeType: String? = null,
    val likes: Long? = null,
    val likesCount: Long = 0L,
    val dislikesCount: Long = 0L,
    val commentsCount: Long = 0L,
    val sharesCount: Long = 0L,
    val views: Long? = null,
    val viewsCount: Long = 0L,
    val featured: Boolean = false,
    val moderationStatus: String = "approved",
    val processingStatus: String = "ready",
    val status: String = "active",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val resolvedVideoId: String
        get() = videoId?.takeIf { it.isNotBlank() } ?: id

    val resolvedOwnerUid: String
        get() = ownerUid.ifBlank { uid.orEmpty() }.ifBlank { userId.orEmpty() }

    val resolvedDescription: String?
        get() = description?.trim()?.takeIf { it.isNotBlank() } ?: caption?.trim()?.takeIf { it.isNotBlank() }

    val resolvedHlsUrl: String?
        get() {
            val thumb = thumbnailUrl?.trim()
            return hlsUrl?.trim()?.takeIf { it.isNotBlank() && it != thumb }
        }

    val resolvedPlaybackUrl: String
        get() {
            val thumb = thumbnailUrl?.trim()
            val opt = optimizedVideoUrl?.trim()?.takeIf { it.isNotBlank() && it != thumb }
            val orig = videoUrl.trim().takeIf { it.isNotBlank() && it != thumb }
            return opt ?: orig.orEmpty()
        }

    val resolvedOriginalVideoUrl: String
        get() {
            val thumb = thumbnailUrl?.trim()
            return videoUrl.trim().takeIf { it != thumb }.orEmpty()
        }

    val resolvedDurationSeconds: Long
        get() = maxOf(durationSeconds, duration ?: 0L)

    val resolvedViewsCount: Long
        get() = maxOf(viewsCount, views ?: 0L)

    val resolvedLikesCount: Long
        get() = maxOf(likesCount, likes ?: 0L)

    val isReadyForPublicFeed: Boolean
        get() = status == "active" &&
            visibility == "public" &&
            (processingStatus.isBlank() || processingStatus.equals("ready", ignoreCase = true))

    val resolvedAspectRatio: Float
        get() {
            val w = width ?: 0L
            val h = height ?: 0L
            return if (w > 0L && h > 0L) {
                (w.toFloat() / h.toFloat()).coerceIn(9f / 16f, 21f / 9f)
            } else if (isShort) {
                9f / 16f
            } else {
                16f / 9f
            }
        }

    fun toCreateMap(): Map<String, Any> = mapOf(
        "videoId" to videoId?.trim()?.ifBlank { null },
        "userId" to (userId?.trim()?.ifBlank { null } ?: ownerUid),
        "uid" to (uid?.trim()?.ifBlank { null } ?: ownerUid),
        "ownerUid" to ownerUid,
        "publicUserId" to publicUserId?.trim()?.take(60)?.ifBlank { null },
        "creatorName" to creatorName,
        "creatorAvatarUrl" to creatorAvatarUrl,
        "title" to title,
        "description" to description,
        "caption" to (caption?.trim()?.ifBlank { null } ?: description?.trim()?.ifBlank { null }),
        "videoUrl" to videoUrl,
        "optimizedVideoUrl" to optimizedVideoUrl?.trim()?.ifBlank { null },
        "hlsUrl" to resolvedHlsUrl,
        "thumbnailUrl" to thumbnailUrl,
        "subtitleUrl" to subtitleUrl?.trim()?.ifBlank { null },
        "publicId" to publicId?.trim()?.take(256)?.ifBlank { null },
        "uploadProvider" to uploadProvider?.trim()?.ifBlank { null },
        "uploadIntentId" to uploadIntentId?.trim()?.take(128)?.ifBlank { null },
        "category" to category,
        "tags" to tags.take(15),
        "visibility" to visibility,
        "isShort" to isShort,
        "duration" to (duration ?: durationSeconds),
        "durationSeconds" to durationSeconds,
        "width" to width?.takeIf { it in 1L..8192L },
        "height" to height?.takeIf { it in 1L..8192L },
        "resolution" to resolution?.trim()?.take(40)?.ifBlank { null },
        "musicTitle" to musicTitle,
        "fileSizeBytes" to fileSizeBytes,
        "mimeType" to mimeType?.trim()?.take(100)?.ifBlank { null },
        "likes" to 0L,
        "likesCount" to 0L,
        "dislikesCount" to 0L,
        "commentsCount" to 0L,
        "sharesCount" to 0L,
        "views" to 0L,
        "viewsCount" to 0L,
        "featured" to featured,
        "moderationStatus" to moderationStatus,
        "processingStatus" to processingStatus.ifBlank { "ready" },
        "status" to "active",
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    ).filterValues { it != null }.mapValues { it.value!! }

    fun toLegacyCompatibleCreateMap(): Map<String, Any> = mapOf(
        "ownerUid" to ownerUid,
        "publicUserId" to publicUserId?.trim()?.take(60)?.ifBlank { null },
        "creatorName" to creatorName,
        "creatorAvatarUrl" to creatorAvatarUrl,
        "title" to title,
        "description" to description,
        "videoUrl" to videoUrl,
        "thumbnailUrl" to thumbnailUrl,
        "category" to category,
        "tags" to tags.take(15),
        "visibility" to visibility,
        "isShort" to isShort,
        "durationSeconds" to durationSeconds,
        "resolution" to resolution?.trim()?.take(40)?.ifBlank { null },
        "musicTitle" to musicTitle,
        "fileSizeBytes" to fileSizeBytes,
        "mimeType" to mimeType?.trim()?.take(100)?.ifBlank { null },
        "likesCount" to 0L,
        "dislikesCount" to 0L,
        "commentsCount" to 0L,
        "sharesCount" to 0L,
        "viewsCount" to 0L,
        "featured" to featured,
        "moderationStatus" to moderationStatus,
        "status" to "active",
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    ).filterValues { it != null }.mapValues { it.value!! }
}

@IgnoreExtraProperties
data class Post(
    @DocumentId val id: String = "",
    val ownerUid: String = "",
    val publicUserId: String? = null,
    val authorName: String = "",
    val authorAvatarUrl: String? = null,
    val caption: String = "",
    val imageUrl: String? = null,
    val hashtags: List<String> = emptyList(),
    val mediaType: String = "text",
    val fileSizeBytes: Long? = null,
    val mimeType: String? = null,
    val category: String = "General",
    val likesCount: Long = 0L,
    val commentsCount: Long = 0L,
    val sharesCount: Long = 0L,
    val featured: Boolean = false,
    val status: String = "active",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

sealed interface HomeFeedEntry {
    val id: String
    val category: String
    val createdAtTimestamp: Timestamp

    data class VideoEntry(val video: Video) : HomeFeedEntry {
        override val id: String get() = "video_${video.id}"
        override val category: String get() = video.category
        override val createdAtTimestamp: Timestamp get() = video.createdAt ?: Timestamp(0, 0)
    }

    data class PostEntry(val post: Post) : HomeFeedEntry {
        override val id: String get() = "post_${post.id}"
        override val category: String get() = post.category
        override val createdAtTimestamp: Timestamp get() = post.createdAt ?: Timestamp(0, 0)
    }
}

@IgnoreExtraProperties
data class CategoryItem(
    @DocumentId val id: String = "",
    val name: String = "",
    val description: String? = null,
    val imageUrl: String? = null,
    val status: String = "active",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@IgnoreExtraProperties
data class FaqItem(
    @DocumentId val id: String = "",
    val question: String = "",
    val answer: String = "",
    val category: String = "General",
    val status: String = "active",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@IgnoreExtraProperties
data class NotificationCampaign(
    @DocumentId val id: String = "",
    val actorUid: String = "",
    val actorName: String = "",
    val targetScope: String = "all",
    val targetUid: String? = null,
    val type: String = "announcement",
    val title: String = "",
    val body: String = "",
    val recipientCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@IgnoreExtraProperties
data class VideoViewRecord(
    @DocumentId val id: String = "",
    val videoId: String = "",
    val viewerUid: String = "",
    val ownerUid: String = "",
    val watchDurationMs: Long = 0L,
    val videoDurationMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@IgnoreExtraProperties
data class VideoLike(
    @DocumentId val id: String = "",
    val videoId: String = "",
    val userId: String = "",
    val reaction: String = "like",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@IgnoreExtraProperties
data class VideoShareRecord(
    @DocumentId val id: String = "",
    val videoId: String = "",
    val userId: String = "",
    val shareChannel: String = "system_share",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@IgnoreExtraProperties
data class Comment(
    @DocumentId val id: String = "",
    val videoId: String = "",
    val authorUid: String = "",
    val authorName: String = "",
    val authorAvatarUrl: String? = null,
    val text: String = "",
    val parentCommentId: String? = null,
    val edited: Boolean = false,
    val status: String = "active",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@IgnoreExtraProperties
data class Subscription(
    @DocumentId val id: String = "",
    val subscriberUid: String = "",
    val creatorUid: String = "",
    val creatorName: String = "",
    val creatorAvatarUrl: String? = null,
    val notificationsEnabled: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@IgnoreExtraProperties
data class ChannelFollower(
    @DocumentId val id: String = "",
    val creatorUid: String = "",
    val followerUid: String = "",
    val followerName: String = "",
    val followerAvatarUrl: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@IgnoreExtraProperties
data class NotificationItem(
    @DocumentId val id: String = "",
    val actorUid: String = "",
    val actorName: String = "",
    val type: String = "announcement",
    val title: String = "",
    val body: String = "",
    val targetVideoId: String? = null,
    val targetChannelUid: String? = null,
    val isRead: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@IgnoreExtraProperties
data class Report(
    @DocumentId val id: String = "",
    val reporterUid: String = "",
    val targetType: String = "video",
    val targetId: String = "",
    val parentVideoId: String? = null,
    val reason: String = "",
    val details: String? = null,
    val status: String = "open",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@IgnoreExtraProperties
data class MonetizationRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val channelName: String = "",
    val status: String = "pending",
    val estimatedEarningsCents: Long = 0L,
    val payoutMethod: String? = null,
    val reviewNote: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@IgnoreExtraProperties
data class PlatformSetting(
    @DocumentId val id: String = "",
    val appName: String = "VIEW1ON",
    val appLogoUrl: String? = null,
    val appIconLabel: String = "VIEW1ON Adaptive Prism",
    val appDescription: String = "YouTube-inspired creator video & community platform.",
    val privacyPolicyText: String? = null,
    val termsConditionsText: String? = null,
    val contactEmail: String? = "support@view1on.com",
    val maintenanceMode: Boolean = false,
    val registrationEnabled: Boolean = true,
    val uploadsEnabled: Boolean = true,
    val monetizationEnabled: Boolean = true,
    val minSubscribersForMonetization: Long = 1L,
    val minViewsForMonetization: Long = 5L,
    val maxVideoSizeMb: Long = 250L,
    val maxVideoDurationSeconds: Long = 3600L,
    val defaultUserRole: String = "user",
    val defaultAvatarUrl: String? = null,
    val adRevenueCents: Long = 0L,
    val announcementBanner: String? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@IgnoreExtraProperties
data class AdminAuditLog(
    @DocumentId val id: String = "",
    val actorUid: String = "",
    val action: String = "",
    val targetId: String = "",
    val summary: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)
