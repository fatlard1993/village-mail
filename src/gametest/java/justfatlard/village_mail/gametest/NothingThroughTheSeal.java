package justfatlard.village_mail.gametest;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import justfatlard.pandorical.gametest.Smoke;
import justfatlard.village_mail.api.MailApi;
import justfatlard.village_mail.mail.MailMessage;
import justfatlard.village_mail.mail.PlayerMailStorage;
import justfatlard.village_mail.pandorical.MailScreens;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Nothing is posted to or from a sealed world or somebody held at the gate, and nothing of a pack on
 * loan is posted or collected into: a letter sent to them waits at the post, and comes into their
 * hands once they are free. See {@link TestRealms} for the stand-ins.
 */
public final class NothingThroughTheSeal implements FabricClientGameTest {
	/** Longer than the post's send cooldown, so each letter below is judged on its own. */
	private static final int COOLDOWN_TICKS = 25;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			server.runCommand("gamemode survival @a");

			// Somebody to write to: a neighbour with a mailbox, who need not be online.
			UUID neighbour = UUID.randomUUID();
			server.runOnServer(s -> {
				ServerPlayer player = connection.getServerPlayer();
				PlayerMailStorage storage = PlayerMailStorage.get(s);
				storage.registerMailbox(player.getUUID(), "minecraft:overworld", player.blockPosition().east(2));
				storage.registerMailbox(neighbour, "minecraft:overworld", player.blockPosition().west(40));
				player.getInventory().clearContent();
			});

			try {
				for (AtomicBoolean closer : new AtomicBoolean[] {TestRealms.SEALED, TestRealms.HELD}) {
					String where = closer == TestRealms.SEALED ? "a sealed world" : "the gate";
					closer.set(true);
					UUID parcel = server.computeOnServer(s -> MailApi.sendMessageWithItems(s,
						connection.getServerPlayer().getUUID(), "Tester", "A parcel", new ItemStack(Items.EMERALD, 3)));
					server.runOnServer(s -> {
						ServerPlayer player = connection.getServerPlayer();
						check(!MailScreens.trySendMail(player, neighbour, "From " + where, ItemStack.EMPTY),
							"a letter was posted from " + where);
						MailMessage letter = PlayerMailStorage.get(s).getMessage(player.getUUID(), parcel).orElseThrow();
						MailScreens.collect(player, letter);
						check(!letter.isItemsCollected() && player.getInventory().countItem(Items.EMERALD) == 0,
							"a parcel's things were collected at " + where);
					});
					context.waitTicks(COOLDOWN_TICKS);
					closer.set(false);

					// Free again: the parcel waited at the post, and the post reaches them.
					server.runOnServer(s -> {
						ServerPlayer player = connection.getServerPlayer();
						MailMessage letter = PlayerMailStorage.get(s).getMessage(player.getUUID(), parcel).orElseThrow();
						MailScreens.collect(player, letter);
						check(letter.isItemsCollected() && player.getInventory().countItem(Items.EMERALD) == 3,
							"a parcel that waited out " + where + " could not be collected after");
						player.getInventory().clearContent();
						check(MailScreens.trySendMail(player, neighbour, "Out from " + where, ItemStack.EMPTY),
							"a letter could not be posted once free of " + where);
					});
					context.waitTicks(COOLDOWN_TICKS);
				}

				// On loan: a plain letter goes, a thing does not, and nothing is collected into the pack.
				TestRealms.LENT.set(true);
				UUID loanParcel = server.computeOnServer(s -> MailApi.sendMessageWithItems(s,
					connection.getServerPlayer().getUUID(), "Tester", "Another parcel", new ItemStack(Items.GOLD_INGOT, 2)));
				server.runOnServer(s -> {
					ServerPlayer player = connection.getServerPlayer();
					check(!MailScreens.trySendMail(player, neighbour, "Borrowed", new ItemStack(Items.DIAMOND)),
						"a thing from a pack on loan was posted");
					MailMessage letter = PlayerMailStorage.get(s).getMessage(player.getUUID(), loanParcel).orElseThrow();
					MailScreens.collect(player, letter);
					check(!letter.isItemsCollected() && player.getInventory().countItem(Items.GOLD_INGOT) == 0,
						"a parcel was collected into a pack on loan");
				});
				context.waitTicks(COOLDOWN_TICKS);
				server.runOnServer(s -> check(MailScreens.trySendMail(connection.getServerPlayer(), neighbour, "Just words", ItemStack.EMPTY),
					"a letter with nothing in it was refused while on loan"));
				TestRealms.LENT.set(false);
				server.runOnServer(s -> {
					ServerPlayer player = connection.getServerPlayer();
					MailMessage letter = PlayerMailStorage.get(s).getMessage(player.getUUID(), loanParcel).orElseThrow();
					MailScreens.collect(player, letter);
					check(letter.isItemsCollected() && player.getInventory().countItem(Items.GOLD_INGOT) == 2,
						"a parcel could not be collected once the loan was over");
				});
			} finally {
				TestRealms.SEALED.set(false);
				TestRealms.HELD.set(false);
				TestRealms.LENT.set(false);
			}
		}
	}

	private static void check(boolean ok, String what) {
		if (!ok) throw new AssertionError(what);
	}
}
