# GWO PvP

Call of Duty style multiplayer PvP for **Guns Workshop Origins** (Minecraft 1.21.1, NeoForge).
Works with GWO Default pack, GWO Infinite Ammo (perks) and Modern HUD (plate panel above the health bar).

Commands (admin): `/gwopvp setting`, `/gwopvp start`, `/gwopvp stop`, `/gwopvp teamset`

The jar is built by GitHub Actions (artifact `gwopvp-jar`).
`src/stubs` only holds signatures of GWO / GWO Infinite Ammo classes for compiling; they are not packaged.

## Credits
Fonts (SIL Open Font License 1.1, licence texts in `assets/gwopvp/font/`): Montserrat, Roboto (condensed instances) and a Japanese subset of Noto Sans CJK JP, built with `tools/make_fonts.py`. GUI textures are painted by `tools/paint_textures.py`.
Sounds in `assets/gwopvp/sounds/` were provided by the project owner (timer, start_count, enemy_down_ally, enemy_down_self, ally_down, result, result_loss).
