package dev.elementmagic;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.attribute.EntityAttributeInstance;
import net.minecraft.entity.attribute.EntityAttributeModifier;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.network.packet.s2c.play.EntityVelocityUpdateS2CPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;

public final class Magic {
    public static final AttachmentType<MagicData> DATA = AttachmentRegistry.<MagicData>builder()
            .persistent(MagicData.CODEC)
            .copyOnDeath()
            .buildAndRegister(Identifier.of(ElementMagic.MOD_ID, "magic"));

    private static final Identifier HEALTH_ID = Identifier.of(ElementMagic.MOD_ID, "level_health");
    private static final Element[] PLAYABLE = {Element.FIRE, Element.ICE, Element.WATER,
            Element.TREE, Element.EARTH, Element.LIGHTNING};

    public static void init() {
    }

    // ---------- Roll ----------
    /** Cấp (độ hiếm) tự nhiên của từng hệ theo file thiết kế. */
    public static Rarity tierOf(Element e) {
        return switch (e) {
            case EARTH -> Rarity.COMMON;
            case FIRE, TREE -> Rarity.RARE;
            case ICE, WATER -> Rarity.EPIC;
            case LIGHTNING -> Rarity.LEGENDARY;
            default -> Rarity.COMMON;
        };
    }

    /** 20% vô ma pháp; 80% còn lại random độ hiếm, độ hiếm quyết định hệ. */
    public static MagicData roll(Random r) {
        if (r.nextFloat() < 0.20f) return new MagicData(Element.NONE, Rarity.COMMON, 0f);
        Rarity ra = Rarity.roll(r);
        Element e = switch (ra) {
            case COMMON -> Element.EARTH;
            case RARE -> r.nextBoolean() ? Element.FIRE : Element.TREE;
            case EPIC -> r.nextBoolean() ? Element.ICE : Element.WATER;
            case LEGENDARY -> Element.LIGHTNING;
            case SUPREME -> PLAYABLE[r.nextInt(PLAYABLE.length)]; // vô địch: hệ bất kỳ
        };
        return new MagicData(e, ra, ra.maxMana);
    }

    public static MagicData get(ServerPlayerEntity p) {
        MagicData d = p.getAttached(DATA);
        if (d == null) {
            d = roll(p.getRandom());
            p.setAttached(DATA, d);
        }
        return d;
    }

    public static void set(ServerPlayerEntity p, MagicData d) {
        p.setAttached(DATA, d);
        passives(p);
    }

    /** Mỗi 5 cấp kinh nghiệm = 1 lv. */
    public static int level(ServerPlayerEntity p, MagicData d) {
        return 1 + p.experienceLevel / 5;
    }

    public static float maxMana(ServerPlayerEntity p, MagicData d) {
        return d.rarity().maxMana + 20f * (level(p, d) - 1);
    }

    public static float power(ServerPlayerEntity p, MagicData d) {
        float pw = d.rarity().mult * (1f + 0.1f * level(p, d));
        Domains.Domain g = Domains.governing(p.getServerWorld(), p.getPos());
        if (g != null && g.element == Element.WATER && !g.owner.equals(p.getUuid())) pw *= 0.7f; // mưa làm yếu đối phương
        return pw;
    }

    public static boolean spend(ServerPlayerEntity p, float cost) {
        MagicData d = get(p);
        if (d.mana() < cost) {
            p.sendMessage(Text.literal("Không đủ mana! Cần " + (int) cost + ", còn " + (int) d.mana())
                    .formatted(Formatting.RED), true);
            return false;
        }
        p.setAttached(DATA, d.withMana(d.mana() - cost));
        return true;
    }

    public static void drainMana(ServerPlayerEntity p, float amount) {
        MagicData d = get(p);
        if (d.element() == Element.NONE) return;
        p.setAttached(DATA, d.withMana(Math.max(0f, d.mana() - amount)));
    }

    // ---------- Sự kiện ----------
    public static void onJoin(ServerPlayerEntity p) {
        MagicData d = get(p);
        passives(p);
        if (d.element() == Element.NONE) {
            p.sendMessage(Text.literal("Bạn sinh ra không có ma pháp.").formatted(Formatting.GRAY));
        } else {
            p.sendMessage(Text.literal("Bạn sở hữu ma pháp: " + d.element().viName + " - ")
                    .formatted(Formatting.YELLOW)
                    .append(Text.literal(d.rarity().viName).formatted(d.rarity().color, Formatting.BOLD)));
            String keys = d.element() == Element.LIGHTNING ? "Z X C V B N = chiêu 1-6" : "Z X C V B = chiêu 1-5";
            p.sendMessage(Text.literal("Phím " + keys + ". Gõ /magic info để xem.").formatted(Formatting.GRAY));
        }
    }

