package dev.kizuna.meridian.contributors;

import dev.kizuna.meridian.story.fabric.StoryCast;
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
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

/**
 * 实拍：夜里野外生一堆篝火，叫昧妄来，连拍他从暗处走来、坐下、搭三句话、玩家走开后他起身离开。每两刻一张，
 * 拼 mp4 见 docs/wiki/Home.md「实拍」。看清动作要紧，开夜视；不刷怪，免得他见势先溜。镜头每张都对准他身子
 * （坐着时眼睛的判定点在头顶上方，对着眼睛拍会把人挤到画面底下、按使用键也点不中他）；搭话时玩家站到他斜前方；
 * 走开时玩家赶在来访的一拍前退到十七格外（这一拍他就道别，之后不再看玩家远近），拍子一过镜头切回他身边，跟着拍到他走进暗处；
 * 火边的草先割掉，不挡人。
 */
public final class CampfireScenes implements FabricClientGameTest {
    private static final long SEED = 20261204L;
    private static final int FRAME = 2;
    private static final int WALK_IN = 16 * 20;
    private static final int LINGER = 3 * 20;
    private static final int LEAVE = 14 * 20;
    /** 搭话时玩家站在他斜前方：离他这么远，伸手够得到；偏开「他 → 火」那条线这么多度，火苗不挡人。 */
    private static final double BESIDE = 3.0;
    private static final double BESIDE_ANGLE = 50;
    /** 走开时退到离火这么远，过了 NightCampfire 的 16 格。 */
    private static final double STEP_AWAY = 17.5;
    /** 来访一秒一拍（服务端 tickCount 整除 20 的那刻）往下走。 */
    private static final int BEAT = 20;
    /** 道别以后跟拍：离他这么远；被他甩开到 FOLLOW_MAX 以外就往前挪回 FOLLOW。 */
    private static final double FOLLOW = 5.0;
    private static final double FOLLOW_MAX = 8.0;
    /** 他走进暗处不见以后再拍这么久收尾。 */
    private static final int TAIL = 30;
    /** 镜头对准的高度：坐着对胸口，站着、走着对肩下。 */
    private static final double SEATED_AIM = 0.8;
    private static final double STANDING_AIM = 1.2;
    private static final int CLEAR = 24;
    private static final String[] GRASSES = {"short_grass", "tall_grass", "fern", "large_fern"};
    private static final String MEIWANG = "meridian_contributors:meiwang";
    private static final String GUEST_TAG = "meridian_story.night_guest";

    @Override
    public void runTest(ClientGameTestContext context) {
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
            // 出生点旁平地上生火，玩家站在火西边两格，面朝火。
            BlockPos fire = host.computeOnServer(server -> {
                var level = server.overworld();
                var spawn = level.getRespawnData().globalPos().pos();
                var ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, spawn.offset(4, 0, 0));
                level.setBlockAndUpdate(ground, Blocks.CAMPFIRE.defaultBlockState());
                return ground;
            });
            for (var grass : GRASSES) {
                host.runCommand("fill " + (fire.getX() - CLEAR) + " " + (fire.getY() - 4) + " " + (fire.getZ() - CLEAR)
                        + " " + (fire.getX() + CLEAR) + " " + (fire.getY() + 6) + " " + (fire.getZ() + CLEAR)
                        + " air replace " + grass);
            }
            host.runCommand("tp @a " + (fire.getX() - 3.5) + " " + fire.getY() + " " + (fire.getZ() + 0.5)
                    + " facing " + (fire.getX() + 0.5) + " " + (fire.getY() + 0.5) + " " + (fire.getZ() + 0.5));
            context.waitTicks(40);
            world.getConnection().waitForChunksRender();
            boolean came = host.computeOnServer(server -> {
                var player = server.getPlayerList().getPlayers().getFirst();
                return StoryCast.visit(player, fire, MEIWANG).isPresent();
            });
            if (!came) {
                throw new AssertionError("昧妄没来");
            }
            int frame = 0;
            frame = film(context, host, "walk", frame, WALK_IN, STANDING_AIM);
            // 坐定以后：玩家走到他斜前方、看着他，按三下使用键搭三句话。
            stand(host, fire, true, BESIDE_ANGLE, BESIDE, SEATED_AIM);
            for (int talk = 0; talk < 3; talk++) {
                aim(host, SEATED_AIM);
                context.waitTick();
                context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
                frame = film(context, host, "talk", frame, LINGER, SEATED_AIM);
            }
            // 玩家走开：赶在下一拍前顺着他到火的方向退到十七格外，这一拍他就道别（之后不再看玩家远近），
            // 拍子一过镜头就切回他身边，跟着拍他抬葫芦送客、起身、走进暗处。
            long beat = host.computeOnServer(server -> (long) server.getTickCount());
            while (beat % BEAT < BEAT - 6 || beat % BEAT > BEAT - 2) {
                context.waitTick();
                beat = host.computeOnServer(server -> (long) server.getTickCount());
            }
            long after = (beat / BEAT + 1) * BEAT;
            stand(host, fire, false, 0, STEP_AWAY, SEATED_AIM);
            while (host.computeOnServer(server -> (long) server.getTickCount()) <= after) {
                context.waitTick();
            }
            stand(host, fire, true, 90, FOLLOW, SEATED_AIM);
            int gone = 0;
            for (int t = 0; t < LEAVE && gone < TAIL; t += FRAME) {
                if (!follow(host)) {
                    gone += FRAME;
                }
                context.takeScreenshot(String.format("campfire-%04d-%s", frame++, "leave"));
                context.waitTicks(FRAME);
            }
            Files.writeString(Path.of("campfire.txt"), "帧 " + frame + "，每 " + FRAME + " 刻一张\n");
            Files.writeString(Path.of("../clienttest-results.txt"), "success=true\n");
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
    }

    /**
     * 玩家落到地面上、面朝他。站位从「他 → 火」那个方向转 {@code degrees} 度、量 {@code reach} 格：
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
            double turn = Math.toRadians(degrees);
            var way = new Vec3(out.x * Math.cos(turn) - out.z * Math.sin(turn), 0,
                    out.x * Math.sin(turn) + out.z * Math.cos(turn));
            var at = (fromGuest ? from : centre).add(way.scale(reach));
            return ground(level, at);
        });
        host.runCommand("tp @a " + spot.x + " " + spot.y + " " + spot.z);
        aim(host, lift);
    }

    private static Vec3 ground(net.minecraft.server.level.ServerLevel level, Vec3 at) {
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(at.x), Mth.floor(at.z));
        return new Vec3(at.x, y, at.z);
    }

    private static Optional<Entity> guest(net.minecraft.server.level.ServerLevel level) {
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
            look(player, him.add(0, STANDING_AIM, 0));
            return true;
        });
    }

    private static int film(ClientGameTestContext context, TestServerContext host, String part, int frame, int ticks,
            double lift) {
        for (int t = 0; t < ticks; t += FRAME) {
            aim(host, lift);
            context.takeScreenshot(String.format("campfire-%04d-%s", frame++, part));
            context.waitTicks(FRAME);
        }
        return frame;
    }
}
