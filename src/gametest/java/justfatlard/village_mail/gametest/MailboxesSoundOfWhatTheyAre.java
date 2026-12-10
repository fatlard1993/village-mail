package justfatlard.village_mail.gametest;

import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.gametest.Smoke;
import justfatlard.village_mail.Main;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.sounds.BlockSoundSets;

/**
 * The wooden mailbox sounds of wood and the iron public mailbox of iron, both to the player at
 * them and to everyone else. Both once took the stone a bare block defaults to.
 */
public final class MailboxesSoundOfWhatTheyAre implements FabricClientGameTest {

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;

		check(Main.MAILBOX_BLOCK.defaultBlockState().getSounds().orElse(null) == BlockSoundSets.WOOD,
			"the mailbox sounds " + Main.MAILBOX_BLOCK.defaultBlockState().getSounds() + ", not of wood");
		check(Main.PUBLIC_MAILBOX_BLOCK.defaultBlockState().getSounds().orElse(null) == BlockSoundSets.IRON,
			"the public mailbox sounds " + Main.PUBLIC_MAILBOX_BLOCK.defaultBlockState().getSounds() + ", not of iron");

		// A Pandorical client plays its own steps and breaks from the stand-in, built from the base.
		for (Block real : new Block[] {Main.MAILBOX_BLOCK, Main.PUBLIC_MAILBOX_BLOCK}) {
			String id = BuiltInRegistries.BLOCK.getKey(real).toString();
			var registered = PandoricalApi.contentRegistry().getBlocks().get(id);
			check(registered != null, id + " is not registered with Pandorical");
			Block base = BuiltInRegistries.BLOCK.getValue(Identifier.parse(registered.registration().getBaseBlockId()));
			check(base.defaultBlockState().getSounds().equals(real.defaultBlockState().getSounds()),
				id + " stands in as " + base + ", which sounds unlike it");
		}
		System.out.println("[village-mail test] PASSED MailboxesSoundOfWhatTheyAre");
	}

	private static void check(boolean ok, String complaint) {
		if (!ok) throw new AssertionError(complaint);
	}
}
