# Refinery

NeoForge 1.21.1 mod. Build a stone-brick **refinery** round a **Refinery Controller** and feed it cobblestone: every ten seconds it refines **4 cobblestone into a lump of coal**, or **8 into an iron ingot**. Its screen holds nine stacks of cobblestone and nine of output, and a button switches between coal and iron. It needs no fuel; while it works, its furnace mouth glows and crackles and smoke rises from the hollow centre.

## The structure

The same shape as an [Alloy Forgery](https://modrinth.com/mod/alloy-forgery) forge, built of stone bricks:

```
 Floor (y=0)        Lower ring (y=1)    Upper ring (y=2)
  S S S               . S .               . S .
  S S S               S . S               S . S
  S H S               . C .               . S .
```

`S` stone bricks · `C` the controller, facing out · `.` anything (the centre stays hollow) · `H` stone bricks, or a hopper to draw off the output.

The screen shows **Incomplete** until the structure stands. Hoppers feed cobblestone in from the top and sides and take the output from below. The blocks allowed are the tag `refinery:refinery_casing`, so a datapack can add more.

## Recipe

```
S S S
S F S      S stone bricks · F furnace · C cobblestone
S C S
```

## Build & run (Arch)

```fish
sudo pacman -S --needed jdk21-openjdk
./gradlew runClient   # test in a dev client
./gradlew build       # → build/libs/refinery-1.0.0.jar
```

## Credits

The controller is drawn with your resource pack's stone bricks; only its furnace mouth is its own, taken from Alloy Forgery's controller texture. Alloy Forgery is by glisco, Noaaan, LordDeatHunter and Blodhgarm, under the MIT licence; see `LICENSE-alloy-forgery-textures`.
