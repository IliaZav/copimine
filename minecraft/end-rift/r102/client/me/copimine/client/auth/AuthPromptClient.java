package me.copimine.client.auth;

import com.mojang.blaze3d.platform.InputConstants;
import java.awt.Toolkit;
import java.util.Locale;
import me.copimine.fabric.auth.AuthWire;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;

/** Clean masked password dialog for servers using CopiMine AuthModule, with live RU/EN layout and Caps Lock status. */
public final class AuthPromptClient implements ClientModInitializer {
    private static final int GLFW_KEY_A = 65;
    private static final int GLFW_MOD_CAPS_LOCK = 0x0010;
    // Keep only the server challenge. Never persist an EditBox or copy its contents across reloads.
    private static net.minecraft.client.multiplayer.ClientPacketListener owner;
    private static AuthWire.Prompt pending;
    private static void clear(Minecraft mc) {
        owner=null; pending=null;
        if(mc.gui.screen() instanceof LoginPromptScreen)mc.gui.setScreen(null);
    }
    private static void present(Minecraft mc){
        if(pending==null||owner==null||mc.getConnection()!=owner||mc.level==null||mc.player==null
                ||mc.gui.overlay()!=null||mc.gui.screen()!=null||!ClientPlayNetworking.canSend(AuthWire.LoginSubmit.ID))return;
        mc.gui.setScreen(new LoginPromptScreen(pending));
    }
    @Override
    public void onInitializeClient() {
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register((handler,mc)->{
            if(owner==handler)clear(mc);
        });
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(AuthPromptClient::present);
        ClientPlayNetworking.registerGlobalReceiver(AuthWire.Prompt.ID, (payload, ctx) -> {
            Minecraft mc=ctx.client();
            var source=ctx.player().connection;
            mc.execute(()->{
                if(mc.getConnection()!=source)return;
                if(!payload.open()){clear(mc);return;}
                if(owner!=source){clear(mc);owner=source;}
                pending=payload;
                if(mc.gui.screen() instanceof LoginPromptScreen existing)existing.applyPrompt(payload);
                else present(mc);
            });
        });
    }

