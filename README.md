<p align="center">
  <img src="https://cdn.modrinth.com/data/cached_images/3a9b51fbade6e46c7027ad17b05de1ee657823a6.png" width="400" alt="BobMob — Custom Mob and Boss Engine" />
</p>

<p align="center">
  <strong>Build your own mobs. Design your own bosses.</strong>
</p>

<p align="center">
  A custom 3D mob, boss arena and pet engine for Paper servers.
</p>

<p align="center">
  <a href="https://github.com/BiloliB/BOBMOB">
    <img src="https://img.shields.io/badge/GitHub-Source-black?logo=github" alt="GitHub Repository" />
  </a>
  <a href="https://github.com/BiloliB/BOBMOB/blob/main/LICENSE.md">
    <img src="https://img.shields.io/badge/License-MIT-blue?logo=opensourceinitiative" alt="MIT License" />
  </a>
  <img src="https://img.shields.io/badge/Java-25-orange" alt="Java 25" />
  <a href="https://papermc.io/">
    <img src="https://img.shields.io/badge/Platform-Paper-blue" alt="Paper" />
  </a>
</p>

<p align="center">
  <img src="https://cdn.modrinth.com/data/cached_images/e5fa197107617cd81603ebcd7d095068e44a63fa.png" width="200" alt="Custom crab mob" />
  <img src="https://cdn.modrinth.com/data/cached_images/90d0a77ad60b75775b8969f0683b2ea6d3b6a91c.webp" width="200" alt="Animated mutant zombie" />
  <img src="https://cdn.modrinth.com/data/cached_images/9f52b159357534c00528482badda041f0cf3636a.png" width="200" alt="Herobrine boss" />
</p>

<p align="center">
  <a href="https://github.com/BiloliB/BOBMOB/releases/tag/boss-packs-v1.0">
    <img src="https://img.shields.io/badge/Download-Boss%20Packs-2ea44f?logo=github&logoColor=white" alt="Download Boss Packs" />
  </a>
</p>

---

## 🎨 Bring your models to life

Turn supported Blockbench models and their animations into custom creatures, bosses, pets and configurable arena encounters. Configure everything through an in-game inventory editor, while BobMob generates and manages the resource pack.

**No client-side mod required.** Players load the server resource pack to see the custom visuals. The default crab and mutant zombie models are included; the boss packs and ability assets shown below are separate content.

| Create | Customize |
| --- | --- |
| 🧊 **3D mobs & animations** | Import models, choose behaviors and map animation clips. |
| ⚔️ **Advanced boss arenas** | Build multi-phase fights, minion waves and team encounters. |
| ✨ **3D special abilities** | Design projectiles, beams, shockwaves and other model-based attacks. |
| 🐉 **Flying & burrowing bosses** | Configure aerial movement, underground ambushes and attacks. |
| 🐾 **Pets & wildlife** | Create tameable creatures, mounts, breeding and rare variants. |
| 📦 **Portable boss packs** | Install, export and manage reusable ZIP packages. |

---

## 📥 Download & play

