package com.campuslinx.unofficial.adventure

import com.campuslinx.unofficial.coop.*
import java.time.Instant
import java.time.LocalDate

data class Realm(val title: String, val clue: String, val relic: String, val solution: Int)
val realms = listOf(
    Realm("Lantern Village", "The keeper left one dark stretch along the river. Relight the bridge.", "River lantern", 2),
    Realm("Forgotten Library", "Two seals guard the atlas. Align the lights to reveal the next coast.", "Ink compass", 9),
    Realm("Seven-Horse Meadow", "A broken trail of sparks winds through the grass. Call the herd home.", "Sun bell", 21),
    Realm("Eclipse Forest", "Light slips between the branches. Guide the lost moths to the clearing.", "Moonleaf", 43),
    Realm("Lost Observatory", "The last constellation has slipped out of place. Restore the night sky.", "Star lens", 59),
    Realm("Eclipse Citadel", "Bring dawn back to the tower and wake the sleeping guardian.", "Dawn crown", 63)
)

object Lanterns {
    const val FULL = 63
    fun press(board: Int, index: Int): Int {
        require(index in 0..5)
        return board xor ((7 shl index shr 1) and FULL)
    }
    fun apply(board: Int, moves: Int) = (0..5).fold(board) { b, i ->
        if (moves and (1 shl i) == 0) b else press(b, i)
    }
    fun hint(board: Int): Int {
        val solution = (0..FULL).first { apply(board, it) == FULL }
        return solution.countTrailingZeroBits()
    }
    fun daily(day: LocalDate) = (day.toEpochDay() * 17L % 63L).toInt().mod(63) + 1
}

data class Reward(val id: String, val title: String, val xp: Int, val dust: Int)
data class Quest(val name: String, val count: Int, val goal: Int, val prize: Reward)
val dyes = listOf("Amber", "Lagoon", "Coral")
val costs = listOf(0, 12, 24)

data class Journal(
    val rewards: List<Reward> = emptyList(),
    val owned: Set<Int> = setOf(0),
    val dye: Int = 0,
    val species: Int = 0,
    val catches: Map<Int, Int> = emptyMap()
) {
    private val ids = rewards.mapTo(hashSetOf()) { it.id }
    val xp = rewards.sumOf { it.xp }
    val level = 1 + xp / 100
    val stage = when { xp >= 300 -> 2; xp >= 100 -> 1; else -> 0 }
    val dust = rewards.sumOf { it.dust } - owned.sumOf { costs[it] }
    val cleared = realms.indices.count { "realm/$it" in ids }
    val badges get() = listOf(
        "Lamplighter" to (cleared >= 1), "Trail keeper" to (cleared >= 3),
        "Dawnbringer" to (cleared == realms.size), "Star reader" to ids.any { it.startsWith("daily/") },
        "Raid ally" to ids.any { it.startsWith("hit/") }, "Guardian" to (stage == 2),
        "Spirit keeper" to (catches.size == spirits.size)
    )

    fun earned(id: String) = id in ids
    fun visit(name:String)=grant(Reward("visit/$name",name,15,2))
    fun archiveClear()=grant(Reward("archive/clear","The Last Archive",100,12))
    fun missionClear(game:com.campuslinx.unofficial.archive.Mission):Journal {
        val stamped=visit(game.building)
        return if(game==com.campuslinx.unofficial.archive.Mission.ARCHIVE) stamped.archiveClear()
            else stamped.grant(Reward("mission/${game.building}",game.title,100,12))
    }
    fun futsalClear()=visit("Futsal").grant(Reward("futsal/clear","Futsal",80,10))
    fun overtimeClear()=visit("S-Block").grant(Reward("court/clear","Overtime",80,10))
    private fun grant(r: Reward) = if (earned(r.id)) this else copy(rewards = rewards + r)
    fun solve(index: Int, board: Int, day: LocalDate): Journal {
        if (board != Lanterns.FULL) return this
        if (index == realms.size) return grant(Reward("daily/$day", "Daily constellation", 20, 3))
        if (index !in realms.indices || index != cleared) return this
        return grant(Reward("realm/$index", realms[index].relic, 50, 6))
    }
    fun wear(index: Int): Journal {
        if (index !in dyes.indices || index !in owned && dust < costs[index]) return this
        return copy(owned = owned + index, dye = index)
    }

    fun capture(id: Int, day: LocalDate): Journal {
        if (id !in spirits.indices || earned("spirit/$day/$id")) return this
        val count = catches[id] ?: 0
        val reward = Reward("spirit/$day/$id", spirits[id].name, if (count == 0) 35 else 10, 3)
        return grant(reward).copy(catches = catches + (id to count + 1))
    }

    // Solo rewards never affect the friends table. Store only the day and slot, never a UID.
    fun credit(hits: List<RaidHitDoc>, me: String, today: LocalDate): Journal {
        val new = confirmed(hits, today).filter { it.uid == me && !earned("hit/${it.day}/${it.n}") }
        if (new.isEmpty()) return this
        return copy(rewards = rewards + new.map { Reward("hit/${it.day}/${it.n}", "Raid hit", 25, 4) })
    }
    fun quests(day: LocalDate): List<Quest> {
        val start = CoopMath.weekStart(day)
        val days = (0..6).map { start.plusDays(it.toLong()) }.filter { it <= day }
        val daily = days.count { earned("daily/$it") }
        val hits = days.sumOf { date -> (0..3).count { earned("hit/$date/$it") } }
        return listOf(
            Quest("Today · Land a raid hit", (0..3).count { earned("hit/$day/$it") }, 1,
                Reward("focus/$day", "Focused", 15, 2)),
            Quest("Week · Solve 3 daily skies", daily, 3, Reward("sky/$start", "Sky watcher", 60, 10)),
            Quest("Week · Land 4 raid hits", hits, 4, Reward("raid/$start", "Shield breaker", 80, 12)),
            Quest("Today · Defeat 3 bosses", spirits.indices.count { earned("spirit/$day/$it") }, 3,
                Reward("hunt/$day", "Spirit guide", 40, 6))
        )
    }
    fun claim(id: String, day: LocalDate): Journal {
        val quest = quests(day).find { it.prize.id == id && it.count >= it.goal } ?: return this
        return grant(quest.prize)
    }
}

fun confirmed(hits: List<RaidHitDoc>, today: LocalDate): List<RaidHitDoc> {
    val start = CoopMath.weekStart(today).toString()
    return hits.filter {
        it.atMillis > 0 && it.day >= start && it.day <= today.toString() &&
            CoopMath.isHitNumber(it.n) && it.id == CoopMath.hitId(it.uid, it.day, it.n) &&
            CoopMath.istDay(Instant.ofEpochMilli(it.atMillis)) == it.day
    }.distinctBy { it.id }.sortedBy { it.atMillis }
}

data class Standing(val player: Player, val glory: Int)

fun standings(me: String, party: Party, links: List<Friendship>, hits: List<RaidHitDoc>, today: LocalDate): List<Standing> {
    if (!party.has(me) || party.weekStart != CoopMath.weekStart(today).toString()) return emptyList()
    val friends = links.filter { it.accepted && it.members.size == 2 && me in it.members }
        .map { it.otherUid(me) }.toSet()
    val counts = confirmed(hits, today).groupingBy { it.uid }.eachCount()
    return party.players.filter { it.uid == me || it.uid in friends }
        .map { Standing(it, (counts[it.uid] ?: 0) * 20) }
        .sortedWith(compareByDescending<Standing> { it.glory }.thenBy { it.player.uid })
}
