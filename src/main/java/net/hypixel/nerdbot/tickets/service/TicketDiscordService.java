package net.hypixel.nerdbot.tickets.service;

import lombok.extern.slf4j.Slf4j;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.entities.channel.concrete.Category;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.entities.channel.concrete.ThreadChannel;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.components.container.Container;
import net.dv8tion.jda.api.components.container.ContainerChildComponent;
import net.dv8tion.jda.api.components.filedisplay.FileDisplay;
import net.dv8tion.jda.api.components.section.Section;
import net.dv8tion.jda.api.components.separator.Separator;
import net.dv8tion.jda.api.components.selections.SelectOption;
import net.dv8tion.jda.api.components.selections.StringSelectMenu;
import net.dv8tion.jda.api.components.textdisplay.TextDisplay;
import net.dv8tion.jda.api.components.thumbnail.Thumbnail;
import net.dv8tion.jda.api.entities.emoji.Emoji;
import net.dv8tion.jda.api.utils.FileUpload;
import net.dv8tion.jda.api.utils.messages.MessageCreateData;
import net.dv8tion.jda.api.utils.messages.MessageCreateBuilder;
import net.dv8tion.jda.api.utils.messages.MessageEditBuilder;
import net.dv8tion.jda.internal.utils.PermissionUtil;
import net.hypixel.nerdbot.discord.role.RoleManager;
import net.hypixel.nerdbot.tickets.util.TicketTranscriptGenerator;
import net.hypixel.nerdbot.tickets.util.TicketText;
import net.hypixel.nerdbot.tickets.control.BuiltInTicketActions;
import net.hypixel.nerdbot.tickets.control.TicketAction;
import net.hypixel.nerdbot.tickets.config.TicketConfig;
import net.hypixel.nerdbot.tickets.config.TicketStatusTransition;
import net.hypixel.nerdbot.tickets.model.Ticket;
import net.hypixel.nerdbot.tickets.model.TicketStatus;
import net.hypixel.nerdbot.tickets.repository.TicketRepository;
import net.hypixel.nerdbot.discord.util.DiscordBotEnvironment;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;

/**
 * Handles Discord-specific ticket operations (channels, permissions, UI components).
 */
@Slf4j
public class TicketDiscordService {

    private static final int OPENING_BODY_LIMIT = 3_000;
    static final int OPENING_DETAILS_ID = 10_001;

    private final TicketConfig config;
    private final TicketRepository ticketRepository;

    public TicketDiscordService(TicketConfig config, TicketRepository ticketRepository) {
        this.config = config;
        this.ticketRepository = ticketRepository;
    }

    /**
     * Get the configured ticket category for creating new ticket channels.
     */
    public Optional<Category> getTicketCategory() {
        String categoryId = config.getTicketCategoryId();
        if (categoryId == null || categoryId.isEmpty()) {
            return Optional.empty();
        }
        return Optional.ofNullable(DiscordBotEnvironment.getBot().getJDA().getCategoryById(categoryId));
    }

    /**
     * Get the configured closed ticket category for moving closed tickets.
     */
    public Optional<Category> getClosedTicketCategory() {
        String categoryId = config.getClosedTicketCategoryId();
        if (categoryId == null || categoryId.isEmpty()) {
            return Optional.empty();
        }
        return Optional.ofNullable(DiscordBotEnvironment.getBot().getJDA().getCategoryById(categoryId));
    }

