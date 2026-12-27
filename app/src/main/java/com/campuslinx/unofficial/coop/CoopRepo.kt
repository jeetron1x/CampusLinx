package com.campuslinx.unofficial.coop

import com.google.android.gms.tasks.Task
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import java.time.Instant
import java.util.Date
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

// ---------------------------------------------------------------------------------------
// Models (TEST-APP ONLY: co-op friends / parties / raid)
// ---------------------------------------------------------------------------------------

/** What a friend-code lookup reveals: only nickname + colour (plus the uid needed to ask). */
data class CodeInfo(val uid: String, val nick: String, val colour: Int)

/** One party member: only nickname + colour slot (0..4). The map key is the anonymous uid. */
data class Player(val uid: String, val nick: String, val colour: Int)

data class Party(
    val id: String,
    val creator: String,
    val players: List<Player>,
    val weekStart: String,
    val weekEnd: String,
    val inviteCode: String?,
    val inviteExpiresAtMillis: Long?,
) {
    fun isCreator(uid: String) = uid == creator
    fun has(uid: String) = players.any { it.uid == uid }
    fun freeColours(): List<Int> = (0..4).filter { c -> players.none { it.colour == c } }
}

/** A friend request (accepted = false) or an accepted friendship. Either member can delete it. */
data class Friendship(
    val id: String,
    val members: List<String>,
    val from: String,
    val accepted: Boolean,
    val fromNick: String,
    val fromColour: Int,
    val toNick: String?,
    val toColour: Int?,
    val createdAtMillis: Long,
) {
    fun isIncoming(uid: String) = !accepted && from != uid && uid in members
    fun isOutgoing(uid: String) = !accepted && from == uid
    /** The other person's nickname as stored on the doc. */
    fun otherNick(uid: String): String = if (from == uid) (toNick ?: "Friend") else fromNick
    fun otherColour(uid: String): Int = if (from == uid) (toColour ?: 0) else fromColour
    fun otherUid(uid: String): String = if (members[0] == uid) members[1] else members[0]
}

data class RaidHitDoc(
    val id: String,
    val uid: String,
    val day: String,
    val n: Int,
    val slot: Int,
    val atMillis: Long,
)

private fun DocumentSnapshot.toFriend(): Friendship? {
    val members = (get("members") as? List<*>)?.filterIsInstance<String>() ?: return null
    val from = getString("from") ?: return null
    return Friendship(
        id = id,
        members = members,
        from = from,
        accepted = getBoolean("accepted") ?: false,
        fromNick = getString("fromNick") ?: "Friend",
        fromColour = (getLong("fromColour") ?: 0L).toInt(),
        toNick = getString("toNick"),
        toColour = (getLong("toColour"))?.toInt(),
        createdAtMillis = getTimestamp("createdAt")?.toDate()?.time ?: 0L,
    )
}

private fun DocumentSnapshot.toParty(): Party? {
    val id = id
    val creator = getString("creator") ?: return null
    val rawPlayers = get("players") as? Map<*, *> ?: return null
    val players = rawPlayers.mapNotNull { (k, v) ->
        val uid = k as? String ?: return@mapNotNull null
        val m = v as? Map<*, *> ?: return@mapNotNull null
        Player(uid, m["nick"] as? String ?: "Friend", (m["colour"] as? Number)?.toInt() ?: 0)
    }.sortedWith(compareBy({ it.colour }, { it.uid }))
    val invite = get("invite") as? Map<*, *>
    return Party(
        id = id,
        creator = creator,
        players = players,
        weekStart = getString("weekStart") ?: "",
        weekEnd = getString("weekEnd") ?: "",
        inviteCode = invite?.get("code") as? String,
        inviteExpiresAtMillis = (invite?.get("expiresAt") as? Timestamp)?.toDate()?.time,
    )
}

private fun DocumentSnapshot.toHit(): RaidHitDoc? {
    val uid = getString("uid") ?: return null
    val day = getString("day") ?: return null
    return RaidHitDoc(
        id = id,
        uid = uid,
        day = day,
        n = (getLong("n") ?: 0L).toInt(),
        slot = (getLong("slot") ?: 0L).toInt(),
        atMillis = getTimestamp("at")?.toDate()?.time ?: 0L,
    )
}