    private static String detectLayout(String fallback) {
        try {
            Class<?> glfw = Class.forName("org.lwjgl.glfw.GLFW");
            Object res = glfw.getMethod("glfwGetKeyName", int.class, int.class).invoke(null, GLFW_KEY_A, 0);
            String keyA = res instanceof String s ? s : null;
            if (keyA != null && !keyA.isEmpty()) {
                char c = keyA.charAt(0);
                if ((c >= '\u0400' && c <= '\u04FF') || c == '\u0451' || c == '\u0401') {
                    return "RU";
                }
                if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')) {
                    return "EN";
                }
            }
        } catch (Throwable ignored) {
        }
        try {
            var ic = java.awt.im.InputContext.getInstance();
            Locale loc = ic == null ? null : ic.getLocale();
            if (loc != null && !loc.getLanguage().isEmpty()) {
                String lang = loc.getLanguage().toUpperCase(Locale.ROOT);
                return lang.length() > 3 ? lang.substring(0, 2) : lang;
            }
        } catch (Throwable ignored) {
        }
        return fallback;
    }

    private static Boolean queryOsCapsLock() {
        try {
            return Toolkit.getDefaultToolkit().getLockingKeyState(java.awt.event.KeyEvent.VK_CAPS_LOCK);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static final class LoginPromptScreen extends Screen {
        private boolean registration;
        private String errorMsg;
        private int secondsLeft;
        private EditBox passwordBox;
        private Button submitBtn;
        private boolean submitting;
        private String layoutCode = "EN";
        private boolean capsLockOn;
        private int pollTick;

        LoginPromptScreen(AuthWire.Prompt prompt) {
            super(Component.literal("Вход в аккаунт CopiMine"));
            this.registration = prompt.registration();
            this.errorMsg = prompt.message() == null ? "" : prompt.message();
            this.secondsLeft = prompt.secondsLeft();
            refreshInputIndicators();
        }

        private void refreshInputIndicators() {
            this.layoutCode = detectLayout(this.layoutCode);
            Boolean osCaps = queryOsCapsLock();
            if (osCaps != null) {
                this.capsLockOn = osCaps;
            }
        }

        void applyPrompt(AuthWire.Prompt prompt) {
            this.registration = prompt.registration();
            this.secondsLeft = prompt.secondsLeft();
            if (prompt.message() != null && !prompt.message().isEmpty()) {
                this.errorMsg = prompt.message();
                this.submitting = false;
                if (this.submitBtn != null) this.submitBtn.active = true;
                if (this.passwordBox != null) {
                    this.passwordBox.setValue("");
                    this.passwordBox.setFocused(true);
                }
            }
        }

        @Override
        public boolean isPauseScreen() {
            return false;
        }

        @Override
        protected void init() {
            int boxW = 236;
            int ph = 166;
            int left = (this.width - boxW) / 2;
            int top = (this.height - ph) / 2;

            this.passwordBox = new EditBox(this.font, left, top + 56, boxW, 20, Component.literal("Пароль"));
            this.passwordBox.setMaxLength(128);
            this.passwordBox.setHint(Component.literal("Введите пароль..."));
            this.passwordBox.addFormatter((s, firstChar) ->
                FormattedCharSequence.forward("\u2022".repeat(s.length()), Style.EMPTY));
            this.passwordBox.setFocused(true);
            this.addRenderableWidget(this.passwordBox);

            this.submitBtn = Button.builder(Component.literal("Войти"), b -> submit())
                .bounds((this.width - 128) / 2, top + 124, 128, 22)
                .build();
            this.addRenderableWidget(this.submitBtn);
            this.setInitialFocus(this.passwordBox);
            refreshInputIndicators();
        }

        @Override
        public void tick() {
            super.tick();
            if ((++this.pollTick & 3) == 0) {
                refreshInputIndicators();
            }
        }

        private void submit() {
            if (this.submitting || this.passwordBox == null || pending==null || owner==null
                    || Minecraft.getInstance().getConnection()!=owner || !ClientPlayNetworking.canSend(AuthWire.LoginSubmit.ID)) return;
            String pw = this.passwordBox.getValue();
            if (pw == null || pw.isEmpty()) {
                this.errorMsg = "Введите пароль.";
                return;
            }
            this.submitting = true;
            this.errorMsg = "";
            if (this.submitBtn != null) this.submitBtn.active = false;
            ClientPlayNetworking.send(new AuthWire.LoginSubmit(pw));
            this.passwordBox.setValue("");
        }

        @Override
        public boolean keyPressed(KeyEvent ev) {
            int code = ev.key();
            int mods = ev.modifiers();
            if ((mods & GLFW_MOD_CAPS_LOCK) != 0) {
                this.capsLockOn = true;
            } else if (code == InputConstants.KEY_CAPSLOCK) {
                Boolean osCaps = queryOsCapsLock();
                this.capsLockOn = osCaps != null ? osCaps : !this.capsLockOn;
            } else {
                Boolean osCaps = queryOsCapsLock();
                this.capsLockOn = osCaps != null ? osCaps : false;
            }
            this.layoutCode = detectLayout(this.layoutCode);

            if (code == InputConstants.KEY_RETURN || code == InputConstants.KEY_NUMPADENTER) {
                submit();
                return true;
            }
            if (code == InputConstants.KEY_ESCAPE) {
                this.onClose();
                return true;
            }
            return super.keyPressed(ev);
        }

        @Override
        public boolean charTyped(CharacterEvent ev) {
            int cp = ev.codepoint();
            if ((cp >= 0x0400 && cp <= 0x04FF) || cp == 0x0451 || cp == 0x0401) {
                this.layoutCode = "RU";
            } else if ((cp >= 'a' && cp <= 'z') || (cp >= 'A' && cp <= 'Z')) {
                this.layoutCode = "EN";
            }
            return super.charTyped(ev);
        }

        @Override
        public void extractRenderState(GuiGraphicsExtractor g) {
            g.fill(0, 0, this.width, this.height, 0x9906090D);
            int pw = 276;
            int ph = 166;
            int x0 = (this.width - pw) / 2;
            int y0 = (this.height - ph) / 2;
            g.fill(x0 - 2, y0 - 2, x0 + pw + 2, y0 + ph + 2, 0xFF0A0D12);
            g.fill(x0, y0, x0 + pw, y0 + ph, 0xF0151921);
            g.fill(x0, y0, x0 + pw, y0 + 2, 0xFF3FD16D);

            g.centeredText(this.font, Component.literal("CopiMine · Вход в аккаунт"), this.width / 2, y0 + 16, 0xFFFFFFFF);
            String hint = this.registration
                ? "Введите пароль или /register в чате"
                : "Введите пароль, чтобы играть";
            g.centeredText(this.font, Component.literal(hint), this.width / 2, y0 + 34, 0xFFB8C2CC);

            // Live keyboard layout badge + Caps Lock warning directly beneath the password field
            int rowY = y0 + 82;
            int boxLeft = (this.width - 236) / 2;
            String langLabel = "Язык: " + this.layoutCode;
            int langW = this.font.width(langLabel) + 12;
            int langBg = "RU".equals(this.layoutCode) ? 0xFF283548 : 0xFF213328;
            int langCol = "RU".equals(this.layoutCode) ? 0xFF8CCBFF : 0xFF9BEFA8;
            g.fill(boxLeft, rowY, boxLeft + langW, rowY + 14, langBg);
            g.text(this.font, Component.literal(langLabel), boxLeft + 6, rowY + 3, langCol, false);

            if (this.capsLockOn) {
                String capsLabel = "CAPS LOCK ВКЛЮЧЁН";
                int capsW = this.font.width(capsLabel) + 12;
                int capsX = boxLeft + 236 - capsW;
                g.fill(capsX, rowY, capsX + capsW, rowY + 14, 0xFF4A251B);
                g.text(this.font, Component.literal(capsLabel), capsX + 6, rowY + 3, 0xFFFFB25E, false);
            }

            if (this.errorMsg != null && !this.errorMsg.isEmpty()) {
                g.centeredText(this.font, Component.literal(this.errorMsg), this.width / 2, y0 + 104, 0xFFFF6E6E);
            } else if (this.submitting) {
                g.centeredText(this.font, Component.literal("Проверка пароля..."), this.width / 2, y0 + 104, 0xFF9BEFA8);
            } else if (this.secondsLeft > 0) {
                g.centeredText(this.font, Component.literal("Осталось " + this.secondsLeft + " с · или /login в чате"), this.width / 2, y0 + 104, 0xFF8E99A6);
            }
            super.extractRenderState(g);
        }
    }
}
