# Staff Element - Made by Nathan
Paper 26.4.1, Java 25.

## Build
Push this project to GitHub, open Actions, download the StaffElement artifact and unzip it for the JAR.
Or run `gradle build` (Gradle 9.2+, JDK 25); the JAR is in build/libs.

## Install
1. Put the JAR in `plugins/` and restart (do not use /reload).
2. Upload StaffElement-ResourcePack.zip somewhere with a direct download link (for a public GitHub repo, the "Raw" link).
3. Put the link in `plugins/StaffElement/config.yml` under resource-pack.url and restart.
   If you change the pack, update the sha1 too.

## Use
/elements, /elements help|recipes|info
/elements give <player> <fire|water|air|earth|dust|repair1|repair2> [amount]  (op)
/elements reload  (op)

Craft a gem, hold it and right-click to attach. Right-click, sneak + right-click, or double right-click
with the trident. Right-click a repair shard to repair the attached gem.
Team allies are players on your scoreboard team.
Mob drops come from monsters. Void, lava and fire deaths give your dust back on respawn.

## Test checklist (not yet tested)
Each element's 3 abilities and cooldowns; all 7 recipes; death at gem levels 3, 2, 1 and none;
both repairs; try to drop/store/throw the trident; rejoin and restart to check saving; resource pack.
