package justfatlard.village_mail.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import justfatlard.pandorical.gametest.Smoke;
import justfatlard.village_mail.Main;
import justfatlard.village_mail.mail.MailMessage;
import justfatlard.village_mail.mail.PlayerMailStorage;
import justfatlard.village_quests.VillageQuests;
import justfatlard.village_quests.api.VillageQuestsAPI;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

/**
 * What is sent to a village is given to it once: nothing it is thanked for comes back by mail, food
 * eaten is not also returned, and nothing is lost to a full storeroom.
 */
public final class DonationsCountOnce implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, Main.MOD_ID, session -> {
			List<String> faults = new ArrayList<>();
			BlockPos[] mailbox = new BlockPos[1];
			session.onServer(server -> {
				ServerLevel level = server.overworld();
				mailbox[0] = session.player().blockPosition().east(3);
				level.setBlockAndUpdate(mailbox[0], Main.PUBLIC_MAILBOX_BLOCK.defaultBlockState());
				level.setBlockAndUpdate(mailbox[0].east(2), justfatlard.village_builder.Main.BUILDERS_TABLE_BLOCK.defaultBlockState());
				level.setBlockAndUpdate(mailbox[0].east(4), Blocks.BELL.defaultBlockState());
			});
			// Village Quests remembers which bells are near a place for a hundred ticks.
			session.waitTicks(110);
			session.onServer(server -> {
				if (VillageQuests.getVillageManager().findNearestVillage(server.overworld(), mailbox[0]) == null) {
					throw new AssertionError("Village Quests sees no village at the bell");
				}
				donate(server, session.player(), mailbox[0], new ItemStack(Items.DIAMOND, 5));
			});
			session.waitTicks(5);
			session.onServer(server -> {
				ServerPlayer player = session.player();
				int returned = posted(server, player.getUUID(), Items.DIAMOND);
				int standing = VillageQuestsAPI.getPlayerReputation(player, mailbox[0]);
				if (returned > 0) faults.add(returned + " of 5 diamonds came back by mail and earned " + standing + " standing");
				if (returned == 0 && standing <= 0) faults.add("5 diamonds given earned " + standing + " standing");

				Villager villager = EntityTypes.VILLAGER.create(server.overworld(), EntitySpawnReason.COMMAND);
				villager.snapTo(mailbox[0].getX() + 0.5, mailbox[0].getY(), mailbox[0].getZ() + 2.5, 0, 0);
				server.overworld().addFreshEntity(villager);
				donate(server, player, mailbox[0], new ItemStack(Items.BREAD, 9));
			});
			session.waitTicks(5);
			session.onServer(server -> {
				int eaten = server.overworld().getEntitiesOfClass(Villager.class,
					new net.minecraft.world.phys.AABB(mailbox[0]).inflate(32)).stream()
					.mapToInt(v -> v.getInventory().countItem(Items.BREAD)).sum();
				int returned = posted(server, session.player().getUUID(), Items.BREAD);
				if (eaten != 3) faults.add("one villager was given " + eaten + " bread, not 3");
				if (returned > 0) faults.add(eaten + " of 9 bread fed the village and " + returned + " came back");

				justfatlard.village_builder.Main.VILLAGE_DATA_MANAGER.getVillageData(server.overworld(), mailbox[0])
					.tryAddMaterial(Items.DIRT, 27 * 64);
				donate(server, session.player(), mailbox[0], new ItemStack(Items.COBBLESTONE, 64));
			});
			session.waitTicks(5);
			session.onServer(server -> {
				for (MailMessage letter : letters(server, session.player().getUUID())) {
					if (letter.getBody().contains("were lost")) faults.add("a full storeroom destroyed a gift: " + letter.getBody());
				}
			});
			if (!faults.isEmpty()) throw new AssertionError(String.join("; ", faults));
		});
	}

	private static void donate(MinecraftServer server, ServerPlayer player, BlockPos mailbox, ItemStack stack) {
		Main.MAIL_MANAGER.submitDonation(List.of(stack), player.getUUID(), player.getName().getString(), mailbox, server.overworld());
	}

	private static List<MailMessage> letters(MinecraftServer server, UUID player) {
		PlayerMailStorage storage = PlayerMailStorage.get(server);
		storage.collectPending(player);
		return storage.getUnreadMessages(player);
	}

	/** How many of an item the post is holding for the player. */
	private static int posted(MinecraftServer server, UUID player, Item item) {
		return letters(server, player).stream().flatMap(letter -> letter.getAttachments().stream())
			.filter(stack -> stack.is(item)).mapToInt(ItemStack::getCount).sum();
	}
}
