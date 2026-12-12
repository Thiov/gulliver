# Changelog

## 1.7.0

### For other mods

- **Scale Frame API** (`gulliver.api.ScaleFrame`): a mod that simulates a resized body in a scaled coordinate frame (for example a mod that moves a 1/8 body as a full-size body in a world 8 times larger) installs a provider with `ScaleFrame.setProvider(entity -> scale)`. While a frame is active for a body, Gulliver's movement rules use the residual size `size / frameScale` (`ScaleFrame.residualSize(entity)`), so the body isn't scaled twice: walk, fly and swim speed, the sprint-jump boost, jump power, step height, the terminal fall speed of small bodies, tiny wall climbing and rope climbing, gliding, rafting, updrafts, the soul sand, snow and carpet speed factors and a ridden small animal's hop. Everything about the body itself keeps the real size: dimensions, damage dealt and taken, fall damage and its threshold, knockback, pushing, health, hunger, reach, carrying, trampling, breath, sounds and rendering. Gulliver has no size-proportional movement attribute modifiers (its size modifiers are reach, health and armor), so nothing stays on the entity that would scale inside a frame. Without a provider nothing changes.
- **Item Scale API** (`gulliver.api.ItemScale`): a mod with items of other sizes (for example 1/8 or 2x items) installs a provider with `ItemScale.setProvider(stack -> size)`, and a rule for which stacks a body can hold at all with `ItemScale.setHolding((holder, stack) -> ...)` (a separate interface, so a provider written for the first version keeps working; a rule that throws counts as "can hold"). Gulliver's tiny tools then go by the holder's size next to the item (`holder size / item size`) and only work with a stack the holder can hold: paper glides below 0.3 (a normal sheet carries a 1/8 player as always, a 1/4 sheet does not), a lily pad is a raft below 0.3 and an umbrella up to 0.5, string is a climbing rope below 0.3 and a lead from 0.3 up to 2.4, and holding a slime ball (sticky climbing) or something pointy (a tiny's weapon and tool privileges) needs a stack the holder can hold. Bows, crossbows and tridents draw at the holder's size next to the weapon too, so a 1/8 player draws a 1/8 bow like a normal player draws a normal bow. The arm raised for an umbrella or a glider is the one holding the item that counts. Without a provider and rule every item is size 1 and holdable, and nothing changes.

### New

- **New mod icon**: a blocky head next to a small copy of itself.
- **Giants don't feel spines** (#41): from size 4 cactus and sweet berry bushes can't hurt you any more; fire, lava and magma still do. The size is a setting (`general.prickProofSize`, also in the settings screen; 0 turns it off).
- **Classic small falls** (#25): an option (`general.classicSmallFalls`, also in the settings screen, off by default) brings back the original 1.6.4 mod's fall damage for small bodies, where a tiny is hurt by any fall of a little more than a block (at 1/8, from 1.14 blocks; the 1.6.4 rule: the fall past the size's threshold times the square root of the size, rounded up).

### Fixed

- **Fishing line at any size** (#37): the line started where a normal player's rod tip would be, so a giant's came out of its chest and a tiny's from beside it. It now starts at the rod tip in the hand at every size, in third person and in first person, with the classic and the proportional held-item look (1.21.1 and newer).
- **Arrows stuck in a giant** (#35): arrows and bee stingers stuck in a player were drawn at the body's size, so a skeleton's arrow in a giant was a giant's arrow. They keep their own size now; on a tiny they grow at most to twice the body's proportion, so a normal arrow doesn't bury it.

### Compatibility

- **Cinematic Belongings 1.6.0** (#36): Gulliver's hook into its mouse picking no longer matches Belongings 1.6.0 and stopped the game when the bag first opened. Gulliver's mixins into other mods now live in their own mixin config, which is not required: when another mod changes a method Gulliver hooks, that hook is left out with a warning in the log instead of crashing, and the bag hooks are ordered so whatever is left still fits together. Hooks that read a method's arguments no longer fail when an argument is missing.
- **Sable and other mods hooking the same calls** (#38): the sprint dust and two render hooks (a monster's eating pose, the first-person held item on 26.3) wrapped vanilla calls in a way that let only one mod have them, so Sable's own hook on sprint particles was skipped. They now chain with other mods (MixinExtras); Forge 1.20.1, NeoForge 1.20.1 and Forge 1.21.1, which ship without MixinExtras, keep the old way for the sprint dust.
- **Pressure plates and other mods**: tinies are now taken out of the game's own count of bodies on a pressure plate, where Gulliver used to replace that count with its own. The result is the same, and mods that change how a plate finds bodies (for example small and large plates) keep working with Gulliver installed.

## 1.6.0

### New

- **Pick your starting size** (#32): the first time a player joins a world (a new one, or one they already played on), a screen lets them pick the size they start at, once, with no operator rights or cheats needed. It shows your own player model to scale next to a grass block and a ruler of blocks, gliding between sizes as you pick, with how tall you'd be and what that size is good and bad at. Mouse or keyboard (arrows/Tab, Enter). By default the choices are Tiny (⅛×), Normal (1×) and Giant (8×); modpacks and servers set their own in `starterSize.choices` (names like `tiny`, `big`, `giant` are translated, anything else is shown as written, up to 6), can add a slider for any size (`allowCustom`, inside `customMin`/`customMax`, by default the player size limits) and decide whether players may close it and pick later (`allowLater`, then `/gulliver starter` opens it again). With `allowRepick` on (also in the settings screen), players who picked can change their size again whenever they like with `/gulliver starter` (the picker opens on their current size, with Cancel); the game rule `gulliver:starter_repick` (`gulliverStarterRepick` before 1.21.11, default on) switches that on and off per world, in game. It can be turned off at any time (`starterSize.enabled`, also in the settings screen) and back on with `/gulliver reload`; `/gulliver starter reset <players>` lets players pick again. Who picked what is kept with the world (`gulliver_starter_sizes.json`). Picking a size is a spawn, not growth: nothing around you bursts, a giant without room is moved to where it fits, and you start with the hearts the size gives.
- **Breath gust puts out fires** (#34): a giant's breath now blows out every flame its wind reaches in the whole cone, not only the one block straight ahead: fire and soul fire on floors, up walls and under ceilings, lit candles and candle cakes, campfires. It also puts out burning creatures (and flaming arrows) no bigger than you, your pets and friends included, unless they are standing in lava. Walls still stop the wind, and claims and spawn protection are respected.

### Compatibility

- **Cinematic Interactions** (#33): its workstation scenes place the camera and the 3D arms at fixed distances made for a normal-size body, so a giant's arms stretched metres down to the table and a tiny's view was jammed into it. Away from normal size (`client.cinematicMinSize` 0.75 to `client.cinematicMaxSize` 1.5) stations now open their normal window instead, which works at any size, and a scene that is playing when your size leaves that range ends. The server also opens (and keeps open) that window as far away as a player of your size reaches, where it only allowed 6 blocks, so a giant gets its crafting table window.
- **Cinematic Belongings at any size** (#33): its 3D bag (the inventory, a worn or held backpack) now grows and shrinks with you. The whole scene, camera, bag, items and hands, is scaled around your eye by your size, so a giant holds a giant's bag in giant hands and a tiny a tiny one, where a normal-size bag used to clip through a giant's body; picking items up and putting them down with the mouse works at every size, and the bag follows you while you grow or shrink with it open. The mirror on the bag shows your whole body at any size. Its chest and placed-backpack scenes, which happen at a block in the world, play near normal size and open the normal screen otherwise.
- **Cinematic Cookery and Cinematic Delight** (#33), the cooking mods in Cinematic Interactions' style, have the same fixed-distance cameras and 3D arms around a block in the world. Near normal size they play as before; away from it their scenes don't start, and Kaleidoscope Cookery's and Farmer's Delight's pots and boards work as they do without them. A scene playing when your size leaves the range ends.

## 1.5.0

### New

- **Items restricted by size** (#30): modpacks and servers can stop players using items at some sizes, in `itemRestrictions.rules` in the config. Each rule names items (ids, a whole mod as `"tacz:*"`, patterns like `"*_sword"`, or item tags as `"#minecraft:swords"`) and a size range; a `"deny"` rule restricts them inside the range, an `"allow"` rule outside it (so `{"items": ["tacz:*"], "mode": "allow", "minSize": 0.75, "maxSize": 1.5}` keeps guns for normal-size players only). A restricted item is caught when held, worn or used (`checkHeld`, `checkWorn`, `checkUsed`) and then falls out of your hands (`"drop"`, classic), shatters like a worn-out tool (`"break"`, modern) or only refuses to work (`"deny"`; worn armor goes back into the inventory). `penalty` sets it for all rules and a rule can set its own. The action bar says "This item is restricted at your size" (`showMessage`). Creative and spectator players are exempt (`exemptCreative`).
- **Small blocks are solid for tinies** (#19): buttons, levers, pressure plates and signs, which normal bodies walk through, are solid for a tiny (below 0.3) shaped as they are drawn. A tiny steps up onto a floor button or plate, is stopped by a sign post, and can stand on a lever or sign on a wall as a ledge; a button pressed by someone else sinks under its feet. Pressure plates are springs: a tiny is too light to press one, but standing on one when something heavier presses it and lets go throws it into the air, hardest from stone and iron, gentlest from wood, and higher the smaller it is. Can be turned off (`general.smallBlockCollision`, also in the settings screen); the server decides and clients follow it.

### Fixed

- **Tiny creatures vanished a few blocks away** (#26): vanilla stops drawing an entity at 64 times its hitbox size, so a 1/4-size player disappeared at 16 blocks, a 1/8-size one at 8 and a 1/8-size chicken at 4. Anything smaller than normal is now drawn as far away as it would be at size 1.

## 1.4.1

### New

- **Minecraft 1.21.1** (Fabric, NeoForge and Forge), with everything 1.4.0 has.

## 1.4.0

### New

- **Particles at your size**: particles a creature gives off are drawn at its size, whole: the sprite, its hitbox, its speed and its gravity, so they fly the same path at the creature's scale. A giant kicks up dust clouds and throws splashes as tall as its body, a tiny's footsteps and potion swirls are specks, hearts over a giant cow are huge and over a tiny one tiny. That covers what a creature makes while it moves (walking and sprinting dust, potion swirls, eating crumbs, bubbles, splashes), what the server shows for it (death puffs, hearts, villager moods, landing dust, damage hearts, critical hits) and creeper explosions. Rain, torches, block breaking and other world particles stay as they are. Can be turned off (`client.particleScaling`).
- **Size gaps decide who gets pushed** (#14): a creature far smaller than you can't shove you around. Under a quarter of your size you are a wall to it: it bumps off you and you don't move. Between that and your own size it pushes less the smaller it is, and something much bigger than you shoves you aside harder. Can be turned off (`general.sizePushing`).
- **Creeper blasts follow the creeper** (#16): the explosion's radius is multiplied by the creeper's size, so a size-2 creeper blows a crater twice as wide and hits harder, and a size-1/8 one makes a small pop that barely hurts. Its explosion particles are drawn at its size too. Capped at a size-16 creeper's blast. Can be turned off (`general.creeperExplosionScaling`).
- **Sound scaling settings** (#13): how strongly size changes loudness (`general.soundVolumeScaling`, also how far a giant is heard) and pitch (`client.soundPitchScaling`, the rumble of a giant and the squeak of a tiny) are sliders from 0 (off) through 1 (as before) up to 10× (exaggerated). The resize chime follows the pitch setting.
- **Full sprint jump toggle** (#21): a sprinting tiny jumps a full block, as before; press **J** (rebindable) to switch to jumping as high as a walking tiny instead, which makes getting around at small sizes easier. The action bar says which is on, and the choice is kept (`client.sprintFullJump`).

### Fixed

- **Camera in the floor at 1/32** (#20): crouching at the smallest sizes darkened the whole screen with the texture of the floor. Vanilla decides the camera is inside a block by probing a fixed 0.05 blocks above and below the eye, and a crouching 1/32 player's eye is only 0.04 off the ground. The probes now follow your size.
- **Name tags scale with any size** (#22): name tags grew and shrank only with the square root of the size (and stopped at 0.35× and 3×), so a tiny's tag towered over it. They now scale exactly with the body at every size, the gap above the head included, and on 1.20.1 so does the score line under a player's name.

## 1.3.0

### New

- **Appetite**: anything can eat a creature a quarter of its size or smaller (by size difference, like trampling and carrying).
  - Hold a creature in your hand and **hold sneak + right-click** on nothing: in half a second you lift it to your mouth, your arm following in first and third person, and take four quick bites while you keep holding. A creature that can't be eaten is set down as before.
  - Monsters eat too, once they fight you. Like every mob, a monster overlooks what is far smaller than itself (and doesn't even look at it) until it gets hurt by it; then each of its blows at prey small enough to eat is a grab instead, missing as often as a blow at something that small would (seven in eight for something an eighth its size). A giant (2× and up) grabs at any health, smaller monsters only prey down to a third of its health. It reaches down with both hands, lifts the prey from where it stood to its mouth over a second and a half, and bites four times, half a second apart, with half its punch. Sneaking doesn't get you out; hurting the monster (you or a friend) makes it let go, and you fall from where it held you. It can't grab you again for three seconds.
  - Every bite is real damage, scaled by the size gap and reduced by armor, Protection and Resistance (shields can't stop it). The bite that finishes the meal swallows it ("was eaten by…"); a meal that survives every bite is spat out, hurt but alive. Armor is what keeps a tiny from being eaten.
  - Eaten creatures leave no body, loot or experience (players still drop their inventory). Players gain food from the meal's health, monsters heal; undead meals cause hunger, spiders and other arthropods poison. Pets, teammates and bosses are never eaten, players only where PvP is allowed. New advancement **Fee-Fi-Fo-Fum**. Can be turned off (`general.giantAppetite`).
- **Breath gust** (#10): giants (4× and up, the size giant boss bars start at) hold **G** to blow a cone of wind, four of their own lengths long. Anyone smaller is told only giants can; the size is a setting (`general.breathGustMinSize`, 0 lets anyone).
  - The wind blows harder the bigger you are and drags things along at its own speed, the lighter they are the harder: a giant blows normal mobs clean away, a normal player blows a tiny away, nobody can shove something their own size. Wind that hits the ground spreads over it, so mobs at your feet are blown across the ground rather than pressed into it. Arrows and fireballs are turned around and become yours; lit candles, campfires and fire straight ahead go out. Walls stop the wind, and your pets, teammates and carried creatures are left alone.
  - Its own look, drawn at your size: wisps of air leave your mouth and fly on by themselves. They swirl, slow down and drift up, trail behind when you sweep your head instead of following it like a beam, and spread out over walls, the ground and water rather than going through them. From a faint whisper for a tiny to a gale for a giant, with rings of wind rolling out of a colossus. Where a giant's wind strikes, it kicks up the ground itself (dirt, sand, leaves) and whips up spray from water. The rush of wind deepens and carries further the bigger you are.
  - Water stops the wind: nothing under the surface is blown, and what pokes out of it still is. Under water your breath goes up as a stream of bubbles instead, and the air is spent all the same. The wind is drawn after water, stained glass, ice, clouds and rain, so none of them covers it.
  - It costs air: a full breath lasts about three seconds at any size, and once it's gone you have to let go and catch your breath. Creative players never run out. Can be turned off (`general.breathGust`).
- **Trample damage setting** (#8): `general.trampleDamage` (0 to 10×, default 1) scales how hard trampling hits, and its cap. At 10× a giant's step flattens what it crushes; 0 turns the damage off.

### Fixed

- **Beneath notice means beneath notice**: mobs overlooked anything under 0.3× their size for attacking, but still turned to look at it, so a size-8 zombie stared at a normal player and never came. Now they don't look either, until it hurts them; then they fight back, and their blows and grabs miss as often as the size gap says.
- **Giant third-person camera**: switching to third person as a giant glides the camera out over a third of a second instead of jumping 30+ blocks at once, which showed see-through terrain for a moment the first time in each place.
- **Smooth carrying**: creatures in your hand or on your shoulders no longer flicker or wobble. They hold still (no walking legs, no turning heads, no wandering AI), turn with you, and a carried player's view no longer shakes. A creature lifted to be eaten is held right in front of the eater's face, wherever the eater looks.
- **Careful steps** (#9): sneaking or crawling never tramples anything. Crawling from vanilla, ParCool and Crawl all count.
- **Reach on Forge and NeoForge 1.20.1** (#11): reach didn't scale with size at all there, so giants couldn't hit or mine what was in front of them. Gulliver now uses Forge's reach attributes.
- **Better Combat on 1.20.1** (#11): weapon swings used each weapon's own range and ignored size; they now scale like reach. (Newer Better Combat versions already follow reach.)
- **Tinies in boats on 1.20.1** (#12): a tiny sat under the boat's hull and drowned. Riders of any size now sit in boats, on chickens, camels, horses and llamas where a normal rider would.

## 1.2.1

### Fixed

- **Stepping up on Forge and NeoForge 1.20.1** (#7): players and mobs could not step up anything, not even slabs, and step-height mods such as Accessible Step did nothing. Gulliver no longer replaces Forge's step height.
- Step height on 1.20.1 is scaled with size once instead of twice (tinies stepped too little, giants far too much).
- The first-person glider paper on 1.20.1 sits over a tiny's head again instead of sinking to eye level.

## 1.2.0

Gulliver now also runs on **Minecraft 26.3** (Fabric, NeoForge and Forge), next to 26.2, 26.1.x, 1.21.11, 1.21.10 and 1.20.1.

### New

- **Wider size range** (#3): the limits are now settings, from **1/32× up to 32×**. The default stays 0.125× to 8×; anything outside 1/8–8 is marked experimental in the settings screen. Servers tell clients their limits, so everyone sees the same sizes.
- **Ride small animals**: while tiny, right-click a chicken, rabbit, cat, ocelot, wolf or fox at least three times your size (empty hand, not sneaking) and steer it like a horse. Chickens flap down gently, rabbits leap. Tamed animals only carry their owner.
- **Smooth resizing**: bodies, the camera and the view distance grow and shrink smoothly over half a second, with a puff of particles and a rising or falling sound. Your new size shows on the action bar.
- **Loot scales with size**: a giant cow drops up to four times the beef, a tiny chicken may drop nothing. Experience follows the same rule. Bosses are left alone.
- **Wind charges and breezes** fling tinies much further; giants barely move.
- **Giant boss bars** (off by default): mobs at size 4 and up show their health to players nearby.
- **Giants and mounts**: a giant can't squeeze into a boat or minecart or onto a mount far smaller than itself.
- **Tooltips** on paper, lily pads, slimeballs, string, fishing rods and pointy items explain what they do while you're tiny.
- **Advancements**: a Gulliver tab with Ant's-Eye View, Head in the Clouds, Paper Plane, Up We Go, Tiny Rider, Pocket Friend and Watch Your Step, next to Drink Me and Eat Me.
- **Settings**: screen shake strength (it also follows vanilla's Damage Tilt and Distortion Effects), smooth resizing, size readout, loot scaling, giant boss bars and tiny mounts.
- **Hidden icon**: while an extra-tiny hides in a flower, sapling or flower pot, a closed-eye effect icon shows you that others can't see you (you still see yourself in third person). The Tiny and Huge effects got proper icons too.
- Easier to click small creatures: the crosshair is more forgiving with creatures far smaller than you.
- Giant name tags and shadows stay visible from further away; splashes scale with the body entering the water.

### Fixed

- **Slimeball climbing** (#6): half slabs can be climbed, standing next to a wall no longer makes you bounce, and walls topped with snow, carpet or slabs can be climbed all the way over. Soul sand and mud no longer count as walls.
- Holding a lead no longer turns every wall into a ladder for normal-size players (no more free fall-damage immunity); string and lead climbing only works while you push into the wall.
- Carried players are no longer kicked for flying on servers, can't be pushed through walls, and carried creatures are released properly when the carrier changes dimension.
- Giants no longer crack End portal frames, ice or lanterns; "brittle" floors are now a block tag (`gulliver:brittle`). Crater, growth and floor breaking respect claim mods, spawn protection and adventure mode, and drop with your real tool (Silk Touch, Fortune).
- Potions and dyes respect the configured size limits.
- Giants respawning or arriving through a portal are placed where they fit instead of suffocating.
- Arrows and tridents hit a giant's head and chest, not only its legs.
- Mobs keep their size when they convert (drowned, cured villagers, witches, frogs).
- Big giants no longer crush the floor and shake the ground on every normal jump; slime blocks, hay and honey cushion the landing.
- Rain no longer drowns tinies with Water Breathing, Conduit Power or Respiration, or undead and water mobs; slabs and beds no longer count as shelter.
- Screen shake no longer stops working after about half an hour on 1.20.1 and 1.21.10, and stops while paused or dead.
- The inventory player preview shows you at normal size; the third-person camera accounts for big mounts.
- Item pickup is only strict for tinies, not just below size 1.
- Gliding no longer stops when you fly over flowers or saplings.
- Sneak-jumps, sprint-jumps, horse and rabbit jumps and the giant walk animation scale properly.
- Bees really attack tinies, spiders need to see their prey, creepers still flee tiny cats, ender chests need a pointy item, and trampling spares your own pets and teammates.
- A broken `gulliver.json` is backed up instead of overwritten, invalid values are rejected, and `/gulliver reload` reports errors. `/gulliver get` is operator-only, as documented.
- 1.20.1: giant saturation, tiny eating sounds and animation, and crossbow charge times are fixed.
- Many smaller fixes; the full audit is in `docs/AUDIT-2026-10.md`.
