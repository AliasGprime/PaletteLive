# PaletteLive

**Une palette, c'est la lame du bâton de hockey.** PaletteLive est une application Android en français pour suivre les Canadiens de Montréal en direct : score, calendrier, classement et statistiques.

<p>
  <img src="docs/captures/accueil.png" width="24%" alt="Accueil : carte du match et fiche de la saison">
  <img src="docs/captures/match.png" width="24%" alt="Détail d'un match">
  <img src="docs/captures/classement.png" width="24%" alt="Classement de la division, Canadiens en évidence">
  <img src="docs/captures/course.png" width="24%" alt="Course aux séries, thème sombre">
  <img src="docs/captures/equipe.png" width="24%" alt="Meneurs de l'équipe">
  <img src="docs/captures/joueur.png" width="24%" alt="Fiche d'un joueur, graphique des points">
</p>

## Installer

Il faut Android 8 ou plus récent.

1. Sur votre téléphone, ouvrez la [dernière version](https://github.com/AliasGprime/PaletteLive/releases/latest).
2. Touchez le fichier `PaletteLive-….apk` pour le télécharger, puis ouvrez-le.
3. Android demande d'autoriser l'installation depuis votre navigateur : acceptez, puis touchez **Installer**.

Les nouvelles versions s'installent par-dessus l'ancienne, sans perdre vos réglages. L'application vérifie à l'ouverture s'il en existe une et propose de l'installer.

## Ce qu'elle fait

- **Accueil** qui s'adapte au moment : compte à rebours, match en direct ou résultat.
- **Matchs** : calendrier, résultats et détail complet de chaque match.
- **Classement** : division, quatrième as, association, ligue, course aux séries et tableau des séries.
- **Équipe** : formation, meneurs, statistiques triables, fiches de joueurs, blessés, transactions et espoirs.
- **Autres équipes** : calendrier, formation et statistiques des 32 équipes, et tous les matchs du jour.
- **Nouvelles** de plusieurs médias, ouvertes sur leur site.
- **Alertes**, chacune au choix : rappel avant le match, début, but des Canadiens, but de l'adversaire (marqueur, passeurs, score) et résultat final. Un but refusé corrige l'alerte déjà affichée. Chaque alerte a son propre son, au choix. Un mode muet coupe les sons sans perdre les alertes, depuis les réglages ou le widget.
- **Délai anti-divulgâcheur** de 0 à 120 secondes, pour que les alertes ne devancent pas la télé.
- **Carte du match** : chaque tir, but, mise en échec, mise au jeu, revirement et punition placé sur une patinoire, avec le détail par équipe, et le temps estimé de la rondelle dans chaque zone.
- **Widget** petit ou moyen : visible les jours de match, de midi à la fin du match, avec l'heure et les équipes, puis le score en direct. Invisible le reste du temps.
- **Simulateur** qui rejoue le dernier match en accéléré pour tout essayer.
- **Mode sans score** : rien ne trahit le résultat tant que vous ne choisissez pas de le voir.
- Fonctionne hors ligne avec les dernières données reçues, en indiquant leur âge.

## Sources des données

Les matchs, classements et statistiques viennent de l'API Web publique de la LNH, les nouvelles des fils RSS des médias, les blessés et les transactions d'ESPN, le graphique des paris de Polymarket. Aucune donnée n'est inventée : si une source est en panne, l'application le dit. Le détail se trouve dans [docs/SOURCES.md](docs/SOURCES.md).

## Vie privée

Aucun compte, aucune publicité, aucun pistage, aucun serveur. Vos réglages restent sur votre téléphone. L'application communique directement avec les sources de données, qui voient votre adresse IP comme n'importe quel site Web.

## Avis légal

Projet de partisan, **non officiel**. PaletteLive n'est ni affilié à la Ligue nationale de hockey ou aux Canadiens de Montréal, ni approuvé par eux. Les noms, logos et marques appartiennent à leurs propriétaires. Ce dépôt et l'APK ne contiennent aucun logo ni photo de la ligue ou des équipes : ils sont chargés à l'affichage depuis les serveurs de la LNH et peuvent être désactivés.

Code sous [licence MIT](LICENSE). Police Barlow Condensed sous [SIL OFL 1.1](docs/licences/BarlowCondensed-OFL.txt).

## Développement

Kotlin et Jetpack Compose, avec un JDK 21 : `./gradlew testDebugUnitTest lintDebug assembleDebug`. Voir [CLAUDE.md](CLAUDE.md) pour l'architecture et [docs/DECISIONS.md](docs/DECISIONS.md) pour les choix.

---

## In English

PaletteLive is an unofficial, open-source Android app, in Quebec French, for following the Montréal Canadiens. "Palette" is Quebec French for the blade of a hockey stick. No account, ads, tracking or server. Not affiliated with or endorsed by the NHL or the Montréal Canadiens. Download the APK from [Releases](https://github.com/AliasGprime/PaletteLive/releases/latest) (Android 8+).
