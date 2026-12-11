package com.dele.ascend

import java.time.LocalDate
import kotlin.random.Random

data class Quest(val id: String, val title: String, val xp: Int)

/** Levels get gradually harder: level N needs 100 x N XP. */
object Leveling {
    private fun need(level: Int) = 100 * level

    fun level(xp: Int): Int = progress(xp).first

    /** Returns (level, xpIntoLevel, xpNeededForLevel). */
    fun progress(xp: Int): Triple<Int, Int, Int> {
        var lvl = 1
        var rem = xp
        while (rem >= need(lvl)) { rem -= need(lvl); lvl++ }
        return Triple(lvl, rem, need(lvl))
    }

    fun rank(level: Int): String = when {
        level >= 50 -> "S"
        level >= 35 -> "A"
        level >= 20 -> "B"
        level >= 10 -> "C"
        level >= 5 -> "D"
        else -> "E"
    }
}

/** Your personal quest pool. Add, remove or edit lines here and push to GitHub to update. */
object QuestBook {
    val pool = listOf(
        Quest("water", "Drink 2 litres of water", 10),
        Quest("walk", "Walk 6,000 steps", 20),
        Quest("stretch", "Stretch for 10 minutes", 10),
        Quest("learn", "20 minutes of focused learning", 20),
        Quest("read", "Read 10 pages of a book", 15),
        Quest("engineer", "Review one engineering concept", 20),
        Quest("code", "Code for 30 minutes", 25),
        Quest("company", "1 step on your own company plan", 30),
        Quest("theory", "15 minutes of driving theory practice", 20),
        Quest("family", "Check in with family", 20),
        Quest("plan", "Write tomorrow's top 3 tasks", 10),
        Quest("nophone", "No phone for 30 min after waking", 15),
        Quest("tidy", "Tidy your workspace or tool bag", 10),
        Quest("gratitude", "Note one thing that went well today", 10),
        Quest("sleep", "In bed before 23:00", 15),
        Quest("rest", "Take a proper break: anime, walk, or quiet", 10),
    )

    /** Same 4 quests all day, new 4 tomorrow. */
    fun today(date: LocalDate): List<Quest> =
        pool.shuffled(Random(date.toEpochDay())).take(4)
}

/** A gentle line from the System, different each day. */
object Directives {
    private val lines = listOf(
        "Small daily gains compound into a different life.",
        "You do not need to be faster than yesterday. Just steadier.",
        "Rest is part of the training, not a break from it.",
        "Build the company one brick at a time.",
        "Every system you understand makes you harder to replace.",
        "Progress, not perfection. One quest is still a win.",
        "Calm hands, clear head, safe work.",
        "The strongest version of you is built on ordinary days.",
        "Learn something today that future you will thank you for.",
        "You have already come a long way. Keep going.",
    )

    fun today(date: LocalDate): String = lines[(date.toEpochDay() % lines.size).toInt()]
}
