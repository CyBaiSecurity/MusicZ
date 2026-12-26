package com.cybai.musicplayer.mood

import com.cybai.musicplayer.data.Song

enum class Mood(val label: String) {
    ENERGIZE("Energize"),
    WORKOUT("Workout"),
    PARTY("Party"),
    FEEL_GOOD("Feel good"),
    RELAX("Relax"),
    FOCUS("Focus"),
    ROMANCE("Romance"),
    SAD("Sad"),
    SLEEP("Sleep");

    companion object {
        fun parse(value: String?): Set<Mood> =
            value.orEmpty().split(',').mapNotNull { name -> entries.find { it.name == name.trim() } }.toSet()

        fun format(moods: Set<Mood>): String? =
            moods.sorted().joinToString(",") { it.name }.ifEmpty { null }
    }
}

val Song.moodSet: Set<Mood> get() = Mood.parse(moods)
