# AdventCalendar

A fully **config-driven Advent Calendar** plugin for **Folia 1.21.11** (Java 21).
24 doors, each with its own reward, head textures, enchant glint, attributes,
commands and messages — everything is editable in `config.yml`.

PlugMan compatible: load/unload/reload with PlugMan without issues
(`folia-supported: true`, data saved and menus closed on disable, no static leaks,
only Folia schedulers are used).

## Features

- 24 configurable rewards (items, commands, per-day claim message)
- Calendar starts on December 1 each year; one reward unlocks per day
- One normal reward claim per player per calendar day (using the configured timezone)
- Door states: available / locked (day not reached) / already claimed / calendar finished
- Head textures by base64 value or Minecraft account name (MHF accounts work out of the box)
- Enchant glint, item attributes, display names and lore per door and per item
- Hex colors (`&#RRGGBB`, `<#RRGGBB>`) and classic `&` color codes everywhere
- Internal placeholders (`%advent_day%`, `%advent_claimed%`, ...) + PlaceholderAPI support
- Config-driven sounds and messages
- Claims persisted in `claims.yml` per season; `/advent reset` can reset them
- Optional auto-open on join

## Requirements

- Folia 1.21.11+ (or Paper 1.21.11+)
- Java 21+ to run the plugin
- **JDK 25 to build** (the current Folia API is compiled for Java 25; the plugin
  itself is compiled for Java 21 and runs on 1.21.11 servers)
- Maven (to build)
- Optional: PlaceholderAPI

> The `1.21.11-R0.1-SNAPSHOT` Folia API snapshot was purged from repo.papermc.io,
> so the build uses the current Folia API (`26.3.build.30-stable`). The plugin only
> uses APIs that exist since 1.20.5/1.21.2, so it runs on 1.21.11 servers as well.
> If the version ever stops resolving, check the latest `26.3.build.*-stable`
> version at https://repo.papermc.io/repository/maven-public/io/papermc/paper/folia-api/
> and update `folia.version` in `pom.xml`.

## Build

```bash
mvn clean package
```

The jar is created at `target/AdventCalendar-1.0.0.jar`.

## Install

1. Put the jar into `plugins/` and start the server (or use PlugMan, see below).
2. Edit `plugins/AdventCalendar/config.yml` — `settings.start-date` defaults to `12-01`
   (December 1, repeated annually) and `settings.timezone` controls the daily reset.
   Configure rewards under `rewards."1"` … `rewards."24"`.
3. Run `/advent reload`.

## PlugMan

With PlugManX (Folia build) installed:

```
/plugman load AdventCalendar
/plugman unload AdventCalendar
/plugman reload AdventCalendar
```

The plugin is safe to unload: open menus are closed, claims are saved to
`claims.yml`, and all state is dropped on disable.

## Commands & permissions

| Command | Description | Permission |
|---|---|---|
| `/advent` | Open the calendar menu | `adventcalendar.use` (default: everyone) |
| `/advent reload` | Reload `config.yml` | `adventcalendar.admin` (default: op) |
| `/advent reset <player> [day]` | Reset all claims, or one day's claim | `adventcalendar.admin` |
| `/advent test <day>` | Test a reward on yourself, bypassing dates and daily limit | `adventcalendar.admin` |
| `/advent test <player> <day>` | Test a reward on an online player | `adventcalendar.admin` |
| `/advent info` | Show calendar info | — |
| `/advent help` | Show help | — |

The `test` command gives the configured items and executes that reward's configured
console commands, but does not save a claim; it can be used repeatedly for testing.
Normal players can claim at most one unlocked door per calendar date. Each season,
claims start fresh on December 1.

## Config guide

### Settings

```yaml
settings:
  calendar-name: "&#FFD700 Advent Calendar"
  start-date: "12-01"             # MM-dd; legacy yyyy-MM-dd is also accepted, year repeats annually
  timezone: "Europe/Helsinki"     # daily claim limit resets at midnight in this zone
  menu-title: "&#FF5555&#FFAA00 Advent Calendar"
  menu-size: 54                   # 27 or 54
  auto-open-on-join: false
  filler-material: "BLACK_STAINED_GLASS_PANE"
  sounds:
    open: "BLOCK_CHEST_OPEN"
    claim: "ENTITY_PLAYER_LEVELUP"
    locked: "BLOCK_CHEST_LOCKED"
    already-claimed: "ENTITY_VILLAGER_NO"
    finished: "ENTITY_WITHER_SPAWN"
  messages:
    claim: "&#55FF55 You claimed &#FFD700Day %day%&#55FF55!"
    already-claimed: "&#FF5555 You already claimed &#FFD700Day %day%&#FF5555."
    already-claimed-today: "&#FF5555 You already claimed a reward today. Come back tomorrow!"
    not-reached: "&#FFAA00 Day %day% unlocks on %unlock_date% (%days_until% day(s) left)."
    not-started: "&#FFAA00 The Advent Calendar starts on %start_date%."
    finished: "&#FFD700 You claimed all 24 days. Merry Christmas!"
```

