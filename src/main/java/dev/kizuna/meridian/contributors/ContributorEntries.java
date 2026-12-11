package dev.kizuna.meridian.contributors;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.kizuna.meridian.story.fabric.StoryCast;
import dev.kizuna.playeranimation.mobs.MobClipIndex;
import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * 读贡献者条目：任何模组（本库、测试模组、以后别人的附属）在 {@code data/<命名空间>/contributor/<名>.json} 放一份，
 * 就是一位来客，ID 为 {@code <命名空间>:<名>}。同一模组里还要有皮肤 PNG 和中英两份 lang 里这位的全部键。
 *
 * <p>读取只看模组自带的文件（不走数据包重载）：皮肤要在客户端、服务端都在模组初始化时登记，数据包到不了客户端。
 * 校验不过把全部问题列出来抛错，启动失败，不静默跳过。
 */
final class ContributorEntries {
    static final String FOLDER = "contributor";
    static final List<String> LANGUAGES = List.of("zh_cn", "en_us");
    private static final int SKIN_SIZE = 64;

    /** 读好、校验过的一位：来客数据和皮肤贴图（{@code 命名空间:路径}，路径从 textures/ 起）。 */
    record Entry(StoryCast.WalkOn walkOn, String texture) { }

    private ContributorEntries() { }

