package dev.kizuna.meridian.contributors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import org.junit.Test;

/**
 * 发行内容自查（不起游戏）：每位贡献者的皮肤是 64×64、互不相同；中英两份 lang 键一一对上、没有空串；
 * 中文台词里不出现阿拉伯数字（叙事用语不出数字）。完整的键清单在游戏里由 ContributorEntries 按场合分组核对。
 */
public final class ContributorDataTest {
    private static final Path RESOURCES = Path.of("src/main/resources");
    private static final String NAMESPACE = "meridian_contributors";

    @Test
    public void skinsAreDistinct64Squares() throws Exception {
        var seen = new HashMap<String, Path>();
        for (var png : list(RESOURCES.resolve("assets/" + NAMESPACE + "/textures/entity/contributor"), ".png")) {
            var image = ImageIO.read(png.toFile());
            assertEquals(png + " 宽", 64, image.getWidth());
            assertEquals(png + " 高", 64, image.getHeight());
            var digest = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(png));
            var before = seen.put(java.util.HexFormat.of().formatHex(digest), png);
            assertTrue(png + " 和 " + before + " 是同一张", before == null);
        }
    }

    @Test
    public void everyEntryHasItsSkinAndBothLanguagesMatch() throws IOException {
        var zh = lang("zh_cn");
        var en = lang("en_us");
        assertEquals("中英两份 lang 的键不一致", zh.keySet(), en.keySet());
        for (var e : zh.entrySet()) {
            assertTrue(e.getKey() + " 中文为空", !e.getValue().isBlank());
            assertTrue(e.getKey() + " 英文为空", !en.get(e.getKey()).isBlank());
            assertTrue(e.getKey() + " 中文台词里有阿拉伯数字：" + e.getValue(), !e.getValue().matches(".*[0-9].*"));
        }
        var entries = list(RESOURCES.resolve("data/" + NAMESPACE + "/contributor"), ".json");
        assertTrue("一位贡献者也没有", !entries.isEmpty());
        var ids = new HashSet<String>();
        for (var file : entries) {
            String id = file.getFileName().toString().replace(".json", "");
            ids.add(id);
            JsonObject json = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
            String skin = json.get("skin").getAsString();
            assertTrue(id + " 的皮肤不在本库", Files.isRegularFile(RESOURCES.resolve("assets/"
                    + skin.replace(":", "/"))));
            assertTrue(id + " 没有名字", zh.containsKey(json.get("name").getAsString()));
            String prefix = "contributor." + NAMESPACE + "." + id + ".";
            assertTrue(id + " 的键没按「contributor.<库>.<人>.」起头", json.get("name").getAsString().startsWith(prefix));
        }
        for (String key : zh.keySet()) {
            // contributor.<库>.<人>.… 归这个人；item.<库>.<人>_<物>… 是他随身的道具，也归他
            String third = key.split("\\.")[2];
            boolean owned = key.startsWith("item." + NAMESPACE + ".")
                    ? ids.stream().anyMatch(id -> third.startsWith(id + "_"))
                    : ids.contains(third);
            assertTrue(key + " 不属于任何一位贡献者", owned);
        }
    }

    private static Map<String, String> lang(String language) throws IOException {
        var file = RESOURCES.resolve("assets/" + NAMESPACE + "/lang/" + language + ".json");
        var map = new HashMap<String, String>();
        JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject().entrySet()
                .forEach(e -> map.put(e.getKey(), e.getValue().getAsString()));
        return map;
    }

    private static List<Path> list(Path folder, String suffix) throws IOException {
        try (Stream<Path> files = Files.list(folder)) {
            return files.filter(p -> p.toString().endsWith(suffix)).sorted().toList();
        }
    }
}
