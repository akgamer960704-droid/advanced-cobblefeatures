# Advanced CobbleFeatures

**By Xotic Studioz**  
**Platform:** Minecraft `1.21.1` • NeoForge `21.1.x` • Cobblemon `1.8+`

Advanced CobbleFeatures is a seamless, conflict-free addon for **Cobblemon 1.8 and above** that upgrades both the **PC Storage System** and the **Pokédex** while remaining 100% compatible with third-party Cobblemon addons, Fakemon datapacks, and GUI resource packs.

---

## Features

### PC System Overhaul
- **Multi-Channel PCs (Up to 50 Pages / 1,500 Pokémon per Channel):** Create unlimited separate PC channels (e.g., *Fakemon*, *Legendaries*, *Mythicals*, *Shinies*). Your `Main PC` stays mapped directly to Cobblemon's native PC store so Pasture Blocks, trades, catch overflow, and other addons keep working seamlessly.
- **Scrollable Color-Coded Channel Dropdown:** Top-anchored Cobblemon-styled dropdown bar with mouse-wheel scrolling, channel creation, editing, up/down reordering, and safe deletion (blocks deleting Main PC or non-empty channels).
- **Per-Channel Custom UI Color Themes:** Pick a preset swatch, enter any custom Hex color (`#RRGGBB`), or use *Vanilla / Resource Pack* mode. The entire PC interface automatically adopts the active channel's color with contrast-aware highlights and text.
- **Quick "Move to Channel..." Inside the PC:** Transfer Pokémon directly between channels (including Main PC ↔ Custom Channels) with a single click or `Shift + Right-Click` via atomic server-side moves.
- **Last Channel & Page Memory:** Closing and reopening the PC returns you to the exact channel and page you were last viewing, and each channel remembers its own last visited page independently across sessions.

### Pokédex Overhaul
- **Flattened Form Entries (`0001`, `0001a`, `0001b`…):** Removes form-cycling arrows and expands all registered forms (**Regional, Mega, Gigantamax, Battle forms, and custom addon forms/models**) directly after their base species before the next national dex number.
- **Form, Classification & Source Addon Filters:** Filter entries by Form Type (`Base`, `Regional`, `Mega`, `Gmax`, `Battle`, `Custom`), Rarity (`Legendary`, `Mythical`, `Ultra Beast`, `Paradox`), or **Source Mod / Datapack** dynamically detected across all installed addons.
- **All Entries Unlocked to View by Default:** View full 3D models, names, stats, abilities, moves, and bios immediately without altering your true Seen/Caught progress (configurable).
- **Caught-Only Pokéball Marker:** The top-right Pokéball badge appears **only** on Pokémon you have actually caught.
- **Special "Unregistered" Category:** Automatically detects any addon or Fakemon species missing a Cobblemon Pokédex entry and lists them in a dedicated `Unregistered` page.
- **Admin-Only Custom Bio Editor (Pencil Icon):** Click the pencil icon in the Entry bio panel to write custom bios (especially for unregistered addon Pokémon). In multiplayer, **only Server Admins (OP Level 2+)** can edit bios, and changes sync live to all players.
- **Form & Rarity Badge Icons:** Pixel-art icons with hover tooltips indicating Mega, Gmax, Regional, Battle, Custom, Legendary, Mythical, Ultra Beast, Paradox, and Addon origin.
- **1-Click Vanilla Dex Switch:** Flip back to Cobblemon's vanilla `PokedexGUI` at any time for seamless compatibility with other UI mods.

---

## Commands

| Command | Permission | Description |
| :--- | :--- | :--- |
| `/acf pokedex reset [player]` | Self (OP 2 for others) | Resets all Seen and Captured Pokédex entries **without deleting any Pokémon** in your party or PC. |
| `/acf pokedex scan [player]` | Self (OP 2 for others) | Scans your Party, Main PC, and **all Custom PC Channels**; grants the Caught Pokéball mark only to Pokémon you currently own and removes the mark from any species/form you no longer hold. |
| `/acf pokedex setbio <key> <text>` | OP Level 2 (Admin) | Sets a custom Pokédex bio from chat/console. |
| `/acf pc list` | Everyone | Lists all your PC channels, box counts, and stored Pokémon counts. |
| `/acf pc channel create <name> [hex] [boxes]` | Everyone | Creates a new PC channel (up to 50 boxes). |

*(Alias: `/cobblefeatures`)*

---

## How to Compile on GitHub (No Local Setup Needed)

1. Create a new repository on GitHub (e.g., `Advanced-CobbleFeatures`).
2. Extract this `.zip` and upload all files (including `.github/workflows/build.yml`) to the repository root.
3. Open the **Actions** tab on GitHub — the **Build Advanced CobbleFeatures** workflow runs automatically using JDK 21 + Gradle 8.11.1.
4. Once green, click the workflow run and download the **`AdvancedCobbleFeatures-neoforge-1.21.1`** artifact `.zip` containing your ready-to-play `.jar`!
5. *(Optional)* Push a version tag like `v1.0.0` to publish an automatic GitHub Release with the `.jar` attached.
