# Mario Overworld

Mod Minecraft 1.20.1 pour Fabric et Forge, développé avec Architectury et GeckoLib.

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

## Licence

Le code source est publié sous [Mozilla Public License 2.0](LICENSE).