    /**
     * Create a private text channel for a new ticket.
     *
     * @param ticket       the ticket being created
     * @param user         the ticket owner
     * @param categoryName the display name of the ticket category
     * @param description  the ticket description
     *
     * @return the created channel, or empty if creation failed
     */
    public Optional<TextChannel> createTicketChannel(Ticket ticket, User user, String categoryName, String description) {
        Optional<Category> categoryOpt = getTicketCategory();
        if (categoryOpt.isEmpty()) {
            log.error("Cannot create ticket channel - ticket category not found");
            return Optional.empty();
        }

        Category category = categoryOpt.get();
        Guild guild = category.getGuild();
        String channelName = generateChannelName(ticket, user);
        OpeningPost openingPost = buildOpeningPost(ticket, user, categoryName, description);

        try {
            // Create the private text channel with permission overwrites
            TextChannel channel = category.createTextChannel(channelName)
                .addPermissionOverride(guild.getPublicRole(), null, EnumSet.of(Permission.VIEW_CHANNEL))
                .addPermissionOverride(guild.getSelfMember(), EnumSet.of(
                    Permission.VIEW_CHANNEL,
                    Permission.MESSAGE_SEND,
                    Permission.MESSAGE_HISTORY,
                    Permission.MESSAGE_MANAGE,
                    Permission.MANAGE_CHANNEL
                ), null)
                .complete();

            boolean canGrantPinMessages = canGrantPinMessages(channel);
            if (canGrantPinMessages) {
                grantBotPinMessages(channel);
            } else {
                log.warn("Created ticket channel {} without PIN_MESSAGES because the bot cannot grant it", channel.getId());
            }

            // Add ticket owner permissions
            Member ownerMember = guild.getMemberById(user.getId());
            if (ownerMember != null) {
                channel.upsertPermissionOverride(ownerMember)
                    .grant(Permission.VIEW_CHANNEL, Permission.MESSAGE_SEND, Permission.MESSAGE_HISTORY, Permission.MESSAGE_ATTACH_FILES)
                    .complete();
            }

            // Add ticket role permissions
            addTicketRolePermissions(channel, canGrantPinMessages);

            // Send the V2 opening message before its overflow text, so controls are always first.
            Message initialMessage = channel.sendMessage(openingPost.message()).complete();

            if (!openingPost.overflow().isEmpty()) {
                List<String> chunks = TicketText.splitLosslessly(openingPost.overflow(), Message.MAX_CONTENT_LENGTH);
                for (String chunk : chunks) {
                    if (chunk.isBlank()) {
                        continue; // Discord rejects empty messages
                    }
                    channel.sendMessage(new MessageCreateBuilder()
                            .setContent(chunk)
                            .setAllowedMentions(List.of())
                            .build())
                        .complete();
                }
            }

            ticket.setButtonControllerMessageId(initialMessage.getId());

            // Ping ticket role
            pingTicketRole(channel);

            // Create internal staff thread
            createInternalThread(channel, ticket);

            return Optional.of(channel);
        } catch (Exception e) {
            log.error("Failed to create ticket channel", e);
            return Optional.empty();
        }
    }

    /**
     * Archive a ticket channel by removing user permissions and optionally moving to closed category.
     */
    public void archiveChannel(Ticket ticket) {
        TextChannel channel = DiscordBotEnvironment.getBot().getJDA().getTextChannelById(ticket.getChannelId());
        if (channel == null) {
            return;
        }

        // Remove ticket owner's permissions (they can no longer see or send messages)
        Member ownerMember = channel.getGuild().getMemberById(ticket.getOwnerId());
        if (ownerMember != null) {
            channel.upsertPermissionOverride(ownerMember)
                .deny(Permission.VIEW_CHANNEL, Permission.MESSAGE_SEND)
                .queue(
                    null,
                    error -> log.error("Failed to remove owner permissions for ticket {}", ticket.getChannelId(), error)
                );
        }

        // Move to closed category if configured, otherwise just update name
        Optional<Category> closedCategory = getClosedTicketCategory();
        if (closedCategory.isPresent()) {
            channel.getManager()
                .setParent(closedCategory.get())
                .queue(
                    null,
                    error -> log.error("Failed to move ticket {} to closed category", ticket.getChannelId(), error)
                );
        }

        archiveInternalThread(ticket);
    }

    /**
     * Archive the internal staff thread when a ticket is closed.
     */
    private void archiveInternalThread(Ticket ticket) {
        if (ticket.getInternalThreadId() == null) {
            return;
        }

        ThreadChannel thread = DiscordBotEnvironment.getBot().getJDA().getThreadChannelById(ticket.getInternalThreadId());
        if (thread != null) {
            thread.getManager().setArchived(true).queue(
                null,
                error -> log.debug("Failed to archive internal thread for ticket {}", ticket.getFormattedTicketId())
            );
        }
    }