    /** 读一个模组根目录下的全部条目；{@code problems} 收集问题，不在这里抛。 */
    static List<Entry> read(Path root, List<String> problems) throws IOException {
        var entries = new ArrayList<Entry>();
        var data = root.resolve("data");
        if (!Files.isDirectory(data)) {
            return entries;
        }
        List<Path> namespaces;
        try (Stream<Path> listed = Files.list(data)) {
            namespaces = listed.filter(Files::isDirectory).sorted().toList();
        }
        for (var namespace : namespaces) {
            var folder = namespace.resolve(FOLDER);
            if (!Files.isDirectory(folder)) {
                continue;
            }
            List<Path> files;
            try (Stream<Path> listed = Files.list(folder)) {
                files = listed.filter(p -> p.getFileName().toString().endsWith(".json")).sorted().toList();
            }
            String ns = namespace.getFileName().toString().replace("/", "");
            for (var file : files) {
                String name = file.getFileName().toString();
                String id = ns + ":" + name.substring(0, name.length() - ".json".length());
                try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                    var json = JsonParser.parseReader(reader).getAsJsonObject();
                    parse(root, id, json, problems).ifPresent(entries::add);
                } catch (RuntimeException invalid) {
                    problems.add(id + "：读不了 " + invalid.getMessage());
                }
            }
        }
        return entries;
    }

    static Optional<Entry> parse(Path root, String id, JsonObject json, List<String> problems)
            throws IOException {
        int before = problems.size();
        String name = string(json, "name", id, problems);
        String skin = string(json, "skin", id, problems);
        var body = json.has("body") ? json.getAsJsonObject("body") : new JsonObject();
        String sex = string(body, "sex", id, problems);
        String age = string(body, "age", id, problems);
        var occasions = new ArrayList<StoryCast.Occasion>();
        for (var element : array(json, "occasions")) {
            var o = element.getAsJsonObject();
            var groups = new ArrayList<StoryCast.Group>();
            for (var g : array(o, "groups")) {
                groups.add(new StoryCast.Group(g.getAsJsonObject().get("from").getAsInt(),
                        g.getAsJsonObject().get("talk").getAsInt()));
            }
            occasions.add(new StoryCast.Occasion(string(o, "at", id, problems), o.get("chance").getAsInt(),
                    o.has("rest_days") ? o.get("rest_days").getAsInt() : 0, string(o, "lines", id, problems), groups,
                    o.has("gift") ? Optional.of(gift(o.getAsJsonObject("gift"), id, problems)) : Optional.empty()));
        }
        int weight = json.has("pool") ? json.getAsJsonObject("pool").get("weight").getAsInt() : 0;
        var roles = new ArrayList<StoryCast.Role>();
        for (var element : array(json, "roles")) {
            var r = element.getAsJsonObject();
            roles.add(new StoryCast.Role(string(r, "story", id, problems), string(r, "role", id, problems)));
        }
        var actions = actions(json.has("actions") ? json.getAsJsonObject("actions") : new JsonObject());
        if (problems.size() > before) {
            return Optional.empty();
        }
        var walkOn = new StoryCast.WalkOn(id, name, id, sex, age, occasions, weight, roles, actions);
        checkSkin(root, id, skin, problems);
        checkLang(root, id, walkOn, problems);
        checkClips(id, actions, problems);
        occasions.forEach(o -> o.gift().ifPresent(gift -> checkGiftClip(id, gift, problems)));
        return problems.size() > before ? Optional.empty() : Optional.of(new Entry(walkOn, skin));
    }

    /**
     * 动作：{@code fireside}（火边坐的活计名）、{@code idle}（坐着的闲时手势）、{@code talk}（搭话手势）、{@code arrive}、
     * {@code leave}、{@code flee}（关键时刻的手势）、{@code held}（主手物品 ID）。名字是 PA-Mobs 的活计名、手势名，
     * 不带 {@code idle_}、{@code gesture_} 前缀。都可以不写。
     */
    static StoryCast.Actions actions(JsonObject json) {
        return new StoryCast.Actions(optional(json, "fireside"), strings(json, "idle"), strings(json, "talk"),
                optional(json, "arrive"), optional(json, "leave"), optional(json, "flee"), optional(json, "held"));
    }

    /**
     * 处熟了送的东西：{@code from} 第几次见面起送，{@code item} 送什么，{@code gesture} 递东西的手势（可以不写），
     * {@code show_ticks}、{@code give_ticks} 手势做到第几刻东西拿出来、交到玩家手里。手势多长从 PA 的剪辑读。
     */
    static StoryCast.Gift gift(JsonObject json, String id, List<String> problems) {
        String gesture = optional(json, "gesture");
        int give = json.get("give_ticks").getAsInt();
        return new StoryCast.Gift(json.get("from").getAsInt(), string(json, "item", id, problems), gesture,
                json.get("show_ticks").getAsInt(), give, MobClipIndex.ticks("gesture_" + gesture).orElse(give));
    }

    /** 递东西的手势要在 PA 的剪辑索引里，而且收手以前就交出去。 */
    private static void checkGiftClip(String id, StoryCast.Gift gift, List<String> problems) {
        String clip = "gesture_" + gift.gesture();
        if (gift.gesture().isEmpty()) {
            return;
        }
        if (!MobClipIndex.has(clip)) {
            problems.add(id + "：PA 的剪辑索引里没有 " + clip);
        } else if (gift.give() > gift.length()) {
            problems.add(id + "：" + clip + " 只有 " + gift.length() + " 刻，第 " + gift.give() + " 刻才交东西");
        }
    }

    /**
     * 动作名在 PA 的剪辑索引里都要有：活计要循环 {@code idle_<名>}（坐下、起身两段 {@code _enter}、{@code _exit} 也要有），
     * 手势要 {@code gesture_<名>}。来客穿玩家皮肤、按玩家骨架演，只查不带 {@code _robed} 的版本。
     */
    static void checkClips(String id, StoryCast.Actions actions, List<String> problems) {
        var clips = new ArrayList<String>();
        for (String idle : actions.idles()) {
            clips.addAll(List.of("idle_" + idle, "idle_" + idle + "_enter", "idle_" + idle + "_exit"));
        }
        actions.gestures().forEach(gesture -> clips.add("gesture_" + gesture));
        var missing = clips.stream().filter(clip -> !MobClipIndex.has(clip)).toList();
        if (!missing.isEmpty()) {
            problems.add(id + "：PA 的剪辑索引里没有 " + String.join("、", missing));
        }
    }

    /** 皮肤要在同一模组里，是 64×64 的 PNG（宽臂玩家皮肤，含外层）。 */
    private static void checkSkin(Path root, String id, String skin, List<String> problems) throws IOException {
        int colon = skin.indexOf(':');
        if (colon < 0 || !skin.substring(colon + 1).startsWith("textures/") || !skin.endsWith(".png")) {
            problems.add(id + "：皮肤要写成 命名空间:textures/….png，现在是 " + skin);
            return;
        }
        var png = root.resolve("assets").resolve(skin.substring(0, colon)).resolve(skin.substring(colon + 1));
        if (!Files.isRegularFile(png)) {
            problems.add(id + "：皮肤文件不在 " + png);
            return;
        }
        try (InputStream in = Files.newInputStream(png)) {
            byte[] head = in.readNBytes(24);
            boolean isPng = head.length == 24 && head[1] == 'P' && head[2] == 'N' && head[3] == 'G';
            int width = isPng ? java.nio.ByteBuffer.wrap(head, 16, 4).getInt() : -1;
            int height = isPng ? java.nio.ByteBuffer.wrap(head, 20, 4).getInt() : -1;
            if (width != SKIN_SIZE || height != SKIN_SIZE) {
                problems.add(id + "：皮肤要 64×64 PNG，现在是 " + width + "×" + height);
            }
        }
    }

    /** 名字键和每处场合的全部台词键，中英两份 lang 都要有、不能是空串。 */
    private static void checkLang(Path root, String id, StoryCast.WalkOn walkOn, List<String> problems)
            throws IOException {
        var keys = new ArrayList<String>();
        keys.add(walkOn.name());
        walkOn.occasions().forEach(o -> keys.addAll(o.keys()));
        String ns = id.substring(0, id.indexOf(':'));
        for (String language : LANGUAGES) {
            var file = root.resolve("assets").resolve(ns).resolve("lang").resolve(language + ".json");
            Map<String, String> lang = new HashMap<>();
            if (Files.isRegularFile(file)) {
                try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                    JsonParser.parseReader(reader).getAsJsonObject().entrySet()
                            .forEach(e -> lang.put(e.getKey(), e.getValue().getAsString()));
                }
            }
            var missing = keys.stream().filter(k -> lang.getOrDefault(k, "").isBlank()).toList();
            if (!missing.isEmpty()) {
                problems.add(id + "：" + language + " 缺 " + String.join("、", missing));
            }
        }
    }

    private static String string(JsonObject json, String field, String id, List<String> problems) {
        JsonElement value = json.get(field);
        if (value == null || !value.isJsonPrimitive() || value.getAsString().isBlank()) {
            problems.add(id + "：缺 " + field);
            return "";
        }
        return value.getAsString();
    }

    private static String optional(JsonObject json, String field) {
        return json.has(field) ? json.get(field).getAsString() : "";
    }

    private static List<String> strings(JsonObject json, String field) {
        var out = new ArrayList<String>();
        for (var element : array(json, field)) {
            out.add(element.getAsString());
        }
        return out;
    }

    private static JsonArray array(JsonObject json, String field) {
        return json.has(field) ? json.getAsJsonArray(field) : new JsonArray();
    }
}
