"""Run the complete R106 headless brewing test suite sequentially against CopiMine-R106.jar."""
import os, subprocess, sys
from pathlib import Path

root = Path(__file__).resolve().parents[2]
os.chdir(root)

steps = [
    ("Pipework106 (casings, flues, valves, spouts, air-gap)", [sys.executable, "r106/tests/matrix_headless.py", "pipework"]),
    ("BrewLabTrial (20-still merge, golem, press, blasts, aging)", [sys.executable, "r106/tests/run_brew_trial.py"]),
    ("Matrix: recipes (585 configs)", [sys.executable, "r106/tests/matrix_headless.py", "recipes"]),
    ("Matrix: capacity (55 fuels)", [sys.executable, "r106/tests/matrix_headless.py", "capacity"]),
    ("Matrix: cold (3 cold restarts)", [sys.executable, "r106/tests/matrix_headless.py", "cold"]),
    ("Matrix: valves", [sys.executable, "r106/tests/matrix_headless.py", "valves"]),
    ("Matrix: hopper", [sys.executable, "r106/tests/matrix_headless.py", "hopper"]),
    ("Matrix: fork", [sys.executable, "r106/tests/matrix_headless.py", "fork"]),
    ("Matrix: presscold", [sys.executable, "r106/tests/matrix_headless.py", "presscold"]),
    ("Matrix: nine", [sys.executable, "r106/tests/matrix_headless.py", "nine"]),
    ("Matrix: elixir", [sys.executable, "r106/tests/matrix_headless.py", "elixir"]),
    ("Matrix: race", [sys.executable, "r106/tests/matrix_headless.py", "race"]),
    ("Matrix: euphoria", [sys.executable, "r106/tests/matrix_headless.py", "euphoria"]),
    ("Cross-check all brewing logs against CopiMine-R106.jar", [sys.executable, "r106/tests/check_brew105.py"]),
]

for label, cmd in steps:
    print(f"=== {label} ===", flush=True)
    subprocess.run(cmd, check=True)

print("ALL_BREW_106 PASS", flush=True)
