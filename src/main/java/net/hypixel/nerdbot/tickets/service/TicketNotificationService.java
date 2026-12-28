package net.hypixel.nerdbot.tickets.service;

import lombok.extern.slf4j.Slf4j;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.entities.channel.concrete.ThreadChannel;
import net.dv8tion.jda.api.exceptions.ErrorResponseException;
import net.dv8tion.jda.api.requests.ErrorResponse;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.components.container.Container;
import net.dv8tion.jda.api.components.textdisplay.TextDisplay;
import net.dv8tion.jda.api.utils.messages.MessageCreateBuilder;
import net.hypixel.nerdbot.tickets.util.TicketText;
import net.hypixel.nerdbot.marmalade.discord.EmbedFactory;
import net.hypixel.nerdbot.tickets.config.TicketConfig;
import net.hypixel.nerdbot.tickets.config.TicketReminderThreshold;
import net.hypixel.nerdbot.tickets.model.Ticket;
import net.hypixel.nerdbot.discord.util.DiscordBotEnvironment;

import java.util.List;

/**
 * Sends ticket notifications via DM (closure/reopen) and reminder messages to channels.
 */
@Slf4j
public class TicketNotificationService {

    private final TicketConfig config;

    public TicketNotificationService(TicketConfig config) {
        this.config = config;
    }

    /**
     * Notify the ticket owner via DM that their ticket was closed.
     *
     * @param ticket   ticket that was closed
     * @param closedBy staff user who closed it (null for auto-close)
     * @param reason   optional closure reason
     */
    public void notifyTicketClosed(Ticket ticket, User closedBy, String reason) {
        User owner = DiscordBotEnvironment.getBot().getJDA().getUserById(ticket.getOwnerId());
        if (owner == null) {
            log.debug("Cannot notify closure - ticket owner {} not found", ticket.getOwnerId());
            return;
        }

        String closedByText = closedBy != null ? closedBy.getEffectiveName() : "System (Auto-close)";

        EmbedBuilder embed = EmbedFactory.error("Ticket Closed", "Your ticket **" + ticket.getFormattedTicketId() + "** has been closed.")
            .addField("Closed By", closedByText, true)
            .addField("Reason", reason != null ? reason : "No reason provided", true)
            .setFooter("If you need further assistance, feel free to open a new ticket.");

        owner.openPrivateChannel()
            .flatMap(ch -> ch.sendMessageEmbeds(embed.build()))
            .queue(
                success -> log.debug("Notified user {} of ticket close", owner.getId()),
                error -> handleCloseNotificationFailure(ticket, owner, error)
            );
    }

    /**
     * Notify the ticket owner via DM that their ticket was reopened.
     *
     * @param ticket     ticket that was reopened
     * @param reopenedBy staff user who reopened it
     */
    public void notifyTicketReopened(Ticket ticket, User reopenedBy) {
        User owner = DiscordBotEnvironment.getBot().getJDA().getUserById(ticket.getOwnerId());
        if (owner == null) {
            log.debug("Cannot notify reopen - ticket owner {} not found", ticket.getOwnerId());
            return;
        }

        EmbedBuilder embed = EmbedFactory.success("Ticket Reopened", "Your ticket **" + ticket.getFormattedTicketId() + "** has been reopened.")
            .addField("Reopened By", reopenedBy.getEffectiveName(), true)
            .addField("Channel", "<#" + ticket.getChannelId() + ">", true)
            .setFooter("You can continue the conversation in the ticket channel.");

        owner.openPrivateChannel()
            .flatMap(ch -> ch.sendMessageEmbeds(embed.build()))
            .queue(
                success -> log.debug("Notified user {} of ticket reopen", owner.getId()),
                error -> logNotificationFailure("reopened", owner, error)
            );
    }

    /**
     * Post a reminder message into the ticket channel.
     *
     * @param ticket             ticket being reminded
     * @param threshold          reminder configuration triggering this send
     * @param actualHoursWaiting actual hours the ticket has been waiting
     */
    public void sendReminderToChannel(Ticket ticket, TicketReminderThreshold threshold, long actualHoursWaiting) {
        TextChannel channel = DiscordBotEnvironment.getBot().getJDA().getTextChannelById(ticket.getChannelId());
        if (channel == null) {
            log.debug("Cannot send reminder - channel {} not found", ticket.getChannelId());
            return;
        }

        String reminderText = threshold.getMessage().replace("{hours}", String.valueOf(actualHoursWaiting));
        StringBuilder message = new StringBuilder();
        message.append(":bell: **Reminder:** ").append(reminderText);

        if (threshold.isPingStaff() && config.getTicketRoleId() != null && !config.getTicketRoleId().isEmpty()) {
            message.append("\n<@&").append(config.getTicketRoleId()).append(">");
        }

        channel.sendMessage(message.toString()).queue(
            null,
            error -> log.error("Failed to send reminder to channel {}", ticket.getChannelId(), error)
        );
    }

