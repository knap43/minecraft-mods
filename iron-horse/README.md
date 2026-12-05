# Iron Horse

NeoForge 1.21.1 mod. Big coal-fired steam trains on wide railways, built by you out of blocks: lay track with two clicks, build a locomotive on bogies, shovel in coal, pour in water and drive.

## Laying track

Craft a **Track Layer** and some **Railway Track** (one item lays two blocks).

1. Stand where the line should begin, look the way it should run, and click the ground. That sets the start.
2. Click where the stretch should end. A green outline shows the track before you commit, and the action bar shows its length and cost. A red outline says why it won't work (too tight, too steep, behind you…).
3. Click again to carry on from where you stopped. Sneak-click to forget the start.

Curves, diagonals and gentle slopes come out by themselves. Start on existing track to branch off it (that makes a switch). End on existing track to join it. Sneak-click track while no start is set to pick it back up. A dead end gets a buffer stop.

## Building trains

A car is whatever you build on **Bogies**, lifted off as one piece by a **Car Assembler**.

1. Stand two or more Bogies on the track, in a line (put them where the rails are, on straight track running north–south or east–west).
2. Build the car on top of them, out of any blocks you like, up to 7 wide, 40 long and 16 high. Only the bogies may stand in their own layer; everything above them that touches the build becomes part of the car, so keep a gap between the car and its surroundings, and between one car and the next.
3. Put a Car Assembler somewhere on the car, placed while looking the way the car should go, and click it. The car lifts onto the rails, coupling to any car just in front of or behind it.

Click the assembler on a car standing still on straight, level track and the car turns back into blocks where it stands, chests and all.

What the blocks do on a car:

| Block | Does |
|---|---|
| **Firebox** | Burns coal (click it with coal, or use the cab screen). Each firebox keeps one boiler going |
| **Boiler** | Holds 4 buckets of water and makes steam. A car with fireboxes and boilers is a locomotive, and each firebox–boiler pair adds pulling power |
| **Water Tank** | Holds 16 buckets; tanks on other cars top up the locomotive's boilers |
| **Regulator** | The driver's seat |
| Stairs | Passenger seats: click to sit |
| Chests, barrels | Click to open them on the move. Coal in any chest on the train feeds the fireboxes, so a car of chests is a tender |
| Anything else | Looks. A firebox's smoke rises from the top of whatever stands above it, so build it a chimney |

Heavier trains need more boilers to get going. Click a car with the Track Layer to uncouple it from the cars in front. Driving slowly into another train couples to it; driving in fast is a crash. Cars can't be broken: take them apart at the assembler.

- **Fuel:** coal, charcoal or coal blocks.
- **Water:** click any car with water in it with a water bucket, put buckets in the cab screen's bucket slot, or let rain fill the tanks. A train standing still within three blocks of water (a source block or a filled cauldron) fills up on its own: put a pool by your station.
- Fire boils water into steam; steam pressure is your pulling power. No water, no steam.

### Driving

Click a Regulator to sit at the controls.

| Key | Does |
|---|---|
| W / S | Move the lever: the train speeds up or brakes to the set speed; below zero is reverse |
| A / D | Set the next switch ahead to the left or right branch |
| Space | Whistle |
| E | Cab screen (also: sneak-click the regulator or click a firebox) |
| Shift | Climb out |

The panel at the top left shows speed, steam, water, fire and coal, and what the next switch is set to.

### Stations and automatic running

Place a **Station** beside the track (within 7 blocks) and right-click it to name it, set how long trains wait, and mark it a **terminus**. Turn on **Automatic** in the cab screen and the train runs on its own. It stops with its middle level with every station sign, waits, and carries on. At a terminus or the end of the line it turns back, so two stations make a shuttle.

### Switches

A **Switch Stand** placed within 10 blocks of a junction works it: click to throw it, or power it with redstone (on = the branch that turns off, off = straight on). Its flag shows green for straight and yellow for turning off.

### On Xaero's World Map

With Xaero's World Map installed, railways are drawn on it, and on Xaero's Minimap too when that is installed alongside: a dark steel line along each track with the sleepers in brown either side, following its curves block by block. New track appears as soon as it is laid. Like the terrain, it shows only on parts of the map you have explored.

## Recipes

| Item | Ingredients |
|---|---|
| Railway Track ×8 | 2 iron ingots, 3 wooden slabs |
| Track Layer | 1 iron ingot, 2 sticks (diagonal) |
| Wheelset ×2 | 4 iron ingots around a stick |
| Bogie | 3 iron ingots over 2 wheelsets |
| Car Assembler | 7 iron ingots, redstone, crafting table |
| Firebox | 5 iron ingots, furnace, 3 cobblestone |
| Boiler | 8 copper ingots around a cauldron |
| Water Tank ×2 | 6 iron ingots around a bucket |
| Regulator | lever over iron ingot over any wooden slab |
| Headlight | 3 iron ingots, a glass pane, glowstone |
| Station | any sign, iron ingot, lantern |
| Switch Stand | lever, iron ingot, stick |

## Good to know

- Trains keep the chunks around them loaded while they run.
- While you sit on a car you can't click blocks outside it; climb out first.
- Cars are solid: walk on them and around inside them, and a moving car carries you along. Anyone seated rides through other cars' walls.
- Put **Headlights** on a car: like a furnace, a headlight faces you as you place it, so put it on the front of the engine from in front. The driver switches every headlight on the train with **L** (or the button in the cab screen); they glow, throw a beam and really light the line ahead, with invisible light that moves along with the train.
- Doors, trapdoors and fence gates on a car open and shut with a click (iron ones too: there's no redstone aboard), and ladders, vines and scaffolding on a car can be climbed.
- Anything standing on the line gets hit. Creative players are spared.
- Track a train is standing on can't be picked up or branched from.

## Build & run (Arch)

```fish
sudo pacman -S --needed jdk21-openjdk
./gradlew runClient   # test in a dev client
./gradlew build       # → build/libs/ironhorse-1.0.0.jar
```

Drop the jar into `~/.minecraft/mods` of a NeoForge 1.21.1 profile.
