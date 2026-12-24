package com.mentalfrostbyte.jello.gui.impl.jello.hub;

import com.mentalfrostbyte.jello.i18n.JelloText;

import java.util.ArrayList;
import java.util.List;

/** The Jello Hub's pages: a row of the menu on the left, or one of the tabs that row's pages share. */
public enum HubPage {
    HOME(Section.HOME),
    JOBS(Section.AI), BUILDS(Section.AI), STORAGE(Section.AI), TRADE(Section.AI), REPORTS(Section.AI), SETUP(Section.AI),
    FRIENDS(Section.FRIENDS), PARTY(Section.FRIENDS), PROFILE(Section.FRIENDS), PRIVACY(Section.FRIENDS),
    VIDEOS(Section.LIBRARY), SCREENSHOTS(Section.LIBRARY), MUSIC(Section.LIBRARY), STATS(Section.LIBRARY),
    COSMETICS(Section.WARDROBE), SKINS(Section.WARDROBE),
    INSTALLED(Section.PLUGINS), STORE(Section.PLUGINS),
    SETTINGS(Section.SETTINGS);

    /** The rows of the menu on the left, top to bottom; {@link #SETTINGS} sits at its foot. */
    public enum Section {
        HOME, AI, MAP, FRIENDS, LIBRARY, WARDROBE, PLUGINS, SETTINGS;

        public String label() {
            return switch (this) {
                case HOME -> JelloText.t("jellohub.home", "Home");
                case AI -> "Jello AI";
                case MAP -> JelloText.t("jellohub.map", "Map");
                case FRIENDS -> JelloText.t("jellohub.friends", "Friends");
                case LIBRARY -> JelloText.t("jellohub.library", "Library");
                case WARDROBE -> JelloText.t("jellohub.wardrobe", "Wardrobe");
                case PLUGINS -> JelloText.t("jellohub.plugins", "Plugins");
                case SETTINGS -> JelloText.t("jellohub.settings", "Settings");
            };
        }

        /** The page the row opens; null for the map, which opens full screen. */
        public HubPage first() {
            return switch (this) {
                case HOME -> HubPage.HOME;
                case AI -> JOBS;
                case MAP -> null;
                case FRIENDS -> HubPage.FRIENDS;
                case LIBRARY -> VIDEOS;
                case WARDROBE -> COSMETICS;
                case PLUGINS -> INSTALLED;
                case SETTINGS -> HubPage.SETTINGS;
            };
        }
    }

    private final Section section;

    HubPage(Section section) {
        this.section = section;
    }

    public Section section() {
        return this.section;
    }

    /** The tab's words (the row's own for a page without tabs). */
    public String label() {
        return switch (this) {
            case HOME, SETTINGS -> this.section.label();
            case JOBS -> JelloText.t("jellohub.jobs", "Jobs");
            case BUILDS -> JelloText.t("jellohub.builds", "Builds");
            case STORAGE -> JelloText.t("jellohub.storage", "Storage");
            case TRADE -> JelloText.t("jellohub.trade", "Trade");
            case REPORTS -> JelloText.t("jellohub.reports", "Reports");
            case SETUP -> JelloText.t("jellohub.setup", "Setup");
            case FRIENDS -> JelloText.t("jellohub.friends", "Friends");
            case PARTY -> JelloText.t("jellohub.party", "Party");
            case PROFILE -> JelloText.t("jellohub.profile", "Profile");
            case PRIVACY -> JelloText.t("jellohub.privacy", "Privacy");
            case VIDEOS -> JelloText.t("jellohub.videos", "Videos");
            case SCREENSHOTS -> JelloText.t("jellohub.screenshots", "Screenshots");
            case MUSIC -> JelloText.t("jellohub.music", "Music");
            case STATS -> JelloText.t("jellohub.stats", "Stats");
            case COSMETICS -> JelloText.t("jellohub.cosmetics", "Cosmetics");
            case SKINS -> JelloText.t("jellohub.skins", "Skins");
            case INSTALLED -> JelloText.t("jellohub.installed", "Installed");
            case STORE -> JelloText.t("jellohub.store", "Store");
        };
    }

    /** The pages sharing {@code section}'s tabs, in order; one page means no tabs. */
    public static List<HubPage> tabs(Section section) {
        List<HubPage> out = new ArrayList<>();
        for (HubPage page : values()) {
            if (page.section == section) {
                out.add(page);
            }
        }

        return out;
    }
}
