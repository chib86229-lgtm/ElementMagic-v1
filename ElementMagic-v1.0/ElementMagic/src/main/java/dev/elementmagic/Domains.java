package dev.elementmagic;

import net.minecraft.block.Blocks;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

import java.util.*;

/**
 * Vùng (domain) của người chơi - chiêu 4 của mọi hệ.
 * - Hai vùng chồng nhau: vùng bấm trước ở nửa TRÊN, vùng bấm sau ở nửa DƯỚI (hiệu ứng mỗi tầng vẫn hoạt động).
 * - Bấm cùng 1 tick: chia nửa vùng chồng trong 5 giây, sau đó ai thấp máu hơn sẽ mất vùng.
 */
public final class Domains {
    /** Bán kính vùng (block). Đổi số này nếu muốn vùng to hơn. */
    public static final double RADIUS = 20.0;
    public static final int DURATION = 600;       // 30 giây
    public static final int CONTEST_TICKS = 100;  // 5 giây

    public static final class Domain {
        public final UUID owner;
        public final Element element;
        public final ServerWorld world;
        public final Vec3d center;
        public final double radius;
        public final float power;
        public final long created;
        int ticksLeft = DURATION;
        UUID contestWith;
        long contestEnd;

        Domain(UUID owner, Element element, ServerWorld world, Vec3d center, double radius, float power) {
            this.owner = owner;
            this.element = element;
            this.world = world;
            this.center = center;
            this.radius = radius;
            this.power = power;
            this.created = world.getTime();
        }
    }

    private static final List<Domain> ALL = new ArrayList<>();

    public static void clear() {
        ALL.clear();
    }

    public static Domain of(UUID owner) {
        for (Domain d : ALL) if (d.owner.equals(owner)) return d;
        return null;
    }

    public static boolean create(ServerPlayerEntity p, Element el, float power) {
        if (of(p.getUuid()) != null) {
            p.sendMessage(Text.literal("Bạn đang có vùng rồi!").formatted(Formatting.RED), true);
            return false;
        }
        ServerWorld w = p.getServerWorld();
        Domain d = new Domain(p.getUuid(), el, w, p.getPos(), RADIUS, power);
        for (Domain o : ALL) {
            if (o.world != w) continue;
            if (o.center.distanceTo(d.center) < o.radius + d.radius) {
                if (o.created == d.created) {
                    o.contestWith = d.owner;
                    d.contestWith = o.owner;
                    o.contestEnd = d.contestEnd = w.getTime() + CONTEST_TICKS;
                    MinecraftServer s = w.getServer();
                    s.getPlayerManager().broadcast(Text.literal("Hai vùng va chạm cùng lúc! Sau 5 giây, người thấp máu hơn sẽ mất vùng.")
                            .formatted(Formatting.GOLD), false);
                } else {
                    p.sendMessage(Text.literal("Vùng của bạn chồng lên vùng khác: bên bấm trước ở trên, bên bấm sau ở dưới.")
                            .formatted(Formatting.YELLOW));
                }
            }
        }
        ALL.add(d);
        return true;
    }

    /** Vùng đang chi phối tại một vị trí (xử lý chồng vùng). */
    public static Domain governing(ServerWorld w, Vec3d pos) {
        if (ALL.isEmpty()) return null;
        List<Domain> c = new ArrayList<>();
        for (Domain d : ALL) {
            if (d.world == w && d.center.squaredDistanceTo(pos) <= d.radius * d.radius) c.add(d);
        }
        if (c.isEmpty()) return null;
        c.sort(Comparator.comparingLong(d -> d.created));
        Domain win = c.get(0);
        for (int i = 1; i < c.size(); i++) {
            Domain o = c.get(i);
            boolean contested = o.owner.equals(win.contestWith) || win.owner.equals(o.contestWith);
            if (contested) {
                win = win.center.squaredDistanceTo(pos) <= o.center.squaredDistanceTo(pos) ? win : o;
            } else {
                win = pos.y >= win.center.y ? win : o;
            }
        }
        return win;
    }

    public static void tick(MinecraftServer server) {
        if (ALL.isEmpty()) return;

        // 1) Phân xử vùng cùng lúc
        for (Domain d : new ArrayList<>(ALL)) {
            if (d.contestWith == null || d.world.getTime() < d.contestEnd) continue;
            Domain o = of(d.contestWith);
            UUID otherId = d.contestWith;
            d.contestWith = null;
            if (o == null) continue;
            o.contestWith = null;
            ServerPlayerEntity a = server.getPlayerManager().getPlayer(d.owner);
            ServerPlayerEntity b = server.getPlayerManager().getPlayer(otherId);
            float ha = a == null ? 0 : a.getHealth();
            float hb = b == null ? 0 : b.getHealth();
            if (ha < hb) d.ticksLeft = 0;
            else if (hb < ha) o.ticksLeft = 0;
            server.getPlayerManager().broadcast(Text.literal("Phân xử vùng: người thấp máu hơn đã mất vùng!")
                    .formatted(Formatting.GOLD), false);
        }

        // 2) Cập nhật từng vùng
        Iterator<Domain> it = ALL.iterator();
        while (it.hasNext()) {
            Domain d = it.next();
            ServerPlayerEntity owner = server.getPlayerManager().getPlayer(d.owner);
            if (owner == null || !owner.isAlive() || --d.ticksLeft <= 0) {
                it.remove();
                if (owner != null) owner.sendMessage(Text.literal("Vùng của bạn đã tan biến.").formatted(Formatting.GRAY), true);
                continue;
            }
            long t = d.world.getTime();
            if (t % 4 == 0) particles(d);
            if (t % 10 == 0) effects(d, owner);
        }
    }

