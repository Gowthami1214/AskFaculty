package com.example.askfaculty.data.repository

import com.example.askfaculty.core.util.Constants
import com.example.askfaculty.domain.model.OfficeHour
import com.example.askfaculty.domain.model.User
import com.example.askfaculty.domain.repository.AuthRepository
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AuthRepositoryImpl @Inject constructor(
    private val auth: FirebaseAuth,
    private val firestore: FirebaseFirestore,
    private val functions: FirebaseFunctions,
) : AuthRepository {

    override val currentUser: Flow<User?> = callbackFlow {
        var userDocReg: ListenerRegistration? = null
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            userDocReg?.remove()
            userDocReg = null
            val fbUser = firebaseAuth.currentUser
            if (fbUser == null) {
                trySend(null)
            } else {
                userDocReg = firestore.collection(Constants.COLLECTION_USERS)
                    .document(fbUser.uid)
                    .addSnapshotListener { snap, err ->
                        if (err != null && snap == null) {
                            trySend(null)
                            return@addSnapshotListener
                        }
                        trySend(snap?.toUser())
                    }
            }
        }
        auth.addAuthStateListener(listener)
        awaitClose {
            userDocReg?.remove()
            auth.removeAuthStateListener(listener)
        }
    }

    override suspend fun login(email: String, password: String): Result<User> = runCatching {
        val trimmed = email.trim()
        val result = auth.signInWithEmailAndPassword(trimmed, password).await()
        val uid = result.user?.uid ?: throw Exception("Authentication failed")
        val snap = firestore.collection(Constants.COLLECTION_USERS).document(uid).get().await()
        val user = snap.toUser() ?: throw Exception("User profile not found in database")
        syncFcmToken(uid)
        user
    }

    override suspend fun loginWithFacultyId(facultyId: String, password: String): Result<User> = runCatching {
        val trimmed = facultyId.trim()
        val authEmail = if (trimmed.contains("@")) {
            trimmed
        } else {
            resolveEmailById(trimmed, Constants.ROLE_FACULTY) ?: "faculty.${trimmed}@askfaculty.edu"
        }

        val result = auth.signInWithEmailAndPassword(authEmail, password).await()
        val uid = result.user?.uid ?: throw Exception("Authentication failed")
        val snap = firestore.collection(Constants.COLLECTION_USERS).document(uid).get().await()
        val user = snap.toUser() ?: throw Exception("Faculty profile not found in database")

        if (user.role != Constants.ROLE_FACULTY) {
            auth.signOut()
            throw Exception("Access restricted. This account is not registered as a faculty member.")
        }
        syncFcmToken(uid)
        user
    }

    override suspend fun loginWithStudentId(studentId: String, password: String): Result<User> = runCatching {
        val trimmed = studentId.trim()
        val authEmail = if (trimmed.contains("@")) {
            trimmed
        } else {
            resolveEmailById(trimmed, Constants.ROLE_STUDENT) ?: "student.${trimmed.lowercase()}@askfaculty.edu"
        }

        val result = auth.signInWithEmailAndPassword(authEmail, password).await()
        val uid = result.user?.uid ?: throw Exception("Authentication failed")
        val snap = firestore.collection(Constants.COLLECTION_USERS).document(uid).get().await()
        val user = snap.toUser() ?: throw Exception("Student profile not found in database")
        if (user.role != Constants.ROLE_STUDENT) {
            auth.signOut()
            throw Exception("Access restricted. This account is registered as a faculty member.")
        }
        syncFcmToken(uid)
        user
    }

    override suspend fun registerStudent(
        name: String,
        studentId: String,
        email: String,
        department: String,
        academicYear: String,
        password: String,
    ): Result<User> = runCatching {
        val trimmedEmail = email.trim()
        val trimmedId = studentId.trim().uppercase()
        val trimmedName = name.trim()

        val uid = try {
            val authResult = auth.createUserWithEmailAndPassword(trimmedEmail, password).await()
            runCatching { authResult.user?.sendEmailVerification()?.await() }
            authResult.user?.uid ?: throw Exception("Registration failed")
        } catch (collision: FirebaseAuthUserCollisionException) {
            val existingResult = try {
                auth.signInWithEmailAndPassword(trimmedEmail, password).await()
            } catch (_: Exception) {
                throw collision
            }
            val existingUid = existingResult.user?.uid ?: throw collision
            val existingProfile = firestore.collection(Constants.COLLECTION_USERS).document(existingUid).get().await()
            if (existingProfile.exists()) {
                auth.signOut()
                throw collision
            }
            existingUid
        }

        val resolvedDept = department.ifBlank { "Computer Science & Engineering" }
        val newUser = User(
            uid = uid,
            name = trimmedName,
            email = trimmedEmail,
            role = Constants.ROLE_STUDENT,
            studentId = trimmedId,
            department = resolvedDept,
            academicYear = academicYear.ifBlank { "3rd Year" },
            college = "University College of Engineering",
            subjects = Constants.subjectsForDepartment(resolvedDept).take(4),
            joinedCommunities = emptyList(),
            createdAt = Timestamp.now(),
            updatedAt = Timestamp.now(),
        )

        firestore.collection(Constants.COLLECTION_USERS).document(uid).set(userToMap(newUser)).await()
        syncFcmToken(uid)
        newUser
    }

    override suspend fun registerFaculty(
        name: String,
        facultyId: String,
        email: String,
        department: String,
        designation: String,
        subjects: List<String>,
        officeHours: List<OfficeHour>,
        password: String,
    ): Result<User> = runCatching {
        val trimmedEmail = email.trim()
        val trimmedId = facultyId.trim()
        val trimmedName = name.trim()

        val uid = try {
            val authResult = auth.createUserWithEmailAndPassword(trimmedEmail, password).await()
            runCatching { authResult.user?.sendEmailVerification()?.await() }
            authResult.user?.uid ?: throw Exception("Registration failed")
        } catch (collision: FirebaseAuthUserCollisionException) {
            val existingResult = try {
                auth.signInWithEmailAndPassword(trimmedEmail, password).await()
            } catch (_: Exception) {
                throw collision
            }
            val existingUid = existingResult.user?.uid ?: throw collision
            val existingProfile = firestore.collection(Constants.COLLECTION_USERS).document(existingUid).get().await()
            if (existingProfile.exists()) {
                auth.signOut()
                throw collision
            }
            existingUid
        }

        val newUser = User(
            uid = uid,
            name = trimmedName,
            email = trimmedEmail,
            role = Constants.ROLE_FACULTY,
            studentId = trimmedId,
            designation = designation.ifBlank { "Assistant Professor" },
            department = department.ifBlank { "Computer Science & Engineering" },
            college = "University College of Engineering",
            availability = Constants.AVAILABILITY_AVAILABLE,
            subjects = subjects.ifEmpty { Constants.subjectsForDepartment(department).take(4) },
            officeHours = officeHours,
            createdAt = Timestamp.now(),
            updatedAt = Timestamp.now(),
        )

        firestore.collection(Constants.COLLECTION_USERS).document(uid).set(userToMap(newUser)).await()
        syncFcmToken(uid)
        newUser
    }

    private suspend fun resolveEmailById(identifier: String, role: String): String? {
        return runCatching {
            val res = functions.getHttpsCallable("lookupLoginEmail")
                .call(hashMapOf("identifier" to identifier, "role" to role))
                .await()
            (res.getData() as? Map<*, *>)?.get("email") as? String
        }.getOrNull()
    }

    private suspend fun syncFcmToken(uid: String) {
        runCatching {
            val token = FirebaseMessaging.getInstance().token.await()
            if (token.isNotBlank()) {
                updateFcmToken(uid, token)
            }
        }
    }

    private fun userToMap(user: User): Map<String, Any?> = mapOf(
        "name"              to user.name,
        "email"             to user.email,
        "role"              to user.role,
        "studentId"         to user.studentId,
        "academicYear"      to user.academicYear,
        "semester"          to user.semester,
        "designation"       to user.designation,
        "department"        to user.department,
        "college"           to user.college,
        "photoUrl"          to user.photoUrl,
        "subjects"          to user.subjects,
        "joinedCommunities" to user.joinedCommunities,
        "bookmarks"         to user.bookmarks,
        "availability"      to user.availability,
        "officeHours"       to user.officeHours.map {
            mapOf("day" to it.day, "startTime" to it.startTime, "endTime" to it.endTime)
        },
        "createdAt"         to (user.createdAt ?: Timestamp.now()),
        "updatedAt"         to (user.updatedAt ?: Timestamp.now()),
    )

    override suspend fun logout() {
        val uid = auth.currentUser?.uid
        if (uid != null) {
            runCatching {
                firestore.collection(Constants.COLLECTION_USERS).document(uid)
                    .update("fcmToken", FieldValue.delete())
                    .await()
            }
        }
        DoubtRepositoryImpl.clearCaches()
        CommunityRepositoryImpl.clearCaches()
        ProfileRepositoryImpl.clearCaches()
        auth.signOut()
    }

    override suspend fun deleteAccount(): Result<Unit> = runCatching {
        if (auth.currentUser == null) throw SecurityException("Authentication required")
        functions.getHttpsCallable("deleteUserAccount").call(emptyMap<String, Any>()).await()
        DoubtRepositoryImpl.clearCaches()
        CommunityRepositoryImpl.clearCaches()
        ProfileRepositoryImpl.clearCaches()
        auth.signOut()
    }

    override suspend fun sendPasswordReset(email: String): Result<Unit> = runCatching {
        auth.sendPasswordResetEmail(email.trim()).await()
    }

    override suspend fun sendPasswordResetForFacultyId(facultyId: String): Result<Unit> = runCatching {
        val trimmed = facultyId.trim()
        val authEmail = if (trimmed.contains("@")) {
            trimmed
        } else {
            resolveEmailById(trimmed, Constants.ROLE_FACULTY) ?: "faculty.${trimmed}@askfaculty.edu"
        }
        auth.sendPasswordResetEmail(authEmail).await()
    }

    override suspend fun sendPasswordResetForStudentId(studentId: String): Result<Unit> = runCatching {
        val trimmed = studentId.trim()
        val authEmail = if (trimmed.contains("@")) {
            trimmed
        } else {
            resolveEmailById(trimmed, Constants.ROLE_STUDENT) ?: "student.${trimmed.lowercase()}@askfaculty.edu"
        }
        auth.sendPasswordResetEmail(authEmail).await()
    }

    override suspend fun getFacultyProfile(uid: String): Result<User> = runCatching {
        val snap = firestore.collection(Constants.COLLECTION_USERS).document(uid).get().await()
        snap.toUser() ?: throw Exception("Profile not found")
    }

    override suspend fun getAllFaculty(): Result<List<User>> = runCatching {
        val snap = firestore.collection(Constants.COLLECTION_USERS)
            .whereEqualTo("role", Constants.ROLE_FACULTY)
            .get().await()
        snap.documents.mapNotNull { it.toUser() }
    }

    override suspend fun updateFcmToken(uid: String, token: String): Result<Unit> = runCatching {
        val currentUid = auth.currentUser?.uid ?: throw SecurityException("Not authenticated")
        if (currentUid != uid) throw SecurityException("Cannot update another user's FCM token")
        firestore.collection(Constants.COLLECTION_USERS).document(uid)
            .set(mapOf("fcmToken" to token), SetOptions.merge()).await()
    }

    override fun isLoggedIn(): Boolean = auth.currentUser != null

    private fun DocumentSnapshot.toUser(): User? {
        if (!exists()) return null
        @Suppress("UNCHECKED_CAST")
        val officeHoursRaw = get("officeHours") as? List<Map<String, Any>> ?: emptyList()
        val officeHours = officeHoursRaw.map {
            OfficeHour(
                day = it["day"] as? String ?: "",
                startTime = it["startTime"] as? String ?: "",
                endTime = it["endTime"] as? String ?: "",
            )
        }
        @Suppress("UNCHECKED_CAST")
        val subjectsRaw = get("subjects") as? List<String> ?: emptyList()
        @Suppress("UNCHECKED_CAST")
        val joinedCommunitiesRaw = get("joinedCommunities") as? List<String> ?: emptyList()
        @Suppress("UNCHECKED_CAST")
        val bookmarksRaw = get("bookmarks") as? List<String> ?: emptyList()

        return User(
            uid = id,
            name = getString("name") ?: "",
            email = getString("email") ?: "",
            role = getString("role") ?: Constants.ROLE_STUDENT,
            studentId = getString("studentId") ?: "",
            academicYear = getString("academicYear") ?: "",
            semester = getString("semester") ?: "",
            designation = getString("designation") ?: "",
            department = getString("department") ?: "",
            college = getString("college") ?: "",
            photoUrl = getString("photoUrl") ?: "",
            subjects = subjectsRaw,
            joinedCommunities = joinedCommunitiesRaw,
            bookmarks = bookmarksRaw,
            fcmToken = getString("fcmToken") ?: "",
            availability = getString("availability") ?: Constants.AVAILABILITY_AVAILABLE,
            officeHours = officeHours,
            createdAt = getTimestamp("createdAt"),
            updatedAt = getTimestamp("updatedAt"),
        )
    }
}
