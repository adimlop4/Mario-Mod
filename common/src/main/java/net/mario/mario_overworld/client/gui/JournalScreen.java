package net.mario.mario_overworld.client.gui;

import dev.architectury.networking.NetworkManager;
import io.netty.buffer.Unpooled;
import net.mario.mario_overworld.adventure.Journal;
import net.mario.mario_overworld.adventure.PlantOrders;
import net.mario.mario_overworld.client.soundbox.WalkPhoneAudioManager;
import net.mario.mario_overworld.registry.ModItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import java.util.ArrayList;
import java.util.List;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

@Environment(EnvType.CLIENT)
public final class JournalScreen extends Screen {
    private final CompoundTag data;
    private static final String[] TABS = {"missions","map","bestiary","companion","stats","music"};
    private int tab, x, y, scroll;
    private final List<net.minecraft.util.FormattedCharSequence> lines = new ArrayList<>();
    private boolean confirming;

    public static void initClient() {
        NetworkManager.registerReceiver(NetworkManager.Side.S2C,Journal.OPEN,(buf,ctx) -> {
            CompoundTag tag = buf.readNbt();
            ctx.queue(() -> {
                Minecraft mc = Minecraft.getInstance();
                if (tag != null && mc.player != null)
                    mc.setScreen(new JournalScreen(tag,mc.screen instanceof JournalScreen old ? old.tab : 0));
            });
        });
    }

    private JournalScreen(CompoundTag data, int tab) {
        super(Component.literal("WalkPhone"));
        this.data = data;
        this.tab = tab;
    }

    private static Component tr(String id, Object... args) {
        return Component.translatable("journal.mario_overworld."+id,args);
    }

    private void send(int action) {
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        buf.writeVarInt(action);
        NetworkManager.sendToServer(Journal.ACTION,buf);
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override protected void init() {
        clearWidgets();
        lines.clear();
        scroll = 0;
        x = (width-302)/2;
        y = (height-198)/2;
        for (int i=0;i<TABS.length;i++) {
            int index=i;
            var button = addRenderableWidget(Button.builder(tr(TABS[i]),b -> {
                tab=index;
                confirming=false;
                init();
            }).bounds(x+7,y+36+i*25,89,21).build());
            button.active = i!=tab;
        }
        addRenderableWidget(Button.builder(Component.literal("×"),b -> onClose()).bounds(x+276,y+5,20,18).build());
        int q=data.getInt("quest");
        switch(tab) {
            case 0 -> {
                if (q == 5 && data.getInt("progress") == 0) line(tr("timer", remainingSeconds()));
                line(tr("rep",data.getInt("rep")*5));
                line(tr("quest"+q));
                if (q!=0) {
                    int goal = q==1 ? 3 : q==4 ? 30 : 1;
                    if (q!=2 && q!=3) line(tr("count",Math.min(goal,data.getInt("progress")),goal));
                    BlockPos origin = BlockPos.of(data.getLong("origin"));
                    line(tr("origin",origin.toShortString()));
                    if (data.getString("world").equals(data.getString("dim")))
                        line(tr("distance",(int)Math.sqrt(origin.distSqr(minecraft.player.blockPosition()))));
                    action(confirming?"confirm":"cancel",() -> {
                        if (confirming) send(2);
                        else { confirming=true; init(); }
                    });
                }
            }
            case 1 -> {
                line(tr("mapinfo"));
                for (String kind : List.of("toad","pipe")) {
                    for(int i=0;i<6;i++) {
                        String value = data.getString(kind+i);
                        if (value.isEmpty()) continue;
                        String key = kind + i + "Pos";
                        if (data.contains(key) && value.startsWith(data.getString("dim") + "|")) {
                            BlockPos pos = BlockPos.of(data.getLong(key));
                            int distance = (int)Math.round(Math.sqrt(pos.distSqr(minecraft.player.blockPosition())));
                            line(tr(kind, pos.toShortString() + " · " + distance + " m"));
                        } else line(tr(kind,value.replace("minecraft:","").replace("|"," · ")));
                    }
                }
            }
            case 2 -> {
                for (String mob : List.of("goomba","koopa","boo","piranha_plant","toad"))
                    line(data.getBoolean("seen_"+mob) ? tr(mob+"_hint") : Component.literal("???"));
            }
            case 3 -> {
                if (data.contains("plant")) {
                    line(Component.translatable("evolution.mario_overworld.piranha_plant." + data.getString("plant")));
                    line(PlantOrders.read(data.getString("order")).label());
                    line(tr("stamina",data.getInt("food")));
                    line(Component.translatable("plant.mario_overworld.bond",data.getInt("bond")));
                    action("next",() -> send(1));
                }
                line(tr("orders"));
            }
            case 4 -> {
                for(String key:List.of("completed","coins","life","goombas","stomps","record","trips"))
                    line(tr(key,data.getInt(key)));
            }
            case 5 -> {
                var track = WalkPhoneAudioManager.getCurrentTrack();
                line(tr("playing",track==null ? "—" : track.getLocalizedTitle()));
                line(tr("cassette",data.contains("music")?data.getString("music"):"—"));
                line(tr("audio"));
                action("sound",() -> minecraft.setScreen(new net.minecraft.client.gui.screens.SoundOptionsScreen(this,minecraft.options)));
            }
        }
    }

    private long remainingSeconds() {
        return Math.max(0L, (data.getLong("deadline") - minecraft.level.getGameTime() + 19L) / 20L);
    }

    @Override public void tick() {
        if (tab == 0 && data.getInt("quest") == 5 && data.getInt("progress") == 0 && minecraft.level != null) {
            lines.set(0, tr("timer", remainingSeconds()).getVisualOrderText());
        }
    }

    private void action(String id, Runnable run) {
        addRenderableWidget(Button.builder(tr(id),b -> run.run()).bounds(x+109,y+166,179,20).build());
    }

    private void line(Component text) {
        if (!lines.isEmpty()) lines.add(Component.empty().getVisualOrderText());
        lines.addAll(font.split(text,172));
    }

    private int visibleRows() { return tab == 4 ? 13 : 11; }

    @Override public boolean mouseScrolled(double mx,double my,double delta) {
        scroll = Math.max(0,Math.min(lines.size()-visibleRows(),scroll+(delta<0?2:-2)));
        return true;
    }

    @Override public void render(GuiGraphics g,int mx,int my,float partial) {
        renderBackground(g);
        g.fill(x-2,y-2,x+304,y+200,0xFFFFCF48);
        g.fill(x,y,x+302,y+198,0xFF151B32);
        g.fillGradient(x,y,x+302,y+28,0xFFE83730,0xFFB91B28);
        g.renderItem(new ItemStack(ModItems.WALKPHONE.get()),x+7,y+6);
        g.drawString(font,title,x+29,y+10,0xFFFFFFFF);
        g.drawCenteredString(font,tr(TABS[tab]),x+198,y+10,0xFFFFE79C);
        g.fill(x+102,y+34,x+295,y+191,0xFF252F4E);
        for(int i=0;i<visibleRows() && i+scroll<lines.size();i++)
            g.drawString(font,lines.get(i+scroll),x+110,y+42+11*i,i+scroll==0?0xFFFFDD68:0xFFF4F6FF,false);
        if(lines.size()>visibleRows()) {
            int top=y+41+scroll*100/(lines.size()-visibleRows());
            g.fill(x+289,y+41,x+291,y+161,0xFF101827);
            g.fill(x+289,top,x+291,top+20,0xFFFFCF48);
        }
        super.render(g,mx,my,partial);
    }
}
