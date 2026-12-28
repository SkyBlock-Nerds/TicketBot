package net.hypixel.nerdbot.tickets.validation;

import net.hypixel.nerdbot.tickets.config.TicketTemplate;
import net.hypixel.nerdbot.tickets.config.TicketTemplateField;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TicketFormValidationTest {

    @Test
    void acceptsAValidForm() {
        assertTrue(TicketFormValidation.problem(form()).isEmpty());
    }

    @Test
    void acceptsTextAtTheLimitAndCountsAnEmojiAsOneCharacter() {
        TicketTemplate template = form();
        template.setModalTitle("🎫".repeat(45));
        template.getFields().getFirst().setLabel("🎫".repeat(45));
        template.getFields().getFirst().setPlaceholder("🎫".repeat(100));
        template.getFields().getFirst().setId("x".repeat(100));

        assertTrue(TicketFormValidation.problem(template).isEmpty());
    }

    @Test
    void rejectsInvalidFieldCounts() {
        TicketTemplate noFields = form();
        noFields.setFields(List.of());
        TicketTemplate tooManyFields = form();
        tooManyFields.setFields(List.of(field("one"), field("two"), field("three"), field("four"), field("five"), field("six")));

        assertEquals("it must contain between 1 and 5 fields", TicketFormValidation.problem(noFields).orElseThrow());
        assertEquals("it must contain between 1 and 5 fields", TicketFormValidation.problem(tooManyFields).orElseThrow());
    }

    @Test
    void rejectsTitlesAndLabelsOverFortyFiveCharacters() {
        TicketTemplate longTitle = form();
        longTitle.setModalTitle("x".repeat(46));
        TicketTemplate longLabel = form();
        longLabel.getFields().getFirst().setLabel("x".repeat(46));

        assertTrue(TicketFormValidation.problem(longTitle).orElseThrow().contains("title must be at most 45"));
        assertTrue(TicketFormValidation.problem(longLabel).orElseThrow().contains("label must be at most 45"));
    }

    @Test
    void rejectsCategoryIdsThatCouldMakeTheModalIdTooLong() {
        TicketTemplate template = form();
        template.setCategoryId("x".repeat(66));

        assertTrue(TicketFormValidation.problem(template).orElseThrow().contains("modal id longer than 100"));
    }

    @Test
    void rejectsPlaceholdersAndIdsOverOneHundredCharacters() {
        TicketTemplate longPlaceholder = form();
        longPlaceholder.getFields().getFirst().setPlaceholder("x".repeat(101));
        TicketTemplate longId = form();
        longId.getFields().getFirst().setId("x".repeat(101));

        assertTrue(TicketFormValidation.problem(longPlaceholder).orElseThrow().contains("placeholder must be at most 100"));
        assertTrue(TicketFormValidation.problem(longId).orElseThrow().contains("must be at most 100"));
    }

    @Test
    void rejectsDuplicateFieldIds() {
        TicketTemplate template = form();
        template.setFields(List.of(field("duplicate"), field("duplicate")));

        assertTrue(TicketFormValidation.problem(template).orElseThrow().contains("is duplicated"));
    }

    @Test
    void rejectsMinimumLengthsOutsideTheSupportedRange() {
        TicketTemplate negative = form();
        negative.getFields().getFirst().setMinLength(-1);
        TicketTemplate tooLarge = form();
        tooLarge.getFields().getFirst().setMinLength(4_001);

        assertTrue(TicketFormValidation.problem(negative).orElseThrow().contains("minimum length must be between 0 and 4000"));
        assertTrue(TicketFormValidation.problem(tooLarge).orElseThrow().contains("minimum length must be between 0 and 4000"));
    }

    @Test
    void rejectsMaximumLengthsOutsideTheSupportedRange() {
        TicketTemplate zero = form();
        zero.getFields().getFirst().setMaxLength(0);
        TicketTemplate tooLarge = form();
        tooLarge.getFields().getFirst().setMaxLength(4_001);

        assertTrue(TicketFormValidation.problem(zero).orElseThrow().contains("maximum length must be between 1 and 4000"));
        assertTrue(TicketFormValidation.problem(tooLarge).orElseThrow().contains("maximum length must be between 1 and 4000"));
    }

    @Test
    void rejectsMinimumLengthAboveMaximumLength() {
        TicketTemplate template = form();
        template.getFields().getFirst().setMinLength(11);
        template.getFields().getFirst().setMaxLength(10);

        assertTrue(TicketFormValidation.problem(template).orElseThrow().contains("must not exceed"));
    }

    private static TicketTemplate form() {
        return new TicketTemplate("general", "General ticket", List.of(field("description")));
    }

    private static TicketTemplateField field(String id) {
        return new TicketTemplateField(id, "Description", "Tell us what happened", true, "PARAGRAPH", 0, 4_000);
    }
}
