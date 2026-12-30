# Sources de données

Chaque source a été appelée pour vrai le 26 décembre 2026, avant l'écriture des écrans. Les réponses
enregistrées ce jour-là servent aux tests (`app/src/test/resources/fixtures/`). Aucun point d'accès ni
champ n'est supposé : ce qui n'apparaît pas ici n'est pas utilisé.

Aucune de ces sources n'est un service garanti. Chacune est isolée : si l'une tombe, les autres continuent.

## API publique de la LNH

Base : `https://api-web.nhle.com/v1`. Sans clé, non documentée officiellement. Une ressource inconnue
répond 404 avec du HTML. Les chemins `now` et `current` répondent par une redirection.

| Chemin | Contenu | Relecture au plus tôt |
|---|---|---|
| `/club-schedule-season/{équipe}/now` | calendrier et résultats (89 matchs, dont 5 préparatoires) | 30 min, 3 min près d'un match |
| `/gamecenter/{id}/play-by-play` | fil du match : score, temps, buts, punitions, tirs | au renouvellement de la LNH (environ 20 s) en direct, 60 s à l'entracte |
| `/gamecenter/{id}/landing` | trois étoiles, sommaire | 2 min en direct |
| `/gamecenter/{id}/boxscore` | statistiques des joueurs et gardiens | 1 min en direct |
| `/gamecenter/{id}/right-rail` | statistiques d'équipe, duels de la saison, officiels | 1 min en direct |
| `/standings/now` | classement complet | 30 min ou plus |
| `/roster/{équipe}/current`, `/club-stats/{équipe}/now`, `/prospects/{équipe}` | formation, statistiques, espoirs | 30 min ou plus |
| `/player/{id}/landing`, `/player/{id}/game-log/now` | fiche et matchs d'un joueur | 30 min ou plus |
| `/score/{date}` | matchs de la ligue pour une journée | selon les matchs en cours |
| `/playoff-bracket/{année}` | tableau des séries | 30 min ou plus |

Un match terminé et officiel n'est jamais rechargé.

Présences d'un match terminé, pour les simulations seulement :
`https://api.nhle.com/stats/rest/en/shiftcharts?cayenneExp=gameId={id}`. Un seul appel par match, gardé ensuite.

### Particularités observées

- **Joueurs sur la glace** (`summary.iceSurface` du fil du match) : patineurs, gardien et banc des punitions avec
  `secondsRemaining`. Vide à l'entracte et après le match. Le banc se vide parfois trop tôt, surtout pour une punition
  d'équipe : si l'équipe a moins de patineurs que l'autre, l'application le complète avec le fil du match.
- **Relevé des présences** : seules les lignes de `typeCode` 517 sont des présences; les autres (505) marquent des buts.
- `gameState` : `FUT`, `PRE`, `LIVE`, `CRIT`, `OVER`, `FINAL`, `OFF`. Reports et annulations sont dans
  `gameScheduleState` : `OK`, `PPD`, `SUSP`, `CNCL`, `TBD`.
- `teamAbbrev` est tantôt un texte, tantôt un objet selon le point d'accès.
- Le fil ne donne que les identifiants des joueurs ; les noms viennent de `rosterSpots` dans la même réponse.
- `xCoord` et `yCoord` donnent la position en pieds à partir du centre (±100, ±42,5). `homeTeamDefendingSide` (`left` ou
  `right`) dit de quel côté l'équipe locale défend. Un tir bloqué est placé là où il a été bloqué et appartient au tireur.
  Vérifié sur 618 matchs le 28 décembre 2026 : ces champs y sont toujours.
- `edge/team-zone-time-details/{équipe}/now` donne le temps par zone, mais en moyenne de saison seulement. L'application ne
  l'appelle pas : il a servi à vérifier l'estimation par match (voir DECISIONS.md).
- `situationCode` : gardien visiteur, patineurs visiteurs, patineurs locaux, gardien local.
- Tirs de barrage : chaque but réussi est un événement `goal` de la période `SO`, sans changer le pointage.
- Un but refusé disparaît du fil et un arrêt de jeu apparaît avec un motif comme `chlg-hm-off-side`.
- **En direct**, un but peut apparaître sans marqueur, disparaître, puis revenir ; les passes arrivent souvent
  plus tard et l'heure du but peut bouger de quelques secondes. Observé pendant Toronto–Montréal le 26 décembre 2026.
- Le nombre d'avantages numériques peut brièvement valoir « 0/-1 » ; cette ligne est alors masquée.
- `playoff-bracket` renvoie une **projection** pendant la saison (séries à 0 victoire) : l'application le dit.
- La saison 2026-2027 compte 84 matchs. Ce nombre est compté dans le calendrier, pas écrit dans le code.

## Nouvelles (flux RSS)

Seuls le titre, la source, la date et un court extrait fourni par le flux sont affichés. L'article s'ouvre
sur le site d'origine.

| Source | Adresse |
|---|---|
| RDS | `https://www.rds.ca/arc/outboundfeeds/rss/category/hockey/canadiens/?outputType=xml` |
| La Presse | `https://www.lapresse.ca/sports/hockey/rss` |
| Radio-Canada | `https://ici.radio-canada.ca/info/rss/sports/hockey` |
| Le Journal de Montréal | `https://www.journaldemontreal.com/sports/hockey/rss.xml` |
| Google Actualités (fr-CA) | recherche RSS, lecteur personnel et non commercial |
| HabsWorld (anglais) | flux du site |

Les dates de RDS sont en temps universel malgré le décalage affiché ; l'application les corrige.

Écartées après essai : TVA Sports (404), Le Devoir section hockey (404), Habs Eyes on the Prize (403),
The Gazette (page HTML au lieu d'un flux).

## Blessés et transactions (ESPN)

`https://site.api.espn.com/apis/site/v2/sports/hockey/nhl/injuries` et `.../transactions?limit=500`.
Données de toute la ligue, en anglais, filtrées dans l'application. Les états et parties du corps connus sont
traduits par des règles fixes ; tout texte non reconnu est affiché tel quel et signalé comme étant en anglais.

## Mises à jour

`https://api.github.com/repos/AliasGprime/PaletteLive/releases/latest`, au plus une fois par jour.

## Paris (Polymarket)

Lecture seule, publique, sans compte ni clé. Vérifié le 28 décembre 2026.

- `https://gamma-api.polymarket.com/events?slug=nhl-<visiteur>-<local>-<date>` : marché d'un match. La date est celle du
  calendrier de la LNH. Les codes sont ceux de la LNH en minuscules, sauf `mon`, `tb`, `las`, `cal`, `nj`, `sj` et `utah`.
  Le marché du gagnant porte le type `moneyline`; `clobTokenIds` donne le jeton du visiteur, puis celui de l'équipe locale.
- `https://data-api.polymarket.com/v2/prices-history?token_id=<jeton>&start=<s>&end=<s>` : un prix par minute, de 0 à 1.
  Il remplace `clob.polymarket.com/prices-history`, retiré (réponse 410). Une plage couvre au plus 15 jours. Les données à la
  minute sont gardées au moins 7 jours; sans largeur demandée, le service donne ensuite une série moins fine.
- Tous les matchs n'ont pas de marché : Dallas à Montréal, le 27 décembre 2026, n'a pas été trouvé.

## Images

Les logos et photos ne sont ni dans le dépôt ni dans l'APK. Ils sont chargés à l'affichage depuis les adresses
fournies par l'API de la LNH, et se désactivent dans les réglages. Un écusson portant le code de l'équipe les remplace.
