# Mario Overworld

Mod Minecraft 1.20.1 pour Fabric et Forge, développé avec Architectury et GeckoLib.

Le [guide d’aventure](docs/aventure/README.md) présente les missions de Toad, les trajets en tuyau, les ordres des Piranhas et le journal du WalkPhone. Consulte aussi les [résultats des essais sur les deux chargeurs](docs/aventure/validation.md).

## Compilation

Utilise un JDK 21 et le wrapper Gradle fourni. Le projet cible Java 17.

Sous Windows, lance cette commande à la racine du dépôt.

```powershell
.\gradlew.bat :fabric:build :forge:build
```

Sous Linux ou macOS, utilise `./gradlew :fabric:build :forge:build`.

Les JAR à installer se trouvent dans `fabric/build/libs/` et `forge/build/libs/`.
Choisis le JAR de ton chargeur sans suffixe `-sources` ou `-dev-shadow`.

## Organisation

- `common/src/main/java` contient le code partagé par les deux chargeurs.
- `common/src/main/resources` contient les modèles, animations, textures, sons et données.
- `fabric/src` et `forge/src` contiennent les intégrations propres à chaque chargeur.
- `gradle.properties` précise les versions des dépendances.

Les sauvegardes de développement restent locales. Le mode isolé de `test-mod.ps1` utilise le fichier `fabric/run/saves/TestIA/level.dat` comme modèle.

## Test à deux joueurs sous Windows

Le mode dédié lance un serveur temporaire et deux clients de développement. Il nécessite des dépendances Gradle déjà disponibles hors ligne. Le serveur est limité à la boucle locale IPv4, avec deux places et sans authentification externe. Les fichiers de chaque essai restent dans le dossier `build/peers-*` du chargeur.

Lis le [CLUF Minecraft](https://aka.ms/MinecraftEULA) et utilise `-AcceptEula` uniquement si tu l’acceptes.

```powershell
powershell -ExecutionPolicy Bypass -File .\test-mod.ps1 -Dedicated -AcceptEula -Loader fabric -TimeoutSeconds 240
powershell -ExecutionPolicy Bypass -File .\test-mod.ps1 -Dedicated -AcceptEula -Loader forge -TimeoutSeconds 240
```

Le test vérifie les deux connexions et leur maintien pendant cinq secondes. Les contrôles détaillés des mécaniques du mod ont utilisé un scénario temporaire décrit dans le rapport.

## Licence

Le code source est publié sous [Mozilla Public License 2.0](LICENSE).
