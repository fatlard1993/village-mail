package justfatlard.village_mail.integration;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.core.BlockPos;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Integration with the Village Builder mod.
 *
 * Registers biome-specific post office templates as buildable village structures.
 * Uses registerTemplatePersistent() so material requirements are auto-derived
 * from the NBT block composition, and registrations survive world reloads.
 *
 * Actual API surface targeted:
 *   justfatlard.village_builder.api.VillageBuilderAPI
 *   justfatlard.village_builder.village.VillageNeedsAnalyzer$VillageNeed
 *   justfatlard.village_builder.building.StructureType$MaterialRequirement
 */
public class VillageBuilderIntegration {
	private static final Logger LOGGER = LoggerFactory.getLogger("village-mail");

	private static boolean reflectionInitialized = false;
	private static boolean available = false;
	private static boolean takesGifts = false;

	// VillageBuilderAPI methods
	private static Method cachedRegisterTemplatePersistentMethod;  // (Identifier, String, Set<VillageNeed>, List<MaterialRequirement>, Set<String>, int)
	private static Method cachedVillageAtMethod;                   // (ServerLevel, BlockPos) -> UUID
	private static Method cachedVillagesMethod;                    // (ServerLevel) -> Map<UUID, BlockPos>
	private static Method cachedDonateMethod;                      // (ServerLevel, UUID, List<ItemStack>) -> boolean
	private static Method cachedDescribeGiftMethod;                // (ServerLevel, UUID, ItemStack) -> Component
	private static Method cachedStandingForMethod;                 // (ItemStack) -> double
	private static Method cachedGetConstructionStatusMethod;       // (ServerLevel, BlockPos) -> Component

	// VillageNeed enum
	private static Object cachedNeedProfession;  // VillageNeed.PROFESSION
	private static Object cachedNeedProsperity;  // VillageNeed.PROSPERITY

	// MaterialRequirement constructor
	private static Constructor<?> cachedMaterialReqConstructor;  // (Item, int)

	/**
	 * Initialize reflection caches. Safe to call multiple times; only runs once.
	 */
	private static void initReflection() {
		if (reflectionInitialized) return;
		reflectionInitialized = true;

		if (!FabricLoader.getInstance().isModLoaded("village-builder")) {
			LOGGER.info("Village Builder not found, integration unavailable");
			return;
		}

		try {
			Class<?> apiClass = Class.forName("justfatlard.village_builder.api.VillageBuilderAPI");

			// VillageNeed enum
			@SuppressWarnings("unchecked")
			Class<Enum<?>> needEnum = (Class<Enum<?>>) Class.forName(
				"justfatlard.village_builder.village.VillageNeedsAnalyzer$VillageNeed");
			cachedNeedProfession = Enum.valueOf((Class) needEnum, "PROFESSION");
			cachedNeedProsperity = Enum.valueOf((Class) needEnum, "PROSPERITY");

			// MaterialRequirement record
			Class<?> matReqClass = Class.forName(
				"justfatlard.village_builder.building.StructureType$MaterialRequirement");
			cachedMaterialReqConstructor = matReqClass.getDeclaredConstructor(Item.class, int.class);

			cachedRegisterTemplatePersistentMethod = apiClass.getMethod("registerTemplatePersistent",
				Identifier.class, String.class, Set.class, List.class, Set.class, int.class);

			cachedGetConstructionStatusMethod = apiClass.getMethod("getConstructionStatus",
				ServerLevel.class, BlockPos.class);

			available = true;
			LOGGER.info("Village Builder integration available");

			cachedVillageAtMethod = apiClass.getMethod("villageAt", ServerLevel.class, BlockPos.class);
			cachedVillagesMethod = apiClass.getMethod("villages", ServerLevel.class);
			cachedDonateMethod = apiClass.getMethod("donate", ServerLevel.class, UUID.class, List.class);
			cachedDescribeGiftMethod = apiClass.getMethod("describeGift", ServerLevel.class, UUID.class, ItemStack.class);
			cachedStandingForMethod = apiClass.getMethod("standingFor", ItemStack.class);
			takesGifts = true;
		} catch (NoSuchMethodException e) {
			LOGGER.warn("This Village Builder is too old to be given donations: {}", e.getMessage());
		} catch (ClassNotFoundException e) {
			LOGGER.error("Village Builder API not found (wrong version?): {}", e.getMessage());
		} catch (Exception e) {
			LOGGER.error("Failed to initialize Village Builder reflection: {}", e.getMessage(), e);
		}
	}

	/**
	 * Whether the Village Builder donation path is usable (mod loaded and its API
	 * resolved via reflection). UI entry points that only make sense with a live
	 * donation target must check this, not just isModLoaded.
	 */
	public static boolean isAvailable() {
		initReflection();
		return takesGifts;
	}

