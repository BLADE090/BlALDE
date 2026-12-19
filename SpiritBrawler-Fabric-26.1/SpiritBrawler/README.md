# Spirit Brawler (Fabric, Minecraft 26.1.x)

An original brawler moveset with particle VFX. Six moves, a spirit meter, cooldowns, action-bar HUD.

## Build
1. Install JDK 25.
2. In this folder run `./gradlew build` (Windows: `gradlew.bat build`).
3. The mod jar is `build/libs/brawler-1.0.0.jar` (not the `-sources` one).

## Install
Fabric Loader 0.19.2+, Fabric API for 26.1.x, and `brawler-1.0.0.jar` in your `mods` folder.

## Use
`/brawler kit` gives all six items. Right-click to cast. `/brawler refill` restores spirit and cooldowns.

| Item | Cost | Cooldown | Move |
|---|---|---|---|
| Renewal Flow | 40 | 10s | Heal, regen, cleanse, green helix |
| Rush Strike | 20 | 4s | Dash that hits everything on the path |
| Ground Breaker | 35 | 12s | Leap, dive, debris shockwave |
| Gale Fist | 25 | 5s | Ranged force wave (14 blocks) |
| Rebound Guard | 30 | 15s | Shove enemies, resistance + absorption barrier |
| Spirit Barrage | 45 | 13s | 10-hit flurry on nearest target, launcher finish |
