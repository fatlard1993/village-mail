package justfatlard.village_mail.gametest;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import justfatlard.pandorical.gametest.Smoke;
import justfatlard.village_builder.village.GiftWorth;
import justfatlard.village_builder.village.VillageData;
import justfatlard.village_mail.Main;
import justfatlard.village_mail.mail.MailMessage;
import justfatlard.village_mail.mail.PlayerMailStorage;
import justfatlard.village_mail.mail.VillageGifts;
import justfatlard.village_mail.mail.VillageParcels;
import justfatlard.village_mail.pandorical.MailScreens;
import justfatlard.village_quests.VillageQuests;
import justfatlard.village_quests.api.VillageQuestsAPI;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.Blocks;

/**
 * A gift sent from one village's mailbox to another reaches it with nobody there to load it, though
 * the server restarts on the way, and earns its standing there. Only villages the player knows are
 * offered, and none from an arena.
 */
public final class GiftsReachFarVillages implements FabricClientGameTest {
	private static final int FAR = 480;

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, Main.MOD_ID, session -> {
			BlockPos[] mailbox = new BlockPos[1];
			BlockPos[] far = new BlockPos[1];
			UUID[] village = new UUID[1];
			session.onServer(server -> {
				ServerLevel level = server.overworld();
				mailbox[0] = session.player().blockPosition().east(3);
				far[0] = mailbox[0].east(FAR);
				landRound(level, far[0], true);
				level.setBlockAndUpdate(mailbox[0], Main.PUBLIC_MAILBOX_BLOCK.defaultBlockState());
				for (BlockPos place : List.of(mailbox[0], far[0])) {
					level.setBlockAndUpdate(place.east(2), justfatlard.village_builder.Main.BUILDERS_TABLE_BLOCK.defaultBlockState());
					level.setBlockAndUpdate(place.east(4), Blocks.BELL.defaultBlockState());
				}
				// Founded while its land is there, as a village met by a player is; nobody holds that land from here on.
				VillageData founded = villageAt(level, far[0]);
				check(founded != null, "no village is founded at the far Builder's Table");
				village[0] = founded.getId();
				landRound(level, far[0], false);
			});
			// Village Quests remembers which bells are near a place for a hundred ticks.
			session.waitTicks(110);
			session.onServer(server -> {
				ServerLevel level = server.overworld();
				for (BlockPos place : List.of(mailbox[0], far[0])) {
					check(VillageQuests.getVillageManager().findNearestVillage(level, place) != null, "Village Quests sees no village at " + place);
				}
				MailScreens.openPublicMailbox(session.player(), mailbox[0]);
				check(donations(session.player()).size() == 1, "a village the player has never been to is offered: " + donations(session.player()));
				VillageParcels.get(server).visit(session.player().getUUID(), village[0]);
				MailScreens.openPublicMailbox(session.player(), mailbox[0]);
				List<UUID> offered = donations(session.player());
				check(offered.size() == 2 && offered.get(1).equals(village[0]), "the far village is not offered after the one here: " + offered);
				slot(session.player()).setItem(0, new ItemStack(Items.DIAMOND_SWORD));
				call("updatePublicSendEnabled", session.player());
			});
			session.waitTicks(10);
			context.takeScreenshot("donation-here");

			session.onServer(server -> {
				ServerPlayer player = session.player();
				ItemStack crate = new ItemStack(Items.SHULKER_BOX);
				crate.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(new ItemStack(Items.DIAMOND))));
				check(VillageGifts.isPacked(crate) && !VillageGifts.isPacked(new ItemStack(Items.SHULKER_BOX)), "a full box is not told from an empty one");
				slot(player).setItem(0, crate);
				call("handlePublicSend", player);
				check(!slot(player).getItem(0).isEmpty(), "a box with a diamond in it was given away");
				slot(player).setItem(0, ItemStack.EMPTY);
				navigate(player);
			});
			session.waitTicks(10);
			context.takeScreenshot("donation-far");

			for (int waited = 0; waited < 60; waited++) {
				boolean[] loaded = new boolean[1];
				session.onServer(server -> loaded[0] = server.overworld().hasChunkAt(far[0]));
				if (!loaded[0]) break;
				session.waitTicks(20);
			}
			long[] before = new long[1];
			session.onServer(server -> {
				ServerLevel level = server.overworld();
				ServerPlayer player = session.player();
				check(!level.hasChunkAt(far[0]), "the far village stays loaded, so this tests nothing");
				before[0] = held(village[0]);
				slot(player).setItem(0, new ItemStack(Items.DIAMOND, 2));
				call("handlePublicSend", player);
				check(slot(player) == null || slot(player).getItem(0).isEmpty(), "the gift was not sent");
				check(held(village[0]) == before[0], "a gift " + FAR + " blocks away arrived at once");
				VillageParcels.get(server).send(village[0], player.getUUID(), new ItemStack(Items.BREAD, 9), 20);
				VillageParcels.get(server).send(UUID.randomUUID(), player.getUUID(), new ItemStack(Items.GOLD_BLOCK), 20);
				restart();
			});
			// Thirty seconds at sixteen blocks to the second.
			session.waitTicks(20 * (FAR / 16 + 3));
			session.onServer(server -> {
				ServerLevel level = server.overworld();
				ServerPlayer player = session.player();
				long given = held(village[0]) - before[0];
				long worth = 2 * GiftWorth.of(Items.DIAMOND) + 9 * GiftWorth.of(Items.BREAD);
				check(given == worth, "the far village was given " + given + " of " + worth);
				check(!level.hasChunkAt(far[0]), "delivering a gift loaded the far village");
				check(VillageQuestsAPI.getPlayerReputation(player, far[0]) > 0, "the gift earned nothing where it went");
				check(VillageQuestsAPI.getPlayerReputation(player, mailbox[0]) == 0, "the gift earned standing where it was posted");
				check(VillageQuestsAPI.knowsVillage(player, far[0]), "standing in a village is not knowing it");
				List<MailMessage> letters = letters(server, player.getUUID());
				check(letters.stream().filter(letter -> letter.getBody().startsWith("Your gift reached")).count() == 2, "the far village did not write back for both gifts");
				check(letters.stream().flatMap(letter -> letter.getAttachments().stream()).allMatch(stack -> stack.is(Items.GOLD_BLOCK))
					&& letters.stream().anyMatch(MailMessage::hasUncollectedItems), "the gift to a village that is gone did not come back, or another did");

				player.teleportTo(server.getLevel(TestRealms.ARENA), mailbox[0].getX() + 0.5, 4, mailbox[0].getZ() + 0.5, Set.of(), 0, 0, true);
			});
			session.waitTicks(40);
			session.onServer(server -> {
				check(session.player().level().dimension().equals(TestRealms.ARENA), "the player did not reach the arena");
				MailScreens.openPublicMailbox(session.player(), mailbox[0]);
				check(donations(session.player()).isEmpty(), "an arena's mailbox takes donations");
			});
		});
	}

	/** The land a village is read off, with what lies beside it, held or let go. */
	private static void landRound(ServerLevel level, BlockPos pos, boolean held) {
		for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
			level.setChunkForced((pos.getX() >> 4) + x, (pos.getZ() >> 4) + z, held);
			if (held) level.getChunk((pos.getX() >> 4) + x, (pos.getZ() >> 4) + z);
		}
	}

	private static VillageData villageAt(ServerLevel level, BlockPos pos) {
		return justfatlard.village_builder.Main.VILLAGE_DATA_MANAGER.getVillageData(level, pos);
	}

	private static long held(UUID village) {
		return justfatlard.village_builder.Main.VILLAGE_DATA_MANAGER.getVillageById(village).getHeldWorth();
	}

	private static List<MailMessage> letters(MinecraftServer server, UUID player) {
		PlayerMailStorage.get(server).collectPending(player);
		return PlayerMailStorage.get(server).getUnreadMessages(player);
	}

	/** What a stop and a start leave: only what is on disk. */
	private static void restart() {
		try {
			Field instance = VillageParcels.class.getDeclaredField("instance");
			instance.setAccessible(true);
			Field writing = VillageParcels.class.getDeclaredField("writing");
			writing.setAccessible(true);
			((CompletableFuture<?>) writing.get(instance.get(null))).join();
			instance.set(null, null);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("could not restart the parcels", e);
		}
	}

	private static Object open(ServerPlayer player) {
		try {
			Field sessions = MailScreens.class.getDeclaredField("publicMailboxSessions");
			sessions.setAccessible(true);
			return ((Map<?, ?>) sessions.get(null)).get(player.getUUID());
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	private static Container slot(ServerPlayer player) {
		Object open = open(player);
		return open == null ? null : (Container) read(open, "container");
	}

	private static List<UUID> donations(ServerPlayer player) {
		return ((List<?>) read(open(player), "recipients")).stream().map(entry -> (UUID) read(entry, "village"))
			.filter(java.util.Objects::nonNull).toList();
	}

	private static Object read(Object from, String name) {
		try {
			Field field = from.getClass().getDeclaredField(name);
			field.setAccessible(true);
			return field.get(from);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	private static void call(String name, ServerPlayer player) {
		try {
			Method method = MailScreens.class.getDeclaredMethod(name, ServerPlayer.class);
			method.setAccessible(true);
			method.invoke(null, player);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	private static void navigate(ServerPlayer player) {
		try {
			Method method = MailScreens.class.getDeclaredMethod("navigatePublicMailbox", ServerPlayer.class, int.class);
			method.setAccessible(true);
			method.invoke(null, player, 1);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	private static void check(boolean ok, String what) {
		if (!ok) throw new AssertionError(what);
	}
}
