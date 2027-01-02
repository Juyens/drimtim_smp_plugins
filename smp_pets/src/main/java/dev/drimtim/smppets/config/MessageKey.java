package dev.drimtim.smppets.config;

/** Every message in messages.yml. */
public enum MessageKey {
    HELP_HEADER("help.header"),
    HELP_PLAYER("help.player"),
    HELP_ADMIN("help.admin"),
    HELP_FOOTER("help.footer"),

    ERROR_STORAGE("error.storage"),
    ERROR_LOADING("error.loading"),
    ERROR_NO_SUCH_PET("error.no-such-pet"),
    ERROR_NO_SUCH_FRAGMENT("error.no-such-fragment"),
    ERROR_NO_SUCH_PLAYER("error.no-such-player"),
    ERROR_NOT_OWNED("error.not-owned"),
    ERROR_NO_ACTIVE_PET("error.no-active-pet"),
    ERROR_BAD_WORLD("error.bad-world"),
    ERROR_CANNOT_RIDE("error.cannot-ride"),
    ERROR_NO_PERMISSION("error.no-permission"),

    PET_LABEL("pet.label"),
    PET_SUMMONED("pet.summoned"),
    PET_DISMISSED("pet.dismissed"),
    PET_SITTING("pet.sitting"),
    PET_FOLLOWING("pet.following"),
    PET_UNLOCKED("pet.unlocked"),
    PET_LEVELED_UP("pet.leveled-up"),
    PET_SKIN_CHANGED("pet.skin-changed"),
    PET_SKIN_UNLOCKED("pet.skin-unlocked"),
    PET_NOT_ENOUGH("pet.not-enough"),
    PET_RENAMED("pet.renamed"),
    PET_NAME_RESET("pet.name-reset"),
    PET_NAME_TOO_LONG("pet.name-too-long"),
    PET_NAME_BLOCKED("pet.name-blocked"),
    PET_RENAME_PROMPT("pet.rename-prompt"),
    PET_MAX_LEVEL("pet.max-level"),
    PET_NO_SKINS("pet.no-skins"),
    PET_RENAME_CANCELLED("pet.rename-cancelled"),

    FRAGMENTS_REDEEMED("fragments.redeemed"),
    FRAGMENTS_RECEIVED("fragments.received"),
    FRAGMENTS_TITLE("fragments.title"),
    FRAGMENTS_LINE("fragments.line"),
    FRAGMENTS_EMPTY("fragments.empty"),
    FRAGMENTS_UNKNOWN_ITEM("fragments.unknown-item"),

    ADMIN_BALANCE_SET("admin.balance-set"),
    ADMIN_ITEMS_GIVEN("admin.items-given"),
    ADMIN_PET_GRANTED("admin.pet-granted"),
    ADMIN_PET_REVOKED("admin.pet-revoked"),
    ADMIN_LEVEL_SET("admin.level-set"),
    ADMIN_DISMISSED("admin.dismissed"),
    ADMIN_OPENED("admin.opened"),
    ADMIN_LIST_TITLE("admin.list-title"),
    ADMIN_LIST_LINE("admin.list-line"),
    ADMIN_DISPLAYED("admin.displayed"),
    ADMIN_NO_MODEL("admin.no-model"),
    ADMIN_DISPLAYS_CLEARED("admin.displays-cleared"),
    ADMIN_RELOADED("admin.reloaded"),
    ADMIN_RELOAD_FAILED("admin.reload-failed"),
    ADMIN_VIEW_TITLE("admin.view-title"),
    ADMIN_VIEW_PET("admin.view-pet"),

    MENU_NO_ABILITIES("menu.no-abilities"),
    MENU_ABILITY("menu.ability"),
    MENU_ABILITY_LOCKED("menu.ability-locked"),
    MENU_PROGRESS("menu.progress"),
    MENU_PROGRESS_DONE("menu.progress-done"),
    MENU_ORIGINAL_SKIN("menu.original-skin"),
    MENU_STATUS_OWNED("menu.status.owned"),
    MENU_STATUS_READY("menu.status.ready"),
    MENU_STATUS_LOCKED("menu.status.locked"),
    MENU_STATUS_IN_USE("menu.status.in-use"),
    MENU_STATUS_USE("menu.status.use"),
    MENU_STATUS_NO_PERMISSION("menu.status.no-permission");

    private final String path;

    MessageKey(String path) {
        this.path = path;
    }

    public String path() {
        return path;
    }
}
