# Validation sur Minecraft 1.20.1

## 1. Coût serveur des grandes meutes (benchmark avant → après)

Mesures réalisées sur serveur dédié headless (`tools/test-server.ps1`), sans client graphique, avec `gamerules` figées (`doMobSpawning`, `doDaylightCycle`, `doWeatherCycle`, `randomTickSpeed=0`, `doFireTick=false`). Chaque configuration est lancée sur **3 essais entrelacés** (préchauffage JIT 80 ticks, stabilisation 30 ticks, mesure 75 ticks). Tous les scénarios `S2_flat` et `S3_siege` conservent `aggro == n` et leur cible vivante (`20.0` PV) jusqu'à la fin.

Les traces complètes en microsecondes sont disponibles dans :
- [bench-before-fabric.log](bench-before-fabric.log) → [bench-after-fabric.log](bench-after-fabric.log)
- [bench-before-forge.log](bench-before-forge.log) → [bench-after-forge.log](bench-after-forge.log)

### Fabric (`aiP50us`, 3 essais avant → après)

| Scénario | Taille | IA médiane avant (µs) | IA médiane après (µs) | Tick complet médian avant → après (µs) |
|---|---:|---:|---:|---:|
| `S1_idle` | 8 | 553 / 276 / 282 | 511 / 228 / 220 | 1232 / 858 / 828 → 1221 / 805 / 786 |
| `S1_idle` | 24 | 1095 / 654 / 653 | 826 / 434 / 394 | 1818 / 1278 / 1241 → 1505 / 1043 / 962 |
| `S1_idle` | 48 | 1643 / 1414 / 1381 | **886 / 795 / 664** | 2305 / 2048 / 1959 → **1542 / 1417 / 1250** |
| `S2_flat` | 8 | 433 / 247 / 246 | 425 / 240 / 243 | 1092 / 824 / 841 → 1044 / 811 / 807 |
| `S2_flat` | 24 | 842 / 667 / 611 | 813 / 554 / 582 | 1552 / 1303 / 1187 → 1484 / 1167 / 1163 |
| `S2_flat` | 48 | 1572 / 1439 / 1273 | **1271 / 1130 / 1134** | 2292 / 2091 / 1856 → **2006 / 1782 / 1743** |
| `S3_siege` | 8 | 398 / 310 / 295 | 377 / 273 / 285 | 1007 / 846 / 851 → 1056 / 841 / 869 |
| `S3_siege` | 24 | 949 / 776 / 756 | 772 / 609 / 571 | 1603 / 1371 / 1374 → 1402 / 1202 / 1134 |
| `S3_siege` | 48 | 1932 / 1645 / 1810 | **1315 / 1201 / 956** | 2622 / 2281 / 2458 → **1951 / 1819 / 1513** |
| `S4_mixed` | 32 | 1463 / 969 / 820 | 1119 / 816 / 774 | 2261 / 1743 / 1520 → 1899 / 1620 / 1540 |

### Forge (`aiP50us`, 3 essais avant → après)

| Scénario | Taille | IA médiane avant (µs) | IA médiane après (µs) | Tick complet médian avant → après (µs) |
|---|---:|---:|---:|---:|
| `S1_idle` | 8 | 679 / 270 / 283 | 523 / 187 / 186 | 1412 / 855 / 865 → 1211 / 852 / 833 |
| `S1_idle` | 24 | 1196 / 815 / 674 | 783 / 384 / 403 | 1858 / 1454 / 1227 → 1428 / 1047 / 1018 |
| `S1_idle` | 48 | 1685 / 1720 / 1572 | **870 / 812 / 790** | 2313 / 2380 / 2167 → **1509 / 1505 / 1423** |
| `S2_flat` | 8 | 401 / 230 / 263 | 464 / 242 / 237 | 1082 / 777 / 879 → 1223 / 864 / 820 |
| `S2_flat` | 24 | 818 / 611 / 658 | 847 / 581 / 568 | 1457 / 1216 / 1256 → 1621 / 1256 / 1190 |
| `S2_flat` | 48 | 1510 / 1486 / 1342 | **1437 / 1019 / 1083** | 2191 / 2154 / 1982 → **2093 / 1662 / 1704** |
| `S3_siege` | 8 | 369 / 252 / 256 | 364 / 268 / 241 | 968 / 838 / 817 → 1060 / 902 / 842 |
| `S3_siege` | 24 | 920 / 756 / 750 | 709 / 559 / 544 | 1557 / 1318 / 1333 → 1331 / 1221 / 1182 |
| `S3_siege` | 48 | 1771 / 1724 / 1654 | **1335 / 1134 / 974** | 2425 / 2325 / 2291 → **2056 / 1803 / 1651** |
| `S4_mixed` | 32 | 1285 / 909 / 838 | 1140 / 756 / 671 | 2072 / 1700 / 1637 → 1989 / 1580 / 1476 |

*Note : sur `S4_mixed` essais 2 et 3, un nuage de poison `PiranhaPoisonCloudEntity` persistant de l'essai 1 bloquait volontairement la ligne de vue (`sight=false`).* Ces mesures ciblent le coût CPU serveur ; elles ne remplacent pas un profilage FPS client ou une charge réseau sur serveur public.

