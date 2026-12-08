package justfatlard.village_mail.gametest;

import justfatlard.pandorical.gametest.CreativePlacing;
import justfatlard.pandorical.gametest.Smoke;
import justfatlard.village_mail.Main;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Items;

/**
 * The mailbox and the public mailbox sit in Functional Blocks straight after the ender chest, not
 * in a tab of their own.
 */
public final class CreativeTabPlacing implements FabricClientGameTest {
	private static final String MOD_ID = "village-mail";

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, MOD_ID, session -> {
			CreativePlacing.check(session, MOD_ID)
				.after(CreativeModeTabs.FUNCTIONAL_BLOCKS, Items.ENDER_CHEST, Main.MAILBOX_ITEM, Main.PUBLIC_MAILBOX_ITEM)
				.verify();
		});
		System.out.println("[village-mail test] PASSED CreativeTabPlacing");
	}
}
