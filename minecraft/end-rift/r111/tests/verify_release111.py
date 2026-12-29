"""Run all 14 CopiMine JVM contracts on CopiMine-R111-26.4.jar."""
from pathlib import Path
src = Path(r"D:\Desktop\Copimine\event-2612\r110\tests\verify_release110.py").read_text(encoding="utf-8-sig")
src = src.replace("CopiMine-R110-26.4.jar", "CopiMine-R111-26.4.jar").replace("verify110qa", "verify111qa").replace("VERIFY_RELEASE_110", "VERIFY_RELEASE_111")
exec(compile(src, "verify_release111.py", "exec"), {"__file__": __file__})
