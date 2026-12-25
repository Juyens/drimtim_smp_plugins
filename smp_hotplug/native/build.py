"""Compiles the native library for every platform into the plugin's resources.

Run it from this folder with: uv run --no-project --with ziglang python build.py
It needs JAVA_HOME pointing to a JDK 25.
"""

import os
import subprocess
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
OUTPUT = HERE.parent / "src" / "main" / "resources" / "native"
TARGETS = {
    "windows-x86_64/hotplug.dll": "x86_64-windows-gnu",
    "linux-x86_64/libhotplug.so": "x86_64-linux-gnu.2.17",
    "linux-aarch64/libhotplug.so": "aarch64-linux-gnu.2.17",
}


def main() -> None:
    include = Path(os.environ["JAVA_HOME"]) / "include"
    for name, target in TARGETS.items():
        output = OUTPUT / name
        output.parent.mkdir(parents=True, exist_ok=True)
        platform = include / "win32" if "windows" in target else HERE / "linux"
        command = [sys.executable, "-m", "ziglang", "c++", "-target", target, "-std=c++20", "-O2", "-s", "-shared"]
        command += ["-fno-exceptions", "-fvisibility=hidden", "-I", platform, "-I", include]
        subprocess.run([*command, HERE / "hotplug.cpp", "-o", output], check=True)
        print(f"{name}: {output.stat().st_size} bytes")
    for extra in [*OUTPUT.rglob("*.pdb"), *OUTPUT.rglob("*.lib")]:
        extra.unlink()


if __name__ == "__main__":
    main()
