package net.mario.mario_overworld.entity.custom;

import net.mario.mario_overworld.data.MobDefinition;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.Level;

/**
 * Sous-classe des entités Mario véritablement hostiles ("category": "monster" dans mobs.json).
 * Implémente {@link Enemy} afin que les entités pacifiques comme {@link ToadEntity} ne soient pas
 * considérées comme hostiles par les Golems de Fer ou les systèmes ciblant les monstres.
 */
public class HostileMarioEntity extends DataDrivenMarioEntity implements Enemy {
    public HostileMarioEntity(EntityType<? extends PathfinderMob> entityType, Level level, MobDefinition definition) {
        super(entityType, level, definition);
    }
}
