package me.copimine.client.auth;

import com.mojang.blaze3d.platform.InputConstants;
import me.copimine.fabric.auth.AuthWire;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;

/** Clean masked password dialog for servers using CopiMine AuthModule. */
public final class AuthPromptClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ClientPlayNetworking.registerGlobalReceiver(AuthWire.Prompt.ID, (payload, ctx) -> {
            Minecraft mc = ctx.client();
            mc.execute(() -> {
                if (!payload.open()) {
                    if (mc.gui.screen() instanceof LoginPromptScreen) {
                        mc.gui.setScreen(null);
                    }
                    return;
                }
                if (mc.gui.screen() instanceof LoginPromptScreen existing) {
                    existing.applyPrompt(payload);
                } else {
                    mc.gui.setScreen(new LoginPromptScreen(payload));
                }
            });
        });
    }

    private static final class LoginPromptScreen extends Screen {
        private boolean registration;
        private String errorMsg;
        private int secondsLeft;
        private EditBox passwordBox;
        private Button submitBtn;
        private boolean submitting;

        LoginPromptScreen(AuthWire.Prompt prompt) {
            super(Component.literal("Вход в аккаунт CopiMine"));
            this.registration = prompt.registration();
            this.errorMsg = prompt.message() == null ? "" : prompt.message();
            this.secondsLeft = prompt.secondsLeft();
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
            int boxW = 224;
            int left = (this.width - boxW) / 2;
            int top = (this.height - 148) / 2;

            this.passwordBox = new EditBox(this.font, left, top + 56, boxW, 20, Component.literal("Пароль"));
            this.passwordBox.setMaxLength(128);
            this.passwordBox.setHint(Component.literal("Введите пароль..."));
            this.passwordBox.addFormatter((s, firstChar) ->
                FormattedCharSequence.forward("\u2022".repeat(s.length()), Style.EMPTY));
            this.passwordBox.setFocused(true);
            this.addRenderableWidget(this.passwordBox);

            this.submitBtn = Button.builder(Component.literal("Войти"), b -> submit())
                .bounds((this.width - 120) / 2, top + 106, 120, 22)
                .build();
            this.addRenderableWidget(this.submitBtn);
            this.setInitialFocus(this.passwordBox);
        }

        private void submit() {
            if (this.submitting || this.passwordBox == null) return;
            String pw = this.passwordBox.getValue();
            if (pw == null || pw.isEmpty()) {
                this.errorMsg = "Введите пароль.";
                return;
            }
            this.submitting = true;
            this.errorMsg = "";
            if (this.submitBtn != null) this.submitBtn.active = false;
            ClientPlayNetworking.send(new AuthWire.LoginSubmit(pw));
        }

        @Override
        public boolean keyPressed(KeyEvent ev) {
            int code = ev.key();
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
        public void extractRenderState(GuiGraphicsExtractor g) {
            g.fill(0, 0, this.width, this.height, 0x9906090D);
            int pw = 264;
            int ph = 148;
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

            if (this.errorMsg != null && !this.errorMsg.isEmpty()) {
                g.centeredText(this.font, Component.literal(this.errorMsg), this.width / 2, y0 + 84, 0xFFFF6E6E);
            } else if (this.submitting) {
                g.centeredText(this.font, Component.literal("Проверка пароля..."), this.width / 2, y0 + 84, 0xFF9BEFA8);
            } else if (this.secondsLeft > 0) {
                g.centeredText(this.font, Component.literal("Осталось " + this.secondsLeft + " с · или /login в чате"), this.width / 2, y0 + 84, 0xFF8E99A6);
            }
            super.extractRenderState(g);
        }
    }
}
