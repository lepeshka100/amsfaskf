package com.example.spearslot;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.commands.Commands;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;

import java.util.*;

public class SpearSlotMod implements ModInitializer {
    public static final String MOD_ID = "spearslot";

    private static final Map<UUID, Integer> SLOTS = new HashMap<>();
    private static final Map<UUID, List<Applied>> APPLIED = new HashMap<>();
    private static final Map<UUID, ItemStack> LAST_STACK = new HashMap<>();
    private static final Map<UUID, Integer> LAST_SLOT = new HashMap<>();

    private record Applied(Holder<Attribute> attr, Identifier id) {}

    @Override
    public void onInitialize() {
        CommandRegistrationCallback.EVENT.register((dispatcher, ctx, env) ->
            dispatcher.register(Commands.literal("spearslot")
                .then(Commands.argument("slot", IntegerArgumentType.integer(0, 40))
                    .executes(c -> {
                        ServerPlayer p = c.getSource().getPlayerOrException();
                        int slot = IntegerArgumentType.getInteger(c, "slot");
                        SLOTS.put(p.getUUID(), slot);
                        clear(p);
                        c.getSource().sendSuccess(() -> Component.literal("Слот копья: " + slot), false);
                        return 1;
                    }))));

        ServerTickEvents.END_SERVER_TICK.register(server -> {
            for (ServerPlayer p : server.getPlayerList().getPlayers()) update(p);
        });

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            clear(handler.getPlayer());
            SLOTS.remove(handler.getPlayer().getUUID());
        });
    }

    private static void update(ServerPlayer p) {
        UUID id = p.getUUID();
        int slot = SLOTS.getOrDefault(id, 40);
        ItemStack stack = p.getInventory().getItem(slot);

        if (slot == p.getInventory().getSelectedSlot()) {
            clear(p);
            return;
        }

        ItemStack last = LAST_STACK.get(id);
        if (last != null && LAST_SLOT.getOrDefault(id, -1) == slot && ItemStack.matches(last, stack)) {
            return;
        }
        clear(p);
        LAST_STACK.put(id, stack.copy());
        LAST_SLOT.put(id, slot);

        ItemAttributeModifiers mods = stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY);
        List<Applied> list = new ArrayList<>();
        for (ItemAttributeModifiers.Entry e : mods.modifiers()) {
            if (e.slot() != EquipmentSlotGroup.MAINHAND && e.slot() != EquipmentSlotGroup.ANY) continue;
            AttributeInstance inst = p.getAttribute(e.attribute());
            if (inst == null) continue;
            Identifier newId = Identifier.fromNamespaceAndPath(MOD_ID,
                e.modifier().id().getNamespace() + "_" + e.modifier().id().getPath());
            inst.addOrReplacePermanentModifier(new AttributeModifier(newId, e.modifier().amount(), e.modifier().operation()));
            list.add(new Applied(e.attribute(), newId));
        }
        APPLIED.put(id, list);
    }

    private static void clear(ServerPlayer p) {
        List<Applied> old = APPLIED.remove(p.getUUID());
        LAST_STACK.remove(p.getUUID());
        LAST_SLOT.remove(p.getUUID());
        if (old == null) return;
        for (Applied a : old) {
            AttributeInstance inst = p.getAttribute(a.attr());
            if (inst != null) inst.removeModifier(a.id());
        }
    }
}
