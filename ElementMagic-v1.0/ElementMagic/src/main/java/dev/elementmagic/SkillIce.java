package dev.elementmagic;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.LivingEntity;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

final class SkillIce {
    private static void iceFx(ServerWorld w, Vec3d pos, double aoe) {
        w.spawnParticles(Fx.blk(Blocks.ICE), pos.x, pos.y, pos.z, (int) (20 + aoe * 15), aoe * 0.4, aoe * 0.4, aoe * 0.4, 0.1);
        w.spawnParticles(ParticleTypes.SNOWFLAKE, pos.x, pos.y, pos.z, 40, aoe * 0.5, aoe * 0.5, aoe * 0.5, 0.1);
        Fx.glassBreak(w, pos, 1.5f);
    }

    static boolean cast(ServerPlayerEntity p, MagicData d, int slot) {
        ServerWorld w = p.getServerWorld();
        int lvl = Magic.level(p, d);
        float pw = Magic.power(p, d);
        Vec3d look = p.getRotationVector();

        switch (slot) {
            case 0 -> { // Mảnh băng lớn
                final double size = Math.min(0.5 + lvl * 0.1, 2.5);
                if (!Magic.spend(p, Math.min(20 + lvl * 3, 70))) return false;
                float dmg = 8f * pw * (1f + (float) size * 0.3f);
                final double aoe = size * 2.0;
                Fx.shoot(w, p, p.getEyePos().add(look.multiply(1.2)), look, 1.5, size, dmg, Element.ICE,
                        Fx.blk(Blocks.ICE), aoe, 60, false,
                        e -> Magic.chill(e, 100, 2),
                        pos -> iceFx(w, pos, aoe));
                return true;
            }
            case 1 -> { // Bắn liên tục mảnh nhỏ
                if (!Magic.spend(p, Math.min(25 + lvl * 2, 70))) return false;
                final float dmg = (2f + 0.3f * lvl) * pw;
                Scheduler.add(new Scheduler.Task() {
                    int t = 0;
                    final Random rnd = new Random();

                    public boolean tick() {
                        if (p.isRemoved() || !p.isAlive()) return true;
                        if (t % 3 == 0) {
                            Vec3d dir = p.getRotationVector().add(
                                    (rnd.nextDouble() - 0.5) * 0.12, (rnd.nextDouble() - 0.5) * 0.12,
                                    (rnd.nextDouble() - 0.5) * 0.12).normalize();
                            Fx.shoot(w, p, p.getEyePos().add(dir), dir, 1.7, 0.3, dmg, Element.ICE,
                                    ParticleTypes.SNOWFLAKE, 1.0, 40, false,
                                    e -> Magic.chill(e, 60, 1),
                                    pos -> iceFx(w, pos, 0.8));
                        }
                        return ++t >= 60;
                    }
                });
                return true;
            }
            case 2 -> { // Hơi lạnh quanh người
                if (!Magic.spend(p, 30)) return false;
                final double r = Math.min(6 + lvl * 0.2, 12);
                final float dmg = 1.5f * pw;
                Scheduler.add(new Scheduler.Task() {
                    int t = 0;

                    public boolean tick() {
                        if (p.isRemoved() || !p.isAlive()) return true;
                        Vec3d c = p.getPos();
                        if (t % 2 == 0) w.spawnParticles(ParticleTypes.SNOWFLAKE, c.x, c.y + 1, c.z, 40, r * 0.5, 1.2, r * 0.5, 0.02);
                        if (t % 10 == 0) {
                            for (LivingEntity e : Fx.around(w, c, r, p)) {
                                Magic.hurt(w, p, e, dmg, Element.ICE);
                                Magic.chill(e, 60, 2);
                            }
                        }
                        return ++t >= 160;
                    }
                });
                return true;
            }
            case 3 -> { // Vùng tuyết rơi
                return Fx.domain(p, Element.ICE, 50, pw);
            }
            default -> { // Băng chồi lên: đóng băng + hất lên trời (chỉ trong vùng của mình)
                Domains.Domain dom = Domains.of(p.getUuid());
                if (dom == null || dom.element != Element.ICE) {
                    Fx.msg(p, "Cần đang mở vùng băng (chiêu 4)!");
                    return false;
                }
                final Vec3d tp = Fx.aim(p, 45);
                if (tp.squaredDistanceTo(dom.center) > dom.radius * dom.radius) {
                    Fx.msg(p, "Chỉ dùng được ở chỗ nằm trong vùng của bạn!");
                    return false;
                }
                if (!Magic.spend(p, 90)) return false;
                final float dmg = 20f * pw;
                final List<BlockPos> placed = new ArrayList<>();
                Scheduler.add(new Scheduler.Task() {
                    int t = 0;

                    public boolean tick() {
                        if (t == 0) {
                            Box b = new Box(tp, tp).expand(5, 4, 5);
                            for (LivingEntity e : w.getEntitiesByClass(LivingEntity.class, b, x -> x.isAlive() && x != p)) {
                                double dx = e.getX() - tp.x, dz = e.getZ() - tp.z;
                                if (dx * dx + dz * dz > 25) continue;
                                Magic.hurt(w, p, e, dmg, Element.ICE);
                                Magic.chill(e, 100, 4);
                                e.setFrozenTicks(300);
                                Magic.push(e, new Vec3d(0, 1.6, 0));
                            }
                            w.spawnParticles(ParticleTypes.SNOWFLAKE, tp.x, tp.y + 1, tp.z, 200, 3, 2, 3, 0.2);
                            Fx.glassBreak(w, tp, 3f);
                        } else if (t == 3) {
                            placePillars(w, tp, placed);
                        } else if (t >= 110) {
                            for (BlockPos bp : placed) {
                                if (w.getBlockState(bp).isOf(Blocks.PACKED_ICE)) w.setBlockState(bp, Blocks.AIR.getDefaultState());
                            }
                            return true;
                        }
                        t++;
                        return false;
                    }
                });
                return true;
            }
        }
    }

    private static void placePillars(ServerWorld w, Vec3d tp, List<BlockPos> placed) {
        int cx = (int) Math.floor(tp.x), cy = (int) Math.floor(tp.y), cz = (int) Math.floor(tp.z);
        Random rnd = new Random();
        BlockState ice = Blocks.PACKED_ICE.getDefaultState();
        for (int dx = -5; dx <= 5; dx++) {
            for (int dz = -5; dz <= 5; dz++) {
                double d2 = dx * dx + dz * dz;
                if (d2 > 25) continue;
                if (d2 > 9 && rnd.nextDouble() < 0.5) continue;
                int height = 1 + (int) ((5 - Math.sqrt(d2)) * 0.7) + rnd.nextInt(2);
                BlockPos ground = null;
                for (int y = cy + 4; y >= cy - 5; y--) {
                    BlockPos bp = new BlockPos(cx + dx, y, cz + dz);
                    if (w.getBlockState(bp).isAir() && !w.getBlockState(bp.down()).isAir()) {
                        ground = bp;
                        break;
                    }
                }
                if (ground == null) continue;
                for (int h = 0; h < height; h++) {
                    BlockPos b = ground.up(h);
                    if (w.getBlockState(b).isAir()) {
                        w.setBlockState(b, ice);
                        placed.add(b);
                    }
                }
            }
        }
    }
}