private suspend fun <T> Task<T>.await(): T = suspendCoroutine { cont ->
    addOnCompleteListener { t ->
        if (t.isSuccessful) cont.resume(t.result as T)
        else cont.resumeWithException(t.exception ?: IllegalStateException("Firebase task failed"))
    }
}

/**
 * All Firestore + Anonymous Auth calls for friends, parties and the weekly raid.
 *
 * Privacy: this class never reads portal data. It only ever sends the nickname, colour slot,
 * friend code, party membership, focus session start and raid hits to Firebase.
 *
 * Everything here is checked again by outputs/firestore.rules (the client is not trusted).
 */
object CoopRepo {
    private val auth: FirebaseAuth get() = FirebaseAuth.getInstance()
    private val db: FirebaseFirestore get() = FirebaseFirestore.getInstance()

    /** Invite lifetime we request from the server: 9 min (60 s skew buffer under the 10 min rule). */
    private const val INVITE_WINDOW_MS = 9 * 60 * 1000L

    /** The anonymous user id (signs in anonymously the first time co-op is turned on). */
    suspend fun ensureSignedIn(): String {
        auth.currentUser?.let { return it.uid }
        val result = auth.signInAnonymously().await()
        return result.user?.uid ?: throw IllegalStateException("Anonymous sign-in failed")
    }

    fun currentUid(): String? = auth.currentUser?.uid

    data class WeeklyBoard(val party: Party, val friends: List<Friendship>, val hits: List<RaidHitDoc>)

    // An explicit server refresh keeps removed friendships and uncommitted hits off the board.
    suspend fun weeklyBoard(partyId: String, uid: String, since: Instant): WeeklyBoard {
        val source = com.google.firebase.firestore.Source.SERVER
        val ref = db.collection("parties").document(partyId)
        val party = ref.get(source).await().takeUnless { it.metadata.hasPendingWrites() }?.toParty()
        check(party != null && party.has(uid))
        val hits = ref.collection("hits").whereGreaterThanOrEqualTo("at", Date.from(since))
            .get(source).await().documents.filterNot { it.metadata.hasPendingWrites() }.mapNotNull { it.toHit() }
        val friends = db.collection("friendships").whereArrayContains("members", uid)
            .get(source).await().documents.filterNot { it.metadata.hasPendingWrites() }.mapNotNull { it.toFriend() }
        check(currentUid() == uid)
        return WeeklyBoard(party, friends, hits)
    }

    // ------------------------------------------------------------------ profile / friend code

    /**
     * Writes the 8-character friend code doc (only uid + nickname + colour + server time).
     * When [oldCode] differs and is not empty, the old code doc is deleted in the same batch,
     * so regenerating disables the old code.
     */
    suspend fun writeCode(uid: String, oldCode: String, newCode: String, nick: String, colour: Int) {
        val batch = db.batch()
        if (oldCode.isNotBlank() && oldCode != newCode) batch.delete(db.collection("codes").document(oldCode))
        batch.set(
            db.collection("codes").document(newCode),
            mapOf(
                "uid" to uid,
                "nick" to nick,
                "colour" to colour,
                "at" to FieldValue.serverTimestamp(),
            ),
        )
        batch.commit().await()
    }

    suspend fun deleteCode(code: String) {
        if (code.isNotBlank()) db.collection("codes").document(code).delete().await()
    }

    /**
     * Makes a fresh random friend code for this user and deletes [oldCode] (if any) in the
     * same write, so the old code stops working at once. Retries with a new random code if
     * the id happens to be taken (the rules only let the owner write their own code doc).
     */
    suspend fun newProfileCode(uid: String, oldCode: String, nick: String, colour: Int): String {
        var last: Throwable? = null
        repeat(5) {
            val code = CoopMath.newCode()
            try {
                writeCode(uid, oldCode, code, nick, colour)
                return code
            } catch (e: Exception) {
                last = e
            }
        }
        throw last ?: IllegalStateException("Could not create a friend code")
    }

