package justfatlard.village_mail.integration;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;

import java.lang.reflect.Method;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Integration with Village Quests mod.
 *
 * All interaction is reflection-based so village-mail compiles and runs
 * without village-quests on the classpath.  Targets the public API surface:
 *
 *   justfatlard.village_quests.api.VillageQuestsAPI
 *   justfatlard.village_quests.api.QuestRegistry
 *   justfatlard.village_quests.api.DialogueRegistry
 *   justfatlard.village_quests.manager.RecentActionsMemory
 *   justfatlard.village_quests.integration.MailSystemIntegration
 */
public class VillageQuestsIntegration {
    private static final Logger LOGGER = LoggerFactory.getLogger("village-mail");
    private static final String VILLAGE_QUESTS_MOD_ID = "village-quests-justfatlard";
    private static boolean isLoaded = false;


    /** On the player and not the villager, so each player hears it told once, and it is still told after a restart. */
    private static final String TOLD_OF_THE_LETTER = "village-mail.told_of_the_letter";
    private static boolean reflectionInitialized = false;
    private static boolean reflectionAvailable = false;

    // VillageQuestsAPI
    private static Method cachedModifyReputationMethod;   // static: (ServerPlayer, BlockPos, int, String) -> boolean

    /** static: (ServerPlayer, BlockPos, int points, int most) -> boolean; null if this Village Quests keeps no count of what is owed. */
    private static Method cachedGiveSuppliesMethod;

    // RecentActionsMemory
    private static Method cachedGetVillageNameMethod;     // static: (BlockPos) -> String
    private static Method cachedKnowsVillageMethod;       // static: (ServerPlayer, BlockPos) -> boolean
    private static Method cachedRecordActionMethod;       // static: (ServerPlayer, ActionType, BlockPos, String) -> void
    private static Object cachedGiftGivenAction;          // enum constant GIFT_GIVEN

    // QuestRegistry

    // DialogueRegistry.DialogueBuilder
    private static Class<?> cachedDialogueBuilderClass;
    private static Class<?> cachedDialogueHandlerInterface;
    private static Method cachedBuilderAddOptionMethod;   // (String, String, int, int, DialogueHandler) -> DialogueBuilder
    private static Method cachedBuilderRegisterMethod;    // (String) -> void

    // MailSystemIntegration (VQ side)
    private static Method cachedSendLetterFromVillagerMethod; // static: (MinecraftServer, UUID, String, String, String) -> void

    // VillagerMemory (optional: persistent tracking across restarts)
    private static Method cachedRecordMemoryMethod;   // static: (UUID, MemoryType) -> void
    private static Object cachedSecretKeptEnum;        // MemoryType.SECRET_KEPT

