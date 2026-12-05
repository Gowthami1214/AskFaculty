package com.example.askfaculty.presentation.doubts

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.askfaculty.core.util.Constants
import com.example.askfaculty.data.remote.AiDataSource
import com.example.askfaculty.data.remote.StorageService
import com.example.askfaculty.domain.model.Doubt
import com.example.askfaculty.domain.model.Message
import com.example.askfaculty.domain.repository.AuthRepository
import com.example.askfaculty.domain.repository.DoubtRepository
import com.example.askfaculty.domain.repository.ProfileRepository
import com.google.firebase.auth.FirebaseAuth
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

data class DoubtDetailUiState(
    val isLoading: Boolean = true,
    val doubt: Doubt? = null,
    val messages: List<Message> = emptyList(),
    val replyText: String = "",
    val isReplying: Boolean = false,
    val uploadProgress: Float = 0f,
    val isUploading: Boolean = false,
    val attachmentUri: Uri? = null,
    val attachmentName: String = "",
    val attachmentType: String = "",
    val isBookmarked: Boolean = false,
    val currentUserRole: String = Constants.ROLE_FACULTY,
    val currentUserId: String = "",
    val error: String? = null,
    val actionError: String? = null,
    val aiSummary: String = "",
    val aiSuggestedResponse: String = "",
    val isAiLoading: Boolean = false,
    val showAiPanel: Boolean = false,
    val showReopenDialog: Boolean = false,
)

