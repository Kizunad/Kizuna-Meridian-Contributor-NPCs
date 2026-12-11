package dev.kizuna.meridian.contributors;

import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import dev.kizuna.meridian.story.fabric.StoryCast;
import dev.kizuna.meridian.story.fabric.StorySkins;
import dev.kizuna.playeranimation.mobs.MobIdlePoses;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * 贡献者条目交到剧情手里以后：剧情读得到；叫来夜里的篝火，昧妄穿自己的皮、顶自己的名字走来坐下；群演池抽得到；
 * 见够次数他送一只黑陶小葫芦，一辈子一次；只放数据的测试条目（本测试模组的 json + png + lang，没有一行 Java）也照样出场；
 * 缺皮肤、缺台词的条目被拒。
 */
public final class ContributorGameTest {
    static final String MEIWANG = "meridian_contributors:meiwang";
    static final String PROBE = "meridian_contributors_gametest:probe";
    private static final int SECOND = 20;
    /** 测试场地外这么远生火：来客从 9–14 格外走来，离别的测试远一点。 */
    private static final int AWAY = 48;
    /**
     * 各块场地沿 z 错开这么多格（场地三十三格见方）。测试在场上沿 x 排成一行、每条原点隔十几格，
     * 场地要是也沿 x 错，就会压到隔壁那条的场地，清场把人家的火抹掉。
     */
    private static final int FIELD_STEP = 64;

    @GameTest
    public void storyReadsLibraryEntries(GameTestHelper test) {
        var meiwang = StoryCast.walkOn(MEIWANG).orElseThrow(() -> new IllegalStateException("剧情没读到昧妄"));
        test.assertTrue(meiwang.name().equals("contributor.meridian_contributors.meiwang.name"), "名字键不对");
        test.assertTrue(StorySkins.known(MEIWANG) && StorySkins.texture(MEIWANG).toString()
                .equals("meridian_contributors:textures/entity/contributor/meiwang.png"), "皮肤没登记或贴图不对");
        var campfire = meiwang.at(StoryCast.NIGHT_CAMPFIRE).orElseThrow(() -> new IllegalStateException("没有夜里的篝火"));
        test.assertTrue(campfire.chance() == 20 && campfire.restDays() == 3 && campfire.groups().size() == 3,
                "篝火的几率、间隔、分组不对：" + campfire);
        test.assertTrue(campfire.group(1) == 1 && campfire.group(3) == 2 && campfire.group(9) == 3, "见面分组算错");
        test.assertTrue(meiwang.sex().equals("男") && meiwang.poolWeight() == 1, "身份或群演池权重不对");
        test.assertTrue(StoryCast.walkOn(PROBE).isPresent(), "只放数据的测试条目没被读到");
        test.succeed();
    }

