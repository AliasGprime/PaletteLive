# PaletteLive

Application Android native, en français du Québec, qui suit les Canadiens de Montréal (`MTL`).
La personne propriétaire décrit des résultats et installe l'APK : lui répondre en français simple, sans lui demander de code.

## Commandes

```bash
export JAVA_HOME="C:/Program Files/Eclipse Adoptium/jdk-21.0.7.6-hotspot"
./gradlew testDebugUnitTest      # tests (réponses réelles enregistrées)
./gradlew lintDebug
./gradlew assembleDebug
PALETTELIVE_SIGNING="$HOME/PaletteLive-signature/signing.properties" ./gradlew assembleRelease
```

Pour rejouer un match enregistré sur émulateur, `-PnhlApi=http://10.0.2.2:PORT/v1` fait pointer l'application vers un serveur local.
L'image d'émulateur Android 17 plante quand on quitte une application : employer Android 16 pour les essais en arrière-plan.

## Publier une version

1. Augmenter `versionName` et `versionCode` dans `version.properties`.
2. Écrire `docs/versions/<version>.md` (notes publiées telles quelles).
3. Tests, lint et compilation doivent passer ; vérifier sur émulateur.
4. Pousser `main`, puis l'étiquette `v<version>` : GitHub Actions signe et publie l'APK.
5. Installer l'APK publié par-dessus le précédent et vérifier que les réglages sont gardés.

## Architecture

`app/src/main/java/io/github/aliasgprime/palettelive/`

- `model/` : modèles de l'application, indépendants des sources.
- `data/nhl`, `data/other` : une source par fichier, DTO tolérants puis conversion vers `model`.
- `data/Resource.kt` : valeur distante en cache, avec âge, délai de validité, recul après erreur et cadence de 20 s.
- `data/Repository.kt` : catalogue des ressources et de leurs délais.
- `logic/` : règles pures et testées (course aux séries, état de l'accueil, moteur d'alertes, simulation).
- `live/` : suivi du match, alarmes, notifications et simulateur. `AlertCenter` planifie, `MatchTrackingService` suit, `AlertProcessor` annonce.
- `widget/` : widget Glance ; `WidgetUpdater` décide quoi montrer.
- `ui/` : Compose. `Labels.kt` regroupe la mise en mots ; `components/` les pièces communes ; `screens/` un fichier par écran.

## Règles du projet

- Le nom affiché n'existe que dans `res/values/app_name.xml`. Tout texte visible est dans les ressources.
- Ne jamais inventer un point d'accès, un champ ou une donnée. Appeler la source, garder un échantillon, noter dans `docs/SOURCES.md`.
- Pendant un match, le fil est relu dès que la LNH renouvelle sa réponse (environ 20 s, jamais moins de 10 s); en arrière-plan, rien d'autre. À l'écran, les autres données se partagent un appel aux 20 s. Ne pas recharger un match terminé.
- Aucun logo, photo ou police de la LNH ou des équipes dans le dépôt, l'APK ou les captures.
- Aucune clé, aucun mot de passe dans le dépôt. La clé de signature est hors du projet.
- Pas de serveur, compte, publicité, pistage ni clé d'API.
- Respecter le mode sans score et le délai anti-divulgâcheur dans l'application, les alertes et le widget.
- Accessibilité : cibles d'au moins 48 dp, descriptions TalkBack, jamais d'information par la couleur seule.
- Noter les décisions importantes dans `docs/DECISIONS.md`. Ne rien déclarer fonctionnel sans l'avoir vérifié.
