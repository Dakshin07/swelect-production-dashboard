package com.example.data.remote

import android.content.Context
import com.example.R
import com.example.model.Station
import com.example.security.PasswordHasher
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class AuthAndAdminRepository(
    private val db: FirebaseFirestore
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth = Firebase.auth

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("Please connect your Google account first.")
    }

    suspend fun loginWithPortalCredentials(
        rawUsernameOrId: String,
        password: String
    ): Result<PortalSession> {
        val user = auth.currentUser
            ?: return Result.failure(IllegalStateException("Connect your Google account before logging in."))
        val username = rawUsernameOrId.trim()
        if (username.isEmpty()) {
            return Result.failure(IllegalArgumentException("Enter your User ID or Username."))
        }
        if (password.isEmpty()) {
            return Result.failure(IllegalArgumentException("Enter your password."))
        }

        return if (username.equals(MASTER_ADMIN_USER_ID, ignoreCase = true)) {
            loginMasterAdmin(user.uid, user.email.orEmpty(), user.isEmailVerified, password)
        } else {
            loginManagedEmployee(user.uid, username, password)
        }
    }

    private suspend fun loginMasterAdmin(
        uid: String,
        email: String,
        emailVerified: Boolean,
        password: String
    ): Result<PortalSession> {
        val docPath = "app_config/master_admin"
        return try {
            val snap = db.collection("app_config").document("master_admin").get().await()
            if (!snap.exists()) {
                if (!emailVerified || email != BOOTSTRAP_MASTER_EMAIL) {
                    return Result.failure(
                        IllegalStateException("Master Admin SHPV-001 must be initialized from the authorized owner Google account.")
                    )
                }
                if (password.length < 6) {
                    return Result.failure(IllegalArgumentException("Password must be at least 6 characters."))
                }
                val hashed = PasswordHasher.hashPassword(password)
                val payload = mapOf(
                    "userId" to MASTER_ADMIN_USER_ID,
                    "passwordHash" to hashed.hashBase64,
                    "passwordSalt" to hashed.saltBase64,
                    "ownerUid" to uid,
                    "ownerEmail" to email,
                    "claimedAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                db.collection("app_config").document("master_admin").set(payload).await()
                ensureDefaultGlobalSettings(uid)
            } else {
                val cfg = snap.toObject(
                    MasterAdminConfigDoc::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ) ?: return Result.failure(IllegalStateException("Master Admin config corrupted."))
                val isOwner = cfg.ownerUid == uid || (emailVerified && email == BOOTSTRAP_MASTER_EMAIL)
                if (!isOwner) {
                    return Result.failure(
                        IllegalStateException("Master Admin SHPV-001 is bound to a different authorized account.")
                    )
                }
                if (!PasswordHasher.verifyPassword(password, cfg.passwordHash, cfg.passwordSalt)) {
                    return Result.failure(
                        IllegalStateException("Invalid Master Admin credentials. Check User ID and password.")
                    )
                }
                ensureDefaultGlobalSettings(uid)
            }

            Result.success(
                PortalSession(
                    firebaseUid = uid,
                    firebaseEmail = email,
                    portalUsername = MASTER_ADMIN_USER_ID,
                    employeeName = "Master Admin",
                    employeeId = MASTER_ADMIN_USER_ID,
                    department = "SHPV Operations",
                    designation = "Master Administrator",
                    role = UserRole.MASTER_ADMIN
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, docPath)
            Result.failure(IllegalStateException(friendlyFirestoreMessage(e, "Master Admin login failed.")))
        }
    }

    private suspend fun ensureDefaultGlobalSettings(uid: String) {
        val ref = db.collection("app_config").document("global_settings")
        val snap = runCatching { ref.get().await() }.getOrNull()
        if (snap == null || !snap.exists()) {
            val defaultTargets = Station.entries.associate { stn ->
                stn.name to List(stn.unitCount) { "" }
            }
            val payload = mapOf(
                "plantName" to "SWELECT SHPV Plant",
                "defaultCellPrice" to "",
                "allowSampleLoader" to true,
                "stationTargets" to defaultTargets,
                "updatedByUid" to uid,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            runCatching { ref.set(payload).await() }
        }
        syncMemberDirectory(uid)
    }

    fun observeMemberDirectory(): Flow<MemberDirectoryDoc> = flow {
        requireUserId()
        val docRef = db.collection("app_config").document("member_directory")
        emitAll(
            docRef.snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(
                            MemberDirectoryDoc::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        ) ?: MemberDirectoryDoc()
                    } else {
                        MemberDirectoryDoc()
                    }
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    if (fsErr != null && auth.currentUser != null) {
                        handleFirestoreError(fsErr, OperationType.GET, docRef.path)
                    }
                    emit(MemberDirectoryDoc())
                }
        )
    }

    suspend fun syncMemberDirectory(adminUid: String) {
        runCatching {
            val masterOwnerUid = db.collection("app_config").document("master_admin").get().await()
                .getString("ownerUid")
                .orEmpty()
                .ifBlank { adminUid }
            val userSnaps = db.collection("users").get().await()
            val users = userSnaps.toObjects(ManagedUserDoc::class.java)
            val approvedUsers = users.filter {
                it.enabled && it.status == AccountStatus.APPROVED.name && it.uid.isNotBlank()
            }
            val memberUids = (listOf(masterOwnerUid, adminUid) + approvedUsers.map { it.uid })
                .filter { it.isNotBlank() }
                .distinct()
                .take(50)
            val adminUids = (listOf(masterOwnerUid, adminUid) + approvedUsers
                .filter { it.role == UserRole.ADMIN.name }
                .map { it.uid })
                .filter { it.isNotBlank() }
                .distinct()
                .take(20)

            val dirRef = db.collection("app_config").document("member_directory")
            val payload = mapOf(
                "memberUids" to memberUids,
                "adminUids" to adminUids,
                "updatedByUid" to adminUid,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            val existing = dirRef.get().await()
            if (existing.exists()) {
                dirRef.update(payload).await()
            } else {
                dirRef.set(payload).await()
            }
        }
    }

    private suspend fun loginManagedEmployee(
        uid: String,
        username: String,
        password: String
    ): Result<PortalSession> {
        val userPath = "users/$uid"
        return try {
            val userSnap = db.collection("users").document(uid).get().await()
            if (userSnap.exists()) {
                val doc = userSnap.toObject(
                    ManagedUserDoc::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ) ?: return Result.failure(IllegalStateException("Unable to load user profile."))

                if (!doc.username.equals(username, ignoreCase = true)) {
                    return Result.failure(
                        IllegalStateException("Invalid username or password for this Google account.")
                    )
                }
                if (doc.status == AccountStatus.REJECTED.name) {
                    return Result.failure(
                        IllegalStateException("Your access request was rejected by the Master Admin.")
                    )
                }
                if (!doc.enabled || doc.status == AccountStatus.DISABLED.name) {
                    return Result.failure(
                        IllegalStateException("Your account is disabled. Please contact Master Admin.")
                    )
                }
                if (doc.status != AccountStatus.APPROVED.name) {
                    return Result.failure(
                        IllegalStateException("Your account is not approved yet.")
                    )
                }
                if (!PasswordHasher.verifyPassword(password, doc.passwordHash, doc.passwordSalt)) {
                    return Result.failure(
                        IllegalStateException("Invalid username or password.")
                    )
                }

                return Result.success(
                    PortalSession(
                        firebaseUid = uid,
                        firebaseEmail = doc.email,
                        portalUsername = doc.username,
                        employeeName = doc.employeeName,
                        employeeId = doc.employeeId,
                        department = doc.department,
                        designation = doc.designation,
                        role = UserRole.fromRaw(doc.role)
                    )
                )
            }

            // Check if a login request exists for status feedback
            val reqSnap = db.collection("login_requests").document(uid).get().await()
            if (reqSnap.exists()) {
                val req = reqSnap.toObject(
                    LoginRequestDoc::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
                return when (RequestStatus.fromRaw(req?.status)) {
                    RequestStatus.PENDING -> Result.failure(
                        IllegalStateException("Your login request is still pending Master Admin approval.")
                    )
                    RequestStatus.REJECTED -> Result.failure(
                        IllegalStateException(
                            "Your login request was rejected${req?.adminNote?.takeIf { it.isNotBlank() }?.let { ": $it" } ?: "."}"
                        )
                    )
                    RequestStatus.APPROVED -> Result.failure(
                        IllegalStateException("Account setup incomplete. Contact Master Admin.")
                    )
                }
            }

            Result.failure(
                IllegalStateException("Account not found or not approved yet. Use REQUEST LOGIN to apply for access.")
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, userPath)
            Result.failure(IllegalStateException(friendlyFirestoreMessage(e, "Login failed.")))
        }
    }

    suspend fun submitLoginRequest(
        employeeName: String,
        employeeId: String,
        department: String,
        designation: String,
        mobileNumber: String,
        username: String,
        password: String,
        confirmPassword: String,
        requestedRole: UserRole,
        reasonMessage: String
    ): Result<Unit> {
        val user = auth.currentUser
            ?: return Result.failure(IllegalStateException("Connect your Google account first."))

        val cleanName = employeeName.trim()
        val cleanEmpId = employeeId.trim()
        val cleanDept = department.trim()
        val cleanDesig = designation.trim()
        val cleanMobile = mobileNumber.trim()
        val cleanUsername = username.trim()
        val cleanReason = reasonMessage.trim()

        if (cleanName.length !in 2..80) return Result.failure(IllegalArgumentException("Employee Name must be 2–80 characters."))
        if (cleanEmpId.length !in 2..40) return Result.failure(IllegalArgumentException("Employee ID must be 2–40 characters."))
        if (cleanDept.length !in 2..60) return Result.failure(IllegalArgumentException("Department must be 2–60 characters."))
        if (cleanDesig.length !in 2..60) return Result.failure(IllegalArgumentException("Designation must be 2–60 characters."))
        if (cleanMobile.length !in 7..20) return Result.failure(IllegalArgumentException("Enter a valid Mobile Number (7–20 digits)."))
        if (cleanUsername.length !in 3..40) return Result.failure(IllegalArgumentException("Username must be 3–40 characters."))
        if (cleanUsername.equals(MASTER_ADMIN_USER_ID, ignoreCase = true)) {
            return Result.failure(IllegalArgumentException("Username SHPV-001 is reserved for Master Admin."))
        }
        if (password.length < 6) return Result.failure(IllegalArgumentException("Password must be at least 6 characters."))
        if (password != confirmPassword) return Result.failure(IllegalArgumentException("Password and Confirm Password do not match."))
        if (cleanReason.length !in 1..500) return Result.failure(IllegalArgumentException("Reason / Request Message is required (max 500 chars)."))

        val safeRole = if (requestedRole == UserRole.MASTER_ADMIN) UserRole.VIEWER else requestedRole
        val hashed = PasswordHasher.hashPassword(password)
        val docRef = db.collection("login_requests").document(user.uid)

        return try {
            val existing = docRef.get().await()
            if (existing.exists()) {
                val updatePayload = mapOf(
                    "employeeName" to cleanName,
                    "employeeId" to cleanEmpId,
                    "department" to cleanDept,
                    "designation" to cleanDesig,
                    "mobileNumber" to cleanMobile,
                    "username" to cleanUsername,
                    "passwordHash" to hashed.hashBase64,
                    "passwordSalt" to hashed.saltBase64,
                    "requestedRole" to safeRole.name,
                    "reasonMessage" to cleanReason,
                    "status" to RequestStatus.PENDING.name,
                    "adminNote" to "",
                    "passwordResetRequested" to false,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(updatePayload).await()
            } else {
                val createPayload = mapOf(
                    "requesterUid" to user.uid,
                    "requesterEmail" to user.email.orEmpty().take(120),
                    "employeeName" to cleanName,
                    "employeeId" to cleanEmpId,
                    "department" to cleanDept,
                    "designation" to cleanDesig,
                    "mobileNumber" to cleanMobile,
                    "username" to cleanUsername,
                    "passwordHash" to hashed.hashBase64,
                    "passwordSalt" to hashed.saltBase64,
                    "requestedRole" to safeRole.name,
                    "reasonMessage" to cleanReason,
                    "status" to RequestStatus.PENDING.name,
                    "adminNote" to "",
                    "passwordResetRequested" to false,
                    "requestedAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(createPayload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docRef.path)
            Result.failure(IllegalStateException(friendlyFirestoreMessage(e, "Failed to submit login request.")))
        }
    }

    suspend fun requestPasswordReset(username: String): Result<String> {
        val user = auth.currentUser
            ?: return Result.failure(IllegalStateException("Connect your Google account first."))
        val clean = username.trim()
        if (clean.isEmpty()) {
            return Result.failure(IllegalArgumentException("Enter your Username first."))
        }
        if (clean.equals(MASTER_ADMIN_USER_ID, ignoreCase = true)) {
            return Result.failure(
                IllegalStateException("Master Admin SHPV-001 password can be changed from Admin Settings once signed in.")
            )
        }

        return try {
            val userRef = db.collection("users").document(user.uid)
            val userSnap = userRef.get().await()
            if (userSnap.exists()) {
                val doc = userSnap.toObject(ManagedUserDoc::class.java)
                if (doc != null && doc.username.equals(clean, ignoreCase = true)) {
                    userRef.update(
                        mapOf(
                            "passwordResetRequested" to true,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                    return Result.success("Password reset request sent to Master Admin.")
                }
            }

            val reqRef = db.collection("login_requests").document(user.uid)
            val reqSnap = reqRef.get().await()
            if (reqSnap.exists()) {
                val req = reqSnap.toObject(LoginRequestDoc::class.java)
                if (req != null && req.username.equals(clean, ignoreCase = true)) {
                    reqRef.update(
                        mapOf(
                            "passwordResetRequested" to true,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                    return Result.success("Password reset request flagged for Master Admin review.")
                }
            }

            Result.failure(IllegalStateException("No matching account found for username '$clean'."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/${user.uid}")
            Result.failure(IllegalStateException(friendlyFirestoreMessage(e, "Could not request password reset.")))
        }
    }

    fun observeGlobalSettings(): Flow<GlobalSettingsDoc> = flow {
        requireUserId()
        val docRef = db.collection("app_config").document("global_settings")
        emitAll(
            docRef.snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(
                            GlobalSettingsDoc::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        ) ?: GlobalSettingsDoc()
                    } else {
                        GlobalSettingsDoc()
                    }
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    if (fsErr != null && auth.currentUser != null) {
                        handleFirestoreError(fsErr, OperationType.GET, docRef.path)
                    }
                    emit(GlobalSettingsDoc())
                }
        )
    }

    fun observeLoginRequests(): Flow<List<LoginRequestDoc>> = flow {
        val uid = requireUserId()
        val col = db.collection("login_requests")
        emitAll(
            col.snapshots()
                .map { snap ->
                    snap.toObjects(
                        LoginRequestDoc::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.requestedAt?.seconds ?: 0L }
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    if (fsErr != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(fsErr, OperationType.LIST, col.path)
                    }
                    throw error
                }
        )
    }

    fun observeManagedUsers(): Flow<List<ManagedUserDoc>> = flow {
        val uid = requireUserId()
        val col = db.collection("users")
        emitAll(
            col.snapshots()
                .map { snap ->
                    snap.toObjects(
                        ManagedUserDoc::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedBy { it.employeeName.lowercase() }
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    if (fsErr != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(fsErr, OperationType.LIST, col.path)
                    }
                    throw error
                }
        )
    }

    suspend fun approveLoginRequest(
        request: LoginRequestDoc,
        assignedRole: UserRole,
        adminNote: String
    ): Result<Unit> {
        val adminUid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val safeRole = if (assignedRole == UserRole.MASTER_ADMIN) UserRole.VIEWER else assignedRole
        val userRef = db.collection("users").document(request.requesterUid)
        val reqRef = db.collection("login_requests").document(request.requesterUid)

        return try {
            val existingUser = userRef.get().await()
            if (existingUser.exists()) {
                userRef.update(
                    mapOf(
                        "employeeName" to request.employeeName,
                        "employeeId" to request.employeeId,
                        "department" to request.department,
                        "designation" to request.designation,
                        "mobileNumber" to request.mobileNumber,
                        "username" to request.username,
                        "email" to request.requesterEmail,
                        "passwordHash" to request.passwordHash,
                        "passwordSalt" to request.passwordSalt,
                        "role" to safeRole.name,
                        "status" to AccountStatus.APPROVED.name,
                        "enabled" to true,
                        "passwordResetRequested" to false,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                userRef.set(
                    mapOf(
                        "uid" to request.requesterUid,
                        "employeeName" to request.employeeName,
                        "employeeId" to request.employeeId,
                        "department" to request.department,
                        "designation" to request.designation,
                        "mobileNumber" to request.mobileNumber,
                        "username" to request.username,
                        "email" to request.requesterEmail,
                        "passwordHash" to request.passwordHash,
                        "passwordSalt" to request.passwordSalt,
                        "role" to safeRole.name,
                        "status" to AccountStatus.APPROVED.name,
                        "enabled" to true,
                        "masterAdmin" to false,
                        "passwordResetRequested" to false,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            reqRef.update(
                mapOf(
                    "status" to RequestStatus.APPROVED.name,
                    "requestedRole" to safeRole.name,
                    "adminNote" to adminNote.trim().take(300),
                    "passwordResetRequested" to false,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            syncAdminMarker(request.requesterUid, request.username, safeRole == UserRole.ADMIN, adminUid)
            syncMemberDirectory(adminUid)
            syncMemberOnAllReports(request.requesterUid, add = true, actorUid = adminUid)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, userRef.path)
            Result.failure(IllegalStateException(friendlyFirestoreMessage(e, "Failed to approve request.")))
        }
    }

    suspend fun rejectLoginRequest(
        request: LoginRequestDoc,
        adminNote: String
    ): Result<Unit> {
        val adminUid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val reqRef = db.collection("login_requests").document(request.requesterUid)
        val userRef = db.collection("users").document(request.requesterUid)

        return try {
            reqRef.update(
                mapOf(
                    "status" to RequestStatus.REJECTED.name,
                    "adminNote" to adminNote.trim().take(300),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            val userSnap = userRef.get().await()
            if (userSnap.exists()) {
                userRef.update(
                    mapOf(
                        "status" to AccountStatus.REJECTED.name,
                        "enabled" to false,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            runCatching { db.collection("admins").document(request.requesterUid).delete().await() }
            syncMemberDirectory(adminUid)
            syncMemberOnAllReports(request.requesterUid, add = false, actorUid = adminUid)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, reqRef.path)
            Result.failure(IllegalStateException(friendlyFirestoreMessage(e, "Failed to reject request.")))
        }
    }

    suspend fun editLoginRequest(
        requesterUid: String,
        employeeName: String,
        employeeId: String,
        department: String,
        designation: String,
        mobileNumber: String,
        username: String,
        requestedRole: UserRole,
        adminNote: String
    ): Result<Unit> {
        try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val cleanName = employeeName.trim()
        val cleanEmpId = employeeId.trim()
        val cleanDept = department.trim()
        val cleanDesig = designation.trim()
        val cleanMobile = mobileNumber.trim()
        val cleanUsername = username.trim()
        if (cleanName.length !in 2..80 || cleanEmpId.length !in 2..40 || cleanUsername.length !in 3..40) {
            return Result.failure(IllegalArgumentException("Check required field lengths."))
        }
        if (cleanUsername.equals(MASTER_ADMIN_USER_ID, ignoreCase = true)) {
            return Result.failure(IllegalArgumentException("Username SHPV-001 is reserved."))
        }
        val safeRole = if (requestedRole == UserRole.MASTER_ADMIN) UserRole.VIEWER else requestedRole
        val reqRef = db.collection("login_requests").document(requesterUid)
        return try {
            reqRef.update(
                mapOf(
                    "employeeName" to cleanName,
                    "employeeId" to cleanEmpId,
                    "department" to cleanDept,
                    "designation" to cleanDesig,
                    "mobileNumber" to cleanMobile,
                    "username" to cleanUsername,
                    "requestedRole" to safeRole.name,
                    "adminNote" to adminNote.trim().take(300),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, reqRef.path)
            Result.failure(IllegalStateException(friendlyFirestoreMessage(e, "Failed to update request.")))
        }
    }

    suspend fun updateManagedUser(
        uid: String,
        employeeName: String,
        employeeId: String,
        department: String,
        designation: String,
        mobileNumber: String,
        username: String,
        role: UserRole,
        enabled: Boolean
    ): Result<Unit> {
        val adminUid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val cleanUsername = username.trim()
        if (cleanUsername.equals(MASTER_ADMIN_USER_ID, ignoreCase = true)) {
            return Result.failure(IllegalArgumentException("Username SHPV-001 is reserved."))
        }
        val safeRole = if (role == UserRole.MASTER_ADMIN) UserRole.VIEWER else role
        val nextStatus = if (enabled) AccountStatus.APPROVED.name else AccountStatus.DISABLED.name
        val userRef = db.collection("users").document(uid)

        return try {
            userRef.update(
                mapOf(
                    "employeeName" to employeeName.trim().take(80),
                    "employeeId" to employeeId.trim().take(40),
                    "department" to department.trim().take(60),
                    "designation" to designation.trim().take(60),
                    "mobileNumber" to mobileNumber.trim().take(20),
                    "username" to cleanUsername.take(40),
                    "role" to safeRole.name,
                    "enabled" to enabled,
                    "status" to nextStatus,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            syncAdminMarker(uid, cleanUsername, enabled && safeRole == UserRole.ADMIN, adminUid)
            syncMemberDirectory(adminUid)
            syncMemberOnAllReports(uid, add = enabled, actorUid = adminUid)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, userRef.path)
            Result.failure(IllegalStateException(friendlyFirestoreMessage(e, "Failed to update user.")))
        }
    }

    suspend fun resetManagedUserPassword(uid: String, newPassword: String): Result<Unit> {
        try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        if (newPassword.length < 6) {
            return Result.failure(IllegalArgumentException("Password must be at least 6 characters."))
        }
        val hashed = PasswordHasher.hashPassword(newPassword)
        val userRef = db.collection("users").document(uid)
        return try {
            userRef.update(
                mapOf(
                    "passwordHash" to hashed.hashBase64,
                    "passwordSalt" to hashed.saltBase64,
                    "passwordResetRequested" to false,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, userRef.path)
            Result.failure(IllegalStateException(friendlyFirestoreMessage(e, "Failed to reset user password.")))
        }
    }

    suspend fun deleteManagedUser(uid: String): Result<Unit> {
        val adminUid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val userRef = db.collection("users").document(uid)
        return try {
            syncMemberOnAllReports(uid, add = false, actorUid = adminUid)
            runCatching { db.collection("admins").document(uid).delete().await() }
            userRef.delete().await()
            runCatching { db.collection("login_requests").document(uid).delete().await() }
            syncMemberDirectory(adminUid)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, userRef.path)
            Result.failure(IllegalStateException(friendlyFirestoreMessage(e, "Failed to delete user.")))
        }
    }

    suspend fun saveGlobalSettings(
        plantName: String,
        defaultCellPrice: String,
        allowSampleLoader: Boolean,
        stationTargets: Map<String, List<String>>
    ): Result<Unit> {
        val adminUid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val cleanName = plantName.trim().ifBlank { "SWELECT SHPV Plant" }.take(80)
        val sanitizedTargets = Station.entries.associate { stn ->
            val list = stationTargets[stn.name].orEmpty()
            stn.name to List(stn.unitCount) { idx -> list.getOrElse(idx) { "" }.take(20) }
        }
        val docRef = db.collection("app_config").document("global_settings")
        val payload = mapOf(
            "plantName" to cleanName,
            "defaultCellPrice" to defaultCellPrice.trim().take(20),
            "allowSampleLoader" to allowSampleLoader,
            "stationTargets" to sanitizedTargets,
            "updatedByUid" to adminUid,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        return try {
            val snap = docRef.get().await()
            if (snap.exists()) {
                docRef.update(payload).await()
            } else {
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docRef.path)
            Result.failure(IllegalStateException(friendlyFirestoreMessage(e, "Failed to save settings.")))
        }
    }

    suspend fun updateMasterAdminPassword(currentPassword: String, newPassword: String): Result<Unit> {
        try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        if (newPassword.length < 6) {
            return Result.failure(IllegalArgumentException("New password must be at least 6 characters."))
        }
        val docRef = db.collection("app_config").document("master_admin")
        return try {
            val snap = docRef.get().await()
            val cfg = snap.toObject(MasterAdminConfigDoc::class.java)
                ?: return Result.failure(IllegalStateException("Master Admin config not found."))
            if (!PasswordHasher.verifyPassword(currentPassword, cfg.passwordHash, cfg.passwordSalt)) {
                return Result.failure(IllegalArgumentException("Current Master Admin password is incorrect."))
            }
            val hashed = PasswordHasher.hashPassword(newPassword)
            docRef.update(
                mapOf(
                    "passwordHash" to hashed.hashBase64,
                    "passwordSalt" to hashed.saltBase64,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            Result.failure(IllegalStateException(friendlyFirestoreMessage(e, "Failed to update Master Admin password.")))
        }
    }

    private suspend fun syncAdminMarker(
        uid: String,
        username: String,
        isAdmin: Boolean,
        grantedByUid: String
    ) {
        val markerRef = db.collection("admins").document(uid)
        runCatching {
            if (isAdmin) {
                val snap = markerRef.get().await()
                if (snap.exists()) {
                    markerRef.update(
                        mapOf("username" to username, "grantedByUid" to grantedByUid)
                    ).await()
                } else {
                    markerRef.set(
                        mapOf(
                            "uid" to uid,
                            "username" to username,
                            "grantedByUid" to grantedByUid,
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            } else {
                markerRef.delete().await()
            }
        }
    }

    private suspend fun syncMemberOnAllReports(targetUid: String, add: Boolean, actorUid: String) {
        runCatching {
            val snaps = db.collection("saved_shifts").get().await()
            for (doc in snaps.documents) {
                val existingMembers = (doc.get("memberUids") as? List<*>)
                    ?.mapNotNull { it as? String }
                    ?: emptyList()
                val next = if (add) {
                    (existingMembers + targetUid).distinct().take(50)
                } else {
                    existingMembers.filter { it != targetUid }
                }
                if (next != existingMembers) {
                    doc.reference.update(
                        mapOf(
                            "memberUids" to next,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }
        }
        runCatching {
            val reportSnaps = db.collection("production_reports").get().await()
            for (doc in reportSnaps.documents) {
                val existingMembers = (doc.get("memberUids") as? List<*>)
                    ?.mapNotNull { it as? String }
                    ?: emptyList()
                val next = if (add) {
                    (existingMembers + targetUid).distinct().take(50)
                } else {
                    existingMembers.filter { it != targetUid }
                }
                if (next != existingMembers) {
                    doc.reference.update(
                        mapOf(
                            "memberUids" to next,
                            "updatedByUid" to actorUid,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }
        }
    }
}
