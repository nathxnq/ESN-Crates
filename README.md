# Staff Element - Made by Nathan
Paper 26.4.1, Java 25.

## Build
Push this project to GitHub, open Actions, download the StaffElement artifact and unzip it for the JAR.
Or run `gradle build` (Gradle 9.2+, JDK 25); the JAR is in build/libs.

## Install
1. Put the JAR in `plugins/` and restart (do not use /reload).
2. The default config already points Java clients to the repository's direct resource-pack download.
3. If you host your own copy, use a direct download URL in `plugins/StaffElement/config.yml` under `resource-pack.url`.
   If you replace or modify the pack, calculate its SHA-1 and update `resource-pack.sha1` too.
4. Restart the server after changing the config.

## Java and Bedrock compatibility
The included `StaffElement-ResourcePack.zip` is a Java Edition resource pack. It contains Java item model definitions and textures for the custom items.
Geyser does not automatically convert a Java resource pack into a Bedrock resource pack. Bedrock players need a separate Bedrock-format pack and matching Geyser custom-item mappings/definitions. Those Bedrock assets and mappings are not included yet, so the custom Staff Element item appearances are currently Java-only. Do not assume Bedrock visuals are working just because the Java pack URL is configured.

## Use
/elements, /elements help|recipes|info
/elements give <player> <fire|water|air|earth|dust|repair1|repair2> [amount]  (op)
/elements reload  (op)

Craft Mystic Dust with 4 Diamonds, 4 Amethyst Shards and 1 Echo Shard (the recipe gives 2 dust). Craft a gem, hold it and right-click to attach. Right-click, sneak + right-click, or double right-click
with the trident. Right-click a repair shard to repair the attached gem.
Team allies are players on your scoreboard team.
Mob drops come from monsters. Void, lava and fire deaths give your dust back on respawn.

## Test checklist (not yet tested in-game)
Each element's 3 abilities and cooldowns; all 7 recipes; death at gem levels 3, 2, 1 and none;
both repairs; try to drop/store/throw the trident; rejoin and restart to check saving; Java resource-pack delivery.
