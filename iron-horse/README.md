# Iron Horse

NeoForge 1.21.1 mod. Big coal-fired steam trains on wide railways, without the engineering: lay track with two clicks, set a locomotive on it, shovel in coal, pour in water and drive.

## Laying track

Craft a **Track Layer** and some **Railway Track** (one item lays two blocks).

1. Stand where the line should begin, look the way it should run, and click the ground. That sets the start.
2. Click where the stretch should end. A green outline shows the track before you commit, and the action bar shows its length and cost. A red outline says why it won't work (too tight, too steep, behind you…).
3. Click again to carry on from where you stopped. Sneak-click to forget the start.

Curves, diagonals and gentle slopes come out by themselves. Start on existing track to branch off it (that makes a switch). End on existing track to join it. Sneak-click track while no start is set to pick it back up. A dead end gets a buffer stop.

## Trains

Place a **Steam Locomotive**, a **Tender**, **Passenger Cars** and **Freight Cars** on the track, each against the last: they couple up. To uncouple, click a car with the Track Layer; it leaves the cars in front. Driving slowly into another train couples it too; driving in fast is a crash.

- **Fuel:** coal, charcoal or coal blocks. Click the locomotive or tender with them, or use the cab screen (sneak-click the locomotive, or press **E** while driving). The tender keeps the firebox topped up.
- **Water:** click with a water bucket, put buckets in the screen's bucket slot, or let rain fill the tanks. A train standing still within three blocks of water (a source block or a filled cauldron) fills up on its own: put a pool by your station.
- Fire boils water into steam; steam pressure is your pulling power. No water, no steam.

### Driving

Right-click the locomotive to climb into the cab.

| Key | Does |
|---|---|
| W / S | Move the lever: the train speeds up or brakes to the set speed; below zero is reverse |
| A / D | Set the next switch ahead to the left or right branch |
| Space | Whistle |
| E | Cab screen |
| Shift | Climb out |

The panel at the top left shows speed, steam, water, fire and coal, and what the next switch is set to.

### Stations and automatic running

Place a **Station** beside the track (within 7 blocks) and right-click it to name it, set how long trains wait, and mark it a **terminus**. Turn on **Automatic** in the cab screen and the train runs on its own. It stops with its middle level with every station sign, waits, and carries on. At a terminus or the end of the line it turns back, so two stations make a shuttle.

### Switches

A **Switch Stand** placed within 10 blocks of a junction works it: click to throw it, or power it with redstone (on = the branch that turns off, off = straight on). Its flag shows green for straight and yellow for turning off.

## Recipes

| Item | Ingredients |
|---|---|
| Railway Track ×8 | 2 iron ingots, 3 wooden slabs, 3 gravel |
| Track Layer | 1 iron ingot, 2 sticks (diagonal) |
| Wheelset ×2 | 4 iron ingots around a stick |
| Steam Locomotive | cauldron, 2 iron blocks, blast furnace, 3 wheelsets |
| Tender | 4 iron ingots, cauldron, 2 wheelsets |
| Passenger Car | 3 glass panes, 2 planks, wool, 2 wheelsets |
| Freight Car | 4 planks, chest, 2 wheelsets |
| Station | any sign, iron ingot, lantern |
| Switch Stand | lever, iron ingot, stick |

## Good to know

- Trains keep the chunks around them loaded while they run.
- Anything standing on the line gets hit. Creative players are spared.
- Track a train is standing on can't be picked up or branched from.

## Credits

Models by [Quaternius](https://quaternius.com), released into the public domain (CC0 1.0) and shared on Poly Pizza:

- Steam locomotive: [Locomotive Front](https://poly.pizza/m/WY84FHug9s)
- Tender: [Cargo Train Coal Container](https://poly.pizza/m/2gW0zqI9IY)
- Passenger car: [Locomotive Passenger Carriage](https://poly.pizza/m/woQPFlzPHM)
- Freight car: [Locomotive Wagon](https://poly.pizza/m/JCwr52pnuO)
- Station: [Sign](https://poly.pizza/m/Kg1kxfrItG)
- Switch stand: [Lever](https://poly.pizza/m/guR2QhKFLT)

They were flattened to a single colour palette for the mod. CC0 asks for no credit; it's given anyway.

## Build & run (Arch)

```fish
sudo pacman -S --needed jdk21-openjdk
./gradlew runClient   # test in a dev client
./gradlew build       # → build/libs/ironhorse-1.0.0.jar
```

Drop the jar into `~/.minecraft/mods` of a NeoForge 1.21.1 profile.
