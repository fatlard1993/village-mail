package justfatlard.village_mail;

import justfatlard.pandorical.api.BlockRegistration;
import justfatlard.pandorical.api.ItemRegistration;
import justfatlard.pandorical.api.PandoricalApi;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.world.entity.npc.villager.Villager;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Items;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.trading.TradeSet;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.ai.village.poi.PoiType;

import java.util.Set;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;

import com.google.common.collect.ImmutableSet;

import justfatlard.village_mail.block.MailboxBlock;
import justfatlard.village_mail.block.MailboxBlockEntity;
import justfatlard.village_mail.block.PublicMailboxBlock;
import justfatlard.village_mail.block.PublicMailboxBlockEntity;
import justfatlard.village_mail.mail.ArenaPost;
import justfatlard.village_mail.mail.MailDeliveryManager;
import justfatlard.village_mail.mail.PlayerMailStorage;
import justfatlard.village_mail.mail.Sealed;
import justfatlard.village_mail.pandorical.MailHud;
import justfatlard.village_mail.pandorical.MailScreens;
import justfatlard.village_mail.integration.VillageBuilderIntegration;
import justfatlard.village_mail.integration.VillageQuestsIntegration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.minecraft.world.entity.ai.village.poi.PoiTypes;
public class Main implements ModInitializer {
	private static final Logger LOGGER = LoggerFactory.getLogger("village-mail");
	public static final String MOD_ID = "village-mail";

	public static final Identifier MAILBOX_ID = Identifier.fromNamespaceAndPath(MOD_ID, "mailbox");
	public static final Identifier PUBLIC_MAILBOX_ID = Identifier.fromNamespaceAndPath(MOD_ID, "public_mailbox");
	public static final Identifier MAIL_PERSON_ID = Identifier.fromNamespaceAndPath(MOD_ID, "mail_person");

	public static final ResourceKey<Block> MAILBOX_BLOCK_KEY = ResourceKey.create(Registries.BLOCK, MAILBOX_ID);
	public static final ResourceKey<Item> MAILBOX_ITEM_KEY = ResourceKey.create(Registries.ITEM, MAILBOX_ID);
	public static final ResourceKey<Block> PUBLIC_MAILBOX_BLOCK_KEY = ResourceKey.create(Registries.BLOCK, PUBLIC_MAILBOX_ID);
	public static final ResourceKey<Item> PUBLIC_MAILBOX_ITEM_KEY = ResourceKey.create(Registries.ITEM, PUBLIC_MAILBOX_ID);
	public static final ResourceKey<PoiType> PUBLIC_MAILBOX_POI_KEY = ResourceKey.create(Registries.POINT_OF_INTEREST_TYPE, PUBLIC_MAILBOX_ID);
	public static final ResourceKey<VillagerProfession> MAIL_PERSON_KEY = ResourceKey.create(Registries.VILLAGER_PROFESSION, MAIL_PERSON_ID);

	// Personal mailbox: player-owned, not a job site
	public static final MailboxBlock MAILBOX_BLOCK = new MailboxBlock(
		BlockBehaviour.Properties.of()
			.setId(MAILBOX_BLOCK_KEY)
			.strength(2.5f)
			// A wooden box on a wooden post, with a painted tin lid and front: wood is most of it,
			// and wood is what it is drawn crumbling into.
			.sound(BlockSoundSets.WOOD)
			.noOcclusion()
			// Solid, said outright. Worked out from the collision box otherwise - an average
			// of the three sides against 0.72917 - and a mailbox comes to 0.625, so flowing
			// water counted it as something to wash away. The mail itself was never at risk,
			// since PlayerMailStorage keeps it in the world's data and not in the box; what
			// went was the box somebody put there.
			.forceSolidOn()
	);

	// Public mailbox: primary job site for the mail person
	public static final PublicMailboxBlock PUBLIC_MAILBOX_BLOCK = new PublicMailboxBlock(
		BlockBehaviour.Properties.of()
			.setId(PUBLIC_MAILBOX_BLOCK_KEY)
			.strength(3.0f)
			// A painted iron post box: iron's own sound, as a block of iron or iron bars make.
			.sound(BlockSoundSets.IRON)
			.noOcclusion()
			// The same, and the same reason: see the personal mailbox above.
			.forceSolidOn()
	);

