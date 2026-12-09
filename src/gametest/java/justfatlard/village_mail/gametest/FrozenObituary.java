package justfatlard.village_mail.gametest;

import java.util.List;

import justfatlard.pandorical.gametest.Smoke;
import justfatlard.village_mail.mail.VillageBulletin;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.npc.villager.Villager;

/**
 * A villager who froze to death gets an obituary that says the cold took them, the way a fall or a
 * fire already gets its own line. Read off the village's notice board, which is posted the moment
 * the death is known, rather than waiting out the letter's delivery delay.
 */
public final class FrozenObituary implements FabricClientGameTest {

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();

			BlockPos where = server.computeOnServer(s -> {
				var level = s.overworld();
				BlockPos pos = connection.getServerPlayer().blockPosition().east(3);
				Villager villager = EntityTypes.VILLAGER.create(level, EntitySpawnReason.COMMAND);
				villager.snapTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0, 0);
				level.addFreshEntity(villager);
				villager.hurtServer(level, villager.damageSources().freeze(), 1000f);
				return pos;
			});
			context.waitTicks(10);

			List<String> notices = server.computeOnServer(s -> VillageBulletin.get(s)
				.noticesNear(s.overworld(), where, 10).stream().map(VillageBulletin.Notice::text).toList());
			if (notices.isEmpty()) throw new AssertionError("no notice went up for a villager who froze to death");
			if (notices.stream().noneMatch(n -> n.contains("The cold took them."))) {
				throw new AssertionError("a frozen villager's obituary does not say the cold took them: " + notices);
			}
		}
	}
}
