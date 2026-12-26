package justfatlard.village_mail.mail;

import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import justfatlard.village_mail.api.MailApi;
import justfatlard.village_mail.integration.VillageBuilderIntegration;
import justfatlard.village_mail.integration.VillageQuestsIntegration;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.RegistryOps;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Util;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Gifts on the road to a village somewhere else, the standing they have yet to earn, and the
 * villages each player has used the mailbox of. Saved with the world, so none of it is lost to a
 * restart. Villages are the overworld's.
 */
public final class VillageParcels {
	private static final Logger LOGGER = LoggerFactory.getLogger("village-mail");
	private static final String FILE_NAME = "village-mail-parcels.dat";
	private static final int BLOCKS_PER_SECOND = 16;
	private static final int SHORTEST = 20 * 10;
	private static final int LONGEST = 20 * 60 * 10;

	private static VillageParcels instance;

	private final MinecraftServer server;
	private final List<Parcel> parcels = new ArrayList<>();
	private final List<Owed> owed = new ArrayList<>();
	private final Map<UUID, Set<UUID>> visited = new HashMap<>();
	/** Saved ones that cannot be read here, such as a gift from a mod that is missing: saved again as they were. */
	private final List<CompoundTag> unreadParcels = new ArrayList<>(), unreadOwed = new ArrayList<>();
	private CompletableFuture<Void> writing = CompletableFuture.completedFuture(null);

	private record Parcel(UUID village, UUID sender, ItemStack gift, long due) {}

	/** Standing is kept per dimension with the player in it, so it waits for them to be in the village's. */
	private record Owed(UUID player, BlockPos village, ItemStack gift) {}

	private VillageParcels(MinecraftServer server) {
		this.server = server;
	}