    public static void passives(ServerPlayerEntity p) {
        Element e = get(p).element();
        EntityAttributeInstance kb = p.getAttributeInstance(EntityAttributes.GENERIC_KNOCKBACK_RESISTANCE);
        if (kb != null) {
            if (e == Element.ICE) kb.setBaseValue(1.0);
            else if (kb.getBaseValue() == 1.0) kb.setBaseValue(0.0);
        }
        if (e == Element.FIRE) {
            p.addStatusEffect(new StatusEffectInstance(StatusEffects.FIRE_RESISTANCE, 100, 0, true, false, false));
            p.extinguish();
        }
    }

    /** Tăng máu theo lv: +1 tim (2 máu) mỗi lv. */
    private static void updateHealth(ServerPlayerEntity p, int lvl) {
        EntityAttributeInstance inst = p.getAttributeInstance(EntityAttributes.GENERIC_MAX_HEALTH);
        if (inst == null) return;
        double bonus = (lvl - 1) * 2.0;
        EntityAttributeModifier cur = inst.getModifier(HEALTH_ID);
        if (cur != null && cur.value() == bonus) return;
        if (cur == null && bonus == 0) return;
        inst.removeModifier(HEALTH_ID);
        if (bonus > 0) {
            inst.addPersistentModifier(new EntityAttributeModifier(HEALTH_ID, bonus, EntityAttributeModifier.Operation.ADD_VALUE));
        }
    }

    public static void tickPlayers(MinecraftServer server) {
        if (server.getTicks() % 20 != 0) return;
        for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
            MagicData d = get(p);
            if (d.element() == Element.NONE) continue;
            int lvl = level(p, d);
            updateHealth(p, lvl);
            float max = maxMana(p, d);
            float mana = Math.min(max, d.mana() + d.rarity().regen);
            if (mana != d.mana()) {
                p.setAttached(DATA, d.withMana(mana));
                p.sendMessage(Text.literal("Lv " + lvl + "  Mana: " + (int) mana + "/" + (int) max)
                        .formatted(Formatting.AQUA), true);
            }
            passives(p);
        }
    }

    // ---------- Hệ của sinh vật ----------
    public static Element elementOf(LivingEntity e) {
        if (e instanceof ServerPlayerEntity sp) return get(sp).element();
        EntityType<?> t = e.getType();
        if (t == EntityType.BLAZE || t == EntityType.MAGMA_CUBE || t == EntityType.GHAST || t == EntityType.STRIDER)
            return Element.FIRE;
        if (t == EntityType.SNOW_GOLEM || t == EntityType.STRAY || t == EntityType.POLAR_BEAR)
            return Element.ICE;
        if (t == EntityType.SQUID || t == EntityType.GLOW_SQUID || t == EntityType.GUARDIAN
                || t == EntityType.ELDER_GUARDIAN || t == EntityType.DROWNED || t == EntityType.TURTLE
                || t == EntityType.DOLPHIN || t == EntityType.COD || t == EntityType.SALMON
                || t == EntityType.PUFFERFISH || t == EntityType.TROPICAL_FISH || t == EntityType.AXOLOTL)
            return Element.WATER;
        if (t == EntityType.IRON_GOLEM) return Element.EARTH;
        if (t == EntityType.BEE) return Element.TREE;
        return Element.NONE;
    }

    // ---------- Gây sát thương / hiệu ứng ----------
    public static void hurt(ServerWorld w, ServerPlayerEntity src, LivingEntity t, float base, Element el) {
        float dmg = base * el.multiplier(elementOf(t));
        t.timeUntilRegen = 0;
        t.damage(w.getDamageSources().indirectMagic(src, src), dmg);
    }

    public static void chill(LivingEntity e, int ticks, int amp) {
        e.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, ticks, amp, false, true));
        e.setFrozenTicks(Math.max(e.getFrozenTicks(), 140));
    }

    public static void push(LivingEntity e, Vec3d v) {
        e.setVelocity(v);
        e.velocityModified = true;
        if (e instanceof ServerPlayerEntity sp) {
            sp.networkHandler.sendPacket(new EntityVelocityUpdateS2CPacket(sp));
        }
    }
}
