package io.github.aliasgprime.palettelive.logic

import io.github.aliasgprime.palettelive.model.ClubStats
import io.github.aliasgprime.palettelive.model.GoalieStats
import io.github.aliasgprime.palettelive.model.LogEntry
import io.github.aliasgprime.palettelive.model.SkaterStats
import java.text.Normalizer

enum class MoveKind {
    RECALL, EMERGENCY_RECALL, ASSIGNMENT, INJURED, LONG_TERM_INJURED, WAIVERS, BACK_FROM_INJURY, ACTIVATED,
    EXTENSION, CONTRACT, ENTRY_CONTRACT, CLAIMED,
}

data class MovePerson(val name: String, val position: String?)

/** Mouvement compris mot à mot. `place` est une ville ou une équipe, telle que la source l'écrit. */
data class Move(
    val kind: MoveKind,
    val people: List<MovePerson>,
    val place: String? = null,
    val league: String? = null,
    val years: Int? = null,
)

/**
 * La source décrit les transactions en anglais, avec des tournures très régulières. On ne traduit que
 * celles qu'on reconnaît en entier; pour les autres, `null` : le texte d'origine sera montré tel quel.
 */
fun parseMoves(description: String): List<Pair<String, Move?>> =
    description.trim().split(SENTENCE).map { it.trim().trimEnd('.') }.filter { it.isNotBlank() }.map { it to parseMove(it) }

private const val VERBS =
    "Recalled|Placed|Assigned|Reassigned|Loaned|Signed|Re-signed|Activated|Reinstated|Claimed|Acquired|Waived|Agreed|Moved|Sent|Called|Traded|Granted|Released|Named|Announced"
private val SENTENCE = Regex("""\.\s*(?=(?:$VERBS)\b)""")
private val POSITION = Regex("""^(?:(F|D|G|C|LW|RW)s?\s+)?(\p{Lu}[^\s,]*(?:\s+[^\s,]+){1,3})$""")
private val SMALL_WORDS = Regex("""\b(?:from|to|on|off|for|with|his|him|the|a|an|reinstated|assigned)\b""")

private class Rule(pattern: String, val build: (MatchResult, List<MovePerson>) -> Move) {
    val regex = Regex(pattern)
}

private const val LEAGUE = """(?:\s*\((AHL|ECHL)\))?"""

private fun MatchResult.text(i: Int) = groupValues[i].trim().ifBlank { null }

private val RULES = listOf(
    Rule("""^(?:Recalled|Called up) (.+?) from ([^()]+?)$LEAGUE on an emergency basis$""") { m, p ->
        Move(MoveKind.EMERGENCY_RECALL, p, m.text(2), m.text(3))
    },
    Rule("""^(?:Recalled|Called up) (.+?) from ([^()]+?)$LEAGUE$""") { m, p -> Move(MoveKind.RECALL, p, m.text(2), m.text(3)) },
    Rule("""^(?:Assigned|Reassigned|Loaned|Sent) (.+?) to ([^()]+?)$LEAGUE$""") { m, p ->
        Move(MoveKind.ASSIGNMENT, p, m.text(2), m.text(3))
    },
    Rule("""^(?:Placed|Moved) (.+?) (?:on|to) (?:the )?long-term injured reserve$""") { _, p -> Move(MoveKind.LONG_TERM_INJURED, p) },
    Rule("""^(?:Placed|Moved) (.+?) (?:on|to) (?:the )?injured reserve$""") { _, p -> Move(MoveKind.INJURED, p) },
    Rule("""^Placed (.+?) on (?:unconditional )?waivers$""") { _, p -> Move(MoveKind.WAIVERS, p) },
    Rule("""^Waived (.+)$""") { _, p -> Move(MoveKind.WAIVERS, p) },
    Rule("""^(?:Activated|Reinstated) (.+?) from (?:the )?(?:long-term |non-roster )?injured reserve$""") { _, p ->
        Move(MoveKind.BACK_FROM_INJURY, p)
    },
    Rule("""^(?:Activated|Reinstated) (.+)$""") { _, p -> Move(MoveKind.ACTIVATED, p) },
    Rule("""^(?:Signed|Re-signed) (.+?) to an? ([a-z]+)-year (?:contract )?extension$""") { m, p ->
        Move(MoveKind.EXTENSION, p, years = years(m))
    },
    Rule("""^(?:Signed|Re-signed) (.+?) to an? ([a-z]+)-year,? entry-level (?:contract|deal)$""") { m, p ->
        Move(MoveKind.ENTRY_CONTRACT, p, years = years(m))
    },
    Rule("""^(?:Signed|Re-signed|Agreed to terms with) (.+?) (?:to|on) an? ([a-z]+)-year (?:contract|deal)$""") { m, p ->
        Move(MoveKind.CONTRACT, p, years = years(m))
    },
    Rule("""^Claimed (.+?) off waivers from (?:the )?([^()]+)$""") { m, p -> Move(MoveKind.CLAIMED, p, m.text(2)) },
)

