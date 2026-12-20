package dev.elementmagic;

import net.minecraft.server.network.ServerPlayerEntity;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class Skills {
    // Hồi chiêu (tick) cho chiêu 1..6
    private static int[] cooldowns(Element e) {
        return switch (e) {
            case FIRE -> new int[]{10, 40, 100, 800, 1200, 0};
            case ICE -> new int[]{10, 40, 160, 800, 1000, 0};
            case WATER -> new int[]{10, 200, 40, 800, 1000, 0};
            case TREE -> new int[]{20, 250, 200, 800, 1200, 0};
            case EARTH -> new int[]{20, 100, 120, 800, 600, 0};
            case LIGHTNING -> new int[]{20, 60, 600, 800, 1000, 80};
            default -> new int[]{0, 0, 0, 0, 0, 0};
        };
    }

    private static final Map<UUID, long[]> COOLDOWN = new HashMap<>();

    public static void cast(ServerPlayerEntity p, int slot) {
        if (slot < 0 || slot > 5 || !p.isAlive()) return;
        MagicData d = Magic.get(p);
        Element el = d.element();
        if (el == Element.NONE) {
            Fx.msg(p, "Bạn không có ma pháp!");
            return;
        }
        if (slot == 5 && el != Element.LIGHTNING) {
            Fx.msg(p, "Hệ này chỉ có 5 chiêu.");
            return;
        }
        // Lôi chiêu 3: bấm lại để bắn từng quả cầu (không tính hồi chiêu)
        if (el == Element.LIGHTNING && slot == 2 && SkillLightning.hasOrbs(p)) {
            SkillLightning.fireOrb(p);
            return;
        }
        long now = p.getServer().getTicks();
        long[] cd = COOLDOWN.computeIfAbsent(p.getUuid(), k -> new long[6]);
        if (now < cd[slot]) {
            Fx.msg(p, "Đang hồi chiêu: " + ((cd[slot] - now + 19) / 20) + "s");
            return;
        }
        boolean ok = switch (el) {
            case FIRE -> SkillFire.cast(p, d, slot);
            case ICE -> SkillIce.cast(p, d, slot);
            case WATER -> SkillWater.cast(p, d, slot);
            case TREE -> SkillTree.cast(p, d, slot);
            case EARTH -> SkillEarth.cast(p, d, slot);
            case LIGHTNING -> SkillLightning.cast(p, d, slot);
            default -> false;
        };
        if (ok) cd[slot] = now + cooldowns(el)[slot];
    }
}