    /**
     * Unarchive the internal staff thread when a ticket is reopened.
     */
    private void unarchiveInternalThread(Ticket ticket) {
        if (ticket.getInternalThreadId() == null) {
            return;
        }

        ThreadChannel thread = DiscordBotEnvironment.getBot().getJDA().getThreadChannelById(ticket.getInternalThreadId());
        if (thread != null) {
            thread.getManager().setArchived(false).queue(
                null,
                error -> log.debug("Failed to unarchive internal thread for ticket {}", ticket.getFormattedTicketId())
            );
        }
    }

    /**
     * Delete a ticket channel entirely.
     * Used for cleaning up old closed tickets.
     *
     * @param ticket the ticket whose channel should be deleted
     *
     * @return true if the channel was deleted successfully or didn't exist
     */
    public boolean deleteChannel(Ticket ticket) {
        if (ticket.getChannelId() == null) {
            return true;
        }

        TextChannel channel = DiscordBotEnvironment.getBot().getJDA().getTextChannelById(ticket.getChannelId());
        if (channel == null) {
            log.debug("Channel {} for ticket {} already deleted or not found",
                ticket.getChannelId(), ticket.getFormattedTicketId());
            return true;
        }

        try {
            channel.delete().complete();
            log.info("Deleted channel {} for ticket {}", ticket.getChannelId(), ticket.getFormattedTicketId());
            return true;
        } catch (net.dv8tion.jda.api.exceptions.ErrorResponseException e) {
            // Unknown Channel (10003) means the channel was already deleted
            if (e.getErrorCode() == 10_003) {
                log.info("Channel {} for ticket {} was already deleted", ticket.getChannelId(), ticket.getFormattedTicketId());
                return true;
            }
            log.error("Failed to delete channel {} for ticket {}", ticket.getChannelId(), ticket.getFormattedTicketId(), e);
            return false;
        } catch (Exception e) {
            log.error("Failed to delete channel {} for ticket {}", ticket.getChannelId(), ticket.getFormattedTicketId(), e);
            return false;
        }
    }

    /**
     * Unarchive a ticket channel by restoring user permissions and moving back to open category.
     */
    public void unarchiveChannel(Ticket ticket, Runnable onSuccess) {
        TextChannel channel = DiscordBotEnvironment.getBot().getJDA().getTextChannelById(ticket.getChannelId());
        if (channel == null) {
            if (onSuccess != null) {
                onSuccess.run();
            }
            return;
        }

        // Restore ticket owner's permissions (clear denies and grant access)
        Member ownerMember = channel.getGuild().getMemberById(ticket.getOwnerId());
        if (ownerMember != null) {
            channel.upsertPermissionOverride(ownerMember)
                .clear(Permission.VIEW_CHANNEL, Permission.MESSAGE_SEND) // Clear any denies first
                .grant(Permission.VIEW_CHANNEL, Permission.MESSAGE_SEND, Permission.MESSAGE_HISTORY, Permission.MESSAGE_ATTACH_FILES)
                .queue(
                    null,
                    error -> log.error("Failed to restore owner permissions for ticket {}", ticket.getChannelId(), error)
                );
        }

        unarchiveInternalThread(ticket);

        // Always ask Discord to move it: the cached parent can be stale, and skipping leaves an open ticket under closed ones
        Optional<Category> openCategory = getTicketCategory();
        if (openCategory.isPresent()) {
            channel.getManager()
                .setParent(openCategory.get())
                .queue(
                    success -> {
                        if (onSuccess != null) {
                            onSuccess.run();
                        }
                    },
                    error -> {
                        log.error("Failed to move ticket {} back to open category", ticket.getChannelId(), error);
                        if (onSuccess != null) {
                            onSuccess.run();
                        }
                    }
                );
        } else {
            if (onSuccess != null) {
                onSuccess.run();
            }
        }
    }