    /**
     * Initialize cached reflection references.  Safe to call multiple times; only runs once.
     */
    @SuppressWarnings("unchecked")
    private static void initReflection() {
        if (reflectionInitialized) return;
        reflectionInitialized = true;

        try {
            // --- VillageQuestsAPI ---
            Class<?> apiClass = Class.forName("justfatlard.village_quests.api.VillageQuestsAPI");
            cachedModifyReputationMethod = apiClass.getMethod("modifyPlayerReputation",
                ServerPlayer.class, BlockPos.class, int.class, String.class);

            // --- RecentActionsMemory ---
            Class<?> memoryClass = Class.forName("justfatlard.village_quests.manager.RecentActionsMemory");
            Class<?> actionTypeEnum = Class.forName("justfatlard.village_quests.manager.RecentActionsMemory$ActionType");
            cachedRecordActionMethod = memoryClass.getMethod("recordAction",
                ServerPlayer.class, actionTypeEnum, BlockPos.class, String.class);
            cachedGiftGivenAction = Enum.valueOf((Class<Enum>) actionTypeEnum, "GIFT_GIVEN");

            // --- DialogueRegistry.DialogueBuilder ---
            cachedDialogueBuilderClass = Class.forName("justfatlard.village_quests.api.DialogueRegistry$DialogueBuilder");
            cachedDialogueHandlerInterface = Class.forName("justfatlard.village_quests.api.DialogueRegistry$DialogueHandler");
            cachedBuilderAddOptionMethod = cachedDialogueBuilderClass.getMethod("addOption",
                String.class, String.class, int.class, int.class, cachedDialogueHandlerInterface);
            cachedBuilderRegisterMethod = cachedDialogueBuilderClass.getMethod("register", String.class);

            // --- MailSystemIntegration (VQ side) ---
            Class<?> mailIntegrationClass = Class.forName("justfatlard.village_quests.integration.MailSystemIntegration");
            cachedSendLetterFromVillagerMethod = mailIntegrationClass.getMethod("sendLetterFromVillager",
                MinecraftServer.class, UUID.class, String.class, String.class, String.class);

            reflectionAvailable = true;
            LOGGER.info("Village Quests reflection cache initialized");
        } catch (Exception e) {
            LOGGER.error("Failed to initialize Village Quests reflection: {}", e.getMessage(), e);
        }

        try {
            Class<?> apiClass = Class.forName("justfatlard.village_quests.api.VillageQuestsAPI");
            cachedGetVillageNameMethod = apiClass.getMethod("getVillageName", BlockPos.class);
            cachedKnowsVillageMethod = apiClass.getMethod("knowsVillage", ServerPlayer.class, BlockPos.class);
        } catch (Exception e) {
            LOGGER.warn("This Village Quests cannot say which villages a player knows: {}", e.getMessage());
        }

        try {
            cachedGiveSuppliesMethod = Class.forName("justfatlard.village_quests.api.VillageQuestsAPI")
                .getMethod("giveSupplies", ServerPlayer.class, BlockPos.class, int.class, int.class);
        } catch (ReflectiveOperationException e) {
            LOGGER.warn("This Village Quests keeps no count of supplies owed, so a gift pays nothing off");
        }

        // VillagerMemory reflection (optional: persists deep confession across restarts)
        try {
            @SuppressWarnings("unchecked")
            Class<?> villagerMemoryClass = Class.forName("justfatlard.village_quests.quest.VillagerMemory");
            Class<?> memoryTypeEnum = Class.forName("justfatlard.village_quests.quest.VillagerMemory$MemoryType");
            cachedRecordMemoryMethod = villagerMemoryClass.getMethod("recordMemory", UUID.class, memoryTypeEnum);
            cachedSecretKeptEnum = Enum.valueOf((Class<Enum>) memoryTypeEnum, "SECRET_KEPT");
            LOGGER.debug("VillagerMemory reflection available; deep confession will persist across restarts");
        } catch (Exception e) {
            LOGGER.debug("VillagerMemory not available; deep confession tracking is session-only");
        }
    }

    /**
     * Initialize integration if Village Quests is present.
     */
    public static void init() {
        if (FabricLoader.getInstance().isModLoaded(VILLAGE_QUESTS_MOD_ID)) {
            isLoaded = true;
            initReflection();
            if (reflectionAvailable) {
                // Session-side: a singleplayer world after this one runs in the same JVM.
                registerQuestsAndDialogues();
                LOGGER.info("Village Quests integration enabled!");
            }
        } else {
            LOGGER.info("Village Quests not found, integration disabled");
        }
    }

    /**
     * Check if Village Quests is loaded.
     */
    public static boolean isVillageQuestsLoaded() {
        return isLoaded;
    }

    // ========================================================================
    // Registration
    // ========================================================================

    private static void registerQuestsAndDialogues() {
        try {
            registerMailDialogues();
        } catch (Exception e) {
            LOGGER.error("Failed to integrate with Village Quests: {}", e.getMessage(), e);
        }
    }

