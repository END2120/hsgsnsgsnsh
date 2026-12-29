# GWO PvP

Call of Duty style multiplayer PvP for **Guns Workshop Origins** (Minecraft 1.21.1, NeoForge).
Works with GWO Default pack, GWO Infinite Ammo (perks) and Modern HUD (plate panel above the health bar).

Commands (admin): `/gwopvp setting`, `/gwopvp start`, `/gwopvp stop`, `/gwopvp teamset`, `/gwopvp bot ...`

## Markers (admin, creative tab "Tools & Utilities")
Right-click a block to place, only visible while the marker is held.
Spawn marker, objective marker, **bomb start marker** (where the bomb lies at the start of a Search and Destroy round;
without it the bomb is put 3 to 4.5 blocks from spawn A on the same floor), lobby spawn, arena area and arena respawn.

## Bots
Set the number of bots per team (0-6) and their difficulty (Easy / Normal / Hard / Veteran) at the end of
`/gwopvp setting`, or with commands:
- `/gwopvp bot add <a|b|both> [count] [easy|normal|hard|veteran]`
- `/gwopvp bot remove <a|b> [count]`, `/gwopvp bot remove all`
- `/gwopvp bot difficulty <a|b|both> <difficulty>`, `/gwopvp bot list`

Bots are server-side players (shown in the tab list) that shoot through GWO's own weapon handling, find their way with
block pathfinding, and play the objectives (plant / defuse / guard in Search and Destroy). Difficulty changes reaction
time, turn speed, aim error, head shots, burst control, sight range, aiming down sights and strafing.
In Free for All both groups play, everyone against everyone. Bots exist while PvP is on.

The jar is built by GitHub Actions (artifact `gwopvp-jar`).
`src/stubs` only holds signatures of GWO / GWO Infinite Ammo classes for compiling; they are not packaged.

## Credits
Fonts (SIL Open Font License 1.1, licence texts in `assets/gwopvp/font/`): Montserrat, Roboto (condensed instances), Saira, Teko and a Japanese subset of Noto Sans CJK JP, built with `tools/make_fonts.py`. GUI textures are painted by `tools/paint_textures.py`.
Sounds in `assets/gwopvp/sounds/` were provided by the project owner (timer, start_count, enemy_down_ally, enemy_down_self, ally_down, result, result_loss) and brought to the same loudness with `tools/level_sounds.py`.
