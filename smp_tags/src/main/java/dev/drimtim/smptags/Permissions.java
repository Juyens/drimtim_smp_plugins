package dev.drimtim.smptags;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.luckperms.api.LuckPerms;
import net.luckperms.api.node.NodeType;
import net.luckperms.api.node.types.PermissionNode;

/** Changes the permissions of a player, never of their rank, so they stay if it changes. */
final class Permissions {

    private final LuckPerms luckPerms;

    Permissions(LuckPerms luckPerms) {
        this.luckPerms = luckPerms;
    }

    CompletableFuture<Void> set(UUID player, String permission, boolean value) {
        return luckPerms.getUserManager().modifyUser(player, user -> {
            user.data().clear(NodeType.PERMISSION.predicate(node -> node.getPermission().equals(permission)));
            user.data().add(PermissionNode.builder(permission).value(value).build());
        });
    }
}
