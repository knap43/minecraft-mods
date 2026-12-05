# Township

NeoForge 1.21.1 mod. Found a town, hire villagers, and run it like a city-builder: set them to building from a catalogue of blueprints, felling timber, quarrying, farming, herding and fishing. Villagers become people with their own faces, names and working clothes. The first time you join a world, you design your own character.

## Getting started

1. **Craft a Town Hall** (planks around a book, emerald on top) and place it. You become the town's owner.
2. **Build a stockpile:** put chests or barrels within 12 blocks of the hall. Workers deliver their harvest there, and builders fetch materials from them.
3. **Right-click the hall.** Under **Workers**, adult villagers within 32 blocks appear. **Hire** them, then click their job button and pick what they do from the list.
4. **Mark work sites.** On the **Work Sites** tab, pick the kind of site and press **Mark on map**. The town map opens (see below). Drag out the area with the left mouse button, then press **Enter** or **Create site**. Right-click clears the selection. New workers go to the least busy site of their kind, and the `#` button moves them to another.
5. **Order buildings.** On the **Construction** tab, find a blueprint: each has a small picture, other mods' buildings are grouped by style under headings you click to open, and the box at the bottom searches names and descriptions (the search is kept while you place the building). Hover it to see its materials, then press **Place**. On the town map, a ghost of the building follows the pointer; **R** turns it, and its front starts out facing you. Click to place the order. Builders clear the site, fetch materials from the stockpile, and build from the ground up. If something is missing, the order says what. You get a message when it is finished.

**The town map** shows the town from above at the classic isometric angle, without perspective, the way a city-builder does. Your character stays where it stood and time keeps running. **WASD**, the arrow keys or dragging with the right mouse button move the view, the scroll wheel zooms, and **Q** and **E** turn the view a quarter round. The town's border, its work sites and the buildings on order are outlined and labelled. You can mark several sites or place several buildings in a row, which helps with roads, and **Esc** takes you back to the town hall. Only the part of the world your client has loaded can be seen: with a render distance below 9 chunks, the edges of the town may be missing. With an Iris shader pack in use, shaders are turned off while the map is open and back on when it closes: shader packs assume a perspective camera and smear the isometric view into a tunnel. Each switch reloads the pack, which takes a few seconds. Survey rods and construction plans from older versions do nothing now and can be thrown away.

Workers keep working hours from dawn until dusk. At night, in danger or during a raid, they behave as ordinary villagers: they sleep, flee and gossip. A hired villager works for the town rather than at a workstation: its profession, level, experience and trades are put on hold, it can't be traded with, and it won't claim a workstation or take up a new profession. If you dismiss it, it gets its profession and trades back exactly as they were. With Jade installed, its tooltip shows the worker's Township job ("Job: Miner") instead of "Profession: Unemployed".

Workers must be fed. Each eats one meal a day before starting work: one food item from its own satchel, or else from the stockpile, taking whichever food the chests hold most of. Anything with ill or odd effects is left alone (rotten flesh, spider eyes, poisonous potatoes, pufferfish, golden apples, chorus fruit, suspicious stew). A worker who finds no food refuses to work: it lives as an ordinary villager, its status reads "Hungry", and the owner is told once a day. It eats and goes back to work as soon as there is food again. Townsfolk who are not hired eat nothing from the stockpile.

A town grows with its beds. Every bed within 128 blocks of the hall is room for one villager, and while some stand unclaimed a newcomer comes to live in the town every two minutes, arriving beside the hall, until all are taken. A bed is taken once a villager has claimed it, even while that villager is away, such as a builder out on a railway or a soldier in the field, and nobody new comes while villagers already in town are still looking for a bed. The **Workers** tab shows the count of townsfolk and beds, and the owner gets a message when someone arrives. Only the parts of town that are loaded count, and towns grow only while their hall is loaded. Free settlements grow the same way.

## Jobs

