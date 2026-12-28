package net.hypixel.nerdbot.tickets.service;

import net.dv8tion.jda.api.Permission;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TicketPermissionGrantTest {

    @Test
    void permitsAdministrators() {
        assertTrue(TicketPermissionGrant.mayGrantPinMessages(true, 0, 0));
    }

    @Test
    void permitsBotsThatAlreadyHavePinMessages() {
        assertTrue(TicketPermissionGrant.mayGrantPinMessages(false, 0, Permission.PIN_MESSAGES.getRawValue()));
    }

    @Test
    void permitsAnExplicitChannelManagePermissionsOverride() {
        assertTrue(TicketPermissionGrant.mayGrantPinMessages(false, Permission.MANAGE_PERMISSIONS.getRawValue(), 0));
    }

    @Test
    void rejectsAnEscalatingGrant() {
        assertFalse(TicketPermissionGrant.mayGrantPinMessages(false, 0, 0));
    }
}
