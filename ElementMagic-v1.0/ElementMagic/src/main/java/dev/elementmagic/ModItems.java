package dev.elementmagic;

import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.util.Identifier;

public final class ModItems {
    public static final String[] NAMES = {"common", "rare", "epic", "legendary", "supreme"};
    public static final Item[] MANA_POTIONS = new Item[5];

    public static void init() {
        for (int i = 0; i < 5; i++) {
            MANA_POTIONS[i] = Registry.register(Registries.ITEM,
                    Identifier.of(ElementMagic.MOD_ID, "mana_potion_" + NAMES[i]),
                    new ManaPotionItem(new Item.Settings().maxCount(16), Rarity.byIndex(i)));
        }
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.FOOD_AND_DRINK).register(entries -> {
            for (Item it : MANA_POTIONS) entries.add(it);
        });
    }
}