    /** Reads ONE exact code. Returns null when it does not exist (or was regenerated away). */
    suspend fun lookupCode(code: String): CodeInfo? {
        val snap = db.collection("codes").document(code).get().await()
        val uid = snap.getString("uid") ?: return null
        return CodeInfo(uid, snap.getString("nick") ?: "Student", (snap.getLong("colour") ?: 0L).toInt())
    }

    // ------------------------------------------------------------------ friends

    private fun friendshipId(uidA: String, uidB: String): String =
        if (uidA <= uidB) "${uidA}_${uidB}" else "${uidB}_${uidA}"

    /** Sends a friend request (accepted = false) to the person behind the looked-up code. */
    suspend fun sendRequest(uid: String, nick: String, colour: Int, target: CodeInfo): String {
        require(target.uid != uid) { "That is your own code" }
        val id = friendshipId(uid, target.uid)
        db.collection("friendships").document(id).set(
            mapOf(
                "members" to listOf(uid, target.uid),
                "from" to uid,
                "accepted" to false,
                "fromNick" to nick,
                "fromColour" to colour,
                "createdAt" to FieldValue.serverTimestamp(),
            ),
        ).await()
        return id
    }

    /** All my requests + friendships (the other person must accept before it counts as a friend). */
    fun watchFriendships(uid: String): Flow<List<Friendship>> = callbackFlow {
        val reg = db.collection("friendships").whereArrayContains("members", uid)
            .addSnapshotListener { snap, _ ->
                if (snap != null) trySend(snap.documents.mapNotNull { it.toFriend() })
            }
        awaitClose { reg.remove() }
    }

    /** Accept: flips accepted to true and adds my own nickname + colour (rules allow only this). */
    suspend fun acceptRequest(friendshipId: String, nick: String, colour: Int) {
        db.collection("friendships").document(friendshipId).update(
            mapOf(
                "accepted" to true,
                "toNick" to nick,
                "toColour" to colour,
                "acceptedAt" to FieldValue.serverTimestamp(),
            ),
        ).await()
    }

    /** Decline a request / remove a friend. */
    suspend fun deleteFriendship(friendshipId: String) {
        db.collection("friendships").document(friendshipId).delete().await()
    }

    /** Block: add to my private block list and drop the friendship doc. */
    suspend fun blockUser(uid: String, otherUid: String, friendshipId: String?) {
        val batch = db.batch()
        batch.set(db.collection("blocks").document(uid).collection("list").document(otherUid), mapOf("at" to FieldValue.serverTimestamp()))
        if (friendshipId != null) batch.delete(db.collection("friendships").document(friendshipId))
        batch.commit().await()
    }

    // ------------------------------------------------------------------ parties

    suspend fun createParty(uid: String, nick: String, colour: Int, weekStart: String, weekEnd: String): String {
        val ref = db.collection("parties").document()
        ref.set(
            mapOf(
                "creator" to uid,
                "players" to mapOf(uid to mapOf("nick" to nick, "colour" to colour)),
                "weekStart" to weekStart,
                "weekEnd" to weekEnd,
                // Server-checked end of the week (next Sunday 00:00 IST); rules use it to allow
                // the rollover only once the old week has really ended.
                "weekEndsAt" to Timestamp(Date(CoopMath.weekEndAtMillis(weekEnd))),
                "skin" to 0,
                "createdAt" to FieldValue.serverTimestamp(),
            ),
        ).await()
        return ref.id
    }

    /**
     * Watches one party. Emits null when the party was deleted/closed or when the listener
     * loses access (for example after the creator removed me).
     */
    fun watchParty(partyId: String): Flow<Party?> = callbackFlow {
        val reg = db.collection("parties").document(partyId).addSnapshotListener { snap, err ->
            if (snap != null) {
                trySend(if (snap.exists()) snap.toParty() else null)
            } else if (err != null && err.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                trySend(null)
                close()
            }
        }
        awaitClose { reg.remove() }
    }