    /**
     * Send an embed to the ticket channel notifying that the ticket was claimed.
     *
     * @param ticket    ticket that was claimed
     * @param claimedBy staff user who claimed it
     */
    public void notifyTicketClaimedInChannel(Ticket ticket, User claimedBy) {
        TextChannel channel = DiscordBotEnvironment.getBot().getJDA().getTextChannelById(ticket.getChannelId());
        if (channel == null) {
            log.debug("Cannot notify claim - channel {} not found", ticket.getChannelId());
            return;
        }

        sendCard(channel, "### \uD83D\uDE4B " + claimedBy.getAsMention() + " is handling this ticket", 0xFEE75C);
    }

    /**
     * Send a message to a ticket channel with proper error handling.
     *
     * @param ticket  the ticket
     * @param message the message to send
     */
    public void sendToChannel(Ticket ticket, String message) {
        TextChannel channel = DiscordBotEnvironment.getBot().getJDA().getTextChannelById(ticket.getChannelId());
        if (channel == null) {
            log.debug("Cannot send message - channel {} not found", ticket.getChannelId());
            return;
        }

        channel.sendMessage(message).queue(
            null,
            error -> log.error("Failed to send message to channel {}", ticket.getChannelId(), error)
        );
    }

    private void handleCloseNotificationFailure(Ticket ticket, User owner, Throwable error) {
        if (!isCannotSendToUser(error)) {
            log.error("Failed to notify user {} of ticket close", owner.getId(), error);
            return;
        }

        log.info("Could not notify user {} that ticket {} was closed because their DMs are disabled",
            owner.getId(), ticket.getFormattedTicketId());
        if (ticket.getInternalThreadId() == null) {
            return;
        }
        ThreadChannel thread = DiscordBotEnvironment.getBot().getJDA().getThreadChannelById(ticket.getInternalThreadId());
        if (thread != null) {
            thread.sendMessage("Owner was not told that this ticket was closed because their DMs are disabled.").queue(
                null,
                threadError -> log.debug("Failed to note unavailable close DM for ticket {}", ticket.getFormattedTicketId(), threadError)
            );
        }
    }

    private void logNotificationFailure(String action, User owner, Throwable error) {
        if (isCannotSendToUser(error)) {
            log.info("Could not notify user {} that their ticket was {} because their DMs are disabled", owner.getId(), action);
        } else {
            log.error("Failed to notify user {} that their ticket was {}", owner.getId(), action, error);
        }
    }

    static boolean isCannotSendToUser(Throwable error) {
        Throwable current = error;
        while (current != null) {
            if (current instanceof ErrorResponseException response
                && response.getErrorResponse() == ErrorResponse.CANNOT_SEND_TO_USER) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    /** Posts who reopened the ticket. */
    public void notifyTicketReopenedInChannel(Ticket ticket, User reopenedBy, String reason) {
        TextChannel channel = DiscordBotEnvironment.getBot().getJDA().getTextChannelById(ticket.getChannelId());
        if (channel == null) {
            log.debug("Cannot notify reopen - channel {} not found", ticket.getChannelId());
            return;
        }

        sendCard(channel, "## \uD83D\uDD13 Ticket reopened\nReopened by " + reopenedBy.getAsMention()
            + (reason != null && !reason.isBlank() ? "\n### Reason\n" + TicketText.truncate(reason, 2_000) : ""), 0x57F287);
    }

    private static void sendCard(TextChannel channel, String text, int color) {
        channel.sendMessage(new MessageCreateBuilder()
                .useComponentsV2(true)
                .setComponents(List.of(Container.of(TextDisplay.of(text)).withAccentColor(color)))
                .setAllowedMentions(List.of())
                .build())
            .queue(null, error -> log.error("Failed to send message to channel {}", channel.getId(), error));
    }
}
