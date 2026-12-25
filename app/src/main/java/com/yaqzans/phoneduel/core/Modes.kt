package com.yaqzans.phoneduel.core

/** Every mode is the same move: arm down, wait, raise, press. Only the twist changes. */
enum class Mode(val title: String, val rule: String, /** For somebody who has never played it. */ val about: String) {
    STANDOFF("Standoff", "No bell. Once the clock ticks, draw when you dare. The pot grows every second. First hit takes it.",
        "No bell. Once the clock ticks, a pot of money grows every second. Draw when you dare, the first hit takes it."),
    QUICK("Quick draw", "Wait for the bell. First to hit wins.",
        "The classic. Wait for the bell, then draw. The first hit wins."),
    FAKE("Fake out", "Some bells are fake. Raise for the real one only. It's the one that buzzes.",
        "Some bells are fake. Draw only when your phone buzzes too. Fall for a fake and you lose."),
    RUSTY("Rusty gun", "It jams. Keep pressing until it fires.",
        "Wait for the bell, then draw. Your gun jams, so keep pressing until it fires."),
    EYE("Dead eye", "Speed doesn't matter. The best aim wins. You have 3 seconds.",
        "Take your time. After the bell you have 3 seconds, and the best aim wins, not the fastest."),
    NOON("High noon", "The clock ticks 4 times, then stops. Fire on the seventh. Too early and you lose.",
        "The clock ticks 4 times, then goes quiet. Keep counting in your head and fire on 7. Too early and you lose.");

    /** Whoever is first wins, so everybody else can stop as soon as somebody has fired. */
    val race get() = this == QUICK || this == FAKE || this == RUSTY || this == STANDOFF
}

/** Playing alone: outlaws, each a bit quicker than the last. After the sixth they come back faster. */
data class Outlaw(val who: Int, val name: String, val crime: String, val ms: Long, val mode: Mode, val reward: Int, /** -1 stands to your left, 1 to your right. */ val place: Int = 0) {
    val where get() = when (place) { -1 -> "to your left"; 1 -> "to your right"; else -> "straight ahead" }

    companion object {
        private val GANG = listOf(
            Outlaw(2, "Sleepy Sue", "Napping on duty", 1800, Mode.QUICK, 5),
            Outlaw(0, "Moustache Pete", "Cheating at cards", 1450, Mode.QUICK, 10),
            Outlaw(5, "The Librarian", "Shushing a preacher", 1300, Mode.FAKE, 25, -1),
            Outlaw(4, "One Eyed Wanda", "Winking at a sheriff", 1600, Mode.RUSTY, 50),
            Outlaw(3, "Bandana Bill", "Robbing the same bank twice", 1050, Mode.FAKE, 100, 1),
            Outlaw(1, "Quick Nora", "Being too quick", 850, Mode.QUICK, 250, -1),
        )

        fun at(level: Int): Outlaw {
            val o = GANG[level % GANG.size]
            val again = level / GANG.size
            var ms = o.ms.toDouble()
            repeat(again) { ms *= 0.82 }
            return o.copy(ms = ms.toLong().coerceAtLeast(350), reward = o.reward * (1 + again * 2), place = if (again == 0) o.place else (level * 7 + again) % 3 - 1)
        }
    }
}

/** One player's go at one round, as it travels between phones and into the replay. */
data class Draw(val id: String, val name: String, val who: Int, val what: What, val ms: Long, val off: Off, val curve: List<Pair<Int, Double>>, val won: Boolean) {
    enum class What { SHOT, EARLY, LATE, NONE }
}
