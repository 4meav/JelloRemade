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
    REGISTRY_LIST
}
