# Изменения ANTI Free

## 1.0.0+1.21.1 / 1.0.0+1.21.11

- Fabric builds targeting Java 21.
- Adapted commands, networking, textures, GUI, holograms and optional placement APIs.
- Missing blocks use visually similar vanilla replacements. Cushions are omitted.

## 1.0.0+26.4

- Исправлен сбой создания мира: аргументы и подсказки `/anti` переведены на сериализуемый API Minecraft 26.4.
- Основа — открытый AntiSab/ANTI, коммит `9b396d63a14e9c4652571dce6dacea52707b34ca` для Minecraft 26.3.
- Из сравнения ANTIs `Axalotl-26.3` и `Axalotl-26.4` перенесена совместимость GUI, текстур предпросмотра, HUD, голограмм и команд с Minecraft 26.4.
- Обновлены Fabric API, Loom и WorldEdit API для сборки под 26.4.
- Функции PRO не переносились. Генератор города отсутствует, поэтому изменение `CityChunkGenerator.buildTerrain` из Axalotl не требуется.
