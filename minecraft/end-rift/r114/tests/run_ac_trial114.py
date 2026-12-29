"""Run headless Fabric 26.4 AntiCheat R113 Regression Trial on CopiMine-R114-26.4.jar."""
from pathlib import Path
src = Path(r"D:\Desktop\Copimine\event-2612\r113\tests\run_ac_trial113.py").read_text(encoding="utf-8")
code = src.replace("CopiMine-R113-26.4.jar", "CopiMine-R114-26.4.jar").replace("ac-r113-srv", "ac-r114-srv").replace("ac-r113-qa-classes", "ac-r114-qa-classes").replace("ac-r113-only.jar", "ac-r114-only.jar")
exec(compile(code, "run_ac_trial114.py", "exec"), {"__file__": __file__})