### Head textures

```yaml
textures:
  gift:
    value: ""                 # base64 texture value (from a heads database)
    owner: "MHF_Present1"     # Minecraft account name (used if value is empty)
```

Reference a texture with `head-texture-id: "gift"`, or paste a base64 value
directly with `head-texture: "..."`. If both are empty, the door uses its `material`.

### One reward (day 24 example)

```yaml
rewards:
  "24":
    display-name: "&#FFD700 Day 24"          # available door
    lore:
      - "&#AAAAAA Reward:"
      - "&#55FF55 1x Nether Star"
      - "&#AAAAAA Claim this door to receive its reward."
      - "&#FFAA00 Limit: 1 reward can be claimed per day."
      - ""
      - "&#FFAA00 Click to claim!"
    material: "NETHER_STAR"                  # fallback if no head texture
    head-texture-id: "gift"
    enchant-glint: true
    attributes: []                           # door attributes
    locked-display-name: "&#FF5555 Day 24"   # locked door (day not reached)
    locked-lore:
      - "&#AAAAAA Unlocks on: &#FFAA00%unlock_date%"
      - "&#AAAAAA Days left: &#FFAA00%days_until%"
    locked-head-texture-id: "locked"
    claimed-display-name: "&#55FF55 Day 24"  # already claimed door
    claimed-lore:
      - "&#AAAAAA Already claimed."
    claimed-head-texture-id: "claimed"
    message: "&#FFD700 You claimed the final reward!"   # per-day claim message (empty = global)
    commands:                                             # run as console on claim
      - "give %player% elytra 1"
    items:                                                # given to the player
      - material: "NETHER_STAR"
        amount: 1
        display-name: "&#FFD700 Nether Star"
        lore: []
        enchant-glint: false
        head-texture-id: ""
        attributes: []
      - material: "NETHERITE_SWORD"
        amount: 1
        display-name: "&#FFD700 Netherite Sword"
        lore: []
        enchant-glint: true
        head-texture-id: ""
        attributes:
          - "attack_damage:8.0:ADD_NUMBER:hand"
```

### Attributes

Format: `key:amount:operation:slot`

- Keys: `attack_damage`, `max_health`, `movement_speed`, `armor`, ... (legacy names like `GENERIC_ATTACK_DAMAGE` also work)
- Operations: `ADD_NUMBER`, `ADD_SCALAR`, `MULTIPLY_SCALAR_1`
- Slots: `HAND`, `OFFHAND`, `HEAD`, `CHEST`, `LEGS`, `FEET`, `BODY`, `MAINHAND`

### Placeholders

| Placeholder | Meaning |
|---|---|
| `%advent_day%` | Current advent day (0–24) |
| `%advent_days_remaining%` | Days until Dec 24 |
| `%advent_claimed%` / `%advent_claimed_count%` | Claimed days of the player |
| `%advent_remaining%` | Unclaimed days of the player |
| `%advent_next_day%` | Next unclaimed day (or `-`) |
| `%advent_finished%` | `true`/`false` — all 24 claimed |
| `%advent_started%` | `true`/`false` — calendar started |
| `%advent_calendar_name%` | Calendar name |
| `%start_date%` / `%end_date%` | `yyyy-MM-dd` |
| `%player%` / `%player_name%` | Player name |
| `%day%` | Day of the clicked door |
| `%unlock_date%` | Unlock date of `%day%` |
| `%days_until%` | Days until `%day%` unlocks |
| `%days_until_next%` | Days until the next reward unlocks |

All PlaceholderAPI placeholders also work when PlaceholderAPI is installed.

### Colors

`&a` classic codes, `&#RRGGBB` and `<#RRGGBB>` hex colors — usable in every
display name, lore and message.
