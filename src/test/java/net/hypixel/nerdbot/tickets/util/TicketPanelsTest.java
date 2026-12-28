package net.hypixel.nerdbot.tickets.util;

import net.dv8tion.jda.api.utils.messages.MessageCreateData;
import net.hypixel.nerdbot.tickets.config.TicketConfig;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertTrue;

class TicketPanelsTest {

    @Test
    void longestPanelFitsInOneMessage() {
        TicketConfig config = config(TicketPanels.MAX_CATEGORY_BUTTONS);

        MessageCreateData panel = TicketPanels.panel(config, "t".repeat(6_000), "d".repeat(6_000), "https://example.com/icon.png");

        assertTrue(json(panel).contains("ticket:category:category-9"));
        assertTrue(json(panel).contains("https://example.com/icon.png"));
    }

    @Test
    void longCategoryListsUseAMenu() {
        TicketConfig config = config(TicketPanels.MAX_CATEGORY_BUTTONS + 1);

        assertTrue(json(TicketPanels.picker(config)).contains("ticket:select-category"));
        assertTrue(json(TicketPanels.panel(config, "Title", "Description", "https://example.com/icon.png")).contains("ticket:create"));
    }

    @Test
    void categoriesWithoutAnEmojiStillWork() {
        TicketConfig config = config(1);
        config.getCategories().getFirst().setEmoji(null);

        assertTrue(json(TicketPanels.picker(config)).contains("### Category 0"));
    }

    private static String json(MessageCreateData message) {
        return message.toData().toString();
    }

    private static TicketConfig config(int categories) {
        TicketConfig config = new TicketConfig();
        config.setCategories(IntStream.range(0, categories).mapToObj(number ->
            new TicketConfig.TicketCategory("category-" + number, "Category " + number, "x".repeat(100), "\uD83D\uDCAC")).toList());
        return config;
    }
}
