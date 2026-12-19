package com.brawler;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;

public class AbilityItem extends Item {
	private final Ability ability;

	public AbilityItem(Item.Properties properties, Ability ability) {
		super(properties);
		this.ability = ability;
	}

	public Ability ability() {
		return ability;
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		if (level instanceof ServerLevel serverLevel && player instanceof ServerPlayer serverPlayer) {
			Abilities.tryCast(serverLevel, serverPlayer, ability);
		}
		return InteractionResult.SUCCESS;
	}
}