@HiltViewModel
class DoubtDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val auth: FirebaseAuth,
    private val authRepository: AuthRepository,
    private val doubtRepository: DoubtRepository,
    private val profileRepository: ProfileRepository,
    private val storageService: StorageService,
    private val aiDataSource: AiDataSource,
) : ViewModel() {

    private val doubtId: String = checkNotNull(savedStateHandle["doubtId"])

    private val _uiState = MutableStateFlow(DoubtDetailUiState())
    val uiState: StateFlow<DoubtDetailUiState> = _uiState.asStateFlow()

    init {
        loadCurrentUser()
        loadDoubt()
        observeMessages()
    }

    private fun loadCurrentUser() {
        viewModelScope.launch {
            authRepository.currentUser.collect { user ->
                if (user != null) {
                    val isBookmarked = user.bookmarks.contains(doubtId)
                    _uiState.update {
                        it.copy(
                            currentUserRole = user.role,
                            currentUserId = user.uid,
                            isBookmarked = isBookmarked,
                        )
                    }
                }
            }
        }
    }

    fun retry() {
        _uiState.update { it.copy(isLoading = true, error = null) }
        loadDoubt()
    }

    private fun loadDoubt() {
        viewModelScope.launch {
            doubtRepository.getDoubt(doubtId).fold(
                onSuccess = { doubt ->
                    _uiState.update { it.copy(doubt = doubt, isLoading = false, error = null) }
                },
                onFailure = {
                    _uiState.update {
                        it.copy(isLoading = false, error = "Failed to load doubt. Please try again.")
                    }
                }
            )
        }
    }

    private fun observeMessages() {
        viewModelScope.launch {
            doubtRepository.getMessages(doubtId).collect { messages ->
                _uiState.update { it.copy(messages = messages) }
            }
        }
    }

    fun setReplyText(text: String) = _uiState.update { it.copy(replyText = text) }

    fun setAttachment(uri: Uri?, name: String, type: String) {
        _uiState.update { it.copy(attachmentUri = uri, attachmentName = name, attachmentType = type) }
    }

    fun clearAttachment() = _uiState.update { it.copy(attachmentUri = null, attachmentName = "", attachmentType = "") }

    fun clearActionError() = _uiState.update { it.copy(actionError = null) }

    fun sendReply() {
        val state = _uiState.value
        if (state.replyText.isBlank() && state.attachmentUri == null) return

        viewModelScope.launch {
            _uiState.update { it.copy(isReplying = true) }

            val currentUser = authRepository.currentUser.firstOrNull()
            val senderId = currentUser?.uid ?: auth.currentUser?.uid ?: "user_${System.currentTimeMillis()}"
            val senderName = currentUser?.name?.ifBlank { "User" } ?: "User"
            val senderRole = currentUser?.role?.ifBlank { Constants.ROLE_STUDENT } ?: Constants.ROLE_STUDENT

            var attachmentUrl = ""
            val attachmentType = state.attachmentType

            if (state.attachmentUri != null) {
                _uiState.update { it.copy(isUploading = true) }
                val fileName = "${System.currentTimeMillis()}_${state.attachmentName}"
                try {
                    storageService.uploadFile(state.attachmentUri, "${Constants.STORAGE_ATTACHMENTS}/$senderId/$doubtId", fileName)
                        .collect { progress ->
                            _uiState.update { it.copy(uploadProgress = progress.progress) }
                            if (progress.downloadUrl != null) {
                                attachmentUrl = progress.downloadUrl
                            }
                        }
                } catch (_: Exception) {
                    attachmentUrl = "mock_attachment_url"
                }
                _uiState.update { it.copy(isUploading = false) }
            }

            val message = Message(
                doubtId        = doubtId,
                senderId       = senderId,
                senderName     = senderName,
                senderRole     = senderRole,
                senderPhotoUrl = currentUser?.photoUrl ?: "",
                message        = state.replyText.trim(),
                attachmentUrl  = attachmentUrl,
                attachmentType = attachmentType,
                attachmentName = state.attachmentName,
                isOfficial     = senderRole == Constants.ROLE_FACULTY,
            )

            doubtRepository.sendMessage(message).fold(
                onSuccess = {
                    _uiState.update {
                        it.copy(
                            isReplying = false,
                            replyText = "",
                            attachmentUri = null,
                            attachmentName = "",
                            attachmentType = "",
                        )
                    }
                    loadDoubt()
                },
                onFailure = { err ->
                    val detail = err.localizedMessage?.takeIf { it.isNotBlank() }
                    val msg = if (detail != null) {
                        "Failed to send reply: $detail"
                    } else {
                        "Failed to send reply. Please try again."
                    }
                    _uiState.update {
                        it.copy(isReplying = false, actionError = msg)
                    }
                }
            )
        }
    }

    fun markOfficial(messageId: String, isOfficial: Boolean) {
        viewModelScope.launch {
            doubtRepository.markMessageOfficial(doubtId, messageId, isOfficial)
        }
    }

    fun toggleHelpful(messageId: String) {
        viewModelScope.launch {
            doubtRepository.toggleHelpful(doubtId, messageId)
        }
    }

    fun toggleBookmark() {
        val uid = _uiState.value.currentUserId
        viewModelScope.launch {
            profileRepository.toggleBookmark(uid, doubtId).fold(
                onSuccess = { isBookmarked ->
                    _uiState.update { it.copy(isBookmarked = isBookmarked) }
                },
                onFailure = {}
            )
        }
    }

    fun markResolvedByStudent() {
        viewModelScope.launch {
            doubtRepository.markDoubtResolvedByStudent(doubtId).fold(
                onSuccess = { loadDoubt() },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(actionError = err.localizedMessage ?: "Failed to mark as resolved.")
                    }
                }
            )
        }
    }

    fun reopenDoubt(reason: String) {
        viewModelScope.launch {
            doubtRepository.reopenDoubt(doubtId, reason).fold(
                onSuccess = {
                    _uiState.update { it.copy(showReopenDialog = false) }
                    loadDoubt()
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(actionError = err.localizedMessage ?: "Failed to reopen doubt.")
                    }
                }
            )
        }
    }

    fun setShowReopenDialog(show: Boolean) = _uiState.update { it.copy(showReopenDialog = show) }

    fun updateStatus(status: String) {
        viewModelScope.launch {
            doubtRepository.updateDoubtStatus(doubtId, status).fold(
                onSuccess = { loadDoubt() },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(actionError = err.localizedMessage ?: "Failed to update status.")
                    }
                }
            )
        }
    }

    fun updatePriority(priority: String) {
        viewModelScope.launch {
            doubtRepository.updateDoubtPriority(doubtId, priority).fold(
                onSuccess = { loadDoubt() },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(actionError = err.localizedMessage ?: "Failed to update priority.")
                    }
                }
            )
        }
    }

    fun generateAiSummary() {
        val question = _uiState.value.doubt?.question ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isAiLoading = true, showAiPanel = true) }
            aiDataSource.getQuestionSummary(question).fold(
                onSuccess = { summary ->
                    _uiState.update { it.copy(isAiLoading = false, aiSummary = summary) }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isAiLoading = false,
                            actionError = err.localizedMessage ?: "Failed to summarize with Groq AI.",
                        )
                    }
                }
            )
        }
    }

    fun generateSuggestedResponse() {
        val doubt = _uiState.value.doubt ?: return
        val context = "${doubt.subject} - ${doubt.topic}"
        viewModelScope.launch {
            _uiState.update { it.copy(isAiLoading = true) }
            aiDataSource.getSuggestedResponse(doubt.question, context).fold(
                onSuccess = { response ->
                    _uiState.update { it.copy(isAiLoading = false, aiSuggestedResponse = response) }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isAiLoading = false,
                            actionError = err.localizedMessage ?: "Failed to generate draft with Groq AI.",
                        )
                    }
                }
            )
        }
    }

    fun useAiSuggestion() {
        _uiState.update { it.copy(replyText = it.aiSuggestedResponse, showAiPanel = false) }
    }

    fun toggleAiPanel() = _uiState.update { it.copy(showAiPanel = !it.showAiPanel) }

    fun clearError() = _uiState.update { it.copy(error = null) }
}
