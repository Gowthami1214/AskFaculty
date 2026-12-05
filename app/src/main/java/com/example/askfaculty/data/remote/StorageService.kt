package com.example.askfaculty.data.remote

import android.content.Context
import android.net.Uri
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageMetadata
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class StorageService @Inject constructor(
    @ApplicationContext private val context: Context,
    private val storage: FirebaseStorage,
) {
    data class UploadProgress(val progress: Float, val downloadUrl: String? = null, val error: String? = null)

    companion object {
        private const val MAX_ATTACHMENT_BYTES = 10L * 1024L * 1024L
        private val ALLOWED_MIME_PREFIXES = listOf(
            "image/jpeg", "image/png", "image/webp", "image/gif",
            "application/pdf", "text/plain",
            "application/msword",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        )

        internal fun sanitizePathSegment(raw: String): String {
            return raw.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                .replace("..", "_")
                .trim('.', '_')
                .ifBlank { "file" }
                .take(100)
        }
    }

    fun uploadFile(uri: Uri, path: String, fileName: String): Flow<UploadProgress> = callbackFlow {
        val cleanPath = path.split("/")
            .filter { it.isNotBlank() && it != "." && it != ".." }
            .joinToString("/") { sanitizePathSegment(it) }
        val cleanFile = sanitizePathSegment(fileName)

        val mimeType = context.contentResolver.getType(uri)
        if (mimeType != null && mimeType !in ALLOWED_MIME_PREFIXES) {
            val err = SecurityException("Unsupported file type: $mimeType")
            trySend(UploadProgress(0f, error = err.message))
            close(err)
            return@callbackFlow
        }

        val metadata = StorageMetadata.Builder()
            .apply { if (mimeType != null) setContentType(mimeType) }
            .build()

        val ref = storage.reference.child("$cleanPath/$cleanFile")
        val task = ref.putFile(uri, metadata)
        task.addOnProgressListener { snapshot ->
            val total = snapshot.totalByteCount
            val progress = if (total > 0L) snapshot.bytesTransferred.toFloat() / total.toFloat() else 0f
            trySend(UploadProgress(progress))
        }
        task.addOnSuccessListener {
            ref.downloadUrl
                .addOnSuccessListener { url ->
                    trySend(UploadProgress(1f, url.toString()))
                    close()
                }
                .addOnFailureListener { e ->
                    trySend(UploadProgress(0f, error = e.message ?: "Failed to retrieve download URL"))
                    close(e)
                }
        }
        task.addOnFailureListener { e ->
            trySend(UploadProgress(0f, error = e.message ?: "Upload failed"))
            close(e)
        }
        awaitClose { task.cancel() }
    }

    suspend fun uploadBytes(bytes: ByteArray, path: String, fileName: String, contentType: String = "image/jpeg"): Result<String> = runCatching {
        require(bytes.isNotEmpty() && bytes.size <= MAX_ATTACHMENT_BYTES) {
            "File size must be between 1 byte and 10 MB"
        }
        require(contentType in ALLOWED_MIME_PREFIXES) { "Unsupported content type: $contentType" }
        val cleanPath = path.split("/")
            .filter { it.isNotBlank() && it != "." && it != ".." }
            .joinToString("/") { sanitizePathSegment(it) }
        val cleanFile = sanitizePathSegment(fileName)
        val metadata = StorageMetadata.Builder().setContentType(contentType).build()
        val ref = storage.reference.child("$cleanPath/$cleanFile")
        ref.putBytes(bytes, metadata).await()
        ref.downloadUrl.await().toString()
    }

    suspend fun deleteFile(url: String): Result<Unit> = runCatching {
        val bucket = storage.reference.bucket
        require(url.startsWith("https://firebasestorage.googleapis.com/") || url.startsWith("gs://$bucket/")) {
            "Invalid storage URL"
        }
        storage.getReferenceFromUrl(url).delete().await()
    }
}