	public static BlockEntityType<MailboxBlockEntity> MAILBOX_BLOCK_ENTITY;
	public static BlockEntityType<PublicMailboxBlockEntity> PUBLIC_MAILBOX_BLOCK_ENTITY;

	public static final BlockItem MAILBOX_ITEM = new BlockItem(
		MAILBOX_BLOCK,
		new Item.Properties().setId(MAILBOX_ITEM_KEY)
	);
	public static final BlockItem PUBLIC_MAILBOX_ITEM = new BlockItem(
		PUBLIC_MAILBOX_BLOCK,
		new Item.Properties().setId(PUBLIC_MAILBOX_ITEM_KEY)
	);

	public static PoiType PUBLIC_MAILBOX_POI;

	public static VillagerProfession MAIL_PERSON;

	public static final MailDeliveryManager MAIL_MANAGER = new MailDeliveryManager();

	@Override
	public void onInitialize() {
		// Mirror the mailboxes into Pandorical's content registry. Each stands in as a block of its
		// own sound, the wooden one as planks and the iron one as a block of iron, so the client's
		// steps and breaks sound as the server's do. Hardness and tool come from the real blocks.
		PandoricalApi.content().registerBlock(MOD_ID + ":mailbox", new BlockRegistration()
			.baseBlock("minecraft:oak_planks")
			.property("facing")
			.interactive()
			.model(MOD_ID + ":block/mailbox"));
		PandoricalApi.content().registerBlock(MOD_ID + ":public_mailbox", new BlockRegistration()
			.baseBlock("minecraft:iron_block")
			.property("facing")
			.interactive()
			.model(MOD_ID + ":block/public_mailbox"));
		PandoricalApi.content().registerItem(MOD_ID + ":mailbox", new ItemRegistration()
			.model(MOD_ID + ":block/mailbox"));
		PandoricalApi.content().registerItem(MOD_ID + ":public_mailbox", new ItemRegistration()
			.model(MOD_ID + ":block/public_mailbox"));
		PandoricalApi.content().registerModAssets(MOD_ID);

		Registry.register(BuiltInRegistries.STRUCTURE_PROCESSOR, Identifier.fromNamespaceAndPath(MOD_ID, "minicraft_keepsake"),
			justfatlard.village_mail.integration.MinicraftKeepsake.CODEC);
		Registry.register(BuiltInRegistries.BLOCK, MAILBOX_ID, MAILBOX_BLOCK);
		Registry.register(BuiltInRegistries.BLOCK, PUBLIC_MAILBOX_ID, PUBLIC_MAILBOX_BLOCK);

		MAILBOX_BLOCK_ENTITY = Registry.register(
			BuiltInRegistries.BLOCK_ENTITY_TYPE,
			MAILBOX_ID,
			FabricBlockEntityTypeBuilder.create(MailboxBlockEntity::new, MAILBOX_BLOCK).build()
		);
		PUBLIC_MAILBOX_BLOCK_ENTITY = Registry.register(
			BuiltInRegistries.BLOCK_ENTITY_TYPE,
			PUBLIC_MAILBOX_ID,
			FabricBlockEntityTypeBuilder.create(PublicMailboxBlockEntity::new, PUBLIC_MAILBOX_BLOCK).build()
		);

		Registry.register(BuiltInRegistries.ITEM, MAILBOX_ID, MAILBOX_ITEM);
		Registry.register(BuiltInRegistries.ITEM, PUBLIC_MAILBOX_ID, PUBLIC_MAILBOX_ITEM);

		PUBLIC_MAILBOX_POI = PoiTypes.register(
			PUBLIC_MAILBOX_POI_KEY,
			ImmutableSet.copyOf(PUBLIC_MAILBOX_BLOCK.getStateDefinition().getPossibleStates()),
			1,  // ticket count (villagers that can use it)
			1   // how near counts as having walked to it, not how far off it is looked for
		).value();
		LOGGER.info("Registered POI: " + PUBLIC_MAILBOX_ID);

		MAIL_PERSON = Registry.register(
			BuiltInRegistries.VILLAGER_PROFESSION,
			MAIL_PERSON_ID,
			new VillagerProfession(
				Component.translatable("entity.minecraft.villager." + MOD_ID + ".mail_person"),
				entry -> entry.is(PUBLIC_MAILBOX_POI_KEY),
				entry -> entry.is(PUBLIC_MAILBOX_POI_KEY),
				ImmutableSet.of(),
				ImmutableSet.of(),
				SoundEvents.VILLAGER_WORK_LIBRARIAN,
				buildTradeTable()
			)
		);
		LOGGER.info("Registered profession: " + MAIL_PERSON_ID + " with POI: " + PUBLIC_MAILBOX_POI);

		ServerTickEvents.END_SERVER_TICK.register(MAIL_MANAGER::tick);
		ServerTickEvents.END_SERVER_TICK.register(Sealed::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			MAIL_MANAGER.reset();
			ArenaPost.get().clear();
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> Sealed.clear());

		// Into or out of a PvP Dimensions arena: the arena's post is left behind, and a mail
		// screen still open is shut on this side of the line, where its attachment is dealt
		// with by where the screen was opened. See ArenaPost and MailScreens.
		ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register((player, from, to) -> {
			if (!ArenaPost.isArena(from) && !ArenaPost.isArena(to)) return;
			ArenaPost.get().leave(player.getUUID());
			MailScreens.crossedArenaLine(player);
			MailHud.updateUnreadCount(player);
		});

		// Zombification runs after the death event, so the obituary has to be told
		// the "dead" villager is coming back. See MailDeliveryManager.convertedNotDead.
		ServerLivingEntityEvents.MOB_CONVERSION.register((previous, converted, params) -> {
			if (previous instanceof Villager villager) {
				MAIL_MANAGER.noteConverted(villager.getUUID());
			}
		});

		ServerLivingEntityEvents.AFTER_DEATH.register((entity, damageSource) -> {
			if (entity instanceof Villager villager && !villager.level().isClientSide()) {
				var server = villager.level().getServer();
				if (server != null) {
					MAIL_MANAGER.sendObituaries(villager, damageSource, server);
				}
			}
		});

		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			// Pandorical's capability handshake (HelloC2S) completes shortly after JOIN,
			// not before; a short delay avoids a no-op HUD push racing the handshake.
			var joiningPlayer = handler.getPlayer();
			MAIL_MANAGER.scheduleDelayed(server, 20, () -> MailHud.updateUnreadCount(joiningPlayer));
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			MailScreens.onPlayerDisconnect(handler.getPlayer().getUUID());
			MailHud.onPlayerDisconnect(handler.getPlayer().getUUID());
			Sealed.forget(handler.getPlayer().getUUID());
		});

		// Registration order matters:
		// 1. PlayerMailStorage first: screen action handlers call PlayerMailStorage.get()
		// 2. MailScreens handlers before any screen is opened
		// 3. VillageStructureInjector before world gen
		// 4. VQ init after MailScreens: VQ's MailSystemIntegration may send mail back
		PlayerMailStorage.init();
		justfatlard.village_mail.mail.VillageBulletin.init();
		justfatlard.village_mail.mail.VillageParcels.init();

		MailScreens.registerHandlers();

		VillageStructureInjector.register();

		VillageBuilderIntegration.registerStructures();

		VillageQuestsIntegration.init();

		// Beside the ender chest, the other box that is yours wherever it stands.
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(output ->
			output.insertAfter(Items.ENDER_CHEST, MAILBOX_ITEM, PUBLIC_MAILBOX_ITEM));

		LOGGER.info("Loaded Village Mail mod");
	}

	// Trades are data-driven: each level's ResourceKey<TradeSet> resolves from
	// data/village-mail/trade_set/mail_person/level_N.json, which pulls
	// villager_trade/mail_person/N/*.json entries via the matching tag file.
	private static Int2ObjectMap<ResourceKey<TradeSet>> buildTradeTable() {
		Int2ObjectMap<ResourceKey<TradeSet>> map = new Int2ObjectOpenHashMap<>();
		for (int level = 1; level <= 5; level++) {
			map.put(level, ResourceKey.create(
				Registries.TRADE_SET,
				Identifier.fromNamespaceAndPath(MOD_ID, "mail_person/level_" + level)
			));
		}
		return map;
	}
}
