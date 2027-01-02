package dev.drimtim.smppets.menu;

/** What the fixed buttons of a menu can do. In the files they are written like {@code main-menu}. */
enum Action {
    CLOSE,
    PREVIOUS_PAGE,
    NEXT_PAGE,

    MAIN_MENU,
    PET_MENU,
    UNLOCK_MENU,
    SKINS_MENU,
    LEVELS_MENU,

    /** Puts away the pet that is out. */
    REMOVE,
    RIDE,
    RENAME,
    SIT
}
