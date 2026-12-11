package dev.kizuna.meridian.contributors;

import dev.kizuna.meridian.humanoid.fabric.HumanoidSpeech;
import dev.kizuna.meridian.story.fabric.StoryCast;
import dev.kizuna.playeranimation.mobs.MobIdlePoses;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

/**
 * 实拍：夜里野外生一堆篝火，叫昧妄来，连拍他从暗处走来、坐下、搭三句话、玩家走开后他起身离开。每两刻一张，
 * 拼 mp4 见 docs/wiki/Home.md「实拍」。看清动作、读全台词要紧，开夜视；不刷怪，免得他见势先溜。他走来到打招呼这段，玩家就站在
 * 平常烤火的地方，看得出烟挡不挡气泡；搭话时按键那一下对着他身子（抬高了点不中他），随后镜头抬起来，从脚到气泡都收进画面；
 * 走开时玩家赶在来访的一拍前退到十七格外（这一拍他就道别，之后不再看玩家远近），拍子一过镜头切回他身边，跟着拍到他走进暗处；
 * 火生在出生点附近最平的一块地上，站位先量过看得全他和气泡；火边的草先割掉，不挡人。搭话没人应就当场报错，不白拍。气泡按真实时间显示四秒，连拍时游戏走得慢，没几张就没了：拍的时候把同一句补发到游戏里满四秒，
 * 看到的时长和平常玩一样（所以日志里同一句会重复几行）。
 *
 * <p>接着拍送葫芦那一回：前几次见面只走过场不拍，到了送的那次，从搭头一句话拍到玩家接过葫芦、他转回去烤火。
 * 只要其中一段就加 {@code -PcampfireScene=visit} 或 {@code gift}，不加两段都拍。
 */
public final class CampfireScenes implements FabricClientGameTest {
    private static final long SEED = 20261204L;
    private static final int FRAME = 2;
    private static final int WALK_IN = 16 * 20;
    private static final int LINGER = 6 * 20;
    private static final int LEAVE = 14 * 20;
    /** 送葫芦那句说出口、手势三秒、葫芦到手，都在这段里。 */
    private static final int GIFT_LINGER = 7 * 20;
    /** 烤火时玩家离火心这么远。 */
    private static final double FIRESIDE = 3.0;
    /** 搭话时玩家站在他斜前方：离他这么远，伸手够得到，气泡整条进画面；偏开「他 → 火」那条线这么多度，烟柱在气泡外。 */
    private static final double BESIDE = 3.8;
    private static final double BESIDE_ANGLE = 60;
    /** 那个角度看不全他就往两边偏这么多度再试。 */
    private static final int[] SWEEP = {0, 15, -15, 30, -30};
    private static final double BUBBLE_HALF = 1.5;
    private static final double EYE = 1.62;
    /** 找平地：出生点四周这么远里每隔几格看一处，比它四周这么大一圈的高低差。 */
    private static final int SITE_SEARCH = 48;
    private static final int SITE_STEP = 4;
    private static final int SITE_RADIUS = 10;
    /** 按了使用键，这么多刻里他该答话。 */
    private static final int ANSWER = 20;
    /** 掏葫芦要等他把手上的闲时手势做完才开口，比平常答话多等这么久。 */
    private static final int GIFT_ANSWER = 10 * 20;
    /** 走开时退到离火这么远，过了 NightCampfire 的 16 格。 */
    private static final double STEP_AWAY = 17.5;
    /** 来访一秒一拍（服务端 tickCount 整除 20 的那刻）往下走。 */
    private static final int BEAT = 20;
    /** 道别以后跟拍：离他这么远；被他甩开到 FOLLOW_MAX 以外就往前挪回 FOLLOW。 */
    private static final double FOLLOW = 5.0;
    private static final double FOLLOW_MAX = 8.0;
    /** 他走进暗处不见以后再拍这么久收尾。 */
    private static final int TAIL = 30;
    /** 按使用键时对准的高度（坐着的胸口）；拍的时候对准的高度：上面留出头顶的气泡，下面留出脚。 */
    private static final double PRESS_AIM = 0.8;
    private static final double FILM_AIM = 1.8;
    /** 从站位要看得见的高度：胸口、头顶、气泡；气泡还要看得见左右两头。 */
    private static final double[] SIGHT = {PRESS_AIM, FILM_AIM, 2.6};
    /** 一句话说出口后，补发气泡补到第几刻；最后一次补发还会再留几张，合起来约四秒。 */
    private static final int BUBBLE_HOLD = 64;
    /** 换了站位或视线以后等这么多刻再拍，客户端的镜头才转到位，不然头一张还是旧视角。 */
    private static final int TURN = 3;
    private static final int CLEAR = 24;
    private static final String[] GRASSES = {"short_grass", "tall_grass", "fern", "large_fern"};
    private static final String MEIWANG = "meridian_contributors:meiwang";
    private static final String GUEST_TAG = "meridian_story.night_guest";
    /** 他最近说的一句、哪一刻说的；只在服务端线程读写。 */
    private static Spoken spoken;
    private static boolean echoing;

