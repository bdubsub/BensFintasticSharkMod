# Gore effects and controls

Gore adds blood effects when a BFS shark damages a living target. Every hit creates an animated blood mist and a spray of compact bloody bit particles weighted toward dark red droplets with fewer light/white-red specks. Nonfatal hits leave a lingering organic trail of dispersed dark-red and light-red puffs behind the target rather than a long snake-like line. Fatal hits create a wider, slower-fading spray and leave smaller temporary visual remains. Red screen/death tint overlays remain disabled, while normal vanilla red hurt flashes on BFS mobs are preserved. Client gore rendering remains purely visual and does not alter prey loot or entity persistence, while server-side shark bites also apply a configurable slow bleed damage-over-time effect under `[combat]`. Blood size and spread scale with the target’s dimensions, so small fish produce smaller effects than large mobs. Underwater effects remain beneath the water surface, including the corners of rotated particle sprites.

The event changes the amount of blood: a normal bite makes a small effect, thrash damage makes a heavier one, release makes a larger burst, and a kill sprays blood through a wider area. With the default tuning these tiers use 4, 11, 28, and 42 bloody bit particles, respectively; the animated mist count follows the same tiers and spreads farther for releases and kills. Fatal effects fade over 112 ticks by default. Water hits make the mist denser. Trail puffs stay dispersed where they were emitted and fade quickly (~14–24 ticks) as the target moves away. Each target has one trail emitter, refreshed by later hits, lasting twelve seconds (`240` ticks) by default on bites (`276` ticks on thrash hits and `300` ticks on thrash release, capped at `1,200` ticks); death, removal, teleportation, disconnect, or turning gore off clears its emitter. Fatal remains use a spaced layout of five smaller tissue bits.

`particle_count` is the base count used to size all four tiers. Zero suppresses splatter, droplets, and mist. `particle_scale` and `particle_lifetime` also scale each tier, while the trail and remains settings continue to tune those effects independently.

Each client controls whether it sees these effects. Gore is enabled by default and saved in the client's `bfs-client.toml` configuration.

```text
/bfs gore on
/bfs gore off
/bfs gore status
```

These are client commands, require no server operator permission, and change only the local player's display. Turning gore off removes currently visible gore particles as they tick.

## Operator tuning

Operators can inspect and change temporary visual parameters during the current server session:

```text
/bfs debug gore get
/bfs debug gore set <field> <value>
/bfs debug gore reset
```

Counts and lifetimes require whole numbers. A rejected value leaves all settings unchanged. Settings reset to their defaults when the server stops.

| Field | Default | Allowed range |
|---|---:|---:|
| `particle_count` | 14 | 0–64 |
| `particle_scale` | 0.45 | 0.1–4.0 |
| `particle_lifetime` | 28 ticks | 1–1,200 ticks |
| `wound_scale` | 0.85 | 0.1–4.0 |
| `wound_lifetime` | 240 ticks | 1–1,200 ticks |
| `remains_count` | 5 | 0–32 |
| `remains_scale` | 0.48 | 0.1–4.0 |
| `remains_lifetime` | 120 ticks | 1–6,000 ticks |

The server sends these visual parameters with nearby hit cues. Each receiving client then applies its own saved gore preference. Server tuning never enables effects for a client that has turned them off.

## Server bleed damage over time

Nonfatal shark bites also apply a slow server-side bleed effect configured under `[combat]` in `bensfintasticsharks-common.toml`:

| Key | Default | Allowed range | Description |
|---|---:|---:|---|
| `shark_bleed_enabled` | `true` | boolean | Enables lingering slow bleed damage after nonfatal shark bites |
| `shark_bleed_duration_ticks` | `240` | `20`–`1,200` | Total bleed duration in ticks (`240` ticks = 12 seconds) |
| `shark_bleed_interval_ticks` | `40` | `10`–`200` | Ticks between bleed damage pulses (`40` ticks = 2 seconds) |
| `shark_bleed_damage` | `1.0` | `0.25`–`20.0` | Generic knockback-free damage dealt per pulse |

Bleed states clear automatically on target death, removal, respawn, dimension unload, or server stop, and bleed pulses do not re-trigger bite impact gore bursts.

## Pixel textures

The 24 supplied blood-mist frames are preserved as separate 16×16 RGBA textures and animated by the particle sprite set. Existing splatter, droplet, wound, and tissue textures remain centered on 16×16 canvases with square texels:

| Texture | Opaque source bounds | Opaque texels |
|---|---:|---:|
| `blood_drop.png` | 2×2 | 3 |
| `blood_wound.png` | 4×4 | 11 |
| `blood_splatter.png` | 7×5 | 22 |
| `blood_splatter_dark.png` | 7×5 | 22 |
| `blood_tissue.png` | 7×5 | 22 |

The tissue texture is used for remains. Pixel-grid regression checks still protect the extracted static sprites against stretched texels, new shades, and checkerboard pixels.