    /**
     * Upload a transcript file to the ticket channel and optionally to the transcript archive channel.
     */
    public void uploadTranscript(Ticket ticket, User closedBy, String reason) {
        String transcript = TicketTranscriptGenerator.generate(ticket, config);
        String reasonText = reason != null ? reason : "No reason provided";
        String closedByText = closedBy != null ? closedBy.getAsMention() : "System";
        String fileName = "transcript-" + ticket.getFormattedTicketId().replace("#", "") + ".txt";
        byte[] transcriptBytes = transcript.getBytes(StandardCharsets.UTF_8);

        // Upload to the ticket channel
        TextChannel ticketChannel = DiscordBotEnvironment.getBot().getJDA().getTextChannelById(ticket.getChannelId());
        if (ticketChannel != null) {
            String closed = "## \uD83D\uDD12 Ticket closed\nClosed by " + closedByText + " <t:" + System.currentTimeMillis() / 1_000 + ":R>"
                + (reason != null && !reason.isBlank() ? "\n### Reason\n" + TicketText.truncate(reason, 2_000) : "");
            ticketChannel.sendMessage(new MessageCreateBuilder()
                    .useComponentsV2(true)
                    .setComponents(List.of(Container.of(
                        TextDisplay.of(closed),
                        Separator.createDivider(Separator.Spacing.SMALL),
                        FileDisplay.fromFile(FileUpload.fromData(transcriptBytes, fileName))
                    ).withAccentColor(getStatusColor(TicketStatus.CLOSED))))
                    .setAllowedMentions(List.of())
                    .build())
                .queue(
                    null,
                    error -> log.error("Failed to upload transcript to ticket channel {}", ticket.getChannelId(), error)
                );
        }

        // Upload to the transcript archive channel if configured
        if (config.isTranscriptChannelEnabled()) {
            TextChannel transcriptChannel = DiscordBotEnvironment.getBot().getJDA().getTextChannelById(config.getTranscriptChannelId());
            if (transcriptChannel != null) {
                User owner = DiscordBotEnvironment.getBot().getJDA().getUserById(ticket.getOwnerId());
                String ownerText = owner != null ? owner.getAsMention() : "Unknown (" + ticket.getOwnerId() + ")";
                String categoryName = config.getCategoryDisplayName(ticket.getTicketCategoryId());

                EmbedBuilder embed = new EmbedBuilder()
                    .setTitle("Ticket Closed: " + ticket.getFormattedTicketId())
                    .addField("Owner", ownerText, true)
                    .addField("Category", categoryName, true)
                    .addField("Closed By", closedByText, true)
                    .addField("Reason", reasonText, false)
                    .setColor(0xED4245)
                    .setTimestamp(java.time.Instant.now());

                transcriptChannel.sendMessageEmbeds(embed.build())
                    .addFiles(FileUpload.fromData(transcriptBytes, fileName))
                    .queue(
                        null,
                        error -> log.error("Failed to upload transcript to archive channel {}", config.getTranscriptChannelId(), error)
                    );
            } else {
                log.warn("Transcript channel {} not found", config.getTranscriptChannelId());
            }
        }
    }

    /**
     * Refresh the control panel buttons on a ticket channel.
     */
    public void refreshControlPanel(Ticket ticket) {
        refreshControlPanel(ticket, null);
    }

