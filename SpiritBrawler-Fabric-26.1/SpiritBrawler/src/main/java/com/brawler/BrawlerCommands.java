package com.brawler;

import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

public final class BrawlerCommands {
	private BrawlerCommands() {
	}

	public static void init() {
		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
				dispatcher.register(Commands.literal("brawler")
						.then(Commands.literal("kit").executes(ctx -> {
							ServerPlayer player = ctx.getSource().getPlayerOrException();
							for (Ability a : Ability.values()) {
								player.getInventory().add(new ItemStack(ModItems.ITEMS.get(a)));
							}
							ctx.getSource().sendSuccess(() -> Component.literal("Brawler kit given."), false);
							return 1;
						}))
						.then(Commands.literal("refill").executes(ctx -> {
							ServerPlayer player = ctx.getSource().getPlayerOrException();
							Abilities.refill(player);
							ctx.getSource().sendSuccess(() -> Component.literal("Spirit and cooldowns restored."), false);
							return 1;
						}))));
	}
}
