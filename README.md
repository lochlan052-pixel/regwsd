# Coconut Client 2.3 (Fabric, Minecraft 1.21.11)

Client-side utility mod for private servers that allow cheats. 71 modules in 8 categories, all with settings.

## Build
Put the CONTENTS of this folder at the top level of your GitHub repo (build.gradle must sit next to .github and src).
Actions -> build -> Run workflow -> download the `coconut-client` artifact. Use the jar without `-sources` plus Fabric API.

## The new menu: Coconut Hub (Right Shift)
A completely new layout: one floating glass panel over the space background.
- Left rail: Home, the 8 module categories (with on/total counts) and tools (Block ESP, Keybinds, HUD Editor, Themes, Statistics, Notifications, Library). A pill slides between tabs.
- Modules are cards. Left click = toggle, right click = open the settings drawer, middle click or the star = pin to Home.
- Settings drawer slides in from the right: switches, sliders (drag, right click resets), segmented mode pickers, colour palettes with R/G/B sliders, key capture, Reset module, Expert toggle.
- Search box (Ctrl+F) on module pages, plus All / On / Off filter.
- Block ESP tab: every block in the game in a searchable list. Click blocks to tick them, presets for Ores / Valuables / Storage, Clear, and "Add shown" for whatever your search matches. Open "ESP settings" for range, fill, outline, tracers and colours.
- HUD Editor is a mini screen: drag widgets where you want them.
- Themes: 5 presets, copy/paste theme code, colours, radius, effects.
- UI Scale and Custom Font (Inter) are in the ClickGUI module settings. Custom Font is OFF by default (the menu uses the normal Minecraft font); turn it on to try Inter.

Font: Inter (SIL Open Font License 1.1), subset to plain TrueType and bundled in `assets/coconut/font/`. If it ever fails to load, the menu falls back to the normal Minecraft font by itself.

Config: `config/coconut.json`. Statistics stay on your computer.
Chat commands: `.help`, `.friend`, `.wp`, `.macro`, `.toggle`, `.profile`.

## 2.3
Menu restyle: anti-aliased rounded shapes (no stair-stepped corners), round planet-style logo and category dots, drawn icons instead of letters, frosted-glass depth with nebula glow inside the panel, smoother slider fills.

## 2.4: module rework
- CrystalAura: picks spots by estimated damage (distance, line of sight, difficulty, armor). New settings: Place/Break Range (capped to your real reach), separate Place/Break delays, Min Target Damage, Max Self Damage, Anti Suicide, Smart Break, Target Priority, Auto Switch/Switch Back, Rotate, Swing. Damage is an estimate (no enchantments/effects/shields). Placement now needs one free block above the base, like the real game.
- ChestESP: double chests are one box, boxes match the real chest size, list refreshes every 5 ticks (no ghosts), per-type toggles, fill/outline opacity, distance limit and fade, custom colour, tracers.
- BlockESP: per-chunk cache scanned a few chunks per tick nearest-first, hits re-checked against the world (no ghost boxes), nearest boxes kept when over the cap, ore colour palette, Max Distance, opacity, fade.
- ChunkFinder (replaces ChunkScanner): counts a chosen block or containers per chunk, flags chunks at your threshold, outline + beam + boxes, status panel showing scanned vs loaded chunks, alerts, optional waypoints. It only reports blocks in chunk data your client has loaded; unloaded chunks are never scanned or guessed, and a server that hides or fakes blocks can hide targets.
- Not compiled or tested in-game here. Please test and send any build errors.

