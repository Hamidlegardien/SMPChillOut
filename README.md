<div align="center">

# SMPChillOut

**Plugin Paper SMP chill : poubelle, reroll des villageois, protection des coffres**

[![Étoiles](https://img.shields.io/github/stars/Hamidlegardien/SMPChillOut?style=for-the-badge&logo=github&label=%C3%89toiles&color=f5c518)](https://github.com/Hamidlegardien/SMPChillOut/stargazers) [![Téléchargements](https://img.shields.io/github/downloads/Hamidlegardien/SMPChillOut/total?style=for-the-badge&logo=github&label=T%C3%A9l%C3%A9chargements&color=22d3ee)](https://github.com/Hamidlegardien/SMPChillOut/releases) [![Version](https://img.shields.io/github/v/release/Hamidlegardien/SMPChillOut?style=for-the-badge&label=Version&color=8b5cf6)](https://github.com/Hamidlegardien/SMPChillOut/releases/latest) [![Dernier commit](https://img.shields.io/github/last-commit/Hamidlegardien/SMPChillOut?style=for-the-badge&label=Dernier%20commit&color=64748b)](https://github.com/Hamidlegardien/SMPChillOut/commits)

![Paper](https://img.shields.io/badge/Paper-1.21.11-F7CF0D?style=for-the-badge) ![Java](https://img.shields.io/badge/Java-21-ED8B00?style=for-the-badge&logo=openjdk&logoColor=white) ![Gradle](https://img.shields.io/badge/Gradle-02303A?style=for-the-badge&logo=gradle&logoColor=white)

[Télécharger](https://github.com/Hamidlegardien/SMPChillOut/releases/latest) · [Toutes les versions](https://github.com/Hamidlegardien/SMPChillOut/releases) · [Signaler un bug](https://github.com/Hamidlegardien/SMPChillOut/issues)

</div>

---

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
- Les nouveaux joueurs et ceux sans lit apparaissent au spawn. Seul le bâtiment du spawn est protégé : 33 blocs autour (le spawn construit fait 32, haie comprise), sur toute la hauteur, de la bedrock au ciel : pas de construction ni de casse, aucun mob n'y apparaît (ni monstre, ni animal, ni œuf, ni spawner) et les joueurs y sont intouchables (seul le vide tue encore). Portes, boutons, bancs et tables de craft restent utilisables. Au-delà du rayon, on construit et on casse librement.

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

**Maintenance**
- `/maintenance` (op) active ou coupe la maintenance (`/maintenance on|off`). Les joueurs (sauf op) sont envoyés au spawn et figés : ils ne bougent plus, ne cassent/posent rien, ne prennent pas de dégâts, pas de commandes (sauf /login et /register). Le chat reste ouvert. Reste activée après un redémarrage.

**Hardcore à jokers**
- Chaque joueur a 3 jokers (`hardcore.jokers` dans config.yml) : il peut mourir 3 fois, la 4e mort le met en spectateur. Il voit ses jokers à droite de l'écran. Les morts comptent à partir de l'activation (`hardcore.actif`), elles sont dans `hardcore.yml`.
- Remettre ses morts à 0 depuis le panel web lui rend ses jokers et le ramène au spawn en survie (tout de suite, ou à sa prochaine connexion).

**Panel web** (Vercel, dossier `web/`)
- Joueurs : en ligne ou non, position, morts, jokers ; niveau d'XP ; **Vider l'inventaire** (tout, armure et main gauche comprises), **XP à 0** (hors ligne : fait à sa connexion) et **Morts à 0**.
- Carte live (terrain + joueurs) : clic sur un joueur pour voir son **inventaire** et le modifier case par case : changer l'objet, la quantité, ajouter/retirer des enchantements (niveaux jusqu'à 255), enlever l'objet.
- Options : interrupteurs pour activer/couper sans redémarrer le hardcore, la maintenance, les tombes (coupées : plus de nouvelle tombe, les anciennes restent protégées), les verrous (coupés : coffres ouverts à tous, les verrous reviennent quand on rallume), le treecapitator, s'asseoir, les shulkers en main, la récolte clic droit, les têtes, le reroll des villageois, /trade, les spawners, les homes, les TPA et /trash-/craft. Une option coupée : ses commandes répondent « désactivée ». Gardé dans `options` de config.yml.
- Console : commandes serveur.
- Le plugin se connecte au site chaque seconde quand le panel est ouvert, toutes les 5 s sinon (rien à ouvrir sur le serveur) ; les inventaires des joueurs en ligne sont préchargés. Réglages : `panel-web` dans config.yml, `PANEL_PASSWORD` et `PLUGIN_SECRET` sur Vercel, et une base Redis (onglet Storage, offre gratuite) branchée au projet.

**Échanges**
- `/trade <joueur>` : échange d'objets et de niveaux d'XP. L'autre accepte en cliquant [Accepter] ; chacun clique sur ses objets pour les mettre, règle son XP, puis « Prêt ». Tout changement enlève les « Prêt ». Fermer le menu ou partir annule et rend tout.

**Spawners**
- Casser un spawner avec Toucher de soie le donne (avec son mob).
- Spawners empilables : pose un spawner sur ou à côté d'un spawner du même mob, ils fusionnent en un seul bloc (x2, x3... jusqu'à x64) qui fait apparaître autant de fois plus de mobs. Le nombre est écrit au-dessus (ex : « x3 Zombie »). Le casser en retire un.
- Les oeufs sur les spawners sont réservés aux admins.

**Compte (/register, /login)**
- À la connexion, le joueur doit faire `/register <mdp> <mdp>` la première fois, puis `/login <mdp>`. En attendant il ne peut ni bouger, ni parler, ni utiliser de commande, ni toucher à rien, et il est expulsé au bout de 60 s ou de 3 mauvais mots de passe.
- Les mots de passe sont hachés (PBKDF2 avec sel) dans `auth.yml` et n'apparaissent pas dans la console.
- `/unregister <joueur>` (op) : supprime le compte d'un joueur qui a oublié son mot de passe.

**Barre de droite et Tab**
- À droite : nom du serveur, ton pseudo, tes jokers, le nombre de joueurs connectés et leurs pseudos, l'IP. En haut et en bas de la liste Tab : la photo `plugins/SMPChillOut/tab.jpg` (remplace-la par la tienne, elle se met à jour toute seule ; nette pour les joueurs qui acceptent le petit pack proposé à la connexion, téléchargé depuis le lien intégré au plugin (https://smpchillout-pack.vercel.app/tab-pack.zip, le dossier `pack/` du dépôt), ou depuis `pack-photo.url` de `config.yml` pour ta propre photo ; sans le pack, pas de photo), le nom, les joueurs, l'IP. Chaque joueur a sa tête, ses cœurs (♥), son nombre de morts (☠) et ses jokers restants dans la liste, visibles par tous.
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
| `smpchillout.graves` | tout le monde |
| `smpchillout.graves.admin` | op |
| `smpchillout.home`, `.tpa`, `.spawn` | tout le monde |
| `smpchillout.home.illimite` | op |
| `smpchillout.setspawn` | op |
| `smpchillout.sit`, `.shulker`, `.harvest`, `.treecapitator`, `.craft` | tout le monde |
| `smpchillout.treecapitator.admin`, `.item`, `.spawn.admin` | op |
| `smpchillout.spawners.admin` (oeufs sur spawners) | op |
| `smpchillout.auth.admin` (`/unregister`) | op |

## Compiler

```
gradle build
```
Le jar est dans `build/libs/`. Chaque push sur GitHub le compile aussi (onglet Actions), et un tag `v1.0.0` crée une release avec le jar.

---

<div align="center">

<sub>⭐ Si le projet te plaît, laisse une étoile sur GitHub !</sub>

<sub>Développé par <a href="https://github.com/Hamidlegardien">Hamid</a></sub>

</div>
