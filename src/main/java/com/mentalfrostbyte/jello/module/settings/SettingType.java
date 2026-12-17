package com.mentalfrostbyte.jello.module.settings;

public enum SettingType {
    BOOLEAN,
    NUMBER,
    INPUT,
    MODE,
    UNUSED,
    SUBOPTION,
    TEXTBOX,
    BOOLEAN2,
    COLOR,
    SPEEDRAMP,
    BLOCK_LIST,
    ITEM_LIST,
    ENTITY_TYPE_LIST,
    KEYBIND,
    STRING_LIST,
    /** Any other {@code RegistryListSetting} (sounds, packet types): the same picker, without item icons. */
    REGISTRY_LIST,
    /** A {@code ButtonSetting}: runs an action, holds no value. */
    BUTTON,
    /** The F3 lines of the F3 Customizer. */
    DEBUG_LINES
}
