package net.hypixel.nerdbot.tickets.service;

import lombok.extern.slf4j.Slf4j;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.exceptions.ErrorHandler;
import net.dv8tion.jda.api.requests.ErrorResponse;
import net.dv8tion.jda.api.utils.messages.MessageCreateData;
import net.dv8tion.jda.api.utils.messages.MessageEditData;
import net.hypixel.nerdbot.tickets.config.TicketConfig;
import net.hypixel.nerdbot.tickets.repository.TicketPanelRepository;
import net.hypixel.nerdbot.tickets.util.TicketPanels;
import org.bson.Document;

import java.util.concurrent.CompletableFuture;

/** Posts ticket panels, and updates them after the categories in the config change. */
@Slf4j
public class TicketPanelService {

    private final TicketConfig config;
    private final TicketPanelRepository repository;

    public TicketPanelService(TicketConfig config, TicketPanelRepository repository) {
        this.config = config;
        this.repository = repository;
    }

    public CompletableFuture<Message> post(TextChannel channel, String title, String description) {
        MessageCreateData panel = panel(channel.getGuild(), title, description);
        return channel.sendMessage(panel).submit().whenComplete((message, error) -> {
            if (message != null) {
                repository.saveToDatabase(new Document("messageId", message.getId())
                    .append("channelId", channel.getId())
                    .append("title", title)
                    .append("description", description)
                    .append("shown", panel.toData().toString()));
            }
        });
    }

    /** Run at startup, because that is when the config is read. Panels that already match are left alone. */
    public void refreshPostedPanels(JDA jda) {
        for (Document posted : repository.getAllDocuments()) {
            posted.remove("_id");
            String messageId = posted.getString("messageId");
            TextChannel channel = jda.getTextChannelById(posted.getString("channelId"));
            if (channel == null) {
                log.warn("Can't see the channel of ticket panel {}, so it may be out of date", messageId);
                continue;
            }

            MessageCreateData panel = panel(channel.getGuild(), posted.getString("title"), posted.getString("description"));
            String shown = panel.toData().toString();
            if (shown.equals(posted.getString("shown"))) {
                continue;
            }

            channel.editMessageById(messageId, MessageEditData.fromCreateData(panel)).queue(
                message -> {
                    repository.saveToDatabase(posted.append("shown", shown));
                    log.info("Updated ticket panel {} in #{}", messageId, channel.getName());
                },
                new ErrorHandler(error -> log.error("Failed to update ticket panel {}", messageId, error))
                    .handle(ErrorResponse.UNKNOWN_MESSAGE, error -> repository.deleteFromDatabase(messageId))
            );
        }
    }

    private MessageCreateData panel(Guild guild, String title, String description) {
        String serverIcon = guild.getIconUrl();
        String iconUrl = serverIcon != null ? serverIcon : guild.getJDA().getSelfUser().getEffectiveAvatarUrl();
        return TicketPanels.panel(config, title, description, iconUrl);
    }
}
