package net.hypixel.nerdbot.tickets.listener;

import net.dv8tion.jda.api.components.label.Label;
import net.dv8tion.jda.api.components.textinput.TextInput;
import net.hypixel.nerdbot.tickets.config.TicketConfig;
import net.hypixel.nerdbot.tickets.config.TicketTemplate;
import net.hypixel.nerdbot.tickets.config.TicketTemplateField;
import net.hypixel.nerdbot.tickets.util.TicketText;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

class TicketModalBuilderTest {

    @Test
    void buildsTheDefaultFormWithJdaSixLabels() {
        TicketConfig config = new TicketConfig();
        var modal = TicketModalBuilder.buildDefault("general", "123", config);

        Label label = assertInstanceOf(Label.class, modal.getComponents().getFirst());
        TextInput input = assertInstanceOf(TextInput.class, label.getChild());
        assertEquals("Description", label.getLabel());
        assertEquals("description", input.getCustomId());
        assertEquals(10, input.getMinLength());
        assertEquals(4_000, input.getMaxLength());
    }

    @Test
    void buildsConfiguredFormWithJdaSixLabels() {
        TicketTemplate template = new TicketTemplate("general", "General ticket", List.of(
            new TicketTemplateField("details", "Details", "What happened?", true, "SHORT", 2, 100)
        ));
        var modal = TicketModalBuilder.buildFromTemplate(template, "123");

        Label label = assertInstanceOf(Label.class, modal.getComponents().getFirst());
        TextInput input = assertInstanceOf(TextInput.class, label.getChild());
        assertEquals("Details", label.getLabel());
        assertEquals("details", input.getCustomId());
        assertEquals("What happened?", input.getPlaceHolder());
        assertEquals(2, input.getMinLength());
        assertEquals(100, input.getMaxLength());
    }

    @Test
    void doesNotAddAnotherColonAfterQuestionOrColonLabels() {
        assertEquals("What happened?", TicketText.labelHeading("What happened?"));
        assertEquals("Account name:", TicketText.labelHeading("Account name:"));
        assertEquals("Details:", TicketText.labelHeading("Details"));
    }
}
