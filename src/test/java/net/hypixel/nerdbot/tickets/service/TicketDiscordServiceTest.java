package net.hypixel.nerdbot.tickets.service;

import net.hypixel.nerdbot.tickets.model.Ticket;
import net.hypixel.nerdbot.tickets.model.TicketFieldValue;
import net.hypixel.nerdbot.tickets.model.TicketMessage;
import net.hypixel.nerdbot.tickets.model.TicketStatus;
import net.hypixel.nerdbot.tickets.util.TicketText;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.components.container.Container;
import net.dv8tion.jda.api.components.separator.Separator;
import net.dv8tion.jda.api.components.textdisplay.TextDisplay;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TicketDiscordServiceTest {

    @Test
    void keepsMaximumLengthDescriptionAndFieldsWithinTheV2TextLimit() {
        Ticket ticket = ticket();
        for (int field = 0; field < 5; field++) {
            ticket.addCustomField(new TicketFieldValue("field-" + field, "Field " + field, "x".repeat(4_000)));
        }
        String body = TicketDiscordService.openingBody(ticket, "d".repeat(4_000));
        TicketDiscordService.OpeningText split = TicketDiscordService.splitOpeningText(
            "# Ticket #0001 · General", "**Owner:** <@1>\n**Status:** Open", "-# User ID: 1", body);

        assertTrue(split.visibleBody().length() + "# Ticket #0001 · General".length()
            + "**Owner:** <@1>\n**Status:** Open".length() + "-# User ID: 1".length() <= 4_000);
        assertEquals(body, split.visibleBody() + split.overflow());
        assertFalse(split.overflow().isEmpty());
    }

    @Test
    void preservesV2DescriptionAndFieldsWhenStatusAndClaimChangeAfterMessageOverflow() {
        Ticket ticket = ticket();
        ticket.addCustomField(new TicketFieldValue("details", "Details", "Field text"));
        String body = TicketDiscordService.openingBody(ticket, "Opening description");
        Container opening = Container.of(
            TextDisplay.of("# Ticket #0001").withUniqueId(1),
            TextDisplay.of("**Owner:** <@1>\n**Status:** Open").withUniqueId(TicketDiscordService.OPENING_DETAILS_ID),
            TextDisplay.of(body).withUniqueId(2),
            Separator.createDivider(Separator.Spacing.SMALL),
            ActionRow.of(Button.primary("ticket:action:claim", "Claim Ticket"))
        );
        for (int message = 0; message < 501; message++) {
            ticket.addMessage(new TicketMessage("1", "owner", "chat " + message, false));
        }
        ticket.getOverflowMessagesAndClear();

        ticket.setStatus(TicketStatus.IN_PROGRESS);
        ticket.setClaimedById("2");
        Container refreshed = TicketDiscordService.refreshOpeningContainer(opening,
            "**Owner:** <@1>\n**Status:** In progress\n**Claimed by:** <@2>",
            List.of(ActionRow.of(Button.danger("ticket:action:close", "Close Ticket"))), 0xFEE75C);

        assertEquals(body, refreshed.getComponents().stream()
            .filter(component -> component.getUniqueId() == 2)
            .findFirst().orElseThrow().asTextDisplay().getContent());
        assertTrue(refreshed.getComponents().stream()
            .anyMatch(component -> component.getUniqueId() == TicketDiscordService.OPENING_DETAILS_ID
                && component.asTextDisplay().getContent().contains("Claimed by:** <@2>")));
        assertEquals(1, refreshed.getComponents().stream()
            .filter(component -> component.getType() == net.dv8tion.jda.api.components.Component.Type.ACTION_ROW).count());
        assertEquals("ticket:action:close", refreshed.getComponents().getLast().asActionRow().getActionComponents().getFirst().getCustomId());
    }

    @Test
    void preservesUserTextWithoutChangingEmailAddressesOrMentionSyntax() {
        Ticket ticket = ticket();
        ticket.addCustomField(new TicketFieldValue("details", "Details", "mail@example.com <@&123> @everyone"));

        String body = TicketDiscordService.openingBody(ticket, "mail@example.com <@&123> @everyone");

        assertTrue(body.contains("mail@example.com <@&123> @everyone"));
    }

    @Test
    void showsFormAnswersOnceAndKeepsQuestionMarks() {
        Ticket ticket = ticket();
        ticket.addCustomField(new TicketFieldValue("what", "What happened?", "It broke"));
        ticket.addCustomField(new TicketFieldValue("where", "Where", "Hub"));

        String body = TicketDiscordService.openingBody(ticket, "**What happened?**\nIt broke\n\n**Where:**\nHub");

        assertEquals("### What happened?\nIt broke\n\n### Where\nHub", body);
    }

    @Test
    void splitsOverflowWithoutDroppingWhitespace() {
        String overflow = "first line\n" + "x".repeat(1_995) + " second line\nlast";
        List<String> chunks = TicketText.splitLosslessly(overflow, 2_000);

        assertEquals(overflow, String.join("", chunks));
        assertTrue(chunks.stream().allMatch(chunk -> chunk.length() <= 2_000));
    }

    private static Ticket ticket() {
        Ticket ticket = new Ticket(1, "1");
        ticket.setTicketCategoryId("general");
        return ticket;
    }
}
