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
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AuthRepositoryImpl @Inject constructor(
    private val auth: FirebaseAuth,
    private val firestore: FirebaseFirestore,
) : AuthRepository {

    private val _demoUser = MutableStateFlow<User?>(null)

    companion object {
        val DEMO_FACULTY_USER = User(
            uid = "30456",
            name = "Prof. Meera Nair",
            email = "faculty.30456@askfaculty.edu",
            role = Constants.ROLE_FACULTY,
            designation = "Associate Professor",
            department = "Department of Computer Science & Engineering",
            college = "University College of Engineering",
            availability = Constants.AVAILABILITY_AVAILABLE,
            subjects = listOf(
                "Data Structures",
                "Design & Analysis of Algorithms",
                "Artificial Intelligence",
                "Operating Systems",
                "Database Systems"
            ),
            officeHours = listOf(
                OfficeHour("Monday", "10:00 AM", "12:00 PM"),
                OfficeHour("Wednesday", "02:00 PM", "04:00 PM"),
                OfficeHour("Friday", "11:00 AM", "01:00 PM"),
            ),
        )

        val DEMO_FACULTY_USER_2 = User(
            uid = "30457",
            name = "Dr. Rajesh Kumar",
            email = "faculty.30457@askfaculty.edu",
            role = Constants.ROLE_FACULTY,
            designation = "Professor & HOD",
            department = "Department of Computer Science & Engineering",
            college = "University College of Engineering",
            availability = Constants.AVAILABILITY_AVAILABLE,
            subjects = listOf(
                "Computer Networks",
                "Cloud Computing",
                "Distributed Systems",
                "Network Security"
            ),
            officeHours = listOf(
                OfficeHour("Tuesday", "11:00 AM", "01:00 PM"),
                OfficeHour("Thursday", "03:00 PM", "05:00 PM"),
            ),
        )

        val DEMO_STUDENT_USER = User(
            uid = "std_101",
            name = "Aarav Sharma",
            email = "student.22cs104@askfaculty.edu",
            role = Constants.ROLE_STUDENT,
            studentId = "22CS104",
            academicYear = "3rd Year",
            semester = "6th Semester",
            department = "Department of Computer Science & Engineering",
            college = "University College of Engineering",
            subjects = listOf(
                "Data Structures",
                "Design & Analysis of Algorithms",
                "Operating Systems",
                "Database Systems"
            ),
            joinedCommunities = listOf("demo_comm_1", "demo_comm_2"),
            bookmarks = listOf("demo_doubt_1"),
        )
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override val currentUser: Flow<User?> = _demoUser.flatMapLatest { demo ->
        if (demo != null) {
            flowOf<User?>(demo)
        } else {
            callbackFlow<User?> {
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
        }
    }

    override suspend fun login(email: String, password: String): Result<User> = runCatching {
        val trimmed = email.trim()
        val result = auth.signInWithEmailAndPassword(trimmed, password).await()
        val uid = result.user?.uid ?: throw Exception("Authentication failed")
        val snap = firestore.collection(Constants.COLLECTION_USERS).document(uid).get().await()
        val user = snap.toUser() ?: throw Exception("User profile not found in database")
        _demoUser.value = null
        user
    }

    override suspend fun loginWithFacultyId(facultyId: String, password: String): Result<User> = runCatching {
        val trimmed = facultyId.trim()
        val isSeededFaculty = trimmed == "30456" && password == "Gow@1415"
        val authEmail = if (trimmed.contains("@")) trimmed else "faculty.${trimmed}@askfaculty.edu"

        val uid = try {
            signInOrProvisionSeededAccount(
                email = authEmail,
                password = password,
                canAutoProvision = isSeededFaculty,
                templateUser = DEMO_FACULTY_USER.copy(email = authEmail),
            )
        } catch (e: Exception) {
            if (isSeededFaculty) {
                auth.signOut()
                _demoUser.value = DEMO_FACULTY_USER
                return@runCatching DEMO_FACULTY_USER
            }
            throw e
        }

        val userDocRef = firestore.collection(Constants.COLLECTION_USERS).document(uid)
        val snap = userDocRef.get().await()
        val user = snap.toUser() ?: run {
            if (trimmed == "30456") {
                val seeded = DEMO_FACULTY_USER.copy(
                    uid = uid,
                    email = authEmail,
                    createdAt = Timestamp.now(),
                    updatedAt = Timestamp.now(),
                )
                userDocRef.set(userToMap(seeded)).await()
                seeded
            } else {
                throw Exception("Faculty profile not found in database")
            }
        }

        if (user.role != Constants.ROLE_FACULTY) {
            auth.signOut()
            throw Exception("Access restricted. This account is not registered as a faculty member.")
        }
        _demoUser.value = null
        user
    }

    override suspend fun loginWithStudentId(studentId: String, password: String): Result<User> = runCatching {
        val trimmed = studentId.trim()
        val authEmail = if (trimmed.contains("@")) trimmed else "student.${trimmed.lowercase()}@askfaculty.edu"

        val isSeededStudent = trimmed.equals("22CS104", ignoreCase = true) && password == "Student@123"
        if (isSeededStudent) {
            return@runCatching try {
                val uid = signInOrProvisionSeededAccount(
                    email = authEmail,
                    password = password,
                    canAutoProvision = true,
                    templateUser = DEMO_STUDENT_USER.copy(email = authEmail),
                )
                val snap = firestore.collection(Constants.COLLECTION_USERS).document(uid).get().await()
                val user = snap.toUser() ?: DEMO_STUDENT_USER.copy(uid = uid, email = authEmail)
                _demoUser.value = null
                user
            } catch (_: Exception) {
                auth.signOut()
                _demoUser.value = DEMO_STUDENT_USER
                DEMO_STUDENT_USER
            }
        }

        try {
            val result = auth.signInWithEmailAndPassword(authEmail, password).await()
            val uid = result.user?.uid ?: throw Exception("Authentication failed")
            val snap = firestore.collection(Constants.COLLECTION_USERS).document(uid).get().await()
            val user = snap.toUser() ?: throw Exception("Student profile not found in database")
            if (user.role != Constants.ROLE_STUDENT) {
                auth.signOut()
                throw Exception("Access restricted. This account is registered as a faculty member.")
            }
            _demoUser.value = null
            user
        } catch (e: Exception) {
            val isCredentialMiss = e is FirebaseAuthInvalidUserException ||
                (e is FirebaseAuthException && e.errorCode in setOf("ERROR_INVALID_CREDENTIAL", "ERROR_USER_NOT_FOUND"))
            if (trimmed.contains("@") || !isCredentialMiss) {
                throw e
            }

            // Also try searching by studentId field in Firestore without masking the auth error
            val studentDoc = try {
                firestore.collection(Constants.COLLECTION_USERS)
                    .whereEqualTo("studentId", trimmed.uppercase())
                    .whereEqualTo("role", Constants.ROLE_STUDENT)
                    .limit(1)
                    .get().await()
                    .documents
                    .firstOrNull()
            } catch (_: Exception) {
                null
            }

            if (studentDoc != null) {
                val email = studentDoc.getString("email") ?: authEmail
                auth.signInWithEmailAndPassword(email, password).await()
                val user = studentDoc.toUser() ?: throw Exception("Student profile not found in database")
                _demoUser.value = null
                return@runCatching user
            }
            throw e
        }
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
            try {
                authResult.user?.sendEmailVerification()
            } catch (_: Exception) {}
            authResult.user?.uid ?: throw Exception("Registration failed")
        } catch (collision: FirebaseAuthUserCollisionException) {
            // Recover if a prior registration created the Auth account but failed before writing the Firestore profile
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
            role = Constants.ROLE_STUDENT,
            studentId = trimmedId,
            department = department.ifBlank { "Computer Science & Engineering" },
            academicYear = academicYear.ifBlank { "3rd Year" },
            college = "University College of Engineering",
            subjects = listOf(
                "Data Structures",
                "Design & Analysis of Algorithms",
                "Operating Systems",
                "Database Systems"
            ),
            joinedCommunities = listOf("demo_comm_1"),
            createdAt = Timestamp.now(),
            updatedAt = Timestamp.now(),
        )

        firestore.collection(Constants.COLLECTION_USERS).document(uid).set(userToMap(newUser)).await()
        _demoUser.value = null
        newUser
    }

    private suspend fun signInOrProvisionSeededAccount(
        email: String,
        password: String,
        canAutoProvision: Boolean,
        templateUser: User,
    ): String {
        return try {
            val result = auth.signInWithEmailAndPassword(email, password).await()
            result.user?.uid ?: throw Exception("Authentication failed")
        } catch (e: Exception) {
            if (!canAutoProvision) throw e
            val created = try {
                auth.createUserWithEmailAndPassword(email, password).await()
            } catch (createErr: Exception) {
                // If user already existed (e.g. wrong password or another auth error), surface original error
                if (e is FirebaseAuthInvalidUserException) throw createErr else throw e
            }
            val uid = created.user?.uid ?: throw Exception("Account provisioning failed")
            val seeded = templateUser.copy(
                uid = uid,
                email = email,
                createdAt = Timestamp.now(),
                updatedAt = Timestamp.now(),
            )
            firestore.collection(Constants.COLLECTION_USERS).document(uid).set(userToMap(seeded)).await()
            uid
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
        _demoUser.value = null
        auth.signOut()
    }

    override suspend fun sendPasswordReset(email: String): Result<Unit> = runCatching {
        auth.sendPasswordResetEmail(email.trim()).await()
    }

    override suspend fun sendPasswordResetForFacultyId(facultyId: String): Result<Unit> = runCatching {
        val trimmed = facultyId.trim()
        if (trimmed == "30456") {
            return@runCatching
        }
        val authEmail = if (trimmed.contains("@")) trimmed else "faculty.${trimmed}@askfaculty.edu"
        auth.sendPasswordResetEmail(authEmail).await()
    }

    override suspend fun sendPasswordResetForStudentId(studentId: String): Result<Unit> = runCatching {
        val trimmed = studentId.trim()
        if (trimmed.equals("22CS104", ignoreCase = true)) {
            return@runCatching
        }
        val authEmail = if (trimmed.contains("@")) trimmed else "student.${trimmed.lowercase()}@askfaculty.edu"
        auth.sendPasswordResetEmail(authEmail).await()
    }

    override suspend fun getFacultyProfile(uid: String): Result<User> = runCatching {
        if (_demoUser.value?.uid == uid || uid == "30456") {
            return@runCatching _demoUser.value ?: DEMO_FACULTY_USER
        }
        if (uid == "30457") {
            return@runCatching DEMO_FACULTY_USER_2
        }
        val snap = firestore.collection(Constants.COLLECTION_USERS).document(uid).get().await()
        snap.toUser() ?: throw Exception("Profile not found")
    }

    override suspend fun getAllFaculty(): Result<List<User>> = runCatching {
        try {
            val snap = firestore.collection(Constants.COLLECTION_USERS)
                .whereEqualTo("role", Constants.ROLE_FACULTY)
                .get().await()
            val list = snap.documents.mapNotNull { it.toUser() }
            if (list.isNotEmpty()) return@runCatching list
        } catch (_: Exception) {}
        listOf(DEMO_FACULTY_USER, DEMO_FACULTY_USER_2)
    }

    override suspend fun updateFcmToken(uid: String, token: String): Result<Unit> = runCatching {
        if (uid == "30456" || uid.startsWith("std_")) return@runCatching
        firestore.collection(Constants.COLLECTION_USERS).document(uid)
            .set(mapOf("fcmToken" to token), SetOptions.merge()).await()
    }

    override fun isLoggedIn(): Boolean = _demoUser.value != null || auth.currentUser != null

    override suspend fun loginAsDemo(role: String): Result<User> = runCatching {
        auth.signOut()
        val user = when (role) {
            Constants.ROLE_FACULTY -> DEMO_FACULTY_USER
            else -> DEMO_STUDENT_USER
        }
        _demoUser.value = user
        user
    }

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
            role = getString("role") ?: Constants.ROLE_FACULTY,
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
