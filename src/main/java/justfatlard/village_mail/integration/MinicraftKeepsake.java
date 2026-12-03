package justfatlard.village_mail.integration;

import com.mojang.serialization.MapCodec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FlowerPotBlock;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

import java.lang.reflect.Method;

/**
 * A post office's keepsake: with Minicraft installed, one of the two potted plants flanking the
 * counter is a miniature mailbox instead; without it, both plants stay. Every post office keeps
 * its pots at the same spots.
 *
 * <p>Minicraft is reached by reflection, through its {@code DreamMiniatures.standAt}, which takes
 * only vanilla types: no build dependency either way.
 */
public final class MinicraftKeepsake implements StructureProcessor {
	public static final MinicraftKeepsake INSTANCE = new MinicraftKeepsake();
	public static final MapCodec<MinicraftKeepsake> CODEC = MapCodec.unit(INSTANCE);

	/** The one of every post office's two potted plants that is swapped, in the template's own coordinates. */
	private static final BlockPos POT = new BlockPos(2, 1, 2);
	private static final String MAILBOX = "template:village-mail:structure/dream/mailbox.nbt";
	private static final String MINICRAFT = "minicraft-justfatlard";

	private static final Logger LOG = LoggerFactory.getLogger("village-mail");
	private static Method standAt;
	private static boolean missing;

	private MinicraftKeepsake() {}

	@Override
	public StructureTemplate.StructureBlockInfo processBlock(LevelReader level, BlockPos offset, BlockPos pivot, BlockPos local,
			StructureTemplate.StructureBlockInfo current, StructurePlaceSettings settings) {
		if (!local.equals(POT) || !(current.state().getBlock() instanceof FlowerPotBlock) || !(level instanceof LevelAccessor accessor)) return current;
		Method stand = standAt();
		if (stand == null) return current;
		try {
			stand.invoke(null, accessor, current.pos(), MAILBOX);
		} catch (ReflectiveOperationException e) {
			LOG.warn("Minicraft could not stand a post office's keepsake", e);
			return current;
		}
		return new StructureTemplate.StructureBlockInfo(current.pos(), Blocks.AIR.defaultBlockState(), null);
	}

	@Override
	public MapCodec<? extends StructureProcessor> codec() {
		return CODEC;
	}

	private static synchronized Method standAt() {
		if (standAt != null || missing) return standAt;
		if (!FabricLoader.getInstance().isModLoaded(MINICRAFT)) {
			missing = true;
			return null;
		}
		try {
			standAt = Class.forName("justfatlard.minicraft.dream.DreamMiniatures").getMethod("standAt",
				LevelAccessor.class, BlockPos.class, String.class);
		} catch (ReflectiveOperationException e) {
			LOG.warn("Minicraft is installed but has no way to stand a miniature; post offices keep their plants", e);
			missing = true;
		}
		return standAt;
	}
}
