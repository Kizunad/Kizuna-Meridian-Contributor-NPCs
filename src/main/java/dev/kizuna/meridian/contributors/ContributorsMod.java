package dev.kizuna.meridian.contributors;

import dev.kizuna.meridian.story.fabric.StoryCast;
import dev.kizuna.meridian.story.fabric.StorySkins;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.resources.Identifier;
import org.slf4j.LoggerFactory;

/**
 * 贡献者人物库：初始化时（服务端、客户端各一次）读全部模组里的贡献者条目，皮肤登记给 {@link StorySkins}，
 * 人交给 {@link StoryCast}。加一位贡献者只放数据，不写 Java，见 docs/wiki/Adding-a-contributor.md。
 */
public final class ContributorsMod implements ModInitializer {
    public static final String ID = "meridian_contributors";

    @Override
    public void onInitialize() {
        var problems = new ArrayList<String>();
        var props = new ArrayList<ContributorProps.Prop>();
        var entries = new ArrayList<ContributorEntries.Entry>();
        var mods = FabricLoader.getInstance().getAllMods().stream()
                .sorted(Comparator.comparing(mod -> mod.getMetadata().getId())).toList();
        // 道具先注册：条目里 actions.held 写的物品，登记来客时要已经在。
        for (ModContainer mod : mods) {
            for (var root : mod.getRootPaths()) {
                try {
                    props.addAll(ContributorProps.read(root, problems));
                } catch (IOException unreadable) {
                    throw new UncheckedIOException(mod.getMetadata().getId() + " 的贡献者道具读不了", unreadable);
                }
            }
        }
        props.forEach(ContributorProps::register);
        for (ModContainer mod : mods) {
            for (var root : mod.getRootPaths()) {
                try {
                    entries.addAll(ContributorEntries.read(root, problems));
                } catch (IOException unreadable) {
                    throw new UncheckedIOException(mod.getMetadata().getId() + " 的贡献者条目读不了", unreadable);
                }
            }
        }
        for (var entry : entries) {
            try {
                StorySkins.register(entry.walkOn().id(), Identifier.parse(entry.texture()));
                StoryCast.walkOn(entry.walkOn());
            } catch (IllegalArgumentException rejected) {
                problems.add(entry.walkOn().id() + "：" + rejected.getMessage());
            }
        }
        if (!problems.isEmpty()) {
            throw new IllegalStateException("贡献者条目有误：\n" + String.join("\n", problems));
        }
        LoggerFactory.getLogger(ID).info("登记贡献者 {} 位：{}；道具 {} 样", entries.size(),
                String.join("、", entries.stream().map(e -> e.walkOn().id()).toList()), props.size());
    }

    /** 本库读到的来客 ID（测试用）。 */
    static List<String> ids() {
        return StoryCast.walkOns().stream().map(StoryCast.WalkOn::id).toList();
    }
}
