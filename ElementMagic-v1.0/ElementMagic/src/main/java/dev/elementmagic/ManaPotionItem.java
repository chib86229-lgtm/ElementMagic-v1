package dev.elementmagic;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.TypedActionResult;
import net.minecraft.world.World;

/** Thuốc hồi mana: phổ thông 5% / hiếm 20% / sử thi 40% / huyền thoại 70% / vô địch 90%. */
public class ManaPotionItem extends Item {
    private static final int[] PERCENT = {5, 20, 40, 70, 90};
    private final Rarity tier;

    public ManaPotionItem(Settings settings, Rarity tier) {
        super(settings);
        this.tier = tier;
    }

    @Override
    public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
        ItemStack st = user.getStackInHand(hand);
        if (world.isClient || !(user instanceof ServerPlayerEntity sp)) return TypedActionResult.success(st);

        MagicData d = Magic.get(sp);
        if (d.element() == Element.NONE) {
            sp.sendMessage(Text.literal("Bạn không có ma pháp, uống cũng vô ích.").formatted(Formatting.RED), true);
            return TypedActionResult.fail(st);
        }
        float max = Magic.maxMana(sp, d);
        if (d.mana() >= max) {
            sp.sendMessage(Text.literal("Mana đã đầy!").formatted(Formatting.YELLOW), true);
            return TypedActionResult.fail(st);
        }
        float add = max * PERCENT[tier.ordinal()] / 100f;
        sp.setAttached(Magic.DATA, d.withMana(Math.min(max, d.mana() + add)));
        if (!sp.getAbilities().creativeMode) st.decrement(1);
        world.playSound(null, sp.getX(), sp.getY(), sp.getZ(), SoundEvents.ENTITY_GENERIC_DRINK, SoundCategory.PLAYERS, 1f, 1f);
        sp.sendMessage(Text.literal("+" + (int) add + " mana").formatted(Formatting.AQUA), true);
        return TypedActionResult.success(st);
    }
}
