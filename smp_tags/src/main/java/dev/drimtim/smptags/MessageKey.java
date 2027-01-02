package dev.drimtim.smptags;

/** Every message in messages.yml. */
enum MessageKey {
    CHAT_LOADING("chat.loading"),
    CHAT_FAILED("chat.failed"),
    CHAT_BOUGHT("chat.bought"),
    CHAT_RELOADED("chat.reloaded"),
    CHAT_RELOAD_FAILED("chat.reload-failed"),

    MENU_TITLE("menu.title"),
    MENU_HEADER("menu.header"),
    MENU_HEADER_SINGLE("menu.header-single"),
    MENU_TAG("menu.tag"),
    MENU_TAG_EQUIPPED("menu.tag-equipped"),
    MENU_SOON("menu.soon"),
    MENU_PREVIOUS("menu.previous"),
    MENU_PREVIOUS_NONE("menu.previous-none"),
    MENU_NEXT("menu.next"),
    MENU_NEXT_NONE("menu.next-none"),
    MENU_BUBBLES_ON("menu.bubbles-on"),
    MENU_BUBBLES_OFF("menu.bubbles-off"),

    TOOLTIP_BUY("tooltip.buy"),
    TOOLTIP_TOO_EXPENSIVE("tooltip.too-expensive"),
    TOOLTIP_OWNED("tooltip.owned"),
    TOOLTIP_EQUIPPED("tooltip.equipped"),
    TOOLTIP_BUBBLES("tooltip.bubbles"),

    PURCHASE_TITLE("purchase.title"),
    PURCHASE_BODY("purchase.body"),
    PURCHASE_BODY_TOO_EXPENSIVE("purchase.body-too-expensive"),
    PURCHASE_CONFIRM("purchase.confirm"),
    PURCHASE_CANCEL("purchase.cancel"),
    PURCHASE_BACK("purchase.back");

    private final String path;

    MessageKey(String path) {
        this.path = path;
    }

    String path() {
        return path;
    }
}
