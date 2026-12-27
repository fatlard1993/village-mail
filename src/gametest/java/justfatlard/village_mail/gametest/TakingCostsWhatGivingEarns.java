package justfatlard.village_mail.gametest;

import java.util.ArrayList;
import java.util.List;

import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.gametest.Smoke;
import justfatlard.village_builder.block.BuildersTableBlockEntity;
import justfatlard.village_builder.village.VillageData;
import justfatlard.village_mail.Main;
import justfatlard.village_quests.VillageQuests;
import justfatlard.village_quests.api.VillageQuestsAPI;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

/**
 * Nobody gains standing by taking a village's stores and giving them back: not in small gifts, not
 * crafted into something else first, and not by breaking the table for what is in it.
 */
public final class TakingCostsWhatGivingEarns implements FabricClientGameTest {
	private final List<String> faults = new ArrayList<>();
	private ServerPlayer player;
	private BlockPos mailbox;
	private BlockPos table;

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, Main.MOD_ID, session -> {
			session.onServer(server -> {
				ServerLevel level = server.overworld();
				player = session.player();
				mailbox = player.blockPosition().east(3);
				table = mailbox.east(2);
				level.setBlockAndUpdate(mailbox, Main.PUBLIC_MAILBOX_BLOCK.defaultBlockState());
				level.setBlockAndUpdate(table, justfatlard.village_builder.Main.BUILDERS_TABLE_BLOCK.defaultBlockState());
				level.setBlockAndUpdate(mailbox.east(4), Blocks.BELL.defaultBlockState());
			});
			// Village Quests remembers which bells are near a place for a hundred ticks.
			session.waitTicks(110);
			session.onServer(server -> {
				ServerLevel level = server.overworld();
				if (VillageQuests.getVillageManager().findNearestVillage(level, mailbox) == null) {
					throw new AssertionError("Village Quests sees no village at the bell");
				}
				// Goodwill enough to pay for everything taken here, so that all of it shows.
				VillageQuestsAPI.modifyPlayerReputation(player, table, 1000, "gametest");
				if (standing() != 1000) throw new AssertionError("given 1000 standing, and has " + standing());
				if (!PandoricalApi.isAvailable(player)) throw new AssertionError("the test client cannot open the table");

				farm(level, "64 cobblestone in gifts of 4", Items.COBBLESTONE, new ItemStack(Items.COBBLESTONE, 4), 16);
				farm(level, "64 logs sawn into 256 planks", Items.OAK_LOG, new ItemStack(Items.OAK_PLANKS, 32), 8);
				farm(level, "64 iron split into 576 nuggets", Items.IRON_INGOT, new ItemStack(Items.IRON_NUGGET, 48), 12);
				farm(level, "64 sand melted and cut into panes", Items.SAND, new ItemStack(Items.GLASS_PANE, 10), 16);

				int fond = standing();
				VillageQuestsAPI.modifyPlayerReputation(player, table, 20 - fond, "gametest");
				farm(level, "64 cobblestone beyond their goodwill, in gifts of 4", Items.COBBLESTONE, new ItemStack(Items.COBBLESTONE, 4), 16);
				if (standing() != 20 || VillageQuestsAPI.suppliesOwed(player, table) != 0) {
					faults.add("everything taken was given back, and a standing of 20 is " + standing() + " with " + VillageQuestsAPI.suppliesOwed(player, table) + " owed");
				}
				farm(level, "64 iron beyond their goodwill, given back at once", Items.IRON_INGOT, new ItemStack(Items.IRON_INGOT, 64), 1);
				if (standing() != 20) faults.add("64 iron given back in one gift left a standing of 20 at " + standing());
				Main.MAIL_MANAGER.submitDonation(List.of(new ItemStack(Items.IRON_INGOT, 64)), player.getUUID(), player.getName().getString(), mailbox, level);
				// The goodwill that rounding kept from the gifts above comes back with it, on top of the most a gift earns.
				int due = 20 + (1000 - fond) + 50;
				if (standing() != due) faults.add("a gift of 64 iron took a standing of 20 to " + standing() + ", not " + due);
				VillageQuestsAPI.modifyPlayerReputation(player, table, 1000 - standing(), "gametest");

				VillageData village = stock(level, Items.COBBLESTONE, 64);
				int before = standing();
				open(level);
				click(0, ContainerInput.PICKUP);
				click(5, ContainerInput.PICKUP);
				click(5, ContainerInput.QUICK_MOVE);
				int taken = before - standing();
				click(playerSlotOf(Items.COBBLESTONE), ContainerInput.QUICK_MOVE);
				if (standing() != before) faults.add("moving stock about the table and putting it back cost " + (before - standing()));
				if (taken != 128) faults.add("holding 64 cobblestone out of the stores cost " + taken + ", not the 128 it would earn");
				village.clearMaterials();
				click(8, ContainerInput.PICKUP);
				if (standing() != before) faults.add("the village using its own stock cost whoever had the table open " + (before - standing()));
				player.closeContainer();

				stock(level, Items.COBBLESTONE, 64);
				before = standing();
				player.gameMode.destroyBlock(table);
				if (level.getBlockState(table).is(justfatlard.village_builder.Main.BUILDERS_TABLE_BLOCK)) throw new AssertionError("the table was not broken");
				int spilled = onTheGround(level, Items.COBBLESTONE);
				if (spilled != 64) faults.add("breaking the table let " + spilled + " of 64 cobblestone fall");
				if (before - standing() < 2 * spilled) faults.add("breaking the table for " + spilled + " cobblestone cost " + (before - standing()));
				level.setBlockAndUpdate(table, justfatlard.village_builder.Main.BUILDERS_TABLE_BLOCK.defaultBlockState());
			});
			session.waitTicks(5);
			session.onServer(server -> {
				ServerLevel level = server.overworld();
				stock(level, Items.COBBLESTONE, 64);
				level.destroyBlock(table, false);
				int spilled = onTheGround(level, Items.COBBLESTONE);
				if (spilled > 0) faults.add("a table nobody broke by hand let " + spilled + " cobblestone fall, at nobody's cost");
				level.setBlockAndUpdate(table.south(), justfatlard.village_builder.Main.BUILDERS_TABLE_BLOCK.defaultBlockState());
				table = table.south();
			});
			session.waitTicks(5);
			session.onServer(server -> {
				ServerLevel level = server.overworld();
				VillageData village = village(level);
				if (village.getMaterialCount(Items.COBBLESTONE) != 64) {
					faults.add("a new table has " + village.getMaterialCount(Items.COBBLESTONE) + " of the 64 cobblestone the lost one had");
				}
				stock(level, Items.DIRT, 27 * 64);
				justfatlard.village_builder.Main.VILLAGE_DATA_MANAGER.addMaterialToVillage(level, table, Items.COBBLESTONE, 32, player);
				int back = onTheGround(level, Items.COBBLESTONE);
				if (back > 0) faults.add(back + " of 32 cobblestone handed to a Builder with full stores fell back on the ground");
				village(level).clearMaterials();
			});
			if (!faults.isEmpty()) throw new AssertionError(String.join("; ", faults));
		});
	}

	/** Takes a stack out of the table, gives the village what it was made into, and expects no gain. */
	private void farm(ServerLevel level, String what, Item stock, ItemStack gift, int gifts) {
		stock(level, stock, 64);
		int before = standing();
		open(level);
		click(0, ContainerInput.QUICK_MOVE);
		player.closeContainer();
		int held = player.getInventory().countItem(stock);
		if (held != 64) throw new AssertionError("took " + held + " of 64 " + stock);
		int cost = before - standing();
		player.getInventory().clearContent();
		for (int i = 0; i < gifts; i++) {
			Main.MAIL_MANAGER.submitDonation(List.of(gift.copy()), player.getUUID(), player.getName().getString(), mailbox, level);
		}
		if (standing() > before) faults.add(what + " cost " + cost + " to take and earned " + (standing() - before + cost));
	}

	private VillageData stock(ServerLevel level, Item item, int count) {
		VillageData village = village(level);
		village.clearMaterials();
		village.tryAddMaterial(item, count);
		level.getEntitiesOfClass(ItemEntity.class, new AABB(table).inflate(8)).forEach(ItemEntity::discard);
		player.getInventory().clearContent();
		return village;
	}

	private VillageData village(ServerLevel level) {
		return justfatlard.village_builder.Main.VILLAGE_DATA_MANAGER.getVillageDataForTable(level, table);
	}

	private void open(ServerLevel level) {
		((BuildersTableBlockEntity) level.getBlockEntity(table)).openScreen(player);
	}

	private void click(int slot, ContainerInput how) {
		player.containerMenu.clicked(slot, 0, how, player);
	}

	private int playerSlotOf(Item item) {
		for (int i = 27; i < player.containerMenu.slots.size(); i++) {
			if (player.containerMenu.getSlot(i).getItem().is(item)) return i;
		}
		throw new AssertionError("no " + item + " in the player's inventory");
	}

	private int standing() {
		return VillageQuestsAPI.getPlayerReputation(player, table);
	}

	private int onTheGround(ServerLevel level, Item item) {
		return level.getEntitiesOfClass(ItemEntity.class, new AABB(table).inflate(8)).stream()
			.filter(entity -> entity.getItem().is(item)).mapToInt(entity -> entity.getItem().getCount()).sum();
	}
}
