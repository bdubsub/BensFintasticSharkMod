# Dive Suit and oxygen

The Dive Suit has four pieces: Dive Helmet, Dive Chestplate, Dive Leggings, and Dive Boots. Wearing the Dive Helmet improves underwater visibility by pushing water fog farther back. Wearing all four pieces grants eligible survival and adventure players weighted underwater movement while they are in water. Gradual underwater gravity and water drag replace sudden air-like drops, seafloor walking is slightly slower than normal land walking, and jumping gives a weighted hop from solid footing without allowing Space to swim upward in open water. Holding Space does not repeat a jump. Pressing Sprint while moving forward with eyes submerged triggers a brief 16-tick underwater swim-dash using vanilla `Pose.SWIMMING` for short-distance travel, followed by a 45-tick cooldown before returning to weighted dive walking; a compact `DASH` thruster gauge beside the `O₂` bar tracks readiness and recharge while in water. Creative, spectator, partial-suit, and out-of-water travel keep their normal movement. The suit uses metallic iron armor equip sounds, displays its set bonuses on item tooltips, and currently has no crafting recipe.

The full suit carries a saved reserve of 6,000 oxygen ticks, equal to five minutes at the default drain rate. The server drains the reserve while the player's eyes are underwater without Water Breathing. When the reserve reaches zero, vanilla drowning applies. The reserve refills by 20 ticks per game tick when the player's eyes are in breathable air, and by 10 ticks per game tick while submerged inside a Soul Sand or Magma bubble column. Equipping a partial suit does not reset the reserve.

The textured metal oxygen gauge (`textures/gui/dive_oxygen_bar.png`) appears only while all four pieces are equipped in survival or adventure mode; it stays hidden in creative and spectator modes. It fills with aqua-blue above 30% oxygen, shifts to amber-yellow below 30%, and alerts in crimson-red below 15%, with a live `O₂ m:ss` readout centered directly above the gauge. It stacks cleanly above the survival health, armor, and food bars, and suppresses vanilla air bubbles while any full-suit oxygen reserve remains (returning to vanilla air bubbles if the reserve reaches zero). Its displayed amount is predicted from the latest server snapshot (draining while submerged, refilling in air, and holding steady with Water Breathing) so the gauge moves smoothly between network updates. It disappears when the full suit is removed, when switching to creative or spectator mode, or when the player logs out.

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
