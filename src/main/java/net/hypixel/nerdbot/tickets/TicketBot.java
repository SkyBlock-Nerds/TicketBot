package net.hypixel.nerdbot.tickets;

import lombok.extern.slf4j.Slf4j;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.entities.Activity;
import net.hypixel.nerdbot.discord.AbstractDiscordBot;
import net.hypixel.nerdbot.discord.api.feature.BotFeature;
import net.hypixel.nerdbot.discord.config.DiscordBotConfig;
import net.hypixel.nerdbot.discord.util.Secrets;
import net.hypixel.nerdbot.marmalade.exception.RepositoryException;
import net.hypixel.nerdbot.marmalade.storage.database.Database;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import net.hypixel.nerdbot.discord.util.DiscordBotEnvironment;
import net.hypixel.nerdbot.tickets.listener.TicketListener;
import net.hypixel.nerdbot.tickets.service.BulkJobPace;
import net.hypixel.nerdbot.tickets.service.TicketService;
import net.hypixel.nerdbot.tickets.config.TicketBotConfig;
import net.hypixel.nerdbot.tickets.validation.TicketFormValidation;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Standalone ticket bot that handles ticket creation, management, and lifecycle.
 * Uses the same bot token as the main NerdBot but runs as a separate process
 * focused exclusively on the ticket system.
 */
@Slf4j
public class TicketBot extends AbstractDiscordBot {

    private static final Logger TICKET_LOG = LoggerFactory.getLogger(TicketBot.class);

    private final BulkJobPace bulkJobPace = new BulkJobPace(getDiscordRejections());

    @Override
    protected @NotNull Class<? extends DiscordBotConfig> getConfigClass() {
        return TicketBotConfig.class;
    }

    @Override
    public TicketBotConfig getConfig() {
        return (TicketBotConfig) super.getConfig();
    }

    @Override
    public synchronized void loadConfig() {
        super.loadConfig();
        TicketBotConfig config = getConfig();
        if (config.getTicketConfig() != null) {
            TicketFormValidation.logInvalidTemplates(config.getTicketConfig());
        }
    }

    /**
     * Static helper to get the TicketBotConfig from the current bot instance.
     */
    public static TicketBotConfig config() {
        return (TicketBotConfig) DiscordBotEnvironment.getBot().getConfig();
    }

    /** What jobs over many tickets wait on. Features close it as they stop, so shutdown doesn't wait for a job. */
    public static BulkJobPace bulkJobPace() {
        return ((TicketBot) DiscordBotEnvironment.getBot()).bulkJobPace;
    }

    @Override
    protected @NotNull Database createDatabase() {
        String mongoUri = Secrets.find("db.mongodb.uri").orElse("mongodb://localhost:27017/");
        String databaseName = "skyblock_nerds";
        Database database = new Database(mongoUri, databaseName);

        if (database.isConnected()) {
            try {
                database.getRepositoryManager().registerRepositoriesFromPackage(
                    "net.hypixel.nerdbot.tickets.repository", database.getMongoClient(), databaseName);
            } catch (RepositoryException e) {
                TICKET_LOG.error("Failed to register ticket repositories!", e);
            }
        }

        return database;
    }

    @Override
    protected @NotNull Collection<Object> getEventListeners() {
        List<Object> listeners = new ArrayList<>();

        // Always register the ticket listener - this bot exists solely for tickets
        listeners.add(new TicketListener());

        return listeners;
    }

    @Override
    protected @NotNull Collection<? extends BotFeature> createFeatures() {
        return createConfiguredFeatures();
    }

    @Override
    protected String getSlashCommandBasePackage() {
        return "net.hypixel.nerdbot.tickets.command";
    }

    @Override
    protected @Nullable Activity buildActivity(@NotNull DiscordBotConfig config) {
        return Activity.of(
            Activity.ActivityType.valueOf(config.getActivityType().name()),
            config.getActivity()
        );
    }

    @Override
    protected void onReady(@NotNull JDA jda) {
        super.onReady(jda);

        TicketBotConfig config = getConfig();

        // Start metrics server
        TicketMetrics.startMetricsServer();

        // Initialize ticket system
        if (config.getTicketConfig() != null && !config.getTicketConfig().getTicketCategoryId().isEmpty()) {
            TicketService.getInstance().getPanelService().refreshPostedPanels(jda);
            log.info("Ticket system initialized");
        } else {
            log.warn("Ticket config not found or ticketCategoryId is empty!");
        }
    }

    @Override
    protected void onShutdown() {
        log.info("Ticket bot shutting down...");
        bulkJobPace.close();
        TicketMetrics.stopMetricsServer();
    }

}