	/**
	 * Register village-mail structures with Village Builder.
	 * Each biome variant carries its biome preference so the builder picks the
	 * right style for the village; fallback materials cover NBT analysis failure.
	 */
	public static void registerStructures() {
		initReflection();
		if (!available) return;

		LOGGER.info("Village Builder found, registering post office structures...");

		try {
			List<Object> postOfficeFallback = List.of(
				cachedMaterialReqConstructor.newInstance(Items.STONE, 160),
				cachedMaterialReqConstructor.newInstance(Items.OAK_LOG, 80),
				cachedMaterialReqConstructor.newInstance(Items.OAK_PLANKS, 64),
				cachedMaterialReqConstructor.newInstance(Items.GLASS, 32),
				cachedMaterialReqConstructor.newInstance(Items.IRON_INGOT, 16)
			);

			// PROFESSION (mail person workstation) + PROSPERITY (community building)
			Set<Object> postOfficeNeeds = Set.of(cachedNeedProfession, cachedNeedProsperity);

			String[] biomes = {"plains", "desert", "savanna", "taiga", "snowy"};
			for (String biome : biomes) {
				cachedRegisterTemplatePersistentMethod.invoke(null,
					Identifier.fromNamespaceAndPath("village-mail", "post_office_" + biome),
					formatName(biome) + " Post Office",
					postOfficeNeeds,
					postOfficeFallback,
					Set.of(biome),
					5  // clearance size
				);
				LOGGER.info("Registered {} post office (biome: {})", biome, biome);
			}

			List<Object> mailboxFallback = List.of(
				cachedMaterialReqConstructor.newInstance(Items.OAK_LOG, 12),
				cachedMaterialReqConstructor.newInstance(Items.IRON_INGOT, 4)
			);

			// Public mailbox: PROSPERITY need (village atmosphere), any biome
			cachedRegisterTemplatePersistentMethod.invoke(null,
				Identifier.fromNamespaceAndPath("village-mail", "public_mailbox"),
				"Public Mailbox",
				Set.of(cachedNeedProsperity),
				mailboxFallback,
				Set.of(),  // empty = all biomes
				2  // clearance size
			);
			LOGGER.info("Registered public mailbox (all biomes)");

			LOGGER.info("Successfully registered {} structures with Village Builder", biomes.length + 1);

		} catch (Exception e) {
			LOGGER.error("Failed to register with Village Builder: {}", e.getMessage(), e);
		}
	}

	private static String formatName(String type) {
		return type.substring(0, 1).toUpperCase() + type.substring(1);
	}

	/** The village a place belongs to, or null if none there has a Builder's Table. */
	public static UUID villageAt(ServerLevel world, BlockPos pos) {
		return isAvailable() ? (UUID) call(cachedVillageAtMethod, world, pos) : null;
	}

	/** Every village with a Builder's Table in this world, loaded or not, and where its table stands. */
	@SuppressWarnings("unchecked")
	public static Map<UUID, BlockPos> villages(ServerLevel world) {
		Object villages = isAvailable() ? call(cachedVillagesMethod, world) : null;
		return villages != null ? (Map<UUID, BlockPos>) villages : Map.of();
	}

	public static boolean villageStands(ServerLevel world, UUID village) {
		return villages(world).containsKey(village);
	}

	/** Gives items to a village, which keeps all of them. False, with nothing taken, if it is gone. */
	public static boolean donate(ServerLevel world, UUID village, List<ItemStack> items) {
		return isAvailable() && Boolean.TRUE.equals(call(cachedDonateMethod, world, village, items));
	}

	/** What a village would make of a gift, or null if it is gone. */
	public static Component describeGift(ServerLevel world, UUID village, ItemStack gift) {
		return isAvailable() ? (Component) call(cachedDescribeGiftMethod, world, village, gift) : null;
	}

	/** The village standing a gift is good for, which is what taking it out of a Builder's Table costs. */
	public static double standingFor(ItemStack gift) {
		return isAvailable() && call(cachedStandingForMethod, gift) instanceof Double standing ? standing : 0;
	}

	private static Object call(Method method, Object... arguments) {
		try {
			return method.invoke(null, arguments);
		} catch (Exception e) {
			LOGGER.error("Village Builder's {} failed", method.getName(), e);
			return null;
		}
	}

	/**
	 * Get construction status text from Village Builder.
	 *
	 * @return Component describing current construction, or null if none
	 */
	public static Component getConstructionStatus(ServerLevel world, BlockPos villagePos) {
		initReflection();
		if (!available) {
			return null;
		}

		try {
			return (Component) cachedGetConstructionStatusMethod.invoke(null, world, villagePos);
		} catch (Exception e) {
			return null;
		}
	}
}
