package me.copimine.fabric.election;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

/** Pure server-side contract tests for single-treasury math, limits, idempotency, impeachment, and mandate repeal. */
public final class CivicBridgeTest {
    private static void eq(Object expected, Object actual, String msg) {
        if (!java.util.Objects.equals(expected, actual)) {
            throw new AssertionError(msg + " expected=" + expected + " actual=" + actual);
        }
    }

    private static void ok(boolean cond, String msg) {
        if (!cond) throw new AssertionError(msg);
    }

    public static void main(String[] args) throws Exception {
        // 1. Shop tax integer floor math
        var s100 = CivicStateStore.shopSplit(100, 5);
        eq(5L, s100.get("toTreasury"), "shop 100 tax");
        eq(95L, s100.get("shopKeep"), "shop 100 keep");
        var s19 = CivicStateStore.shopSplit(19, 5);
        eq(0L, s19.get("toTreasury"), "shop 19 floor tax");
        eq(19L, s19.get("shopKeep"), "shop 19 keep");

        // 2. Daily withdrawal limit clamping
        eq(30L, CivicStateStore.dailyWithdrawalLimit(30, 15, 50, 200), "bal < min caps at balance");
        eq(50L, CivicStateStore.dailyWithdrawalLimit(200, 15, 50, 200), "200 -> floor 50");
        eq(120L, CivicStateStore.dailyWithdrawalLimit(800, 15, 50, 200), "800 -> 15% = 120");
        eq(200L, CivicStateStore.dailyWithdrawalLimit(2000, 15, 50, 200), "2000 -> cap 200");

        // 3. Event ticket split conservation (zero AR burned)
        var refund = CivicStateStore.eventTicketSplit(400, 300, false, 2);
        eq(false, refund.get("held"), "<3 participants refunds");
        eq(400L, refund.get("refunded"), "full refund");
        eq(0L, refund.get("toTreasury"), "no treasury cut on refund");

        var ev1000 = CivicStateStore.eventTicketSplit(1000, 300, false, 10);
        eq(300L, ev1000.get("toPrize"), "1000 prize");
        eq(50L, ev1000.get("toPresident"), "1000 pres");
        eq(650L, ev1000.get("toTreasury"), "1000 treasury");

        var ev1500 = CivicStateStore.eventTicketSplit(1500, 300, false, 10);
        eq(300L, ev1500.get("toPrize"), "1500 prize capped");
        eq(50L, ev1500.get("toPresident"), "1500 pres capped base");
        eq(1150L, ev1500.get("toTreasury"), "1500 treasury");

        var ev1500Uncap = CivicStateStore.eventTicketSplit(1500, 300, true, 10);
        eq(75L, ev1500Uncap.get("toPresident"), "1500 pres uncapped base");
        eq(1125L, ev1500Uncap.get("toTreasury"), "1500 treasury uncapped base");

        // 4. Persistent deposit/withdraw, idempotency, UTC rollover & auto-log threshold
        Path tmp = Files.createTempDirectory("cm-civic-test-");
        Path stateFile = tmp.resolve("civic-state.json");
        var store = new CivicStateStore(stateFile);

        var d1 = store.deposit("op-dep-1", 800, null, "shop", "manual", "seed", 1000L, "2026-12-26");
        eq(200, d1.status(), "deposit ok");
        var d1Dup = store.deposit("op-dep-1", 800, null, "shop", "manual", "seed", 1001L, "2026-12-26");
        eq(200, d1Dup.status(), "deposit idempotent");
        eq(800L, store.fundsView().get("treasury"), "no double deposit");
        var d1Conflict = store.deposit("op-dep-1", 999, null, "shop", "manual", "seed", 1002L, "2026-12-26");
        eq(409, d1Conflict.status(), "idempotency conflict");

        // Shop tax deposit via price
        var st = store.deposit("op-tax-1", 0, 100L, "stall", "shop_tax", "diamond", 1010L, "2026-12-26");
        eq(200, st.status(), "shop tax ok");
        eq(805L, store.fundsView().get("treasury"), "treasury after 5 AR shop tax");

        // Limit on 805 = floor(805*15/100) = 120
        var w1 = store.withdraw("op-w-1", 100, "builder", "order", "road", 1020L, "2026-12-26");
        eq(200, w1.status(), "withdraw 100 ok");
        var wOver = store.withdraw("op-w-2", 25, "builder", "order", "over", 1030L, "2026-12-26");
        eq(409, wOver.status(), "withdraw over daily limit rejected");
        eq("daily_limit_exceeded", wOver.code(), "daily limit error code");

        // Next UTC day resets used counter
        var wNext = store.withdraw("op-w-3", 25, "builder", "order", "nextday", 86_500_000L, "2026-12-27");
        eq(200, wNext.status(), "next UTC day resets dailyUsed");
        eq(680L, store.fundsView().get("treasury"), "treasury after 125 withdrawn");

        // Event settlement adds treasury + president cuts atomically
        var es = store.settleEvent("op-ev-1", "evt-1", 1000L, 6, "End race", 86_600_000L);
        eq(200, es.status(), "event settle ok");
        eq(1330L, store.fundsView().get("treasury"), "treasury + 650");
        eq(50L, store.fundsView().get("presidentTreasury"), "president + 50");

        // Reload persistence check
        var reloaded = new CivicStateStore(stateFile);
        eq(1330L, reloaded.fundsView().get("treasury"), "persisted treasury");
        eq(50L, reloaded.fundsView().get("presidentTreasury"), "persisted pres treasury");

        // 5. Impeachment petition -> voting -> vote -> expire removal -> cancel
        String pUuid = UUID.randomUUID().toString();
        String u1 = UUID.randomUUID().toString();
        String u2 = UUID.randomUUID().toString();
        // 5 active players * 40% = 2 signatures needed
        var i1 = reloaded.signImpeach(u1, "A", "Bad tax", "imp-1", true, "Pres", pUuid, 5, 10_000L);
        eq(200, i1.status(), "sig 1 ok");
        eq("PETITION", reloaded.impeachmentView().get("state"), "still petition");
        var iDup = reloaded.signImpeach(u1, "A", "Bad tax", "imp-2", true, "Pres", pUuid, 5, 10_001L);
        eq(409, iDup.status(), "dup sig rejected");
        var iSelf = reloaded.signImpeach(pUuid, "Pres", "Self", "imp-3", true, "Pres", pUuid, 5, 10_002L);
        eq(403, iSelf.status(), "self impeach forbidden");
        var i2 = reloaded.signImpeach(u2, "B", "Agree", "imp-4", true, "Pres", pUuid, 5, 10_003L);
        eq(200, i2.status(), "sig 2 ok");
        eq("VOTING", reloaded.impeachmentView().get("state"), "auto switch to voting");

        var iv1 = reloaded.voteImpeach(u1, "remove", "iv-1", 20_000L);
        eq(200, iv1.status(), "impeach vote 1 ok");
        var iv2 = reloaded.voteImpeach(u2, "remove", "iv-2", 20_001L);
        eq(200, iv2.status(), "impeach vote 2 ok");
        String u3 = UUID.randomUUID().toString();
        var iv3 = reloaded.voteImpeach(u3, "keep", "iv-3", 20_002L);
        eq(200, iv3.status(), "impeach vote 3 ok");
        ok(!reloaded.resolveExpiredImpeach(20_500L), "not expired yet");
        ok(reloaded.resolveExpiredImpeach(10_003L + 25L * 3_600_000L), "quorum 3/5 and yes 2>1 removes president");

        // 6. Config & billboards validation
        var cfg = new JsonObject();
        cfg.addProperty("daily_limit_min", 300);
        cfg.addProperty("daily_limit_max", 100);
        eq(400, reloaded.updateConfig(cfg).status(), "min > max rejected");

        var bbArr = new JsonArray();
        var bb = new JsonObject();
        bb.addProperty("id", "bb-1");
        bb.addProperty("label", "Spawn Screen");
        bb.addProperty("world", "overworld");
        bb.addProperty("facing", "north");
        bb.addProperty("x1", 0); bb.addProperty("y1", 64); bb.addProperty("z1", 0);
        bb.addProperty("x2", 3); bb.addProperty("y2", 66); bb.addProperty("z2", 0);
        bbArr.add(bb);
        eq(200, reloaded.replaceBillboards(bbArr).status(), "billboard save ok");
        eq(200, reloaded.deleteBillboard("bb-1").status(), "billboard delete ok");

        // 7. ElectionLedger repeal_mandate
        var ledger = new ElectionLedger();
        UUID mId = ledger.draft(1, "Test Law", "Detailed body for law repeal test.", 1000L);
        ok(mId != null, "draft created");
        ok(ledger.moderate(1, mId, true), "published");
        eq(1, ledger.view(1, "PUBLISHED").size(), "1 published");
        ok(ledger.repeal(1, mId), "repealed");
        eq(0, ledger.view(1, "PUBLISHED").size(), "0 published after repeal");
        eq(1, ledger.view(1, "REPEALED").size(), "1 repealed");

        Files.deleteIfExists(stateFile);
        Files.deleteIfExists(tmp);
        System.out.println("CIVIC_BRIDGE_TEST PASS");
    }
}
