# Revue du mod pour Minecraft 1.20.1

## Périmètre

Le compilateur Java a parcouru les arbres syntaxiques des 158 sources de départ dans common, fabric et forge. L’inventaire [analyse-java.csv](analyse-java.csv) compte les 1 760 déclarations de méthodes et constructeurs et relève des appels susceptibles de coûter cher dans les boucles de jeu. La colonne sites compte des occurrences dans le code. Elle ne mesure ni les appels par seconde ni leur durée. La lecture détaillée a ciblé les entités, les contrôleurs GeckoLib, le rendu et les chemins signalés par les rapports de crash.

## Changements et compromis

- Un Toad qui fuit sans agresseur connu utilise une origine de danger déduite de sa direction de fuite. En cas d’échec, il attend avant de recalculer son chemin.
- Les Toads calmes répartissent leurs recherches de menaces sur quatre ticks. Le délai supplémentaire de détection est au plus de trois ticks, soit 150 ms à 20 TPS. Les dégâts et la panique restent prioritaires.
- Sept recherches de la cible la plus proche passent d’un tri complet à un parcours linéaire. Les recherches qui ont besoin de plusieurs cibles ordonnées gardent leur tri.
- Pour un rayon de dix, la recherche d’un bloc bonus examine au maximum 21 × 21 × 9 positions. Elle réutilise un curseur et conserve une copie immuable du résultat. Après un échec, un Goomba attend 16 à 23 ticks avant le prochain balayage. Un bloc nouvellement placé peut donc être repéré avec environ une seconde de délai. Les objets au sol restent prioritaires.
- Le contrôleur GeckoLib réutilise les noms d’os tant que l’animation reste la même. Le fondu conserve les poses des os pilotés par les superpositions. Le gestionnaire de poses réside hors du paquet des mixins pour que Forge puisse le charger.
- La sortie du gel rétablit la vitesse du contrôleur avant la sélection des états spéciaux, y compris les carapaces.

## Environnement de validation

Les commandes ci-dessous démarrent un client avec un serveur intégré dans un dossier neuf sous le répertoire build du chargeur. Elles demandent le fichier local fabric/run/saves/TestIA/level.dat et en copient uniquement les métadonnées. Les régions et les données de joueurs externes ne sont pas copiées.

    powershell -ExecutionPolicy Bypass -File .\test-mod.ps1 -Isolated -Loader fabric
    powershell -ExecutionPolicy Bypass -File .\test-mod.ps1 -Isolated -Loader forge

Le scénario instrumenté est temporaire. Après son retrait, ces commandes vérifient la connexion au monde et les erreurs de chargement. Les traces conservées documentent les essais instrumentés. Les tests ne couvrent pas les serveurs dédiés, toutes les créatures ou la qualité visuelle de chaque transition. Aucun gain de FPS ou de temps par tick n’a été mesuré.

## Résultats en jeu

Les journaux [Fabric](test-fabric.log) et [Forge](test-forge.log) confirment les 220 ticks du scénario. Un Toad enfermé a subi des dégâts sans attaquant. Au tick 40, les parois ont disparu et un Goomba immobile est apparu à trois blocs. Le Toad s’est éloigné de plus de deux blocs et le contrôleur client a sélectionné la fuite. Après le retrait du Goomba au tick 105, le Toad a retrouvé son calme.

Une seconde entité a détecté le plus proche de deux blocs bonus, puis le bloc restant, puis aucun. Le contrôleur de mouvement côté client a observé le gel et le dégel. Les traces ne mesurent pas la vitesse de lecture effective de chaque animation.

Le journal de développement Fabric indique encore « No data fixer registered » pour dix types d’entité. La migration des données d’anciennes sauvegardes reste à vérifier.
