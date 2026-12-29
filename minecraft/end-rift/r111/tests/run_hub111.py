"""Run SignedAdminTrial107 regression against CopiMine-R111-26.4.jar."""
from pathlib import Path
src = Path(r"D:\Desktop\Copimine\event-2612\r110\tests\run_hub110.py").read_text(encoding="utf-8-sig")
src = src.replace("CopiMine-R110-26.4.jar", "CopiMine-R111-26.4.jar").replace("signed110Wire", "signed111Wire")
exec(compile(src, "run_hub111.py", "exec"), {"__file__": __file__})
