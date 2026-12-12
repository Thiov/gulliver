# CurseForge / Modrinth page: what to add with the next release

Released as **1.7.0** (2026-12-12): the pages still describe 1.6.0; add the following by hand (the release
workflow uploads files and notes only). Only what 1.7.0 contains.

## Add to the feature list

- **Giants don't feel spines**: from size 4, cactus and sweet berry bushes can't hurt you (fire, lava and magma still do). Setting: `general.prickProofSize`.
- **Classic small falls** (optional, off by default): the original 1.6.4 mod's fall damage for small bodies. Setting: `general.classicSmallFalls`.
- Fishing lines start at the rod tip at every size; arrows stuck in a giant keep their own size.

## Add a "For mod developers" paragraph

For mod developers: the Scale Frame API (a body moved in a scaled coordinate frame isn't scaled twice) and the Item
Scale API (Gulliver's tiny tools, gliding paper, rafts, ropes, and bow, crossbow and trident draw times go by the
holder's size next to the item). Without such a mod nothing changes.

## Later, when Lilliput Unbound is released (not before: the owner keeps it unannounced)

Gulliver Unbound works together with **Lilliput Unbound** (blocks, fluids and items at 1/8 to 8 times their size;
link it): Gulliver resizes you, Lilliput the world around you. Then also put back the README section "Lilliput
Unbound and other addons" (git show ca6a9de:README.md) and reply to issue #28 (Little Blocks).

## Compatibility notes

- Cinematic Belongings 1.6.0 no longer stops the game; Sable and other mods hooking the same calls work alongside.
