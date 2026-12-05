package io.github.knap43.township.blueprint;

import io.github.knap43.township.Township;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.JigsawBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.ModList;
import net.neoforged.neoforgespi.language.IModFileInfo;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

/**
 * The houses of Epic Structures: Villages, read from that mod's own jar when it is installed and
 * offered in the catalogue beside Township's blueprints. Nothing of Epic Structures is shipped with
 * Township; without it, this adds nothing.
 */
final class EpicBlueprints {
    static final String MOD_ID = "mr_epic_structuresvillagesstandaloneedition";
    private static final String[] STYLES = {"plains", "desert", "savanna", "snowy", "taiga"};

    private EpicBlueprints() {
    }

    /** Every Epic house, keyed by an id such as {@code epic/plains/big_house_1}, in catalogue order. */
    static void load(Map<String, Blueprint> into) {
        if (!ModList.get().isLoaded(MOD_ID)) return;
        IModFileInfo file = ModList.get().getModFileById(MOD_ID);
        if (file == null) return;
        int before = into.size();
        for (String style : STYLES) {
            Path dir = file.getFile().findResource("data", "epic", "structure", "village", style, "houses");
            if (!Files.isDirectory(dir)) continue;
            List<Path> houses;
            try (Stream<Path> s = Files.list(dir)) {
                houses = s.filter(p -> p.getFileName().toString().endsWith(".nbt")).sorted().toList();
            } catch (Exception e) {
                Township.LOG.error("Could not list Epic Structures' {} houses", style, e);
                continue;
            }
            for (Path p : houses) {
                String file_ = p.getFileName().toString();
                String stem = file_.substring(0, file_.length() - 4);
                String id = "epic/" + style + "/" + stem.replaceFirst("^" + style + "_", "");
                try (InputStream in = Files.newInputStream(p)) {
                    Blueprint b = convert(id, style, stem, NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap()));
                    if (b != null) {
                        b.group = title(style);
                        into.put(id, b);
                    }
                } catch (Exception e) {
                    Township.LOG.error("Could not read Epic Structures' house {}", stem, e);
                }
            }
        }
        Township.LOG.info("Borrowed {} houses from Epic Structures: Villages", into.size() - before);
    }

    /** A structure template made into a blueprint whose front, its entrance, faces south. */
    private static Blueprint convert(String id, String style, String stem, CompoundTag tag) {
        ListTag sizeTag = tag.getList("size", Tag.TAG_INT);
        int sx = sizeTag.getInt(0), sy = sizeTag.getInt(1), sz = sizeTag.getInt(2);
        ListTag paletteTag = tag.getList("palette", Tag.TAG_COMPOUND);
        if (paletteTag.isEmpty() && tag.contains("palettes")) paletteTag = tag.getList("palettes", Tag.TAG_LIST).getList(0);
        BlockState[] palette = new BlockState[paletteTag.size()];
        for (int i = 0; i < palette.length; i++) palette[i] = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), paletteTag.getCompound(i));

        Map<BlockPos, BlockState> grid = new HashMap<>();
        Direction front = null, streetSide = null;
        for (Tag t : tag.getList("blocks", Tag.TAG_COMPOUND)) {
            CompoundTag b = (CompoundTag) t;
            int index = b.getInt("state");
            if (index < 0 || index >= palette.length) continue;
            ListTag pos = b.getList("pos", Tag.TAG_INT);
            BlockPos local = new BlockPos(pos.getInt(0), pos.getInt(1), pos.getInt(2));
            BlockState state = palette[index];
            if (state.is(Blocks.STRUCTURE_VOID)) continue;
            if (state.is(Blocks.JIGSAW)) {
                CompoundTag nbt = b.getCompound("nbt");
                // Its front is where it joins the street: its entrance, or failing that a street joint.
                Direction facing = state.getValue(JigsawBlock.ORIENTATION).front();
                if (facing.getAxis().isHorizontal()) {
                    if (nbt.getString("name").endsWith("building_entrance")) front = facing;
                    else if (streetSide == null && nbt.getString("target").endsWith("streets")) streetSide = facing;
                }
                state = finalState(nbt.getString("final_state"));
                if (state == null) continue;
            }
            // Loose grass and ferns are the ground's own; a builder leaves whatever grows there.
            if (!state.isAir() && state.canBeReplaced() && state.getFluidState().isEmpty()) continue;
            grid.put(local, state);
        }
        if (grid.isEmpty()) return null;
        if (front == null) front = streetSide;

        // Air is kept only beneath the top of the building in each column: the rooms and doorways to
        // clear, not the open sky above it.
        Map<Long, Integer> top = new HashMap<>();
        for (Map.Entry<BlockPos, BlockState> e : grid.entrySet()) {
            if (e.getValue().isAir()) continue;
            top.merge(columnKey(e.getKey()), e.getKey().getY(), Math::max);
        }

        Rotation rotation = toSouth(front);
        boolean turned = rotation == Rotation.CLOCKWISE_90 || rotation == Rotation.COUNTERCLOCKWISE_90;
        List<Blueprint.Entry> entries = new ArrayList<>();
        for (Map.Entry<BlockPos, BlockState> e : grid.entrySet()) {
            BlockPos p = e.getKey();
            if (e.getValue().isAir()) {
                Integer t = top.get(columnKey(p));
                if (t == null || p.getY() > t) continue;
            }
            entries.add(new Blueprint.Entry(turn(p, rotation, sx, sz), e.getValue().rotate(rotation)));
        }
        String name = title(stem.replaceFirst("^" + style + "_", "")) + " (" + title(style) + ")";
        String description = "A " + style + " building from Epic Structures: Villages.";
        return new Blueprint(id, name, description, turned ? sz : sx, sy, turned ? sx : sz, 0, false, entries);
    }

    private static BlockState finalState(String text) {
        if (text.isEmpty()) return Blocks.AIR.defaultBlockState();
        try {
            BlockState state = BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), text, false).blockState();
            return state.is(Blocks.STRUCTURE_VOID) ? null : state;
        } catch (Exception e) {
            return Blocks.AIR.defaultBlockState();
        }
    }

    private static long columnKey(BlockPos p) {
        return ((long) p.getX() << 32) | (p.getZ() & 0xffffffffL);
    }

    /** The turn that brings a building's entrance, on its {@code front} side, round to the south. */
    private static Rotation toSouth(Direction front) {
        if (front == null) return Rotation.NONE;
        return switch (front) {
            case NORTH -> Rotation.CLOCKWISE_180;
            case EAST -> Rotation.CLOCKWISE_90;
            case WEST -> Rotation.COUNTERCLOCKWISE_90;
            default -> Rotation.NONE;
        };
    }

    /** {@code p} turned about the vertical with the template's corner kept at the origin. */
    private static BlockPos turn(BlockPos p, Rotation rotation, int sx, int sz) {
        int x = p.getX(), z = p.getZ();
        return switch (rotation) {
            case CLOCKWISE_90 -> new BlockPos(sz - 1 - z, p.getY(), x);
            case CLOCKWISE_180 -> new BlockPos(sx - 1 - x, p.getY(), sz - 1 - z);
            case COUNTERCLOCKWISE_90 -> new BlockPos(z, p.getY(), sx - 1 - x);
            default -> p;
        };
    }

    private static String title(String snake) {
        StringBuilder out = new StringBuilder();
        for (String word : snake.split("_")) {
            if (word.isEmpty()) continue;
            if (!out.isEmpty()) out.append(' ');
            out.append(word.substring(0, 1).toUpperCase(Locale.ROOT)).append(word.substring(1));
        }
        return out.toString();
    }
}