## 2.5: Krypton-style windows menu, Freecam, ChunkFinder scoring
- Menu (Right Shift) now opens in Windows view by default: one draggable window per category, rows with a left accent bar and a switch, left click toggles, right click expands the module's settings inline (sliders, switches, dropdowns, RGB sliders plus HEX field, keybind button, reset). Right click a title bar to collapse a window. Window positions are saved. "Hub view" (top right) opens the older panel with Keybinds, HUD Editor, Themes, Statistics, Notifications and Library; ClickGUI > Start In picks which view opens first.
- Block ESP: the separate tab is gone. Open Block ESP's settings and the searchable multi-select block list is right there, with Ores / Valuables / Storage / Clear presets and a colour dot per block (click to cycle, right click to go back). Choices and colours are saved.
- ClickGUI customisation: accent and second accent, background, module background and text colours (RGB sliders or HEX), UI scale, opacity, corner radius, animation speed, toggle style (pill or square), slider style (rounded or flat), shadows, backdrop dim, custom font toggle. There is NO real background blur (no safe way to do it in this version), so "Backdrop Dim" darkens the scene instead.
- Freecam: moves and turns every frame with acceleration and deceleration. Settings: Speed, Vertical Speed, Sprint Boost and Boost Multiplier, Acceleration, Deceleration, Camera Smoothing, Mouse Sensitivity, Collide With Blocks, Freeze Character. Uses your normal movement keys. Your character's view is restored when you turn it off.
- ChunkFinder: new Base Evidence Score mode. Each chunk gets a 0-100 EVIDENCE SCORE built from things players build (shulker boxes, beacons, ender chests, containers, hoppers/droppers/pistons/furnaces, concrete and stained glass, lighting, farmland, obsidian), each with a weight and a cap, every indicator toggleable. This is a ranking, NOT a probability: nothing is calibrated against real data. Villages, mineshafts and strongholds can raise a score, and servers that hide or fake blocks can hide a base. It only reads loaded chunks. Colour bands are fully editable (Band Count 2-8, each band's From score and RGB). Also: outline thickness, fill, labels (size and colour), scan and render distance, sensitivity, alert minimum, status panel that shows the evidence behind the top result.
- ChestESP: per-type colours, outline thickness, distance labels, container names, label size. BlockESP: outline thickness, distance and name labels, per-block colours.

Not tested in-game (nothing here could be run in Minecraft): everything above. See the notes in the chat.

## 2.6: menu performance fix
The 2.5 menu could drop to about 4 FPS. Cause (my diagnosis, not measured in-game): every rounded corner was drawn as hundreds of tiny rectangles, and newer Minecraft slows down as the number of rectangles per frame grows.
- Rounded shapes now merge identical rows (about a dozen draw calls instead of hundreds); soft edges only on large shapes.
- Circles, gradients, shadows and glows use far fewer pieces.
- Settings lookups, text objects, text widths and shortened labels are cached.
- New ClickGUI setting **Performance Mode**: Auto (switches to low detail by itself when the menu runs under about 22 FPS), Normal, Low. Low detail removes shadows, glows, planets, shooting stars, click effects and anti-aliased edges.
- Not tested in Minecraft (nothing here was compiled or run). If it is still slow, set Performance Mode to Low and tell me.

## 2.7: PvP overhaul
Not compiled or run in Minecraft; the in-game behaviour below is what the code is written to do.
- **KillAura** rewritten: Priority (Distance/Health/Armor/Angle), Sticky or Switch targeting, FOV, Through Walls (line-of-sight check), Hit Invisible, Ignore Teammates, Min Charge %, Extra Delay, Rotate (Off/Smooth/Snap) with speed and aim point, Criticals "Wait For Fall" with a timeout, Only With Weapon, Shield Break (swaps to an axe when the target is blocking), Pause While Eating, Only While Holding Attack, Multi Hit (up to N targets), Stop Below My Health, Swing Arm.
- **TriggerBot**: reaction delay, min charge, crit waiting, weapon check, shield break, teammate check.
- **AimAssist**: FOV, smoothing, speed cap, aim point, vertical toggle, deadzone, wall check, weapon check.
- **AutoTotem**: refills instantly after a pop, Fall Safety, optional idle off-hand item (Shield / Golden Apple / Crystal).
- **AutoClicker** (weapon check, target filter), **Velocity** (Reduce or Jump Reset, chance), **AutoWeapon** (switches to a Mace while falling), **WTap** (tap length).
- New: **AutoPot** (splash Healing at your feet; matches the English item name), **AutoGap**, **AutoShield**, **BowAim** (drop and movement prediction, optional auto release), **TargetStrafe**, **EscapePearl**.
- Still not included: anything that hides the client from anti-cheat or bypasses it.

## 2.8: drop-down settings, MaceKill, more SMP PvP modules, new XRay
Not compiled or run in Minecraft.
- **Menu**: in the windows view, a module's settings are now grouped into drop-downs (click a group header to open or close it). Combat modules, XRay and the other PvP modules have hand-made groups; big modules without groups get an "Appearance" group automatically. Advanced settings are a group too. The Hub view still lists settings flat.
- **MaceKill**: before a mace hit it sends fake up-and-down movement packets so the server counts a long fall even from the ground. Works through KillAura, TriggerBot, AutoClicker and (optionally) your own clicks. If the hit does not land you take the fall damage, so it skips blocking targets and low charge.
- New: **Surround** (obsidian around your feet), **AutoWeb** (cobweb under the nearest player), **AutoRefill** (refills empty hotbar slots with PvP items), **PvpAlerts** (enemy near, low totems, low health).
- **XRay** rewritten: cached long-range ore scan (up to 12 chunks, a few chunks per tick), 12 ore kinds including nether quartz, nether gold and spawners, brighter fill, thicker outline, labels, tracers, Min/Max Y, and a Night Vision option so caves are not black. Terrain itself still stays solid: true see-through terrain needs a world-rendering patch that this client does not contain.

## 2.9: CombatHUD
Not compiled or run in Minecraft. New HUD module **CombatHUD** (on by default, right side of the screen, draggable in the HUD Editor): armour pieces and held weapon / off hand with durability (percent or left/max, bar, flashing warning below a chosen percent), health with absorption, hunger, and counts of totems, golden apples, end crystals and ender pearls. Every part can be switched off in its settings.

## 3.0: PvP feedback
Not compiled or run in Minecraft.
- **DamageIndicators**: floating damage (and optional healing) numbers above players.
- **TargetESP**: highlights the player you are fighting, green when healthy and red when low, with pulse, tracer and thickness options.
- **MiddleClickFriend**: middle click a player to add or remove a friend; friends are skipped by all combat modules.
- **KillAura**: new "Ignore Fake Players (NPCs)" (skips players that are not in the server's player list).
- **CrystalAura**: new "Pause While Eating".
