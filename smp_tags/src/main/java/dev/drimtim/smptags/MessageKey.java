package dev.drimtim.smptags;

/** Every message in messages.yml. */
enum MessageKey {
    CHAT_LOADING("chat.loading"),
    CHAT_FAILED("chat.failed"),
    CHAT_BOUGHT("chat.bought"),
    CHAT_RELOADED("chat.reloaded"),
    CHAT_RELOAD_FAILED("chat.reload-failed"),

    MENU_TITLE("menu.title"),
    MENU_BALANCE("menu.balance"),
    MENU_UNEQUIP("menu.unequip"),
    MENU_UNEQUIP_NONE("menu.unequip-none"),
    MENU_CLOSE("menu.close"),
    MENU_PAGE("menu.page"),
    MENU_TAG("menu.tag"),
    MENU_PREVIOUS("menu.previous"),
    MENU_PREVIOUS_NONE("menu.previous-none"),
    MENU_NEXT("menu.next"),
    MENU_NEXT_NONE("menu.next-none"),
    MENU_BUBBLES_ON("menu.bubbles-on"),
    MENU_BUBBLES_OFF("menu.bubbles-off"),

    BORDER_BALANCE("border.balance"),
    BORDER_BUBBLES_ON("border.bubbles-on"),
    BORDER_BUBBLES_OFF("border.bubbles-off"),
    BORDER_BUTTON("border.button"),
    BORDER_BUTTON_NONE("border.button-none"),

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
