package com.example.askfaculty.data.repository

import com.example.askfaculty.core.util.Constants
import com.example.askfaculty.domain.model.Notification
import com.example.askfaculty.domain.repository.NotificationRepository
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class NotificationRepositoryImpl @Inject constructor(
    private val auth: FirebaseAuth,
    private val firestore: FirebaseFirestore,
) : NotificationRepository {

    private val notifCol get() = firestore.collection(Constants.COLLECTION_NOTIFICATIONS)

    companion object {
        val DEMO_NOTIFICATIONS = listOf(
            Notification(
                id = "demo_notif_1",
                recipientId = "30456",
                title = "New Academic Doubt",
                body = "Aarav Sharma submitted a high priority doubt: 'Dijkstra with Fibonacci Heap'",
                type = Constants.NOTIF_NEW_DOUBT,
                doubtId = "demo_doubt_1",
                isRead = false,
                createdAt = Timestamp(System.currentTimeMillis() / 1000 - 3600, 0),
            ),
            Notification(
                id = "demo_notif_2",
                recipientId = "30456",
                title = "Student Follow-up",
                body = "Priya Patel replied to discussion thread on Distributed OS",
                type = Constants.NOTIF_FOLLOW_UP,
                doubtId = "demo_doubt_2",
                isRead = true,
                createdAt = Timestamp(System.currentTimeMillis() / 1000 - 14400, 0),
            ),
            Notification(
                id = "demo_notif_3",
                recipientId = "30456",
                title = "New Announcement in Space",
                body = "Midterm review session schedules published in CS 301",
                type = Constants.NOTIF_COMMUNITY,
                isRead = true,
                createdAt = Timestamp(System.currentTimeMillis() / 1000 - 86400, 0),
            ),
        )
    }

    override fun getNotifications(userId: String): Flow<List<Notification>> = callbackFlow {
        val currentUid = auth.currentUser?.uid
        if (currentUid == null || currentUid != userId) {
            trySend(emptyList())
            awaitClose {}
            return@callbackFlow
        }
        val reg = notifCol
            .whereEqualTo("recipientId", userId)
            .limit(50)
            .addSnapshotListener { snap, err ->
                if (err != null && snap == null) {
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                val list = snap?.documents?.mapNotNull { it.toNotification() }
                    ?.sortedByDescending { it.createdAt?.seconds ?: 0L }
                    ?: emptyList()
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    override suspend fun markAsRead(notificationId: String): Result<Unit> = runCatching {
        if (auth.currentUser == null) throw SecurityException("Authentication required")
        notifCol.document(notificationId)
            .update("isRead", true).await()
    }

    override suspend fun markAllAsRead(userId: String): Result<Unit> = runCatching {
        val currentUid = auth.currentUser?.uid ?: throw SecurityException("Authentication required")
        if (currentUid != userId) throw SecurityException("Unauthorized")
        val unread = notifCol.whereEqualTo("recipientId", userId)
            .whereEqualTo("isRead", false)
            .limit(500)
            .get().await()
        unread.documents.chunked(500).forEach { chunk ->
            val batch = firestore.batch()
            chunk.forEach { batch.update(it.reference, "isRead", true) }
            batch.commit().await()
        }
    }

    override fun getUnreadCount(userId: String): Flow<Int> = callbackFlow {
        val currentUid = auth.currentUser?.uid
        if (currentUid == null || currentUid != userId) {
            trySend(0)
            awaitClose {}
            return@callbackFlow
        }
        val reg = notifCol.whereEqualTo("recipientId", userId)
            .whereEqualTo("isRead", false)
            .limit(100)
            .addSnapshotListener { snap, err ->
                if (err != null && snap == null) {
                    trySend(0)
                    return@addSnapshotListener
                }
                trySend(snap?.size() ?: 0)
            }
        awaitClose { reg.remove() }
    }

    private fun com.google.firebase.firestore.DocumentSnapshot.toNotification(): Notification? {
        if (!exists()) return null
        return Notification(
            id          = id,
            recipientId = getString("recipientId") ?: "",
            type        = getString("type") ?: "",
            title       = getString("title") ?: "",
            body        = getString("body") ?: "",
            doubtId     = getString("doubtId") ?: "",
            communityId = getString("communityId") ?: "",
            senderId    = getString("senderId") ?: "",
            senderName  = getString("senderName") ?: "",
            isRead      = getBoolean("isRead") ?: false,
            createdAt   = getTimestamp("createdAt"),
        )
    }
}