    /**
     * Register dialogue options for the mail_person profession using DialogueBuilder.
     * Handlers receive (Villager, ServerPlayer, String) via the
     * DialogueHandler functional interface.
     */
    private static void registerMailDialogues() throws Exception {
        Object builder = cachedDialogueBuilderClass.getDeclaredConstructor().newInstance();

        // --- "Do you have any mail for me?" (any reputation) ---
        Object checkMailHandler = createDialogueHandler((villager, player, optionId) -> {
            // Whatever the post is holding changes hands here, mailbox or none. In a PvP Dimensions
            // arena, the arena's own post, which holds nothing and only counts the arena's letters.
            justfatlard.village_mail.mail.Letters letters = justfatlard.village_mail.mail.ArenaPost.letters(player);
            letters.collectPending(player.getUUID());
            int unreadCount = letters.getUnreadCount(player.getUUID());
            if (unreadCount > 0) {
                return Component.translatable("village-mail.quest.check_mail.has_mail", unreadCount)
                    .withStyle(ChatFormatting.GREEN);
            } else {
                return Component.translatable("village-mail.quest.check_mail.no_mail")
                    .withStyle(ChatFormatting.GRAY);
            }
        });

        // --- "I'd like to send a package" (reputation >= 10) ---
        Object sendPackageHandler = createDialogueHandler((villager, player, optionId) ->
            Component.translatable("village-mail.quest.send_package.how").withStyle(ChatFormatting.YELLOW));

        // --- "How's the mail route today?" (reputation >= 25) ---
        // Literal strings by design: randomized NPC personality lines, not UI chrome.
        // Translation keys per banter line would defeat the variety.
        Object mailRouteHandler = createDialogueHandler((villager, player, optionId) -> {
            if (villager.level() instanceof ServerLevel sw) {
                long timeOfDay = sw.getGameTime() % 24000;
                if (sw.isThundering()) return Component.literal("I'm not going out in that storm! The letters can wait.").withStyle(ChatFormatting.YELLOW);
                if (sw.isRaining()) return Component.literal("It's so wet today! I wrapped all the letters in leather.").withStyle(ChatFormatting.WHITE);
                if (timeOfDay >= 13000) return Component.literal("I finished after dark today. There were zombies everywhere!").withStyle(ChatFormatting.GRAY);
                if (timeOfDay < 4000) return Component.literal("It's a lovely morning for delivering letters!").withStyle(ChatFormatting.WHITE);

                // Biome flavor, 40% chance
                if (java.util.concurrent.ThreadLocalRandom.current().nextDouble() < 0.40) {
                    String biomePath = sw.getBiome(villager.blockPosition()).unwrapKey()
                        .map(k -> k.identifier().getPath()).orElse("");
                    if (biomePath.contains("desert")) return Component.literal("The sand gets into all the letters here! I have to wrap them twice.").withStyle(ChatFormatting.WHITE);
                    if (biomePath.contains("taiga") || biomePath.contains("snowy") || biomePath.contains("ice"))
                        return Component.literal("It's so cold that the ink freezes! I keep the letters inside my coat.").withStyle(ChatFormatting.WHITE);
                    if (biomePath.contains("jungle") || biomePath.contains("bamboo"))
                        return Component.literal("It's so damp in the jungle that the paper goes curly.").withStyle(ChatFormatting.WHITE);
                    if (biomePath.contains("swamp") || biomePath.contains("mangrove"))
                        return Component.literal("I dropped a letter in the swamp last week. I had to write to say sorry!").withStyle(ChatFormatting.WHITE);
                }
            }
            String[] responses = {
                "I've been so busy today! A wolf chased me twice.",
                "It's been quiet today. I only met one zombie.",
                "My feet hurt! I've been walking since sunrise.",
                "I always look out for pillagers when I'm walking between villages.",
                "The wind blew a letter out of my hand today. I had to chase it!",
                "I haven't had many letters to carry this week. Why don't you write one?",
                "Somebody left some bread by a mailbox for me this morning. That was so kind!"
            };
            return Component.literal(responses[(int)(java.util.concurrent.ThreadLocalRandom.current().nextDouble() * responses.length)])
                .withStyle(ChatFormatting.WHITE);
        });

        // --- "You ever get tired of carrying other people's words?" (reputation >= 50) ---
        Object weightOfMailHandler = createDialogueHandler((villager, player, optionId) -> {
            String[] responses = {
                "I like carrying letters. Everybody's so happy when they get one!",
                "I once took a letter to somebody who'd moved away. I had to bring it all the way back.",
                "I never read the letters. But sometimes I can tell when it's a love letter!",
                "I once found a letter at the bottom of my bag that was a month late. I felt terrible!",
                "I don't like bringing letters back. It means that nobody was there to read them.",
                "Sometimes people cry when they read a letter. I always stay with them for a bit."
            };
            return Component.literal(responses[(int)(java.util.concurrent.ThreadLocalRandom.current().nextDouble() * responses.length)])
                .withStyle(ChatFormatting.GRAY).withStyle(ChatFormatting.ITALIC);
        });

        // --- Route gossip (rep 10+) ---
        Object routeGossipHandler = createDialogueHandler((villager, player, optionId) -> {
            String[] gossip = {
                "Everybody asks me for news! I'm the only one here who goes anywhere.",
                "I saw somebody's campfire last night, a long way from any village.",
                "I wish somebody would put more torches along the paths. It's dark out there!",
                "I met a wandering trader on my way here. One of the llamas spat at me!",
                "A farmer gave me a carrot this morning. I ate it on the way.",
                "I heard that another village was raided by pillagers. I hope they're all right.",
                "I walked past an old ruined portal today. I didn't stop!",
                "I got my feet wet crossing a river today. I need a boat!",
            };
            return Component.literal(gossip[java.util.concurrent.ThreadLocalRandom.current().nextInt(gossip.length)])
                .withStyle(ChatFormatting.GRAY).withStyle(ChatFormatting.ITALIC);
        });

        // --- Deep confession arc (rep 75+, once per player, persists across restarts) ---
        Object deepConfessionHandler = createDialogueHandler((villager, player, optionId) -> {
            UUID vid = villager.getUUID();

            if (player.addTag(TOLD_OF_THE_LETTER)) {
                // First time: the confession. Persist it.
                if (cachedRecordMemoryMethod != null && cachedSecretKeptEnum != null) {
                    try { cachedRecordMemoryMethod.invoke(null, vid, cachedSecretKeptEnum); } catch (Exception ignored) {}
                }
                return Component.literal("Can I tell you a secret? I opened somebody's letter once, years ago. It was a love letter. I closed it up again and delivered it, and I never told anybody.")
                    .withStyle(ChatFormatting.GRAY).withStyle(ChatFormatting.ITALIC);
            } else {
                return Component.literal("Please don't tell anybody that I opened that letter! I've never done it again.")
                    .withStyle(ChatFormatting.GRAY);
            }
        });

        // Option labels are translatable: the player's words, not NPC voice
        cachedBuilderAddOptionMethod.invoke(builder, "check_mail", Component.translatable("village-mail.dialogue.option.check_mail").getString(), 0, Integer.MAX_VALUE, checkMailHandler);
        cachedBuilderAddOptionMethod.invoke(builder, "send_package", Component.translatable("village-mail.dialogue.option.send_package").getString(), 10, Integer.MAX_VALUE, sendPackageHandler);
        // One question about the round, not four.
        //
        // These were four separate buttons - the route, the gossip, the weight of it, and a
        // confession - each unlocking at a higher reputation and none of them replacing the one
        // below, so a player who had earned the mailperson's trust was rewarded with a wall of
        // six choices. A conversation is not a menu.
        //
        // Now it is one question, asked the same way at every standing, and the bands decide
        // who answers it: the same lines, reached by knowing them better rather than by
        // collecting another button. Only one is ever eligible, so only one appears.
        String theRound = Component.translatable("village-mail.dialogue.option.the_round").getString();
        cachedBuilderAddOptionMethod.invoke(builder, "the_round", theRound, 10, 24, mailRouteHandler);
        cachedBuilderAddOptionMethod.invoke(builder, "the_round_gossip", theRound, 25, 49, routeGossipHandler);
        cachedBuilderAddOptionMethod.invoke(builder, "the_round_weight", theRound, 50, 74, weightOfMailHandler);
        cachedBuilderAddOptionMethod.invoke(builder, "the_round_deep", theRound, 75, Integer.MAX_VALUE, deepConfessionHandler);


        cachedBuilderRegisterMethod.invoke(builder, "mail_person");
    }

