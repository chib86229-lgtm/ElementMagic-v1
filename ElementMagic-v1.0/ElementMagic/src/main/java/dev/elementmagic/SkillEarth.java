package dev.elementmagic;

import net.minecraft.block.Blocks;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.Vec3d;

final class SkillEarth {
    static boolean cast(ServerPlayerEntity p, MagicData d, int slot) {
        ServerWorld w = p.getServerWorld();
        int lvl = Magic.level(p, d);
        float pw = Magic.power(p, d);
        Vec3d look = p.getRotationVector();

        switch (slot) {
            case 0 -> { // Bốc cục đất ném đi
                if (!Magic.spend(p, 12)) return false;
                final double size = Math.min(0.6 + lvl * 0.03, 1.5);
                Fx.shoot(w, p, p.getEyePos().add(look), look, 1.4, size, 9f * pw, Element.EARTH,
                        Fx.blk(Blocks.DIRT), 2.0, 50, false, null,
                        pos -> Fx.rockBlast(w, pos, 2, Blocks.DIRT));
                return true;
            }
            case 1 -> { // Nhảy lên dẫm xuống: động đất hất tung đối thủ
                if (!Magic.spend(p, 30)) return false;
                Magic.push(p, new Vec3d(0, 1.1, 0));
                final double R = Math.min(6 + lvl * 0.3, 12);
                final float dmg = 10f * pw;
                Scheduler.add(new Scheduler.Task() {
                    int t = 0;

                    public boolean tick() {
                        if (p.isRemoved() || !p.isAlive()) return true;
                        p.fallDistance = 0;
                        if (t == 10) Magic.push(p, new Vec3d(0, -2.0, 0));
                        boolean landed = t > 10 && p.isOnGround();
                        if (landed || t > 50) {
                            Vec3d c = p.getPos();
                            for (LivingEntity e : Fx.around(w, c, R, p)) {
                                Magic.hurt(w, p, e, dmg, Element.EARTH);
                                Magic.push(e, new Vec3d(0, 1.3, 0));
                            }
                            for (int i = 0; i < 36; i++) {
                                double a = i * Math.PI / 18;
                                Fx.blockBurst(w, c.add(Math.cos(a) * R * 0.6, 0.3, Math.sin(a) * R * 0.6), Blocks.DIRT, 8, 0.5);
                            }
                            Fx.rockBlast(w, c, R * 0.5, Blocks.STONE);
                            p.fallDistance = 0;
                            return true;
                        }
                        return ++t > 100;
                    }
                });
                return true;
            }
            case 2 -> { // Ép đất vào khu vực chỉ định, gây ngạt
                if (!Magic.spend(p, 45)) return false;
                final Vec3d c = Fx.aim(p, 30);
                final float dmg = 4f * pw;
                Scheduler.add(new Scheduler.Task() {
                    int t = 0;

                    public boolean tick() {
                        if (t % 3 == 0) {
                            w.spawnParticles(Fx.blk(Blocks.DIRT), c.x, c.y + 3, c.z, 40, 2.5, 1.5, 2.5, 0.05);
                            w.spawnParticles(Fx.blk(Blocks.COARSE_DIRT), c.x, c.y + 0.5, c.z, 15, 2.5, 0.5, 2.5, 0.05);
                        }
                        if (t % 10 == 0) {
                            for (LivingEntity e : Fx.around(w, c, 5, p)) {
                                Magic.hurt(w, p, e, dmg, Element.EARTH);
                                e.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 40, 3, false, true));
                                if (e instanceof ServerPlayerEntity sp) {
                                    sp.sendMessage(Text.literal("Đất đè nặng, bạn bị ngạt!").formatted(Formatting.GOLD), true);
                                }
                            }
                        }
                        return ++t >= 60;
                    }
                });
                return true;
            }
            case 3 -> { // Vùng đá + đất bay tứ tung, tăng giáp cho bản thân
                return Fx.domain(p, Element.EARTH, 50, pw);
            }
            default -> { // Cột đá từ trời rơi xuống
                if (!Magic.spend(p, 80)) return false;
                final Vec3d c = Fx.aim(p, 40);
                final float dmg = 250f * pw;
                Scheduler.add(new Scheduler.Task() {
                    int t = 0;

                    public boolean tick() {
                        double f = t / 45.0;
                        double y = c.y + 40 * (1 - f * f);
                        for (double k = 0; k < 8; k += 1.0) {
                            w.spawnParticles(Fx.blk(Blocks.STONE), c.x, y + k, c.z, 12, 1.2, 0.3, 1.2, 0);
                        }
                        w.spawnParticles(Fx.blk(Blocks.DEEPSLATE), c.x, c.y + 0.2, c.z, 5, 2.5, 0.1, 2.5, 0);
                        if (++t < 45) return false;
                        double R = 9;
                        for (LivingEntity e : Fx.around(w, c, R, p)) {
                            float fall = (float) (1.0 - 0.5 * e.getPos().distanceTo(c) / R);
                            Magic.hurt(w, p, e, dmg * fall, Element.EARTH);
                            Magic.push(e, new Vec3d(0, 0.8, 0));
                        }
                        Fx.rockBlast(w, c, 9, Blocks.STONE);
                        w.spawnParticles(ParticleTypes.POOF, c.x, c.y + 0.5, c.z, 80, 4, 0.5, 4, 0.1);
                        return true;
                    }
                });
                return true;
            }
        }
    }
}