	public static void init() {
		ServerLifecycleEvents.SERVER_STARTED.register(VillageParcels::get);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			if (instance == null) return;
			instance.save();
			instance.writing.join();
			instance = null;
		});
	}

	public static VillageParcels get(MinecraftServer server) {
		if (instance == null || instance.server != server) {
			instance = new VillageParcels(server);
			instance.load();
		}
		return instance;
	}

	/** How long a gift is on the road, in ticks: from another dimension, as long as it ever takes. */
	public static int journey(ServerLevel from, BlockPos mailbox, BlockPos village) {
		if (from != from.getServer().overworld()) return LONGEST;
		double seconds = Math.sqrt(mailbox.distSqr(village)) / BLOCKS_PER_SECOND;
		return (int) Math.clamp(seconds * 20, SHORTEST, LONGEST);
	}

	public void send(UUID village, UUID sender, ItemStack gift, int journey) {
		parcels.add(new Parcel(village, sender, gift.copy(), server.overworld().getGameTime() + journey));
		save();
	}

	public void visit(UUID player, UUID village) {
		if (visited.computeIfAbsent(player, k -> new HashSet<>()).add(village)) save();
	}

	public boolean hasVisited(UUID player, UUID village) {
		return visited.getOrDefault(player, Set.of()).contains(village);
	}

	public void tick() {
		if (server.getTickCount() % 20 != 0) return;
		boolean changed = settleStanding();
		// With Village Builder gone or too old, gifts wait for it rather than count as undeliverable.
		if (VillageBuilderIntegration.isAvailable() && !parcels.isEmpty()) changed |= deliver();
		if (changed) save();
	}

	private boolean deliver() {
		ServerLevel level = server.overworld();
		long now = level.getGameTime();
		List<Parcel> due = parcels.stream().filter(parcel -> now >= parcel.due()).toList();
		parcels.removeAll(due);
		for (Parcel parcel : due) {
			BlockPos place = VillageBuilderIntegration.villages(level).get(parcel.village());
			if (place == null || !VillageGifts.give(level, parcel.village(), place, List.of(parcel.gift()))) {
				MailApi.sendMessageWithItems(server, parcel.sender(),
					Component.translatable("village-mail.return.sender").getString(),
					Component.translatable("village-mail.return.undelivered_body").getString(), parcel.gift());
				continue;
			}
			owed.add(new Owed(parcel.sender(), place, parcel.gift()));
			VillageGifts.thank(server, parcel.sender(), Component.translatable("village-mail.delivery.gratitude_far", nameOf(place)));
		}
		if (!due.isEmpty()) settleStanding();
		return !due.isEmpty();
	}

	/** A village's name, or where it is when nothing has named it. */
	public static String nameOf(BlockPos village) {
		String name = VillageQuestsIntegration.villageName(village);
		return name != null ? name : Component.translatable("village-mail.delivery.village_at", village.getX(), village.getZ()).getString();
	}

	private boolean settleStanding() {
		boolean any = false;
		for (Iterator<Owed> it = owed.iterator(); it.hasNext(); ) {
			Owed one = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(one.player());
			if (player == null || player.level() != server.overworld()) continue;
			it.remove();
			any = true;
			VillageQuestsIntegration.processDonationReputation(server.overworld(), one.village(), player, List.of(one.gift()));
		}
		return any;
	}

	private Path file() {
		return server.getWorldPath(LevelResource.ROOT).resolve("data").resolve(FILE_NAME);
	}

	private void save() {
		RegistryOps<Tag> ops = server.registryAccess().createSerializationContext(NbtOps.INSTANCE);
		CompoundTag root = new CompoundTag();
		ListTag parcelTags = new ListTag();
		for (Parcel parcel : parcels) {
			CompoundTag tag = new CompoundTag();
			tag.store("Village", UUIDUtil.CODEC, parcel.village());
			tag.store("Sender", UUIDUtil.CODEC, parcel.sender());
			tag.store("Gift", ItemStack.CODEC, ops, parcel.gift());
			tag.putLong("Due", parcel.due());
			parcelTags.add(tag);
		}
		parcelTags.addAll(unreadParcels);
		root.put("Parcels", parcelTags);
		ListTag owedTags = new ListTag();
		for (Owed one : owed) {
			CompoundTag tag = new CompoundTag();
			tag.store("Player", UUIDUtil.CODEC, one.player());
			tag.store("Village", BlockPos.CODEC, one.village());
			tag.store("Gift", ItemStack.CODEC, ops, one.gift());
			owedTags.add(tag);
		}
		owedTags.addAll(unreadOwed);
		root.put("Owed", owedTags);
		ListTag visitedTags = new ListTag();
		visited.forEach((player, villages) -> {
			CompoundTag tag = new CompoundTag();
			tag.store("Player", UUIDUtil.CODEC, player);
			tag.store("Villages", UUIDUtil.CODEC.listOf(), List.copyOf(villages));
			visitedTags.add(tag);
		});
		root.put("Visited", visitedTags);
		Path file = file();
		writing = writing.thenRunAsync(() -> write(root, file), Util.ioPool());
	}

	/** Through a temporary file, so a crash mid-write leaves the last save whole. */
	private static void write(CompoundTag root, Path file) {
		try {
			Files.createDirectories(file.getParent());
			Path temporary = file.resolveSibling(FILE_NAME + ".tmp");
			NbtIo.writeCompressed(root, temporary);
			try {
				Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
			} catch (AtomicMoveNotSupportedException e) {
				Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
			}
		} catch (Exception e) {
			LOGGER.error("Failed to save village parcels", e);
		}
	}

	private void load() {
		Path file = file();
		if (!Files.exists(file)) return;
		try {
			RegistryOps<Tag> ops = server.registryAccess().createSerializationContext(NbtOps.INSTANCE);
			CompoundTag root = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());
			readEach(root, "Parcels", unreadParcels, tag -> parcels.add(new Parcel(
				tag.read("Village", UUIDUtil.CODEC).orElseThrow(), tag.read("Sender", UUIDUtil.CODEC).orElseThrow(),
				tag.read("Gift", ItemStack.CODEC, ops).orElseThrow(), tag.getLongOr("Due", 0L))));
			readEach(root, "Owed", unreadOwed, tag -> owed.add(new Owed(
				tag.read("Player", UUIDUtil.CODEC).orElseThrow(), tag.read("Village", BlockPos.CODEC).orElseThrow(),
				tag.read("Gift", ItemStack.CODEC, ops).orElseThrow())));
			root.getListOrEmpty("Visited").compoundStream().forEach(tag -> visited.put(
				tag.read("Player", UUIDUtil.CODEC).orElseThrow(),
				new HashSet<>(tag.read("Villages", UUIDUtil.CODEC.listOf()).orElse(List.of()))));
		} catch (Exception e) {
			LOGGER.error("Failed to load village parcels", e);
			keepAside(file);
		}
	}

	/** One that will not read is put by rather than taking the rest with it. */
	private static void readEach(CompoundTag root, String key, List<CompoundTag> unread, Consumer<CompoundTag> read) {
		root.getListOrEmpty(key).compoundStream().forEach(tag -> {
			try {
				read.accept(tag);
			} catch (RuntimeException e) {
				LOGGER.warn("One of {} cannot be read, and is kept as it is: {}", key, tag, e);
				unread.add(tag);
			}
		});
	}

	/** The next save would replace a file that could not be read, gifts and all. */
	private static void keepAside(Path file) {
		try {
			Files.copy(file, file.resolveSibling(FILE_NAME + ".unread"), StandardCopyOption.REPLACE_EXISTING);
		} catch (Exception e) {
			LOGGER.error("Could not keep a copy of the unreadable village parcels", e);
		}
	}
}
