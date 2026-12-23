package net.mario.mario_overworld.adventure;

import dev.architectury.event.events.common.TickEvent;
import dev.architectury.networking.NetworkManager;
import io.netty.buffer.Unpooled;
import net.mario.mario_overworld.Mario_overworld;
import net.mario.mario_overworld.entity.custom.*;
import net.mario.mario_overworld.item.PottedPiranhaItem;
import net.mario.mario_overworld.item.WalkPhoneItem;
import net.mario.mario_overworld.util.MarioCoinData;
import net.mario.mario_overworld.walkphone.WalkPhoneManager;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;


/** Server-owned progression. The client receives a read-only snapshot on demand. */
public final class Journal extends SavedData {
    public static final ResourceLocation OPEN = Mario_overworld.id("journal");
    private final CompoundTag players;

    private Journal(CompoundTag players) { this.players = players; }

    @Override public CompoundTag save(CompoundTag tag) { return players.copy(); }

    private static Journal store(ServerPlayer p) {
        return p.getServer().overworld().getDataStorage().computeIfAbsent(Journal::new,
                () -> new Journal(new CompoundTag()), "mario_journal");
    }

    private static CompoundTag profile(ServerPlayer p) {
        Journal journal = store(p);
        String id = p.getStringUUID();
        if (!journal.players.contains(id)) journal.players.put(id,new CompoundTag());
        return journal.players.getCompound(id);
    }

    private static String dimension(ServerPlayer p) { return p.level().dimension().location().toString(); }

    private static void increment(CompoundTag data, String key, int amount) {
        data.putInt(key, data.getInt(key) + amount);
    }

    public static final ResourceLocation ACTION = Mario_overworld.id("journal_action");

    public static void init() {
        NetworkManager.registerReceiver(NetworkManager.Side.C2S,ACTION,(buf,ctx) -> {
            int action = buf.readVarInt();
            if (!(ctx.getPlayer() instanceof ServerPlayer p)) return;
            ctx.queue(() -> {
                if (!p.isAlive() || p.isSpectator() || !(p.getMainHandItem().getItem() instanceof WalkPhoneItem
                        || p.getOffhandItem().getItem() instanceof WalkPhoneItem)) return;
                if (action == 1) {
                    for (ItemStack stack : p.getHandSlots()) if (stack.getItem() instanceof PottedPiranhaItem)
                        PlantOrders.cycle(stack,p);
                } else if (action == 2) {
                    profile(p).putInt("quest",0);
                    store(p).setDirty();
                } else return;
                open(p);
            });
        });
        TickEvent.PLAYER_POST.register(player -> {
            if (!(player instanceof ServerPlayer p) || p.isSpectator() || !p.isAlive()
                    || (p.tickCount + p.getId()) % 40 != 0) return;
            CompoundTag d = profile(p);
            for (var mob : p.level().getEntitiesOfClass(DataDrivenMarioEntity.class, p.getBoundingBox().inflate(14))) {
                String seen = "seen_" + mob.getMobId();
                if (!d.getBoolean(seen) && p.hasLineOfSight(mob)) {
                    d.putBoolean(seen,true);
                    store(p).setDirty();
                }
            }
            if (d.getInt("quest") == 5 && d.getInt("progress")==0 && p.level().getGameTime() > d.getLong("deadline")) {
                d.putInt("quest",0);
                store(p).setDirty();
                tell(p,"timeout");
            }
        });
    }

    public static void discover(ServerPlayer p, BlockPos pos, String kind) {
        CompoundTag d = profile(p);
        int slot = d.getInt(kind+"next") % 6;
        String label = dimension(p) + "|" + pos.toShortString();
        for (int i=0;i<6;i++) if (label.equals(d.getString(kind+i))) return;
        d.putString(kind + slot,label);
        d.putLong(kind + slot + "Pos", pos.asLong());
        d.putInt(kind+"next",(slot+1)%6);
        store(p).setDirty();
    }

    private static void tell(ServerPlayer p, String key, Object... args) {
        p.displayClientMessage(Component.translatable("journal.mario_overworld."+key,args),true);
    }

    public static int price(ServerPlayer p, int base) {
        int reputation = profile(p).getInt("rep");
        return base - base * Math.min(20, reputation * 5) / 100;
    }

