# roms_server.py : serveur de manifeste pour Thor ROM Vault

Ce script :

1. parcourt votre dossier de dumps et déduit la plateforme du **premier sous-dossier** ;
2. calcule la taille et le **SHA-1** de chaque fichier (avec un cache `.roms_cache.json`, le hachage n'est fait qu'une fois) ;
3. ajoute à chaque jeu sa **note** (0 à 5), son **nombre de votes** (popularité), son genre et son année, d'après la base publique [LaunchBox Games Database](https://gamesdb.launchbox-app.com) ;
4. génère le manifeste `roms.json` au format attendu par l'application ;
5. sert le manifeste et les fichiers en HTTP sur le réseau local, **avec prise en charge de `Range`** pour la reprise des téléchargements.

Il ne demande aucune dépendance : Python 3.9 ou plus suffit (Windows, Linux, macOS, Synology/QNAP avec Python).

## Organisation du dossier

```
D:/Dumps/
├── ps2/
│   ├── _summer Double Sharp (Japan).iso
│   └── covers/_summer Double Sharp (Japan).png    ← jaquette (optionnelle)
├── psx/      Mon Jeu (Europe).chd
├── gba/      Mon Jeu (France).zip
└── GameBoy/  Homebrew.gb                           ← "GameBoy" est normalisé en "gb"
```

- **Plateforme** : nom du sous-dossier, normalisé vers ES-DE (`ps1` → `psx`, `genesis` → `megadrive`, `gamecube` → `gc`…).
- **Titre** : nom du fichier sans extension.
- **Jaquette** : une image `.png`, `.jpg` ou `.webp` du même nom, placée à côté du fichier ou dans `covers/`, `media/covers/`, `boxart/`, `images/`.
- **Ignorés** : `.txt`, `.nfo`, `.xml`, les images, les sauvegardes, les fichiers cachés.
- **Jeux multi-fichiers** (`.cue` + `.bin`) : servez-les sous forme de `.zip`, `.7z` ou `.chd`. L'application extrait les archives automatiquement.

## Utilisation

```bash
python roms_server.py "D:/Dumps"
```

À la fin du scan, le script affiche :

```
Serveur prêt. Ajoutez cette source dans l'app :  http://192.168.1.20:8080/roms.json
```

Saisissez cette URL dans l'onglet **Sources** de l'application.

### Options

| Option | Rôle |
|---|---|
| `--port 8080` | Port HTTP |
| `--bind 0.0.0.0` | Adresse d'écoute |
| `--name nas` | Nom de la source affiché dans l'app |
| `--base-url http://nas.local:8080` | URL écrite dans le manifeste (par défaut : IP du réseau local détectée automatiquement) |
| `--no-sha1` | Pas de hachage : scan instantané, mais pas de vérification côté console |
| `--workers 4` | Nombre de threads de hachage (augmentez sur SSD) |
| `--output roms.json` | Écrit aussi le manifeste sur disque |
| `--no-ratings` | Ne pas ajouter les notes LaunchBox |
| `--cache-dir DOSSIER` | Où garder l'index des notes (défaut `~/.cache/romvault`) |
| `--no-serve` | Génère le manifeste puis quitte, par ex. pour le servir avec nginx ou le serveur web du NAS |

Ajoutez des jeux **sans redémarrer** en ouvrant `http://<ip>:8080/roms.json?refresh=1`, puis rafraîchissez la source dans l'application.

### Exemples

Générer le manifeste seul, pour un NAS qui sert déjà le dossier en HTTP :

```bash
python roms_server.py /volume1/dumps --no-serve --output /volume1/dumps/roms.json --base-url http://nas.local/dumps
```

Dans ce cas, les URL deviennent `http://nas.local/dumps/files/<plateforme>/<fichier>`. Adaptez `--base-url`, ou servez le dossier pour que `/files/` pointe sur la racine des dumps. Le serveur web du NAS doit gérer les requêtes `Range`, ce que font nginx et Apache.

Lancer le serveur au démarrage de Windows : créez une tâche planifiée qui exécute la commande ci-dessous.

```bash
pythonw roms_server.py "D:/Dumps" --port 8080
```

## Notes et popularité

Au premier lancement, le script télécharge la base LaunchBox, une archive d'environ 110 Mo, sans compte ni clé API. Il en extrait un index d'environ 5 Mo, rangé dans `~/.cache/romvault/`, puis supprime l'archive. Cet index est réutilisé pendant 30 jours. Sans connexion, le script garde l'ancien index, ou se passe simplement des notes.

La correspondance se fait par plateforme et par titre :
- les tags `(Europe)`, `[!]`… sont ignorés ;
- « Legend of Zelda, The » est lu comme « The Legend of Zelda » ;
- accents et ponctuation sont ignorés.

Les noms alternatifs et régionaux de la base sont aussi utilisés. Par exemple, `Pokemon - Version Rubis (France)` est bien retrouvé.

Champs ajoutés au manifeste : `"rating": 4.74, "ratingCount": 1369, "genre": "Action", "year": 1991`.

Pour les jeux sans correspondance (titres rares, noms non standard, homebrews), l'application les classe simplement en dernier dans les tris « Note » et « Popularité ».

## Sécurité

- Le serveur est **en lecture seule** et ne sert que le contenu du dossier racine. Les tentatives de traversée (`../`) renvoient 404, et le cache n'est jamais servi.
- Il n'y a **aucune authentification**. Utilisez-le uniquement sur votre réseau local et n'ouvrez pas le port sur Internet. Pour un accès à distance, passez par un VPN (WireGuard, Tailscale).
- Ne publiez que des dumps de jeux que vous possédez.

## Pare-feu Windows

Au premier lancement, Windows demande d'autoriser Python : cochez **Réseaux privés**. Sinon, ouvrez le port depuis une invite **administrateur** :

```bash
netsh advfirewall firewall add rule name="RomVault" dir=in action=allow protocol=TCP localport=8080 profile=private
```
