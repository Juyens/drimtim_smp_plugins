package dev.drimtim.smppets.config;

/** Every message in messages.yml. */
public enum MessageKey {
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

    FRAGMENTS_REDEEMED("fragments.redeemed"),
    FRAGMENTS_RECEIVED("fragments.received"),
    FRAGMENTS_TITLE("fragments.title"),
    FRAGMENTS_LINE("fragments.line"),
    FRAGMENTS_EMPTY("fragments.empty"),
    FRAGMENTS_UNKNOWN_ITEM("fragments.unknown-item"),

    ADMIN_HELP("admin.help"),
    ADMIN_BALANCE_SET("admin.balance-set"),
    ADMIN_ITEMS_GIVEN("admin.items-given"),
    ADMIN_PET_GRANTED("admin.pet-granted"),
    ADMIN_PET_REVOKED("admin.pet-revoked"),
    ADMIN_LEVEL_SET("admin.level-set"),
    ADMIN_RELOADED("admin.reloaded"),
    ADMIN_RELOAD_FAILED("admin.reload-failed"),
    ADMIN_VIEW_TITLE("admin.view-title"),
    ADMIN_VIEW_PET("admin.view-pet"),

    MENU_COLLECTION_TITLE("menu.collection.title"),
    MENU_COLLECTION_LOCKED("menu.collection.locked"),
    MENU_COLLECTION_READY("menu.collection.ready"),
    MENU_COLLECTION_SUMMON("menu.collection.summon"),
    MENU_COLLECTION_DISMISS("menu.collection.dismiss"),
    MENU_COLLECTION_OPTIONS("menu.collection.options"),
    MENU_COLLECTION_LEVEL("menu.collection.level"),
    MENU_COLLECTION_COST("menu.collection.cost"),
    MENU_COLLECTION_ABILITIES("menu.collection.abilities"),
    MENU_COLLECTION_ABILITY("menu.collection.ability"),
    MENU_COLLECTION_ABILITY_LOCKED("menu.collection.ability-locked"),
    MENU_COLLECTION_FREE("menu.collection.free"),

    MENU_PROGRESS("menu.progress"),
    MENU_PROGRESS_DONE("menu.progress-done"),

    MENU_PET_TITLE("menu.pet.title"),
    MENU_PET_SUMMON("menu.pet.summon"),
    MENU_PET_DISMISS("menu.pet.dismiss"),
    MENU_PET_SIT("menu.pet.sit"),
    MENU_PET_FOLLOW("menu.pet.follow"),
    MENU_PET_RIDE("menu.pet.ride"),
    MENU_PET_RENAME("menu.pet.rename"),
    MENU_PET_SKINS("menu.pet.skins"),
    MENU_PET_LEVEL_UP("menu.pet.level-up"),
    MENU_PET_LEVEL_UP_HINT("menu.pet.level-up-hint"),
    MENU_PET_LEVEL_LOCKED("menu.pet.level-locked"),
    MENU_PET_MAX_LEVEL("menu.pet.max-level"),

    MENU_SKINS_TITLE("menu.skins.title"),
    MENU_SKINS_DEFAULT("menu.skins.default"),
    MENU_SKINS_IN_USE("menu.skins.in-use"),
    MENU_SKINS_USE("menu.skins.use"),
    MENU_SKINS_READY("menu.skins.ready"),
    MENU_SKINS_LOCKED("menu.skins.locked"),
    MENU_SKINS_NO_PERMISSION("menu.skins.no-permission"),

    MENU_PREVIOUS("menu.previous"),
    MENU_NEXT("menu.next"),
    MENU_BACK("menu.back");

    private final String path;

    MessageKey(String path) {
        this.path = path;
    }

    public String path() {
        return path;
    }
}