    @GameTest(maxTicks = 60 * SECOND)
    public void meiwangWalksInToTheNightCampfireWearingHisSkinAndName(GameTestHelper test) {
        var scene = new Fireside(test, 0);
        var meiwang = StoryCast.visit(scene.player, scene.fire, MEIWANG)
                .orElseThrow(() -> new IllegalStateException("昧妄没来"));
        test.assertTrue(MEIWANG.equals(meiwang.getAttached(StorySkins.SKIN)), "皮肤不对：" + meiwang.getAttached(StorySkins.SKIN));
        test.assertTrue(meiwang.getCustomName() != null && meiwang.getCustomName().getContents()
                instanceof TranslatableContents name && name.getKey().equals("contributor.meridian_contributors.meiwang.name"),
                "名字不对：" + meiwang.getCustomName());
        test.assertTrue(meiwang.distanceToSqr(Vec3.atBottomCenterOf(scene.fire)) > 8 * 8, "不是从火光外走来的");
        test.assertTrue(StoryCast.seen(scene.player, MEIWANG) == 0, "还没坐下就记了见面");
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(StoryCast.seen(scene.player, MEIWANG) == 1
                        && meiwang.distanceToSqr(Vec3.atBottomCenterOf(scene.fire)) < 2.5 * 2.5,
                        "等昧妄走到火边、打量一眼再坐下，现在离火 "
                                + Math.sqrt(meiwang.distanceToSqr(Vec3.atBottomCenterOf(scene.fire)))))
                .thenWaitUntil(() -> test.assertTrue(MobIdlePoses.seated(meiwang), "记了坐下，坐姿没摆出来"))
                .thenExecute(() -> {
                    var tags = meiwang.entityTags();
                    test.assertTrue(tags.contains("kizuna_players_animation_mobs.idle.meiwang_fireside"),
                            "没摆他自己的火边坐：" + tags);
                    test.assertTrue(!tags.contains("kizuna_players_animation_mobs.idle.campfire"), "摆的是公用火边坐");
                    test.assertTrue(tags.contains("kizuna_players_animation_mobs.grounded")
                            && tags.contains("kizuna_players_animation_mobs.skeleton.player"),
                            "坐地不起身、玩家骨架两个标签没打：" + tags);
                    var held = meiwang.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND);
                    test.assertTrue(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(held.getItem()).toString()
                            .equals("meridian_contributors:meiwang_gourd"), "主手拿的不是黑陶小葫芦：" + held);
                    // 玩家走远：他起身离开，十五秒内不见。
                    scene.player.setPos(Vec3.atCenterOf(scene.fire).add(30, 0, 0));
                })
                .thenWaitUntil(() -> test.assertTrue(meiwang.isRemoved(), "玩家走了，昧妄还没走"))
                .thenExecute(() -> test.assertTrue(StoryCast.visitor(scene.player).isEmpty(), "走了还记着来访"))
                .thenExecute(scene::release)
                .thenSucceed();
    }

    @GameTest(maxTicks = 180 * SECOND)
    public void meiwangHandsOverHisGourdOnTheFifthMeetingOnly(GameTestHelper test) {
        // 从头一回起一次次见，用的就是发行数据里的次数、手势和时刻。
        var scene = new Fireside(test, 3);
        var gourd = BuiltInRegistries.ITEM.getValue(Identifier.parse("meridian_contributors:meiwang_gourd"));
        var gift = StoryCast.walkOn(MEIWANG).orElseThrow().at(StoryCast.NIGHT_CAMPFIRE).orElseThrow().gift().orElseThrow();
        test.assertTrue(gift.from() == 5 && gift.item().equals("meridian_contributors:meiwang_gourd"), "送的不对：" + gift);
        var sequence = test.startSequence();
        for (int meeting = 1; meeting <= gift.from() + 1; meeting++) {
            int number = meeting;
            sequence.thenExecute(() -> StoryCast.visit(scene.player, scene.fire, MEIWANG).orElseThrow())
                    .thenWaitUntil(() -> test.assertTrue(StoryCast.seen(scene.player, MEIWANG) == number
                            && StoryCast.visitor(scene.player).filter(MobIdlePoses::seated).isPresent(), "等他第 " + number + " 次坐下"))
                    .thenExecute(() -> talk(scene))
                    .thenExecute(() -> {
                        test.assertTrue(StoryCast.gifted(scene.player, MEIWANG) == number > gift.from(), "头一句话就送了");
                        talk(scene);
                    });
            if (number == gift.from()) {
                sequence.thenWaitUntil(() -> test.assertTrue(StoryCast.visitor(scene.player).orElseThrow().getOffhandItem()
                                .is(gourd), "等他从怀里掏出来"))
                        .thenExecute(() -> test.assertTrue(MobIdlePoses.gesturing(StoryCast.visitor(scene.player).orElseThrow()),
                                "葫芦掏出来了，手势没在做"))
                        .thenWaitUntil(() -> test.assertTrue(StoryCast.gifted(scene.player, MEIWANG), "等他递过来"));
            } else {
                // 等得比「上一个手势做完 + 递完」还久，确认他没掏。
                sequence.thenIdle(6 * SECOND);
            }
            sequence.thenExecute(() -> {
                int carried = scene.player.getInventory().countItem(gourd);
                test.assertTrue(carried == (number >= gift.from() ? 1 : 0), "第 " + number + " 次见面后玩家有 " + carried + " 只");
                var mob = StoryCast.visitor(scene.player).orElseThrow();
                test.assertTrue(mob.getMainHandItem().is(gourd) && mob.getOffhandItem().isEmpty(), "他自己那只不在手上，或怀里那只还举着");
            });
        }
        sequence.thenExecute(scene::release).thenSucceed();
    }

    /** 玩家对他按一下使用键。 */
    private static void talk(Fireside scene) {
        UseEntityCallback.EVENT.invoker().interact(scene.player, scene.player.level(), InteractionHand.MAIN_HAND,
                StoryCast.visitor(scene.player).orElseThrow(), null);
    }

    @GameTest(maxTicks = 40 * SECOND)
    public void meiwangSlipsAwayWhenAHostileComesNear(GameTestHelper test) {
        var scene = new Fireside(test, 1);
        var meiwang = StoryCast.visit(scene.player, scene.fire, MEIWANG).orElseThrow();
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(meiwang.isNoAi(), "等他坐下"))
                .thenExecute(() -> {
                    var zombie = EntityTypes.ZOMBIE.create(test.getLevel(), EntitySpawnReason.COMMAND);
                    zombie.snapTo(meiwang.getX() + 3, meiwang.getY(), meiwang.getZ(), 0, 0);
                    zombie.setNoAi(true);
                    test.getLevel().addFreshEntity(zombie);
                })
                .thenWaitUntil(() -> test.assertTrue(!meiwang.isNoAi() || meiwang.isRemoved(), "来了僵尸他还坐着"))
                .thenWaitUntil(() -> test.assertTrue(meiwang.isRemoved(), "溜了以后没退场"))
                .thenExecute(scene::release)
                .thenSucceed();
    }

    @GameTest(maxTicks = 40 * SECOND)
    public void dataOnlyProbeTurnsUpTheSameWay(GameTestHelper test) {
        // 测试条目只有 json、png、lang，没写 Java：一样能叫来、穿自己的皮、顶自己的名字，绑的角色也认。
        var scene = new Fireside(test, 2);
        var probe = StoryCast.visit(scene.player, scene.fire, PROBE).orElseThrow(() -> new IllegalStateException("探针没来"));
        test.assertTrue(PROBE.equals(probe.getAttached(StorySkins.SKIN)), "探针皮肤不对");
        var stranger = villager(test, new UUID(7, 7));
        test.assertTrue(StoryCast.cast(stranger, "meridian_contributors_gametest:probe_story", "stranger")
                && PROBE.equals(stranger.getAttached(StorySkins.SKIN)), "绑定的角色没换成探针");
        var other = villager(test, new UUID(8, 8));
        test.assertTrue(!StoryCast.cast(other, "meridian_contributors_gametest:probe_story", "nobody")
                && !other.hasAttached(StorySkins.SKIN), "没绑的角色也被换了");
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(StoryCast.seen(scene.player, PROBE) == 1, "等探针坐下"))
                .thenExecute(scene::release)
                .thenSucceed();
    }

    @GameTest
    public void extrasPoolCanDrawContributors(GameTestHelper test) {
        // 群演池：自带十四张加两位来客（各权重 1），按 UUID 挑。三百个人里两位都该抽到过，抽到的顶来客的名字。
        var drawn = new HashSet<String>();
        int named = 0;
        for (long n = 0; n < 300; n++) {
            var mob = villager(test, new UUID(n * 2654435761L, n * 40503 + 11));
            String skin = StoryCast.dressExtra(mob, null, null);
            drawn.add(skin);
            if (skin.equals(MEIWANG) || skin.equals(PROBE)) {
                named++;
                test.assertTrue(mob.getCustomName() != null, skin + " 当群演没顶名字");
            }
            var woman = villager(test, new UUID(n * 7919, n * 104729 + 3));
            test.assertTrue(!StoryCast.dressExtra(woman, "女", null).equals(MEIWANG), "要女人挑出了昧妄");
        }
        test.assertTrue(drawn.contains(MEIWANG) && drawn.contains(PROBE), "群演池没抽到来客：" + drawn);
        test.assertTrue(named < 100, "来客抽得太多了：" + named + "/300");
        test.succeed();
    }

    @GameTest
    public void entriesMissingSkinOrLinesAreRejected(GameTestHelper test) throws IOException {
        // 负对照：皮肤文件不在、en_us 缺一句，各报一条，不静默跳过。
        var root = Files.createTempDirectory("contributor-probe");
        var folder = Files.createDirectories(root.resolve("data/broken/contributor"));
        var lang = Files.createDirectories(root.resolve("assets/broken/lang"));
        Files.writeString(folder.resolve("nobody.json"), """
                {"name": "broken.nobody.name", "skin": "broken:textures/entity/nobody.png",
                 "body": {"sex": "男", "age": "老"}, "pool": {"weight": 0},
                 "occasions": [{"at": "meridian_story:night_campfire", "chance": 5, "lines": "broken.nobody.fire",
                                "groups": [{"from": 1, "talk": 1}]}]}
                """);
        var keys = new StoryCast.Occasion(StoryCast.NIGHT_CAMPFIRE, 5, 0, "broken.nobody.fire",
                java.util.List.of(new StoryCast.Group(1, 1))).keys();
        var zh = new com.google.gson.JsonObject();
        zh.addProperty("broken.nobody.name", "无名");
        keys.forEach(k -> zh.addProperty(k, "句"));
        var en = zh.deepCopy();
        en.remove(keys.getFirst());
        Files.writeString(lang.resolve("zh_cn.json"), zh.toString());
        Files.writeString(lang.resolve("en_us.json"), en.toString());
        var problems = new ArrayList<String>();
        var entries = ContributorEntries.read(root, problems);
        test.assertTrue(entries.isEmpty(), "有问题的条目还是读进来了");
        test.assertTrue(problems.stream().anyMatch(p -> p.contains("皮肤文件不在")), "缺皮肤没报：" + problems);
        test.assertTrue(problems.stream().anyMatch(p -> p.contains("en_us 缺 " + keys.getFirst())), "缺台词没报：" + problems);
        test.assertTrue(JsonParser.parseString(Files.readString(lang.resolve("zh_cn.json"))).isJsonObject(), "临时 lang 写坏了");
        test.succeed();
    }

    private static Villager villager(GameTestHelper test, UUID id) {
        var mob = EntityTypes.VILLAGER.create(test.getLevel(), EntitySpawnReason.COMMAND);
        mob.setUUID(id);
        mob.snapTo(Vec3.atBottomCenterOf(test.absolutePos(BlockPos.ZERO.above())));
        return mob;
    }

    /**
     * 夜里野外一块平地，中间一堆点着的篝火，一个假玩家站在火边。假玩家不在玩家表里、不带区块票，
     * 场地又在测试结构外，所以整块平地的区块要强制加载，不然火和来客随区块卸掉，来访当场作废。
     */
    private static final class Fireside {
        final ServerPlayer player;
        final BlockPos fire;
        private final ServerLevel level;
        private final java.util.List<ChunkPos> forced = new ArrayList<>();

        Fireside(GameTestHelper test, int index) {
            level = test.getLevel();
            var server = level.getServer();
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "time set midnight");
            var origin = test.absolutePos(BlockPos.ZERO).offset(AWAY, 0, AWAY + index * FIELD_STEP);
            for (int x = SectionPos.blockToSectionCoord(origin.getX() - 16);
                 x <= SectionPos.blockToSectionCoord(origin.getX() + 16); x++) {
                for (int z = SectionPos.blockToSectionCoord(origin.getZ() - 16);
                     z <= SectionPos.blockToSectionCoord(origin.getZ() + 16); z++) {
                    if (level.setChunkForced(x, z, true /* forced */)) {
                        forced.add(new ChunkPos(x, z));
                    }
                    level.getChunk(x, z);
                }
            }
            for (int dx = -16; dx <= 16; dx++) {
                for (int dz = -16; dz <= 16; dz++) {
                    level.setBlockAndUpdate(origin.offset(dx, -1, dz), Blocks.GRASS_BLOCK.defaultBlockState());
                    for (int dy = 0; dy <= 3; dy++) {
                        level.setBlockAndUpdate(origin.offset(dx, dy, dz), Blocks.AIR.defaultBlockState());
                    }
                }
            }
            fire = origin;
            level.setBlockAndUpdate(fire, Blocks.CAMPFIRE.defaultBlockState());
            player = FakePlayer.get(level, new GameProfile(UUID.randomUUID(), "contrib_" + index));
            player.setPos(Vec3.atBottomCenterOf(fire.west(2)));
        }

        void release() {
            forced.forEach(chunk -> level.setChunkForced(chunk.x(), chunk.z(), false /* forced */));
            forced.clear();
        }
    }
}
