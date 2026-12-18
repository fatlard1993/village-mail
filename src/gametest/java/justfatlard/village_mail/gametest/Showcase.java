package justfatlard.village_mail.gametest;

import java.util.UUID;

import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.gametest.Pictures;
import justfatlard.village_mail.api.MailApi;
import justfatlard.village_mail.mail.MailMessage;
import justfatlard.village_mail.mail.MessageButton;
import justfatlard.village_mail.mail.PlayerMailStorage;
import justfatlard.village_mail.pandorical.MailScreens;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * The picture for the readme and the mod page: a mailbox on a morning's post, a letter from a
 * friend, a gift from the Mail Person, the village's news and an obituary, with the friend's letter
 * opened on what came tucked in it.
 */
public final class Showcase implements FabricClientGameTest {
	private static final long SEED = 20261005L;

	@Override
	public void runTest(ClientGameTestContext context) {
		// Only a picture comes of this, so without -Ppictures its world is not built at all.
		if (!Pictures.wanted()) return;
		try (TestSingleplayerContext world = Pictures.world(context, SEED)) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			server.waitFor(s -> PandoricalApi.isContentReady(connection.getServerPlayer()));
			Pictures.stage(context, server, Pictures.MORNING);

			server.runOnServer(s -> {
				UUID me = connection.getServerPlayer().getUUID();
				// A player with no mailbox has their post held for them; this one has bought one.
				PlayerMailStorage.get(s).registerMailbox(me);
				MailApi.sendMessage(s, new MailMessage.Builder()
					.sender(null, "The Village")
					.recipient(me)
					.type(MailMessage.MessageType.VILLAGER)
					.body("Farmer Hollis died in the night, by the well. He kept the wheat fields east of the bell, and always had bread for whoever passed.")
					.build());
				MailApi.sendMessage(s, me, "The Village", "Rain is coming by evening. The smith is back at work, and the bridge over the river is mended.");
				MailApi.sendMessageWithItems(s, me, "Mail Person", "For our best customer. Thank you for keeping the post busy!", new ItemStack(Items.CAKE));
				// A letter from a player, as the compose screen sends one.
				MailApi.sendMessage(s, new MailMessage.Builder()
					.sender(UUID.nameUUIDFromBytes("Ann".getBytes()), "Ann")
					.recipient(me)
					.type(MailMessage.MessageType.PLAYER)
					.body("Found these by the river and thought of you. Come by the mill on Sunday?")
					.attachment(new ItemStack(Items.DIAMOND, 3))
					.button(MessageButton.reply())
					.button(MessageButton.forward())
					.button(MessageButton.collectItems())
					.build());
			});
			context.waitTicks(5);
			server.runOnServer(s -> MailScreens.openMailbox(connection.getServerPlayer(), connection.getServerPlayer().getName().getString()));
			context.waitFor(client -> client.gui.screen() != null);
			context.waitTicks(10);

			// The newest letter opened, as a click on it in the list does.
			server.runOnServer(s -> {
				try {
					var open = MailScreens.class.getDeclaredMethod("openSlot", net.minecraft.server.level.ServerPlayer.class, int.class);
					open.setAccessible(true);
					open.invoke(null, connection.getServerPlayer(), 0);
				} catch (ReflectiveOperationException e) {
					throw new AssertionError("could not open the first letter", e);
				}
			});
			context.waitTicks(20);
			Pictures.shootScreen(context, connection, "letter");
		}
	}
}