private val NUMBERS = listOf("one", "two", "three", "four", "five", "six", "seven", "eight")

private fun years(m: MatchResult) = NUMBERS.indexOf(m.groupValues[2]).takeIf { it >= 0 }?.plus(1)

private fun parseMove(sentence: String): Move? {
    for (rule in RULES) {
        val match = rule.regex.find(sentence) ?: continue
        val people = people(match.groupValues[1]) ?: return null
        val move = rule.build(match, people)
        // Un complément inattendu dans le lieu trahit une phrase plus complexe que la règle.
        if (move.place?.let { it.contains(SMALL_WORDS) || !it.first().isUpperCase() || it.contains(" and ") } == true) return null
        if (move.kind in setOf(MoveKind.EXTENSION, MoveKind.CONTRACT, MoveKind.ENTRY_CONTRACT) && move.years == null) return null
        return move
    }
    return null
}

private fun people(text: String): List<MovePerson>? = text.split(Regex(""",\s*(?:and\s+)?|\s+and\s+""")).map { part ->
    if (part.contains(SMALL_WORDS)) return null
    val m = POSITION.find(part.trim()) ?: return null
    MovePerson(m.groupValues[2], m.groupValues[1].ifBlank { null })
}

// --- Joueurs ---

/** Compare des noms venus de sources différentes : sans accents, ponctuation ni majuscules. */
fun nameKey(name: String): String =
    Normalizer.normalize(name, Normalizer.Form.NFD).filter { it.isLetter() && it.code < 128 }.lowercase()

/** Meilleurs de l'équipe; les joueurs à zéro ne sont pas des meneurs. */
fun <N : Comparable<N>> leaders(stats: ClubStats, count: Int, value: (SkaterStats) -> N, zero: N): List<SkaterStats> =
    stats.skaters.filter { value(it) > zero }
        .sortedWith(compareByDescending(value).thenByDescending { it.points }.thenBy { it.games }).take(count)

/** Le gardien qui a joué au moins le quart des matchs du plus utilisé : sans cela, un seul bon soir suffirait. */
fun rankedGoalies(stats: ClubStats): List<GoalieStats> {
    val most = stats.goalies.maxOfOrNull { it.games } ?: return emptyList()
    return stats.goalies.filter { it.games > 0 && it.games * 4 >= most }.sortedByDescending { it.savePct }
}

/** Points cumulés, du premier match au dernier. */
fun cumulativePoints(log: List<LogEntry>): List<Pair<LogEntry, Int>> {
    var total = 0
    return log.sortedBy { it.date }.map { total += it.points; it to total }
}

/** Efficacité depuis le début de la saison, après chaque match où le gardien a reçu des tirs. */
fun runningSavePct(log: List<LogEntry>): List<Pair<LogEntry, Double>> {
    var shots = 0
    var goals = 0
    return log.sortedBy { it.date }.mapNotNull {
        shots += it.shotsAgainst ?: 0
        goals += it.goalsAgainst ?: 0
        if (shots == 0) null else it to (shots - goals).toDouble() / shots
    }
}
