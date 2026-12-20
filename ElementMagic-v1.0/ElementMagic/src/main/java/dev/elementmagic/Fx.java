package dev.elementmagic;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LightningEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.particle.BlockStateParticleEffect;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

import java.util.*;
import java.util.function.Consumer;

/** Các hàm dùng chung cho chiêu thức. */
public final class Fx {
    public static void msg(ServerPlayerEntity p, String s) {
        p.sendMessage(Text.literal(s).formatted(Formatting.RED), true);
    }

    /** Điểm người chơi đang nhìn tới (tối đa range block). */
    public static Vec3d aim(ServerPlayerEntity p, double range) {
        return p.raycast(range, 1f, false).getPos();
    }

    public static List<LivingEntity> around(ServerWorld w, Vec3d c, double r, LivingEntity except) {
        Box b = new Box(c.x - r, c.y - r, c.z - r, c.x + r, c.y + r, c.z + r);
        return new ArrayList<>(w.getEntitiesByClass(LivingEntity.class, b,
                e -> e.isAlive() && e != except && e.squaredDistanceTo(c) <= r * r));
    }

    public static List<LivingEntity> cylinder(ServerWorld w, Vec3d c, double r, double down, double up, LivingEntity except) {
        Box b = new Box(c.x - r, c.y - down, c.z - r, c.x + r, c.y + up, c.z + r);
        return new ArrayList<>(w.getEntitiesByClass(LivingEntity.class, b, e -> {
            if (!e.isAlive() || e == except) return false;
            double dx = e.getX() - c.x, dz = e.getZ() - c.z;
            return dx * dx + dz * dz <= r * r;
        }));
    }

    public static ParticleEffect blk(Block b) {
        return new BlockStateParticleEffect(ParticleTypes.BLOCK, b.getDefaultState());
    }

    public static void blockBurst(ServerWorld w, Vec3d c, Block b, int count, double spread) {
        w.spawnParticles(blk(b), c.x, c.y, c.z, count, spread, spread, spread, 0.1);
    }

    public static void line(ServerWorld w, Vec3d a, Vec3d b, ParticleEffect pe) {
        double len = a.distanceTo(b);
        int n = (int) Math.max(2, len / 0.6);
        for (int i = 0; i <= n; i++) {
            Vec3d q = a.lerp(b, i / (double) n);
            w.spawnParticles(pe, q.x, q.y, q.z, 1, 0.05, 0.05, 0.05, 0);
        }
    }

    public static void explosion(ServerWorld w, Vec3d c, int emitters, double spread) {
        w.spawnParticles(ParticleTypes.EXPLOSION_EMITTER, c.x, c.y, c.z, emitters, spread * 0.3, spread * 0.1, spread * 0.3, 0);
        w.spawnParticles(ParticleTypes.FLAME, c.x, c.y, c.z, 200, spread * 0.4, spread * 0.2, spread * 0.4, 0.2);
        w.playSound(null, c.x, c.y, c.z, SoundEvents.ENTITY_GENERIC_EXPLODE, SoundCategory.PLAYERS, 3f, 0.8f);
    }

    /** Nổ đá/đất (không lửa). */
    public static void rockBlast(ServerWorld w, Vec3d c, double spread, Block b) {
        w.spawnParticles(ParticleTypes.EXPLOSION_EMITTER, c.x, c.y, c.z, 2, spread * 0.3, 0.2, spread * 0.3, 0);
        blockBurst(w, c, b, 150, spread * 0.5);
        w.playSound(null, c.x, c.y, c.z, SoundEvents.ENTITY_GENERIC_EXPLODE, SoundCategory.PLAYERS, 3f, 0.6f);
    }

    public static void glassBreak(ServerWorld w, Vec3d c, float vol) {
        w.playSound(null, c.x, c.y, c.z, SoundEvents.BLOCK_GLASS_BREAK, SoundCategory.PLAYERS, vol, 1.0f);
    }

    /** Tia sét chỉ để nhìn (không gây sát thương/cháy). */
    public static void bolt(ServerWorld w, Vec3d pos) {
        LightningEntity b = EntityType.LIGHTNING_BOLT.create(w);
        if (b == null) return;
        b.setPosition(pos.x, pos.y, pos.z);
        b.setCosmetic(true);
        w.spawnEntity(b);
    }

    /** Tê liệt: không đi, yếu, không đào. */
    public static void stun(LivingEntity e, int ticks) {
        e.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, ticks, 7, false, true));
        e.addStatusEffect(new StatusEffectInstance(StatusEffects.WEAKNESS, ticks, 3, false, false));
        e.addStatusEffect(new StatusEffectInstance(StatusEffects.MINING_FATIGUE, ticks, 3, false, false));
    }

    /** Mở vùng (chiêu 4 của mọi hệ). */
    public static boolean domain(ServerPlayerEntity p, Element el, float cost, float pw) {
        if (Domains.of(p.getUuid()) != null) {
            msg(p, "Bạn đang có vùng rồi!");
            return false;
        }
        if (!Magic.spend(p, cost)) return false;
        return Domains.create(p, el, pw);
    }

    /** Đạn phép tự viết (không dùng entity). */
    public static void shoot(ServerWorld w, ServerPlayerEntity owner, Vec3d start, Vec3d dir, double speed,
                             double size, float dmg, Element el, ParticleEffect trail, double aoe, int maxTicks,
                             boolean pierce, Consumer<LivingEntity> onHit, Consumer<Vec3d> impactFx) {
        final Vec3d dirN = dir.normalize();
        final int sub = Math.max(2, (int) Math.ceil(speed / 0.7));
        final Vec3d stepV = dirN.multiply(speed / sub);
        Scheduler.add(new Scheduler.Task() {
            Vec3d pos = start;
            int t = 0;
            final Set<UUID> hit = new HashSet<>();

            public boolean tick() {
                for (int i = 0; i < sub; i++) {
                    pos = pos.add(stepV);
                    BlockPos bp = BlockPos.ofFloored(pos);
                    BlockState st = w.getBlockState(bp);
                    if (!st.getCollisionShape(w, bp).isEmpty()) {
                        impact();
                        return true;
                    }
                    Box b = new Box(pos, pos).expand(size);
                    if (pierce) {
                        for (LivingEntity e : w.getEntitiesByClass(LivingEntity.class, b,
                                x -> x != owner && x.isAlive() && !hit.contains(x.getUuid()))) {
                            hit.add(e.getUuid());
                            Magic.hurt(w, owner, e, dmg, el);
                            if (onHit != null) onHit.accept(e);
                        }
                    } else if (!w.getEntitiesByClass(LivingEntity.class, b, x -> x != owner && x.isAlive()).isEmpty()) {
                        impact();
                        return true;
                    }
                }
                w.spawnParticles(trail, pos.x, pos.y, pos.z, (int) (3 + size * 6), size * 0.3, size * 0.3, size * 0.3, 0.01);
                return ++t >= maxTicks;
            }

            void impact() {
                if (!pierce) {
                    Box b = new Box(pos, pos).expand(aoe);
                    for (LivingEntity e : w.getEntitiesByClass(LivingEntity.class, b,
                            x -> x != owner && x.isAlive() && x.squaredDistanceTo(pos) <= aoe * aoe)) {
                        Magic.hurt(w, owner, e, dmg, el);
                        if (onHit != null) onHit.accept(e);
                    }
                }
                if (impactFx != null) impactFx.accept(pos);
            }
        });
    }
}