    /**
     * Create a DialogueHandler proxy from a typed lambda.
     * The DialogueHandler interface: Component handle(Villager, ServerPlayer, String)
     */
    private static Object createDialogueHandler(DialogueHandlerImpl handler) {
        return java.lang.reflect.Proxy.newProxyInstance(
            cachedDialogueHandlerInterface.getClassLoader(),
            new Class<?>[] { cachedDialogueHandlerInterface },
            (proxy, method, args) -> {
                if ("handle".equals(method.getName())) {
                    return handler.handle(
                        (Villager) args[0],
                        (ServerPlayer) args[1],
                        (String) args[2]
                    );
                }
                return null;
            }
        );
    }

    /**
     * Typed mirror of DialogueRegistry.DialogueHandler's signature.
     */
    @FunctionalInterface
    private interface DialogueHandlerImpl {
        Component handle(Villager villager, ServerPlayer player, String optionId);
    }

    // ========================================================================
    // Reputation
    // ========================================================================

    /** The name of the village at a place, or null if nothing has named it. */
    public static String villageName(BlockPos village) {
        return isLoaded ? (String) ask(cachedGetVillageNameMethod, village) : null;
    }

    /** Whether a player has been to a village or has standing there. False without Village Quests to say. */
    public static boolean knowsVillage(ServerPlayer player, BlockPos village) {
        return isLoaded && Boolean.TRUE.equals(ask(cachedKnowsVillageMethod, player, village));
    }

