package justfatlard.village_mail.mail;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import justfatlard.village_mail.integration.VillageBuilderIntegration;
import justfatlard.village_mail.pandorical.MailHud;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.phys.AABB;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Hands a gift to a village: its villagers eat what they have room for, and Village Builder keeps
 * everything else, so each item is given once and none of it comes back.
 */
public final class VillageGifts {
	private static final Logger LOGGER = LoggerFactory.getLogger("village-mail");
	private static final int VILLAGE_RADIUS = 32;
	private static final int BREAD_EACH = 3;

	private VillageGifts() {}

	/** False, with nothing taken, if the village is gone. */
	public static boolean give(ServerLevel level, UUID village, BlockPos place, List<ItemStack> gift) {
		if (!VillageBuilderIntegration.villageStands(level, village)) return false;

		List<Villager> villagers = level.getEntitiesOfClass(Villager.class, new AABB(place).inflate(VILLAGE_RADIUS));
		int eaten = 0;
		List<ItemStack> rest = new ArrayList<>();
		for (ItemStack stack : gift) {
			ItemStack left = stack.copy();
			if (isFood(left)) {
				int fed = feed(level, villagers, left.getCount());
				eaten += fed;
				left.shrink(fed);
			}
			if (!left.isEmpty()) rest.add(left);
		}
		int kept = rest.stream().mapToInt(ItemStack::getCount).sum();
		if (!rest.isEmpty() && !VillageBuilderIntegration.donate(level, village, rest)) {
			LOGGER.error("Village Builder did not take {} items for the village at {}", kept, place);
		}
		tellTheVillage(level, place, eaten, kept);
		LOGGER.info("Gave the village at {} {} food and {} other items", place, eaten, kept);
		return true;
	}

	/** A letter from the village to whoever gave it something. */
	public static void thank(MinecraftServer server, UUID donor, Component body) {
		PlayerMailStorage.get(server).addMessage(donor, new MailMessage.Builder()
			.sender(null, "The Village")
			.recipient(donor)
			.type(MailMessage.MessageType.VILLAGER)
			.body(body.getString())
			.build());
		ServerPlayer online = server.getPlayerList().getPlayer(donor);
		if (online != null) MailHud.updateUnreadCount(online);
	}

	/** Food a villager would eat; a golden apple is worth more to the village than as bread. */
	public static boolean isFood(ItemStack stack) {
		return stack.has(DataComponents.FOOD)
			&& !stack.is(Items.GOLDEN_APPLE) && !stack.is(Items.ENCHANTED_GOLDEN_APPLE) && !stack.is(Items.GOLDEN_CARROT);
	}

	/** A box or bundle with things still in it, which is refused rather than given away by accident. */
	public static boolean isPacked(ItemStack stack) {
		ItemContainerContents box = stack.get(DataComponents.CONTAINER);
		BundleContents bundle = stack.get(DataComponents.BUNDLE_CONTENTS);
		return box != null && box.nonEmptyItems().iterator().hasNext() || bundle != null && !bundle.isEmpty();
	}

	/** Three bread to each villager with room for it, which is what one needs to breed. Returns how much was eaten. */
	private static int feed(ServerLevel level, List<Villager> villagers, int food) {
		int left = food;
		for (Villager villager : villagers) {
			if (left < BREAD_EACH) break;
			ItemStack bread = new ItemStack(Items.BREAD, BREAD_EACH);
			if (villager.getInventory().countItem(Items.BREAD) >= BREAD_EACH || !villager.getInventory().canAddItem(bread)) continue;
			villager.getInventory().addItem(bread);
			villager.setAge(0);
			left -= BREAD_EACH;
			if (level.getRandom().nextFloat() < 0.5f) {
				level.sendParticles(ParticleTypes.HEART, villager.getX(), villager.getY() + 1.5, villager.getZ(), 1, 0.25, 0.25, 0.25, 0.0);
			}
		}
		return food - left;
	}

	private static void tellTheVillage(ServerLevel level, BlockPos place, int eaten, int kept) {
		Component text;
		if (eaten > 0 && kept > 0) text = Component.translatable("village-mail.delivery.donation_received_mixed", eaten, kept);
		else if (eaten > 0) text = Component.translatable("village-mail.delivery.donation_received_food", eaten);
		else text = Component.translatable("village-mail.delivery.donation_received_building", kept);
		Component status = VillageBuilderIntegration.getConstructionStatus(level, place);
		level.players().forEach(player -> {
			if (!player.blockPosition().closerThan(place, 64)) return;
			player.sendSystemMessage(text.copy().withStyle(ChatFormatting.GREEN), true);
			if (status != null) player.sendSystemMessage(status, false);
		});
	}
}
