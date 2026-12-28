package net.hypixel.nerdbot.tickets.repository;

import com.mongodb.client.MongoClient;
import net.hypixel.nerdbot.marmalade.storage.repository.Repository;
import org.bson.Document;

/** Remembers where ticket panels were posted, so they can follow changes to the categories. */
public class TicketPanelRepository extends Repository<Document> {

    public TicketPanelRepository(MongoClient mongoClient, String databaseName) {
        super(mongoClient, databaseName, "ticket_panels", "messageId");
    }

    @Override
    protected String getId(Document entity) {
        return entity.getString("messageId");
    }
}