    /**
     * Refresh the control panel buttons on a ticket channel with a callback.
     */
    public void refreshControlPanel(Ticket ticket, Runnable afterUpdate) {
        if (ticket == null || ticket.getChannelId() == null) {
            if (afterUpdate != null) {
                afterUpdate.run();
            }
            return;
        }

        TextChannel channel = DiscordBotEnvironment.getBot().getJDA().getTextChannelById(ticket.getChannelId());
        if (channel == null) {
            log.debug("Cannot refresh ticket controls for {} - channel missing", ticket.getFormattedTicketId());
            if (afterUpdate != null) {
                afterUpdate.run();
            }
            return;
        }

        Runnable onComplete = () -> {
            if (afterUpdate != null) {
                afterUpdate.run();
            }
        };

        if (ticket.getButtonControllerMessageId() == null) {
            // Try to find the first message in the channel
            channel.getHistory().retrievePast(1)
                .queue(messages -> {
                        if (!messages.isEmpty()) {
                            Message firstMessage = messages.getFirst();
                            ticket.setButtonControllerMessageId(firstMessage.getId());
                            ticketRepository.saveToDatabase(ticket);
                            refreshOpeningMessage(firstMessage, ticket, onComplete);
                        } else {
                            onComplete.run();
                        }
                    },
                    failure -> {
                        log.debug("Could not retrieve messages for ticket {}: {}", ticket.getFormattedTicketId(), failure.getMessage());
                        onComplete.run();
                    });
            return;
        }

        channel.retrieveMessageById(ticket.getButtonControllerMessageId())
            .queue(message -> refreshOpeningMessage(message, ticket, onComplete),
                failure -> {
                    log.debug("Skipping control panel update for {}: {}", ticket.getFormattedTicketId(), failure.getMessage());
                    onComplete.run();
                });
    }

    /**
     * Ensure the control message ID is set on the ticket.
     */
    public void ensureButtonControllerMessageId(Ticket ticket) {
        if (ticket == null || ticket.getButtonControllerMessageId() != null) {
            return;
        }

        TextChannel channel = DiscordBotEnvironment.getBot().getJDA().getTextChannelById(ticket.getChannelId());
        if (channel == null) {
            return;
        }

        try {
            List<Message> messages = channel.getHistory().retrievePast(1).complete();
            if (!messages.isEmpty()) {
                ticket.setButtonControllerMessageId(messages.getFirst().getId());
                ticketRepository.saveToDatabase(ticket);
            }
        } catch (Exception e) {
            log.debug("Unable to resolve control message for ticket {}: {}", ticket.getFormattedTicketId(), e.getMessage());
        }
    }

    /**
     * Check if a channel is a ticket channel (belongs to the ticket category).
     */
    public boolean isTicketChannel(TextChannel channel) {
        Optional<Category> ticketCategory = getTicketCategory();
        Optional<Category> closedCategory = getClosedTicketCategory();

        String parentId = channel.getParentCategoryId();
        if (parentId == null) {
            return false;
        }

        boolean inOpenCategory = ticketCategory.isPresent() && ticketCategory.get().getId().equals(parentId);
        boolean inClosedCategory = closedCategory.isPresent() && closedCategory.get().getId().equals(parentId);

        return inOpenCategory || inClosedCategory;
    }

    private String generateChannelName(Ticket ticket, User user) {
        String userName = sanitizeChannelName(user.getName());
        String name = config.getTicketChannelPrefix() + String.format("%04d", ticket.getTicketNumber()) + "-" + userName;

        // Limit to 100 characters (Discord limit)
        if (name.length() > 100) {
            name = name.substring(0, 100);
        }
        return name;
    }

    private String sanitizeChannelName(String name) {
        // Discord channel names can only contain alphanumeric, hyphens, and underscores
        return name.toLowerCase()
            .replaceAll("[^a-z0-9-_]", "-")
            .replaceAll("-+", "-")
            .replaceAll("^-|-$", "");
    }

    private void refreshOpeningMessage(Message message, Ticket ticket, Runnable onComplete) {
        if (!message.isUsingComponentsV2()) {
            // Production messages created before Components V2 retain their original content.
            message.editMessageComponents(buildControlPanelComponents(ticket).toArray(ActionRow[]::new))
                .queue(success -> onComplete.run(), failure -> {
                    log.debug("Skipping control panel update for {}: {}", ticket.getFormattedTicketId(), failure.getMessage());
                    onComplete.run();
                });
            return;
        }

        refreshV2ControlsOnly(message, ticket, onComplete);
    }

