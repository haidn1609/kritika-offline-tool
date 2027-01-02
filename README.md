# Kritika Offline Mod Tool

Mod tool for the **jifeng** Kritika offline package.

## Download
Download **[ModTool.exe](https://raw.githubusercontent.com/haidn1609/kritika-offline-tool/main/tool/ModTool.exe)** (Windows 10/11) and run it — mods are downloaded automatically.

1. Close the game, launcher (`启动器.exe`) and server.
2. Run `ModTool.exe`, choose your game folder (the folder containing `bin32` and `Resource`, e.g. `D:\game\jifeng`).
3. Turn on the mods you want and click **Start** to apply them, then open the game with the launcher.
4. **Roll Back** restores the original files (backups are kept in `<game folder>\.modtool`).

The tool checks this repository on start-up (`manifest.json`) and offers to install new tool versions, new/updated mods and fixes, and removes discontinued mods.

## Publishing an update (maintainer)
1. Edit the mod in `tool/mods/<id>` and raise `version=` in its `mod.ini` (or raise `ToolVersion` in `src/ModTool.cs` and rebuild).
2. To discontinue a mod, add its id to `removed.txt`.
3. Run `python publish.py "release notes"`, then commit and push.

## Mods
- **Fix awk** v1.0.2 — Server: the "Approach the NPC" button of the "Awakening quest available!" popup now teleports you to Tuval in Opportunity Bay, and the Awakening / Second Awakening skills unlock right after the final quest is turned in (no relog needed). Close the server before Start.
- **Fix add skill point awk** v1.0.1 — Server + client: you can put Awakening points into both paths of an Awakening skill (the other path is no longer locked with an X). Close the server and the game before Start.
- **Fix open card** v1.0.1 — Server: the "Use Results" board after opening a card pack now shows the cards you drew instead of empty slots (cards that can be redrawn were missing from the board). The cards you get do not change. Close the server before Start.
- **Fix class changer** v1.0.1 — Server: the class change training quests now run for every class (Swordswoman, Reaper and Prodigy trainers no longer freeze) - the trainer's demonstration NPCs are allowed to spawn. Close the server before Start.
- **Cogwheel's Gear Labyrinth** v1.0.4 — Server: adds the "Cogwheel's Gear Labyrinth" channel (Lv 15+). Switching to it takes you to the Neverway camp with its own maps, NPCs and unlock quests. Close the server before Start.
- **English Subtitles** v1.0.1 — English translation for game client, launcher, server and Cash Shop.
- **Fix essence** v1.0.3 — Server: Apply Essence now puts the essence into the equipment slot (it used to fail with "The enchant orb does not match the equipment"), and opening many essence choice boxes at once (e.g. 9) no longer fails. Close the server before Start.
- **Fix use imprint item** v1.0.1 — Server: Imprint Coins and imprint scrolls can be used from the inventory again (coins are added to your imprint coin count, scrolls give an imprint). Fixes "This consumable's special use flow is not supported yet". Close the server before Start.
- **Fix expand inventory** v1.0.2 — Server: expanded inventory rows (level or cash) work immediately, and switching characters no longer shows another character's items, and the Costume tab holds all 5 pages (320 slots, no more "Inventory is full" while it still has free slots). Close the server before Start.
- **Fix pet** v1.0.6 — Server: both equipped pets appear (village and dungeon) and get their skills back (summon skill with normal cooldown, passive EXP bonus, auto-loot ON/OFF toggle in the pet panel). Close the server before Start.
- **Changer status play btn** v1.0.1 — Launcher: the Play button is disabled and shows "Game running" while JFZR.exe is running.
- **Fix crash main quest** v1.0.1 — Server: the game no longer crashes when a quest (e.g. batch completing main quests) rewards more than 2,147,483,647 EXP with a high EXP rate. Only the EXP number shown in the report is capped; the real EXP is still granted. Close the server before Start.
- **Fix tower reward** v1.0.1 — Server: after the boss of a Cogwheel tower labyrinth (e.g. Mad Girl's Labyrinth) the floor clear reward board now appears, the rewards are added to your inventory and you can leave the map again instead of being stuck. Close the server before Start.
- **Fix training** v1.0.1 — Server: in the Training Grounds, Summon Monster now spawns the monster picked in the Monster List, Clear Monsters removes them, and Reset Training Grounds works. Close the server before Start.

Current tool version: **v1.3.1**
