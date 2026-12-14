# AdventCalendar

A fully **config-driven Advent Calendar** plugin for **Folia 1.21.11** (Java 21).
24 configurable door slots. Each configured day can define its own reward, head
textures, enchant glint, attributes, commands, money and messages in `config.yml`.

PlugMan compatible: load/unload/reload with PlugMan without issues
(`folia-supported: true`, data saved and menus closed on disable, no static leaks,
only Folia schedulers are used).

## Features

- 24 configurable reward slots with no pre-filled rewards in the packaged config
- Vanilla items, Slimefun item IDs and amounts, console commands, and per-day messages
- Optional Vault economy payouts; Slimefun item names and money amounts appear automatically in door lore
- Configurable compact money display (K/M/B/T), decimal pattern, prefix, suffix, and lore format
- Calendar starts on December 1 each year; one reward unlocks per day
- Players can claim every unlocked reward in a day; each configured day can be claimed only once
- Shared, configurable reward lore/display templates with internal item, money, and calendar placeholders
- A lore line containing only `Dynamic` is rendered as an empty line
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
- Optional integrations: PlaceholderAPI, Slimefun (for Slimefun reward items), and Vault plus an economy provider (for money rewards)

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
   (December 1, repeated annually); `settings.timezone` controls the calendar's local
   date and unlock calculations. Configure rewards under `rewards."1"` … `rewards."24"`.
3. Run `/advent reload`.

The bundled `config.yml` intentionally has `rewards: {}`; no example or default
reward is claimed automatically. Add only the day sections you want to use. On an
existing server, `saveDefaultConfig()` preserves its old file: back it up, replace
its old `rewards:` block with `rewards: {}`, then run `/advent reload`. Install
Slimefun for `slimefun-items`; install Vault and an economy plugin for `money` payouts.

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
| `/advent test <day>` | Test a reward on yourself, bypassing unlock dates without recording a claim | `adventcalendar.admin` |
| `/advent test <player> <day>` | Test a reward on an online player | `adventcalendar.admin` |
| `/advent info` | Show calendar info | — |
| `/advent help` | Show help | — |

The `test` command gives the configured items and executes that reward's configured
console commands, but does not save a claim; it can be used repeatedly for testing.
Players may claim any number of configured rewards whose days have unlocked, but
cannot claim a day twice in the same season. Future days remain locked. Claims start
fresh each calendar year.

## Config guide

### Settings

```yaml
settings:
  calendar-name: "&#FFD700 Advent Calendar"
  start-date: "12-01"             # MM-dd; legacy yyyy-MM-dd is also accepted, year repeats annually
  timezone: "Europe/Helsinki"     # used for calendar-date and unlock calculations
  menu-title: "&#FF5555&#FFAA00 Advent Calendar"
  menu-size: 54                   # 27 or 54
  auto-open-on-join: false
  filler-material: "BLACK_STAINED_GLASS_PANE"
  reward-display:
    name: "&#FFD700Day %day%"
    locked-name: "&#FF5555Day %day%"
    claimed-name: "&#55FF55Day %day% &7(Claimed)"
  reward-lore:
    header: "&#AAAAAA Rewards:"
    item-format: "&#777777- &#FFFFFF%amount%x %item_name%"
    money-format: "&#FFD700Money reward: &#55FF55%money%"
    claim-format: "&#FFAA00 Click to claim!"
  money:
    prefix: "$"
    suffix: ""
    compact: true
    decimal-format: "0.##"
    compact-suffixes:
      thousand: "K"
      million: "M"
      billion: "B"
      trillion: "T"
  sounds:
    open: "BLOCK_CHEST_OPEN"
    claim: "ENTITY_PLAYER_LEVELUP"
    locked: "BLOCK_CHEST_LOCKED"
    already-claimed: "ENTITY_VILLAGER_NO"
    finished: "ENTITY_WITHER_SPAWN"
  messages:
    claim: "&#55FF55 You claimed &#FFD700Day %day%&#55FF55!"
    already-claimed: "&#FF5555 You already claimed &#FFD700Day %day%&#FF5555."
    not-reached: "&#FFAA00 Day %day% unlocks on %unlock_date% (%days_until% day(s) left)."
    not-started: "&#FFAA00 The Advent Calendar starts on %start_date%."
    finished: "&#FFD700 You claimed all configured rewards. Merry Christmas!"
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

### Reward example (day 24)

The packaged config has `rewards: {}`. Add only the days you want to configure.
The `items`, `slimefun-items`, `money`, and `commands` sections are optional. The
plugin automatically adds item names/counts and the money line using the shared
`settings.reward-lore` templates. Slimefun names are read from Slimefun itself,
including its item colors.

```yaml
rewards:
  "24":
    display-name: "&#FFD700 Day 24"
    lore:
      - "&#AAAAAA A special final-day reward"
    material: "NETHER_STAR"
    head-texture-id: "gift"
    enchant-glint: true
    attributes: []
    locked-display-name: "&#FF5555 Day 24"
    locked-lore:
      - "&#AAAAAA Unlocks on: &#FFAA00%unlock_date%"
      - "&#AAAAAA Days left: &#FFAA00%days_until%"
    locked-head-texture-id: "locked"
    claimed-display-name: "&#55FF55 Day 24"
    claimed-lore:
      - "&#AAAAAA Already claimed."
    claimed-head-texture-id: "claimed"
    message: "&#FFD700 You claimed the final reward!"
    items:
      - material: "NETHER_STAR"
        amount: 1
        display-name: "&#FFD700 Nether Star"
        lore: []
        enchant-glint: false
        head-texture-id: ""
        attributes: []
    slimefun-items:
      - id: "BASIC_CIRCUIT_BOARD"
        amount: 2
    money: 1250000
    commands:
      - "give %player% elytra 1"
