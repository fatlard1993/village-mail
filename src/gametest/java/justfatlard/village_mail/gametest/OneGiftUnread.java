package justfatlard.village_mail.gametest;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import justfatlard.pandorical.gametest.Smoke;
import justfatlard.village_mail.Main;
import justfatlard.village_mail.mail.VillageParcels;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * A gift on the road from a mod that is not here stops nothing else on it, or who has been where,
 * from being read, and is still on the road when that mod is back.
 */
public final class OneGiftUnread implements FabricClientGameTest {
	private static final int LONG = 1_000_000;

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, Main.MOD_ID, session -> session.onServer(server -> {
			UUID village = UUID.randomUUID(), sender = UUID.randomUUID();
			VillageParcels parcels = VillageParcels.get(server);
			parcels.send(village, sender, new ItemStack(Items.DIAMOND, 2), LONG);
			parcels.send(village, sender, new ItemStack(Items.BREAD, 9), LONG);
			parcels.visit(sender, village);
			rename(server, "minecraft:diamond", "gone-mod:gem");

			VillageParcels again = fresh(server);
			if (!again.hasVisited(sender, village)) throw new AssertionError("one gift that could not be read, and where everybody has been was forgotten");
			again.visit(UUID.randomUUID(), village);
			String saved = rename(server, "gone-mod:gem", "minecraft:diamond");
			if (!saved.contains("gone-mod:gem")) throw new AssertionError("the gift that could not be read is gone from " + saved);
			if (!saved.contains("minecraft:bread")) throw new AssertionError("the bread sent after it is gone from " + saved);

			fresh(server).visit(UUID.randomUUID(), village);
			List<?> back = field(VillageParcels.get(server), "parcels");
			if (back.size() != 2) throw new AssertionError("with its mod back, " + back + " are on the road and not both");
		}));
	}

	/** The parcels as a server starting reads them. */
	private static VillageParcels fresh(MinecraftServer server) {
		try {
			Field instance = VillageParcels.class.getDeclaredField("instance");
			instance.setAccessible(true);
			instance.set(null, null);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
		return VillageParcels.get(server);
	}

	/** One id for another all through the saved file; the file as it was. */
	private static String rename(MinecraftServer server, String from, String to) {
		VillageParcels parcels = VillageParcels.get(server);
		OneGiftUnread.<CompletableFuture<Void>>field(parcels, "writing").join();
		try {
			var where = VillageParcels.class.getDeclaredMethod("file");
			where.setAccessible(true);
			Path file = (Path) where.invoke(parcels);
			String was = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap()).toString();
			CompoundTag now = net.minecraft.nbt.TagParser.parseCompoundFully(was.replace(from, to));
			NbtIo.writeCompressed(now, file);
			return was;
		} catch (Exception e) {
			throw new AssertionError(e);
		}
	}

	@SuppressWarnings("unchecked")
	private static <T> T field(Object on, String name) {
		try {
			Field field = on.getClass().getDeclaredField(name);
			field.setAccessible(true);
			return (T) field.get(on);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}
}
