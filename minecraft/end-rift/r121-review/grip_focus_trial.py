"""Focused, loopback-only direct practice test. Real admin phase command, real signed peers.
Used for iteration; never substitute for the full natural event run."""
def apply(s,runner):
 needle='    stage=1;\n    s.getCommands().performPrefixedCommand(s.createCommandSourceStack(),"tick rate 90");'
 assert needle in s
 s=s.replace(needle,'''    for(int k=0;k<group.size();k++){var b=group.get(k);double a=k*Math.PI*2/9;double d=4+(k%3)*3;b.p.connection.teleport(2048.5+d*Math.cos(a),72,2048.5+d*Math.sin(a),0,0);}
    q.p.connection.teleport(2048.5,72,2062.5,0,0);
    s.getCommands().performPrefixedCommand(q.p.createCommandSourceStack(),"cmend phase 4");
    check(r.phase()==EventPhase.BOSS_ACTIVE||r.phase()==EventPhase.BOSS_CINEMATIC,"authorized practice IV command refused "+r.statusLine());
    stage=6;from=t;System.out.println("FOCUSED_ADMIN_IV roster="+r.state().roster.size()+" official="+r.state().official);
    s.getCommands().performPrefixedCommand(s.createCommandSourceStack(),"tick rate 260");''',1)
 needle='    if(actor!=null&&actor.phase()==3&&r.bossVulnerable(actor))vaultTicks++;'
 assert needle in s;s=s.replace(needle,needle+'if(vaultTicks>3300){done=true;System.out.println("FOCUSED_IV_STOP");s.halt(false);return;}',1)
 marker='assert rc == 0, f"Server exited with {rc}"'
 assert marker in runner
 runner=runner.replace(marker,marker+'''
assert "MAP_NATIVE FAIL" not in log and "FOCUSED_IV_STOP" in log and "FOCUSED_ADMIN_IV" in log
assert "IV_HAND_RELEASE nativeThrow=true" in log,"native hand release missing"
assert "IV_GRIP_WINDUP" in log,"native group windup missing"
g=re.findall(r"R105_GRIP_END targets=(\\d+) contact=(\\d+) thrown=(\\d+)",log)
assert ("4","4","4") in g,g
print("FOCUSED_IV_NATIVE PASS",g,trial);sys.exit(0)
''',1)
 return s,runner
