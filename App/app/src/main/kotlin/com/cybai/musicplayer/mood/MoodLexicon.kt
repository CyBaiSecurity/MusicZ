package com.cybai.musicplayer.mood

import com.cybai.musicplayer.mood.Mood.*

/** Where a phrase counts as evidence. */
internal enum class WordScope {
    /** Title and tags. */
    TEXT,
    /** Title, tags and artist: names a kind of music, so "Lofi Girl" says something too. */
    STYLE,
    /** Tags only: too ambiguous in a title ("House of Cards"). */
    TAG
}

internal class MoodPhrase(val words: List<String>, val scope: WordScope, val weights: Map<Mood, Float>)

/**
 * Phrases in the normalised form of [MoodClassifier]: lower case, no accents or apostrophes, hyphens as spaces.
 * A weight of 2 is enough by itself. 1.5 needs a second hint, or audio that fits.
 */
internal object MoodLexicon {
    private val phrases = buildList {
        fun add(scope: WordScope, text: String, vararg weights: Pair<Mood, Float>) {
            text.split(',').forEach { add(MoodPhrase(it.trim().split(' '), scope, weights.toMap())) }
        }

        add(WordScope.STYLE, "lofi, lo fi, chillhop, lofi hip hop", FOCUS to 3f, RELAX to 2.6f)
        add(WordScope.STYLE, "acoustic, unplugged, bossa nova, easy listening", RELAX to 2.6f)
        add(WordScope.STYLE, "ambient", RELAX to 3f, FOCUS to 2f, SLEEP to 2f)
        add(WordScope.STYLE, "classical music, piano music, study music", FOCUS to 3f, RELAX to 2f)
        add(WordScope.STYLE, "sleep music, sleep sounds, deep sleep, lullaby, lullabies, white noise, oyayi, pampatulog", SLEEP to 3f)
        add(WordScope.STYLE, "slowed", RELAX to 2.6f)
        add(WordScope.STYLE, "edm, hardstyle, dubstep, eurodance, drum and bass, dnb, techno", ENERGIZE to 3f, PARTY to 2.5f)
        add(WordScope.STYLE, "phonk", ENERGIZE to 3f, WORKOUT to 2.6f)
        add(WordScope.STYLE, "budots, disco remix, club mix, club remix, party mix, dance remix", PARTY to 3f, ENERGIZE to 2.5f)
        add(WordScope.STYLE, "remix, nightcore, sped up", ENERGIZE to 2f)
        add(WordScope.STYLE, "love songs, love song, slow jam, slow jams, harana", ROMANCE to 3f)

        add(WordScope.TEXT, "ballad, ballads", ROMANCE to 2f, RELAX to 2f)
        add(WordScope.TEXT, "piano version, piano cover, music box", RELAX to 2.5f)
        add(WordScope.TEXT, "instrumental", FOCUS to 2f)

        add(WordScope.TEXT, "sleep, bedtime, tulog, matulog", SLEEP to 2.2f)
        add(WordScope.TEXT, "sleeping, sleepy, antok, inaantok", SLEEP to 1.5f)
        add(WordScope.TEXT, "study, studying, homework, concentration, deep focus, pag aaral", FOCUS to 2.6f)
        add(WordScope.TEXT, "focus, reading", FOCUS to 1.5f)
        add(WordScope.TEXT, "relaxing, soothing, meditation, coffee shop, chill vibes, rain sounds", RELAX to 3f)
        add(WordScope.TEXT, "relax, relaxation, chill, chillout, calm, calming, kalma, pahinga, tambay", RELAX to 2.2f)

        add(WordScope.TEXT, "workout, cardio, hiit, crossfit, ehersisyo", WORKOUT to 3f, ENERGIZE to 2f)
        add(WordScope.TEXT, "zumba", WORKOUT to 3f, PARTY to 2f, ENERGIZE to 2f)
        add(WordScope.TEXT, "gym, fitness", WORKOUT to 2.5f)
        add(WordScope.TEXT, "motivation, training, running", WORKOUT to 1.5f)
        add(WordScope.TEXT, "pump up, hype", ENERGIZE to 2.2f)
        add(WordScope.TEXT, "energetic, upbeat", ENERGIZE to 2.5f)

        add(WordScope.TEXT, "party, sayawan, inuman, fiesta", PARTY to 2.2f)
        add(WordScope.TEXT, "dance, sayaw, club, tagay", PARTY to 1.5f)
        add(WordScope.TEXT, "birthday", PARTY to 2f, FEEL_GOOD to 2.2f)

        add(WordScope.TEXT, "feel good, good vibes, happy songs, happy music", FEEL_GOOD to 3f)
        add(WordScope.TEXT, "happy, masaya, good mood", FEEL_GOOD to 2.2f)
        add(WordScope.TEXT, "christmas, xmas, pasko, maligayang pasko", FEEL_GOOD to 2f)
        add(WordScope.TEXT, "sunshine, summer, ligaya, saya", FEEL_GOOD to 1.5f)

        add(WordScope.TEXT, "kilig, romantic, love ballad", ROMANCE to 3f)
        add(WordScope.TEXT, "romance, wedding, valentine, valentines, mahal kita, iniibig kita, first dance", ROMANCE to 2.5f)
        add(WordScope.TEXT, "i love you, in love, sinta, sinisinta, kasal, iniirog", ROMANCE to 2f)
        add(WordScope.TEXT, "love, mahal, pag ibig, pagibig, crush, ligaw", ROMANCE to 1.5f)

        add(WordScope.TEXT, "hugot, heartbreak, heartbroken, malungkot, sad songs, sad song, sad music", SAD to 3f)
        add(WordScope.TEXT, "sad, broken heart, senti, sawi, lungkot, breakup, break up, love hurts", SAD to 2.5f)
        add(WordScope.TEXT, "lonely, crying, iyak, umiiyak, luha, masakit, nasasaktan, iniwan, paalam", SAD to 2f)
        add(WordScope.TEXT, "cry, tears, goodbye, alone, miss you, sakit, iwan", SAD to 1.5f)

        add(WordScope.TAG, "dance music, eurodance, house music, house, trance, disco, dance pop", PARTY to 2.5f, ENERGIZE to 2f)
        add(WordScope.TAG, "metal, heavy metal, metalcore, hard rock, punk, punk rock", ENERGIZE to 2.6f, WORKOUT to 2f)
        add(WordScope.TAG, "rock, hip hop, rap, trap", ENERGIZE to 1.5f)
        add(WordScope.TAG, "classical, piano", FOCUS to 2f, RELAX to 2f)
        add(WordScope.TAG, "jazz, smooth jazz", RELAX to 2f)
        add(WordScope.TAG, "reggae, funk", FEEL_GOOD to 2f)
        add(WordScope.TAG, "emo", SAD to 2f)
    }

    val byFirstWord: Map<String, List<MoodPhrase>> = phrases.groupBy { it.words.first() }

    /** Removed before matching: the mood word in them means something else. */
    val misleading: List<List<String>> = listOf(
        "sleep token", "sleeping with sirens", "third party", "political party", "party is over", "partys over",
        "party favor", "night club", "culture club", "bombay bicycle club", "summer walker", "love and rockets",
        "running man", "running out", "running up", "out of love", "rest in peace"
    ).map { it.split(' ') }

    val negations: Set<String> = setOf(
        "no", "not", "dont", "never", "cant", "cannot", "wont", "aint", "isnt", "didnt", "doesnt", "without",
        "hindi", "di", "huwag", "wag", "walang", "wala"
    )

    /** Words that may stand between a negation and what it negates: "don't want to go to sleep". */
    val negationFillers: Set<String> = setOf(
        "go", "to", "you", "ever", "more", "the", "a", "even", "fall", "get", "be", "any", "so", "too", "really",
        "me", "want", "wanna", "gonna", "need", "feel", "ka", "kang", "na", "nang", "ng", "mo", "ako", "ko"
    )
}
