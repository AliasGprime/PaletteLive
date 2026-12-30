# Décisions

## Produit

- **Nom** : défini à un seul endroit, `app/src/main/res/values/app_name.xml`.
- **Onglets** : chaque version n'affiche que les onglets qui fonctionnent. Aucun écran « à venir ».
- **Alertes désactivées au départ** : on les propose sur l'accueil, et la permission n'est demandée qu'à ce moment.
- **Mode sans score** : masque aussi le classement, la fiche et les statistiques, qui trahissent le résultat.
- **Séries** : hors séries, le tableau de l'API est une projection et porte le titre
  « Si les séries commençaient aujourd'hui ».

## Technique

- **Une seule application, un module.** Injection à la main (`AppContainer`) : rien ne justifie une bibliothèque.
- **Cache** : les modèles de l'application sont enregistrés en JSON dans Room, une ligne par ressource, avec la date
  de lecture. Des tables par statistique n'apporteraient rien : aucun écran n'interroge les données par champ.
- **Cadence** (revue le 29 décembre 2026, à la demande de la personne propriétaire) : la LNH sert la même réponse pendant
  19 secondes, donc relire plus souvent ne donne rien. Le fil du match est relu juste après ce renouvellement, d'après les
  en-têtes `Cache-Control` et `Age`, jamais à moins de 10 secondes d'écart. Avant, il faisait la file avec les
  statistiques et pouvait attendre plus d'une minute. Les autres relectures passent par un même régulateur (`Pacer`), une
  aux 20 secondes, et seulement si leur écran est ouvert. Un premier affichage et « tirer pour actualiser » y échappent.
- **ESPN pour le direct** : mesuré pendant un match, pas plus rapide que la LNH dans l'ensemble. Écarté.
- **Source du direct** : le fil `play-by-play` seul. Il est apparu aussi vite que les autres points d'accès et
  contient tout ce qu'il faut pour les alertes.
- **Reconnaître un but** : par son numéro d'événement, puis par équipe, période et heure à 15 secondes près, car
  l'API renumérote et corrige. Un but sans marqueur dont le pointage n'a pas bougé est une ébauche : on attend.
- **Chronomètre qui défile** : accepté par la personne propriétaire. À l'accueil et en tête du match, le temps descend
  chaque seconde entre deux relevés, puis se replace. Estimation d'affichage seulement : il s'arrête après 45 secondes
  sans nouvelles et n'annonce jamais lui-même la fin d'une période. Un écart de huit secondes ou moins est absorbé
  sans faire remonter le temps. La notification garde le temps officiel du dernier relevé.
- **Relevé reçu deux fois** : la LNH renvoie parfois le même temps, ou une copie plus ancienne. Le chronomètre compte
  depuis la première réception de ce temps (`Clock.since`), sinon il remontait de plusieurs secondes.
- **Chronomètre du widget** : une vue `Chronometer`, qu'Android fait descendre lui-même sans réveiller l'application. Il ne
  défile que pendant le suivi d'un match, qui l'arrête trois secondes avant zéro ou sans nouvelles de la LNH.
- **Copies plus anciennes** : pendant un match, un serveur de la LNH renvoie parfois un relevé périmé. Le 29 décembre 2026,
  un but a ainsi été annoncé, « refusé », puis rétabli : trois sonneries. `FeedOrder` garde le dernier relevé si le
  nouveau n'apporte rien et recule, pendant 45 secondes au plus. Le moteur d'alertes exige en plus deux relevés de suite
  pour annuler un but. Un vrai but refusé est donc annoncé environ 20 à 60 secondes plus tard.
- **But annoncé d'après le score** : la LNH change parfois le score un relevé avant de publier le but. L'alerte part dès le
  changement de score, sans marqueur; le détail remplace ensuite la même notification sans sonner. Si le score revient en
  arrière, il faut deux relevés avant d'annoncer un but refusé. Jamais pendant les tirs de barrage.
- **SDK** : minimum 26, cible 37, compilation 37.2 (exigée par les bibliothèques stables actuelles).

## Règles Android qui ont orienté le suivi en direct

- Un service `dataSync` est limité à 6 heures par jour : un match à plusieurs prolongations, après un autre usage,
  pourrait le dépasser. Le suivi utilise le type `specialUse`, sans limite et permis au redémarrage.
- Démarrer un service depuis l'arrière-plan est permis à la réception d'une alarme exacte. L'application emploie
  `USE_EXACT_ALARM` (Android 13 et plus) et `SCHEDULE_EXACT_ALARM` avant.

- Le service tient le processeur éveillé pendant le match seulement, et s'arrête au résultat final. S'il est tué, Android
  le relance ; sinon une alarme le fait dans les dix minutes. L'état du match est enregistré : rien n'est annoncé deux fois.
- Un widget installé suffit à déclencher le suivi, même sans alertes : sinon son score ne serait pas en direct.
- Le délai anti-divulgâcheur retarde les alertes, la notification permanente et le widget, mais pas l'écran du match :
  quelqu'un qui l'ouvre demande le score actuel.
- En mode sans score, les alertes de but sont supprimées : même sans texte, elles révéleraient quelque chose.
- La simulation porte le numéro du vrai match en négatif et suit exactement le chemin d'un vrai match.
  Elle prend place à l'accueil et dans les matchs, toujours marquée « Simulation », mais jamais dans le classement ni les
  statistiques de saison. Les statistiques d'équipe et les avantages numériques sont recalculés à partir des événements.

- Les transactions arrivent en anglais. Seules les tournures reconnues en entier sont traduites; les autres restent
  dans leur langue, avec la mention « en anglais ». Aucune traduction devinée.