| Job | Site | What they do |
|---|---|---|
| Builder | — | Works through construction orders in turn: clears top-down, then builds bottom-up |
| Woodcutter | Forest | Fells whole natural trees with their leaves, replants the stumps, plants saplings on a grid. Trees up to 3 blocks outside the marked edges count too, at any height. While its trees grow, a woodcutter moves on to the next forest with trees ready, and so goes round the town's forests |
| Miner | Quarry | Digs layer by layer from the top. A quarry marked on the surface goes 82 layers down; corners marked further apart vertically go deeper. Digging stops just above bedrock. Leaves a spiral stair along the walls so miners can always climb out. They timber the walls as they go, at no cost, setting logs into the rock in whichever wood the stockpile holds most (oak if it holds none): an upright post every 4 blocks on every layer, and a beam along each wall every fifth layer, where they also hang a torch. Torches, lanterns, ladders, scaffolding and rails you put in the pit are left alone. Miners take no fall damage and can't suffocate or drown. When a quarry is dug out, its miners move on to the next quarry that still has stone in it |
| Farmer | Farm field | Tills grass and dirt near water, sows any seed in stock, harvests and replants |
| Herder | Pasture | Shears sheep and breeds herds of fewer than 6 from the stockpile's feed. Slaughters adults beyond 10 for meat. Named, tamed or leashed animals and horses are left alone |
| Fisher | Fishing spot | Casts into open water and lands catches from the fishing loot table |
| Guard | — | Keeps watch day and night: patrols within 32 blocks of the hall and fights monsters that come near (but not creepers, nor endermen and other neutral creatures that have picked no fight). Anyone who strikes a townsperson or a guard becomes the town's enemy for a minute, except the town's owner. Arms itself from the stockpile with the best sword or axe and armour there, and returns what it has outgrown. Gear from the stockpile always drops where its guard falls; dismissed, it packs the gear into its satchel, which spills as usual |
| Soldier | — | A guard who also goes to war: at home it keeps the town exactly as a guard does; called out with the Command Baton, it follows you (see **Army** below) |

Sites must lie within 128 blocks of the hall and be at most 64 blocks across. Workers carry a twelve-slot satchel. They empty it into the stockpile when it fills, and drop its contents if they die or are dismissed. A worker that cannot find a path for about ten seconds is moved to the nearest footing by its goal and works from there at arm's length, so no one stays stuck for good. A builder that finds nowhere to stand near a block, such as a bridge pier hanging over a quarry, leaves it for a minute and builds the rest around it first.

## Army

Hire townsfolk as **Soldiers** on the hall's Workers tab. At home they keep watch and arm themselves from the stockpile like guards, and count among the town's defenders. To take them out, craft a **Command Baton** (a stick, red wool and a gold ingot, laid corner to corner) and give orders with it:

- **Use it in the air:** every soldier of yours within 64 blocks falls in behind you.
- **Use it on a block:** those following you hold there, standing in a ring round the spot.
- **Use it on one soldier:** it follows you, or if it already does, holds where it stands.
- **Sneak and use it:** every soldier of yours within 64 blocks in the field marches home. With nobody about to see, a soldier far from home is simply back in town.

In the field a soldier fights whatever you fight: monsters near it (not creepers), anyone who strikes you or it, and whatever you strike, players, guards and golems included, so an escort is how towns are taken. It never turns on you, your other townsfolk or your pets. Left far behind, it catches up at once. If you log off, your soldiers hold where they stand; if their town changes hands, they go home to their new master.

Soldiers eat a meal a day like any worker. Passing through their own town, they pack three days' rations from the stockpile, and you can hand one food yourself (use it on the soldier). A soldier that has gone hungry follows but will not fight. Hand a soldier a better sword, axe or piece of armour the same way and it puts it on, giving you back what it wore.

## Settlements

Township's settlements take the place of vanilla villages, where villages would have stood and at the same spacing. They are towns of the same kind players build, but free: each has a Town Hall with no owner, a name of its own, a stockpile of chests and barrels with some stores in them, work sites already marked, and villagers already working them. They come in four sizes, larger ones rarer:

| Size | Share | What it is |
|---|---|---|
| Hamlet | 45% | A timber hall and a few cottages along one dirt street, with a farm or two; one guard, perhaps a golem |
| Village | 30% | Crossing dirt streets, cottages and the odd stone house, a well, a smithy, a watchtower; fields and pens beyond the homes, and a forest for its woodcutter just outside; two guards and a golem |
| Town | 17% | A stone hall on cobbled main streets, half its homes of stone, ringed by a wooden palisade with a lookout in each corner; about six guards and two golems |
| City | 8% | A walled stone city on a grid of paved streets: a stone wall with a gatehouse on each main street and a keep at each corner; about fourteen guards in iron and three golems |

