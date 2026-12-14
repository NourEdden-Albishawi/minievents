# JFG plugin code style

How every JFG Network plugin should be written. Servers have 200–1000 players, so code must be
**organized, simple and fast**. The KOTH plugin (`JFG-NETWORK/koth`) is the reference example.

---

## 1. Project setup

- Gradle Kotlin DSL, Java 25, `compileOnly("dev.folia:folia-api:...")`. Folia's API also runs on Paper.
- Use `paper-plugin.yml` with `folia-supported: true`. Required dependencies use `load: BEFORE, required: true`.
- Plugins already on the server (MiniEvents, JFGCore...) are `compileOnly`. **Never shade them.**
- Only add a library when it saves real work. Paper already has YAML configs, Brigadier commands,
  Adventure/MiniMessage, boss bars and schedulers.
- Libraries that another plugin shades and relocates (for example okaeri or cloud inside MiniEvents)
  cannot be used from your plugin. Use the Paper equivalent.

## 2. Package layout

One folder per job. A new dev should guess where something lives without searching.

```
net.playjfg.<plugin>/
  <Name>Plugin.java     start-up only: load config, create services, register things
  <Name>Module.java     on/off switch (if it's a MiniEvents event)
  config/               settings records, loaded from YAML
  game/                 the actual gameplay
  reward/  command/  listener/  menu/  storage/   only the ones you need
```

- One class = one job. If a class name needs "And", split it.
- Keep classes short. Around 200 lines is a good limit.
- `final` classes by default. `private` fields by default.

## 3. Naming

- Classes are nouns (`RewardService`, `KothEvent`). Methods are verbs (`give`, `startNow`, `updateBar`).
- No abbreviations except well-known ones (`id`, `config`, `pos`).
- Constants are `UPPER_SNAKE` (`TYPE_ID`, `PERMISSION`).
- Config keys are `kebab-case` (`capture-seconds`).

## 4. Comments

Write them like you're explaining to a teammate. Short, plain English.

- Every class gets one `/** ... */` saying **what it is for**.
- Comment the **why**, not the what. The code already says what.
- Use one line where one line is enough.

```java
// Good
/** Player names are unparsed, so a name can never inject formatting. */
// +1 on the max side, because a block at x=10 reaches to 11.

// Bad
// increment seconds by one
seconds++;
```

- No commented-out code, no TODO graveyards, no ASCII-art banners. Small `// ---- Section ----`
  dividers inside long classes are fine.

## 5. Config

- Load YAML into one **immutable record** (`KothConfig.load(FileConfiguration)`).
- Clamp numbers to sane values (`Math.max(1, ...)`) so a typo can't break the game.
- Reload = build a new record and swap one `volatile` field. If loading throws, keep the old one.
- Pass `Supplier<Config>` to services so they always read the newest settings.
- Messages are MiniMessage strings. An empty string means "don't send".
- Put player names in with `Placeholder.unparsed(...)`, never by parsing them.

## 6. Threads (Paper + Folia)

- World and player work goes on the right scheduler:
  - `Bukkit.getRegionScheduler()` for a location,
  - `entity.getScheduler()` for an entity/player,
  - `Bukkit.getGlobalRegionScheduler()` for console commands and global things,
  - `Bukkit.getAsyncScheduler()` for file, database and web work.
- **Never** use `BukkitScheduler` / `runTaskTimer`. It breaks on Folia.
- **Never** do file, database or HTTP work on the main thread. Prepare the data on the main thread
  (for example `config.saveToString()`), write it async.
- Data owned by one region task (like a running event) needs no locks. Shared data uses
  `ConcurrentHashMap` / `volatile`.

## 7. Performance rules (200–1000 players)

- **Never loop over all online players every tick.** Look only where it matters:
  `world.getNearbyPlayers(center, x, y, z)`.
- Run timers as slowly as the game allows. Once a second is enough for most events.
- **Only send what changed.** Cache the last boss bar text, sidebar line, etc. and skip it if it's the same.
- Avoid creating objects in hot loops when nothing changed.
- Every map keyed by player must be cleaned: on quit, on game end, or when its job is done.
  A running game owns its own maps and clears them in `onEnd`.
- Turning something off must undo everything it added: tasks, listeners, boss bars, registrations.
- Measure with spark before calling it done.

## 8. Building an event on MiniEvents

1. `game/<Name>Event implements MiniEvent`: `onStart`, `onTick` (runs on the anchor's region thread),
   `onEnd(EndReason)`. Give rewards only for `COMPLETED` / `TIMEOUT`, never for `CANCELLED` / `SERVER_STOP`.
   To finish, call `MiniEventsAPI.getManager().stopEvent(id, reason)`.
2. `<Name>Module implements EventModule`:
   - `enable()` registers the factory in `MiniEventsAPI.getRegistry()` and the schedule in `getScheduleManager()`.
   - `disable()` runs `stopAllByType`, `unregisterSchedule` and `unregister`. Calling it twice must be safe.
3. `<Name>Plugin.onEnable()` runs `MiniEventsAPI.getPlugin().getModules().register(module)`.
   MiniEvents remembers whether it was on. `onDisable()` calls `module.disable()`.
4. `getPlaceholder(key)` in your event becomes a `%minievents_...%` placeholder for free.
5. Commands go through Paper Brigadier: `getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, ...)`.

## 9. UI

- Follow `docs/ui-design.md` for menus and hotbars.
- Don't touch the sidebar or scoreboard from event plugins. Core owns it. Use chat and boss bars.
- Never show players dev info (ids, world names, internal states).

## 10. Checklist before you ship

- [ ] Builds with `./gradlew build`, no shaded server plugins.
- [ ] Every class has a short "what it's for" comment. No dead code.
- [ ] No main-thread I/O, no `BukkitScheduler`, no all-player loops per tick.
- [ ] Updates only send what changed.
- [ ] Player maps are cleaned. Disable or end leaves nothing behind.
- [ ] Config values are clamped, reload keeps old settings on error.
- [ ] Tested on a local server: start, finish, cancel, turn off mid-game, reload.
