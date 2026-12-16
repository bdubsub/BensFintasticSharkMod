# Dive Suit and oxygen

The Dive Suit has four pieces: Dive Helmet, Dive Chestplate, Dive Leggings, and Dive Boots. Wearing the Dive Helmet improves underwater visibility by pushing water fog farther back. Wearing all four pieces grants eligible survival and adventure players weighted underwater movement while they are in water. Gradual underwater gravity and water drag replace sudden air-like drops, seafloor walking is slightly slower than normal land walking, and jumping gives a weighted hop from solid footing without allowing Space to swim upward in open water. Holding Space does not repeat a jump. Pressing Sprint while moving forward with eyes submerged triggers a brief 16-tick underwater swim-dash using vanilla `Pose.SWIMMING` for short-distance travel, followed by a 45-tick cooldown before returning to weighted dive walking; a compact `DASH` thruster gauge beside the `O₂` bar tracks readiness and recharge while in water. Creative, spectator, partial-suit, and out-of-water travel keep their normal movement. The suit uses metallic iron armor equip sounds, displays its set bonuses on item tooltips, and currently has no crafting recipe.

The full suit carries a saved reserve of 6,000 oxygen ticks, equal to five minutes at the default drain rate. The server drains the reserve while the player's eyes are underwater without Water Breathing. When the reserve reaches zero, vanilla drowning applies. The reserve refills by 20 ticks per game tick when the player's eyes are in breathable air, and by 10 ticks per game tick while submerged inside a Soul Sand or Magma bubble column. Equipping a partial suit does not reset the reserve.

The textured metal oxygen gauge (`textures/gui/dive_oxygen_bar.png`) appears only while all four pieces are equipped in survival or adventure mode; it stays hidden in creative and spectator modes. While underwater, the oxygen bar shortens automatically so **O₂ + 1–3 segmented angled `DASH` cells** fit strictly inside the `182px` hotbar footprint without ever overflowing past the hotbar edge. It fills with aqua-blue above 30% oxygen, shifts to amber-yellow below 30%, and alerts in crimson-red with a smooth visual pulse below 15%, with a live `O₂ m:ss` readout centered directly above the gauge. Position (`ABOVE_HOTBAR`, `TOP_LEFT`, `TOP_RIGHT`) and visibility (`hudEnabled`, `spyglassIdEnabled`) are configurable in `config/bfs-client.toml` under `[dive]`. It stacks cleanly above the survival health, armor, and food bars, and suppresses vanilla air bubbles while any full-suit oxygen reserve remains (returning to vanilla air bubbles if the reserve reaches zero).

## Dive Suit enchant twists

Each Dive Suit piece gains unique underwater mechanics when enchanted:

- **Depth Strider (Dive Boots — Thruster Overdrive):** Grants up to **3** individual Swim-Dash cells (`1` base, `2` at I, `3` at II–III) and `+12%` seafloor walk speed per level. Each Swim-Dash trades **`5s` (`100` ticks)** of O₂ for burst speed.
- **Respiration (Dive Helmet — Closed-Circuit Rebreather):** Slows O₂ drain (`25% / 40% / 50%` slower, up to `10:00` dive time) and pushes underwater fog clarity further. Trade-off: `30%` slower surface/bubble refill and `-10%` Swim-Dash speed.
- **Aqua Affinity (Dive Helmet — Silent Hydro-Pneumatic Assist):** On top of the full suit's zero underwater and floating mining penalty, grants **`+30%` underwater mining speed** and silences underwater block-breaking disturbances so sharks are not drawn to underwater base building (no trade-off).
- **Swift Sneak (Dive Leggings — Silent Benthic Stalker):** Boosts seafloor crouch speed (`+25%` per level) and **halves shark detection radius** while crouching underwater. Trade-off: cannot Swim-Dash while sneaking.
- **Feather Falling (Dive Boots — Neutral Buoyancy Trim):** Reduces underwater sink speed (`-10%` per level) and boosts seafloor jump impulse (`+15%` per level). Trade-off: lighter ballast increases underwater knockback slightly (`+12%` per level).
- **Thorns (Dive Chestplate — Anti-Shark Shock Mesh):** Discharges electricity when grabbed by a thrashing shark to break the grab early and force disengagement. Trade-off: consumes `12s` (`240` ticks) of O₂ and `2` extra chestplate durability per discharge.
- **Soul Speed (Dive Boots — Vent Overcharge):** Doubles O₂ refill speed in Soul Sand / Magma bubble columns, instantly recharges all Swim-Dash cells, and grants a `5s` (`+25%`) swim-speed surge. Trade-off: light durability wear on boots while inside bubble columns.

## Operator controls

These server commands require permission level 2:

```text
/bfs debug dive setoxygen <player> <ticks>
/bfs debug dive setdrain <ticks_per_second>
/bfs debug dive status
/bfs debug dive reset
```

`setoxygen` accepts 0–6,000 and changes the selected player's saved reserve. `setdrain` accepts 0–1,200 reserve ticks per second. The default is 20, which consumes one oxygen tick per game tick; zero pauses reserve drain. The drain override applies to the whole server session and resets when the server stops. `status` reports the current drain rate and, when run by a player, that player's reserve. `reset` restores the default drain rate without changing saved player reserves.

## Armor model

The worn model uses the supplied Dive Armor 2.0 128×128 atlas and its matching 128×128 helmet, chest, leg, and boot layer textures. The geometry maps to GeckoLib’s head, body, arm, leg, and boot slot bones so each piece follows the wearer's current humanoid pose. The lower leg meshes are split into leggings and boot segments for their separate equipment slots.

The helmet shell sits around the normal player head, and both boot segments rotate about the knee together with the leggings. Suit body, arm, leg, and boot cubes clear Minecraft's 0.25 player outer skin layer, and the client player renderer hides covered outer skin layers (hat, jacket, sleeves, pants) while Dive Armor pieces are equipped so skin overlays never poke through the dive suit. Boot and leg `down` face UVs map directly to the authored dark-grey boot soles in the atlas. The renderer uses the prepared equipment pose supplied by Forge, including armor-stand poses and player crouching.