Settlements are built of the wood that grows around them: spruce in taiga and snow, acacia in savanna, jungle wood in jungle, and so on. Their guards are better armed the larger the place, from leather and a stone sword in a hamlet to full iron in a city. Their farmers, herders and woodcutters work by day and go home to bed at night; their other folk live as ordinary villagers, take up the smithy's workstations and trade. Settlements, and other players' towns, can be conquered. Right-click a town's hall and, if any of its guards or any iron golem within its bounds is still standing, you are told how many still hold it; once none are left, the town is yours. Its workers keep their jobs and sites and now work for you, and its stockpile, sites and orders are yours too. A conquered settlement keeps its name, and everyone is told who took it; a player who loses a town is told by whom. Every player's town has a name: one is drawn at random when you found it (towns founded before this take one the next time they load), and the Rename button beside the hall screen's title changes it, up to 32 characters; Enter saves the new name, Escape keeps the old. The new name shows on the hall and on the map at once. Operators can look after someone else's town without taking it by sneaking as they open the hall. Zombie villages went with the vanilla villages. `/locate structure township:settlement` finds the nearest settlement.

### On Xaero's World Map

With Xaero's World Map installed, towns are outlined on it, chunk by chunk over the ground each town governs (128 blocks around its hall): player towns in a colour of their owner's, the same for all of that player's towns, and free settlements in grey. Hovering over one names the town and its owner. Towns appear once the chunk with their hall has been generated, and outlines show only on parts of the map you have explored.

### With Epic Structures: Villages

If Epic Structures: Villages is installed, settlements are built from its buildings instead of Township's own. Nothing of Epic Structures is shipped with Township; its buildings are borrowed from the installed mod, and without it Township falls back to its own. Epic Structures lays out the village (its square, streets, houses, fields and pens, with the villagers, golems and cats it brings), sized to the settlement. Township then sets the Town Hall and two stocked chests into the village square, marks Epic's fields and pens as farm and pasture sites with workers on them, and adds the guards, watchtower, palisade or city walls, and forest that a settlement of that size has. Epic Structures' own villages are switched off, by a data pack built into Township that only takes effect while Epic Structures is installed.

Epic Structures' houses, all 150 of them across its five styles, are also added to the Town Hall's construction list, after Township's own blueprints, which are all kept. Each is turned so that its entrance faces the player. Loose grass and ferns in its design are left for whatever grows on the site, and grass blocks cost dirt. The list is read from Epic Structures on each side, so players need it installed too, as with any mod that adds content.

## Blueprints

**Materials.** A blueprint's tooltip lists its raw materials, such as logs, cobblestone, andesite, wool, raw iron and coal. Builders use ready-made blocks from the stockpile when there are any. Anything else they make themselves from raw materials, following the game's own recipes: crafting, stonecutting and smelting, done on the spot with no furnace or fuel. They don't use recipes that recycle tools or armour or that smelt ore blocks.

**Wood.** Wood types are interchangeable. When a builder starts an order, it picks the wood the stockpile holds most of, and every wooden block in the building is made of that wood. If the design calls for oak fences and spruce planks but the chests hold birch, the result is birch fences and birch planks. Crimson and warped woods swap logs for stems, and bamboo uses bamboo blocks. Until a wood is chosen, the town hall asks for "Logs (any wood)".

Cottage, Storehouse, Farm Plot, Well, Animal Pen, Watchtower, Lamp Post, Road, Stone Road, Wooden Bridge, Stone Bridge, Stone House, Smithy, Stone Tower, Town Wall, Gatehouse.

**Stone buildings** are built mostly from cobblestone, which builders turn into stone bricks, smooth stone and stairs themselves. They add a little andesite for trim and some wood for doors, floors and roof beams. The Smithy's anvil, blast furnace and smithing table take about 40 raw iron. **Town Wall** pieces are 9 blocks long, with the battlements on the side facing away from you when placed, so the walkway faces the town. Lay them end to end, and put a **Gatehouse** where a road passes through.

**Bridges** are 15 blocks long and start where you click. Click the last block of the bank and turn the ghost with **R** until it reaches across to the far side. Its deck is level with the block you click, and its piers go three blocks down into the water. For a wider river, place a second bridge starting where the first one ends.

They live in `src/main/resources/township/blueprints/` as plain JSON: a palette of characters mapped to block states, and layers from bottom to top, written as rows from north to south. A space means "leave as it is" and a dot means "must be air"; the front faces south. Two optional fields: `"ground": n` puts the bottom `n` layers below the clicked block, for piers or foundations, and `"anchor": "front"` starts the blueprint at the clicked block, reaching away from the player, instead of centring it there. To add one, drop a file in and list it in `index.json`.

## Railways

With Iron Horse installed, a town can have a railway built to any other town within 2048 blocks, free settlements and other players' towns included. Open **Railways** at the bottom of the hall's Construction tab, where the towns are listed nearest first, and press **Lay** beside one. The hall surveys a route in a few seconds and tells you how long the line is and how much Railway Track it takes, then puts it on the construction list like any other order, so your builders take it up in turn.

