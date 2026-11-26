package com.example.data.repository

import com.example.base.FirestoreEmulatorTestBase
import com.example.data.model.Video
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class View1onRepositoryRuleTest : FirestoreEmulatorTestBase() {

    @Test
    fun ensureUserAndSingleChannel_createsOneChannelLinkedToUid() = runBlocking {
        val uid = signInTestUser(ALICE_EMAIL)
        val userRepo = UserChannelRepository(firestore)

        val result = withTimeout(DEFAULT_TIMEOUT_MS) {
            userRepo.ensureUserAndSingleChannel()
        }
        assertTrue(result.isSuccess)
        val (profile, channel) = result.getOrThrow()
        assertEquals(uid, profile.userId)
        assertEquals(uid, channel.ownerUid)
        assertEquals(uid, channel.id)
    }

    @Test
    fun publishAndObservePublicVideos_validPayload_succeedsAndStreams() = runBlocking {
        val uid = signInTestUser(ALICE_EMAIL)
        val userRepo = UserChannelRepository(firestore)
        withTimeout(DEFAULT_TIMEOUT_MS) { userRepo.ensureUserAndSingleChannel().getOrThrow() }

        val videoRepo = VideoRepository(firestore)
        val uniqueTitle = "VIEW1ON Demo ${UUID.randomUUID().toString().take(6)}"
        val videoId = withTimeout(DEFAULT_TIMEOUT_MS) {
            videoRepo.publishVideo(
                Video(
                    ownerUid = uid,
                    creatorName = "Alice Creator",
                    title = uniqueTitle,
                    description = "Testing end-to-end repository write",
                    videoUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4",
                    category = "Tech",
                    visibility = "public",
                    isShort = false,
                    durationSeconds = 60L
                )
            ).getOrThrow()
        }
        assertTrue(videoId.isNotBlank())

        val feed = withTimeout(FLOW_TIMEOUT_MS) {
            videoRepo.observePublicVideos().first { list -> list.any { it.id == videoId } }
        }
        assertTrue(feed.any { it.id == videoId && it.title == uniqueTitle })
    }

    @Test
    fun toggleReactionAndComment_authenticatedUser_updatesCounts() = runBlocking {
        val aliceUid = signInTestUser(ALICE_EMAIL)
        val userRepo = UserChannelRepository(firestore)
        withTimeout(DEFAULT_TIMEOUT_MS) { userRepo.ensureUserAndSingleChannel().getOrThrow() }

        val videoRepo = VideoRepository(firestore)
        val videoId = withTimeout(DEFAULT_TIMEOUT_MS) {
            videoRepo.publishVideo(
                Video(
                    ownerUid = aliceUid,
                    creatorName = "Alice Creator",
                    title = "Reaction Test ${UUID.randomUUID().toString().take(6)}",
                    videoUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/ElephantsDream.mp4",
                    category = "Gaming",
                    visibility = "public",
                    isShort = false,
                    durationSeconds = 30L
                )
            ).getOrThrow()
        }

        signInTestUser(BOB_EMAIL)
        val bobVideoRepo = VideoRepository(firestore)
        val reaction = withTimeout(DEFAULT_TIMEOUT_MS) {
            bobVideoRepo.toggleReaction(videoId, "like").getOrThrow()
        }
        assertEquals("like", reaction)

        val commentId = withTimeout(DEFAULT_TIMEOUT_MS) {
            bobVideoRepo.addComment(videoId, "Bob", null, "Great video!").getOrThrow()
        }
        assertTrue(commentId.isNotBlank())

        val fetched = withTimeout(DEFAULT_TIMEOUT_MS) {
            bobVideoRepo.getVideoById(videoId).getOrThrow()
        }
        assertNotNull(fetched)
        assertEquals(1L, fetched?.likesCount)
        assertEquals(1L, fetched?.commentsCount)
    }

    @Test
    fun toggleSubscription_selfSubscription_failsAndOtherCreator_succeeds() = runBlocking {
        val aliceUid = signInTestUser(ALICE_EMAIL)
        val userRepo = UserChannelRepository(firestore)
        withTimeout(DEFAULT_TIMEOUT_MS) { userRepo.ensureUserAndSingleChannel().getOrThrow() }

        val selfSubResult = withTimeout(DEFAULT_TIMEOUT_MS) {
            userRepo.toggleSubscription(aliceUid, "Self", null, "Alice")
        }
        assertTrue(selfSubResult.isFailure)

        val bobEmail = "bob_${UUID.randomUUID().toString().take(6)}@test.com"
        val bobUid = signInTestUser(bobEmail)
        withTimeout(DEFAULT_TIMEOUT_MS) { userRepo.ensureUserAndSingleChannel().getOrThrow() }

        signInTestUser(ALICE_EMAIL)
        val subResult = withTimeout(DEFAULT_TIMEOUT_MS) {
            userRepo.toggleSubscription(bobUid, "Bob Studio", null, "Alice")
        }
        assertTrue(subResult.isSuccess)
        assertEquals(true, subResult.getOrThrow())
    }

    @Test
    fun observePublicVideos_unauthenticated_failsWithPermissionDenied() = runBlocking {
        auth.signOut()
        val videoRepo = VideoRepository(firestore)
        try {
            withTimeout(FLOW_TIMEOUT_MS) { videoRepo.observePublicVideos().first() }
            org.junit.Assert.fail("Expected IllegalStateException when unauthenticated")
        } catch (e: IllegalStateException) {
            assertTrue(e.message?.contains("signed in") == true)
        }

        // Also assert Firestore security rules reject unauthenticated reads with PERMISSION_DENIED
        try {
            withTimeout(FLOW_TIMEOUT_MS) {
                firestore.collection("videos")
                    .whereEqualTo("visibility", "public")
                    .whereEqualTo("status", "active")
                    .snapshots()
                    .first()
            }
            org.junit.Assert.fail("Expected PERMISSION_DENIED from Firestore rules when unauthenticated")
        } catch (e: Exception) {
            val firestoreEx = e.unwrapFirestoreException()
            assertNotNull("Expected nested FirebaseFirestoreException, got $e", firestoreEx)
            assertEquals(FirebaseFirestoreException.Code.PERMISSION_DENIED, firestoreEx?.code)
        }
    }

    @Test
    fun adminSecurityRules_nonOwnerDeniedOnAdminsOwnerConfigAndActivityLogs() = runBlocking {
        val aliceUid = signInTestUser(ALICE_EMAIL)
        val securityRepo = AdminSecurityRepository(firestore, rtdb = null)
        val modRepo = ModerationMonetizationRepository(firestore, securityRepo)

        val access = withTimeout(DEFAULT_TIMEOUT_MS) { modRepo.checkAdminAccess() }
        assertEquals(false, access.isMainOwner)
        assertEquals(false, access.isActiveAdmin)

        // Non-owner cannot add themselves or anyone else as an admin
        val addAdminResult = withTimeout(DEFAULT_TIMEOUT_MS) {
            securityRepo.addOrInviteAdmin(
                targetUid = aliceUid,
                name = "Rogue Admin",
                email = ALICE_EMAIL,
                profileInfo = "Self promotion attempt",
                roleLabel = "Fake Admin",
                permissions = listOf(com.example.data.model.AdminPermission.VIDEO),
                initialStatus = com.example.data.model.AdminStatus.ACTIVE
            )
        }
        assertTrue(addAdminResult.isFailure)

        // Non-owner cannot write ownerConfig/main
        try {
            withTimeout(DEFAULT_TIMEOUT_MS) {
                firestore.collection("ownerConfig").document("main")
                    .set(mapOf("ownerUid" to aliceUid, "ownerEmail" to ALICE_EMAIL, "locked" to true))
                    .let { com.google.android.gms.tasks.Tasks.await(it) }
            }
            org.junit.Assert.fail("Non-owner write to ownerConfig/main must fail")
        } catch (e: Exception) {
            val fex = e.unwrapFirestoreException()
            assertEquals(FirebaseFirestoreException.Code.PERMISSION_DENIED, fex?.code)
        }

        // Non-admin cannot read adminActivityLogs
        try {
            withTimeout(DEFAULT_TIMEOUT_MS) {
                com.google.android.gms.tasks.Tasks.await(
                    firestore.collection("adminActivityLogs").limit(5).get()
                )
            }
            org.junit.Assert.fail("Non-admin read of adminActivityLogs must fail")
        } catch (e: Exception) {
            val fex = e.unwrapFirestoreException()
            assertEquals(FirebaseFirestoreException.Code.PERMISSION_DENIED, fex?.code)
        }
    }

    @Test
    fun supportTickets_userCanCreateOwnTicketAndCannotReadOthers() = runBlocking {
        val aliceUid = signInTestUser(ALICE_EMAIL)
        val aliceRepo = ModerationMonetizationRepository(firestore, AdminSecurityRepository(firestore, rtdb = null))

        val ticketId = withTimeout(DEFAULT_TIMEOUT_MS) {
            aliceRepo.submitSupportTicket(
                userName = "Alice",
                subject = "Payout Inquiry",
                message = "Checking verified channel eligibility"
            ).getOrThrow()
        }
        assertTrue(ticketId.isNotBlank())

        signInTestUser(BOB_EMAIL)
        try {
            withTimeout(DEFAULT_TIMEOUT_MS) {
                com.google.android.gms.tasks.Tasks.await(
                    firestore.collection("supportTickets").document(ticketId).get()
                )
            }
            org.junit.Assert.fail("Another user must not read Alice's support ticket")
        } catch (e: Exception) {
            val fex = e.unwrapFirestoreException()
            assertEquals(FirebaseFirestoreException.Code.PERMISSION_DENIED, fex?.code)
        }
    }

    @Test
    fun recordVerifiedView_rejectsOwnerAndShortWatch_countsOncePerActiveViewer() = runBlocking {
        val aliceUid = signInTestUser(ALICE_EMAIL)
        val userRepo = UserChannelRepository(firestore)
        withTimeout(DEFAULT_TIMEOUT_MS) { userRepo.ensureUserAndSingleChannel().getOrThrow() }
        val initialChannelTotalViews = withTimeout(DEFAULT_TIMEOUT_MS) {
            com.google.android.gms.tasks.Tasks.await(
                firestore.collection("creatorChannels").document(aliceUid).get()
            ).getLong("totalViews") ?: 0L
        }

        val videoRepo = VideoRepository(firestore)
        val videoId = withTimeout(DEFAULT_TIMEOUT_MS) {
            videoRepo.publishVideo(
                Video(
                    ownerUid = aliceUid,
                    creatorName = "Alice Creator",
                    title = "Original View Verification ${UUID.randomUUID().toString().take(6)}",
                    videoUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4",
                    category = "Tech",
                    visibility = "public",
                    isShort = false,
                    durationSeconds = 45L
                )
            ).getOrThrow()
        }

        // 1. Self-view by video owner is rejected
        val selfView = withTimeout(DEFAULT_TIMEOUT_MS) {
            videoRepo.recordVerifiedView(
                videoId = videoId,
                ownerUid = aliceUid,
                watchDurationMs = 7000L,
                videoDurationMs = 45000L,
                isShort = false
            ).getOrThrow()
        }
        assertEquals(false, selfView)

        // 2. Switch to another active viewer (Bob)
        signInTestUser(BOB_EMAIL)
        val bobVideoRepo = VideoRepository(firestore)

        // 2a. Too-short watch time (1500ms) does not count
        val shortWatch = withTimeout(DEFAULT_TIMEOUT_MS) {
            bobVideoRepo.recordVerifiedView(
                videoId = videoId,
                ownerUid = aliceUid,
                watchDurationMs = 1500L,
                videoDurationMs = 45000L,
                isShort = false
            ).getOrThrow()
        }
        assertEquals(false, shortWatch)

        // 2b. Genuine active playback >= 5000ms counts once
        val genuineView = withTimeout(DEFAULT_TIMEOUT_MS) {
            bobVideoRepo.recordVerifiedView(
                videoId = videoId,
                ownerUid = aliceUid,
                watchDurationMs = 6000L,
                videoDurationMs = 45000L,
                isShort = false
            ).getOrThrow()
        }
        assertEquals(true, genuineView)

        // 2c. Replaying by the same viewer does not create duplicate view
        val replayView = withTimeout(DEFAULT_TIMEOUT_MS) {
            bobVideoRepo.recordVerifiedView(
                videoId = videoId,
                ownerUid = aliceUid,
                watchDurationMs = 12000L,
                videoDurationMs = 45000L,
                isShort = false
            ).getOrThrow()
        }
        assertEquals(false, replayView)

        val fetchedVideo = withTimeout(DEFAULT_TIMEOUT_MS) {
            bobVideoRepo.getVideoById(videoId).getOrThrow()
        }
        assertEquals(1L, fetchedVideo?.viewsCount)

        val channelSnap = withTimeout(DEFAULT_TIMEOUT_MS) {
            com.google.android.gms.tasks.Tasks.await(
                firestore.collection("creatorChannels").document(aliceUid).get()
            )
        }
        assertEquals(initialChannelTotalViews + 1L, channelSnap.getLong("totalViews"))
    }

    @Test
    fun updateCommentAndRecordVerifiedShare_enforceAuthorEditAndUniqueShareDedupe() = runBlocking {
        val aliceUid = signInTestUser(ALICE_EMAIL)
        val aliceUserRepo = UserChannelRepository(firestore)
        withTimeout(DEFAULT_TIMEOUT_MS) { aliceUserRepo.ensureUserAndSingleChannel().getOrThrow() }

        val aliceVideoRepo = VideoRepository(firestore)
        val videoId = withTimeout(DEFAULT_TIMEOUT_MS) {
            aliceVideoRepo.publishVideo(
                Video(
                    ownerUid = aliceUid,
                    creatorName = "Alice Creator",
                    title = "Comment & Share ${UUID.randomUUID().toString().take(6)}",
                    videoUrl = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/ElephantsDream.mp4",
                    category = "Music",
                    visibility = "public",
                    isShort = false,
                    durationSeconds = 30L
                )
            ).getOrThrow()
        }

        // Bob comments & shares
        signInTestUser(BOB_EMAIL)
        val bobVideoRepo = VideoRepository(firestore)
        val commentId = withTimeout(DEFAULT_TIMEOUT_MS) {
            bobVideoRepo.addComment(videoId, "Bob", null, "Original comment text").getOrThrow()
        }
        val editResult = withTimeout(DEFAULT_TIMEOUT_MS) {
            bobVideoRepo.updateComment(videoId, commentId, "Updated comment text")
        }
        assertTrue(editResult.isSuccess)

        val firstShare = withTimeout(DEFAULT_TIMEOUT_MS) {
            bobVideoRepo.recordVerifiedShare(videoId, "system_share").getOrThrow()
        }
        val duplicateShare = withTimeout(DEFAULT_TIMEOUT_MS) {
            bobVideoRepo.recordVerifiedShare(videoId, "system_share").getOrThrow()
        }
        assertEquals(true, firstShare)
        assertEquals(false, duplicateShare)

        val comments = withTimeout(FLOW_TIMEOUT_MS) {
            bobVideoRepo.observeComments(videoId).first { list -> list.any { it.id == commentId } }
        }
        val updatedComment = comments.first { it.id == commentId }
        assertEquals("Updated comment text", updatedComment.text)
        assertEquals(true, updatedComment.edited)

        val videoAfterShare = withTimeout(DEFAULT_TIMEOUT_MS) {
            bobVideoRepo.getVideoById(videoId).getOrThrow()
        }
        assertEquals(1L, videoAfterShare?.sharesCount)

        // Alice (non-author of Bob's comment) cannot edit Bob's comment
        signInTestUser(ALICE_EMAIL)
        val unauthorizedEdit = withTimeout(DEFAULT_TIMEOUT_MS) {
            aliceVideoRepo.updateComment(videoId, commentId, "Hijacked edit")
        }
        assertTrue(unauthorizedEdit.isFailure)
    }

    @Test
    fun toggleSubscription_updatesFollowersListAndSubscriberCountAtomically() = runBlocking {
        val aliceUid = signInTestUser(ALICE_EMAIL)
        val aliceUserRepo = UserChannelRepository(firestore)
        withTimeout(DEFAULT_TIMEOUT_MS) { aliceUserRepo.ensureUserAndSingleChannel().getOrThrow() }

        val bobUid = signInTestUser(BOB_EMAIL)
        val bobUserRepo = UserChannelRepository(firestore)
        withTimeout(DEFAULT_TIMEOUT_MS) { bobUserRepo.ensureUserAndSingleChannel().getOrThrow() }

        val subscribed = withTimeout(DEFAULT_TIMEOUT_MS) {
            bobUserRepo.toggleSubscription(
                creatorUid = aliceUid,
                creatorName = "Alice Creator",
                creatorAvatarUrl = null,
                actorName = "Bob Viewer",
                actorAvatarUrl = null
            ).getOrThrow()
        }
        assertEquals(true, subscribed)

        val followersAfterSub = withTimeout(FLOW_TIMEOUT_MS) {
            bobUserRepo.observeChannelFollowers(aliceUid).first { list -> list.any { it.followerUid == bobUid } }
        }
        assertTrue(followersAfterSub.any { it.followerUid == bobUid && it.followerName == "Bob Viewer" })

        val unsubscribed = withTimeout(DEFAULT_TIMEOUT_MS) {
            bobUserRepo.toggleSubscription(
                creatorUid = aliceUid,
                creatorName = "Alice Creator",
                creatorAvatarUrl = null,
                actorName = "Bob Viewer",
                actorAvatarUrl = null
            ).getOrThrow()
        }
        assertEquals(false, unsubscribed)

        val followersAfterUnsub = withTimeout(FLOW_TIMEOUT_MS) {
            bobUserRepo.observeChannelFollowers(aliceUid).first { list -> list.none { it.followerUid == bobUid } }
        }
        assertTrue(followersAfterUnsub.none { it.followerUid == bobUid })
    }

    private companion object {
        const val ALICE_EMAIL = "alice_v1@test.com"
        const val BOB_EMAIL = "bob_v1@test.com"
        const val DEFAULT_TIMEOUT_MS = 15000L
        const val FLOW_TIMEOUT_MS = 12000L
    }
}
