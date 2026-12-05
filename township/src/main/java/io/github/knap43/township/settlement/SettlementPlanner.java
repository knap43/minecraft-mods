package io.github.knap43.township.settlement;

import io.github.knap43.township.TownshipRegistry;
import io.github.knap43.township.blueprint.Blueprint;
import io.github.knap43.township.blueprint.Blueprints;
import io.github.knap43.township.town.SiteType;
import io.github.knap43.township.worker.Job;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Lays out a settlement: its streets first, then its walls, its hall and stores in the middle, and
 * homes, workshops, farms and pens along the streets, with the farms towards the edges. Then it
 * decides who lives where, which of them work for the town and at which work site.
 */
final class SettlementPlanner {
    /** A straight street, three blocks wide, centred on {@code fixed}. */
    private record Street(boolean alongX, int fixed, int from, int to, boolean main) {
    }

    private record Sample(int y, boolean wet) {
    }

    /** The most a building's footprint may rise or fall before the spot is passed over. */
    private static final int MAX_SLOPE = 5;
    /** How far past the homes an unwalled settlement's fields and pens reach. */
    private static final int FIELDS = 14;
    /** A city's walls run this far from its centre: eleven wall pieces of nine to a side. */
    private static final int CITY_WALL = 49;

    private final Structure.GenerationContext ctx;
    private final RandomSource random;
    private final int cx, cz;
    private int centreY;
    private SettlementTier tier = SettlementTier.HAMLET;
    private String wood = "oak";
    private int limit;

    private final Map<Long, Sample> samples = new HashMap<>();
    private final List<BoundingBox> taken = new ArrayList<>();
    private final List<StructurePiece> ground = new ArrayList<>();
    private final List<BuildingPiece> buildings = new ArrayList<>();
    private final Map<String, Integer> counts = new HashMap<>();

    SettlementPlanner(Structure.GenerationContext ctx) {
        this.ctx = ctx;
        this.random = ctx.random();
        this.cx = ctx.chunkPos().getMiddleBlockX();
        this.cz = ctx.chunkPos().getMiddleBlockZ();
    }

    BlockPos centre() {
        return new BlockPos(cx, centreY + 1, cz);
    }

    List<StructurePiece> plan() {
        Sample c = sample(cx, cz);
        if (c.wet) return List.of();
        centreY = c.y;
        // Checked here as well as by the game afterwards, to spare laying out a settlement in the wrong place.
        Holder<Biome> biome = ctx.biomeSource().getNoiseBiome(QuartPos.fromBlock(cx), QuartPos.fromBlock(centreY + 1),
                QuartPos.fromBlock(cz), ctx.randomState().sampler());
        if (!ctx.validBiome().test(biome)) return List.of();
        tier = SettlementTier.roll(random);
        // A settlement by a lake or the sea comes out smaller, so it does not sprawl into the water.
        while (tier != SettlementTier.HAMLET && wetShare(tier.radius + 6) > 0.2) tier = SettlementTier.byIndex(tier.ordinal() - 1);
        limit = tier.radius;
        wood = woodOf(biome);

        List<Street> streets = streets();
        for (Street s : streets) {
            taken.add(s.alongX ? new BoundingBox(s.from, 0, s.fixed - 1, s.to, 0, s.fixed + 1)
                    : new BoundingBox(s.fixed - 1, 0, s.from, s.fixed + 1, 0, s.to));
        }
        Street main = streets.get(0);

        BuildingPiece hall = placeHall(main);
        if (hall == null) return List.of();
        hall.stocked = true;
        BlockPos hallBlock = hall.blockOf(TownshipRegistry.TOWN_HALL.get());
        int hallSide = hall.origin.getZ() < main.fixed ? -1 : 1;
        BuildingPiece store = tryPlace("storehouse", main, hallSide, hall.getBoundingBox().maxX() + 2, false);
        if (store == null) store = tryPlace("storehouse", main, hallSide, hall.getBoundingBox().minX() - 2, true);
        if (store != null) store.stocked = true;
        if (tier != SettlementTier.HAMLET) tryPlace("well", main, -hallSide, cx + 3, false);

        if (tier == SettlementTier.CITY) cityWalls();
        else if (tier == SettlementTier.TOWN) palisade();
        else if (tier == SettlementTier.VILLAGE) {
            if (tryPlace("watchtower", main, 1, main.to - 7, false) == null) tryPlace("watchtower", main, -1, main.from + 2, false);
        }

        fill(streets);
        for (Street s : streets) layStreet(s);

        settle(hall, hallBlock);

        List<StructurePiece> pieces = new ArrayList<>(ground);
        pieces.addAll(buildings);
        return pieces;
    }

