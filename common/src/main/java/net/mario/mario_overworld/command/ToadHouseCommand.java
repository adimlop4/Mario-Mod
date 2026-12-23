package net.mario.mario_overworld.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import dev.architectury.event.events.common.CommandRegistrationEvent;
import net.mario.mario_overworld.entity.custom.DataDrivenMarioEntity;
import net.mario.mario_overworld.entity.custom.ToadEntity;
import net.mario.mario_overworld.registry.ModBlocks;
import net.mario.mario_overworld.registry.ModEntities;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

import java.util.List;
import java.util.Locale;

/**
 * Commande de prototype /toadhouse <red|blue|green|yellow|trader> :
 * construit une Maison Toad (dôme champignon à pois blancs + intérieur aménagé)
 * avec les Boîtes à Objet Mario Kart dans les Maisons Rouges et un Toad Marchand dans les Maisons Bleues.
 */
public final class ToadHouseCommand {
    private static final List<String> HOUSE_TYPES = List.of("red", "blue", "green", "yellow", "trader");

    private ToadHouseCommand() {
    }

    public static void init() {
        CommandRegistrationEvent.EVENT.register((dispatcher, registry, selection) -> register(dispatcher));
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("toadhouse")
                .requires(src -> src.hasPermission(2))
                .executes(ctx -> spawnHouse(ctx.getSource(), "red"))
                .then(Commands.argument("type", StringArgumentType.word())
                        .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(HOUSE_TYPES, builder))
                        .executes(ctx -> spawnHouse(ctx.getSource(), StringArgumentType.getString(ctx, "type")))));
    }

    private static int spawnHouse(CommandSourceStack source, String rawType) {
        ServerLevel level = source.getLevel();
        String type = rawType == null ? "red" : rawType.trim().toLowerCase(Locale.ROOT);
        if (!HOUSE_TYPES.contains(type)) {
            source.sendFailure(Component.literal("Type inconnu : " + rawType + ". Utilisez : red, blue, green, yellow ou trader."));
            return 0;
        }

        BlockPos origin = BlockPos.containing(source.getPosition()).offset(0, 0, 7);
        Block capBlock;
        Block carpetBlock;
        ToadEntity.ToadVariant toadVariant;
        boolean spawnTrader;
        int itemBoxCount;

        switch (type) {
            case "blue", "trader" -> {
                capBlock = Blocks.BLUE_CONCRETE;
                carpetBlock = Blocks.BLUE_CARPET;
                toadVariant = ToadEntity.ToadVariant.BLUE;
                spawnTrader = true;
                itemBoxCount = 0;
            }
            case "green" -> {
                capBlock = Blocks.LIME_CONCRETE;
                carpetBlock = Blocks.LIME_CARPET;
                toadVariant = ToadEntity.ToadVariant.GREEN;
                spawnTrader = false;
                itemBoxCount = 2;
            }
            case "yellow" -> {
                capBlock = Blocks.YELLOW_CONCRETE;
                carpetBlock = Blocks.YELLOW_CARPET;
                toadVariant = ToadEntity.ToadVariant.CLASSIC;
                spawnTrader = false;
                itemBoxCount = 1;
            }
            default -> { // "red" : Maison Toad Rouge avec 3 Boîtes à Objet Mario Kart
                capBlock = Blocks.RED_CONCRETE;
                carpetBlock = Blocks.RED_CARPET;
                toadVariant = ToadEntity.ToadVariant.RED;
                spawnTrader = false;
                itemBoxCount = 3;
            }
        }

        buildMushroomHouse(level, origin, capBlock, carpetBlock, toadVariant, spawnTrader, itemBoxCount);
        source.sendSuccess(
                () -> Component.literal("§aMaison Toad (" + type + ") générée en " + origin.toShortString() + " !"),
                true
        );
        return 1;
    }

    public static void buildMushroomHouse(
            ServerLevel level,
            BlockPos center,
            Block capBlock,
            Block carpetBlock,
            ToadEntity.ToadVariant toadVariant,
            boolean spawnTrader,
            int itemBoxCount
    ) {
        // 1. Dégage l'espace et pose la fondation circulaire (rayon 5)
        for (int dx = -6; dx <= 6; dx++) {
            for (int dz = -6; dz <= 6; dz++) {
                double dist = Math.sqrt(dx * dx + dz * dz);
                if (dist <= 6.2D) {
                    for (int dy = 0; dy <= 10; dy++) {
                        level.setBlock(center.offset(dx, dy, dz), Blocks.AIR.defaultBlockState(), 3);
                    }
                }
                if (dist <= 4.6D) {
                    Block floor = dist <= 3.2D ? Blocks.OAK_PLANKS : Blocks.SMOOTH_QUARTZ;
                    level.setBlock(center.offset(dx, -1, dz), floor.defaultBlockState(), 3);
                }
            }
        }

        // 2. Pied de la maison champignon (murs blancs cylindriques, rayon 4, hauteur 4)
        for (int dy = 0; dy <= 3; dy++) {
            for (int dx = -4; dx <= 4; dx++) {
                for (int dz = -4; dz <= 4; dz++) {
                    double dist = Math.sqrt(dx * dx + dz * dz);
                    if (dist >= 3.4D && dist <= 4.5D) {
                        boolean isDoorway = dz <= -3 && Math.abs(dx) == 0 && (dy == 0 || dy == 1);
                        boolean isWindow = (Math.abs(dx) >= 3 && dz == 0 && dy == 1) || (dz >= 3 && Math.abs(dx) == 0 && dy == 1);
                        if (isDoorway) {
                            continue;
                        }
                        BlockState wallState = isWindow ? Blocks.GLASS_PANE.defaultBlockState() : Blocks.WHITE_CONCRETE.defaultBlockState();
                        level.setBlock(center.offset(dx, dy, dz), wallState, 3);
                    }
                }
            }
        }

        // Porte d'entrée orientée vers le joueur (-Z)
        BlockPos doorPos = center.offset(0, 0, -4);
        BlockState lowerDoor = Blocks.OAK_DOOR.defaultBlockState()
                .setValue(DoorBlock.FACING, Direction.SOUTH)
                .setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER);
        BlockState upperDoor = lowerDoor.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER);
        level.setBlock(doorPos, lowerDoor, 3);
        level.setBlock(doorPos.above(), upperDoor, 3);

        // 3. Chapeau champignon (dôme coloré avec pois blancs !)
        for (int dy = 4; dy <= 9; dy++) {
            double layerRadius = switch (dy) {
                case 4 -> 5.6D;
                case 5 -> 5.8D;
                case 6 -> 5.3D;
                case 7 -> 4.4D;
                case 8 -> 3.1D;
                default -> 1.8D;
            };
            for (int dx = -6; dx <= 6; dx++) {
                for (int dz = -6; dz <= 6; dz++) {
                    double dist = Math.sqrt(dx * dx + dz * dz);
                    boolean isShell = dy == 4
                            ? (dist >= 3.2D && dist <= layerRadius)
                            : (dy == 9 ? dist <= layerRadius : (dist >= layerRadius - 1.35D && dist <= layerRadius));
                    if (isShell) {
                        boolean whiteSpot = isMushroomWhiteSpot(dx, dy, dz);
                        Block b = whiteSpot ? Blocks.WHITE_CONCRETE : capBlock;
                        level.setBlock(center.offset(dx, dy, dz), b.defaultBlockState(), 3);
                    }
                }
            }
        }

        // 4. Décoration intérieure : tapis + lanterne centrale
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                if (Math.abs(dx) + Math.abs(dz) <= 3) {
                    level.setBlock(center.offset(dx, 0, dz), carpetBlock.defaultBlockState(), 3);
                }
            }
        }
        level.setBlock(center.offset(0, 7, 0), Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true), 3);
        level.setBlock(center.offset(-2, 3, -2), Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true), 3);
        level.setBlock(center.offset(2, 3, -2), Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true), 3);

        // 5. Aménagement spécifique selon le type de Maison Toad
        if (itemBoxCount == 3) {
            // Maison Toad Rouge : 3 Boîtes à Objet Mario Kart sur socles en quartz !
            int[] xs = {-2, 0, 2};
            for (int x : xs) {
                level.setBlock(center.offset(x, 0, 2), Blocks.QUARTZ_SLAB.defaultBlockState(), 3);
                level.setBlock(center.offset(x, 1, 2), ModBlocks.MARIO_KART_ITEM_BOX.get().defaultBlockState(), 3);
            }
        } else if (itemBoxCount == 2) {
            // Maison Toad Verte : 2 Boîtes à Objet + fleurs
            level.setBlock(center.offset(-2, 0, 2), Blocks.QUARTZ_SLAB.defaultBlockState(), 3);
            level.setBlock(center.offset(-2, 1, 2), ModBlocks.MARIO_KART_ITEM_BOX.get().defaultBlockState(), 3);
            level.setBlock(center.offset(2, 0, 2), Blocks.QUARTZ_SLAB.defaultBlockState(), 3);
            level.setBlock(center.offset(2, 1, 2), ModBlocks.MARIO_KART_ITEM_BOX.get().defaultBlockState(), 3);
        } else if (itemBoxCount == 1) {
            // Maison Toad Jaune : 1 Boîte à Objet centrale + 2 Blocs "?"
            level.setBlock(center.offset(0, 0, 2), Blocks.GOLD_BLOCK.defaultBlockState(), 3);
            level.setBlock(center.offset(0, 1, 2), ModBlocks.MARIO_KART_ITEM_BOX.get().defaultBlockState(), 3);
            level.setBlock(center.offset(-2, 2, 2), ModBlocks.QUESTION_BLOCK.get().defaultBlockState(), 3);
            level.setBlock(center.offset(2, 2, 2), ModBlocks.QUESTION_BLOCK.get().defaultBlockState(), 3);
        } else if (spawnTrader) {
            // Maison Toad Bleue (Boutique) : comptoir de marché + tonneaux
            for (int x = -2; x <= 2; x++) {
                level.setBlock(center.offset(x, 0, 1), Blocks.OAK_SLAB.defaultBlockState(), 3);
            }
            level.setBlock(center.offset(-2, 0, 2), Blocks.BARREL.defaultBlockState(), 3);
            level.setBlock(center.offset(2, 0, 2), Blocks.BARREL.defaultBlockState(), 3);
        }

        // 6. Invoque le Toad hôte (ou Toad Marchand avec son sac à dos !)
        var toadSupplier = ModEntities.getDataDrivenEntities().get("toad");
        if (toadSupplier != null) {
            EntityType<DataDrivenMarioEntity> toadType = toadSupplier.get();
            DataDrivenMarioEntity created = toadType.create(level);
            if (created instanceof ToadEntity toad) {
                double spawnZ = spawnTrader ? center.getZ() + 2.5D : center.getZ() + 0.5D;
                toad.moveTo(center.getX() + 0.5D, center.getY() + 0.1D, spawnZ, 180.0F, 0.0F);
                toad.setVariant(toadVariant);
                toad.setTrader(spawnTrader);
                toad.setPersistenceRequired();
                level.addFreshEntity(toad);
            }
        }
    }

    private static boolean isMushroomWhiteSpot(int dx, int dy, int dz) {
        if (dy == 9 && Math.abs(dx) <= 1 && Math.abs(dz) <= 1) {
            return true;
        }
        if (dy >= 5 && dy <= 7) {
            if (Math.abs(dx) <= 1 && Math.abs(dz) >= 4) return true;
            if (Math.abs(dz) <= 1 && Math.abs(dx) >= 4) return true;
        }
        return false;
    }
}