    private void refreshV2ControlsOnly(Message message, Ticket ticket, Runnable onComplete) {
        try {
            Container existing = message.getComponents().getFirst().asContainer();
            Container refreshed = refreshOpeningContainer(existing, openingDetails(ticket),
                buildControlPanelComponents(ticket), getStatusColor(ticket.getStatus()));
            message.editMessage(new MessageEditBuilder()
                    .useComponentsV2(true)
                    .setComponents(List.of(refreshed))
                    .build())
                .queue(success -> onComplete.run(), failure -> {
                    log.debug("Skipping partial V2 control panel update for {}: {}", ticket.getFormattedTicketId(), failure.getMessage());
                    onComplete.run();
                });
        } catch (RuntimeException exception) {
            log.warn("Couldn't update the controls for {}", ticket.getFormattedTicketId(), exception);
            onComplete.run();
        }
    }

    private static boolean isTicketControlRow(ActionRow row) {
        return row.getActionComponents().stream().anyMatch(component ->
            component.getCustomId().startsWith("ticket:action:") || component.getCustomId().equals("ticket:status-select")
        );
    }

    static Container refreshOpeningContainer(Container existing, String details, List<ActionRow> controls, int accentColor) {
        List<ContainerChildComponent> components = new ArrayList<>();
        for (var component : existing.getComponents()) {
            if (component.getUniqueId() == OPENING_DETAILS_ID) {
                components.add(TextDisplay.of(details).withUniqueId(OPENING_DETAILS_ID));
            } else if (component.getType() != net.dv8tion.jda.api.components.Component.Type.ACTION_ROW
                || !isTicketControlRow(component.asActionRow())) {
                components.add(component);
            }
        }
        components.addAll(controls);
        return existing.withComponents(components).withAccentColor(accentColor);
    }

    private OpeningPost buildOpeningPost(Ticket ticket, User owner, String categoryName, String description) {
        String details = openingDetails(ticket);
        String heading = "# " + limitText(categoryName, 300) + "\n-# Ticket " + ticket.getFormattedTicketId();
        String opened = "Opened by " + owner.getAsMention() + " <t:" + ticket.getCreatedAt() / 1_000 + ":R>";
        String footer = "-# User ID: " + ticket.getOwnerId() + " \u2022 <t:" + ticket.getCreatedAt() / 1_000 + ":f>";
        OpeningText text = splitOpeningText(heading + opened, details, footer, openingBody(ticket, description));

        List<ContainerChildComponent> components = new ArrayList<>();
        components.add(Section.of(Thumbnail.fromUrl(owner.getEffectiveAvatarUrl()), TextDisplay.of(heading), TextDisplay.of(opened)));
        components.add(TextDisplay.of(details).withUniqueId(OPENING_DETAILS_ID));
        components.add(Separator.createDivider(Separator.Spacing.LARGE));
        if (!text.visibleBody().isEmpty()) {
            components.add(TextDisplay.of(text.visibleBody()));
        }
        components.add(Separator.createDivider(Separator.Spacing.LARGE));
        components.add(TextDisplay.of(footer));
        components.addAll(buildControlPanelComponents(ticket));
        Container container = Container.of(components).withAccentColor(getStatusColor(ticket.getStatus()));
        MessageCreateData message = new MessageCreateBuilder()
            .useComponentsV2(true)
            .setComponents(List.of(container))
            .setAllowedMentions(List.of())
            .mentionUsers(ticket.getOwnerId())
            .build();
        return new OpeningPost(message, text.overflow());
    }

    private String openingDetails(Ticket ticket) {
        String emoji = config.getStatusEmoji(ticket.getStatus()).map(value -> value + " ").orElse("");
        return emoji + "**" + limitText(config.getStatusDisplayName(ticket.getStatus()), 200) + "**\u2003\u2003"
            + (ticket.isClaimed() ? "\uD83D\uDE4B Claimed by <@" + ticket.getClaimedById() + ">" : "\uD83D\uDE4B Waiting for someone to claim it");
    }

