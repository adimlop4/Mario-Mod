# Coordination des Goombas en hauteur

## Scénario de régression

Chaque meute comprend neuf Goombas à leur taille naturelle. Le joueur observe en spectateur, inventaire vide dans la copie isolée du monde. Aucun Toad ni plante Piranha ne participe. Le sol de pierre entoure un massif de 5 × 5 blocs. La cible se trouve sur la première rangée, au milieu du bord. Une seule alerte est déclenchée sur le Goomba central. Le partage de cible, les trajets, les sauts, les dégâts et le retour sont gérés par le mod.

1. Un villageois immobile de 20 PV est placé à cinq blocs de hauteur.
2. Après le retour de la première meute, un golem de fer immobile de 100 PV est placé à six blocs. Une nouvelle meute prend le relais.

Les deux cibles ont leur IA désactivée pour isoler les décisions des Goombas. Les essais ne mesurent donc ni le combat contre un golem qui riposte ni la détection spontanée d’une cible. Le scénario temporaire est retiré avant la compilation des archives distribuées.

## Lecture des traces

- Chaque groupe xyz indique la position relative d’un Goomba. Une étoile indique un passager de la tour.
- aggro compte les Goombas ciblant la victime et peak indique le nombre maximal de membres dans une tour.
- up recense les identifiants ayant pris pied sur la plateforme. back recense ceux revus au sol en pleine santé. down confirme l’entrée dans la routine de descente contrôlée.
- safe compte les Goombas vivants, au niveau du sol, sans monture et à leur maximum de vie.

Le test exige que la cible soit morte, que la tour ait réuni au moins quatre membres, qu’au moins deux attaquants aient pris pied sur la plateforme, que tous ces attaquants soient passés par la descente contrôlée et que les neuf membres soient revenus au sol en pleine santé.

Le [premier essai](meute-avant.log) a montré quatre Goombas encore sur la plateforme au tick 600. La trace initiale utilisait un seuil plus strict pour compter les arrivées au bord. Les coordonnées montrent aussi un quatrième individu dont le centre dépassait légèrement du bloc.

## Résultats des derniers essais

| Chargeur | Cible | Hauteur | Assaillants redescendus par la tour | Au sol en pleine santé | Durée totale en ticks |
|---|---|---|---|---|---|
| [Fabric](meute-fabric.log) | Villageois | 5 | 4 sur 4 | 9 sur 9 | 207 |
| Fabric | Golem de fer | 6 | 3 sur 3 | 9 sur 9 | 443 |
| [Forge](meute-forge.log) | Villageois | 5 | 4 sur 4 | 9 sur 9 | 203 |
| Forge | Golem de fer | 6 | 3 sur 3 | 9 sur 9 | 444 |

Le nombre d’assaillants reste dynamique. La hauteur des porteurs varie selon leur taille. Les liens avec la base sont temporaires et ne sont pas conservés après déchargement du monde. Les cibles mobiles, les joueurs en survie, les interruptions en plein sauvetage et les plateformes complexes restent à tester.