    private record Spoken(LivingEntity speaker, ServerPlayer to, Component line, int tick) { }

    @Override
    public void runTest(ClientGameTestContext context) {
        HumanoidSpeech.SPOKE.register((speaker, to, line) -> {
            if (!echoing && speaker.entityTags().contains(GUEST_TAG)) {
                spoken = new Spoken(speaker, to, line, speaker.level().getServer().getTickCount());
            }
        });
        try (var world = context.worldBuilder().setUseConsistentSettings(false)
                .adjustSettings(settings -> settings.setSeed(Long.toString(SEED))).create()) {
            world.getConnection().waitForChunksRender();
            var host = world.getServer();
            host.runCommand("gamerule spawn_monsters false");
            host.runCommand("gamerule advance_time false");
            host.runCommand("time set midnight");
            host.runCommand("weather clear");
            host.runCommand("gamemode creative @a");
            host.runCommand("effect give @a night_vision infinite 0 true");
            context.runOnClient(client -> {
                client.gui.setScreen(null);
                if (!client.gui.hud.isHidden()) {
                    client.gui.hud.toggle();
                }
            });
            // 出生点附近最平的地上生火，玩家站在火西边三格，面朝火。
            BlockPos fire = host.computeOnServer(server -> {
                var level = server.overworld();
                var spawn = level.getRespawnData().globalPos().pos();
                var ground = flattest(level, spawn);
                level.setBlockAndUpdate(ground, Blocks.CAMPFIRE.defaultBlockState());
                return ground;
            });
            for (var grass : GRASSES) {
                host.runCommand("fill " + (fire.getX() - CLEAR) + " " + (fire.getY() - 4) + " " + (fire.getZ() - CLEAR)
                        + " " + (fire.getX() + CLEAR) + " " + (fire.getY() + 6) + " " + (fire.getZ() + CLEAR)
                        + " air replace " + grass);
            }
            host.runCommand("tp @a " + (fire.getX() + 0.5 - FIRESIDE) + " " + fire.getY() + " " + (fire.getZ() + 0.5)
                    + " facing " + (fire.getX() + 0.5) + " " + (fire.getY() + 0.5) + " " + (fire.getZ() + 0.5));
            context.waitTicks(40);
            world.getConnection().waitForChunksRender();
            var scene = System.getProperty("meridian.contributors.scene");
            int frame = 0;
            if (!scene.equals("gift")) {
                frame = firstMeeting(context, host, fire, frame);
            }
            if (!scene.equals("visit")) {
                // 玩家先回到火边烤火的位置，后几次他才坐得下来。
                host.runCommand("tp @a " + (fire.getX() + 0.5 - FIRESIDE) + " " + fire.getY() + " " + (fire.getZ() + 0.5)
                        + " facing " + (fire.getX() + 0.5) + " " + (fire.getY() + 0.5) + " " + (fire.getZ() + 0.5));
                frame = gift(context, host, fire, frame);
            }
            Files.writeString(Path.of("campfire.txt"), "帧 " + frame + "，每 " + FRAME + " 刻一张\n");
            Files.writeString(Path.of("../clienttest-results.txt"), "success=true\n");
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
    }

    /** 头一回见面：他走来、打招呼，玩家搭三句话，走开，他道别退场。 */
    private static int firstMeeting(ClientGameTestContext context, TestServerContext host, BlockPos fire, int first) {
        int frame = first;
        visit(host, fire);
        frame = film(context, host, "walk", frame, WALK_IN);
        requireSeated(host);
        // 坐定以后：玩家走到他斜前方、看着他，按三下使用键搭三句话。
        stand(host, fire, true, BESIDE_ANGLE, BESIDE, PRESS_AIM);
        context.waitTicks(4);
        for (int talk = 0; talk < 3; talk++) {
            press(context, host, ANSWER);
            frame = film(context, host, "talk", frame, LINGER);
        }
        // 玩家走开：赶在下一拍前顺着他到火的方向退到十七格外，这一拍他就道别（之后不再看玩家远近），
        // 拍子一过镜头就切回他身边，跟着拍他抬葫芦送客、起身、走进暗处。
        long beat = host.computeOnServer(server -> (long) server.getTickCount());
        while (beat % BEAT < BEAT - 6 || beat % BEAT > BEAT - 2) {
            context.waitTick();
            beat = host.computeOnServer(server -> (long) server.getTickCount());
        }
        long after = (beat / BEAT + 1) * BEAT;
        stand(host, fire, false, 0, STEP_AWAY, FILM_AIM);
        while (host.computeOnServer(server -> (long) server.getTickCount()) <= after) {
            context.waitTick();
        }
        stand(host, fire, true, BESIDE_ANGLE, FOLLOW, FILM_AIM);
        context.waitTicks(TURN);
        int gone = 0;
        for (int t = 0; t < LEAVE && gone < TAIL; t += FRAME) {
            if (!follow(host)) {
                gone += FRAME;
            }
            echo(host);
            context.takeScreenshot(String.format("campfire-%04d-%s", frame++, "leave"));
            context.waitTicks(FRAME);
        }
        return frame;
    }

    private static void visit(TestServerContext host, BlockPos fire) {
        boolean came = host.computeOnServer(server -> StoryCast.visit(server.getPlayerList().getPlayers().getFirst(),
                fire, MEIWANG).isPresent());
        if (!came) {
            throw new AssertionError("昧妄没来");
        }
    }

    /** 对他按一下使用键，等到他开口，最多等 {@code answer} 刻。 */
    private static void press(ClientGameTestContext context, TestServerContext host, int answer) {
        aim(host, PRESS_AIM);
        context.waitTicks(TURN);
        var before = host.computeOnServer(server -> Optional.ofNullable(spoken));
        context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
        for (int waited = 0; host.computeOnServer(server -> Optional.ofNullable(spoken)).equals(before); waited++) {
            if (waited > answer) {
                throw new AssertionError("对他按了使用键，他没答话");
            }
            context.waitTick();
        }
    }

    private static void requireSeated(TestServerContext host) {
        if (!host.computeOnServer(server -> guest(server.overworld())
                .filter(guest -> MobIdlePoses.seated((LivingEntity) guest)).isPresent())) {
            throw new AssertionError("他没摆出坐姿");
        }
    }

    private static int seen(TestServerContext host) {
        return host.computeOnServer(server -> StoryCast.seen(server.getPlayerList().getPlayers().getFirst(), MEIWANG));
    }

    /** 送葫芦：见够次数的那一回，坐下打招呼、搭一句话、再搭话他就掏出来递，拍到他转回去烤火。 */
    private static int gift(ClientGameTestContext context, TestServerContext host, BlockPos fire, int first) {
        int from = StoryCast.walkOn(MEIWANG).orElseThrow().at(StoryCast.NIGHT_CAMPFIRE).orElseThrow().gift().orElseThrow()
                .from();
        for (int meeting = seen(host) + 1; meeting <= from; meeting++) {
            visit(host, fire);
            for (int waited = 0; seen(host) < meeting; waited += BEAT) {
                if (waited > 2 * WALK_IN) {
                    throw new AssertionError("第 " + meeting + " 次见面他没坐下");
                }
                context.waitTicks(BEAT);
            }
        }
        // 坐下段做完再开拍。
        stand(host, fire, true, BESIDE_ANGLE, BESIDE, PRESS_AIM);
        context.waitTicks(4 * BEAT);
        requireSeated(host);
        int frame = first;
        press(context, host, ANSWER);
        frame = film(context, host, "gift-talk", frame, LINGER);
        press(context, host, GIFT_ANSWER);
        frame = film(context, host, "gift-give", frame, GIFT_LINGER);
        boolean given = host.computeOnServer(server -> StoryCast.gifted(server.getPlayerList().getPlayers().getFirst(),
                MEIWANG));
        if (!given) {
            throw new AssertionError("第 " + from + " 次见面他没送葫芦");
        }
        return film(context, host, "gift-after", frame, 2 * BEAT);
    }

    /**
     * 玩家落到地面上、面朝他。站位从「他 → 火」那个方向往左或往右转 {@code degrees} 度、量 {@code reach} 格：
     * {@code fromGuest} 时从他身上量，否则从火心量。
     */
    private static void stand(TestServerContext host, BlockPos fire, boolean fromGuest, double degrees, double reach,
            double lift) {
        var spot = host.computeOnServer(server -> {
            var level = server.overworld();
            var centre = Vec3.atBottomCenterOf(fire);
            Vec3 from = centre.add(-1, 0, 0);
            for (var entity : level.getAllEntities()) {
                if (entity.entityTags().contains(GUEST_TAG)) {
                    from = entity.position();
                }
            }
            var out = new Vec3(centre.x - from.x, 0, centre.z - from.z).normalize();
            var origin = fromGuest ? from : centre;
            // 两侧都试，站在看得全他和气泡的那一处；都看不全就用头一处。
            Vec3 first = null;
            for (int sweep : SWEEP) {
                for (double side : new double[] {degrees + sweep, -degrees - sweep}) {
                    double turn = Math.toRadians(side);
                    var way = new Vec3(out.x * Math.cos(turn) - out.z * Math.sin(turn), 0,
                            out.x * Math.sin(turn) + out.z * Math.cos(turn));
                    var here = ground(level, origin.add(way.scale(reach)));
                    if (first == null) {
                        first = here;
                    }
                    if (!fromGuest || clear(server.getPlayerList().getPlayers().getFirst(), here, from)) {
                        return here;
                    }
                }
            }
            return first;
        });
        host.runCommand("tp @a " + spot.x + " " + spot.y + " " + spot.z);
        aim(host, lift);
    }

    /** 玩家站在 here，看 him 那个人从胸口到气泡两头都没有方块挡着。 */
    private static boolean clear(ServerPlayer player, Vec3 here, Vec3 him) {
        var eye = here.add(0, EYE, 0);
        var across = new Vec3(here.z - him.z, 0, him.x - here.x).normalize().scale(BUBBLE_HALF);
        for (double lift : SIGHT) {
            var target = him.add(0, lift, 0);
            boolean bubble = lift == SIGHT[SIGHT.length - 1];
            for (var point : bubble ? new Vec3[] {target.add(across), target.subtract(across)} : new Vec3[] {target}) {
                if (player.level().clip(new ClipContext(eye, point, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE,
                        player)).getType() != HitResult.Type.MISS) {
                    return false;
                }
            }
        }
        return true;
    }

    /** 出生点附近高低差最小的一块地：没有树冠，不是水面；一样平的取近的。 */
    private static BlockPos flattest(ServerLevel level, BlockPos spawn) {
        BlockPos best = null;
        double bestScore = Double.MAX_VALUE;
        for (int dx = -SITE_SEARCH; dx <= SITE_SEARCH; dx += SITE_STEP) {
            for (int dz = -SITE_SEARCH; dz <= SITE_SEARCH; dz += SITE_STEP) {
                var at = spawn.offset(dx, 0, dz);
                int centre = surface(level, at);
                if (!open(level, at, centre)) {
                    continue;
                }
                int spread = 0;
                for (int x = -SITE_RADIUS; x <= SITE_RADIUS; x += 2) {
                    for (int z = -SITE_RADIUS; z <= SITE_RADIUS; z += 2) {
                        var near = at.offset(x, 0, z);
                        int height = surface(level, near);
                        spread += open(level, near, height) ? Math.abs(height - centre) : SITE_SEARCH;
                    }
                }
                double score = spread + Math.sqrt(dx * dx + dz * dz) / SITE_SEARCH;
                if (score < bestScore) {
                    bestScore = score;
                    best = new BlockPos(at.getX(), centre, at.getZ());
                }
            }
        }
        if (best == null) {
            throw new AssertionError("出生点附近没有露天的干地");
        }
        return best;
    }

    private static int surface(ServerLevel level, BlockPos at) {
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ());
    }

