package dev.elementmagic;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

import java.util.*;

final class SkillLightning {
    private static final class OrbState {
        int remaining = 5;
        int fired = 0;
        int ticksLeft = 400;
    }

    private static final Map<UUID, OrbState> ORBS = new HashMap<>();

    static boolean hasOrbs(ServerPlayerEntity p) {
        OrbState s = ORBS.get(p.getUuid());
        return s != null && s.remaining > 0;
    }

    private static Vec3d orbCenter(ServerPlayerEntity p) {
        return p.getPos().add(0, 2.2, 0);
    }

    /** Bấm lại chiêu 3 khi đang có cầu: bắn từng quả vào từng kẻ địch. */
    static void fireOrb(ServerPlayerEntity p) {
        OrbState s = ORBS.get(p.getUuid());
        if (s == null || s.remaining <= 0) return;
        ServerWorld w = p.getServerWorld();
        float pw = Magic.power(p, Magic.get(p));
        List<LivingEntity> ts = Fx.around(w, p.getPos(), 40, p);
        ts.sort(Comparator.comparingDouble(e -> e.squaredDistanceTo(p)));
        LivingEntity target = ts.isEmpty() ? null : ts.get(s.fired % ts.size());
        Vec3d from = orbCenter(p).add(Math.cos(s.remaining * 1.256) * 1.5, 0, Math.sin(s.remaining * 1.256) * 1.5);
        Vec3d to = target != null ? target.getPos().add(0, target.getHeight() / 2, 0)
                : from.add(p.getRotationVector().multiply(10));
        Vec3d dir = to.subtract(from);
        s.remaining--;
        s.fired++;
        Fx.shoot(w, p, from, dir, 2.4, 0.5, 12f * pw, Element.LIGHTNING, ParticleTypes.ELECTRIC_SPARK, 1.5, 50, false,
                e -> Fx.stun(e, 40),
                pos -> {
                    Fx.bolt(w, pos);
                    w.spawnParticles(ParticleTypes.ELECTRIC_SPARK, pos.x, pos.y, pos.z, 40, 0.8, 0.8, 0.8, 0.3);
                });
    }

