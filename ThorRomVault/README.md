# Thor ROM Vault

Application Android native (Kotlin + Jetpack Compose) pour la console **AYN Thor**. Elle gère et télécharge votre bibliothèque de ROMs depuis des **sources légales** :

- vos propres dumps, servis par votre NAS ou votre PC (voir [`../pc-server`](../pc-server/README.md)) ;
- des homebrews : **Homebrew Hub (gbdev)** est intégré (environ 1 400 jeux GB/GBC/GBA/NES) ;
- tout catalogue libre publié au même format de manifeste.

## Fonctionnalités

| | |
|---|---|
| **Sources** | Ajout, suppression, rafraîchissement et activation d'une source par URL. Homebrew Hub est intégré via son API publique. |
| **Catalogue** | Grille de jaquettes, filtres par plateforme, recherche, tri (nom, taille, ajoutés récemment), badges « Installé » et état du téléchargement. |
| **Notes et popularité** | Tris **Note** (moyenne pondérée : un 5/5 avec 2 votes ne passe pas devant un 4,7/5 avec 1 800 votes) et **Popularité** (nombre de votes). Pastille ★ sur les jaquettes, plus la note, les votes, le genre et l'année dans la fiche. Les notes viennent de la base publique LaunchBox, que **l'app télécharge elle-même** pour toutes les sources (une fois, ~110 Mo, ~1 min d'indexation, mise à jour mensuelle en Wi-Fi) : depuis Réglages ▸ Notes et popularité, ou depuis le bandeau qui s'affiche en triant par note. Une note présente dans le manifeste reste prioritaire. Les jeux sans note sont rangés à la fin, par ordre alphabétique. |
| **Une version par jeu** | Activé par défaut. Les versions d'un même jeu (Europe, USA, France, Rev 1…) sont réunies sous **une seule carte**, avec un badge « N versions ». La carte affiche la meilleure version : français, puis Europe, puis Monde ; à région égale, la révision la plus récente ; Beta, Proto et Démo en dernier. Les autres versions sont listées dans la fiche, chacune téléchargeable. Les disques d'un même jeu (Disc 1, Disc 2) restent séparés. Réglable dans Réglages. |
| **Filtre Europe / FR** | Activé par défaut. Il masque les ROMs hors Europe sans français, d'après les tags No-Intro / Redump : `(Europe)`, `(France)`, `(World)`, ou une langue `Fr` comme `(USA) (En,Fr)`. Les titres sans tag, comme les homebrews, restent visibles. Il s'active ou se désactive depuis le bouton du catalogue ou dans Réglages. |
| **Jaquettes automatiques** | Si le manifeste ne donne pas de `cover`, la jaquette est cherchée sur [libretro-thumbnails](https://thumbnails.libretro.com) d'après le nom du jeu : boîte, puis nom sans « (Disc N) », puis écran titre. |
| **Bibliothèque** | Les jeux présents sur la console, scannés depuis le dossier ROMs : jaquettes, filtres par plateforme, recherche, tri (nom, taille, date), emplacement, et suppression avec confirmation. |
| **Dossier par plateforme** | Si le dossier d'une plateforme est introuvable au moment du téléchargement, l'app demande où ranger les jeux. Tu peux entrer dans un dossier existant puis choisir « Utiliser », ou créer le dossier. Le choix est mémorisé et reste modifiable dans Réglages ▸ Dossiers par plateforme. |
| **File d'attente** | Sélection multiple. Reprise après coupure (HTTP Range), progression avec **débit en direct et temps restant**, pause, reprise et annulation, nouveaux essais automatiques (5 au maximum). Les URL miroirs sont essayées dans l'ordre. |
| **Espace disque** | Vérifié avant la mise en file (sur la carte SD et sur le dossier de transit), puis à nouveau avec le `Content-Length` réel et avant l'extraction. |
| **Post-traitement** | Vérification SHA-1, extraction automatique des `.zip` et `.7z`, rangement dans `<dossier ROMs>/<plateforme>/` (arborescence ES-DE / Daijishō). |
| **Notifications** | Progression (service de premier plan), fin de téléchargement, erreur. Option **Wi-Fi uniquement**. |
| **Manette** | Tout se pilote au D-pad / stick. L'écran supérieur affiche le catalogue, l'écran inférieur (tactile) la fiche du jeu et la file. |

### Commandes manette

| Bouton | Action |
|---|---|
| D-pad / stick | Déplacer le focus |
| **A** | Valider. Dans le catalogue : ouvre la fiche (écran unique) ou (dé)sélectionne (double écran). |
| **B** | Retour : ferme la fiche, vide la sélection, revient au catalogue |
| **X** | (Dé)sélectionner le jeu focalisé |
| **Y** | Télécharger la sélection (ou le jeu focalisé) |
| **L1 / R1** | Plateforme précédente / suivante dans le Catalogue et la Bibliothèque (dans les autres onglets : onglet précédent / suivant) |
| **SELECT** | Ouvrir la liste de tri : Note (par défaut), Nom, Popularité, Taille, Ajoutés récemment. Le D-pad choisit, A valide, B ferme. |
| **START** | Ouvrir ou fermer la file de téléchargement |

La recherche est un bouton : le D-pad le traverse sans jamais entrer dans un champ texte. **A** ouvre la saisie et le clavier. Pour en sortir :
- **Rechercher** ou **bas** valident et renvoient sur la grille ;
- **haut** ou **B** reviennent sur le bouton.

## Format du manifeste

Une source est une URL qui renvoie ce JSON :

```json
{
  "name": "nas",
  "downloads": [
    {
      "title": "_summer Double Sharp (Japan)",
      "uris": ["http://192.168.1.20:8080/files/ps2/_summer%20Double%20Sharp%20(Japan).iso"],
      "uploadDate": "2026-09-19T16:00:00.000Z",
      "fileSize": "1.79 GB",
      "platform": "ps2",

      "fileSizeBytes": 1921997619,
      "sha1": "0123456789abcdef0123456789abcdef01234567",
      "cover": "covers/_summer Double Sharp (Japan).png",
      "description": "…",
      "rating": 4.52,
      "ratingCount": 411,
      "genre": "Racing",
      "year": 2004
    }
  ]
}
```

- Les champs après `platform` sont **optionnels**. `roms_server.py` génère `fileSizeBytes`, `sha1`, `cover` et les notes (`rating`, `ratingCount`, `genre`, `year`). Sans `sha1`, la vérification est simplement sautée.
- `uris` liste des **miroirs** HTTP(S). Ils sont essayés dans l'ordre, et les schémas non HTTP (magnet, etc.) sont ignorés. Les URI relatives sont résolues par rapport à l'URL du manifeste. Une coquille du type `https:/hote` est corrigée automatiquement.
- `platform` accepte les noms ES-DE (`psx`, `ps2`, `gc`, `wii`, `snes`, `nes`, `gb`, `gbc`, `gba`, `n64`, `nds`, `megadrive`, `dreamcast`, `psp`…) et les alias courants (`ps1`, `genesis`, `gamecube`, `sfc`, `GB`…).
- Les archives des plateformes `arcade`, `mame`, `fbneo` et `neogeo` ne sont **jamais** extraites : le zip est la ROM.
- Pour profiter du filtre Europe / FR et des jaquettes automatiques, nomme tes dumps selon No-Intro / Redump, par ex. `Gran Turismo 4 (Europe, Australia) (En,Fr,De,Es,It).iso`.

## Compiler

Prérequis : Android Studio (JDK 17+ inclus) et le SDK Android 36.

```bash
./gradlew assembleDebug
```

Sous Windows, utilisez `gradlew.bat assembleDebug`. L'APK est produit dans `app/build/outputs/apk/debug/app-debug.apk`.

Vous pouvez aussi ouvrir le dossier `ThorRomVault` dans Android Studio, puis lancer **Build ▸ Build APK(s)**.

Versions : AGP 8.13.1, Gradle 8.14, Kotlin 2.2.20, Compose BOM 2025.10.01, Room 2.7.2, WorkManager 2.10.3, OkHttp 4.12, Coil 2.7, minSdk 29, targetSdk 36.

## Installer sur la Thor (ADB)

1. Sur la Thor : **Paramètres ▸ À propos ▸** tapez 7 fois sur **Numéro de build** pour activer les options développeur.
2. **Paramètres ▸ Système ▸ Options pour les développeurs ▸** activez **Débogage USB** (ou **Débogage sans fil**).
3. Branchez la Thor au PC en USB-C et acceptez l'empreinte RSA sur la console.
4. Installez l'APK :

   ```bash
   adb devices
   ```

   ```bash
   adb install -r app/build/outputs/apk/debug/app-debug.apk
   ```

   En Wi-Fi (Android 11+), utilisez **Débogage sans fil ▸ Associer l'appareil avec un code**, puis :

   ```bash
   adb pair 192.168.1.50:37123
   ```

   ```bash
   adb connect 192.168.1.50:5555
   ```

## Premier lancement

1. **Réglages ▸ Choisir le dossier…** : sélectionnez la racine ROMs d'ES-DE ou de Daijishō sur la carte SD (par ex. `SD ▸ ROMs`). L'accès est conservé (permission SAF persistante).
2. Autorisez les notifications.
3. **Sources ▸** saisissez l'URL de votre manifeste (par ex. `http://192.168.1.20:8080/roms.json`) puis **Ajouter**. Homebrew Hub se charge tout seul au premier démarrage.
4. **Catalogue** : sélectionnez des jeux avec **X**, puis lancez le téléchargement avec **Y**. Suivez la progression dans la file (**START**) ou sur l'écran inférieur.

## Fonctionnement interne

```
ui/          Compose : RootScreen (rail + onglets), CatalogScreen, Panels (fiche + file),
             SourcesSettingsScreens, SecondScreen (Presentation API pour l'écran du bas)
data/        Room (sources, games, downloads, installed), DTO kotlinx.serialization,
             SourceRepository (manifestes + Homebrew Hub), LibraryRepository (scan SAF)
download/    DownloadController (file + vérif d'espace), DownloadWorker (WorkManager),
             Installer (SHA-1, zip/7z via commons-compress, écriture SAF)
util/        SafTree (DocumentsContract rapide), Storage (volume, espace libre), formats
```

- **La file vit dans Room.** Un seul `DownloadWorker` unique (`download-queue`, en service de premier plan `dataSync`) la dépile élément par élément. La pause et l'annulation modifient la ligne en base, et le worker s'en aperçoit dans la seconde.
- **Dossier de transit.** Le fichier `.part` est écrit dans `Android/data/com.thor.romvault/files/staging` **sur le même volume que le dossier ROMs** (la carte SD). Il est ensuite extrait ou copié via SAF, puis supprimé.
- **Reprise.** Après une coupure réseau, l'élément repasse en file. WorkManager relance le worker (backoff exponentiel à partir de 30 s), qui reprend avec `Range: bytes=<taille du .part>-`. Le worker est aussi relancé au démarrage de l'application s'il restait des éléments.
- **Bibliothèque.** Le scan lit les dossiers de plateformes ES-DE connues ainsi que les dossiers personnalisés. Les autres dossiers (`bios`, `media`, conteneurs comme `Nintendo/`) sont ignorés. Il s'exécute au démarrage, après chaque installation et sur demande (« Rescanner »).
- **Wi-Fi uniquement.** C'est une contrainte `UNMETERED` sur le worker. Changer l'option relance le worker avec la nouvelle contrainte, sans perdre l'avancement.
- **Double écran.** `SecondScreenController` détecte un 2ᵉ écran (`DisplayManager`) et y affiche une `Presentation` non focalisable. La manette reste donc sur l'écran principal, et l'écran du bas se pilote au tactile. Sans 2ᵉ écran (ou option désactivée), la fiche s'ouvre en overlay sur l'écran unique. Sur un écran large, elle s'affiche en panneau latéral.

## Limites connues

- Une ROM non extraite est **copiée** du transit vers SAF : l'écriture est donc double. C'est le prix du Storage Access Framework, qui ne permet pas de déplacer un fichier vers un document SAF.
- L'espace nécessaire pour une archive est estimé avec la taille du manifeste. La taille décompressée réelle est revérifiée juste avant l'extraction.
- Les jeux multi-fichiers (`.cue` + `.bin`) doivent être servis sous forme de `.zip`, `.7z` ou `.chd` : `roms_server.py` publie un fichier par entrée.
- Sur le catalogue, **B** sans rien à fermer quitte l'application, comme le retour Android habituel.
- Testé sur l'émulateur Android 16, avec un 2ᵉ écran simulé. Le comportement exact du second écran de la Thor (catégorie « presentation » ou non) est géré, mais n'a pas été vérifié sur la console.