    /**
     * Creates a fresh random invite (10-minute window) and points the party at it.
     * The invite doc is written first because the rules check that party.invite points at a
     * real invite. Only the party creator may do this. [oldCode] (the previous invite of this
     * party) is deleted afterwards to keep the database tidy. Returns (code, expiresAtMillis).
     */
    suspend fun makeInvite(partyId: String, oldCode: String? = null): Pair<String, Long> {
        val code = CoopMath.newCode()
        val expires = Timestamp(Date(System.currentTimeMillis() + INVITE_WINDOW_MS))
        val inviteRef = db.collection("invites").document(code)
        inviteRef.set(
            mapOf("partyId" to partyId, "createdAt" to FieldValue.serverTimestamp(), "expiresAt" to expires),
        ).await()
        try {
            db.collection("parties").document(partyId)
                .update(mapOf("invite" to mapOf("code" to code, "expiresAt" to expires)))
                .await()
        } catch (e: Exception) {
            runCatching { inviteRef.delete().await() }
            throw e
        }
        if (!oldCode.isNullOrBlank() && oldCode != code) {
            runCatching { db.collection("invites").document(oldCode).delete().await() }
        }
        return code to expires.toDate().time
    }

    /** Reads one invite (only valid while unexpired). Returns the party id, or null. */
    suspend fun lookupInvite(code: String): String? {
        val snap = db.collection("invites").document(code).get().await()
        return if (snap.exists()) snap.getString("partyId") else null
    }

    /** Joins with the party's current invite: adds only my own entry {nick, colour}. Rules enforce 5 + expiry. */
    suspend fun joinParty(partyId: String, uid: String, nick: String, colour: Int) {
        db.collection("parties").document(partyId)
            .update("players.$uid", mapOf("nick" to nick, "colour" to colour))
            .await()
    }

    /** A member leaves on their own. */
    suspend fun leaveParty(partyId: String, uid: String) {
        db.collection("parties").document(partyId).update("players.$uid", FieldValue.delete()).await()
    }

    /** The creator removes one member. */
    suspend fun kickMember(partyId: String, uid: String) {
        db.collection("parties").document(partyId).update("players.$uid", FieldValue.delete()).await()
    }

    /** The creator closes the party (invalidates its current invite first while party still exists for rule checks). */
    suspend fun deleteParty(partyId: String, inviteCode: String? = null) {
        if (!inviteCode.isNullOrBlank()) runCatching { db.collection("invites").document(inviteCode).delete().await() }
        db.collection("parties").document(partyId).delete().await()
    }

    /**
     * Starts the next week after the old one ended (the Eclipse laughs and a new week begins).
     * The rules refuse this until the server's clock has passed the party's old `weekEndsAt`.
     */
    suspend fun rolloverWeek(partyId: String, weekStart: String, weekEnd: String) {
        db.collection("parties").document(partyId).update(
            mapOf(
                "weekStart" to weekStart,
                "weekEnd" to weekEnd,
                "weekEndsAt" to Timestamp(Date(CoopMath.weekEndAtMillis(weekEnd))),
            ),
        ).await()
    }

    // ------------------------------------------------------------------ raid: hits + focus sessions

    fun watchHits(partyId: String): Flow<List<RaidHitDoc>> = callbackFlow {
        val reg = db.collection("parties").document(partyId).collection("hits")
            .addSnapshotListener { snap, _ ->
                if (snap != null) trySend(snap.documents.mapNotNull { it.toHit() })
            }
        awaitClose { reg.remove() }
    }

    /**
     * Tapping Start: creates sessions/{hitId} with a server timestamp. The rules only accept the
     * matching hit 25 minutes later (server time). Returns the server-stamped start time.
     */
    suspend fun startSession(hitId: String, uid: String, day: String, n: Int, partyId: String): Long {
        val ref = db.collection("sessions").document(hitId)
        ref.set(
            mapOf(
                "uid" to uid,
                "day" to day,
                "n" to n,
                "partyId" to partyId,
                "startedAt" to FieldValue.serverTimestamp(),
            ),
        ).await()
        // Read back from the server so we get the real server timestamp (never fall back to the phone clock).
        val snap = ref.get(Source.SERVER).await().takeUnless { it.metadata.hasPendingWrites() }
            ?: throw IllegalStateException("Session start is still pending on the server")
        return snap.getTimestamp("startedAt")?.toDate()?.time
            ?: throw IllegalStateException("Server did not return a session start time")
    }