**The route** runs from the edge of your town to the edge of the other, clear of every town on the way. It winds round hills rather than over them, climbs no steeper than 1 in 20, and crosses rivers and lakes only where it must, all in the long, even curves trains like.

**The work** goes a stretch of about 32 blocks at a time, outwards from your town. On each stretch the builders shape the ground first:
- they cut a way 7 blocks wide and 6 high through rises and woods;
- they bank up hollows up to 5 blocks deep with earth or stone, whichever the town has most of (dirt, cobblestone, cobbled deepslate, stone, andesite, diorite, granite, tuff, coarse dirt, netherrack or mud);
- they carry the line over water and deeper dips on a timber trestle: a plank deck on log legs every 8 blocks, in the wood the stockpile holds most of.

Then they lay the stretch's track, joined to the last, and move on. The track is Iron Horse's own, the same as the Track Layer lays: you can drive on it, branch off it and pick it up as usual. The builders make the track themselves from iron ingots and wooden slabs when the stockpile has none, take enough along for a few stretches at a time, and walk back down the line to town for more.

They cut only through land as nature made it, such as earth, rock, sand, snow, trees and plants, and leave anything someone built where it stands. What they dig up that the work can use, they keep for the banks; the rest is left where it falls. The railhead, and the builders out along the line, stay loaded while the town is, so the work goes on while you are in town; it pauses when you leave and carries on when you are back. The line ends at the edge of each town. At each end the builders put up an Iron Horse **station sign** beside the track, named for the town there and set as a terminus, so a train on automatic runs from one town to the other and back. They make the signs themselves from a sign, an iron ingot and a lantern if the stockpile has none, and put up this town's as soon as the first stretch is down. If the line ends where no sign can stand, that end goes without.

## Looks

Villagers are drawn with the player model and a generated skin: body shape, skin tone, hair style and colour, eye colour, facial hair and clothes. Each villager's look and name come from its UUID, so every client sees the same person without any syncing. Their profession decides their working clothes, such as the librarian's red robe, the butcher's white apron or the farmer's tunic. Hired villagers dress for their Township job instead: builders like masons, woodcutters like fletchers, miners like toolsmiths, farmers like farmers, herders like shepherds and fishers like fishermen. Workers still waiting for a job wear everyday clothes.

The **character creator** opens the first time you join a world. It offers the same choices and shows them live on your character. **Keep my skin** keeps your usual Minecraft skin. You can reopen it any time with `/township appearance`. Everyone on a server sees each other's chosen looks.

Villagers no longer make the vanilla "hrmm" sounds: their chatter, trade grunts and celebrations are silent, and when hurt or killed they sound like players. Workstation sounds are unchanged. They use the ordinary player model, so player animation packs such as Fresh Moves (through Entity Model Features) animate villagers as well as players. Such packs move the limbs while the model is drawn, later than vanilla copies each limb's pose onto its outer layer, which used to leave hair, hats and clothing bobbing on their own. Township now makes each outer layer follow its limb right before it is drawn, for villagers and players alike. Packs such as Fresh Moves with animated eyes draw eyes from the unused corners of a skin; Township keeps those corners clear on the skins it paints, apart from an eye template matching the face, so its characters blink and look about with their own eyes.

### MCA skin packs

Township can use skin packs made for Minecraft Comes Alive, such as *Vanilla Medieval*, and MCA itself doesn't need to be installed. Enable the pack as an ordinary resource pack; Township picks up its `assets/mca/skins` layers automatically. Villagers are then put together the way MCA does it:

- **Skin:** one of the pack's base skins, tinted from its `villager_skin.png` colour map.
- **Face:** the irises take the villager's eye colour.
- **Clothing:** the pack's outfit for the villager's profession and gender. Children wear its children's clothes, and professions the pack doesn't cover get everyday clothes.
- **Hair:** tinted to the hair colour.

The character creator then offers the pack's skins, faces, hair and outfits, along with skin tone, hair colour and eye colour. Without such a pack, Township draws its own skins as above.

## Build & run (Arch)

```fish
sudo pacman -S --needed jdk21-openjdk
./gradlew runClient   # test in a dev client
./gradlew build       # → build/libs/township-1.0.0.jar
```

Drop the jar into `~/.minecraft/mods` of a NeoForge 1.21.1 profile. The mod is needed on both the server and the client.

Building needs Iron Horse built first (`../iron-horse/build/libs/ironhorse-1.0.0.jar`), for the railways; Township runs without Iron Horse installed.
