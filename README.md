# SMPChillOut

Plugin Paper **1.21.11** tout-en-un pour un SMP chill.

## Fonctions

**Poubelle**
- `/trash` (ou `/poubelle`) ouvre une poubelle de 54 cases. Ce qui reste dedans est supprimé à la fermeture.

**Reroll des villageois**
- Accroupis-toi + clic droit sur un villageois qui a un métier : un menu montre ses offres, avec un bouton **Changer les offres** (si personne n'a encore échangé avec lui) et un bouton **Échanger**.
- Dans l'écran d'échange normal : appuie sur **F** en survolant une case pour changer les offres.

**Boutiques (marchands PNJ)**
- `/shop item` donne le *Créateur de boutique* : clic droit sur un coffre/tonneau (le stock), puis clic droit sur un bloc pour placer le marchand.
- Shift + clic droit sur ta boutique ouvre l'éditeur : jusqu'à 16 échanges (ce que le client reçoit + 1 ou 2 prix). Vente, achat et troc : ce qui est vendu sort du coffre, les paiements y rentrent.
- Dans l'éditeur : renommer (couleurs `&`), changer de créature (villageois, marchand ambulant, golem, allay, renard, chat, panda), métier et région du villageois, ouvrir le stock, déplacer, supprimer.
- Le coffre de stock est verrouillé à ton nom et ne peut pas être cassé tant que la boutique existe. Le marchand est invincible et immobile.
- `/shop admin` (op) : boutique à stock infini. `/shop list` : tes boutiques (`/shop list all` pour les admins).
- `config.yml` : nombre max de boutiques par joueur et distance max boutique ↔ coffre.

**Claims (terrains)**
- `/claim` protège le chunk où tu es. 2 chunks gratuits, puis `/claim acheter` : +1 chunk, payé en diamants depuis ton inventaire. Le prix monte doucement : 2, 4, 6, 8, 12, 16, 24, 32, 48 puis 64 diamants par chunk (réglable dans `config.yml`).
- En entrant sur un terrain : « Claim de <joueur> ».
- Sur ton terrain, personne d'autre ne peut casser, poser, ouvrir, utiliser de seau, taper tes animaux, item frames ou armor stands. Pas d'explosions, de feu, d'endermen, ni d'eau/lave/pistons venant de l'extérieur.
- `/claim trust <joueur>` / `/claim untrust <joueur>` (tous tes terrains), `/claim info`, `/claim liste`, `/claim voir` (bordure en particules), `/unclaim`, `/unclaim tout`.

**Tombes**
- À ta mort, tes objets et la moitié de ton XP vont dans ta tête posée au sol. Toi seul peux la récupérer, même les ops ne peuvent pas (clic droit ou casser), l'armure se remet sur toi. Les coordonnées sont dans le chat.

**Homes et téléportation**
- `/sethome [nom]`, `/home [nom]`, `/delhome [nom]`, `/homes` (3 par joueur, réglable).
- `/tpa <joueur>`, `/tpahere <joueur>`, `/tpaccept`, `/tpdeny` (boutons cliquables, expire après 60 s).
- `/spawn`.

**Spawn**
- `/spawn creer` (op) construit un grand spawn de 32 blocs de rayon autour de toi : grande fontaine sur une place pavée, 4 longues allées bordées de lanternes et de bancs (clic droit pour s'asseoir) avec une arche au bout, 4 allées de jardin en diagonale, une promenade circulaire, jardins fleuris, 16 cerisiers, haie et panneau de bienvenue. Attention, ça rase un cercle de 34 blocs au-dessus du sol (confirmation demandée).
- Le texte du panneau de bienvenue se modifie dans `plugins/SMPChillOut/serveur.yml` (`panneau-bienvenue`, 4 lignes, couleurs avec `&`) : le panneau se met à jour dès que tu enregistres le fichier.
- `/setspawn` (op) définit le spawn sans rien construire.
- Les nouveaux joueurs et ceux sans lit apparaissent au spawn. Il est protégé sur 32 blocs autour exactement, et en dessous jusqu'à la hauteur `spawn.y-min` de `config.yml` (0 par défaut) : pas de construction ni de casse, aucun mob n'y apparaît (ni monstre, ni animal, ni œuf, ni spawner) et les joueurs y sont intouchables (seul le vide tue encore). Portes, boutons, bancs et tables de craft restent utilisables. À partir du 33e bloc, on construit et on casse librement.

**Items spéciaux** (`/item`, op : ouvre un double coffre, clic pour prendre, Shift + clic pour un stack)
- **Hopper de chunk** : aspire tous les objets au sol de son chunk (1 par chunk). À mettre dans une boutique.
- **Houe du Jardinier I à V** : clic droit sur une culture mûre pour récolter et replanter une zone. Elle monte de niveau en récoltant :

| Niveau | Houe | Zone | Enchantements | Cultures pour monter |
|---|---|---|---|---|
| I | pierre | 1x1 | Fortune I, Solidité I | 250 |
| II | fer | 3x3 | Fortune II, Solidité II | 1 000 |
| III | or | 3x3 | Fortune III, Solidité III, Raccommodage | 3 000 |
| IV | diamant | 5x5 | Fortune V, Solidité V, Raccommodage | 8 000 |
| V | netherite | 7x7 | Fortune X, Solidité X, Raccommodage | max |

- **Outils Ultra I à V** (pierre, fer, or, diamant, netherite) : épée, pioche, hache et pelle avec des enchantements au-delà du vanilla.

| Niveau | Efficacité | Tranchant | Butin / Fortune / Affilage | Aura de feu (épée) | Solidité | Raccommodage |
|---|---|---|---|---|---|---|
| I | 5 | 5 | 3 | 2 | 3 | oui |
| II | 8 | 10 | 5 | 3 | 5 | oui |
| III | 12 | 20 | 8 | 4 | 10 | oui |
| IV | 20 | 35 | 10 | 5 | 25 | oui |
| V | 30 | 50 | 15 | 10 | 50 | oui |

Épée : Tranchant, Butin, Affilage, Aura de feu. Pioche : Efficacité, Fortune. Hache : Efficacité, Tranchant. Pelle : Efficacité. Toutes : Solidité, Raccommodage.

**Économie (MAD)**
- `/coins` : ton solde. `/coins <joueur>` : le solde d'un joueur. `/coins payer <joueur> <montant>` : payer quelqu'un.
- `/coins donner|retirer <joueur> <montant>` (op).
- `/shop` : **Vendre** (dépose tes récoltes, butins de monstres, bois et minerais puis clique sur l'émeraude ; ce qui ne se vend pas t'est rendu), **Prix** (ce que rapporte chaque objet), **Blocs** (tous les blocs du jeu ; clic x1, Shift + clic x64), **Nourriture** (toute la nourriture du jeu), **Minerais** (charbon, fer, or, diamant, netherite... en minerai, lingot et bloc), **Livres enchantés** (tous les enchantements au niveau max, Shift + clic), **Spawners** (cochon, zombie, blaze, enderman, golem de fer... de 50 000 à 500 000 MAD, Shift + clic pour acheter). Tous les prix sont dans `prix.yml`.
- `/shop panel` (op) : modifier les prix en jeu (vente, Divers, prix d'achat fixes, spawners). Clic sur un objet puis tape le prix dans le chat ; clic sur un objet de ton inventaire pour l'ajouter ; Shift + clic droit pour le retirer. La catégorie **Divers** du /shop (tige de breeze, charge de vent...) contient les objets ajoutés ici.
- **Panel web** (Vercel, dossier `web/`) : joueurs en ligne, carte live (terrain + joueurs), soldes (donner/retirer/mettre), prix du shop, commandes console. Le plugin se connecte au site toutes les 5 s (rien à ouvrir sur le serveur). Réglages : `panel-web` dans config.yml, `PANEL_PASSWORD` et `PLUGIN_SECRET` sur Vercel, et une base Redis (onglet Storage, offre gratuite) branchée au projet.
- `/daily` : MAD une fois par jour (`daily.montant` dans config.yml).
- `/quetes` : 3 quêtes du jour (miner, tuer, pêcher...), payées en MAD dès qu'elles sont finies. Liste dans config.yml.
- `/trade <joueur>` : échange d'objets, de MAD et de niveaux d'XP. L'autre accepte en cliquant [Accepter] ; chacun clique sur ses objets pour les mettre, règle ses MAD et son XP, puis « Prêt ». Tout changement enlève les « Prêt ». Fermer le menu ou partir annule et rend tout.
- `/orders` : ordres d'achat. `/orders creer <objet> <quantité> <prix par objet>` retire la somme tout de suite ; n'importe qui livre depuis `/orders` et est payé aussitôt ; l'acheteur récupère ses objets (ou annule et est remboursé) dans `/orders mes`.
- Tous les prix se modifient dans `plugins/SMPChillOut/prix.yml`, pris en compte à la prochaine ouverture du shop.

**Spawners**
- Casser un spawner avec Toucher de soie le donne (avec son mob).
- Spawners empilables : pose un spawner sur ou à côté d'un spawner du même mob, ils fusionnent en un seul bloc (x2, x3... jusqu'à x64) qui fait apparaître autant de fois plus de mobs. Le nombre est écrit au-dessus (ex : « x3 Zombie »). Le casser en retire un.
- Les oeufs sur les spawners sont réservés aux admins.

**Compte (/register, /login)**
- À la connexion, le joueur doit faire `/register <mdp> <mdp>` la première fois, puis `/login <mdp>`. En attendant il ne peut ni bouger, ni parler, ni utiliser de commande, ni toucher à rien, et il est expulsé au bout de 60 s ou de 3 mauvais mots de passe.
- Les mots de passe sont hachés (PBKDF2 avec sel) dans `auth.yml` et n'apparaissent pas dans la console.
- `/unregister <joueur>` (op) : supprime le compte d'un joueur qui a oublié son mot de passe.

**Barre de droite et Tab**
- À droite : nom du serveur, ton pseudo, tes MAD, le nombre de joueurs connectés et leurs pseudos, l'IP. En haut et en bas de la liste Tab : la photo `plugins/SMPChillOut/tab.jpg` (remplace-la par la tienne, elle se met à jour toute seule ; nette pour les joueurs qui acceptent le petit pack proposé à la connexion, téléchargé depuis le lien intégré au plugin (https://smpchillout-pack.vercel.app/tab-pack.zip, le dossier `pack/` du dépôt), ou depuis `pack-photo.url` de `config.yml` pour ta propre photo ; sans le pack, pas de photo), le nom, les joueurs, l'IP. Chaque joueur a sa tête et son nombre de morts (☠) dans la liste.
- Nom et IP dans `plugins/SMPChillOut/serveur.yml` (créé à l'installation, couleurs avec `&`), mis à jour dans la seconde.

**JEI**
- Les joueurs avec JEI (Fabric ou NeoForge) voient les recettes du serveur. Basé sur [JEI Recipe Bridge](https://github.com/Mrbysco/JEIRecipeBridge) de Mrbysco (licence MIT). Ne marche qu'en 1.21.11 ; sur une autre version, seule cette partie est désactivée.

**Autres commandes**
- `/craft` : table de craft portable.

**Petits plus**
- **Tree capitator** (comme le data pack Tree Capitator) : casser une bûche avec une hache coupe toutes les bûches du même bois au-dessus, et les feuilles. Accroupi = une seule bûche. 1 point de durabilité par bûche, s'arrête avant de casser la hache. Seulement les arbres naturels : les maisons en bois ne risquent rien. Arbres du Nether désactivés par défaut.
- `/treecapitator` (op) : panneau de réglages. Pour chaque hache, choisis quels arbres elle peut abattre, et active/désactive les feuilles, l'accroupi, l'usure.
- **Récolte au clic droit** : blé, carottes, patates, betteraves, verrues, cacao mûrs sont récoltés et replantés.
- **Shulker en main** : clic droit dans le vide avec une shulker pour l'ouvrir.
- **S'asseoir** : clic droit main vide sur un escalier ou une dalle, ou `/sit`. `/lay` pour s'allonger. Accroupis-toi pour te relever.
- **Têtes** : tuer un joueur te donne sa tête.

**Protection des conteneurs** (coffres, tonneaux, fours, entonnoirs, shulkers...)
- Tout conteneur posé est verrouillé automatiquement à ton nom.
- Personne d'autre ne peut l'ouvrir ni le casser, les explosions ne le détruisent pas, et les entonnoirs des autres ne peuvent pas le vider.
- `/lock`, `/unlock` : verrouiller / déverrouiller le conteneur que tu regardes.
- `/trust <joueur>`, `/untrust <joueur>` : donner / retirer l'accès.

## Permissions

| Permission | Défaut |
|---|---|
| `smpchillout.trash` | tout le monde |
| `smpchillout.reroll` | tout le monde |
| `smpchillout.lock` | tout le monde |
| `smpchillout.lock.bypass` | op |
| `smpchillout.shop.create` | tout le monde |
| `smpchillout.shop.admin` | op |
| `smpchillout.claim` | tout le monde |
| `smpchillout.claim.admin` | op |
| `smpchillout.graves` | tout le monde |
| `smpchillout.graves.admin` | op |
| `smpchillout.home`, `.tpa`, `.spawn` | tout le monde |
| `smpchillout.home.illimite` | op |
| `smpchillout.setspawn` | op |
| `smpchillout.sit`, `.shulker`, `.harvest`, `.treecapitator`, `.craft` | tout le monde |
| `smpchillout.treecapitator.admin`, `.item`, `.spawn.admin` | op |
| `smpchillout.coins.admin` (donner/retirer des MAD, oeufs sur spawners) | op |
| `smpchillout.auth.admin` (`/unregister`) | op |

## Compiler

```
gradle build
```
Le jar est dans `build/libs/`. Chaque push sur GitHub le compile aussi (onglet Actions), et un tag `v1.0.0` crée une release avec le jar.
