package dev.elementmagic;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

final class SkillFire {
    static boolean cast(ServerPlayerEntity p, MagicData d, int slot) {
        ServerWorld w = p.getServerWorld();
        int lvl = Magic.level(p, d);
        float pw = Magic.power(p, d);
        Vec3d look = p.getRotationVector();

        switch (slot) {
            case 0 -> { // Quả cầu lửa (giữ Shift để cường hóa: to hơn, tốn mana nhiều hơn)
                boolean boost = p.isSneaking();
                final double size = Math.min(0.6 + lvl * 0.08, 2.5) * (boost ? 1.6 : 1.0);
                float cost = (15 + lvl * 2) * (boost ? 2.2f : 1f);
                float dmg = 8f * pw * (boost ? 1.8f : 1f);
                if (!Magic.spend(p, cost)) return false;
                final double aoe = size * 2.5;
                Fx.shoot(w, p, p.getEyePos().add(look.multiply(1.2)), look, 1.4, size, dmg, Element.FIRE,
                        ParticleTypes.FLAME, aoe, 60, false,
                        e -> e.setOnFireFor(5),
                        pos -> Fx.explosion(w, pos, (int) (2 + size * 2), aoe));
                return true;
            }
            case 1 -> { // Lốc xoáy lửa
                int dur = Math.min(100 + lvl * 6, 240);
                double r = Math.min(2.5 + lvl * 0.25, 9);
                if (!Magic.spend(p, Math.min(30 + lvl * 3, 80))) return false;
                final float dmg = 2.5f * pw;
                Scheduler.add(new Scheduler.Task() {
                    int t = 0;

                    public boolean tick() {
                        if (p.isRemoved() || !p.isAlive()) return true;
                        Vec3d c = p.getPos();
                        if (t % 5 == 0) {
                            p.addStatusEffect(new StatusEffectInstance(StatusEffects.RESISTANCE, 10, 2, false, false, false));
                            p.addStatusEffect(new StatusEffectInstance(StatusEffects.SPEED, 10, 1, false, false, false));
                        }
                        for (int arm = 0; arm < 2; arm++) {
                            for (int k = 0; k < 20; k++) {
                                double h = k * 0.35;
                                double ang = t * 0.4 + k * 0.6 + arm * Math.PI;
                                double rad = r * (0.25 + 0.75 * h / 7.0);
                                w.spawnParticles(ParticleTypes.FLAME, c.x + Math.cos(ang) * rad, c.y + h,
                                        c.z + Math.sin(ang) * rad, 1, 0, 0, 0, 0);
                            }
                        }
                        if (t % 4 == 0) {
                            Box b = new Box(c.x - r, c.y - 1, c.z - r, c.x + r, c.y + 8, c.z + r);
                            for (LivingEntity e : w.getEntitiesByClass(LivingEntity.class, b, x -> x.isAlive() && x != p)) {
                                Magic.hurt(w, p, e, dmg, Element.FIRE);
                                e.setOnFireFor(5);
                                Vec3d to = c.subtract(e.getPos()).multiply(0.15, 0, 0.15);
                                Magic.push(e, new Vec3d(to.x, 0.35, to.z));
                            }
                        }
                        return ++t >= dur;
                    }
                });
                return true;
            }
            case 2 -> { // Bom lửa: bay lên rồi nổ, càng ít máu càng đau
                if (!Magic.spend(p, 35)) return false;
                Magic.push(p, new Vec3d(0, 2.0, 0));
                Scheduler.add(new Scheduler.Task() {
                    int t = 0;

                    public boolean tick() {
                        if (p.isRemoved() || !p.isAlive()) return true;
                        p.fallDistance = 0;
                        if (t % 2 == 0) {
                            w.spawnParticles(ParticleTypes.FLAME, p.getX(), p.getY(), p.getZ(), 15, 0.5, 0.5, 0.5, 0.05);
                            w.spawnParticles(ParticleTypes.SMOKE, p.getX(), p.getY(), p.getZ(), 5, 0.4, 0.4, 0.4, 0.02);
                        }
                        if (++t < 35) return false;

                        float max = p.getMaxHealth();
                        float hp = Math.max(1f, p.getHealth());
                        float ratio = max / hp;
                        float dmg = Math.min(5000f, 12.5f * ratio * ratio); // 20 máu / 1 máu => 5000
                        double R = 10;
                        Vec3d c = p.getPos();
                        for (LivingEntity e : Fx.around(w, c, R, p)) {
                            float fall = (float) (1.0 - 0.5 * e.getPos().distanceTo(c) / R);
                            Magic.hurt(w, p, e, dmg * fall, Element.FIRE);
                            e.setOnFireFor(6);
                        }
                        Fx.explosion(w, c, 3, 10);
                        p.setHealth(Math.max(1f, hp - max * 0.25f)); // hy sinh một phần máu, không tự chết
                        p.fallDistance = 0;
                        p.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOW_FALLING, 200, 0, false, false, false));
                        return true;
                    }
                });
                return true;
            }
            case 3 -> { // Vùng lửa
                return Fx.domain(p, Element.FIRE, 50, pw);
            }
            default -> { // Mặt trời rơi
                if (p.getHealth() >= p.getMaxHealth() / 2f) {
                    Fx.msg(p, "Chỉ dùng được khi máu dưới một nửa!");
                    return false;
                }
                if (Domains.of(p.getUuid()) == null) {
                    Fx.msg(p, "Cần đang mở vùng (chiêu 4)!");
                    return false;
                }
                if (!Magic.spend(p, 90)) return false;
                final Vec3d g = p.getPos();
                final float dmg = 300f * pw;
                p.addStatusEffect(new StatusEffectInstance(StatusEffects.RESISTANCE, 220, 4, false, false, false));
                Scheduler.add(new Scheduler.Task() {
                    int t = 0;

                    public boolean tick() {
                        double f = t / 80.0;
                        double y = g.y + 45 * (1 - f * f);
                        w.spawnParticles(ParticleTypes.FLAME, g.x, y, g.z, 150, 3, 3, 3, 0.03);
                        w.spawnParticles(ParticleTypes.LAVA, g.x, y, g.z, 10, 3, 3, 3, 0);
                        if (++t < 80) return false;
                        double R = 18;
                        for (LivingEntity e : Fx.around(w, g, R, p)) {
                            float fall = (float) (1.0 - 0.5 * e.getPos().distanceTo(g) / R);
                            Magic.hurt(w, p, e, dmg * fall, Element.FIRE);
                            e.setOnFireFor(10);
                        }
                        Fx.explosion(w, g, 8, 18);
                        return true;
                    }
                });
                return true;
            }
        }
    }
}
