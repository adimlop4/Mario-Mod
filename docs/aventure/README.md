# Guide d’aventure • Minecraft 1.20.1

## Commandes

| Action | Geste |
|---|---|
| Acheter | Clic droit sur un Toad marchand. MAX sélectionne la quantité disponible selon le stock et le solde. |
| Accepter ou terminer une mission | Clic droit accroupi sur un marchand. |
| Ouvrir le journal | Clic droit accroupi dans le vide avec le WalkPhone. La molette fait défiler les textes. |
| Donner un ordre | Clic droit accroupi dans le vide avec la plante en pot, ou clic droit avec le WalkPhone sur sa plante dressée. |
| Relier deux tuyaux | Clic droit avec le WalkPhone sur chacun, dans le même monde, à moins de 10 minutes d’intervalle. Sélectionner à nouveau le premier annule la sélection. |
| Voyager | Rester accroupi sur le tuyau pendant 14 ticks. Relâcher avant le retour. Le courant de redstone, une plante ancrée ou un obstacle peuvent bloquer le trajet. |
| Délier | Clic droit accroupi avec le WalkPhone par le créateur de la liaison ou un opérateur. |

## Progression

Les missions se répètent dans cet ordre. Chaque réussite donne 15 pièces et augmente la remise de 5 points, jusqu’à 20 %. La remise est arrondie à la pièce inférieure. Les récompenses ne remplissent pas la jauge de vie.

1. Éliminer trois Goombas à moins de 32 blocs du marchand, puis revenir le voir.
2. Rejoindre un autre marchand à 64 blocs ou plus du départ, dans la même dimension.
3. Présenter sa propre plante en pot dans une des mains.
4. Collecter 30 pièces dans le monde.
5. Traverser en moins de 60 secondes une liaison d’au moins 32 blocs. Le délai porte sur le trajet. On peut ensuite récupérer la récompense.

Le journal conserve les six derniers emplacements distincts de chaque catégorie. Un lieu déjà enregistré garde sa place dans la liste. Une position indique où le marchand a été rencontré, même s’il se déplace ensuite.

## Essais sur serveur intégré

Journaux du parcours sur [Fabric](aventure-fabric.log) et [Forge](aventure-forge.log). Captures Fabric en français du [HUD](tour44.png), de la [boutique](tour110.png), des [missions](tour160.png), du [carnet de route](tour250.png), du [bestiaire](tour260.png), du [compagnon](tour270.png), des [statistiques](tour280.png) et de la [musique](tour290.png).

Scénarios temporaires en monde isolé, 300 ticks chacun. Les tests de quête appellent directement les dialogues et le compteur de collecte. L’achat passe par le paquet client. Les déplacements dans les tuyaux et les combats sont exécutés en jeu. Le test de plante vérifie le transfert de l’ordre et de l’affinité au pot et l’effacement d’une cible en mode passif.

| Assaut à cinq blocs de hauteur | Tour maximale | Assaillants arrivés | Au sol à pleine vie au tick 210 |
|---|---:|---:|---:|
| [Fabric, taille fixée à 88 %](assaut-fabric.log) | 7 | 3 | 9 sur 9 |
| [Forge, taille variable](assaut-forge.log) | 6 | 4 | 9 sur 9 |

Le villageois immobile a été vaincu dans les deux cas. Un [premier essai Forge](initial-forge.log) avait échoué avant la révision de la sélection du point de saut. Ces essais ne couvrent pas toutes les géométries, les cibles mobiles ni un serveur dédié.

Les [mesures initiales](mesures-avant.log) et [intermédiaires](mesures-apres.log) sur Fabric comptent 65 ticks par groupe, sans plante. À 48 Goombas, la médiane passe de 3,172 à 2,973 ms et le 95e centile de 4,266 à 4,303 ms. Ces mesures précèdent la correction du flanquement et ne démontrent pas un gain global sur les JAR finaux.
