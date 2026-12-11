package dev.kizuna.meridian.contributors;

import com.google.gson.JsonParser;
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
import java.util.stream.Stream;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.component.ItemLore;

/**
 * 贡献者手里拿的道具（昧妄的黑陶小葫芦这类）：任何模组在 {@code data/<命名空间>/contributor_prop/<名>.json} 放一份，
 * 就注册一样物品 {@code <命名空间>:<名>}，条目的 {@code actions.held} 写它的 ID，来客出场时拿在主手。
 *
 * <p>同一模组里还要有：物品模型 {@code assets/<命名空间>/items/<名>.json}、16×16 贴图
 * {@code assets/<命名空间>/textures/item/<名>.png}、中英 lang 的名字 {@code item.<命名空间>.<名>} 和一句说明
 * {@code item.<命名空间>.<名>.lore}（显示在物品提示里）。道具只是拿在手上的样子：没有用处，不进创造栏，没有配方，
 * 来客死了也不掉；条目的 {@code gift} 写了它，处熟了他会送玩家一只。文件内容是一个对象，眼下没有要填的字段，写 {@code {}} 就行。
 */
final class ContributorProps {
    static final String FOLDER = "contributor_prop";
    private static final int ICON_SIZE = 16;

    /** 一样道具：ID、它在哪个模组根目录下（查资源用）。 */
    record Prop(String id, Path root) { }

    private ContributorProps() { }

    /** 读一个模组根目录下的全部道具，校验资源齐不齐；{@code problems} 收集问题。 */
    static List<Prop> read(Path root, List<String> problems) throws IOException {
        var props = new ArrayList<Prop>();
        var data = root.resolve("data");
        if (!Files.isDirectory(data)) {
            return props;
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
                String fileName = file.getFileName().toString();
                String name = fileName.substring(0, fileName.length() - ".json".length());
                String id = ns + ":" + name;
                int before = problems.size();
                try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                    JsonParser.parseReader(reader).getAsJsonObject();
                } catch (RuntimeException invalid) {
                    problems.add(id + "：读不了 " + invalid.getMessage());
                    continue;
                }
                check(root, ns, name, id, problems);
                if (problems.size() == before) {
                    props.add(new Prop(id, root));
                }
            }
        }
        return props;
    }

    private static void check(Path root, String ns, String name, String id, List<String> problems)
            throws IOException {
        var assets = root.resolve("assets").resolve(ns);
        if (!Files.isRegularFile(assets.resolve("items").resolve(name + ".json"))) {
            problems.add(id + "：缺物品模型 assets/" + ns + "/items/" + name + ".json");
        }
        var icon = assets.resolve("textures").resolve("item").resolve(name + ".png");
        if (!Files.isRegularFile(icon)) {
            problems.add(id + "：缺贴图 assets/" + ns + "/textures/item/" + name + ".png");
        } else {
            try (InputStream in = Files.newInputStream(icon)) {
                byte[] head = in.readNBytes(24);
                int width = head.length == 24 ? java.nio.ByteBuffer.wrap(head, 16, 4).getInt() : -1;
                int height = head.length == 24 ? java.nio.ByteBuffer.wrap(head, 20, 4).getInt() : -1;
                if (width != ICON_SIZE || height != ICON_SIZE) {
                    problems.add(id + "：贴图要 16×16，现在是 " + width + "×" + height);
                }
            }
        }
        String key = "item." + ns + "." + name;
        for (String language : ContributorEntries.LANGUAGES) {
            var file = assets.resolve("lang").resolve(language + ".json");
            Map<String, String> lang = new HashMap<>();
            if (Files.isRegularFile(file)) {
                try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                    JsonParser.parseReader(reader).getAsJsonObject().entrySet()
                            .forEach(e -> lang.put(e.getKey(), e.getValue().getAsString()));
                }
            }
            var missing = List.of(key, key + ".lore").stream().filter(k -> lang.getOrDefault(k, "").isBlank())
                    .toList();
            if (!missing.isEmpty()) {
                problems.add(id + "：" + language + " 缺 " + String.join("、", missing));
            }
        }
    }

    /** 注册成物品：一次拿一个，提示里一句说明。同一 ID 已注册（服务端、客户端在同一进程）就不再注册。 */
    static void register(Prop prop) {
        var id = Identifier.parse(prop.id());
        if (BuiltInRegistries.ITEM.containsKey(id)) {
            return;
        }
        var key = ResourceKey.create(Registries.ITEM, id);
        var lore = new ItemLore(List.of(Component.translatable(
                "item." + id.getNamespace() + "." + id.getPath() + ".lore")));
        var properties = new Item.Properties().setId(key).stacksTo(1).component(DataComponents.LORE, lore);
        Registry.register(BuiltInRegistries.ITEM, key, new Item(properties));
    }
}
