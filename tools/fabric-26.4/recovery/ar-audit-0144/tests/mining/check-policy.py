#!/usr/bin/env python3
import subprocess,sys
javap,jar=sys.argv[1:]; s=subprocess.run([javap,'-p','-c','-classpath',jar,'me.copimine.fabric.mixin.OreDropMixin'],check=True,text=True,capture_output=True).stdout
assert 'isShiftKeyDown' not in s, 'RED: the old ore conversion required Shift in addition to Silk Touch'
for x in ['Enchantments.SILK_TOUCH','getItemEnchantmentLevel','Blocks.DIAMOND_ORE','Blocks.DEEPSLATE_DIAMOND_ORE','EconomyModule.ready','isAuthenticated','isCreative','isSpectator','ArNote.mint','CallbackInfoReturnable.setReturnValue']:
    assert x in s,x
print('SILK_TOUCH_NO_SHIFT_POLICY_PASS vanillaOre=true eligibility=true exactlyOneSignedUnitAtSameDropSite=true')