    /** 头上没有树冠，脚下不是水。 */
    private static boolean open(ServerLevel level, BlockPos at, int y) {
        return y == level.getHeight(Heightmap.Types.MOTION_BLOCKING, at.getX(), at.getZ())
                && level.getFluidState(new BlockPos(at.getX(), y - 1, at.getZ())).isEmpty();
    }

    private static Vec3 ground(ServerLevel level, Vec3 at) {
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(at.x), Mth.floor(at.z));
        return new Vec3(at.x, y, at.z);
    }

    private static Optional<Entity> guest(ServerLevel level) {
        for (var entity : level.getAllEntities()) {
            if (entity.entityTags().contains(GUEST_TAG) && !entity.isRemoved()) {
                return Optional.of(entity);
            }
        }
        return Optional.empty();
    }

    /** 镜头对准他脚下往上 {@code lift} 格那一点；他不在了就不动。 */
    private static void aim(TestServerContext host, double lift) {
        host.runOnServer(server -> guest(server.overworld()).ifPresent(guest -> {
            var player = server.getPlayerList().getPlayers().getFirst();
            look(player, guest.position().add(0, lift, 0));
        }));
    }

    private static void look(ServerPlayer player, Vec3 target) {
        player.lookAt(EntityAnchorArgument.Anchor.EYES, target);
    }

    /** 跟拍：被他甩开就往前挪回 FOLLOW 格，再对准他。他已经走没了返回 false。 */
    private static boolean follow(TestServerContext host) {
        return host.computeOnServer(server -> {
            var level = server.overworld();
            var player = server.getPlayerList().getPlayers().getFirst();
            var guest = guest(level);
            if (guest.isEmpty()) {
                return false;
            }
            var him = guest.get().position();
            var flat = new Vec3(player.getX() - him.x, 0, player.getZ() - him.z);
            if (flat.length() > FOLLOW_MAX) {
                var spot = ground(level, him.add(flat.normalize().scale(FOLLOW)));
                player.teleportTo(spot.x, spot.y, spot.z);
            }
            look(player, him.add(0, FILM_AIM, 0));
            return true;
        });
    }

    /** 每张都把他刚说的那句补发一次（机器慢时一张要一秒多，隔几张补就会断，播出来一闪一闪），气泡在画面里留到游戏里的四秒左右。 */
    private static void echo(TestServerContext host) {
        host.runOnServer(server -> {
            var last = spoken;
            if (last == null || last.speaker().isRemoved() || server.getTickCount() - last.tick() > BUBBLE_HOLD) {
                return;
            }
            echoing = true;
            try {
                HumanoidSpeech.SPOKE.invoker().spoke(last.speaker(), last.to(), last.line());
            } finally {
                echoing = false;
            }
        });
    }

    private static int film(ClientGameTestContext context, TestServerContext host, String part, int frame, int ticks) {
        aim(host, FILM_AIM);
        context.waitTicks(TURN);
        for (int t = 0; t < ticks; t += FRAME) {
            aim(host, FILM_AIM);
            echo(host);
            context.takeScreenshot(String.format("campfire-%04d-%s", frame++, part));
            context.waitTicks(FRAME);
        }
        return frame;
    }
}
