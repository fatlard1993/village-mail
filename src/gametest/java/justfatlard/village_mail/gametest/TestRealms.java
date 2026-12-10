package justfatlard.village_mail.gametest;

import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.RealmApi;
import net.fabricmc.api.ModInitializer;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.util.Set;

/**
 * A stand-in at init for an arena: a world of the test mod's own, registered with Pandorical as one
 * whose ground is thrown away, which is all village-mail asks to know an arena by.
 */
public final class TestRealms implements ModInitializer {
	public static final ResourceKey<Level> ARENA = ResourceKey.create(Registries.DIMENSION,
		Identifier.fromNamespaceAndPath("village-mail-gametest", "arena_standin"));

	@Override
	public void onInitialize() {
		PandoricalApi.realms().register(RealmApi.Realm.covering(Identifier.fromNamespaceAndPath("village-mail-gametest", "arena"),
			Component.literal("the arena stand-in"), Set.of(ARENA), RealmApi.Trait.EPHEMERAL));
	}
}
