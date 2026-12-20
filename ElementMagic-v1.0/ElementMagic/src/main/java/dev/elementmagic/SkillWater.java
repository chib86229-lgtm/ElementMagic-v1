package dev.elementmagic;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

final class SkillWater {
    static boolean cast(ServerPlayerEntity p, MagicData d, int slot) {
        ServerWorld w = p.getServerWorld();
        int lvl = Magic.level(p, d);
        float pw = Magic.power(p, d);
        Vec3d look = p.getRotationVector();

        switch (slot) {
            case 0 -> { // Tia nước tốc độ cao
                if (!Magic.spend(p, 15)) return false;
                Fx.shoot(w, p, p.getEyePos().add(look), look, 3.0, 0.35, 7f * pw, Element.WATER,
                        ParticleTypes.SPLASH, 1.2, 40, false, null,
                        pos -> w.spawnParticles(ParticleTypes.SPLASH, pos.x, pos.y, pos.z, 40, 0.5, 0.5, 0.5, 0.2));
                return true;
            }
            case 1 -> { // Bong bóng bảo vệ: ai gây sát thương cho bạn sẽ bị bọc bong bóng và nâng lên cao
                if (!Magic.spend(p, 40)) return false;
                final int dur = 200 + lvl * 10;
                Scheduler.add(new Scheduler.Task() {
                    int t = 0;
                    float last = p.getHealth();

                    public boolean tick() {
                        if (p.isRemoved() || !p.isAlive()) return true;
                        Vec3d c = p.getPos();
                        if (t % 2 == 0) {
                            for (int i = 0; i < 16; i++) {
                                double a = i * Math.PI / 8 + t * 0.1;
                                w.spawnParticles(ParticleTypes.BUBBLE_POP, c.x + Math.cos(a) * 1.4, c.y + 0.2 + (i % 4) * 0.5,
                                        c.z + Math.sin(a) * 1.4, 1, 0, 0, 0, 0);
                            }
                        }
                        if (t % 5 == 0) {
                            p.addStatusEffect(new StatusEffectInstance(StatusEffects.RESISTANCE, 10, 1, false, false, false));
                        }
                        float cur = p.getHealth();
                        if (cur < last) {
                            LivingEntity a = p.getAttacker();
                            if (a != null && a.isAlive() && a != p) trap(a);
                        }
                        last = p.getHealth();
                        return ++t >= dur;
                    }

                    void trap(LivingEntity a) {
                        a.addStatusEffect(new StatusEffectInstance(StatusEffects.LEVITATION, 80, 1, false, false));
                        Scheduler.add(new Scheduler.Task() {
                            int k = 0;

                            public boolean tick() {
                                if (a.isRemoved() || !a.isAlive()) return true;
                                w.spawnParticles(ParticleTypes.BUBBLE, a.getX(), a.getY() + a.getHeight() / 2, a.getZ(),
                                        12, 0.6, a.getHeight() / 2, 0.6, 0.02);
                                return ++k >= 80;
                            }
                        });
                    }
                });
                return true;
            }
            case 2 -> { // Lưỡi đao nước chém tới
                if (!Magic.spend(p, 30)) return false;
                final Vec3d dir = Vec3d.fromPolar(0, p.getYaw());
                final Vec3d side = new Vec3d(-dir.z, 0, dir.x);
                final Vec3d origin = p.getPos().add(0, 1.2, 0).add(dir);
                final float dmg = 14f * pw;
                Scheduler.add(new Scheduler.Task() {
                    int t = 0;
                    Vec3d c = origin;
                    final Set<UUID> hit = new HashSet<>();

                    public boolean tick() {
                        c = c.add(dir.multiply(1.6));
                        if (!w.getBlockState(net.minecraft.util.math.BlockPos.ofFloored(c))
                                .getCollisionShape(w, net.minecraft.util.math.BlockPos.ofFloored(c)).isEmpty()) return true;
                        for (int i = -4; i <= 4; i++) {
                            Vec3d q = c.add(side.multiply(i * 0.6));
                            w.spawnParticles(ParticleTypes.SPLASH, q.x, q.y, q.z, 4, 0.1, 0.3, 0.1, 0.05);
                            if (i % 2 == 0) w.spawnParticles(ParticleTypes.SWEEP_ATTACK, q.x, q.y, q.z, 1, 0, 0, 0, 0);
                        }
                        Box b = new Box(c.x - 3.2, c.y - 1.5, c.z - 3.2, c.x + 3.2, c.y + 1.5, c.z + 3.2);
                        for (LivingEntity e : w.getEntitiesByClass(LivingEntity.class, b,
                                x -> x.isAlive() && x != p && !hit.contains(x.getUuid()))) {
                            Vec3d rel = e.getPos().subtract(c);
                            if (Math.abs(rel.dotProduct(side)) <= 3.0 && Math.abs(rel.dotProduct(dir)) <= 1.5) {
                                hit.add(e.getUuid());
                                Magic.hurt(w, p, e, dmg, Element.WATER);
                            }
                        }
                        return ++t >= 25;
                    }
                });
                return true;
            }
            case 3 -> { // Vùng mưa
                return Fx.domain(p, Element.WATER, 50, pw);
            }
            default -> { // Sóng thần (chỉ dùng được khi đang có vùng)
                Domains.Domain dom = Domains.of(p.getUuid());
                if (dom == null || dom.element != Element.WATER) {
                    Fx.msg(p, "Cần đang mở vùng mưa (chiêu 4)!");
                    return false;
                }
                if (!Magic.spend(p, 100)) return false;
                final Vec3d dir = Vec3d.fromPolar(0, p.getYaw());
                final Vec3d side = new Vec3d(-dir.z, 0, dir.x);
                final Vec3d origin = p.getPos().add(dir.multiply(2));
                final float dmg = 25f * pw;
                Scheduler.add(new Scheduler.Task() {
                    int t = 0;
                    final Set<UUID> hit = new HashSet<>();

                    public boolean tick() {
                        Vec3d c = origin.add(dir.multiply(1.3 * t));
                        for (int i = -8; i <= 8; i++) {
                            Vec3d q = c.add(side.multiply(i));
                            for (int h = 0; h < 3; h++) {
                                w.spawnParticles(ParticleTypes.SPLASH, q.x, q.y + h * 1.5, q.z, 3, 0.4, 0.4, 0.4, 0.1);
                            }
                            w.spawnParticles(ParticleTypes.BUBBLE_POP, q.x, q.y + 2.5, q.z, 2, 0.4, 0.5, 0.4, 0.05);
                        }
                        Box b = new Box(c.x - 9, c.y - 2, c.z - 9, c.x + 9, c.y + 5, c.z + 9);
                        for (LivingEntity e : w.getEntitiesByClass(LivingEntity.class, b, x -> x.isAlive() && x != p)) {
                            Vec3d rel = e.getPos().subtract(c);
                            if (Math.abs(rel.dotProduct(side)) <= 8.5 && Math.abs(rel.dotProduct(dir)) <= 2.5) {
                                if (hit.add(e.getUuid())) Magic.hurt(w, p, e, dmg, Element.WATER);
                                Magic.push(e, dir.multiply(1.3).add(0, 0.5, 0));
                            }
                        }
                        return ++t >= 50;
                    }
                });
                return true;
            }
        }
    }
}
