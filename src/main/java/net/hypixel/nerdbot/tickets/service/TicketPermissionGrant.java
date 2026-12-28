package net.hypixel.nerdbot.tickets.service;

import net.dv8tion.jda.api.Permission;

/** Mirrors JDA's permission-override escalation check for PIN_MESSAGES. */
final class TicketPermissionGrant {

    private TicketPermissionGrant() {
    }

    static boolean mayGrantPinMessages(boolean administrator, long explicitChannelPermissions, long effectiveChannelPermissions) {
        return administrator
            || (explicitChannelPermissions & Permission.MANAGE_PERMISSIONS.getRawValue()) != 0
            || (effectiveChannelPermissions & Permission.PIN_MESSAGES.getRawValue()) != 0;
    }
}
