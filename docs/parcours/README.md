# Mario Overworld · Carnet de jeu du 23 décembre 2026

Minecraft 1.20.1, Fabric et Forge, serveur intégré. Deux parcours automatisés par chargeur, sur plateforme isolée. Le test met en place les rencontres et déclenche certaines actions directement dans le code. Les captures montrent le client en jeu. Les journaux suivent les événements côté serveur.

## Ce qui fonctionne

| Épreuve | Observation sur les deux chargeurs |
|---|---|
| Brique à dix pièces | Départ à 98 pièces et 98 points de progression. Après collecte assistée, 108 pièces, une vie, 8 points vers la suivante. La brique est vide. |
| Achat | 17 offres. Le premier Super Champignon coûte 8 pièces. Le solde passe à 100 et le stock à 15 sur 16. |
| Embuscade | Quatre Goombas arrivent au tick 170. Au tick 180 le magasin est fermé et Toad est stressé. Les quatre ciblent Toad au tick 220 puis le joueur au tick 260. |
| Plante de feu | Équipée au tick 209. L’endurance passe de 24 à 21 au tick 280. Ce compteur ne mesure pas les impacts. |
| Boîte à objets | Première activation acceptée, deuxième immédiate refusée. La boîte redevient disponible dans le délai observé. |

La première tentative a employé une valeur interdite pour le bloc « ? ». Le scénario corrigé utilise une brique à dix pièces. La collecte finale appelle directement le contact avec les pièces, et l’achat utilise le paquet client. Les essais ne mesurent donc ni la facilité de ramassage ni la précision des clics. La réussite du parcours indique que les étapes ont été atteintes, y compris lorsque les observations révèlent un défaut.

## Priorités de code

### 1. Stabiliser le stock et le garder identique à l’écran et sur le serveur

Les deux journaux de stock montrent 15 champignons à l’âge de 94 ticks puis 16 à 106 ticks, toujours au jour 0. [La boutique Fabric](fabric-204.png) affiche encore 15 à l’âge de 108 ticks. Le même achat coûte correctement 8 pièces.

Dans [ToadEntity](../../common/src/main/java/net/mario/mario_overworld/entity/custom/ToadEntity.java#L438), le premier contrôle à 100 ticks compare le jour à une valeur initiale de -1. Les offres sont sauvegardées mais le dernier jour de réassort ne l’est pas. Initialiser ce jour à la création des offres, l’enregistrer en NBT et envoyer le nouveau stock à la boutique active lors du réassort. Pour les anciennes sauvegardes sans date, conserver le stock chargé jusqu’au prochain jour.

Test à conserver : acheter à la création, attendre 101 ticks, sauvegarder et recharger le même jour. Le stock doit rester à 15. Passer au jour suivant avec le menu ouvert et vérifier que les deux côtés affichent 16, une seule fois.

### 2. Rendre la boutique plus lisible

[Après l’achat](forge-162.png), la confirmation verte se superpose aux produits. La troisième rangée touche les boutons. Dans [ToadShopScreen](../../common/src/main/java/net/mario/mario_overworld/client/gui/ToadShopScreen.java#L440), la grille se termine à 169 unités du début du contenu, les commandes commencent à 168. Réserver une bande au message d’achat, utiliser les mêmes rectangles pour le dessin et les clics et adapter le nombre de lignes à la hauteur. Vérifier en français et en anglais, avec des noms longs, à plusieurs échelles d’interface.

### 3. Donner au joueur un retour après l’embuscade

Au tick 200, Toad est à environ un bloc du joueur dans les deux essais. Mesurer aussi la distance au danger avant de modifier sa fuite. Comparer les trajectoires dans une rue, sur une corniche et près d’un golem. Garder la fermeture immédiate de la boutique. Permettre de retrouver la dernière catégorie et l’article sélectionné quand le joueur revient parler au même Toad. Revalider prix, stock et distance, sans répéter l’achat.

### 4. Rendre les deux compteurs de pièces compréhensibles

Le joueur peut avoir 100 pièces et seulement 8 points vers la prochaine vie. Synchroniser la progression déjà calculée dans [MarioCoinData](../../common/src/main/java/net/mario/mario_overworld/util/MarioCoinData.java#L205). Afficher brièvement « Prochaine vie · 8/100 » au ramassage ou dans l’inventaire. Tester qu’une dépense ne retire pas de progression et que reprendre ses pièces perdues ne la fait pas avancer.

## Prochaine fonctionnalité jouable

**Une livraison entre deux villages.** Toad propose une destination sur le WalkPhone. Le joueur peut défendre le marchand, rejoindre le second village puis débloquer un trajet retour par tuyau. Commencer par deux tuyaux reliés dans la même dimension. Vérifier le dégagement à la sortie, éviter les boucles de téléportation et réserver les tuyaux déjà occupés par une plante. La première version peut utiliser les modèles existants.

| Étape | Code | Assets facultatifs |
|---|---|---|
| Défense du marchand | État de mission par joueur, réussite si le marchand survit, récompense unique | Bulle de dialogue ou badge de mission |
| Livraison | Destination persistante, suivi de distance sur le WalkPhone et reprise après déconnexion | Icône de colis |
| Retour rapide | Liaison persistante, validation de la sortie et délai de réutilisation | Indicateur de tuyau relié |

## Vérifications complémentaires

- Profiler des groupes de 8, 24 puis 48 Goombas avec et sans plantes. Mesurer le temps serveur par tick, les recherches de cibles et les recalculs de chemin avant de modifier leur fréquence.
- Sur Fabric, 10 messages « No data fixer registered » apparaissent au démarrage. Contrôler la migration des entités sur une copie d’ancien monde avant de conclure à un problème de sauvegarde.
- Les deux catalogues de langue ont les mêmes 140 clés. Aucune erreur de texture ou de modèle manquant relevée dans ces parcours. Ils ne couvrent pas tous les objets.
- Le multijoueur dédié, la génération naturelle des villages et les trajets longue distance restent à tester.

## Traces

[Parcours Fabric](fabric.log) · [Parcours Forge](forge.log) · [Stock Fabric](stock-fabric.log) · [Stock Forge](stock-forge.log)
