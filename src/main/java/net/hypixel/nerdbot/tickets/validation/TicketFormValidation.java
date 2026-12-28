package net.hypixel.nerdbot.tickets.validation;

import lombok.experimental.UtilityClass;
import lombok.extern.slf4j.Slf4j;
import net.dv8tion.jda.api.components.label.Label;
import net.dv8tion.jda.api.components.textinput.TextInput;
import net.dv8tion.jda.api.modals.Modal;
import net.hypixel.nerdbot.tickets.config.TicketConfig;
import net.hypixel.nerdbot.tickets.config.TicketTemplate;
import net.hypixel.nerdbot.tickets.config.TicketTemplateField;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Validates configured ticket forms before JDA attempts to build them. */
@Slf4j
@UtilityClass
public class TicketFormValidation {

    private static final int MAX_USER_ID_LENGTH = 20;

    public static void logInvalidTemplates(TicketConfig config) {
        List<TicketTemplate> templates = config.getTemplates();
        if (templates == null) {
            return;
        }

        for (TicketTemplate template : templates) {
            problem(template).ifPresent(problem -> log.error(
                "Ticket form for category '{}' is unavailable: {}", categoryId(template), problem));
        }
    }

    public static Optional<String> problemForCategory(TicketConfig config, String categoryId) {
        return config.getTemplateForCategory(categoryId).flatMap(TicketFormValidation::problem);
    }

    public static Optional<String> problem(TicketTemplate template) {
        if (template == null) {
            return Optional.of("the form is missing");
        }
        if (isBlank(template.getCategoryId())) {
            return Optional.of("the category id must not be blank");
        }
        int maxCategoryIdLength = Modal.MAX_ID_LENGTH - "ticket-create--".length() - MAX_USER_ID_LENGTH;
        if (characters(template.getCategoryId()) > maxCategoryIdLength) {
            return Optional.of("the category id makes the modal id longer than " + Modal.MAX_ID_LENGTH + " characters");
        }
        if (isBlank(template.getModalTitle())) {
            return Optional.of("the title must not be blank");
        }
        if (characters(template.getModalTitle()) > Modal.MAX_TITLE_LENGTH) {
            return Optional.of("the title must be at most " + Modal.MAX_TITLE_LENGTH + " characters");
        }

        List<TicketTemplateField> fields = template.getFields();
        if (fields == null || fields.size() < 1 || fields.size() > Modal.MAX_COMPONENTS) {
            return Optional.of("it must contain between 1 and " + Modal.MAX_COMPONENTS + " fields");
        }

        Set<String> ids = new HashSet<>();
        for (TicketTemplateField field : fields) {
            Optional<String> problem = fieldProblem(field, ids);
            if (problem.isPresent()) {
                return problem;
            }
        }
        return Optional.empty();
    }

    private static Optional<String> fieldProblem(TicketTemplateField field, Set<String> ids) {
        if (field == null) {
            return Optional.of("a field is missing");
        }
        if (isBlank(field.getId())) {
            return Optional.of("a field id must not be blank");
        }
        if (characters(field.getId()) > TextInput.MAX_ID_LENGTH) {
            return Optional.of("field id '" + field.getId() + "' must be at most " + TextInput.MAX_ID_LENGTH + " characters");
        }
        if (!ids.add(field.getId())) {
            return Optional.of("field id '" + field.getId() + "' is duplicated");
        }
        if (isBlank(field.getLabel())) {
            return Optional.of("field '" + field.getId() + "' has a blank label");
        }
        if (characters(field.getLabel()) > Label.LABEL_MAX_LENGTH) {
            return Optional.of("field '" + field.getId() + "' label must be at most " + Label.LABEL_MAX_LENGTH + " characters");
        }
        if (field.getPlaceholder() != null && characters(field.getPlaceholder()) > TextInput.MAX_PLACEHOLDER_LENGTH) {
            return Optional.of("field '" + field.getId() + "' placeholder must be at most " + TextInput.MAX_PLACEHOLDER_LENGTH + " characters");
        }
        if (field.getMinLength() < 0 || field.getMinLength() > TextInput.MAX_VALUE_LENGTH) {
            return Optional.of("field '" + field.getId() + "' minimum length must be between 0 and "
                + TextInput.MAX_VALUE_LENGTH);
        }
        if (field.getMaxLength() < 1 || field.getMaxLength() > TextInput.MAX_VALUE_LENGTH) {
            return Optional.of("field '" + field.getId() + "' maximum length must be between 1 and "
                + TextInput.MAX_VALUE_LENGTH);
        }
        if (field.getMinLength() > field.getMaxLength()) {
            return Optional.of("field '" + field.getId() + "' minimum length must not exceed its maximum length");
        }
        return Optional.empty();
    }

    private static String categoryId(TicketTemplate template) {
        return template == null || template.getCategoryId() == null ? "<missing>" : template.getCategoryId();
    }

    /** Counts an emoji as one character, like Discord and JDA do. */
    private static int characters(String value) {
        return value.codePointCount(0, value.length());
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
