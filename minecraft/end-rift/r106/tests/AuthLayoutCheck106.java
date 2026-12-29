package me.copimine.client.auth;

public class AuthLayoutCheck106 {
    public static void main(String[] args) {
        String layout = AuthPromptClient.detectLayout("FALLBACK");
        if (layout == null || layout.isBlank() || "FALLBACK".equals(layout)) {
            throw new AssertionError("Win32 JNA keyboard layout detection failed: " + layout);
        }
        System.out.println("AUTH_LAYOUT_JNA_106 PASS liveLayout=" + layout);
    }
}