```

When available, claiming this example grants one Nether Star, two registered
Slimefun circuit boards, `$1.25M`, and runs the configured command. Change IDs to
the exact IDs registered by your Slimefun installation. For an unconfigured reward
slot, no items, money, or commands are granted.

### Reward display and lore formatting

Shared door names and generated reward lore are configured in `settings.reward-display`
and `settings.reward-lore`, rather than repeated for every day. Individual reward
sections may still provide `display-name`, `locked-display-name`, `claimed-display-name`,
`lore`, `locked-lore`, and `claimed-lore` for per-day customization; those lore lines
are retained alongside the shared automatic reward summary.

- `settings.reward-display.name`, `locked-name`, and `claimed-name` format the three door states. Per-day display names override these defaults.
- `settings.reward-lore.header` is shown above the automatic item/money summary.
- `settings.reward-lore.item-format` is used for every vanilla and Slimefun item entry. It supports `%amount%`, `%item_name%`, `%item_id%`, and `%item_type%` (`vanilla` or `slimefun`).
- `settings.reward-lore.money-format` is the shared automatic money line. `%money%` is formatted; `%money_raw%` and `%money_amount%` are raw decimal values.
- `settings.reward-lore.claim-format` is the claim hint on available doors; leave it empty to hide the hint.
- The standard internal placeholders (such as `%day%`, `%unlock_date%`, `%player_name%`, and PlaceholderAPI placeholders) also work in these formats.

`settings.money.prefix` / `suffix` set currency marks in the displayed value; they do
not change the amount deposited by Vault. `compact: true` uses the configured `K`,
`M`, `B`, and `T` suffixes; set it to `false` to show the full amount. `decimal-format`
is a Java decimal pattern: `0.##` shows at most two decimal places, while `0.000`
always shows three. Existing configs that still have `settings.money.lore-format`
continue to use it as a fallback until `settings.reward-lore.money-format` is set.

Slimefun item names are looked up from Slimefun when the door is built, so translated
display names and legacy/hex colors are retained in lore. If a reward contains
Slimefun items or money, the matching plugin/integration must be enabled to claim or
test that reward; a failed claim is not recorded.

### Attributes

Format: `key:amount:operation:slot`

- Keys: `attack_damage`, `max_health`, `movement_speed`, `armor`, ... (legacy names like `GENERIC_ATTACK_DAMAGE` also work)
- Operations: `ADD_NUMBER`, `ADD_SCALAR`, `MULTIPLY_SCALAR_1`
- Slots: `HAND`, `OFFHAND`, `HEAD`, `CHEST`, `LEGS`, `FEET`, `BODY`, `MAINHAND`

### Placeholders

In `settings.reward-lore.item-format`, `%amount%`, `%item_name%`, `%item_id%`, and
`%item_type%` are replaced for each Vanilla/Slimefun entry (`vanilla` or `slimefun`).
All other internal placeholders below and PlaceholderAPI placeholders can be used in
shared reward names and lore formats as well.

| Placeholder | Meaning |
|---|---|
| `%advent_day%` | Current advent day (0–24) |
| `%advent_days_remaining%` | Days until Dec 24 |
| `%advent_claimed%` / `%advent_claimed_count%` | Configured reward days claimed by the player |
| `%advent_reward_count%` | Number of reward days configured |
| `%advent_remaining%` | Configured, unclaimed reward days |
| `%money%` | The current reward's money amount, formatted with `settings.money` |
| `%money_raw%` / `%money_amount%` | The current reward's raw decimal money amount |
| `%advent_next_day%` | Next unclaimed day (or `-`) |
| `%advent_finished%` | `true`/`false` — all configured reward days claimed |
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
