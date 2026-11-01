# Thor ROM Vault

Gestionnaire de bibliothèque de ROMs pour la console **AYN Thor** (Android, double écran, manette + tactile), alimenté par des **sources légales** : vos propres dumps servis depuis votre NAS ou PC, les homebrews (Homebrew Hub intégré) et les catalogues libres.

| Dossier | Contenu |
|---|---|
| [`ThorRomVault/`](ThorRomVault/README.md) | Application Android (Kotlin, Jetpack Compose, Room, WorkManager, OkHttp, Coil) |
| [`pc-server/`](pc-server/README.md) | Script Python qui indexe vos dumps, génère le manifeste `roms.json` et le sert en HTTP sur le réseau local |

## Installer sur la Thor

Téléchargez l'APK depuis la page **Releases** du dépôt. Installez-le en l'ouvrant depuis le gestionnaire de fichiers, ou avec la commande :

```bash
adb install -r ThorRomVault-1.4.0.apk
```

## Fonctionnalités principales

- Catalogue avec jaquettes automatiques, filtres par plateforme, recherche, et tris par note, popularité, nom, taille ou date d'ajout.
- Une carte par jeu : la meilleure version (française, puis européenne) est choisie automatiquement, les autres restent accessibles dans la fiche.
- Filtre Europe / français.
- File de téléchargement en arrière-plan : reprise après coupure, vérification SHA-1, extraction des `.zip` / `.7z`, rangement selon l'arborescence ES-DE / Daijishō.
- Bibliothèque des jeux déjà installés, avec suppression.
- Entièrement jouable à la manette ; l'écran du bas affiche la fiche du jeu et la file de téléchargement.

N'utilisez cette application qu'avec des jeux que vous avez le droit de posséder : vos propres dumps, des homebrews ou du contenu libre.
