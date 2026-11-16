<h1 align="center">Thor ROM Vault</h1>

<p align="center">
  <strong>Le gestionnaire de ROMs pensé pour la console AYN Thor : double écran, manette, et uniquement des sources légales.</strong>
</p>

<p align="center">
  <a href="https://github.com/BalaiDuckman2/thor-rom-vault/releases/latest"><img alt="Version" src="https://img.shields.io/github/v/release/BalaiDuckman2/thor-rom-vault?label=version&color=e8553a"></a>
  <img alt="Android 10+" src="https://img.shields.io/badge/Android-10%2B-3ddc84">
  <img alt="Kotlin + Jetpack Compose" src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7f52ff">
</p>

<p align="center">
  <img src="docs/screenshots/dual-screen.png" alt="Thor ROM Vault sur les deux écrans de la Thor : le catalogue en haut, la fiche du jeu et la file de téléchargement en bas" width="760">
</p>

Parcourez un catalogue de jaquettes sur l'écran du haut, lisez la fiche du jeu sur l'écran du bas, sélectionnez à la manette et lancez les téléchargements. Les jeux arrivent vérifiés, extraits et rangés dans le bon dossier ES-DE / Daijishō, prêts à être lancés.

Les jeux viennent de trois sources :

- vos propres dumps, servis depuis votre NAS ou votre PC par le petit serveur Python fourni ;
- **Homebrew Hub** (gbdev), intégré d'office : environ 1 400 homebrews Game Boy, Game Boy Color, GBA et NES ;
- tout catalogue libre publié au même format de manifeste.