    /**
     * Reads back my own session doc. Used when startSession failed after writing it (for example
     * the read-back was interrupted) so the phone can pick the running session up again.
     * Returns null when there is no session for this id or it belongs to someone else.
     */
    suspend fun getMySession(hitId: String, uid: String): FocusSession? {
        val snap = runCatching { db.collection("sessions").document(hitId).get(Source.SERVER).await() }.getOrNull() ?: return null
        if (!snap.exists() || snap.metadata.hasPendingWrites() || snap.getString("uid") != uid) return null
        val started = snap.getTimestamp("startedAt")?.toDate()?.time ?: return null
        val partyId = snap.getString("partyId") ?: return null
        val day = snap.getString("day") ?: return null
        val n = (snap.getLong("n") ?: return null).toInt()
        return FocusSession(hitId = hitId, startedAtMillis = started, partyId = partyId, day = day, n = n)
    }

    /** Cancels an unused session (allowed only while no hit was written for it). */
    suspend fun cancelSession(hitId: String) {
        db.collection("sessions").document(hitId).delete().await()
    }

    /** Lands the hit for a finished session: parties/{partyId}/hits/{uid_day_n}. Hits are immutable. */
    suspend fun commitHit(partyId: String, hitId: String, uid: String, day: String, n: Int, slot: Int) {
        db.collection("parties").document(partyId).collection("hits").document(hitId).set(
            mapOf(
                "uid" to uid,
                "day" to day,
                "n" to n,
                "slot" to slot,
                "at" to FieldValue.serverTimestamp(),
                "partyId" to partyId,
            ),
        ).await()
    }

    // ------------------------------------------------------------------ delete my data

    /**
     * "Delete my data": removes my friend code, my friendships, my block list, my party (delete
     * if I am the creator, leave otherwise), my unused focus sessions, then deletes the anonymous
     * account. Local co-op prefs are cleared by the caller.
     *
     * @return true when everything could be removed. false means something is left on the server
     * (for example no internet) and the caller should say so instead of claiming it is all gone.
     */
    suspend fun deleteMyData(uid: String, code: String, partyId: String, activeSession: FocusSession?): Boolean {
        var allOk = true
        runCatching { if (code.isNotBlank()) deleteCode(code) }.onFailure { allOk = false }
        runCatching {
            val mine = db.collection("friendships").whereArrayContains("members", uid).get().await()
            mine.documents.forEach { it.reference.delete().await() }
        }.onFailure { allOk = false }
        runCatching {
            val blocked = db.collection("blocks").document(uid).collection("list").get().await()
            blocked.documents.forEach { it.reference.delete().await() }
        }.onFailure { allOk = false }
        if (partyId.isNotBlank()) {
            // A party that is already gone (closed / I was removed) is fine - nothing left to remove there.
            val party = runCatching { db.collection("parties").document(partyId).get().await() }.getOrNull()
            if (party != null && party.exists()) {
                runCatching {
                    if (party.getString("creator") == uid) {
                        val invite = (party.get("invite") as? Map<*, *>)?.get("code") as? String
                        deleteParty(partyId, invite)
                    } else {
                        leaveParty(partyId, uid)
                    }
                }.onFailure { allOk = false }
            }
        }
        // Unused focus sessions from the last week (best effort). A session behind a landed hit
        // cannot be deleted - the rules keep hits and their sessions - so that delete is refused
        // and skipped; missing sessions are a silent no-op.
        for (back in 0..6) {
            val day = CoopMath.istDay(Instant.now().minusSeconds(back * 86400L))
            for (n in 0 until CoopMath.MAX_HITS_PER_DAY) {
                runCatching { cancelSession(CoopMath.hitId(uid, day, n)) }
            }
        }
        if (activeSession != null) runCatching { cancelSession(activeSession.hitId) }
        val accountGone = runCatching {
            val user = auth.currentUser
            if (user == null) true else { user.delete().await(); true }
        }.getOrDefault(false)
        return allOk && accountGone
    }
}
