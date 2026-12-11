package justfatlard.village_mail.gametest;

import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.RealmApi;
import net.fabricmc.api.ModInitializer;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.util.EnumSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Stand-ins at init. An arena: a world of the test mod's own, registered with Pandorical as one
 * whose ground is thrown away, which is all village-mail asks to know an arena by. A sealed world:
 * the overworld itself, for as long as {@link #SEALED} says, the way spawn-lock's lobby is one. And
 * a gate and a loan, switched the same way, the way spawn-lock holds a player and a lesson lends one
 * a pack.
 */
public final class TestRealms implements ModInitializer {
	public static final ResourceKey<Level> ARENA = ResourceKey.create(Registries.DIMENSION,
		Identifier.fromNamespaceAndPath("village-mail-gametest", "arena_standin"));

	/** The overworld is sealed while this is set. */
	public static final AtomicBoolean SEALED = new AtomicBoolean();
	/** Every player is held at the gate while this is set. */
	public static final AtomicBoolean HELD = new AtomicBoolean();
	/** Every player's pack is on loan while this is set. */
	public static final AtomicBoolean LENT = new AtomicBoolean();

	@Override
	public void onInitialize() {
		PandoricalApi.realms().register(RealmApi.Realm.covering(Identifier.fromNamespaceAndPath("village-mail-gametest", "arena"),
			Component.literal("the arena stand-in"), Set.of(ARENA), RealmApi.Trait.EPHEMERAL));
		PandoricalApi.realms().register(new RealmApi.Realm(Identifier.fromNamespaceAndPath("village-mail-gametest", "sealed"),
			Component.literal("the sealed stand-in"), dimension -> SEALED.get() && dimension == Level.OVERWORLD,
			EnumSet.of(RealmApi.Trait.SEALED)));
		PandoricalApi.heldWhile(player -> HELD.get());
		PandoricalApi.loans().register(player -> LENT.get() ? Component.literal("playing a test game") : null);
	}
}