**[Télécharger l'APK 1.4.0](https://github.com/BalaiDuckman2/thor-rom-vault/releases/latest)**

---

## Le catalogue

![Catalogue avec jaquettes et notes](docs/screenshots/catalog.png)

- **Jaquettes automatiques.** Si la source n'en fournit pas, elles sont cherchées sur libretro-thumbnails d'après le nom du jeu.
- **Notes et popularité.** Chaque jaquette porte sa note (★), tirée de la base publique LaunchBox. L'application la télécharge et l'indexe elle-même, une fois. Le tri par note utilise une moyenne pondérée : un 5/5 avec 2 votes ne passe pas devant un 4,7/5 avec 1 800 votes.
- **Une carte par jeu.** Les versions Europe, USA, France ou Rev 1 sont regroupées sous une seule carte avec un badge « N versions ». La carte affiche la meilleure version (français, puis Europe, puis Monde) ; les autres restent téléchargeables depuis la fiche.
- **Filtre Europe / FR.** Il masque les ROMs sans version européenne ni française, d'après les tags No-Intro / Redump. Les homebrews sans tag restent visibles.
- **Filtres par plateforme et recherche.** Avec L1 / R1, on passe d'une plateforme à l'autre sans quitter la grille.

<table>
  <tr>
    <td width="50%"><img src="docs/screenshots/sort.png" alt="Menu de tri ouvert avec SELECT"></td>
    <td width="50%"><img src="docs/screenshots/detail.png" alt="Fiche du jeu en panneau latéral"></td>
  </tr>
  <tr>
    <td><b>SELECT</b> ouvre le tri : note, nom, popularité, taille, ajoutés récemment.</td>
    <td>Sur un seul écran large, la fiche du jeu s'ouvre en panneau latéral.</td>
  </tr>
</table>

## Pensé pour les deux écrans de la Thor

Quand l'application détecte le second écran, elle le prend en charge :

- l'**écran du haut** affiche le catalogue, piloté à la manette ;
- l'**écran du bas**, tactile, affiche la fiche du jeu en focus (note, genre, fichier, dossier de destination) et la file de téléchargement en direct.

La manette reste sur l'écran du haut. On parcourt la grille pendant que l'écran du bas suit le jeu en focus. Sans second écran, tout reste disponible sur l'écran principal.

## Tout se fait à la manette

<img src="docs/screenshots/selection.png" alt="Sélection multiple de six jeux, bouton Télécharger (6)">

| Bouton | Action |
|---|---|
| D-pad / stick | Se déplacer |
| **A** | Ouvrir la fiche, ou sélectionner en mode double écran |
| **B** | Retour |
| **X** | Sélectionner / désélectionner le jeu |
| **Y** | Télécharger la sélection (ou le jeu en focus) |
| **L1 / R1** | Plateforme précédente / suivante |
| **SELECT** | Choisir le tri |
| **START** | Ouvrir la file de téléchargement |

La barre en bas de l'écran rappelle les boutons en permanence. La recherche ne capture jamais le D-pad : **A** ouvre le clavier, **B** en sort.

## Téléchargements qui ne lâchent pas

![File de téléchargement avec débit et temps restant](docs/screenshots/queue.png)

- La file tourne **en arrière-plan** (WorkManager, service de premier plan) et affiche le débit et le temps restant en direct.
- **Reprise après coupure** grâce aux requêtes HTTP Range. Les miroirs sont essayés dans l'ordre, avec jusqu'à 5 nouveaux essais automatiques.
- **Vérification SHA-1**, puis **extraction** des `.zip` / `.7z`. Le jeu est rangé dans `ROMs/<plateforme>/`, selon l'arborescence ES-DE / Daijishō.
- L'**espace disque** est vérifié avant la mise en file, puis à nouveau avant l'extraction.
- Option **Wi-Fi uniquement**, et notifications de progression, de fin et d'erreur.

## Bibliothèque, sources et réglages

![Bibliothèque des jeux installés](docs/screenshots/library.png)

La **bibliothèque** liste les jeux déjà présents sur la carte SD, avec leurs jaquettes, des filtres par plateforme, un tri et la suppression.

<table>
  <tr>
    <td width="50%"><img src="docs/screenshots/sources.png" alt="Onglet Sources : Homebrew Hub et un serveur maison"></td>
    <td width="50%"><img src="docs/screenshots/settings.png" alt="Onglet Réglages"></td>
  </tr>
  <tr>
    <td><b>Sources</b> : Homebrew Hub intégré. Pour ajouter votre serveur, collez simplement son URL.</td>
    <td><b>Réglages</b> : base de notes (94 000 titres), filtre Europe / FR, une version par jeu, Wi-Fi uniquement, extraction, second écran.</td>
  </tr>
</table>

## Servir vos propres dumps

Le dossier [`pc-server/`](pc-server/README.md) contient `roms_server.py`. Ce script n'a aucune dépendance et fonctionne avec Python 3.9 ou plus. Il indexe votre dossier de dumps, calcule les SHA-1, ajoute les notes LaunchBox, puis sert le manifeste et les fichiers sur le réseau local.

```bash
python pc-server/roms_server.py "D:/Dumps"
```

Ensuite, collez l'URL affichée (par ex. `http://192.168.1.20:8080/roms.json`) dans l'onglet **Sources** de l'application. Le script déduit la plateforme du nom du sous-dossier : `ps2/`, `gba/`, `psx/`…

## Installation

1. Téléchargez `ThorRomVault-1.4.0.apk` depuis la page [Releases](https://github.com/BalaiDuckman2/thor-rom-vault/releases/latest).
2. Ouvrez-le depuis le gestionnaire de fichiers de la Thor, ou installez-le en ADB :

   ```bash
   adb install -r ThorRomVault-1.4.0.apk
   ```

3. Au premier lancement : dans **Réglages ▸ Choisir le dossier…**, sélectionnez la racine ROMs d'ES-DE ou de Daijishō sur la carte SD, puis autorisez les notifications. Homebrew Hub se charge tout seul.

L'application demande Android 10 ou plus (minSdk 29).

## Compiler

Prérequis : Android Studio (JDK 17 ou plus) et le SDK Android 36.

```bash
cd ThorRomVault
```

```bash
gradlew.bat assembleDebug
```

Le détail de l'architecture, le format du manifeste et les limites connues sont décrits dans [`ThorRomVault/README.md`](ThorRomVault/README.md).

| Dossier | Contenu |
|---|---|
| [`ThorRomVault/`](ThorRomVault/README.md) | Application Android (Kotlin, Jetpack Compose, Room, WorkManager, OkHttp, Coil) |
| [`pc-server/`](pc-server/README.md) | Serveur de manifeste Python pour vos dumps |

## Usage légal

Thor ROM Vault ne fournit aucun jeu commercial. Utilisez-le uniquement avec des jeux que vous avez le droit de posséder : vos propres dumps, des homebrews ou du contenu libre.
