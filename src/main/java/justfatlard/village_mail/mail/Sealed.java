package justfatlard.village_mail.mail;

import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.village_mail.pandorical.MailHud;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Where the post cannot reach a player, and what their things are not theirs to post.
 *
 * <p>Closed: a world whose mod tells Pandorical it is sealed (spawn-lock's lobby), where nothing is
 * sent in or out, or a player held short of play at all (at spawn-lock's gate, wherever its pen is).
 * Nothing is posted from there or collected there, no mail person calls, and nothing tells them a
 * letter has come: what is sent to them waits at the post, as it does for somebody offline, and the
 * badge comes back when they are free. An arena's own post never crosses the arena's edge, so a
 * sealed arena still has one, though not for somebody held.
 *
 * <p>On loan: a pack that is not the player's own right now (a lesson's props, a builder's
 * materials), as the lending mod tells Pandorical. Nothing of it is posted and nothing collected
 * into it from the server's post: one would be made from nothing, the other lost when the loan
 * ends. An arena's post is left alone, since everything in it stays in the arena and is thrown
 * away with it.
 */
public final class Sealed {
	private Sealed() {}

	/** Players closed to the post at the last look, so that the moment they are free can be noticed. */
	private static final Set<UUID> closed = ConcurrentHashMap.newKeySet();

	/** Whether the post is closed to this player where they are now: nothing sent to them reaches them here, and nothing goes out. */
	public static boolean closed(ServerPlayer player) {
		if (player == null) return false;
		// Pandorical's answer, but for a sealed arena: its own post stays open to anyone not held.
		return ArenaPost.isArena(player.level()) ? PandoricalApi.isHeld(player) : PandoricalApi.isClosed(player);
	}

	/** Why this player's pack is not theirs to post from or collect into, or null where it is. */
	public static Component onLoan(ServerPlayer player) {
		if (player == null || ArenaPost.isArena(player.level())) return null;
		return PandoricalApi.loans().onLoan(player);
	}

	/** Once a second: whoever has just come into a closed place, or free of one, has their badge put right. */
	public static void tick(MinecraftServer server) {
		if (server.getTickCount() % 20 != 0) return;
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			// Either way the badge is put right: taken down on the way in, shown again on the way out.
			if (closed(player)) {
				if (closed.add(player.getUUID())) MailHud.updateUnreadCount(player);
			} else if (closed.remove(player.getUUID())) {
				MailHud.updateUnreadCount(player);
			}
		}
	}

	public static void forget(UUID player) {
		closed.remove(player);
	}

	/** Called when the server stops. */
	public static void clear() {
		closed.clear();
	}
}