    private static Object ask(Method method, Object... arguments) {
        if (method == null) return null;
        try {
            return method.invoke(null, arguments);
        } catch (Exception e) {
            LOGGER.error("Village Quests' {} failed", method.getName(), e);
            return null;
        }
    }

    /** The most one gift earns, however much is in it. */
    private static final int MOST_PER_GIFT = 50;
    /** What each of a thing is worth, in standing, for a village to remark on it. */
    private static final double RARE = 5;

    /**
     * Thanks a player for a gift with standing in the village at a place: what taking the same
     * things out of its Builder's Table costs, rounded down, so giving them back never gains any. It pays
     * for what they took before it counts as a gift, and only a gift is held to {@link #MOST_PER_GIFT}.
     */
    public static void processDonationReputation(ServerLevel world, BlockPos village,
                                                 ServerPlayer donor, List<ItemStack> gift) {
        if (!isVillageQuestsLoaded() || gift.isEmpty()) return;
        initReflection();
        if (!reflectionAvailable) return;

        try {
            double earned = 0;
            boolean rare = false;
            for (ItemStack stack : gift) {
                if (stack.isEmpty()) continue;
                double standing = VillageBuilderIntegration.standingFor(stack);
                earned += standing;
                rare |= standing / stack.getCount() >= RARE;
            }
            // A hair over, since thirds and ninths of a point do not add up exactly.
            int reputation = (int) Math.min(Integer.MAX_VALUE, Math.floor(earned + 1e-9));
            if (reputation <= 0) return;

            if (cachedGiveSuppliesMethod != null) cachedGiveSuppliesMethod.invoke(null, donor, village, reputation, MOST_PER_GIFT);
            else cachedModifyReputationMethod.invoke(null, donor, village, Math.min(MOST_PER_GIFT, reputation), "donation");
            cachedRecordActionMethod.invoke(null, donor, cachedGiftGivenAction, village,
                String.format("Donated %d items to the village", gift.size()));
            donor.sendSystemMessage(Component.translatable(rare ? "village-mail.quest.donation.rare" : "village-mail.quest.donation.normal")
                .withStyle(ChatFormatting.GREEN), false);
            LOGGER.info("{} donated {} items, worth {} reputation", donor.getName().getString(), gift.size(), reputation);
        } catch (Exception e) {
            LOGGER.error("Failed to process donation reputation: {}", e.getMessage(), e);
        }
    }

    // ========================================================================
    // Mail-based quest offers
    // ========================================================================

    /**
     * Send a quest offer by mail using VQ's MailSystemIntegration.sendLetterFromVillager().
     *
     * Called by MailDeliveryManager when the mail person visits a player's mailbox
     * and VQ is available.  VQ handles the quest attachment/formatting on its end;
     * we just relay the letter.
     *
     * @param server         the server instance
     * @param playerId       UUID of the player to receive the letter
     * @param villagerName   display name of the mail person villager
     * @param subject        letter subject line
     * @param body           letter body text
     * @return true if the letter was sent, false if VQ is unavailable or reflection failed
     */
    public static boolean sendQuestOfferByMail(MinecraftServer server, UUID playerId,
                                               String villagerName, String subject, String body) {
        if (!isVillageQuestsLoaded()) {
            return false;
        }

        initReflection();
        if (!reflectionAvailable || cachedSendLetterFromVillagerMethod == null) {
            return false;
        }

        try {
            cachedSendLetterFromVillagerMethod.invoke(null, server, playerId, villagerName, subject, body);
            return true;
        } catch (Exception e) {
            LOGGER.error("Failed to send quest offer by mail: {}", e.getMessage(), e);
            return false;
        }
    }

    // ========================================================================
    // Mail delivery backbone
    // ========================================================================

    /**
     * Entry point for village-quests to route its letters through the postal system.
     * VQ invokes this via reflection, so it has no in-repo callers; do not delete.
     *
     * @param player       the recipient
     * @param villagerName who the letter is from
     * @param message      the letter body
     */
    public static void sendMailFromVillager(ServerPlayer player, String villagerName, String message) {
        if (player == null || message == null) return;
        try {
            MinecraftServer server = player.level().getServer();
            if (server != null) {
                justfatlard.village_mail.api.MailApi.sendMessage(server, player.getUUID(), villagerName, message);
            }
        } catch (Exception e) {
            player.sendSystemMessage(Component.literal(message).withStyle(ChatFormatting.GRAY).withStyle(ChatFormatting.ITALIC), false);
        }
    }
}
