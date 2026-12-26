package justfatlard.village_mail.gametest;

import justfatlard.pandorical.gametest.Smoke;
import justfatlard.village_mail.Main;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.Blocks;

/**
 * A villager with no job takes the job a public mailbox beside them offers, whatever else is free round
 * about, and is not hired by one they cannot walk to. Its reach is what decides both: a longer one
 * counts every free workstation near as reached, and the villager takes any of them.
 */
public final class MailCarriersAreHired implements FabricClientGameTest {
	private static final int HIGH = 12;

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, Main.MOD_ID, session -> {
			Villager[] idle = new Villager[1];
			BlockPos[] at = new BlockPos[1];
			session.onServer(server -> {
				ServerLevel level = server.overworld();
				at[0] = session.player().blockPosition().east(4);
				BlockPos foot = at[0].east(8);
				for (int up = 0; up < HIGH; up++) level.setBlockAndUpdate(foot.above(up), Blocks.STONE.defaultBlockState());
				level.setBlockAndUpdate(foot.above(HIGH), Main.PUBLIC_MAILBOX_BLOCK.defaultBlockState());
				idle[0] = EntityTypes.VILLAGER.create(level, EntitySpawnReason.COMMAND);
				idle[0].snapTo(at[0].getX() + 0.5, at[0].getY(), at[0].getZ() + 1.5, 0F, 0F);
				level.addFreshEntity(idle[0]);
			});
			session.waitTicks(120);
			session.onServer(server -> {
				ServerLevel level = server.overworld();
				check(idle[0].isAlive(), "the villager died: the scene is wrong");
				check(idle[0].getBrain().getMemory(MemoryModuleType.POTENTIAL_JOB_SITE).isEmpty() && idle[0].getBrain().getMemory(MemoryModuleType.JOB_SITE).isEmpty(),
					"a villager was hired by a public mailbox on top of a pillar they cannot climb");
				// Four others to choose from, further off than the one beside them.
				BlockPos beside = idle[0].blockPosition().north();
				level.setBlockAndUpdate(beside, Main.PUBLIC_MAILBOX_BLOCK.defaultBlockState());
				level.setBlockAndUpdate(beside.north(9), Blocks.COMPOSTER.defaultBlockState());
				level.setBlockAndUpdate(beside.west(9), Blocks.LOOM.defaultBlockState());
				level.setBlockAndUpdate(beside.south(9), Blocks.BARREL.defaultBlockState());
				level.setBlockAndUpdate(beside.offset(-6, 0, 6), Blocks.LECTERN.defaultBlockState());
			});
			session.waitTicks(300);
			session.onServer(server -> check(idle[0].getVillagerData().profession().is(Main.MAIL_PERSON_KEY),
				"a villager beside a public mailbox became " + idle[0].getVillagerData().profession().getRegisteredName()));
			System.out.println("[village-mail test] PASSED MailCarriersAreHired");
		});
	}

	private static void check(boolean ok, String complaint) {
		if (!ok) throw new AssertionError(complaint);
	}
}
