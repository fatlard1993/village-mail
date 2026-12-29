package justfatlard.village_mail.gametest;

import java.lang.reflect.Field;
import java.util.List;
import java.util.UUID;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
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
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.TagParser;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * A letter with something in it has a button on it that gives it, pressed here with the mouse, even
 * where the mod that sent it named no buttons; and one deleted where nothing may be collected is not
 * thrown away with the items still in it.
 */
public final class LettersGiveWhatTheyHold implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			server.runCommand("gamemode survival @a");
			server.runOnServer(s -> {
				ServerPlayer player = connection.getServerPlayer();
				PlayerMailStorage.get(s).registerMailbox(player.getUUID(), "minecraft:overworld", player.blockPosition().east(2));
				player.getInventory().clearContent();
			});

			UUID first = open(context, server, connection, new ItemStack(Items.BREAD, 2));
			context.takeScreenshot("letter-with-bread");
			press(context, "msgbtn:collect");
			server.runOnServer(s -> {
				ServerPlayer player = connection.getServerPlayer();
				check(player.getInventory().countItem(Items.BREAD) == 2, "the letter's button gave " + player.getInventory().countItem(Items.BREAD) + " bread, not 2");
				check(PlayerMailStorage.get(s).getMessage(player.getUUID(), first).orElseThrow().isItemsCollected(), "the letter still says its bread is in it");
			});
			check(!shown(context, "msgbtn:collect"), "an emptied letter still offers its items");

			UUID second = open(context, server, connection, new ItemStack(Items.TORCH, 4));
			try {
				TestRealms.LENT.set(true);
				press(context, "delete");
				server.runOnServer(s -> check(PlayerMailStorage.get(s).getMessage(connection.getServerPlayer().getUUID(), second).isPresent(),
					"a letter was thrown away with its torches, which could not be collected"));
			} finally {
				TestRealms.LENT.set(false);
			}
			press(context, "delete");
			server.runOnServer(s -> {
				ServerPlayer player = connection.getServerPlayer();
				check(player.getInventory().countItem(Items.TORCH) == 4, "deleting the letter did not give its torches");
				check(PlayerMailStorage.get(s).getMessage(player.getUUID(), second).isEmpty(), "the letter could not be deleted");
			});

			// A pack with room for some of it: the rest is at their feet, and there is no more bread than there was.
			UUID third = open(context, server, connection, new ItemStack(Items.BREAD, 64));
			server.runOnServer(s -> {
				ServerPlayer player = connection.getServerPlayer();
				for (int slot = 0; slot < 36; slot++) player.getInventory().setItem(slot, new ItemStack(slot == 9 ? Items.BREAD : Items.COBBLESTONE, slot == 9 ? 40 : 64));
			});
			press(context, "msgbtn:collect");
			server.runOnServer(s -> {
				ServerPlayer player = connection.getServerPlayer();
				int carried = player.getInventory().countItem(Items.BREAD);
				int dropped = player.level().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, player.getBoundingBox().inflate(16),
					item -> item.getItem().is(Items.BREAD)).stream().mapToInt(item -> item.getItem().getCount()).sum();
				check(PlayerMailStorage.get(s).getMessage(player.getUUID(), third).orElseThrow().isItemsCollected(), "the third letter was never emptied: the test cannot tell");
				check(carried == 64 && dropped == 40, "40 bread and a letter with 64 came to " + carried + " carried and " + dropped + " dropped");
			});
			System.out.println("[village-mail test] PASSED LettersGiveWhatTheyHold");
		}
	}

	/** A villager's letter, items and no buttons, opened from the mailbox. */
	private static UUID open(ClientGameTestContext context, TestServerContext server, TestServerConnection connection, ItemStack gift) {
		UUID id = server.computeOnServer(s -> {
			ServerPlayer player = connection.getServerPlayer();
			// As one lies in a world's saved letters: the ones already waiting have to open up too.
			MailMessage letter;
			try {
				letter = MailMessage.fromNbt(TagParser.parseCompoundFully("""
					{id:"%s",recipientUuid:"%s",senderUuid:"%s",senderName:"Finn",type:"VILLAGER",timestamp:%dL,read:0b,itemsCollected:0b,
					body:"Been thinking about what you did.\\n\\nwhen I needed it you were there\\nand the bread was good.\\n\\nCome by the well.\\n\\n- Finn",
					attachments:[{id:"%s",count:%d}]}""".formatted(UUID.randomUUID(), player.getUUID(), UUID.randomUUID(), System.currentTimeMillis(),
					BuiltInRegistries.ITEM.getKey(gift.getItem()), gift.getCount())), s.registryAccess());
			} catch (CommandSyntaxException e) {
				throw new AssertionError("the test's saved letter does not read", e);
			}
			check(letter.getBody().contains("\n") && letter.getButtons().isEmpty(), "the saved letter read as something else: the scene is wrong");
			MailApi.sendMessage(s, letter);
			MailScreens.openMailbox(player, player.getName().getString());
			return letter.getId();
		});
		context.waitTicks(20);
		press(context, "msg_slot_0");
		return id;
	}

	private static void press(ClientGameTestContext context, String id) {
		context.runOnClient(client -> {
			Object button = component(client, id);
			check(button != null, "nothing on the screen to press for " + id);
			try {
				Class<?> type = button.getClass();
				double x = ((Number) type.getMethod("getX").invoke(button)).doubleValue() + 5, y = ((Number) type.getMethod("getY").invoke(button)).doubleValue() + 5;
				check(y < client.getWindow().getGuiScaledHeight(), id + " is off the bottom of the window");
				client.gui.screen().mouseClicked(new MouseButtonEvent(x, y, new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0)), false);
			} catch (ReflectiveOperationException e) {
				throw new AssertionError("cannot tell where " + id + " is", e);
			}
		});
		context.waitTicks(20);
	}

	private static boolean shown(ClientGameTestContext context, String id) {
		return context.computeOnClient(client -> component(client, id) != null);
	}

	// Pandorical's client classes are not on this mod's test compile path, so they are reached by name.
	private static Object component(Minecraft client, String id) {
		check(client.gui.screen() != null, "no screen is open to find " + id + " on");
		try {
			for (Object component : (List<?>) held(held(client.gui.screen()))) {
				if (id.equals(component.getClass().getMethod("getId").invoke(component))) return component;
			}
			return null;
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("cannot look over " + client.gui.screen(), e);
		}
	}

	private static Object held(Object owner) throws ReflectiveOperationException {
		Field field = owner.getClass().getDeclaredField("components");
		field.setAccessible(true);
		return field.get(owner);
	}

	private static void check(boolean ok, String what) {
		if (!ok) throw new AssertionError(what);
	}
}
