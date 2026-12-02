# SMPChillOut

Plugin Paper 1.21.x tout-en-un pour un SMP chill.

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

## Compiler

```
mvn package
```
Le jar est dans `target/`. Chaque push sur GitHub le compile aussi (onglet Actions), et un tag `v1.0.0` crée une release avec le jar.
