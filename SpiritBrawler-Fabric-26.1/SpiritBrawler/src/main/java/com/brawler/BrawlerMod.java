package com.brawler;

import net.fabricmc.api.ModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class BrawlerMod implements ModInitializer {
	public static final String MOD_ID = "brawler";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {
		ModItems.init();
		Abilities.init();
		BrawlerCommands.init();
		LOGGER.info("Spirit Brawler loaded");
	}
}
