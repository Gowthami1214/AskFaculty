package com.example.askfaculty.presentation.student

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.askfaculty.core.util.Constants
import com.example.askfaculty.data.repository.CommunityRepositoryImpl
import com.example.askfaculty.domain.model.Community
import com.example.askfaculty.domain.model.Doubt
import com.example.askfaculty.domain.model.Post
import com.example.askfaculty.domain.model.StudentDashboardStats
import com.example.askfaculty.domain.model.User
import com.example.askfaculty.domain.repository.AuthRepository
import com.example.askfaculty.domain.repository.CommunityRepository
import com.example.askfaculty.domain.repository.DoubtRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

data class StudentHomeUiState(
    val isLoading: Boolean = true,
    val user: User? = null,
    val stats: StudentDashboardStats = StudentDashboardStats(),
    val recentAnsweredDoubts: List<Doubt> = emptyList(),
    val facultyAnnouncements: List<Post> = emptyList(),
    val trendingDiscussions: List<Post> = emptyList(),
    val joinedCommunities: List<Community> = emptyList(),
    val mySubjects: List<String> = Constants.DEFAULT_SUBJECTS.take(4),
    val error: String? = null,
)

@HiltViewModel
class StudentHomeViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    private val doubtRepository: DoubtRepository,
    private val communityRepository: CommunityRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(StudentHomeUiState())
    val uiState: StateFlow<StudentHomeUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null

    init {
        loadData()
    }

    fun loadData() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            authRepository.currentUser.collect { currentUser ->
                val user = currentUser ?: return@collect
                val subjects = if (user.subjects.isNotEmpty()) {
                    user.subjects
                } else {
                    Constants.subjectsForDepartment(user.department).take(4)
                }

                _uiState.update { it.copy(user = user, mySubjects = subjects, isLoading = false) }

                // Load stats without blocking the rest of the dashboard
                launch {
                    doubtRepository.getStudentStats(user.uid).onSuccess { s ->
                        _uiState.update { it.copy(stats = s) }
                    }
                }

                // Load recent answered doubts
                launch {
                    doubtRepository.getRecentAnsweredDoubts(5)
                        .catch { /* keep existing */ }
                        .collect { doubts ->
                            _uiState.update { it.copy(recentAnsweredDoubts = doubts) }
                        }
                }

                // Load joined communities and their posts concurrently
                launch {
                    val postJobs = mutableListOf<Job>()
                    val postsByCommunity = mutableMapOf<String, List<Post>>()

                    communityRepository.getJoinedCommunities(user.uid)
                        .catch { /* keep existing */ }
                        .collect { comms ->
                            val activeComms = if (comms.isNotEmpty()) {
                                comms
                            } else {
                                CommunityRepositoryImpl.IN_MEMORY_COMMUNITIES.take(2)
                            }
                            _uiState.update { it.copy(joinedCommunities = activeComms) }

                            postJobs.forEach { it.cancel() }
                            postJobs.clear()
                            postsByCommunity.clear()

                            activeComms.forEach { comm ->
                                val job = launch {
                                    communityRepository.getPosts(comm.id)
                                        .catch { /* skip inaccessible community */ }
                                        .collect { posts ->
                                            postsByCommunity[comm.id] = posts
                                            val allPosts = postsByCommunity.values.flatten()
                                            val announcements = allPosts
                                                .filter { it.isAnnouncement || it.isPinned }
                                                .distinctBy { it.id }
                                            val trending = allPosts
                                                .filter { !it.isAnnouncement }
                                                .sortedByDescending { it.helpfulCount }
                                                .distinctBy { it.id }
                                            _uiState.update { current ->
                                                current.copy(
                                                    facultyAnnouncements = announcements,
                                                    trendingDiscussions = trending.take(5),
                                                )
                                            }
                                        }
                                }
                                postJobs.add(job)
                            }
                        }
                }
            }
        }
    }

    fun refresh() = loadData()
}
