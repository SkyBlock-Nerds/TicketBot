package net.hypixel.nerdbot.tickets.util;

import lombok.experimental.UtilityClass;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.components.container.Container;
import net.dv8tion.jda.api.components.container.ContainerChildComponent;
import net.dv8tion.jda.api.components.section.Section;
import net.dv8tion.jda.api.components.selections.SelectOption;
import net.dv8tion.jda.api.components.selections.StringSelectMenu;
import net.dv8tion.jda.api.components.separator.Separator;
import net.dv8tion.jda.api.components.textdisplay.TextDisplay;
import net.dv8tion.jda.api.components.thumbnail.Thumbnail;
import net.dv8tion.jda.api.entities.emoji.Emoji;
import net.dv8tion.jda.api.utils.messages.MessageCreateBuilder;
import net.dv8tion.jda.api.utils.messages.MessageCreateData;
import net.hypixel.nerdbot.tickets.config.TicketConfig;

import java.util.ArrayList;
import java.util.List;

/** The messages people open tickets from. */
@UtilityClass
public class TicketPanels {

    public static final String CATEGORY_BUTTON_PREFIX = "ticket:category:";
    /** Each takes 3 of the 40 components a message may have. Longer lists use a menu. */
    static final int MAX_CATEGORY_BUTTONS = 10;
    private static final int BRAND_COLOR = 0x5B4BC4;

    /** The public panel. Its category buttons open the form directly. */
    public static MessageCreateData panel(TicketConfig config, String title, String description, String iconUrl) {
        List<ContainerChildComponent> components = new ArrayList<>();
        TextDisplay intro = TextDisplay.of("# " + TicketText.truncate(title, 250) + "\n" + TicketText.truncate(description, 2_000));
        components.add(Section.of(Thumbnail.fromUrl(iconUrl), intro));
        components.add(Separator.createDivider(Separator.Spacing.LARGE));
        if (config.getCategories().size() <= MAX_CATEGORY_BUTTONS) {
            components.addAll(categoryButtons(config));
        } else {
            components.add(ActionRow.of(Button.primary("ticket:create", "Create Ticket").withEmoji(Emoji.fromUnicode("\uD83C\uDFAB"))));
        }
        components.add(Separator.createDivider(Separator.Spacing.LARGE));
        components.add(TextDisplay.of("-# \uD83D\uDD12 Only you and the team can see your ticket."));
        return message(Container.of(components).withAccentColor(BRAND_COLOR));
    }

    /** The private picker shown by "Create Ticket" buttons on older panels. */
    public static MessageCreateData picker(TicketConfig config) {
        List<ContainerChildComponent> components = new ArrayList<>();
        components.add(TextDisplay.of("## What do you need help with?"));
        if (config.getCategories().size() <= MAX_CATEGORY_BUTTONS) {
            components.addAll(categoryButtons(config));
        } else {
            components.add(ActionRow.of(StringSelectMenu.create("ticket:select-category")
                .setPlaceholder("Select a category...")
                .addOptions(config.getCategories().stream()
                    .map(category -> SelectOption.of(category.getDisplayName(), category.getId())
                        .withDescription(category.getDescription()))
                    .toList())
                .build()));
        }
        return message(Container.of(components).withAccentColor(BRAND_COLOR));
    }

    // Buttons, because picking the same menu option again after dismissing the form does nothing
    private static List<Section> categoryButtons(TicketConfig config) {
        return config.getCategories().stream().map(category -> {
            String emoji = category.getEmoji() == null || category.getEmoji().isBlank() ? "" : category.getEmoji() + " ";
            String description = category.getDescription() == null ? "" : "\n" + TicketText.truncate(category.getDescription(), 100);
            return Section.of(
                Button.secondary(CATEGORY_BUTTON_PREFIX + category.getId(), "Open ticket"),
                TextDisplay.of("### " + emoji + TicketText.truncate(category.getDisplayName(), 100) + description)
            );
        }).toList();
    }

    private static MessageCreateData message(Container container) {
        return new MessageCreateBuilder().useComponentsV2(true).setComponents(List.of(container)).build();
    }
}