## 2. Suite de 10 scénarios sur terrains complexes

Validée à **10/10** sur Fabric ([terrain-suite-fabric.log](terrain-suite-fabric.log)) et **10/10** sur Forge ([terrain-suite-forge.log](terrain-suite-forge.log)) :

| Scénario | Fabric | Forge |
|---|---|---|
| `T1_regression` (siège plateforme) | `true` (`peak=7 landed=4 vDead=true safe=9/9`) | `true` (`peak=7 landed=4 vDead=true safe=9/9`) |
| `T2_village` (maison / rebords) | `true` (`peak=7 vDead=true safe=9/9`) | `true` (`peak=6 vDead=true safe=9/9`) |
| `T3_stairs_fence_trap` (escaliers, barrières, trappes) | `true` (`fail=false`) | `true` (`fail=false`) |
| `T4_bridge_hazard` (pont et dangers) | `true` (`peak=5 dropped=false`) | `true` (`peak=5 dropped=false`) |
| `T5_moving` (cible mobile) | `true` (`vDead=true alive=9/9`) | `true` (`vDead=true alive=9/9`) |
| `T6_cave` (plafond bas en grotte) | `true` (`peak=3 vDead=false`) | `true` (`peak=3 vDead=false`) |
| `T7_jenga_nbt` (chute Jenga + persistance NBT) | `true` (`alive=7/7 nbtOk=true`) | `true` (`alive=7/7 nbtOk=true`) |
| `T8_rescue_pillar` (tour de sauvetage) | `true` (`safe=6/6 strandedY=200,00`) | `true` (`safe=6/6 strandedY=200,00`) |
| `T9_water_panic` (fuite eau vers rive sûre) | `true` (`dry=6/6 magmaHit=false`) | `true` (`dry=6/6 magmaHit=false`) |
| `T10_tackle_cliff` (garde-fou plongeon falaise/lave) | `true` (`alive=4/4 lavaHit=false`) | `true` (`alive=4/4 lavaHit=false`) |

## 3. Animations client, transitions, gel et Boombox

Validées sur client isolé (`test-mod.ps1 -Isolated`) sur **Fabric** et **Forge** ([anim-forge.log](anim-forge.log)) sans aucune erreur d'asset, de texture manquante ou d'animation introuvable :

- **Rétraction Plante Piranha (tuyau et pot)** : `pipeRetract=true pipeEmerge=true potRetract=true potEmerge=true` (transition `clientRetraction` `0 → ≥0,90 → ≤0,10`).
- **Maintien de phase sous gel (`MarioFreezeManager`)** : `freezeSeen=true freezeSamples=61 freezeHeld=true` — **61 échantillons consécutifs** figés sans retour à `t=0` (`freezeTick0=19,98` Fabric, `17,66` Forge).
- **États Goomba et blends lissés** : `sleep=true faceplant=true stunned=true quirk=true`.
- **Boombox (chaîne `loading_casset -> dance`)** : `boomboxLoaded=true boomboxActive=true boomboxAnimOk=true boomboxSawDance=true`.

## 4. Deux joueurs sur serveur dédié

Validé sur serveur dédié local avec deux clients (`Peer1` et `Peer2`, `tools/test-dedicated.ps1` corrigé pour isoler `stdin` par processus et éviter le blocage Windows dans `NativePlatformConsoleDetector.isConsoleInput()`) sur Fabric ([serveur-fabric.log](serveur-fabric.log)) et Forge ([serveur-forge.log](serveur-forge.log)) :

- **Tuyaux de téléportation (`PipeNetwork`)** : `Peer2` ne peut pas délier la paire de `Peer1` (`protect=true`), `Peer1` peut la délier (`ownerUnlink=true`), et casser le tuyau de destination entraîne le délien automatique (`autoUnlink=true`).
- **Quêtes et boutique Toad séparées** : pendant que `Peer2` tient la boutique ouverte (`busy=true`), `Peer1` valide la quête 1 en s'accroupissant, passe de `25` à `40` pièces et obtient le prix réduit `19` (au lieu de `20`) ; `Peer2` conserve `49` pièces et le prix `20`.
- **Immunité Toad** : survit intact (`20.0/20.0` PV) à l'onde de choc `PowShockwave` et au contact d'un joueur en `MarioStarPowerManager`.
- **Protection propriétaire Plante Piranha** : `Peer2` ne peut ni cycler l'ordre WalkPhone (`orderBlk=true`), ni nourrir (`feedBlk=true`), ni faire chanter (`singBlk=true`). `Peer1` passe de `AGGRESSIVE` à `DEFENSIVE` (`ownerOk=true`).
- **Tour naturelle en un ajout** : une tour naturelle de 2 Goombas n'existe pas dans le monde avant `addFreshEntityWithPassengers` (`noneBefore=true`), puis chaque UUID résout proprement (`allAfter=true`) sans erreur de doublon.
- **Gel et persistance NBT** : `MarioFreezeManager.freezeEntity(g, 80)` renvoie `frozen=true` et sérialise `MarioFrozenTicks=80`.
