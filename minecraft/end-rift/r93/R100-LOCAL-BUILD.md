# Rebuild the R100 candidate
Prerequisites are the project's authorized R99 inputs and Java 25. This is a source overlay for the continuing Fabric project, not a reconstruction of other people's unpublished source code. The recipe and pollution mechanics are entirely fictional game systems.

Unzip or check out this project source. Supply a separate LAB root containing:
- `work/CopiMine-R99.jar` exact SHA-256 `9f15533ca8a6accd0ca89fc44e57b525e699f944d5a2f477acf9b16a7b0ce837`;
- `work/map74/client-api.jar` (the existing project's mapped Minecraft Java 26.4 API), matching `work/lab/libraries/`, `work/lab/api/` and `work/lab/versions/` for Fabric 0.20.1;
- JDK 25 under `jdk/jdk-…/`, or set JAVA_HOME. Use Python 3.11+.

Run `python build_r100.py "<LAB root>"` in the source checkout. It validates R99 before compiling and produces a reproducible `<LAB root>/work/CopiMine-R100.jar`; verify the checksum in the delivered receipt. Windows uses the native Java classpath separator and supports javac.exe; the reference build/byte comparison was executed on Linux. No secret, game/world upload, launcher modification or live deployment occurs. Separate tests and a synthetic graphical test fixture are documented under tests/air.
