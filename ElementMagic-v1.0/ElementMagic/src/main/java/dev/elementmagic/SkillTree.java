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

final class SkillTree {
    static boolean cast(ServerPlayerEntity p, MagicData d, int slot) {
        ServerWorld w = p.getServerWorld();
        int lvl = Magic.level(p, d);
        float pw = Magic.power(p, d);
        Vec3d look = p.getRotationVector();

        switch (slot) {
            case 0 -> { // Mũi khoan cây (xuyên qua nhiều kẻ địch)
                if (!Magic.spend(p, 15)) return false;
                Fx.shoot(w, p, p.getEyePos().add(look), look, 2.0, 0.5, 9f * pw, Element.TREE,
                        Fx.blk(Blocks.OAK_LOG), 1, 40, true, null,
                        pos -> Fx.blockBurst(w, pos, Blocks.OAK_LEAVES, 30, 0.6));
                return true;
            }
            case 1 -> { // Lá chắn gỗ + hoa hồi máu; vỡ khi hết giờ hoặc bị đánh liên tục
                if (!Magic.spend(p, 40)) return false;
                final int dur = 200 + lvl * 10;
                final double R = 4;
                Scheduler.add(new Scheduler.Task() {
                    int t = 0;
                    float integrity = 80f * pw;
                    float last = p.getHealth();

                    public boolean tick() {
                        if (p.isRemoved() || !p.isAlive()) return true;
                        Vec3d c = p.getPos();
                        if (t % 2 == 0) {
                            for (int i = 0; i < 20; i++) {
                                double a = i * Math.PI / 10 + t * 0.05;
                                double y = (i % 5) * 0.6;
                                w.spawnParticles(Fx.blk(Blocks.OAK_PLANKS), c.x + Math.cos(a) * R, c.y + y,
                                        c.z + Math.sin(a) * R, 1, 0.05, 0.05, 0.05, 0);
                            }
                            w.spawnParticles(ParticleTypes.HAPPY_VILLAGER, c.x, c.y + 1, c.z, 6, R * 0.5, 0.8, R * 0.5, 0);
                        }
                        // lá chắn hấp thụ sát thương đánh vào chủ nhân
                        float cur = p.getHealth();
                        if (cur < last) {
                            float delta = last - cur;
                            p.setHealth(last);
                            integrity -= delta;
                            if (integrity <= 0) {
                                p.sendMessage(Text.literal("Lá chắn gỗ đã vỡ!").formatted(Formatting.RED), true);
                                return true;
                            }
                        }
                        last = p.getHealth();
                        if (t % 10 == 0) {
                            for (LivingEntity e : Fx.around(w, c, R, null)) {
                                if (e instanceof ServerPlayerEntity) e.heal(2f); // hoa hồi máu cho người trong lá chắn
                            }
                        }
                        return ++t >= dur;
                    }
                });
                return true;
            }
            case 2 -> { // Rễ cây giữ chân và gây ngạt tại điểm chỉ định
                if (!Magic.spend(p, 45)) return false;
                final Vec3d c = Fx.aim(p, 30);
                final float dmg = 3f * pw;
                Scheduler.add(new Scheduler.Task() {
                    int t = 0;

                    public boolean tick() {
                        if (t % 4 == 0) {
                            Fx.blockBurst(w, c.add(0, 0.5, 0), Blocks.MANGROVE_ROOTS, 25, 2.5);
                            w.spawnParticles(Fx.blk(Blocks.OAK_LEAVES), c.x, c.y + 3, c.z, 20, 2.5, 1.5, 2.5, 0.02);
                        }
                        if (t % 10 == 0) {
                            for (LivingEntity e : Fx.around(w, c, 4.5, p)) {
                                Magic.hurt(w, p, e, dmg, Element.TREE);
                                e.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 25, 7, false, true));
                                if (e instanceof ServerPlayerEntity sp) {
                                    sp.sendMessage(Text.literal("Rễ cây siết chặt, bạn bị ngạt!").formatted(Formatting.DARK_GREEN), true);
                                }
                            }
                        }
                        return ++t >= 100;
                    }
                });
                return true;
            }
            case 3 -> { // Vùng hoa: hồi máu bản thân, làm địch nhiễm độc
                return Fx.domain(p, Element.TREE, 50, pw);
            }
            default -> { // Cây cổ thụ: dùng toàn bộ mana, to nhỏ tùy mana, hút máu địch cho bản thân
                MagicData cur = Magic.get(p);
                final float mana = cur.mana();
                if (mana < 80) {
                    Fx.msg(p, "Cần ít nhất 80 mana!");
                    return false;
                }
                p.setAttached(Magic.DATA, cur.withMana(0));
                final Vec3d c = Fx.aim(p, 25);
                final double scale = Math.min(1 + mana / 100.0, 6);
                final double radius = 4 + scale * 3;
                final double height = 10 + scale * 5;
                final int dur = 200 + (int) (mana / 2);
                final float drain = 3f * pw * (float) scale;
                Scheduler.add(new Scheduler.Task() {
                    int t = 0;

                    public boolean tick() {
                        if (p.isRemoved() || !p.isAlive()) return true;
                        if (t % 4 == 0) {
                            for (double y = 0; y <= height; y += 1.0) {
                                w.spawnParticles(Fx.blk(Blocks.OAK_LOG), c.x, c.y + y, c.z, 3, 0.4, 0.3, 0.4, 0);
                            }
                            w.spawnParticles(Fx.blk(Blocks.OAK_LEAVES), c.x, c.y + height, c.z, 80, radius * 0.5, 1.5, radius * 0.5, 0);
                            w.spawnParticles(ParticleTypes.CHERRY_LEAVES, c.x, c.y + height - 1, c.z, 20, radius * 0.5, 1, radius * 0.5, 0.02);
                        }
                        if (t % 10 == 0) {
                            for (LivingEntity e : Fx.cylinder(w, c, radius, 3, height, p)) {
                                Magic.hurt(w, p, e, drain, Element.TREE);
                                p.heal(drain * 0.6f);
                                Fx.line(w, e.getPos().add(0, 1, 0), p.getPos().add(0, 1, 0), ParticleTypes.HAPPY_VILLAGER);
                            }
                        }
                        return ++t >= dur;
                    }
                });
                return true;
            }
        }
    }
}
