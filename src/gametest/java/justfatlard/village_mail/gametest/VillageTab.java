package justfatlard.village_mail.gametest;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.resources.Identifier;

/** The achievements the village mods share: a background the game cannot find is drawn as a pink and black checkerboard, and nothing is logged as wrong with the achievement. */
final class VillageTab {
	private VillageTab() {}

	static void hasItsPicture(ClientGameTestContext context) {
		String missing = context.computeOnClient(client -> {
			var tab = client.getSingleplayerServer().getAdvancements().get(Identifier.fromNamespaceAndPath("justfatlard", "village/root"));
			if (tab == null) return "the village achievements were not loaded";
			Identifier picture = tab.value().display().orElseThrow().background().orElseThrow().texturePath();
			return client.getResourceManager().getResource(picture).isPresent() ? "" : "the village achievements' background is not a picture the game has: " + picture;
		});
		if (!missing.isEmpty()) throw new AssertionError(missing);
		System.out.println("[village tab] has its picture");
	}
}
