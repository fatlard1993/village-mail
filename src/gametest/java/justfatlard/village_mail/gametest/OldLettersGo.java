package justfatlard.village_mail.gametest;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.gametest.Smoke;
import justfatlard.pandorical.protocol.ScreenActionC2S;
import justfatlard.pandorical.settings.ServerSettings;
import justfatlard.village_mail.Main;
import justfatlard.village_mail.mail.MailMessage;
import justfatlard.village_mail.mail.PlayerMailStorage;
import justfatlard.village_mail.pandorical.MailScreens;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Letters past the days an op has set are thrown away, held at the post or not, and those with an
 * item still in them never; and a player can mark theirs read and clear them, on a second press.
 */
public final class OldLettersGo implements FabricClientGameTest {
	private static final long DAY = 24L * 60 * 60 * 1000;

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, Main.MOD_ID, session -> {
			UUID away = UUID.randomUUID();
			session.onServer(server -> {
				PlayerMailStorage post = PlayerMailStorage.get(server);
				UUID me = session.player().getUUID();
				post.registerMailbox(me);
				for (UUID to : new UUID[] {me, away}) {
					post.addMessage(to, letter(to, "old", 31, null));
					post.addMessage(to, letter(to, "old gift", 31, new ItemStack(Items.DIAMOND)));
					post.addMessage(to, letter(to, "newer", 29, null));
				}
				ServerSettings.get(server).put(Main.MOD_ID + ":letterDays", "0");
				post.clearOld();
				check(post.getMessageCount(me) == 3 && post.getPendingCount(away) == 3, "letters were cleared though an op keeps them for good");
				ServerSettings.get(server).put(Main.MOD_ID + ":letterDays", "30");
				post.clearOld();
				check(bodies(post, me).equals(List.of("newer", "old gift")), "left in the mailbox: " + bodies(post, me));
				post.collectPending(away);
				check(bodies(post, away).equals(List.of("newer", "old gift")), "left at the post: " + bodies(post, away));

				MailScreens.openMailbox(session.player(), "Me");
				press(session.player(), "tidy_btn");
				check(post.getUnreadCount(me) == 0 && post.getMessageCount(me) == 2, "Mark all read left " + post.getUnreadCount(me) + " unread");
				press(session.player(), "tab_read");
				press(session.player(), "tidy_btn");
				press(session.player(), "tidy_btn");
				check(post.getMessageCount(me) == 2, "a double-click cleared the letters");
			});
			session.waitTicks(12);
			context.takeScreenshot("mailbox-clear-sure");
			session.onServer(server -> {
				PlayerMailStorage post = PlayerMailStorage.get(server);
				press(session.player(), "tidy_btn");
				check(bodies(post, session.player().getUUID()).equals(List.of("old gift")), "clearing left " + bodies(post, session.player().getUUID()));
			});
			session.waitTicks(10);
			context.takeScreenshot("mailbox-cleared");
		});
		System.out.println("[village-mail test] PASSED OldLettersGo");
	}

	private static MailMessage letter(UUID to, String body, int days, ItemStack in) {
		MailMessage.Builder letter = new MailMessage.Builder().sender(null, "Ann").recipient(to).body(body)
			.type(MailMessage.MessageType.PLAYER).timestamp(System.currentTimeMillis() - days * DAY);
		return (in == null ? letter : letter.attachment(in)).build();
	}

	private static List<String> bodies(PlayerMailStorage post, UUID of) {
		return Stream.concat(post.getUnreadMessages(of).stream(), post.getReadMessages(of).stream()).map(MailMessage::getBody).sorted().toList();
	}

	private static void press(ServerPlayer player, String button) {
		PandoricalApi.screensImpl().handleAction(player, new ScreenActionC2S(PandoricalApi.getOpenScreenId(player.getUUID()), button, "click", Map.of()));
	}

	private static void check(boolean ok, String complaint) {
		if (!ok) throw new AssertionError(complaint);
	}
}
