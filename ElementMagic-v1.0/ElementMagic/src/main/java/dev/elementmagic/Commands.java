package dev.elementmagic;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.command.CommandRegistryAccess;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

/**
 * Lệnh test (ai cũng dùng được):
 *   /magic info
 *   /magic reroll
 *   /magic set <none|fire|ice|water|tree|earth|lightning> [1-5]
 *   /magic mana   (đầy mana)
 */
public final class Commands {
    public static void register(CommandDispatcher<ServerCommandSource> dispatcher, CommandRegistryAccess access,
                                CommandManager.RegistrationEnvironment env) {
        dispatcher.register(CommandManager.literal("magic")
                .then(CommandManager.literal("info").executes(ctx -> {
                    ServerPlayerEntity p = ctx.getSource().getPlayerOrThrow();
                    MagicData d = Magic.get(p);
                    String s = d.element() == Element.NONE ? "Vô ma pháp"
                            : d.element().viName + " | " + d.rarity().viName + " | Lv " + Magic.level(p, d)
                            + " | Mana " + (int) d.mana() + "/" + (int) Magic.maxMana(p, d);
                    ctx.getSource().sendFeedback(() -> Text.literal(s).formatted(Formatting.YELLOW), false);
                    return 1;
                }))
                .then(CommandManager.literal("reroll").executes(ctx -> {
                    ServerPlayerEntity p = ctx.getSource().getPlayerOrThrow();
                    Magic.set(p, Magic.roll(p.getRandom()));
                    Magic.onJoin(p);
                    return 1;
                }))
                .then(CommandManager.literal("mana").executes(ctx -> {
                    ServerPlayerEntity p = ctx.getSource().getPlayerOrThrow();
                    MagicData d = Magic.get(p);
                    p.setAttached(Magic.DATA, d.withMana(Magic.maxMana(p, d)));
                    return 1;
                }))
                .then(CommandManager.literal("set")
                        .then(CommandManager.argument("element", StringArgumentType.word())
                                .executes(ctx -> setCmd(ctx, 0))
                                .then(CommandManager.argument("rarity", IntegerArgumentType.integer(1, 5))
                                        .executes(ctx -> setCmd(ctx, IntegerArgumentType.getInteger(ctx, "rarity")))))));
    }

    private static int setCmd(CommandContext<ServerCommandSource> ctx, int rarity) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayerEntity p = ctx.getSource().getPlayerOrThrow();
        Element e = Element.byName(StringArgumentType.getString(ctx, "element"));
        Rarity r = rarity == 0 ? Magic.tierOf(e) : Rarity.byIndex(rarity - 1);
        MagicData nd = new MagicData(e, r, 0f);
        nd = nd.withMana(Magic.maxMana(p, nd));
        Magic.set(p, nd);
        Magic.onJoin(p);
        return 1;
    }
}