    private static void particles(Domain d) {
        ServerWorld w = d.world;
        ParticleEffect ring = switch (d.element) {
            case FIRE -> ParticleTypes.FLAME;
            case ICE -> ParticleTypes.END_ROD;
            case WATER -> ParticleTypes.BUBBLE_POP;
            case TREE -> ParticleTypes.HAPPY_VILLAGER;
            case EARTH -> Fx.blk(Blocks.DIRT);
            default -> ParticleTypes.ELECTRIC_SPARK;
        };
        for (int i = 0; i < 48; i++) {
            double a = i * Math.PI * 2 / 48;
            w.spawnParticles(ring, d.center.x + Math.cos(a) * d.radius, d.center.y + 0.2,
                    d.center.z + Math.sin(a) * d.radius, 1, 0, 0.3, 0, 0.0);
        }
        for (ServerPlayerEntity pl : w.getPlayers()) {
            if (pl.squaredDistanceTo(d.center) > d.radius * d.radius) continue;
            double x = pl.getX(), y = pl.getY(), z = pl.getZ();
            switch (d.element) {
                case FIRE -> {
                    w.spawnParticles(ParticleTypes.FLAME, x, y + 0.3, z, 25, 8, 1.5, 8, 0.02);
                    w.spawnParticles(ParticleTypes.LAVA, x, y + 1, z, 3, 6, 1, 6, 0.0);
                }
                case ICE -> w.spawnParticles(ParticleTypes.SNOWFLAKE, x, y + 4, z, 40, 9, 4, 9, 0.02);
                case WATER -> {
                    w.spawnParticles(ParticleTypes.RAIN, x, y + 5, z, 60, 9, 4, 9, 0.0);
                    w.spawnParticles(ParticleTypes.SPLASH, x, y + 0.3, z, 10, 8, 0.2, 8, 0.1);
                }
                case TREE -> {
                    w.spawnParticles(ParticleTypes.CHERRY_LEAVES, x, y + 5, z, 30, 9, 4, 9, 0.02);
                    w.spawnParticles(ParticleTypes.HAPPY_VILLAGER, x, y + 1, z, 5, 8, 1, 8, 0.0);
                }
                case EARTH -> {
                    w.spawnParticles(Fx.blk(Blocks.DIRT), x, y + 3, z, 25, 9, 3, 9, 0.15);
                    w.spawnParticles(Fx.blk(Blocks.STONE), x, y + 0.5, z, 10, 9, 0.3, 9, 0.1);
                }
                default -> w.spawnParticles(ParticleTypes.ELECTRIC_SPARK, x, y + 2, z, 40, 9, 3, 9, 0.2);
            }
        }
    }

    private static void effects(Domain d, ServerPlayerEntity owner) {
        double r = d.radius;
        Box box = new Box(d.center.x - r, d.center.y - r, d.center.z - r, d.center.x + r, d.center.y + r, d.center.z + r);
        List<LivingEntity> list = d.world.getEntitiesByClass(LivingEntity.class, box,
                e -> e.isAlive() && e.squaredDistanceTo(d.center) <= r * r);
        for (LivingEntity e : list) {
            if (governing(d.world, e.getPos()) != d) continue;
            if (e.getUuid().equals(d.owner)) ownerBuff(d, owner);
            else enemyEffect(d, owner, e);
        }
    }

    private static void ownerBuff(Domain d, ServerPlayerEntity owner) {
        switch (d.element) {
            case TREE -> owner.heal(1.5f); // hoa hồi máu liên tục
            case EARTH -> { // tăng giáp
                owner.addStatusEffect(new StatusEffectInstance(StatusEffects.RESISTANCE, 40, 1, false, false, false));
                owner.addStatusEffect(new StatusEffectInstance(StatusEffects.ABSORPTION, 60, 1, false, false, false));
            }
            default -> { }
        }
    }

    private static void enemyEffect(Domain d, ServerPlayerEntity owner, LivingEntity e) {
        ServerWorld w = d.world;
        switch (d.element) {
            case FIRE -> {
                Magic.hurt(w, owner, e, 2.0f * d.power, Element.FIRE);
                e.setOnFireFor(4);
            }
            case ICE -> {
                Magic.hurt(w, owner, e, 1.2f * d.power, Element.ICE);
                Magic.chill(e, 40, 1);
                if (e instanceof ServerPlayerEntity sp) {
                    Magic.hurt(w, owner, e, 1.0f, Element.ICE); // hít thở đau rát
                    sp.sendMessage(Text.literal("Hơi lạnh khiến bạn hít thở đau rát!").formatted(Formatting.AQUA), true);
                }
            }
            case WATER -> { // mưa: tụt mana liên tục, thi thoảng đi chậm
                if (e instanceof ServerPlayerEntity sp) Magic.drainMana(sp, 6f);
                if (w.getTime() % 50 == 0) e.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 40, 1, false, true));
            }
            case TREE -> e.addStatusEffect(new StatusEffectInstance(StatusEffects.POISON, 60, 0, false, true)); // nhiễm độc
            case EARTH -> Magic.hurt(w, owner, e, 2.5f * d.power, Element.EARTH); // đất bay trúng địch
            case LIGHTNING -> {
                Magic.hurt(w, owner, e, 1.5f * d.power, Element.LIGHTNING);
                Fx.stun(e, 25);
            }
            default -> { }
        }
    }
}
