package com.brawler;

public enum Ability {
	//            id                 name               color     cost cooldown(ticks)
	RENEWAL_FLOW("renewal_flow",    "Renewal Flow",    0x55FF77, 40,  200),
	RUSH_STRIKE("rush_strike",      "Rush Strike",     0xFF5555, 20,  80),
	GROUND_BREAKER("ground_breaker","Ground Breaker",  0xFFAA00, 35,  240),
	GALE_FIST("gale_fist",          "Gale Fist",       0x55FFFF, 25,  100),
	REBOUND_GUARD("rebound_guard",  "Rebound Guard",   0xAA66FF, 30,  300),
	SPIRIT_BARRAGE("spirit_barrage","Spirit Barrage",  0xFFE055, 45,  260);

	public final String id;
	public final String displayName;
	public final int color;
	public final int cost;
	public final int cooldownTicks;

	Ability(String id, String displayName, int color, int cost, int cooldownTicks) {
		this.id = id;
		this.displayName = displayName;
		this.color = color;
		this.cost = cost;
		this.cooldownTicks = cooldownTicks;
	}
}