    static OpeningText splitOpeningText(String heading, String details, String subtext, String body) {
        int fixedLength = heading.length() + details.length() + subtext.length();
        // Keep the boundary stable when the status or claimant text changes, so existing
        // follow-up messages continue exactly where the opening container ends.
        int bodyLength = Math.min(OPENING_BODY_LIMIT, Math.max(0, Message.MAX_CONTENT_LENGTH_COMPONENT_V2 - fixedLength));
        int visibleEnd = Math.min(body.length(), bodyLength);
        if (visibleEnd > 0 && visibleEnd < body.length()
            && Character.isHighSurrogate(body.charAt(visibleEnd - 1))
            && Character.isLowSurrogate(body.charAt(visibleEnd))) {
            visibleEnd--;
        }
        String visibleBody = body.substring(0, visibleEnd);
        return new OpeningText(visibleBody, body.substring(visibleBody.length()));
    }

    /** The submitted form. Tickets with fields leave the description out, because it repeats the same answers. */
    static String openingBody(Ticket ticket, String description) {
        if (!ticket.hasCustomFields()) {
            return "### Description\n" + description;
        }

        StringBuilder body = new StringBuilder();
        for (var field : ticket.getCustomFieldValues()) {
            body.append("### ").append(field.getLabel()).append("\n")
                .append(field.getValue()).append("\n\n");
        }
        return body.toString().trim();
    }

    private static String limitText(String text, int maxLength) {
        return text.length() <= maxLength ? text : text.substring(0, maxLength);
    }

    private static int getStatusColor(TicketStatus status) {
        return switch (status) {
            case CLOSED -> 0xED4245;
            case IN_PROGRESS -> 0xFEE75C;
            case AWAITING_RESPONSE -> 0xFAA61A;
            case OPEN -> 0x57F287;
        };
    }

    private record OpeningPost(MessageCreateData message, String overflow) {
    }

    record OpeningText(String visibleBody, String overflow) {
    }

    private List<ActionRow> buildControlPanelComponents(Ticket ticket) {
        List<ActionRow> rows = new ArrayList<>();

        // Add claim button if applicable (kept as a button for quick access)
        TicketAction claimAction = BuiltInTicketActions.CLAIM;
        if (claimAction.isVisible(ticket)) {
            Button claimButton = Button.of(claimAction.getStyle(), "ticket:action:" + claimAction.getId(), claimAction.getLabel())
                .withEmoji(Emoji.fromUnicode("\uD83D\uDE4B"));
            if (!claimAction.isEnabled(ticket)) {
                claimButton = claimButton.withDisabled(true);
            }
            rows.add(ActionRow.of(claimButton));
        }

        // Build status transition select menu
        List<TicketStatusTransition> transitions = config.getAllowedTransitions(ticket.getStatus());
        List<SelectOption> options = new ArrayList<>();

        for (TicketStatusTransition transition : transitions) {
            TicketStatus targetStatus = TicketStatus.fromId(transition.getTargetStatusId());
            if (targetStatus == ticket.getStatus()) {
                continue; // Skip if already in this status
            }

            String label = transition.getButtonLabel() != null && !transition.getButtonLabel().isEmpty()
                ? transition.getButtonLabel()
                : config.getStatusDisplayName(targetStatus);

            String description = getStatusTransitionDescription(targetStatus);

            SelectOption option = SelectOption.of(label, transition.getTargetStatusId())
                .withDescription(description);

            // Add emoji if configured
            Optional<String> emoji = config.getStatusEmoji(targetStatus);
            if (emoji.isPresent()) {
                option = option.withEmoji(Emoji.fromUnicode(emoji.get()));
            }

            options.add(option);
        }

        if (!options.isEmpty()) {
            // Show current status in placeholder
            String currentStatusName = config.getStatusDisplayName(ticket.getStatus());
            Optional<String> currentEmoji = config.getStatusEmoji(ticket.getStatus());
            String placeholder = currentEmoji.map(e -> e + " ").orElse("") + currentStatusName;

            StringSelectMenu statusMenu = StringSelectMenu.create("ticket:status-select")
                .setPlaceholder(placeholder)
                .addOptions(options)
                .build();
            rows.add(ActionRow.of(statusMenu));
        }

        return rows;
    }