    static boolean cast(ServerPlayerEntity p, MagicData d, int slot) {
        ServerWorld w = p.getServerWorld();
        int lvl = Magic.level(p, d);
        float pw = Magic.power(p, d);
        Vec3d look = p.getRotationVector();

        switch (slot) {
            case 0 -> { // Giáo lôi ném về kẻ địch
                if (!Magic.spend(p, 20)) return false;
                Fx.shoot(w, p, p.getEyePos().add(look), look, 2.4, 0.5, 16f * pw, Element.LIGHTNING,
                        ParticleTypes.ELECTRIC_SPARK, 2.5, 50, false,
                        e -> Fx.stun(e, 30),
                        pos -> {
                            Fx.bolt(w, pos);
                            w.spawnParticles(ParticleTypes.ELECTRIC_SPARK, pos.x, pos.y, pos.z, 60, 1.2, 1.2, 1.2, 0.3);
                        });
                return true;
            }
            case 1 -> { // Tia sét giật liên tục kèm tê liệt
                if (!Magic.spend(p, 40)) return false;
                final float dmg = 4f * pw;
                Scheduler.add(new Scheduler.Task() {
                    int t = 0;

                    public boolean tick() {
                        if (p.isRemoved() || !p.isAlive()) return true;
                        if (t % 4 == 0) zap();
                        return ++t >= 40;
                    }

                    void zap() {
                        Vec3d eye = p.getEyePos();
                        Vec3d dir = p.getRotationVector();
                        LivingEntity target = null;
                        Vec3d end = eye.add(dir.multiply(25));
                        for (double dd = 1; dd <= 25 && target == null; dd += 0.5) {
                            Vec3d pt = eye.add(dir.multiply(dd));
                            BlockPos bp = BlockPos.ofFloored(pt);
                            if (!w.getBlockState(bp).getCollisionShape(w, bp).isEmpty()) {
                                end = pt;
                                break;
                            }
                            Box b = new Box(pt, pt).expand(0.8);
                            List<LivingEntity> l = w.getEntitiesByClass(LivingEntity.class, b, x -> x.isAlive() && x != p);
                            if (!l.isEmpty()) target = l.get(0);
                        }
                        if (target == null) {
                            Fx.line(w, eye.add(dir), end, ParticleTypes.ELECTRIC_SPARK);
                            return;
                        }
                        Vec3d tc = target.getPos().add(0, target.getHeight() / 2, 0);
                        Fx.line(w, eye.add(dir), tc, ParticleTypes.ELECTRIC_SPARK);
                        Magic.hurt(w, p, target, dmg, Element.LIGHTNING);
                        Fx.stun(target, 30);
                        // giật lan sang tối đa 2 kẻ gần đó
                        List<LivingEntity> near = Fx.around(w, target.getPos(), 6, p);
                        near.remove(target);
                        near.sort(Comparator.comparingDouble(e -> e.squaredDistanceTo(tc)));
                        for (int i = 0; i < Math.min(2, near.size()); i++) {
                            LivingEntity n = near.get(i);
                            Fx.line(w, tc, n.getPos().add(0, n.getHeight() / 2, 0), ParticleTypes.ELECTRIC_SPARK);
                            Magic.hurt(w, p, n, dmg * 0.5f, Element.LIGHTNING);
                            Fx.stun(n, 20);
                        }
                    }
                });
                return true;
            }
            case 2 -> { // Bay lên, 5 quả cầu lôi quanh người; bấm lại để bắn từng quả
                if (!Magic.spend(p, 50)) return false;
                Magic.push(p, new Vec3d(0, 1.2, 0));
                p.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOW_FALLING, 400, 0, false, false, false));
                OrbState s = new OrbState();
                ORBS.put(p.getUuid(), s);
                p.sendMessage(net.minecraft.text.Text.literal("5 quả cầu lôi! Bấm lại chiêu 3 để bắn từng quả.")
                        .formatted(net.minecraft.util.Formatting.YELLOW), true);
                Scheduler.add(new Scheduler.Task() {
                    int t = 0;

                    public boolean tick() {
                        if (p.isRemoved() || !p.isAlive() || s.remaining <= 0 || --s.ticksLeft <= 0) {
                            ORBS.remove(p.getUuid());
                            return true;
                        }
                        Vec3d c = orbCenter(p);
                        for (int i = 0; i < s.remaining; i++) {
                            double a = t * 0.15 + i * (Math.PI * 2 / 5);
                            w.spawnParticles(ParticleTypes.ELECTRIC_SPARK, c.x + Math.cos(a) * 1.5, c.y,
                                    c.z + Math.sin(a) * 1.5, 4, 0.1, 0.1, 0.1, 0.02);
                        }
                        t++;
                        return false;
                    }
                });
                return true;
            }
            case 3 -> { // Vùng từ trường điện gây tê liệt
                return Fx.domain(p, Element.LIGHTNING, 50, pw);
            }
            case 4 -> { // Sấm sét trong vùng (máu dưới 50% + đang mở vùng)
                if (p.getHealth() >= p.getMaxHealth() / 2f) {
                    Fx.msg(p, "Chỉ dùng được khi máu dưới một nửa!");
                    return false;
                }
                final Domains.Domain dom = Domains.of(p.getUuid());
                if (dom == null || dom.element != Element.LIGHTNING) {
                    Fx.msg(p, "Cần đang mở vùng từ trường (chiêu 4)!");
                    return false;
                }
                if (!Magic.spend(p, 100)) return false;
                final float dmg = 14f * pw;
                Scheduler.add(new Scheduler.Task() {
                    int t = 0;

                    public boolean tick() {
                        if (p.isRemoved() || !p.isAlive()) return true;
                        if (t % 6 == 0) {
                            List<LivingEntity> ts = Fx.around(w, dom.center, dom.radius, p);
                            Collections.shuffle(ts);
                            for (int i = 0; i < Math.min(4, ts.size()); i++) {
                                LivingEntity e = ts.get(i);
                                Fx.bolt(w, e.getPos());
                                Magic.hurt(w, p, e, dmg, Element.LIGHTNING);
                                Fx.stun(e, 20);
                            }
                        }
                        return ++t >= 200;
                    }
                });
                return true;
            }
            default -> { // Dịch chuyển để lại tàn ảnh điện
                if (!Magic.spend(p, 30)) return false;
                Vec3d from = p.getPos();
                Vec3d best = null;
                for (int dist = 1; dist <= 15; dist++) {
                    Vec3d c = from.add(look.multiply(dist));
                    BlockPos feet = BlockPos.ofFloored(c);
                    BlockPos head = feet.up();
                    boolean free = w.getBlockState(feet).getCollisionShape(w, feet).isEmpty()
                            && w.getBlockState(head).getCollisionShape(w, head).isEmpty();
                    if (!free) break;
                    best = c;
                }
                if (best == null) {
                    Fx.msg(p, "Phía trước bị chặn!");
                    MagicData cur = Magic.get(p);
                    p.setAttached(Magic.DATA, cur.withMana(cur.mana() + 30));
                    return false;
                }
                Fx.line(w, from.add(0, 1, 0), best.add(0, 1, 0), ParticleTypes.ELECTRIC_SPARK);
                p.requestTeleport(best.x, best.y, best.z);
                p.fallDistance = 0;
                final Vec3d img = from;
                final float dmg = 3f * pw;
                Scheduler.add(new Scheduler.Task() {
                    int t = 0;

                    public boolean tick() {
                        w.spawnParticles(ParticleTypes.ELECTRIC_SPARK, img.x, img.y + 1, img.z, 15, 0.3, 0.8, 0.3, 0.1);
                        if (t % 5 == 0) {
                            for (LivingEntity e : Fx.around(w, img.add(0, 1, 0), 2.5, p)) {
                                Magic.hurt(w, p, e, dmg, Element.LIGHTNING);
                                Fx.stun(e, 20);
                            }
                        }
                        return ++t >= 40;
                    }
                });
                return true;
            }
        }
    }
}
