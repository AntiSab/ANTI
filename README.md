# ANTI

A procedural architecture mod for Minecraft 1.21.1 and 1.21.11 on Fabric.

Generate houses, apartment buildings, and high-rises with customizable footprints, facades, roofs, and palettes. Preview buildings as holograms, fit them to the terrain, and export designs as WorldEdit schematics.

## Requirements

- Minecraft 1.21.1 and 1.21.11
- Java 21
- Fabric Loader 0.20.1 or later
- Fabric API for the exact Minecraft version

## License

All rights reserved. See [LICENSE.txt](LICENSE.txt).

## Build from source

Use JDK 25 to run Gradle. Run `./gradlew build -Pmc=1.21.1` or `./gradlew build -Pmc=1.21.11` (on Windows, use `gradlew.bat`). The mod targets Java 21 and output JARs are written to `build/libs`. The older version uses a source patch and requires Git.

## Free edition

This branch is based on the public AntiSab/ANTI repository (commit 9b396d6). These ports preserve the Free feature set. Cushions are omitted. Missing blocks use the closest available vanilla blocks. PRO features, including city generation, quarters and furnished apartment interiors, must not be added to Free.
