# CurseForge / Modrinth page: what to add with the next release

The pages describe 1.6.0, the released version; change them together with the release that
ships what is on main (CHANGELOG.md, "Unreleased"). Only what that release contains.

## Add to the feature list

- **Giants don't feel spines**: from size 4, cactus and sweet berry bushes can't hurt you (fire, lava and magma still do). Setting: `general.prickProofSize`.
- **Classic small falls** (optional, off by default): the original 1.6.4 mod's fall damage for small bodies. Setting: `general.classicSmallFalls`.
- Fishing lines start at the rod tip at every size; arrows stuck in a giant keep their own size.

## Add a "Works with" / "For mod developers" paragraph

Gulliver Unbound works together with **Lilliput Unbound** (blocks, fluids and items at 1/8 to 8 times their size; link once it is public): Gulliver resizes you, Lilliput the world around you. For mod developers: the Scale Frame API (a body moved in a scaled coordinate frame isn't scaled twice) and the Item Scale API (Gulliver's tiny tools, gliding paper, rafts, ropes, and bow, crossbow and trident draw times go by the holder's size next to the item). Without such a mod nothing changes.

## Compatibility notes

- Cinematic Belongings 1.6.0 no longer stops the game; Sable and other mods hooking the same calls work alongside.
