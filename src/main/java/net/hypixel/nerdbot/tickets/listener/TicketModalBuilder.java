package net.hypixel.nerdbot.tickets.listener;

import net.dv8tion.jda.api.components.label.Label;
import net.dv8tion.jda.api.components.textinput.TextInput;
import net.dv8tion.jda.api.components.textinput.TextInputStyle;
import net.dv8tion.jda.api.modals.Modal;
import net.hypixel.nerdbot.tickets.config.TicketConfig;
import net.hypixel.nerdbot.tickets.config.TicketTemplate;

/** Creates the JDA modal representations of TicketBot's existing forms. */
final class TicketModalBuilder {

    private TicketModalBuilder() {
    }

    static Modal buildFromTemplate(TicketTemplate template, String userId) {
        String modalId = "ticket-create-" + userId + "-" + template.getCategoryId();

        return Modal.create(modalId, template.getModalTitle())
            .addComponents(template.getFields().stream().map(field -> {
                TextInputStyle style = "SHORT".equalsIgnoreCase(field.getStyle())
                    ? TextInputStyle.SHORT
                    : TextInputStyle.PARAGRAPH;
                TextInput.Builder input = TextInput.create(field.getId(), style)
                    .setRequired(field.isRequired())
                    .setRequiredRange(field.getMinLength(), field.getMaxLength());
                if (field.getPlaceholder() != null && !field.getPlaceholder().isEmpty()) {
                    input.setPlaceholder(field.getPlaceholder());
                }
                return Label.of(field.getLabel(), input.build());
            }).toList())
            .build();
    }

    static Modal buildDefault(String categoryId, String userId, TicketConfig config) {
        String categoryName = config.getCategoryById(categoryId)
            .map(TicketConfig.TicketCategory::getDisplayName)
            .orElse(categoryId);
        TextInput descriptionInput = TextInput.create("description", TextInputStyle.PARAGRAPH)
            .setPlaceholder("Please describe your issue or question in detail...")
            .setRequired(true)
            .setRequiredRange(10, 4_000)
            .build();

        return Modal.create("ticket-create-" + userId + "-" + categoryId, "New " + categoryName + " Ticket")
            .addComponents(Label.of("Description", descriptionInput))
            .build();
    }
}
