package dev.drimtim.smpinvites.config;

/** Every message in messages.yml. */
public enum MessageKey {
    ERROR_STORAGE("error.storage"),
    ERROR_INVALID_NAME("error.invalid-name"),
    ERROR_NOT_A_MEMBER("error.not-a-member"),
    ERROR_COOLDOWN("error.cooldown"),

    KICK_NOT_INVITED("kick.not-invited"),
    KICK_WRONG_CASE("kick.wrong-case"),
    KICK_REMOVED("kick.removed"),
    KICK_STORAGE("kick.storage"),

    INVITE_HELP("invite.help"),
    INVITE_SENT("invite.sent"),
    INVITE_ALREADY_MEMBER("invite.already-member"),
    INVITE_NONE_LEFT("invite.none-left"),
    INVITE_CANCELLED("invite.cancelled"),
    INVITE_NOT_YOURS("invite.not-yours"),
    INVITE_ALREADY_JOINED("invite.already-joined"),
    INVITE_FRIEND_JOINED("invite.friend-joined"),

    LIST_SUMMARY("list.summary"),
    LIST_PENDING("list.pending"),
    LIST_JOINED("list.joined"),
    LIST_NAME("list.name"),
    LIST_SEPARATOR("list.separator"),
    LIST_NONE("list.none"),
    LIST_CANCEL_HOVER("list.cancel-hover"),

    ADMIN_HELP("admin.help"),
    ADMIN_ADDED("admin.added"),
    ADMIN_REMOVED("admin.removed"),
    ADMIN_GAVE("admin.gave"),
    ADMIN_RECEIVED("admin.received"),
    ADMIN_NOT_FOUND("admin.not-found"),
    ADMIN_RELOADED("admin.reloaded"),
    ADMIN_RELOAD_FAILED("admin.reload-failed"),

    TREE_TITLE("tree.title"),
    TREE_ROOTS_TITLE("tree.roots-title"),
    TREE_UP("tree.up"),
    TREE_EMPTY("tree.empty"),
    TREE_GUIDES("tree.guides"),
    TREE_JOINED("tree.joined"),
    TREE_PENDING("tree.pending"),
    TREE_HIDDEN("tree.hidden"),
    TREE_HOVER_INVITER("tree.hover.inviter"),
    TREE_HOVER_NO_INVITER("tree.hover.no-inviter"),
    TREE_HOVER_INVITED("tree.hover.invited"),
    TREE_HOVER_JOINED("tree.hover.joined"),
    TREE_HOVER_ALLOWANCE("tree.hover.allowance"),
    TREE_HOVER_OPEN("tree.hover.open"),
    TREE_PREVIOUS("tree.previous"),
    TREE_PAGE("tree.page"),
    TREE_NEXT("tree.next");

    private final String path;

    MessageKey(String path) {
        this.path = path;
    }

    public String path() {
        return path;
    }
}
