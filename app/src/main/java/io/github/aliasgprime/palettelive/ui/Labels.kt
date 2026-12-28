package io.github.aliasgprime.palettelive.ui

import android.content.res.Resources
import io.github.aliasgprime.palettelive.R
import io.github.aliasgprime.palettelive.logic.Move
import io.github.aliasgprime.palettelive.logic.MoveKind
import io.github.aliasgprime.palettelive.model.*
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** Traduit les données en textes affichables. Partagé par l'interface, les alertes et le widget. */
class Labels(private val res: Resources) {
    private val locale: Locale = Locale.CANADA_FRENCH

    // --- Dates et heures, dans le fuseau du téléphone ---

    fun zoned(millis: Long): ZonedDateTime = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())

    fun time(millis: Long): String = zoned(millis).format(DateTimeFormatter.ofPattern("H 'h' mm", locale))

    fun day(date: LocalDate, today: LocalDate = LocalDate.now()): String = when (date) {
        today -> res.getString(R.string.today)
        today.plusDays(1) -> res.getString(R.string.tomorrow)
        today.minusDays(1) -> res.getString(R.string.yesterday)
        else -> date.format(DateTimeFormatter.ofPattern("EEE d MMM", locale))
    }

    fun longDay(date: LocalDate): String = date.format(DateTimeFormatter.ofPattern("EEEE d MMMM", locale))

    fun fullDate(iso: String): String = runCatching {
        LocalDate.parse(iso).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale))
    }.getOrDefault(iso)

    fun shortDate(iso: String): String = runCatching {
        LocalDate.parse(iso.take(10)).format(DateTimeFormatter.ofPattern("d MMM", locale))
    }.getOrDefault(iso)

    /** Jour d'un instant exprimé en temps universel, dans le fuseau du téléphone. ESPN omet les secondes. */
    fun shortInstant(iso: String): String = runCatching {
        java.time.OffsetDateTime.parse(iso).atZoneSameInstant(ZoneId.systemDefault()).toLocalDate().toString()
    }.getOrDefault(iso).let(::shortDate)

    fun gameDay(game: Game): String = day(zoned(game.startMillis).toLocalDate())

    fun gameTime(game: Game): String =
        if (game.timeTbd) res.getString(R.string.time_tbd) else time(game.startMillis)

    fun gameDayTime(game: Game): String = res.getString(R.string.date_time, gameDay(game), gameTime(game))

    fun age(fromMillis: Long, now: Long): String {
        val minutes = ((now - fromMillis) / 60_000).coerceAtLeast(0)
        return when {
            minutes < 1 -> res.getString(R.string.duration_now)
            minutes < 60 -> res.getString(R.string.duration_minutes, minutes.toInt())
            minutes < 48 * 60 -> res.getString(R.string.duration_hours, (minutes / 60).toInt())
            else -> (minutes / (24 * 60)).toInt().let { res.getQuantityString(R.plurals.duration_days, it, it) }
        }
    }

    // --- Nombres ---

    fun ordinal(n: Int): String =
        if (n == 1) res.getString(R.string.ordinal_first) else res.getString(R.string.ordinal_other, n)

    fun signed(n: Int): String = when {
        n > 0 -> "+$n"
        n < 0 -> "−${-n}"
        else -> "0"
    }

    fun decimal(value: Double, digits: Int): String = NumberFormat.getNumberInstance(locale).apply {
        minimumFractionDigits = digits
        maximumFractionDigits = digits
    }.format(value)

    /** Efficacité d'un gardien, selon l'usage : « ,907 ». */
    fun savePct(value: Double?): String = value?.let { decimal(it, 3).removePrefix("0") } ?: "–"

    fun percent(ratio: Double): String = res.getString(R.string.percent, decimal(ratio * 100, 1))

    fun percent(whole: Int): String = res.getString(R.string.percent, "$whole")

    fun toi(seconds: Int): String = "%d:%02d".format(Locale.ROOT, seconds / 60, seconds % 60)

    fun season(season: Int): String = "$season".let { if (it.length == 8) "${it.take(4)}-${it.drop(4)}" else it }

    // --- Matchs ---

    fun period(period: Period): String = when (period.type) {
        PeriodType.SO -> res.getString(R.string.shootout)
        PeriodType.OT ->
            if (period.overtimeNumber == 1) res.getString(R.string.overtime)
            else res.getString(R.string.overtime_other, period.overtimeNumber)
        PeriodType.REG ->
            if (period.number == 1) res.getString(R.string.period_first)
            else res.getString(R.string.period_other, period.number)
    }

    fun periodShort(period: Period): String = when (period.type) {
        PeriodType.SO -> res.getString(R.string.shootout_short)
        PeriodType.OT ->
            if (period.overtimeNumber == 1) res.getString(R.string.overtime_short)
            else res.getString(R.string.overtime_short_other, period.overtimeNumber)
        PeriodType.REG -> res.getString(R.string.period_short, period.number)
    }

    /** État sans l'horloge : « 2e période », « Final (prol.) », « Reporté »… */
    fun state(game: Game): String = when (game.phase) {
        GamePhase.UPCOMING -> gameDayTime(game)
        GamePhase.PREGAME -> res.getString(R.string.state_pregame)
        GamePhase.LIVE -> game.period?.let(::period) ?: res.getString(R.string.state_live)
        GamePhase.INTERMISSION -> game.period?.let {
            if (it.type == PeriodType.REG) res.getString(R.string.state_intermission_after, ordinal(it.number)) else null
        } ?: res.getString(R.string.state_intermission)
        GamePhase.FINAL -> when (game.endedIn) {
            PeriodType.OT -> res.getString(R.string.state_final_ot)
            PeriodType.SO -> res.getString(R.string.state_final_so)
            else -> res.getString(R.string.state_final)
        }
        GamePhase.POSTPONED -> res.getString(R.string.state_postponed)
        GamePhase.SUSPENDED -> res.getString(R.string.state_suspended)
        GamePhase.CANCELLED -> res.getString(R.string.state_cancelled)
    }

    /** Temps à jouer ou durée restante de l'entracte. */
    fun clock(game: Game): String? {
        val clock = game.clock ?: return null
        if (game.period?.type == PeriodType.SO) return null
        return when (game.phase) {
            GamePhase.INTERMISSION -> res.getString(R.string.intermission_left, clock.remaining)
            GamePhase.LIVE ->
                if (clock.seconds == 0) res.getString(R.string.end_of_period)
                else res.getString(R.string.time_left, clock.remaining)
            else -> null
        }
    }

    fun stateWithClock(game: Game): String = listOfNotNull(state(game), clock(game)).joinToString(" · ")

    /** Description complète d'un match pour TalkBack. */
    fun describe(game: Game, hidden: Boolean): String {
        val away = game.away
        val home = game.home
        val awayScore = away.score
        val homeScore = home.score
        return if (!hidden && awayScore != null && homeScore != null) {
            res.getString(R.string.score_a11y, away.team.name, awayScore, home.team.name, homeScore, stateWithClock(game))
        } else {
            val state = when {
                hidden && (game.phase.isLive || game.phase == GamePhase.FINAL) -> res.getString(R.string.score_hidden)
                else -> state(game)
            }
            res.getString(R.string.matchup_a11y, away.team.name, home.team.name, state)
        }
    }

    /** « les Rangers », « le Wild », « l’Avalanche ». L'API ne fournit pas les articles. */
    fun withArticle(abbrev: String, name: String): String = res.getString(
        when (abbrev) {
            "TBL", "MIN", "SEA", "UTA" -> R.string.article_singular
            "COL" -> R.string.article_elided
            else -> R.string.article_plural
        },
        name,
    )

    /** « des Rangers », « du Wild », « de l’Avalanche ». */
    fun ofTeam(abbrev: String, name: String): String = res.getString(
        when (abbrev) {
            "TBL", "MIN", "SEA", "UTA" -> R.string.article_of_singular
            "COL" -> R.string.article_of_elided
            else -> R.string.article_of_plural
        },
        name,
    )

    /** « contre les Rangers » à domicile, « chez les Rangers » à l'étranger. */
    fun versus(game: Game, team: String): String {
        val opponent = game.opponentOf(team).team
        val id = if (game.isHome(team)) R.string.versus_home else R.string.versus_away
        return res.getString(id, withArticle(opponent.abbrev, opponent.name))
    }

    fun outcome(outcome: Outcome, long: Boolean = false): String = res.getString(
        when (outcome) {
            Outcome.WIN -> if (long) R.string.result_win_long else R.string.result_win
            Outcome.LOSS -> if (long) R.string.result_loss_long else R.string.result_loss
            Outcome.OT_LOSS -> if (long) R.string.result_ot_loss_long else R.string.result_ot_loss
        },
    )

    /** Diffuseurs canadiens d'abord; les américains seulement s'il n'y en a pas d'autres. */
    fun broadcasts(game: Game): String? {
        val canadian = game.broadcasts.filter { it.country == "CA" }
        return canadian.ifEmpty { game.broadcasts }.joinToString(", ") { it.network }
            .ifBlank { null }?.let { res.getString(R.string.tv_on, it) }
    }

    fun powerPlay(pp: PowerPlay): String =
        if (pp.remaining == null) res.getString(R.string.powerplay_now, pp.team, pp.own, pp.other)
        else res.getString(R.string.powerplay_now_time, pp.team, pp.own, pp.other, pp.remaining)

    fun series(game: Game): String? {
        val s = game.series ?: return null
        return series(game.home.team, s.homeWins, game.away.team, s.awayWins, s.needed)
    }

    fun series(a: Team, aWins: Int, b: Team, bWins: Int, needed: Int = 4): String {
        val ahead = if (aWins > bWins) a else b
        val high = maxOf(aWins, bWins)
        val low = minOf(aWins, bWins)
        return when {
            aWins == bWins -> res.getString(R.string.series_tied, aWins, bWins)
            high >= needed -> res.getString(R.string.series_won, withArticle(ahead.abbrev, ahead.name), high, low)
            else -> res.getString(R.string.series_leads, ofTeam(ahead.abbrev, ahead.name), high, low)
        }
    }

    fun goalNote(goal: Goal): String? = listOfNotNull(
        when (goal.strength) {
            Strength.POWER_PLAY -> res.getString(R.string.goal_pp)
            Strength.SHORT_HANDED -> res.getString(R.string.goal_sh)
            Strength.PENALTY_SHOT -> res.getString(R.string.goal_ps)
            Strength.EVEN -> null
        },
        if (goal.emptyNet) res.getString(R.string.goal_en) else null,
    ).joinToString(", ").ifBlank { null }

    fun scorer(goal: Goal): String {
        val name = goal.scorer ?: return res.getString(R.string.scorer_pending)
        return goal.scorerTotal?.let { res.getString(R.string.goal_total, name, it) } ?: name
    }

    fun assists(goal: Goal): String =
        if (goal.assists.isEmpty()) {
            if (goal.scorer == null) "" else res.getString(R.string.unassisted)
        } else {
            goal.assists.joinToString(", ") { a ->
                a.total?.let { res.getString(R.string.goal_total, a.name, it) } ?: a.name
            }
        }

    fun streak(code: String, count: Int): String? {
        val plural = when (code) {
            "W" -> R.plurals.streak_wins
            "L" -> R.plurals.streak_losses
            "OT" -> R.plurals.streak_ot_losses
            else -> return null
        }
        return res.getQuantityString(plural, count, count)
    }

    fun streakShort(code: String, count: Int): String = when (code) {
        "W" -> res.getString(R.string.result_win)
        "L" -> res.getString(R.string.result_loss)
        "OT" -> res.getString(R.string.result_ot_loss)
        else -> return "–"
    } + count

    /** Rang d'accès aux séries : « 1er de division », « 2e quatrième as ». */
    fun seed(code: String): String {
        val rank = code.lastOrNull()?.digitToIntOrNull() ?: return code
        return when {
            code.startsWith("WC") -> res.getString(R.string.seed_wildcard, ordinal(rank))
            code.startsWith("D") -> res.getString(R.string.seed_division, ordinal(rank))
            else -> code
        }
    }

    fun division(name: String): String = when (name) {
        "Atlantic" -> res.getString(R.string.division_atlantic)
        "Metropolitan" -> res.getString(R.string.division_metropolitan)
        "Central" -> res.getString(R.string.division_central)
        "Pacific" -> res.getString(R.string.division_pacific)
        else -> name
    }

    fun conference(name: String): String = when (name) {
        "Eastern" -> res.getString(R.string.conference_east)
        "Western" -> res.getString(R.string.conference_west)
        else -> name
    }

    // --- Fil des événements ---

    fun event(kind: String): String = res.getString(
        when (kind) {
            "goal" -> R.string.ev_goal
            "shot-on-goal" -> R.string.ev_shot
            "missed-shot" -> R.string.ev_missed_shot
            "blocked-shot" -> R.string.ev_blocked_shot
            "hit" -> R.string.ev_hit
            "faceoff" -> R.string.ev_faceoff
            "penalty" -> R.string.ev_penalty
            "delayed-penalty" -> R.string.ev_delayed_penalty
            "giveaway" -> R.string.ev_giveaway
            "takeaway" -> R.string.ev_takeaway
            "stoppage" -> R.string.ev_stoppage
            "period-start" -> R.string.ev_period_start
            "period-end" -> R.string.ev_period_end
            "game-end" -> R.string.ev_game_end
            "shootout-complete" -> R.string.ev_shootout_complete
            "failed-shot-attempt" -> R.string.ev_failed_shot
            else -> R.string.ev_other
        },
    )

    /** Nom d'un groupe d'événements sur la page de la patinoire. */
    fun eventGroup(kind: String): String = when (kind) {
        "goal" -> R.string.scoring
        "shot-on-goal" -> R.string.group_saved
        "missed-shot" -> R.string.group_missed
        "blocked-shot" -> R.string.group_blocked
        "faceoff" -> R.string.stat_faceoff
        "hit" -> R.string.stat_hits
        "giveaway" -> R.string.stat_giveaways
        "takeaway" -> R.string.stat_takeaways
        "penalty" -> R.string.penalties
        else -> null
    }?.let(res::getString) ?: event(kind)

    /** Ce que la source précise sur un événement : type de tir, gardien, joueur touché, motif. */
    fun eventDetail(event: PlayEvent, goals: List<Goal>): String {
        fun with(id: Int, name: String?) = name?.let { res.getString(id, it) }
        val shot = event.shotType?.let(::shotType)
        val parts = when (event.kind) {
            "goal" -> {
                val goal = goals.firstOrNull { it.eventId == event.eventId }
                listOf(shot, goal?.let(::assists), goal?.let(::goalNote))
            }
            "shot-on-goal" -> listOf(shot, with(R.string.detail_saved, event.goalie))
            "missed-shot", "failed-shot-attempt" -> listOf(shot, event.reason?.let(::miss))
            "blocked-shot" -> listOf(with(R.string.detail_blocked, event.otherPlayer))
            "hit" -> listOf(with(R.string.detail_against, event.otherPlayer))
            "faceoff" -> listOf(with(R.string.detail_against, event.otherPlayer))
            "penalty" -> listOf(event.reason?.let(::penalty), with(R.string.penalty_drawn, event.otherPlayer))
            else -> emptyList()
        }
        return parts.filterNot { it.isNullOrBlank() }.joinToString(" · ")
    }

    private fun shotType(key: String): String? = when (key) {
        "wrist" -> R.string.shot_wrist
        "snap" -> R.string.shot_snap
        "slap" -> R.string.shot_slap
        "backhand" -> R.string.shot_backhand
        "tip-in", "deflected" -> R.string.shot_deflected
        "wrap-around" -> R.string.shot_wrap
        "between-legs" -> R.string.shot_between_legs
        "bat", "poke" -> R.string.shot_poke
        else -> null
    }?.let(res::getString)

    private fun miss(reason: String): String? = when {
        reason.startsWith("wide") || reason.startsWith("high-and-wide") -> R.string.miss_wide
        reason == "above-crossbar" -> R.string.miss_over
        reason.endsWith("post") -> R.string.miss_post
        reason == "hit-crossbar" -> R.string.miss_crossbar
        reason == "short" -> R.string.miss_short
        else -> null
    }?.let(res::getString)

    fun stoppage(reason: String): String? = when {
        reason == "icing" -> R.string.st_icing
        reason == "offside" -> R.string.st_offside
        reason.startsWith("goalie-stopped") || reason == "goalie-puck-frozen-played-from-beyond-center" -> R.string.st_goalie
        reason.startsWith("puck-frozen") || reason == "skater-puck-frozen" -> R.string.st_frozen
        reason == "puck-in-netting" -> R.string.st_netting
        reason == "puck-in-benches" -> R.string.st_bench
        reason == "puck-in-crowd" -> R.string.st_crowd
        reason == "tv-timeout" -> R.string.st_tv
        reason == "high-stick" -> R.string.st_high_stick
        reason == "hand-pass" -> R.string.st_hand_pass
        reason.startsWith("net-dislodged") -> R.string.st_net_off
        reason.endsWith("timeout") -> R.string.st_timeout
        reason.contains("injury") -> R.string.st_injury
        reason.startsWith("chlg") && reason.contains("off-side") -> R.string.st_challenge_offside
        reason.startsWith("chlg") && reason.contains("interference") -> R.string.st_challenge_interference
        reason.startsWith("chlg") -> R.string.st_challenge
        reason.startsWith("video-review") -> R.string.st_review
        else -> null
    }?.let(res::getString)

    fun penalty(key: String): String {
        val id = when {
            key.startsWith("abuse") || key.startsWith("abusive") -> R.string.pen_abuse
            key.startsWith("boarding") -> R.string.pen_boarding
            key == "broken-stick" || key == "playing-without-a-stick" -> R.string.pen_broken_stick
            key.startsWith("butt-ending") -> R.string.pen_butt_ending
            key.startsWith("charging") -> R.string.pen_charging
            key.startsWith("clipping") -> R.string.pen_clipping
            key == "closing-hand-on-puck" -> R.string.pen_closing_hand
            key.startsWith("cross-check") -> R.string.pen_cross_checking
            key.contains("puck-over-glass") -> R.string.pen_delay_glass
            key.contains("face-off") || key.contains("faceoff") -> R.string.pen_delay_faceoff
            key.contains("unsuccessful-challenge") -> R.string.pen_delay_challenge
            key.startsWith("delay") -> R.string.pen_delay
            key.startsWith("elbowing") -> R.string.pen_elbowing
            key == "embellishment" || key == "diving" -> R.string.pen_embellishment
            key.startsWith("fighting") -> R.string.pen_fighting
            key.contains("goalkeeper") || key.contains("goalie") -> R.string.pen_goalie_interference
            key.startsWith("illegal-check-to-head") -> R.string.pen_head_check
            key == "high-sticking-double-minor" -> R.string.pen_high_sticking_double
            key.startsWith("high-sticking") -> R.string.pen_high_sticking
            key == "holding-the-stick" -> R.string.pen_holding_stick
            key.startsWith("holding") -> R.string.pen_holding
            key.startsWith("hooking") -> R.string.pen_hooking
            key.startsWith("instigator") -> R.string.pen_instigator
            key.startsWith("interference") -> R.string.pen_interference
            key.startsWith("kneeing") -> R.string.pen_kneeing
            key.startsWith("game-misconduct") || key == "match-penalty" -> R.string.pen_game_misconduct
            key.startsWith("misconduct") -> R.string.pen_misconduct
            key.startsWith("roughing") -> R.string.pen_roughing
            key.startsWith("slashing") -> R.string.pen_slashing
            key.startsWith("slew-footing") -> R.string.pen_slew_footing
            key.startsWith("spearing") -> R.string.pen_spearing
            key.startsWith("too-many-men") -> R.string.pen_too_many
            key.startsWith("tripping") -> R.string.pen_tripping
            key.startsWith("unsportsmanlike") -> R.string.pen_unsportsmanlike
            key.startsWith("checking-from-behind") -> R.string.pen_checking_behind
            key.startsWith("ps-") -> R.string.pen_penalty_shot
            else -> null
        }
        return id?.let(res::getString) ?: key.replace('-', ' ').replaceFirstChar { it.titlecase(locale) }
    }

    fun teamStat(category: String): String? = when (category) {
        "sog" -> R.string.stat_sog
        "faceoffWinningPctg" -> R.string.stat_faceoff
        "powerPlay" -> R.string.stat_powerplay
        "pim" -> R.string.stat_pim
        "hits" -> R.string.stat_hits
        "blockedShots" -> R.string.stat_blocks
        "giveaways" -> R.string.stat_giveaways
        "takeaways" -> R.string.stat_takeaways
        else -> null
    }?.let(res::getString)

    // --- Joueurs ---

    fun position(code: String): String = when (code) {
        "C" -> res.getString(R.string.pos_center)
        "L", "LW" -> res.getString(R.string.pos_left)
        "R", "RW" -> res.getString(R.string.pos_right)
        "F" -> res.getString(R.string.pos_forward)
        "D" -> res.getString(R.string.pos_defense)
        "G" -> res.getString(R.string.pos_goalie)
        else -> code
    }

    fun gaa(value: Double?): String = value?.let { decimal(it, 2) } ?: "–"

    fun height(cm: Int): String {
        val inches = Math.round(cm / 2.54).toInt()
        return res.getString(R.string.height_value, decimal(cm / 100.0, 2), inches / 12, inches % 12)
    }

    fun weight(kg: Int): String = res.getString(R.string.weight_value, kg, Math.round(kg * 2.20462).toInt())

    fun years(birthDate: String): String? = runCatching {
        res.getString(R.string.years_old, java.time.Period.between(LocalDate.parse(birthDate), LocalDate.now()).years)
    }.getOrNull()

    fun decision(code: String?): String = when (code) {
        "W" -> res.getString(R.string.result_win)
        "L" -> res.getString(R.string.result_loss)
        "O" -> res.getString(R.string.result_ot_loss)
        else -> "–"
    }

    // --- Blessés et transactions. Un terme inconnu reste tel que la source l'écrit. ---

    fun injuryStatus(status: String): String = when (status) {
        "Injured Reserve" -> res.getString(R.string.inj_reserve)
        "Out" -> res.getString(R.string.inj_out)
        "Day-To-Day" -> res.getString(R.string.inj_day)
        else -> status
    }

    fun bodyPart(injury: Injury): String? {
        val part = injury.bodyPart ?: return null
        val name = when (part) {
            "Upper Body" -> R.string.inj_upper
            "Lower Body" -> R.string.inj_lower
            "Undisclosed", "Not Specified" -> R.string.inj_undisclosed
            "Knee" -> R.string.inj_knee
            "Shoulder" -> R.string.inj_shoulder
            "Ankle" -> R.string.inj_ankle
            "Neck" -> R.string.inj_neck
            "Illness" -> R.string.inj_illness
            "Finger" -> R.string.inj_finger
            "Back" -> R.string.inj_back
            "Hamstring" -> R.string.inj_hamstring
            "Forearm" -> R.string.inj_forearm
            "Wrist" -> R.string.inj_wrist
            "Achilles" -> R.string.inj_achilles
            "Abdomen" -> R.string.inj_abdomen
            "Impaired Vision" -> R.string.inj_vision
            "Jaw" -> R.string.inj_jaw
            "Hand" -> R.string.inj_hand
            "Hip" -> R.string.inj_hip
            "Arm" -> R.string.inj_arm
            "Pectoral" -> R.string.inj_pectoral
            "Head" -> R.string.inj_head
            "Concussion" -> R.string.inj_concussion
            "Foot" -> R.string.inj_foot
            "Leg" -> R.string.inj_leg
            "Groin" -> R.string.inj_groin
            "Personal" -> R.string.inj_personal
            else -> null
        }?.let(res::getString) ?: part
        return when (injury.side) {
            "Left" -> res.getString(R.string.inj_side_left, name)
            "Right" -> res.getString(R.string.inj_side_right, name)
            else -> name
        }
    }

    fun move(kind: MoveKind): String = res.getString(
        when (kind) {
            MoveKind.RECALL -> R.string.move_recall
            MoveKind.EMERGENCY_RECALL -> R.string.move_emergency
            MoveKind.ASSIGNMENT -> R.string.move_assignment
            MoveKind.INJURED -> R.string.move_injured
            MoveKind.LONG_TERM_INJURED -> R.string.move_long_term
            MoveKind.WAIVERS -> R.string.move_waivers
            MoveKind.BACK_FROM_INJURY -> R.string.move_back
            MoveKind.ACTIVATED -> R.string.move_activated
            MoveKind.EXTENSION -> R.string.move_extension
            MoveKind.CONTRACT -> R.string.move_contract
            MoveKind.ENTRY_CONTRACT -> R.string.move_entry
            MoveKind.CLAIMED -> R.string.move_claimed
        },
    )

    /** Ville, ligue ou durée du contrat. */
    fun moveDetail(move: Move): String? = when {
        move.years != null -> res.getQuantityString(R.plurals.move_years, move.years, move.years)
        move.place == null -> null
        move.league == null -> move.place
        else -> res.getString(
            R.string.move_place,
            move.place,
            res.getString(if (move.league == "AHL") R.string.league_ahl else R.string.league_echl),
        )
    }
}
