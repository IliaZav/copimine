package me.copimine.fabric.platform;

import java.net.URI;
import java.util.Comparator;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.phys.Vec3;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import static me.copimine.fabric.platform.PlayerHubWire.*;

public final class PlayerHubClient implements ClientModInitializer {
    private static final URI MAP = URI.create("https://copimine.ru/#map");
    private static final Component HUB = Component.literal("Меню CopiMine");
    private static PauseScreen pending;
    private static long pendingSince;
    private static LocalPlayer seatedPlayer;
    private static Vec3 seatOrigin;

    public static boolean holdLocalSeat(LocalPlayer p) {
        if(p!=seatedPlayer || seatOrigin==null)return false;
        if(!p.isAlive() || p.isSpectator() || p.isPassenger() || p.isShiftKeyDown() || p.isSleeping()
                || p.isFallFlying() || p.isInWater() || p.position().distanceToSqr(seatOrigin)>.23*.23){
            seatedPlayer=null; seatOrigin=null;
            return false;
        }
        return true;
    }

    private static void clearClient() { pending=null; pendingSince=0; seatedPlayer=null; seatOrigin=null; }

    @Override public void onInitializeClient() {
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> clearClient());
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> clearClient());
        ClientPlayNetworking.registerGlobalReceiver(SeatState.ID,(frame,ctx)->ctx.client().execute(()->{
            LocalPlayer player=ctx.client().player;
            if(frame.seated()&&player!=null&&player.isAlive()&&!player.isSpectator()){
                seatedPlayer=player;seatOrigin=player.position();player.setPose(Pose.SITTING);
            }else{
                seatedPlayer=null;seatOrigin=null;
                if(player!=null&&player.getPose()==Pose.SITTING)player.setPose(Pose.STANDING);
            }
        }));
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (!(screen instanceof PauseScreen pause) || !pause.showsPauseMenu() || client.player == null
                    || !ClientPlayNetworking.canSend(Request.ID)) return;
            var widgets = Screens.getWidgets(screen);
            if (widgets.stream().anyMatch(w -> w.getMessage().equals(HUB))) return;
            int base = widgets.stream().map(AbstractWidget::getBottom).max(Comparator.naturalOrder()).orElse(0);
            boolean below = base + 26 < height;
            int buttonWidth = below ? Math.min(width - 12, 204) : 102;
            Button b = Button.builder(HUB, btn -> {
                if (pending == pause && System.nanoTime() - pendingSince < 750_000_000L) return;
                pending = pause;
                pendingSince = System.nanoTime();
                ClientPlayNetworking.send(new Request(OPEN, Operation.OPEN));
            }).bounds(below ? (width-buttonWidth)/2 : 5, below ? base + 6 : 5, buttonWidth, 20).build();
            b.setTooltip(Tooltip.create(Component.literal("Спавн, отдых, карта и Разлом")));
            widgets.add(b);
        });
        ClientPlayNetworking.registerGlobalReceiver(State.ID, (frame, context) -> context.client().execute(() -> {
            Minecraft client = context.client();
            if (client.gui.screen() instanceof HubScreen menu) menu.update(frame);
            else if (frame.notice() == Notice.READY && pending != null && client.gui.screen() == pending
                    && System.nanoTime() - pendingSince < 6_000_000_000L) {
                PauseScreen from = pending;
                pending = null;
                client.gui.setScreen(new HubScreen(from, frame));
            }
        }));
    }

    static final class HubScreen extends Screen {
        private final Screen parent;
        private State state;
        private boolean awaiting;
        private long sent;
        private Button spawn, sit, echo;
        private int x, y, w, h;

        HubScreen(Screen parent, State state) { super(HUB); this.parent = parent; this.state = state; }

        @Override protected void init() {
            w = Math.min(256, width - 12); h = height >= 220 ? 185 : 152;
            x = (width-w)/2; y = Math.max(2,(height-h)/2);
            int body = x + 12, bw = (w-30)/2;
            int a = y+42, d = h >= 185 ? 26 : 23;
            spawn = button("На спавн", body, a, bw, this::confirmSpawn);
            sit = button("Присесть", body+bw+6, a, bw, b -> send(state.has(STAND) ? Operation.STAND : Operation.SIT));
            echo = button("Вернуться к Эху", body, a+d, w-24, b -> send(Operation.ECHO));
            button("Карта миров  ↗", body, a+2*d, bw, ConfirmLinkScreen.confirmLink(this, MAP));
            button("Назад", body+bw+6, a+2*d, bw, b -> onClose());
            active();
            if (spawn.active || sit.active || echo.active) setInitialFocus(spawn.active ? spawn : sit.active ? sit : echo);
        }

        private Button button(String text,int bx,int by,int bw,Button.OnPress press) {
            return addRenderableWidget(Button.builder(Component.literal(text),press).bounds(bx,by,bw,20).build());
        }

        private void confirmSpawn(Button ignored) {
            var client = Minecraft.getInstance();
            client.gui.setScreen(new ConfirmScreen(ok -> {
                client.gui.setScreen(this);
                if (ok) send(Operation.SPAWN);
            }, Component.literal("Вернуться на спавн?"), Component.literal("Вы переместитесь к общей точке появления."),
              Component.literal("На спавн"), Component.literal("Отмена")));
        }

        private void send(Operation operation) {
            if (awaiting || !ClientPlayNetworking.canSend(Request.ID)) return;
            awaiting = true;
            sent = System.nanoTime();
            active();
            ClientPlayNetworking.send(new Request(state.session(), operation));
        }

        private void update(State frame) {
            state = frame; awaiting = false;
            if (frame.notice() == Notice.SPAWNED || frame.notice() == Notice.SAT || frame.notice() == Notice.STOOD || frame.notice() == Notice.ECHO_STAGED) {
                Minecraft.getInstance().gui.setScreen(null);
                return;
            }
            active();
        }

        private void active() {
            if (spawn == null) return;
            spawn.active = !awaiting && state.has(SPAWN);
            sit.active = !awaiting && (state.has(STAND) || state.has(SIT));
            echo.active = !awaiting && state.has(ECHO);
            sit.setMessage(Component.literal(state.has(STAND) ? "Встать" : "Присесть"));
            spawn.setTooltip(spawn.active ? null : Tooltip.create(Component.literal("Спавн недоступен в бою, на транспорте или наблюдателю.")));
            echo.setTooltip(Tooltip.create(Component.literal(echo.active ? "Продолжить встречу с личным Эхом в Разломе." : "Только для владельца незаконченного Эха в VII волне.")));
        }

        @Override public void tick() {
            if (awaiting && System.nanoTime() - sent >= 2_500_000_000L && ClientPlayNetworking.canSend(Request.ID)) {
                sent = System.nanoTime();
                ClientPlayNetworking.send(new Request(OPEN, Operation.OPEN));
            }
        }

        @Override public void onClose() { Minecraft.getInstance().gui.setScreen(parent); }
        @Override public boolean isPauseScreen() { return false; }

        @Override public void extractRenderState(GuiGraphicsExtractor g) {
            g.fill(x+2, y+3, x+w+2, y+h+3, 0xbb0d100e);
            g.fill(x, y, x+w, y+h, 0xff4b5148);
            g.fill(x+1, y+1, x+w-1, y+h-1, 0xff242a26);
            g.fill(x+1, y+1, x+w-1, y+3, 0xffa88658);
            g.text(font,"COPIMINE", x+12, y+11, 0xffe6d0a6, false);
            g.text(font,"Быстрые действия", x+12,y+25,0xffd5dbca,false);
            int detail = y+h - (h >= 185 ? 49 : 34);
            g.fill(x+12,detail-6,x+w-12,detail-5,0xff4a5045);
            String line = awaiting ? "Ожидаем сервер…" : switch (state.notice()) {
                case UNAVAILABLE -> "Действие сейчас недоступно.";
                case UPDATED -> "Меню обновлено. Выберите действие ещё раз.";
                default -> state.has(ACTIVE_RIFT) ? "Идёт бой. Спавн и отдых недоступны." : "Банк, лавка и выборы открываются на месте.";
            };
            g.textWithWordWrap(font,Component.literal(line),x+12,detail,w-24,0xffbec6b6);
            if(h>=185)g.text(font, state.has(MAP_LIVE) ? "BlueMap доступен на сайте" : "Карта сайта: опубликованные снимки",x+12,y+h-17,0xffa3ae9a,false);
            super.extractRenderState(g);
        }
    }
}