- Les nouvelles sont masquées en mode sans score, car leurs titres donnent souvent le résultat.

- La LNH publie un tableau des séries dès l'automne. Tant qu'il reste des matchs de saison à jouer et qu'aucune série n'est
  commencée, il est présenté comme une projection.

- **Son par alerte** : Android fige le son d'un canal de notification à sa création. Changer de son crée donc un nouveau
  canal et supprime l'ancien; l'importance et la vibration choisies dans Android sont reprises. Le canal fait foi : le son
  n'est pas enregistré ailleurs. Les sons fournis sont originaux et calculés par `tools/sons.py`.
- **Temps de la rondelle par zone** : la LNH ne le publie pas match par match. L'application l'estime en partageant le temps
  entre deux événements selon leur position. Deux réglages (traversée du centre, amortissement) ont été établis avec 8
  équipes, puis vérifiés sur les 24 autres (saison 2026-2027, 618 matchs) : l'écart avec la moyenne officielle de saison
  est de 0,6 point en moyenne et de 2 points au plus. L'erreur sur un seul match est plus grande et n'a pas pu être
  mesurée; d'où la mention « estimation » et les pourcentages sans décimale.
- **Carte du match** : visiteur à gauche et équipe locale à droite, comme au tableau. Rouge pour les Canadiens, bleu pour
  l'adversaire, à la demande de la personne propriétaire; les formes diffèrent aussi (rond et losange). Sur la page
  détaillée, la couleur désigne plutôt la catégorie et la forme seule désigne l'équipe. Un appui de deux
  secondes sur le symbole d'une catégorie permet de choisir sa couleur, la même pour les deux équipes.
- **Page du match** : l'onglet « État » (carte, statistiques, joueurs sur la glace) s'ouvre en premier, en direct comme
  pour un match passé. Chaque nouveau point de la carte est entouré d'une onde; rien n'ondule à l'ouverture de la page.
- **Sur la glace** : affiché seulement pendant un match, avec les données de l'appel déjà fait aux 20 secondes. En
  simulation, les joueurs viennent du relevé officiel des présences et les punitions sont calculées avec le fil du match.
- **Domination** : tirs tentés (au but, ratés, bloqués) dans les cinq dernières minutes de jeu. L'avantage est annoncé à
  partir de 60 % d'au moins quatre tirs. La courbe couvre vingt minutes en direct et tout le match une fois terminé.
- **Duel des gardiens** : calculé avec le fil, sans appel de plus. Vérifié contre les chiffres officiels d'un match.
- **Temps de présence en direct** : la LNH ne le donne pas. Il est déduit du relevé où un joueur apparaît, donc précédé
  de « ~ » et arrondi à cinq secondes. Rien n'est affiché pour un joueur déjà présent au premier relevé.
- **Carte du but** : une minute après l'apparition du but dans le fil (au moins huit secondes en simulation rapide). La
  LNH change le score avant de publier le but : la carte peut suivre le score d'environ une minute.
- **Actions du widget** : R8 retirait le constructeur de `ToggleMute`, que Glance appelle par son nom; le haut-parleur n'a
  donc jamais fonctionné dans les versions publiées avant la 1.11.1. Une règle le garde. Le widget se vérifie avec une
  compilation `release`, pas seulement `debug`.
- **Paris** : graphique de Polymarket demandé par la personne propriétaire, en lecture seule, sans lien ni moyen de parier.
  Relu aux 30 secondes en direct, seulement quand la section est à l'écran. Il respecte le délai anti-divulgâcheur, car les
  paris réagissent souvent avant le reste. Rien pour une simulation : le vrai marché en révélerait la fin.
- **Mode muet** : Android ne permet pas de taire un canal à la demande. Les alertes passent donc par un canal « muet »
  commun, qui s'affiche et vibre sans son. Un type d'alerte déjà silencieux ou bloqué dans Android garde son canal. Le
  mode reste actif jusqu'à ce qu'on le désactive. Le haut-parleur du widget n'apparaît que si les alertes sont activées.
- **Mise à jour** : vérifiée à l'ouverture (au plus aux 5 minutes) et une fois par jour en arrière-plan. L'APK est
  téléchargé dans le cache, son empreinte SHA-256 est comparée à celle de GitHub, puis Android demande la confirmation.
- **Widget invisible hors match** : demandé par la personne propriétaire. Il apparaît à midi le jour du match (ou une heure
  avant un match qui commence plus tôt que 13 h) et disparaît dès la fin. Une alarme exacte le fait apparaître à l'heure;
  si le suivi en direct est arrêté, le calendrier est relu aux 30 minutes. Invisible, il ne réagit pas au toucher.
- **Logos du widget** : chargés à l'exécution comme ceux de l'application. Le score s'affiche d'abord, sans les attendre.

## Validation des développeurs Android (vérifié le 26 décembre 2026)

Google exige que les applications soient liées à un développeur vérifié au Brésil, en Indonésie, à Singapour et en
Thaïlande depuis le 30 septembre 2026. L'extension mondiale est annoncée pour 2027, sans date propre au Canada.

**Rien à faire au Canada aujourd'hui.** Quand la règle s'y appliquera, trois options : un compte gratuit à diffusion
limitée (50 appareils au plus), le réglage avancé du téléphone (une seule fois, avec 24 heures d'attente), ou
l'installation par câble. Source : <https://developer.android.com/developer-verification>.

## Marques et licences

- Icône originale : une palette de bâton et une rondelle, sans allusion à un logo d'équipe.
- Police Barlow Condensed, licence SIL OFL 1.1 (`docs/licences/`).
- Les captures du README sont prises avec « Logos et photos » désactivé.
- Les réponses enregistrées pour les tests contiennent des adresses d'images, jamais les images.
