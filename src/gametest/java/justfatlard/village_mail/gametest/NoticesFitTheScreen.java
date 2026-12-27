package justfatlard.village_mail.gametest;

import java.util.UUID;

import justfatlard.pandorical.client.hud.HudManager;
import justfatlard.pandorical.client.hud.HudOverlay;
import justfatlard.pandorical.gametest.Smoke;
import justfatlard.village_mail.Main;
import justfatlard.village_mail.api.MailApi;
import justfatlard.village_mail.mail.PlayerMailStorage;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.Hud;
import net.minecraft.network.chat.Component;

/**
 * Word that mail has come fits the narrowest screen the game draws, 320 across, with the longest name
 * a player can have and with a mailbox or without; and the unread badge is as wide as what it says.
 */
public final class NoticesFitTheScreen implements FabricClientGameTest {
	private static final int NARROWEST = 320;

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, Main.MOD_ID, session -> {
			StringBuilder wrong = new StringBuilder();
			for (boolean mailbox : new boolean[] {false, true}) for (String from : new String[] {"WWWWWWWWWWWWWWWW", null}) {
				session.onServer(server -> {
					UUID me = session.player().getUUID();
					if (mailbox) PlayerMailStorage.get(server).registerMailbox(me);
					MailApi.sendMessage(server, me, from, "Come by the mill on Sunday?");
				});
				session.waitTicks(10);
				String said = context.computeOnClient(client -> {
					Component notice = (Component) field(Hud.class, client.gui.hud, "overlayMessageString");
					if (notice == null || !notice.getString().contains("ail")) return "nothing was said of a letter; ";
					int width = client.font.width(notice);
					return width > NARROWEST ? width + " across: " + notice.getString() + "; " : "";
				});
				wrong.append(said);
			}
			context.takeScreenshot("mail-notice");
			String badly = context.computeOnClient(client -> {
				HudOverlay badge = HudManager.getActiveOverlays().get("village-mail:unread_mail");
				if (badge == null) return "no unread badge";
				int says = client.font.width(Component.translatable("village-mail.hud.unread", 9999));
				return badge.getWidth() < says ? "the unread badge is " + badge.getWidth() + " wide and says something up to " + says : "";
			});
			wrong.append(badly);
			if (!wrong.isEmpty()) throw new AssertionError(wrong.toString());
		});
		System.out.println("[village-mail test] PASSED NoticesFitTheScreen");
	}

	private static Object field(Class<?> of, Object from, String name) {
		try {
			var field = of.getDeclaredField(name);
			field.setAccessible(true);
			return field.get(from);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}
}
