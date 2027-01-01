"""Add R132 regressions to temporary copies of archived trials. Original checks still run."""
def extend(src):
    text = src.read_text('utf8')
    if src.name == 'R129SuiteTrial.java':
        # This test runs against the unchanged R130 web bridge bundled with R131.
        return text.replace('"R129".equals(obj.get("release")', '"R130".equals(obj.get("release")').replace('Expected release=R129', 'Expected release=R130')
    if src.name == 'R131SuiteTrial.java':
        marker = '        // 3. SEQUENCE'
        check = '''        var payment = new TriggerSpec("TRIGGER.r131_key");
        payment.mode = "ONCE";
        payment.logicOp = "ALL";
        payment.delayTicks = 5;
        var key = new ConditionSpec("HAS_ITEM", false, "", "minecraft:tripwire_hook", 1, 0, true);
        payment.conditions.add(key);
        payment.actions.add(new ActionSpec("FLAG_ADD", "", "paid132", 1, 0));
        engine.upsertTrigger(payment);
        var inv = player.getInventory();
        inv.setItem(0, new ItemStack(Items.TRIPWIRE_HOOK));
        engine.tickNow(srv);
        req(engine.runtimeStateOf(payment.areaKey).delayRemainTicks > 0, "expected delayed activation");
        inv.setItem(0, ItemStack.EMPTY);
        engine.tickNow(srv);
        req(engine.flags().getOrDefault("paid132", 0) == 0, "key disappeared before delay");
        payment.delayTicks = 0;
        payment.conditions.add(key);
        engine.upsertTrigger(payment);
        inv.setItem(0, new ItemStack(Items.TRIPWIRE_HOOK));
        engine.tickNow(srv);
        req(engine.flags().getOrDefault("paid132", 0) == 0 && inv.getItem(0).getCount()==1, "partial debit");
        inv.setItem(1, new ItemStack(Items.TRIPWIRE_HOOK));
        engine.tickNow(srv);
        req(engine.flags().getOrDefault("paid132", 0) == 1 && inv.getItem(0).isEmpty()
            && inv.getItem(1).isEmpty(), "two keys must pay exactly once");
        payment.logicOp = "ANY";
        payment.conditions.add(new ConditionSpec("PLAYER_ENTER", false, "", "", 1, 0, false));
        engine.upsertTrigger(payment);
        inv.setItem(0, new ItemStack(Items.TRIPWIRE_HOOK));
        engine.tickNow(srv);
        req(engine.flags().getOrDefault("paid132", 0)==2 && inv.getItem(0).getCount()==1, "optional key was consumed");
        System.out.println("R132_PAYMENT_PASS");
'''
    elif src.name == 'R130SuiteTrial.java':
        marker = '        // Voidtear active'
        check = '''        for (GameType type : List.of(GameType.CREATIVE, GameType.SPECTATOR)) {
            sp.setGameMode(type);
            req(GrimCompatBridge.shouldExemptCheck(server, sp, "Simulation"), "legal flight " + type);
            for (String check : List.of("Timer", "PacketOrderA", "BadPacketsA", "KillAura")) {
                req(!GrimCompatBridge.shouldExemptCheck(server, sp, check), "unrelated " + check);
            }
        }
        sp.setGameMode(GameType.SURVIVAL);
        GrimCompatBridge.grantBlinkGrace(sp.getUUID(), server.getTickCount()+10);
        req(GrimCompatBridge.shouldExemptCheck(server, sp,"Simulation"),"blink not recognized");
        GrimCompatBridge.clearPlayer(sp.getUUID());
        req(!GrimCompatBridge.shouldExemptCheck(server, sp,"Simulation"),"stale blink");
        System.out.println("R132_GRIM_SCOPE_PASS");
'''
    elif src.name == 'BrewLabTrial115.java':
        marker = '        var valve=t1.valvePos();'
        check = '''        var buffer = new BrewLabModule.Still(w,t1);
        buffer.pendingUnits=1;
        req(!buffer.isSleeping(),"pending yield discarded");
        buffer.pendingUnits=0; buffer.rackReady=1;
        req(!buffer.isSleeping(),"ready rack discarded");
        buffer.rackReady=0; buffer.ingredientKeys.add("sugar");
        req(buffer.hasBatchContents() && !buffer.isSleeping(),"paid ingredient discarded");
        System.out.println("R132_BATCH_PASS");
'''
    else:
        return text
    assert text.count(marker) == 1
    return text.replace(marker, check + marker)
