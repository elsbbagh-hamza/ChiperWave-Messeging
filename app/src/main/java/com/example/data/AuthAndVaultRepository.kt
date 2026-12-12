package com.example.data

import android.content.Context
import com.example.R
import com.example.security.CryptoEngine
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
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
import java.util.UUID

class AuthAndVaultRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    fun observeVaultProfile(userId: String): Flow<UserVaultProfile?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { snapshot ->
                    if (!snapshot.exists()) null
                    else snapshot.toObject(UserVaultProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun registerVaultProfile(
        displayName: String,
        rawPhoneNumber: String,
        password: String,
        statusText: String = "End-to-end encrypted"
    ): Result<UserVaultProfile> {
        val currentUid = auth.currentUser?.uid ?: "unauthenticated"
        val userPath = "users/$currentUid"
        return try {
            val uid = requireUserId()
            val cleanName = displayName.trim().take(50)
            require(cleanName.isNotEmpty()) { "Display name is required" }
            val normalizedPhone = CryptoEngine.normalizePhone(rawPhoneNumber)
            require(normalizedPhone.length in 5..24) { "Enter a valid phone number" }
            require(password.length >= 6) { "Vault password must be at least 6 characters" }

            val phoneHash = CryptoEngine.hashPhone(normalizedPhone)
            val salt = CryptoEngine.generateSaltBase64()
            val passwordHash = CryptoEngine.hashPassword(password, salt)
            val (pubKeyB64, fingerprint) = CryptoEngine.deriveIdentityKeyMaterial(uid, normalizedPhone, password)

            val userRef = db.collection("users").document(uid)
            val existing = userRef.get().await()

            if (existing.exists()) {
                val updates = mapOf(
                    "displayName" to cleanName,
                    "phoneNumber" to normalizedPhone,
                    "phoneHash" to phoneHash,
                    "passwordSalt" to salt,
                    "passwordHash" to passwordHash,
                    "publicKeyFingerprint" to fingerprint,
                    "publicKeyBase64" to pubKeyB64,
                    "statusText" to statusText.trim().take(120),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                userRef.update(updates).await()
            } else {
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to cleanName,
                    "phoneNumber" to normalizedPhone,
                    "phoneHash" to phoneHash,
                    "passwordSalt" to salt,
                    "passwordHash" to passwordHash,
                    "publicKeyFingerprint" to fingerprint,
                    "publicKeyBase64" to pubKeyB64,
                    "statusText" to statusText.trim().take(120),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                userRef.set(payload).await()
            }

            // Upsert directory entry keyed by phoneHash (zero raw phone PII exposed)
            val dirRef = db.collection("directory").document(phoneHash)
            val dirSnapshot = dirRef.get().await()
            if (dirSnapshot.exists() && dirSnapshot.getString("ownerId") == uid) {
                dirRef.update(
                    mapOf(
                        "displayName" to cleanName,
                        "publicKeyBase64" to pubKeyB64,
                        "publicKeyFingerprint" to fingerprint,
                        "maskedPhone" to CryptoEngine.maskPhone(normalizedPhone),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else if (!dirSnapshot.exists()) {
                dirRef.set(
                    mapOf(
                        "ownerId" to uid,
                        "displayName" to cleanName,
                        "publicKeyBase64" to pubKeyB64,
                        "publicKeyFingerprint" to fingerprint,
                        "maskedPhone" to CryptoEngine.maskPhone(normalizedPhone),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            val saved = userRef.get().await()
                .toObject(UserVaultProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: UserVaultProfile(
                    userId = uid,
                    displayName = cleanName,
                    phoneNumber = normalizedPhone,
                    phoneHash = phoneHash,
                    passwordSalt = salt,
                    passwordHash = passwordHash,
                    publicKeyFingerprint = fingerprint,
                    publicKeyBase64 = pubKeyB64,
                    statusText = statusText
                )
            Result.success(saved)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, userPath)
            Result.failure(e)
        }
    }

    fun verifyVaultUnlock(
        profile: UserVaultProfile,
        rawPhoneInput: String,
        passwordInput: String
    ): Boolean {
        val normalizedInput = CryptoEngine.normalizePhone(rawPhoneInput)
        if (normalizedInput != profile.phoneNumber) return false
        return CryptoEngine.verifyPassword(passwordInput, profile.passwordSalt, profile.passwordHash)
    }

    suspend fun lookupPeerByPhone(rawPhone: String): Result<DirectoryEntry?> {
        val normalized = CryptoEngine.normalizePhone(rawPhone)
        val phoneHash = CryptoEngine.hashPhone(normalized)
        val path = "directory/$phoneHash"
        return try {
            requireUserId()
            val snap = db.collection("directory").document(phoneHash).get().await()
            val entry = if (snap.exists()) {
                snap.toObject(DirectoryEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            } else null
            Result.success(entry)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    fun observeContacts(userId: String): Flow<List<ContactEntry>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        val path = "users/$uid/contacts"
        emitAll(
            db.collection("users").document(uid).collection("contacts")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(ContactEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.contactName.lowercase() }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun addContact(
        contactName: String,
        rawPhone: String,
        peerUidOverride: String? = null,
        peerFingerprintOverride: String? = null,
        peerPubKeyOverride: String? = null,
        verified: Boolean = false
    ): Result<ContactEntry> {
        val currentUid = auth.currentUser?.uid ?: "unauthenticated"
        val contactId = "c_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val path = "users/$currentUid/contacts/$contactId"
        return try {
            val uid = requireUserId()
            val cleanName = contactName.trim().take(50)
            require(cleanName.isNotEmpty()) { "Contact name is required" }
            val normalizedPhone = CryptoEngine.normalizePhone(rawPhone)
            require(normalizedPhone.length in 5..24) { "Valid phone number required" }

            val peerDirectory = lookupPeerByPhone(normalizedPhone).getOrNull()
            val peerUid = peerUidOverride ?: peerDirectory?.ownerId ?: "peer_${CryptoEngine.hashPhone(normalizedPhone).take(16)}"
            val (fallbackPub, fallbackFp) = CryptoEngine.deriveIdentityKeyMaterial(peerUid, normalizedPhone, "peer-key")
            val peerFingerprint = peerFingerprintOverride ?: peerDirectory?.publicKeyFingerprint ?: fallbackFp
            val peerPubKey = peerPubKeyOverride ?: peerDirectory?.publicKeyBase64 ?: fallbackPub
            val isVerified = verified || peerDirectory != null
            val hue = ((normalizedPhone.hashCode().toLong() and 0x7FFFFFFFL) % 360L)

            val payload = mapOf(
                "userId" to uid,
                "contactName" to cleanName,
                "phoneNumber" to normalizedPhone,
                "peerUid" to peerUid,
                "peerFingerprint" to peerFingerprint,
                "peerPublicKeyBase64" to peerPubKey,
                "verified" to isVerified,
                "avatarHue" to hue,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("users").document(uid).collection("contacts").document(contactId)
                .set(payload).await()

            Result.success(
                ContactEntry(
                    id = contactId,
                    userId = uid,
                    contactName = cleanName,
                    phoneNumber = normalizedPhone,
                    peerUid = peerUid,
                    peerFingerprint = peerFingerprint,
                    peerPublicKeyBase64 = peerPubKey,
                    verified = isVerified,
                    avatarHue = hue
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteContact(contactId: String): Result<Unit> {
        val currentUid = auth.currentUser?.uid ?: "unauthenticated"
        val path = "users/$currentUid/contacts/$contactId"
        return try {
            val uid = requireUserId()
            require(contactId.isNotBlank())
            db.collection("users").document(uid).collection("contacts").document(contactId)
                .delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }
}