Want to try a boss without creating a model from scratch? Download a compatible pack from the [Boss Pack Collection](https://github.com/BiloliB/BOBMOB/releases/tag/boss-packs-v1.0).

1. Install BobMob on your Paper server.
2. Download a boss ZIP from the release's **Assets** section.
3. Place the unopened ZIP in `plugins/bobmob/packs/`.
4. Wait for the automatic import and accept the updated resource pack.
5. Open `/bobmob arenas`, create an arena and assign the imported boss.
6. Set its spawn location, enable the arena and enter in Survival or Adventure mode.

**Keep the ZIP intact.** Do not extract it. For complete server setup and troubleshooting, see the guide below.

---

## 🖼️ Gallery

<details>
<summary><strong>🖼️&nbsp; View the mob & boss showcase</strong></summary>

### 🏰 Boss showcase

Example encounters using separately imported boss packs. These are not built-in bosses in the plugin JAR.

<p align="center">
  <img src="https://cdn.modrinth.com/data/cached_images/9d4d7794e3d58a6c5d51821da978785a554c25fe_0.webp" width="300" alt="Herobrine custom boss in Minecraft" />
  <img src="https://cdn.modrinth.com/data/cached_images/c62a6eb10ba0b5613c2884fecadbc5c7b162f77d_0.webp" width="300" alt="Redstone Monstrosity custom boss in Minecraft" />
</p>

<p align="center">
  <strong>Herobrine &nbsp; · &nbsp; Redstone Monstrosity</strong>
</p>

<p align="center">
  <img src="https://cdn.modrinth.com/data/cached_images/eeffde60076c7133d69889ad58e6cf296644bf2a.png" width="600" alt="Sandworm burrowing boss in Minecraft" />
</p>

<p align="center">
  <strong>Sandworm</strong>
</p>

### 🐾 Custom mob showcase

<p align="center">
  <img src="https://cdn.modrinth.com/data/cached_images/5f1d820fa1e3edc32a2a295b4cd1ff5c32b76cf0.png" width="300" alt="Crab mob in Minecraft" />
  <img src="https://cdn.modrinth.com/data/cached_images/619ec314f6d1a2cb37183b8d5b64276704be216b.png" width="300" alt="Mutant Zombie mob in Minecraft" />
</p>

<p align="center">
  <strong>Crab &nbsp; · &nbsp; Mutant Zombie</strong>
</p>

</details>

---

## 📖 Features & user guide

Expand a topic to see the complete setup instructions, available settings and examples.

### 🧭 Getting started

<details>
<summary><strong>🛠️&nbsp; Installation & Requirements</strong></summary>

### Requirements

| Component | Requirement |
| --- | --- |
| Server software | Paper |
| Minecraft versions | 26.x |
| Plugin version | 1.0 |
| Java | 25 |
| Client-side mod | Not required |
| Resource pack | Required for custom visuals |
| Optional integrations | WorldGuard, PlaceholderAPI, BobItem |

### Installation

1. Download the BobMob plugin JAR.
2. Stop your server and place the JAR in the server's `plugins/` directory.
3. Start the server once to generate the configuration and content directories.
4. Configure your resource pack connection in `plugins/bobmob/config.yml`.
5. Run `/bobmob` as an operator or a player with `bobmob.admin`.
6. Select a mob or import your own Blockbench model or boss ZIP pack.

BobMob handles resource pack generation and offers the pack to connected players. Accept the resource pack when Minecraft prompts you.

When updating, back up the entire `plugins/bobmob/` directory and replace only the old JAR while the server is stopped. Keep your existing configuration and data.

</details>

<details>
<summary><strong>🎛️&nbsp; In-Game GUI & Configuration</strong></summary>

Open the main administration panel with `/bobmob`.

| Menu | What it controls |
| --- | --- |
| Mobs | Models, mob statistics, spawning, animations, combat, skills and rewards |
| Arenas & Events | Boss encounters, arena boundaries, schedules and world events |
| Settings | Language, resource pack, package management, performance and backups |

Choose a mob to open its editor. Switch between the basic and advanced views to reveal additional settings.

- Search for models and mark frequently used models as favorites.
- Configure parameters directly through Minecraft inventory menus.
- Preview models and their animation clips before using them in combat.
- Copy supported configuration settings from another model.
- Switch the interface between English and Turkish.
- Access saved configuration history and restore previous settings when available.

Most routine configuration can be performed in-game. Advanced server administrators can also edit the YAML files directly.

</details>

<details>
<summary><strong>🧊&nbsp; Importing Blockbench Models & Creating Mobs</strong></summary>

BobMob supports cube-based Blockbench models with embedded PNG textures, bone hierarchies and keyframe animations.

### Import a model

1. Create or open your model in Blockbench.
2. Make sure the textures are embedded in the model and the model uses supported cube geometry.
3. Save the project as a `.bbmodel` file.
4. Give it a simple identifier such as `forest_guardian.bbmodel`.
5. Place it in `plugins/bobmob/content/models/`.
6. Wait for the automatic scan and resource pack refresh.
7. Open `/bobmob` → **Mobs** → select your model.

BobMob creates a mob configuration for a newly recognized model. Configure it through the GUI or the corresponding YAML file in `content/mobs/`.

### Available settings

- Health, damage, movement speed, scale, follow range and armor.
- Base Minecraft mob, physical behavior and hostile, passive or guarding behavior.
- Natural spawning conditions, spawn location, cooldown and population limits.
- Experience, item drops and personal reward pools.
- Animation and sound mappings, variants and additional behavior.

Choose a suitable Minecraft base entity. In **More mob settings**, the Model settings include an optional interaction hitbox with adjustable width, height and vertical offset. This is a single extra hitbox, not automatic per-bone hitboxes. Test both the visual size and combat reach.

### Test your mob

Use `/bobmob spawn forest_guardian` to spawn the model at your location. A manual spawn is useful for checking the appearance and basic behavior; arena-specific AI and skills should be tested in an enabled arena.

**Model limitations:** Import compatible cube-based `.bbmodel` files with embedded PNG textures. Models support up to 256 textured cube parts. Mesh geometry, external mod rendering code, native Bedrock geometry/animation files and arbitrary animation expressions are not supported by the runtime importer. Position, rotation and scale keyframes use linear or step interpolation. This version does not ship a Bedrock-to-BBModel conversion tool. Simpler models generally perform better.

</details>

<details>
<summary><strong>🎬&nbsp; Animations & Custom Sounds</strong></summary>

Import existing animation clips together with the model. BobMob can select, preview, and play supported clips; it does not create or edit animation keyframes in-game.

Open **Mobs** → select a model → **More mob settings** to manage the animation and behavior options. Use its animation mapping, animation preview and sound settings.

Depending on the selected creature and its configuration, map existing clips to:

- Idle, walking, running and attack animations.
- Multiple attack clips and animation-dependent damage timing.
- Spawn, hurt, death and phase-transition animations.
- Flight, hovering, takeoff, landing and diving.
- Burrowing, emergence, surface idle, biting and underground movement.

Use the animation preview to verify the correct clip, orientation and scale. The appearance of an attack and its damage area are separate settings.

### Custom sounds

Place your own OGG sound files in `plugins/bobmob/content/sounds/`.

For example, `guardian_roar.ogg` becomes the sound ID `bobmob:custom.guardian_roar`. Assign that ID in an applicable mob, skill or sound setting.

BobMob includes the imported sound in its generated resource pack.

</details>


### ⚔️ Boss creation & encounters

<details>
<summary><strong>🏰&nbsp; Creating a Boss Arena</strong></summary>

Arenas give you control over where a boss spawns, who can fight it and what happens when the encounter ends.

### Step-by-step setup

1. Import or select a mob.
2. In its mob editor, enable **Boss** and configure it as hostile.
3. Run `/bobmob arenas`.
4. Select **Create arena**, or use `/bobmob arenas create guardian_arena`.
5. Use the golden selection axe to left-click the first corner (POS 1) and right-click the opposite corner (POS 2).
6. After the arena editor opens, select the boss model.
7. Stand at a safe location within the arena and set the boss spawn point.
8. Enable the arena. Check its setup status for missing or unsafe settings.
9. Enter the arena in Survival or Adventure mode to start the default encounter.

You can configure an entry location, exit location and player death respawn point. Use a sufficiently wide and tall arena for the boss and its attacks.

### Encounter lifecycle

- Eligible players entering a ready arena trigger the default boss spawn behavior.
- Arena bosses can detect eligible participants throughout their arena.
- The default entry ActionBar displays the boss name.
- BossBars show combat progress; floating boss name tags are hidden.
- If everyone's gone, the default empty-arena timer resets the unfinished encounter after ten seconds.
- Returning before the timer finishes cancels the reset.
- Defeating the boss starts a configurable respawn cooldown.

These defaults can be adjusted to suit the encounter.

### Advanced arena options

| Feature | Purpose |
| --- | --- |
| Participant limits | Configure required and maximum player counts |
| Access requirements | Require a permission, item or both |
| Difficulty | Adjust health, attack damage, speed and bonus rewards |
| Multi-boss encounters | Assign companion bosses to the same arena |
| Minions & waves | Create additional enemies and staged fights |
| Minion shields | Protect the boss until its helpers are defeated |
| Resurrection | Configure limited boss revivals |
| Combat restrictions | Control PvP, outside damage and applicable arena commands |
| Environment | Optional block, explosion, fluid and piston protection |
| Spectator mode | Allow players to watch configured encounters |
| Time & weather | Customize the visuals for participating players |
| Schedule | Restrict encounters to selected opening hours |
| Debugging | Check live encounter status, readiness and capacity |

Arena abilities are configured on the boss model, not in the arena rules menu.

</details>

<details>
<summary><strong>⚔️&nbsp; Boss AI, Combat & Phases</strong></summary>

Design encounters that change as the boss loses health.

Configure up to eight phases with descending health thresholds and select the available phase settings, including health restoration, immunity, damage and speed multipliers, music, summons and optional console commands.

Use the mob editor's phase appearance settings to assign an already imported model and an existing transition clip for each phase.

### Combat controls

- Target selection preferences, such as nearest, highest-damage or low-health participants.
- Movement, attack priority and ability conditions.
- Damage resistances, critical attacks and configurable weak points.
- Shield and stagger settings, potion-related resistances and elemental damage modifiers.
- Damage-based contribution tracking and rankings.
- Skill animation, damage timing, cooldowns and phase restrictions.

Arena bosses select eligible participants and check a skill's configured range, activation conditions and availability before casting. Projectile and beam behavior checks obstacles and arena bounds. Movement and available attack choices depend on the mob's configuration and movement mode; range is not unlimited.

Use only trusted administrator-defined console commands in phase settings or the mob's local YAML reward configuration. Imported boss packs cannot include executable reward commands.

</details>

<details>
<summary><strong>✨&nbsp; Creating Custom 3D Abilities</strong></summary>

BobMob separates a skill's visual asset from its gameplay behavior.

You supply the visual model, choose the attack behavior and define its damage, range, timing and other settings independently.

### Add your first ability

1. Create a 3D effect model in Blockbench, or prepare a transparent PNG texture.
2. Save it as an identifier such as `arcane_orb.bbmodel` or `arcane_orb.png`.
3. Place it in `plugins/bobmob/content/mob-skill/`.
4. Wait for the asset scan and resource pack refresh.
5. Run `/bobmob` → **Mobs** → choose the boss → **Boss Skills**.
6. Left-click the asset to enable or disable it for this boss. Enabled assets glow in the menu.
7. Right-click the asset to open its settings.
8. Choose the attack behavior and adjust the parameters.
9. Use the harmless visual preview from inside a ready, enabled arena, then test the real attack in a fight.

### Available attack behaviors

| Behavior | Description |
| --- | --- |
| Leap to target | Move toward the target and perform an impact attack |
| Jump and slam | Jump, hold briefly in the air and strike the ground |
| Cast a spell | Launch a moving custom projectile |
| Dash forward | Charge through a configurable path |
| On melee hit | Trigger a visual ability on a normal melee hit |
| Beam | Project a custom beam toward the target |
| Vortex | Move a tornado-style effect through the arena |
| Shockwave | Expand an area of damage around the origin |
| Ground spikes | Raise visual objects along an attack path |
| Meteor | Drop visual attacks at target positions |

### Skill parameters

Depending on the selected behavior, configure damage, travel range, hit diameter, vertical hit limit, movement speed, cooldown, activation distance, chance, priority, health conditions, required player count and permitted boss phase.

Visual scale, rotation, positioning, effect duration, animation, sound and impact timing can be configured independently of damage.

Other applicable options include jumping, falling, horizontal and vertical knockback, pulling, freezing movement, repeated hits and piercing players.

**Custom skill visuals are not bundled or generated automatically.** The catalog lists successfully imported PNG and compatible cube-based BBModel assets only. An imported skill is inactive for a mob until enabled (or activated in its imported configuration). An empty asset folder means an empty skill menu. A compatible boss pack can include both its visuals and enabled skill settings.

Custom boss skills run during arena encounters, not ordinary manual mob spawns.

</details>

<details>
<summary><strong>🏹&nbsp; Projectile Patterns & Homing Attacks</strong></summary>

Open a projectile's settings in **Boss Skills** and select **Shot pattern**.

| Parameter | Available range |
| --- | --- |
| Simultaneous projectiles | 1–9 |
| Spread angle | 0–180 degrees |
| Burst count | 1–12 |
| Burst interval | 2–40 ticks |
| Sweep angle | 0–180 degrees |
| Homing | On or off |
| Homing turn rate | 1–20 degrees per tick |

Create fan-shaped volleys, consecutive bursts, sweeping fire or projectiles that follow a selected target. Enable piercing for projectiles that should continue after hitting an eligible player.

For example, configure a spread of three projectiles, two consecutive bursts and a 40-block movement range. Adjust the projectile's speed and activation distance so the attack can actually reach players.

Each projectile's travel distance is bounded, and solid obstacles or arena boundaries can end its movement. The number of active visual effects also depends on the server's configured display limits.

</details>

<details>
<summary><strong>🪽&nbsp; Flying Bosses</strong></summary>

Create a flying boss using your own dragon, bird, floating creature or other model.

### Setup

1. Enable Boss on a hostile mob and assign it to an arena.
2. Open **Mobs** → choose the boss → **More mob settings** → **Flying boss settings**.
3. Enable **Advanced flight**.
4. Set the minimum and maximum height above the ground.
5. Select the horizontal and vertical flight speeds.
6. Choose a flight behavior and assign the animation clips.

### Movement and combat

- Orbit around players, fly in a zigzag pattern or hover and follow.
- Use separate movement behaviors for different boss phases.
- Check terrain, walls, ceilings and arena boundaries.
- Cast model-based spells and beams from the air.
- Dive toward a target, slam the ground or bombard player positions.
- Allow melee where the actual hit distance permits it.
- Configure landing at a health threshold or after damage.
- Hold the boss in the air while a configured ability is being cast.

Assign the existing flight, wing-flap, hover, dive, takeoff and landing clips. Hover can use a suitable glide animation; this version has a hover animation slot rather than a separate glide controller. Provide a spacious arena with enough vertical clearance. Flight uses collision checks and local steering, not unrestricted three-dimensional pathfinding through complex structures.

</details>

<details>
<summary><strong>🪱&nbsp; Burrowing Bosses & Underground Ambushes</strong></summary>

Design subterranean bosses such as giant worms or burrowing monsters.

### Setup

1. Create or import a model with appropriate underground movement and attack animations.
2. Add the model as a hostile boss and assign it to an arena.
3. Open **More mob settings** → **Burrowing boss settings**.
4. Enable burrowing and choose the movement behavior.
5. Configure allowed ground blocks, emergence distance, immunity, timers and attack timing.
6. Assign dive, underground, emergence, surface idle and attack animations.

### Movement modes

| Mode | Behavior |
| --- | --- |
| Chase | Follow players using simulated underground movement |
| Orbit | Circle before approaching a target |
| Ambush | Seek a position close to or under a player |
| Hidden teleport | Dive, disappear, relocate near a target and emerge with an animation |
| Surface | Remain above the ground |

For a stationary worm-style fight, select hidden teleport and configure its bite range. The boss stays in place while fighting on the surface and dives again when it needs to reposition.

Configure underground immunity, visual depth, surface duration, emergence area damage, biting, earthquake attacks, launch strength, repeated eruptions, phase-specific behavior and animation-related hit timing. In hidden teleport mode the model stays invisible during relocation; visible underground travel is only relevant to the other movement modes. For poison projectiles, import and enable a suitable projectile asset, then assign it in the burrowing settings.

Underground movement is simulated without excavating or replacing real terrain. The underlying entity is managed separately from the underground model. The arena must provide permitted ground and safe emergence positions.

Advanced flight and burrowing are mutually exclusive for a single boss.

</details>

<details>
<summary><strong>🎁&nbsp; Loot, Rewards & Player Progress</strong></summary>

Set up random loot pools and participation rewards without writing a separate reward plugin.

Configure:

- Seven configurable item reward slots per mob, with chances and amount ranges.
- Experience rewards, personal loot or shared physical drops.
- Optional rare-drop announcements.
- First-clear rewards and difficulty bonus rewards.
- Damage rankings, top-three rewards and eligibility rules.
- Daily and weekly personal reward limits.
- Optional delayed reward delivery after the death animation.
- A personal virtual reward chest through `/bobmob rewards`.

BobMob can also work with BobItem-defined custom items or a configured economy command when those systems are available.

Test your chosen contribution, cooldown and reward settings with multiple players before enabling important rewards on a public server.

</details>


### 🌍 World content

<details>
<summary><strong>🐾&nbsp; Wildlife, Pets, Mounts & Variants</strong></summary>

BobMob is not limited to bosses.

Use the mob editor to create creatures with custom health, behavior, natural spawn rules and appearance.

Explore settings for herds, day/night activity, territorial behavior, fleeing, friendly or hostile models, rarity, level ranges, biome-specific appearances, breeding and baby models.

### Pets

Enable taming for a suitable non-hostile, non-boss mob, configure its bait and any tame permission or HP condition, then place it in the world. Players can use the pet interface with `/pet` after acquiring a pet.

Available options depend on the configured creature and include following, waiting, guarding, roaming, feeding, breeding and managing its bag.

### Mounts

Enable riding and configure mount speed in the appropriate mob settings. With a suitable adult pet nearby, open `/pet`, select the pet and choose the ride option. Choose a base entity and model size that are suitable for riding.

Normal wildlife and pet data are stored separately from temporary arena encounters.

</details>

<details>
<summary><strong>📅&nbsp; World Events & Schedules</strong></summary>

Open `/bobmob` → **Arenas & Events** → **World Events**.

Select a ready arena, choose an event type, then set the interval, duration and announcement timing. You can also start an event manually.

Available event types include world boss encounters, blood moon, invasions, rare hunts, seasonal hunts and meteor events.

Announcements can inform the server that an event is available. With a configured arena entry point, eligible players can travel to the event and participate.

Events are opt-in, and normal arena readiness, cooldown and access settings still apply.

</details>

<details>
<summary><strong>📦&nbsp; Boss Pack Installation, Export & Updates</strong></summary>

BobMob lets creators package models, animation data, mob configurations, visual skills and compatible custom sounds together in portable ZIP archives.

### Install a pack

1. Obtain a BobMob-compatible mob or boss pack from a trusted creator.
2. Place the ZIP, without extracting it, in `plugins/bobmob/packs/`.
3. Wait for BobMob to scan the archive and rebuild the resource pack if necessary.
4. Check the console or package manager for the result.
5. Open the imported mob in the GUI, then configure its arena.

A successful archive is moved to `packs/installed/`. Different files sharing the same destination name can cause a conflict; BobMob does not blindly overwrite an existing different file.

### Supported archive structure

```text
guardian-pack.zip
├── pack.yml
├── models/
│   └── forest_guardian.bbmodel
├── mobs/
│   └── forest_guardian.yml
├── mob-skill/
│   └── guardian_orb.bbmodel
└── sounds/
    └── guardian_roar.ogg
```

At least one model file is required. Include configuration, skills and sounds as needed. The optional `pack.yml` describes the pack, version, creator and dependencies. An optional `bobmob/` archive root is also accepted. Archives are limited to 64 MiB (compressed and extracted content), 192 entries, 16 MiB per model/asset and 1 MiB per mob YAML. Use lowercase identifiers (1–48 characters: letters, digits, dashes or underscores).

### Export or manage a pack

Use `/bobmob export forest_guardian` or the export option in the mob editor. The generated ZIP is placed in `plugins/bobmob/exports/`.

The package manager provides installation status, update, disable, restore and archived removal controls, subject to compatibility and file-ownership checks.

Pack updates belong in `packs/updates/` using the filename shown by the package manager. Back up existing content before updating.

Exports are designed to move compatible model content and settings between servers, not player data, arena locations or executable reward commands.

Only distribute models, textures, animations and sounds that you are authorized to share.

</details>


### ⚙️ Server administration

<details>
<summary><strong>🌐&nbsp; Automatic Resource Pack & HTTP Setup</strong></summary>

BobMob compiles supported models, textures, skill assets and sounds into a Minecraft resource pack. It generates the pack again when relevant assets change and offers the updated pack to players.

The generated ZIP is stored at `plugins/bobmob/data/resourcepack/bobmob.zip`.

### Local test server

The default HTTP configuration uses a local-only address on port 8163. This works for suitable local testing but is not a public-server configuration.

### Public server

Configure the resource pack URL so that Minecraft clients can reach it from outside the server.

Example for a self-hosted test deployment (replace the example hostname with your own reachable address):

```yaml
http: true
bind: 0.0.0.0
port: 8163
url: http://example.com:8163/bobmob.zip
requireResourcePack: true
```

Configure the necessary firewall and hosting rules. For production, use a suitable HTTPS hosting or reverse-proxy setup. Alternatively, host the generated ZIP separately, set `http: false` and configure the reachable URL, keeping the externally hosted file up to date with BobMob's generated pack. Restart the server after changing the HTTP bind address or port.

If you require the resource pack, players who cannot load it may be disconnected. Ensure the URL works externally before enabling it on a public server.

Run `/bobmob packcheck` for a server-side HTTP and hash check. Run `/bobmob pack` to request the current pack again in-game. A successful server-side check does not replace a real external-client download test.

</details>

<details>
<summary><strong>⌨️&nbsp; Commands & Permissions</strong></summary>

### Administrator commands

| Command | Description | Permission |
| --- | --- | --- |
| `/bobmob` | Main administration panel | `bobmob.admin` |
| `/bobmob settings` | Settings panel | `bobmob.admin` |
| `/bobmob arenas` | Arena manager | `bobmob.admin` |
| `/bobmob arenas create <id>` | Create an arena | `bobmob.admin` |
| `/bobmob arenas cancel` | Cancel the current selection | `bobmob.admin` |
| `/bobmob spawn <id>` | Manually spawn a mob | `bobmob.spawn` |
| `/bobmob list` | List loaded models | `bobmob.view` |
| `/bobmob export <id>` | Export a compatible mob pack | `bobmob.admin` |
| `/bobmob pack` | Request the resource pack | `bobmob.pack` |
| `/bobmob packcheck` | Check resource pack connectivity | `bobmob.admin` |
| `/bobmob perf` | Show performance measurements | `bobmob.view` |
| `/bobmob reload` | Reload BobMob settings and refresh content | `bobmob.reload` |
| `/bobmob clear` | Open a confirmation to clear active wild mobs | `bobmob.clear` |

The administrator permission also grants access to these management commands. Management permissions default to operators.

### Player commands

| Command | Description | Permission |
| --- | --- | --- |
| `/pet` | Open the pet menu | `bobmob.pet` |
| `/bobmob enter <id>` | Travel to a configured arena entry | `bobmob.arena.play` |
| `/bobmob leave <id>` | Exit an arena or spectator mode | `bobmob.arena.play` |
| `/bobmob watch <id>` | Watch an arena | `bobmob.arena.play` |
| `/bobmob rewards` | Claim personal arena rewards | `bobmob.rewards` |

Arena travel and access requirements must be configured before players use the arena commands. Player permissions default to true and can be managed using your permissions plugin.

</details>

<details>
<summary><strong>🔌&nbsp; WorldGuard, PlaceholderAPI & BobItem</strong></summary>

BobMob is designed for Paper. These integrations are optional; you do not need to install all of them to use the core plugin.

- **WorldGuard:** Supports relevant region checks for mob spawning and damage in supported contexts. Arena protection is not a replacement for every WorldGuard feature.
- **PlaceholderAPI:** Exposes model, active mob and arena information for compatible plugins.
- **BobItem:** Allows configured custom items to be included in supported rewards when BobItem is installed.

### Example PlaceholderAPI placeholders

| Placeholder | Value |
| --- | --- |
| `%bobmob_models%` | Number of loaded models |
| `%bobmob_active_mobs%` | Number of tracked active mobs |
| `%bobmob_arenas%` | Number of arenas |
| `%bobmob_arena_guardian_players%` | Participants in the arena with ID guardian |
| `%bobmob_arena_guardian_kills%` | Arena kill count |
| `%bobmob_arena_guardian_state%` | Arena state |
| `%bobmob_arena_guardian_respawn%` | Remaining respawn time in seconds |

Replace `guardian` in the arena examples with your own arena ID.

Economy rewards can use a server-configured command provided by an installed economy implementation.

</details>

<details>
<summary><strong>📊&nbsp; Files, Data & Performance</strong></summary>

### Content directories

All paths below are relative to `plugins/bobmob/`.

| Path | Purpose |
| --- | --- |
| `config.yml` | Global settings |
| `content/models/` | Blockbench mob models |
| `content/mobs/` | Mob and boss configurations |
| `content/mob-skill/` | Custom skill visuals |
| `content/sounds/` | OGG sound assets |
| `content/languages/` | Translation files |
| `content/arenas.yml` | Arena configurations and statistics |
| `packs/` | Incoming boss and mob ZIP packs |
| `packs/installed/` | Installed archives |
| `exports/` | Exported mob packs |
| `data/` | Persistent wildlife, pets, rewards and plugin data |
| `data/resourcepack/` | Generated resource pack |
| `backups/` | Backup files |

### Performance controls

BobMob includes configurable update intervals, distance-based animation optimization, optional adaptive TPS protection, arena boss/minion limits and custom-skill display limits.

Open **Settings** → optimization and statistics to inspect the active workload. The `/bobmob perf` command reports tracked mobs, model parts and update timings.

Complex models can require many ItemDisplay entities. Keep cube counts reasonable, avoid unnecessarily large simultaneous encounters and measure your real workload before raising any limits.

SQLite is used for persistent wildlife records; other plugin data is stored in the relevant configuration and data files. Back up the entire plugin directory before updates or migrations.

</details>

<details>
<summary><strong>❓&nbsp; Troubleshooting & FAQ</strong></summary>

**Why can I not see my model?**

Check that Minecraft loaded the resource pack, the client's version is supported and the server pack URL is available to the client. Use `/bobmob packcheck` and examine the console for model import errors. Check that the source model has embedded textures.

**Why is the skill menu empty?**

Add a supported PNG or cube-based BBModel to `content/mob-skill/`. Mob models and skill visuals are stored in different folders.

**Why does the boss not use special skills?**

Enable the skill for that boss, choose a valid attack behavior, and assign the boss to an enabled arena. Check range, speed, cooldown, player count, phase, health thresholds and asset validity. A manually spawned mob does not start an arena encounter.

**Why does the boss not spawn?**

Check its hostile and boss flags, the arena boundaries, its spawn position, the enabled state, cooldown and participant requirements. Make sure the area is loaded and the difficulty permits hostile mobs.

**Why does an imported ZIP stay in the packs folder?**

Check the console for invalid archive paths, missing dependencies, unsupported assets, duplicate identifiers or files that would overwrite existing content. Resolve the conflict before refreshing the pack.

**Why is my flying or burrowing boss not moving correctly?**

Check its enabled arena, movement mode, animation mappings, allowed terrain, permitted heights and target distances. Provide open space for flight and safe, permitted emergence locations for burrowing.

**Can I use assets from other mods or model packs?**

Import only supported, cube-based Blockbench `.bbmodel` files with embedded textures. Native models from other mods must be prepared separately; this release does not include a conversion tool or import an external mod's AI, animation controllers or rendering code. Import and distribute only content you are authorized to use.

**Does BobMob support other server platforms?**

BobMob 1.0 targets Paper (API 26.3.build.273-stable) and Java 25. Other server implementations and Minecraft versions are not claimed as supported by this release.

</details>

<p align="center">
  <a href="https://github.com/BiloliB/BOBMOB">GitHub repository</a> &nbsp; • &nbsp; <a href="https://github.com/BiloliB/BOBMOB/releases/tag/boss-packs-v1.0">Boss pack downloads</a>
</p>

