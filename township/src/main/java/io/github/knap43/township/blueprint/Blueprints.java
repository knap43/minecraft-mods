package io.github.knap43.township.blueprint;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.knap43.township.Township;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The blueprint catalogue, read from {@code /township/blueprints} inside the mod jar so the client
 * and the server always hold the same set.
 *
 * <p>Each file has a {@code palette} of characters to block states and {@code layers}, bottom to top;
 * a layer is a list of rows north to south, each row west to east. A space means "leave as it is",
 * a dot means "must be air". Two optional fields: {@code ground}, the number of layers that lie
 * below the clicked block (layer {@code ground} replaces it; default 0), and {@code anchor}: "front"
 * puts the front row on the clicked block so the blueprint reaches away from the player, as a
 * bridge does from the bank; the default centres it on the click.
 */
public final class Blueprints {
    private static Map<String, Blueprint> all;
    /** Buildings only generated settlements raise, such as their halls; not in the catalogue. */
    private static Map<String, Blueprint> settlementOnly;

    private Blueprints() {
    }

    /** The catalogue players order buildings from. */
    public static synchronized Map<String, Blueprint> all() {
        if (all == null) {
            Map<String, Blueprint> catalogue = load("blueprints");
            // Epic Structures' houses join the catalogue after Township's own, when that mod is installed.
            EpicBlueprints.load(catalogue);
            all = Collections.unmodifiableMap(catalogue);
            settlementOnly = Collections.unmodifiableMap(load("settlement"));
        }
        return all;
    }

    /** A blueprint from the catalogue or one of those only generated settlements use. */
    public static Blueprint get(String id) {
        Blueprint b = all().get(id);
        return b != null ? b : settlementOnly.get(id);
    }

    private static Map<String, Blueprint> load(String list) {
        Map<String, Blueprint> map = new LinkedHashMap<>();
        JsonObject index = read("index");
        if (index == null || !index.has(list)) return map;
        for (JsonElement e : index.getAsJsonArray(list)) {
            String id = e.getAsString();
            try {
                JsonObject json = read(id);
                if (json != null) map.put(id, parse(id, json));
            } catch (Exception ex) {
                Township.LOG.error("Could not load blueprint {}", id, ex);
            }
        }
        return map;
    }

    private static JsonObject read(String name) {
        try (InputStream in = Blueprints.class.getResourceAsStream("/township/blueprints/" + name + ".json")) {
            if (in == null) {
                Township.LOG.error("Missing blueprint resource {}", name);
                return null;
            }
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (Exception ex) {
            Township.LOG.error("Could not read blueprint resource {}", name, ex);
            return null;
        }
    }

    private static Blueprint parse(String id, JsonObject json) throws Exception {
        Map<Character, BlockState> palette = new HashMap<>();
        palette.put('.', Blocks.AIR.defaultBlockState());
        for (Map.Entry<String, JsonElement> en : json.getAsJsonObject("palette").entrySet()) {
            BlockState state = BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), en.getValue().getAsString(), false).blockState();
            palette.put(en.getKey().charAt(0), state);
        }
        JsonArray layers = json.getAsJsonArray("layers");
        int sizeY = layers.size(), sizeX = 0, sizeZ = 0;
        List<Blueprint.Entry> entries = new ArrayList<>();
        for (int y = 0; y < sizeY; y++) {
            JsonArray rows = layers.get(y).getAsJsonArray();
            sizeZ = Math.max(sizeZ, rows.size());
            for (int z = 0; z < rows.size(); z++) {
                String row = rows.get(z).getAsString();
                sizeX = Math.max(sizeX, row.length());
                for (int x = 0; x < row.length(); x++) {
                    char c = row.charAt(x);
                    if (c == ' ') continue;
                    BlockState state = palette.get(c);
                    if (state == null) throw new IllegalArgumentException("Unknown palette key '" + c + "' in " + id);
                    entries.add(new Blueprint.Entry(new BlockPos(x, y, z), state));
                }
            }
        }
        int ground = json.has("ground") ? json.get("ground").getAsInt() : 0;
        boolean front = json.has("anchor") && "front".equals(json.get("anchor").getAsString());
        return new Blueprint(id, json.get("name").getAsString(), json.get("description").getAsString(),
                sizeX, sizeY, sizeZ, Math.max(0, Math.min(ground, sizeY - 1)), front, entries);
    }
}
