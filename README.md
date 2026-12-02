# SMPChillOut

Plugin Paper 1.21.x tout-en-un pour un SMP chill.

## Fonctions

**Poubelle**
- `/trash` (ou `/poubelle`) ouvre une poubelle de 54 cases. Ce qui reste dedans est supprimé à la fermeture.

**Reroll des villageois**
- Accroupis-toi + clic droit sur un villageois qui a un métier et avec qui personne n'a encore échangé : ses offres changent.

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

## Compiler

```
mvn package
```
Le jar est dans `target/`. Chaque push sur GitHub le compile aussi (onglet Actions), et un tag `v1.0.0` crée une release avec le jar.