    /**
     * Get a brief description for a status transition.
     */
    private String getStatusTransitionDescription(TicketStatus targetStatus) {
        return switch (targetStatus) {
            case OPEN -> "Mark as open and awaiting staff";
            case IN_PROGRESS -> "Staff is actively working on this";
            case AWAITING_RESPONSE -> "Waiting for user response";
            case CLOSED -> "Close this ticket";
        };
    }

    private void addTicketRolePermissions(TextChannel channel, boolean canGrantPinMessages) {
        String ticketRoleId = config.getTicketRoleId();
        if (ticketRoleId == null || ticketRoleId.isEmpty()) {
            return;
        }

        RoleManager.getRoleById(ticketRoleId).ifPresent(role -> {
            var action = channel.upsertPermissionOverride(role)
                .grant(Permission.VIEW_CHANNEL, Permission.MESSAGE_SEND, Permission.MESSAGE_HISTORY,
                    Permission.MESSAGE_ATTACH_FILES, Permission.MESSAGE_MANAGE);
            if (canGrantPinMessages) {
                action.grant(Permission.PIN_MESSAGES);
            }
            action.queue(
                success -> log.debug("Added ticket role permissions to channel {}", channel.getName()),
                error -> log.debug("Failed to add ticket role permissions to channel {}", channel.getName())
            );
        });
    }

    private void grantBotPinMessages(TextChannel channel) {
        try {
            channel.upsertPermissionOverride(channel.getGuild().getSelfMember())
                .grant(Permission.PIN_MESSAGES)
                .queue(null, error -> log.warn("Created ticket channel {} without PIN_MESSAGES for the bot", channel.getId(), error));
        } catch (RuntimeException exception) {
            log.warn("Created ticket channel {} without PIN_MESSAGES for the bot", channel.getId(), exception);
        }
    }

    private boolean canGrantPinMessages(TextChannel channel) {
        Member selfMember = channel.getGuild().getSelfMember();
        return TicketPermissionGrant.mayGrantPinMessages(
            selfMember.hasPermission(Permission.ADMINISTRATOR),
            PermissionUtil.getExplicitPermission(channel, selfMember, false),
            PermissionUtil.getEffectivePermission(channel, selfMember)
        );
    }

    private void pingTicketRole(TextChannel channel) {
        String ticketRoleId = config.getTicketRoleId();
        if (ticketRoleId != null && !ticketRoleId.isEmpty()) {
            channel.sendMessage("<@&" + ticketRoleId + ">").queue(
                null,
                error -> log.error("Failed to ping ticket role in channel {}", channel.getId(), error)
            );
        }
    }

    /**
     * Create a private thread for internal staff discussions.
     * Only staff members with the ticket role can see this thread.
     */
    private void createInternalThread(TextChannel channel, Ticket ticket) {
        try {
            String threadName = "Internal - " + ticket.getFormattedTicketId();
            ThreadChannel thread = channel.createThreadChannel(threadName, true).complete();

            ticket.setInternalThreadId(thread.getId());
            ticketRepository.saveToDatabase(ticket);

            // Add all staff members with the ticket role to the thread
            // Stagger requests to avoid rate limiting
            String ticketRoleId = config.getTicketRoleId();
            if (ticketRoleId != null && !ticketRoleId.isEmpty()) {
                RoleManager.getRoleById(ticketRoleId).ifPresent(role -> {
                    List<Member> members = channel.getGuild().getMembersWithRoles(role);
                    for (int i = 0; i < members.size(); i++) {
                        Member member = members.get(i);
                        // Stagger each request by 100ms to avoid rate limits
                        thread.addThreadMember(member).queueAfter(i * 100L, java.util.concurrent.TimeUnit.MILLISECONDS,
                            null,
                            error -> log.debug("Could not add {} to internal thread", member.getId())
                        );
                    }
                });
            }

            // Send initial message
            thread.sendMessage("**Internal Staff Discussion**\nThis thread is only visible to staff. Use it for internal notes about this ticket.").queue();

            log.debug("Created internal thread {} for ticket {}", thread.getId(), ticket.getFormattedTicketId());
        } catch (Exception e) {
            log.error("Failed to create internal thread for ticket {}", ticket.getFormattedTicketId(), e);
        }
    }

}