    // ---- terrain ---------------------------------------------------------------------------

    private Sample sample(int x, int z) {
        return samples.computeIfAbsent(BlockPos.asLong(x, 0, z), k -> {
            int surface = ctx.chunkGenerator().getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, ctx.heightAccessor(), ctx.randomState()) - 1;
            int floor = ctx.chunkGenerator().getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, ctx.heightAccessor(), ctx.randomState()) - 1;
            return new Sample(surface, floor < surface);
        });
    }

    private double wetShare(int r) {
        int wet = 0, all = 0;
        for (int i = -2; i <= 2; i++) {
            for (int j = -2; j <= 2; j++) {
                all++;
                if (sample(cx + i * r / 2, cz + j * r / 2).wet) wet++;
            }
        }
        return wet / (double) all;
    }

    private static String woodOf(Holder<Biome> biome) {
        if (biome.is(BiomeTags.IS_SAVANNA)) return "acacia";
        if (biome.is(BiomeTags.IS_JUNGLE)) return "jungle";
        if (biome.is(BiomeTags.IS_TAIGA) || biome.is(Biomes.SNOWY_PLAINS) || biome.is(Biomes.GROVE)
                || biome.is(Biomes.SNOWY_SLOPES) || biome.is(Biomes.ICE_SPIKES)) return "spruce";
        if (biome.is(Biomes.DARK_FOREST)) return "dark_oak";
        if (biome.is(Biomes.BIRCH_FOREST) || biome.is(Biomes.OLD_GROWTH_BIRCH_FOREST)) return "birch";
        if (biome.is(Biomes.CHERRY_GROVE)) return "cherry";
        if (biome.is(Biomes.MANGROVE_SWAMP)) return "mangrove";
        return "oak";
    }

    // ---- streets ---------------------------------------------------------------------------

    private List<Street> streets() {
        int r = tier.radius;
        int reach = switch (tier) {
            case CITY -> CITY_WALL + 10;
            case TOWN -> r + 10;
            default -> r + FIELDS;
        };
        List<Street> out = new ArrayList<>();
        out.add(new Street(true, cz, cx - reach, cx + reach, true));
        if (tier != SettlementTier.HAMLET) out.add(new Street(false, cx, cz - reach, cz + reach, true));
        if (tier == SettlementTier.TOWN || tier == SettlementTier.CITY) {
            int o = r / 2 + 1;
            out.add(new Street(true, cz - o, cx - r + 4, cx + r - 4, false));
            out.add(new Street(true, cz + o, cx - r + 4, cx + r - 4, false));
            if (tier == SettlementTier.CITY) {
                out.add(new Street(false, cx - o, cz - r + 4, cz + r - 4, false));
                out.add(new Street(false, cx + o, cz - r + 4, cz + r - 4, false));
            }
        }
        return out;
    }

    /** Lays the street in short stretches, each on the level of the ground beneath it. */
    private void layStreet(Street s) {
        GroundPiece.Kind kind = tier == SettlementTier.CITY || tier == SettlementTier.TOWN && s.main
                ? GroundPiece.Kind.STONE_ROAD : GroundPiece.Kind.DIRT_ROAD;
        for (int a = s.from; a <= s.to; a += 8) {
            int b = Math.min(a + 7, s.to);
            int mid = (a + b) / 2;
            int y = s.alongX ? sample(mid, s.fixed).y : sample(s.fixed, mid).y;
            BoundingBox box = s.alongX ? new BoundingBox(a, y, s.fixed - 1, b, y + 2, s.fixed + 1)
                    : new BoundingBox(s.fixed - 1, y, a, s.fixed + 1, y + 2, b);
            ground.add(new GroundPiece(kind, wood, box));
        }
    }

    // ---- buildings -------------------------------------------------------------------------

    @Nullable
    private BuildingPiece placeHall(Street main) {
        String id = tier.ordinal() >= SettlementTier.TOWN.ordinal() ? "hall_stone" : "hall_timber";
        Blueprint bp = Blueprints.get(id);
        if (bp == null) return null;
        int start = tier == SettlementTier.HAMLET ? cx - bp.sizeX / 2 : cx + 3;
        for (int shift : new int[]{0, 4, -4, 8}) {
            for (int side : new int[]{-1, 1}) {
                BuildingPiece hall = tryPlace(id, main, side, start + shift, false);
                if (hall != null) return hall;
            }
        }
        return null;
    }

    /**
     * Places a building beside a street, facing it.
     *
     * @param along   where along the street the building starts (or ends, if {@code fromEnd})
     */
    @Nullable
    private BuildingPiece tryPlace(String id, Street street, int side, int along, boolean fromEnd) {
        Blueprint bp = Blueprints.get(id);
        if (bp == null) return null;
        Rotation rot = street.alongX ? (side < 0 ? Rotation.NONE : Rotation.CLOCKWISE_180)
                : (side < 0 ? Rotation.COUNTERCLOCKWISE_90 : Rotation.CLOCKWISE_90);
        BlockPos[] b = bp.bounds(BlockPos.ZERO, rot);
        int edge = street.fixed + side * 3;
        int ox, oz;
        if (street.alongX) {
            ox = fromEnd ? along - b[1].getX() : along - b[0].getX();
            oz = side < 0 ? edge - b[1].getZ() : edge - b[0].getZ();
        } else {
            oz = fromEnd ? along - b[1].getZ() : along - b[0].getZ();
            ox = side < 0 ? edge - b[1].getX() : edge - b[0].getX();
        }
        return placeAt(bp, ox, oz, rot, false);
    }

    /** Places a building with its origin at the given column, on the ground there, if the spot will do. */
    @Nullable
    private BuildingPiece placeAt(Blueprint bp, int x, int z, Rotation rot, boolean force) {
        BlockPos[] b = bp.bounds(new BlockPos(x, 0, z), rot);
        BoundingBox fp = new BoundingBox(b[0].getX(), 0, b[0].getZ(), b[1].getX(), 0, b[1].getZ());
        if (!force) {
            int limit = this.limit + (isField(bp.id) && !walled() ? FIELDS : 0);
            if (Math.abs(fp.minX() - cx) > limit || Math.abs(fp.maxX() - cx) > limit
                    || Math.abs(fp.minZ() - cz) > limit || Math.abs(fp.maxZ() - cz) > limit) return null;
            BoundingBox clearance = fp.inflatedBy(1);
            for (BoundingBox t : taken) {
                if (clearance.minX() <= t.maxX() && clearance.maxX() >= t.minX()
                        && clearance.minZ() <= t.maxZ() && clearance.maxZ() >= t.minZ()) return null;
            }
        }
        int[] ys = new int[5];
        Sample[] points = {sample(fp.minX(), fp.minZ()), sample(fp.maxX(), fp.minZ()), sample(fp.minX(), fp.maxZ()),
                sample(fp.maxX(), fp.maxZ()), sample(fp.getCenter().getX(), fp.getCenter().getZ())};
        for (int i = 0; i < 5; i++) {
            if (points[i].wet) return null;
            ys[i] = points[i].y;
        }
        Arrays.sort(ys);
        if (!force && ys[4] - ys[0] > MAX_SLOPE) return null;
        BuildingPiece piece = new BuildingPiece(bp, new BlockPos(x, ys[2], z), rot, wood, tier);
        taken.add(fp);
        buildings.add(piece);
        counts.merge(bp.id, 1, Integer::sum);
        return piece;
    }

    @Nullable
    private BuildingPiece placeAt(String id, int x, int z, Rotation rot, boolean force) {
        Blueprint bp = Blueprints.get(id);
        return bp == null ? null : placeAt(bp, x, z, rot, force);
    }

    /** Where building has got to along one side of a street, working outwards from the middle. */
    private static final class Cursor {
        final Street street;
        final int side, dir;
        int at;
        boolean done;

        Cursor(Street street, int side, int dir, int at) {
            this.street = street;
            this.side = side;
            this.dir = dir;
            this.at = at;
        }
    }

    /**
     * Builds along every street at once, outwards from the crossroads, so the settlement grows
     * evenly from its heart: homes near the middle, farms and pens towards the edge.
     */
    private void fill(List<Street> streets) {
        List<Cursor> cursors = new ArrayList<>();
        for (Street s : streets) {
            int middle = s.alongX ? cx : cz;
            for (int side : new int[]{-1, 1}) {
                for (int dir : new int[]{-1, 1}) cursors.add(new Cursor(s, side, dir, middle + dir * 3));
            }
        }
        boolean busy = true;
        while (busy) {
            busy = false;
            for (Cursor k : cursors) {
                if (k.done) continue;
                busy = true;
                step(k);
            }
        }
    }

    private void step(Cursor k) {
        Street s = k.street;
        if (k.dir > 0 ? k.at > s.to - 2 : k.at < s.from + 2) {
            k.done = true;
            return;
        }
        int middle = s.alongX ? cx : cz, across = s.alongX ? cz : cx;
        double d = Math.max(Math.abs(k.at - middle), Math.abs(s.fixed - across)) / (double) tier.radius;
        String id = choose(d);
        if (id == null) {
            k.at += k.dir * 4;
            return;
        }
        BuildingPiece p = tryPlace(id, s, k.side, k.at, k.dir < 0);
        if (p == null) {
            k.at += k.dir * 3;
            return;
        }
        BoundingBox box = p.getBoundingBox();
        int gap = 2 + random.nextInt(3);
        k.at = k.dir > 0 ? (s.alongX ? box.maxX() : box.maxZ()) + gap : (s.alongX ? box.minX() : box.minZ()) - gap;
    }

    private static boolean isField(String id) {
        return id.equals("farm_plot") || id.equals("animal_pen");
    }

    private boolean walled() {
        return tier == SettlementTier.TOWN || tier == SettlementTier.CITY;
    }

    @Nullable
    private String choose(double distance) {
        int homes = count("cottage") + count("stone_house");
        int farms = count("farm_plot") + count("animal_pen");
        int[] maxHomes = {5, 12, 24, 40};
        int[] maxFarms = {3, 5, 6, 4};
        int t = tier.ordinal();
        // Beyond the homes of an open settlement lie only its fields and pens.
        if (distance > 1.0) return farms < maxFarms[t] ? (random.nextInt(3) == 0 ? "animal_pen" : "farm_plot") : null;
        if (tier != SettlementTier.HAMLET && count("smithy") < (tier == SettlementTier.CITY ? 2 : 1)
                && distance < 0.6 && random.nextInt(5) == 0) return "smithy";
        if (farms < maxFarms[t] && distance > 0.5 && random.nextFloat() < (tier == SettlementTier.CITY ? 0.2F : 0.45F)) {
            return random.nextInt(3) == 0 ? "animal_pen" : "farm_plot";
        }
        if (t >= SettlementTier.TOWN.ordinal() && random.nextInt(8) == 0) return "lamp_post";
        if (homes >= maxHomes[t]) return farms < maxFarms[t] && distance > 0.4 ? "farm_plot" : null;
        return random.nextFloat() < tier.stone ? "stone_house" : "cottage";
    }

    private int count(String id) {
        return counts.getOrDefault(id, 0);
    }

    // ---- defences --------------------------------------------------------------------------

    /** A ring of stone wall with a gatehouse on every main street and a tower at each corner. */
    private void cityWalls() {
        int w = CITY_WALL;
        for (int i = 0; i < 11; i++) {
            int a = -w + 4 + 9 * i;
            String id = i == 5 ? "gatehouse" : "town_wall";
            placeAt(id, cx + a, cz - w, Rotation.NONE, true);
            placeAt(id, cx + a, cz + w, Rotation.CLOCKWISE_180, true);
            placeAt(id, cx - w, cz + a, Rotation.COUNTERCLOCKWISE_90, true);
            placeAt(id, cx + w, cz + a, Rotation.CLOCKWISE_90, true);
        }
        placeAt("stone_tower", cx - w, cz - w, Rotation.NONE, true);
        placeAt("stone_tower", cx + w, cz - w, Rotation.NONE, true);
        placeAt("stone_tower", cx - w, cz + w, Rotation.CLOCKWISE_180, true);
        placeAt("stone_tower", cx + w, cz + w, Rotation.CLOCKWISE_180, true);
    }

    /** A wooden stockade with gaps for the main streets, and a lookout inside each corner. */
    private void palisade() {
        int r = tier.radius + 5;
        for (int side = 0; side < 4; side++) {
            boolean alongX = side < 2;
            int fixed = (side % 2 == 0 ? -r : r) + (alongX ? cz : cx);
            int centre = alongX ? cx : cz;
            for (int a = -r; a <= r; a += 12) {
                int from = a, to = Math.min(a + 11, r);
                // Leave the gate open where the main street passes through.
                if (from <= 2 && to >= -2) {
                    if (from < -2) addPalisade(alongX, fixed, centre + from, centre - 3);
                    if (to > 2) addPalisade(alongX, fixed, centre + 3, centre + to);
                } else {
                    addPalisade(alongX, fixed, centre + from, centre + to);
                }
            }
        }
        int c = r - 4;
        placeAt("watchtower", cx - c, cz - c, Rotation.NONE, false);
        placeAt("watchtower", cx + c, cz - c, Rotation.NONE, false);
        placeAt("watchtower", cx - c, cz + c, Rotation.CLOCKWISE_180, false);
        placeAt("watchtower", cx + c, cz + c, Rotation.CLOCKWISE_180, false);
    }

    private void addPalisade(boolean alongX, int fixed, int from, int to) {
        if (to < from) return;
        int mid = (from + to) / 2;
        int y = alongX ? sample(mid, fixed).y : sample(fixed, mid).y;
        BoundingBox box = alongX ? new BoundingBox(from, y, fixed, to, y + 3, fixed) : new BoundingBox(fixed, y, from, fixed, y + 3, to);
        ground.add(new GroundPiece(GroundPiece.Kind.PALISADE, wood, box));
    }

    // ---- people ----------------------------------------------------------------------------

    /** Marks the work sites, decides who lives where, and hands it all to the hall. */
    private void settle(BuildingPiece hall, BlockPos hallBlock) {
        List<BuildingPiece.Site> sites = new ArrayList<>();
        List<BuildingPiece.Resident> workers = new ArrayList<>();
        int nextSite = 1;
        for (BuildingPiece p : buildings) {
            p.hall = hallBlock;
            BlockPos[] b = Blueprints.get(p.blueprintId).bounds(p.origin, p.rotation);
            int y = p.origin.getY();
            switch (p.blueprintId) {
                case "farm_plot" -> {
                    BuildingPiece.Site site = new BuildingPiece.Site(SiteType.FARM, b[0].atY(y), b[1].atY(y + 1), nextSite++);
                    sites.add(site);
                    workers.add(new BuildingPiece.Resident(Job.FARMER.name(), site.id()));
                }
                case "animal_pen" -> {
                    BuildingPiece.Site site = new BuildingPiece.Site(SiteType.PASTURE, b[0].atY(y), b[1].atY(y + 2), nextSite++);
                    sites.add(site);
                    workers.add(new BuildingPiece.Resident(Job.HERDER.name(), site.id()));
                    String animal = switch (random.nextInt(5)) {
                        case 0, 1, 2 -> BuildingPiece.SHEEP;
                        case 3 -> BuildingPiece.COW;
                        default -> BuildingPiece.PIG;
                    };
                    for (int i = 0; i < 4; i++) p.residents.add(new BuildingPiece.Resident(animal, -1));
                }
                case "watchtower", "stone_tower" -> p.residents.add(guard());
                case "gatehouse" -> {
                    p.residents.add(guard());
                    p.residents.add(guard());
                }
                case "smithy" -> p.residents.add(new BuildingPiece.Resident(BuildingPiece.CIVILIAN, -1));
                default -> {
                }
            }
        }

        BuildingPiece.Site forest = tier == SettlementTier.HAMLET ? null : forest(nextSite);
        if (forest != null) {
            sites.add(forest);
            int woodcutters = tier == SettlementTier.CITY ? 2 : 1;
            for (int i = 0; i < woodcutters; i++) workers.add(new BuildingPiece.Resident(Job.WOODCUTTER.name(), forest.id()));
        }

        // Townsfolk go to bed in the homes: workers first, then as many others as the place supports.
        int[] civilianCap = {3, 6, 10, 16};
        int civilians = 0;
        List<BuildingPiece> homes = new ArrayList<>();
        for (BuildingPiece p : buildings) if (p.blueprintId.equals("cottage") || p.blueprintId.equals("stone_house")) homes.add(p);
        Collections.shuffle(homes, new java.util.Random(random.nextLong()));
        for (BuildingPiece home : homes) {
            int beds = home.blueprintId.equals("stone_house") ? 2 : 1;
            for (int i = 0; i < beds; i++) {
                if (!workers.isEmpty()) home.residents.add(workers.remove(workers.size() - 1));
                else if (civilians < civilianCap[tier.ordinal()]) {
                    home.residents.add(new BuildingPiece.Resident(BuildingPiece.CIVILIAN, -1));
                    civilians++;
                }
            }
        }
        // Anyone left without a home lodges at the hall, along with the hall's own guard and golems.
        hall.residents.addAll(workers);
        int[] hallGuards = {1, 1, 2, 2};
        for (int i = 0; i < hallGuards[tier.ordinal()]; i++) hall.residents.add(guard());
        int golems = tier == SettlementTier.HAMLET ? random.nextInt(2) : tier.golems;
        for (int i = 0; i < golems; i++) hall.residents.add(new BuildingPiece.Resident(BuildingPiece.GOLEM, -1));

        hall.townName = PlaceNames.generate(random, tier);
        hall.sites.addAll(sites);
    }

    private static BuildingPiece.Resident guard() {
        return new BuildingPiece.Resident(Job.GUARD.name(), -1);
    }

    /** A stretch of open country just outside the settlement for its woodcutters to fell and replant. */
    @Nullable
    private BuildingPiece.Site forest(int id) {
        int outer = switch (tier) {
            case CITY -> CITY_WALL + 6;
            case TOWN -> tier.radius + 9;
            default -> tier.radius + FIELDS + 2;
        };
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        int start = random.nextInt(4);
        for (int i = 0; i < 4; i++) {
            int[] d = dirs[(start + i) % 4];
            int x = cx + d[0] * (outer + 13), z = cz + d[1] * (outer + 13);
            Sample s = sample(x, z);
            if (s.wet) continue;
            return new BuildingPiece.Site(SiteType.FOREST, new BlockPos(x - 12, s.y - 3, z - 12), new BlockPos(x + 11, s.y + 3, z + 11), id);
        }
        return null;
    }
}
