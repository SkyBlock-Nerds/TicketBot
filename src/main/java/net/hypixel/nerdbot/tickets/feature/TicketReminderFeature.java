package net.hypixel.nerdbot.tickets.feature;

import net.hypixel.nerdbot.tickets.TicketBot;

import lombok.extern.slf4j.Slf4j;
import net.hypixel.nerdbot.tickets.service.TicketService;
import net.hypixel.nerdbot.discord.api.feature.BotFeature;
import net.hypixel.nerdbot.discord.api.feature.SchedulableFeature;
import net.hypixel.nerdbot.discord.config.DiscordBotConfig;
import net.hypixel.nerdbot.tickets.config.TicketConfig;
import net.hypixel.nerdbot.discord.util.DiscordBotEnvironment;

import java.util.concurrent.TimeUnit;

/**
 * Periodically checks open tickets and sends
 * reminder pings based on the configured thresholds.
 */
@Slf4j
public class TicketReminderFeature extends BotFeature implements SchedulableFeature {

    @Override
    public long defaultInitialDelayMs(DiscordBotConfig config) {
        return TimeUnit.MINUTES.toMillis(2);
    }

    @Override
    public long defaultPeriodMs(DiscordBotConfig config) {
        TicketConfig ticketConfig = TicketBot.config().getTicketConfig();
        int intervalMinutes = ticketConfig.getReminderCheckIntervalMinutes();

        return intervalMinutes > 0
            ? TimeUnit.MINUTES.toMillis(intervalMinutes)
            : TimeUnit.MINUTES.toMillis(30);
    }

    @Override
    public void executeTask() throws Exception {
        TicketConfig config = TicketBot.config().getTicketConfig();
        if (!config.isRemindersEnabled()) {
            return;
        }

        TicketService.getInstance().sendReminders();
    }

    @Override
    public void onFeatureStart() {
        TicketConfig config = TicketBot.config().getTicketConfig();
        if (config.isRemindersEnabled()) {
            log.info("Ticket reminder feature started (check interval: {} minutes)",
                config.getReminderCheckIntervalMinutes());
        } else {
            log.info("Ticket reminder feature started but reminders are disabled");
        }
    }

    @Override
    public void onFeatureEnd() {
        TicketBot.bulkJobPace().close();
        log.info("Ticket reminder feature stopped");
    }
}