    // One active contract per player. Each stage must be claimed in person.
    public static void talk(ServerPlayer p, ToadEntity trader) {
        CompoundTag d = profile(p);
        discover(p,trader.blockPosition(),"toad");
        int quest = d.getInt("quest");
        if (quest == 0) {
            quest = 1 + d.getInt("completed") % 5;
            d.putInt("quest",quest);
            d.putInt("progress",0);
            d.putUUID("issuer",trader.getUUID());
            d.putString("world",dimension(p));
            d.putLong("origin",trader.blockPosition().asLong());
            d.putLong("deadline",p.level().getGameTime()+1200);
            store(p).setDirty();
            tell(p,"quest"+quest);
            return;
        }
        BlockPos origin = BlockPos.of(d.getLong("origin"));
        boolean sameWorld = dimension(p).equals(d.getString("world"));
        boolean done = switch (quest) {
            case 1 -> d.getInt("progress") >= 3 && trader.getUUID().equals(d.getUUID("issuer"));
            case 2 -> sameWorld && !trader.getUUID().equals(d.getUUID("issuer"))
                    && !origin.closerThan(trader.blockPosition(),64);
            case 3 -> hasPlant(p);
            case 4 -> d.getInt("progress") >= 30;
            case 5 -> d.getInt("progress") > 0;
            default -> false;
        };
        if (!done) { tell(p,"quest"+quest); return; }
        d.putInt("quest",0);
        increment(d,"completed",1);
        d.putInt("rep",Math.min(4,d.getInt("rep")+1));
        store(p).setDirty();
        MarioCoinData.addCoins(p,15,false);
        trader.playHiAnimation();
        tell(p,"reward",15,d.getInt("rep")*5);
    }

    private static boolean hasPlant(ServerPlayer p) {
        for (ItemStack stack : p.getHandSlots()) {
            if (stack.getItem() instanceof PottedPiranhaItem && p.getUUID().equals(PottedPiranhaItem.getOwnerUuid(stack))) return true;
        }
        return false;
    }

    public static void defeat(ServerPlayer p, GoombaEntity mob, boolean stomp, int height) {
        CompoundTag d = profile(p);
        d.putBoolean("seen_goomba", true);
        increment(d,"goombas",1);
        if (stomp) increment(d,"stomps",1);
        d.putInt("record",Math.max(height,d.getInt("record")));
        if (d.getInt("quest")==1 && dimension(p).equals(d.getString("world"))
                && p.serverLevel().getEntity(d.getUUID("issuer")) instanceof ToadEntity trader
                && trader.isAlive() && trader.distanceToSqr(mob)<=32*32) {
            increment(d,"progress",1);
            tell(p,"defense",Math.min(3,d.getInt("progress")));
        }
        store(p).setDirty();
    }

    public static void collect(ServerPlayer p, int count) {
        CompoundTag d = profile(p);
        increment(d,"coins",count);
        if (d.getInt("quest")==4) increment(d,"progress",count);
        store(p).setDirty();
    }

    public static void travel(ServerPlayer p, BlockPos a, BlockPos b) {
        discover(p,a,"pipe");
        discover(p,b,"pipe");
        CompoundTag d = profile(p);
        increment(d,"trips",1);
        if (d.getInt("quest")==5 && d.getInt("progress")==0 && p.level().getGameTime() <= d.getLong("deadline")
                && !a.closerThan(b,32)) {
            d.putInt("progress",1);
            tell(p,"finish");
        }
        store(p).setDirty();
    }

    public static void open(ServerPlayer p) {
        CompoundTag snapshot = profile(p).copy();
        snapshot.putString("dim",dimension(p));
        snapshot.putInt("life",MarioCoinData.getOneUpProgress(p));
        ItemStack phone = p.getMainHandItem().getItem() instanceof WalkPhoneItem ? p.getMainHandItem()
                : (p.getOffhandItem().getItem() instanceof WalkPhoneItem ? p.getOffhandItem()
                : WalkPhoneManager.findPlayerWalkPhone(p));
        String music = WalkPhoneItem.getTrackId(phone);
        if (music!=null) snapshot.putString("music",music);
        for (ItemStack stack : p.getHandSlots()) {
            if (stack.getItem() instanceof PottedPiranhaItem) {
                snapshot.putString("plant",PottedPiranhaItem.getEvolutionType(stack).getId());
                snapshot.putInt("food",PottedPiranhaItem.getStamina(stack));
                snapshot.putString("order",PlantOrders.mode(stack).key());
                snapshot.putInt("bond",PlantOrders.bond(stack));
            }
        }
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        buf.writeNbt(snapshot);
        NetworkManager.sendToPlayer(p,OPEN,buf);
    }
}
