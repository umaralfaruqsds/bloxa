package com.bloxa.ui;

import javafx.scene.Node;
import javafx.scene.layout.StackPane;
import javafx.scene.shape.SVGPath;

/**
 * BLOXA's original vector icon set (24x24 grid, filled paths). Drawn programmatically — no bitmap
 * assets, no emoji. The same path data is used by the Android vector drawables (android/app/src/main/res/drawable).
 */
public final class Icons {
    private Icons() {}

    public static final String HOME = "M12 3 L22 11 L19 11 L19 21 L14 21 L14 15 L10 15 L10 21 L5 21 L5 11 L2 11 Z";
    public static final String DISCOVER = "M12 2 A10 10 0 1 0 12.01 2 Z M12 4.5 A7.5 7.5 0 1 1 11.99 4.5 Z M15.5 8.5 L13.2 13.2 L8.5 15.5 L10.8 10.8 Z";
    public static final String LIBRARY = "M4 3 H8 V21 H4 Z M10 3 H14 V21 H10 Z M15.6 4.2 L19.4 3.2 L23 20 L19.2 21 Z";
    public static final String PROFILE = "M12 3 A4.5 4.5 0 1 1 11.99 3 Z M3.5 21 C3.5 15.8 7.3 13.5 12 13.5 C16.7 13.5 20.5 15.8 20.5 21 Z";
    public static final String AVATAR = "M8 2 H16 V8 H8 Z M5 9 H19 V15 H17 V22 H13 V16 H11 V22 H7 V15 H5 Z";
    public static final String FRIENDS = "M8.5 4 A3.5 3.5 0 1 1 8.49 4 Z M1.5 19 C1.5 14.8 4.5 13 8.5 13 C12.5 13 15.5 14.8 15.5 19 Z M17 6 A3 3 0 1 1 16.99 6 Z M16.8 13.1 C20.2 13.3 22.5 15 22.5 18.5 L17.2 18.5 C17.1 16.4 16.4 14.6 15.2 13.4 C15.7 13.2 16.2 13.1 16.8 13.1 Z";
    public static final String BELL = "M12 2.5 C8.4 2.5 6 5.3 6 9 V14 L4 17 V18 H20 V17 L18 14 V9 C18 5.3 15.6 2.5 12 2.5 Z M9.5 19.5 H14.5 C14.5 20.9 13.4 22 12 22 C10.6 22 9.5 20.9 9.5 19.5 Z";
    public static final String STORE = "M3 7 L5 3 H19 L21 7 Z M3 8.5 H21 V10 C21 11.4 19.9 12.5 18.5 12.5 C17.1 12.5 16 11.4 16 10 C16 11.4 14.9 12.5 13.5 12.5 C12.1 12.5 11 11.4 11 10 C11 11.4 9.9 12.5 8.5 12.5 C7.1 12.5 6 11.4 6 10 C6 11.4 4.9 12.5 3.5 12.5 L3 12.4 Z M4.5 14 H19.5 V21 H14 V16.5 H10 V21 H4.5 Z";
    public static final String CODE = "M8.2 6 L9.8 7.6 L5.4 12 L9.8 16.4 L8.2 18 L2.2 12 Z M15.8 6 L21.8 12 L15.8 18 L14.2 16.4 L18.6 12 L14.2 7.6 Z M13.1 3.5 L15 4 L10.9 20.5 L9 20 Z";
    public static final String SETTINGS = "M10.3 2 H13.7 L14.3 4.7 L16.5 5.6 L18.9 4.1 L21.3 6.5 L19.8 8.9 L20.7 11.1 L23.4 11.7 V15.1 L20.7 15.7 L19.8 17.9 L21.3 20.3 L18.9 22.7 L16.5 21.2 L14.3 22.1 L13.7 24 H10.3 L9.7 22.1 L7.5 21.2 L5.1 22.7 L2.7 20.3 L4.2 17.9 L3.3 15.7 L0.6 15.1 V11.7 L3.3 11.1 L4.2 8.9 L2.7 6.5 L5.1 4.1 L7.5 5.6 L9.7 4.7 Z M12 9.4 A4 4 0 1 0 12.01 9.4 Z";
    public static final String SEARCH = "M10 2.5 A7.5 7.5 0 1 1 9.99 2.5 Z M10 5 A5 5 0 1 0 10.01 5 Z M15.2 16.6 L16.6 15.2 L22 20.6 L20.6 22 Z";
    public static final String HEART = "M12 21 L10.6 19.7 C5.4 15 2 11.9 2 8.1 C2 5 4.4 2.6 7.5 2.6 C9.2 2.6 10.9 3.4 12 4.7 C13.1 3.4 14.8 2.6 16.5 2.6 C19.6 2.6 22 5 22 8.1 C22 11.9 18.6 15 13.4 19.7 Z";
    public static final String STAR = "M12 2 L14.9 8.6 L22 9.3 L16.6 14 L18.2 21 L12 17.3 L5.8 21 L7.4 14 L2 9.3 L9.1 8.6 Z";
    public static final String PLAY = "M7 4 L20 12 L7 20 Z";
    public static final String COIN = "M12 2 A10 10 0 1 0 12.01 2 Z M12 5 L15.5 12 L12 19 L8.5 12 Z";
    public static final String LOGOUT = "M4 3 H13 V6 H7 V18 H13 V21 H4 Z M15 7 L20 12 L15 17 V13.5 H9 V10.5 H15 Z";
    public static final String PLUS = "M10.5 4 H13.5 V10.5 H20 V13.5 H13.5 V20 H10.5 V13.5 H4 V10.5 H10.5 Z";
    public static final String FLAG = "M5 2 H7 V22 H5 Z M8 3 H19 L16.5 7.5 L19 12 H8 Z";
    public static final String SHIELD = "M12 2 L20 5 V11 C20 16 16.6 20.4 12 22 C7.4 20.4 4 16 4 11 V5 Z";
    public static final String GIFT = "M3 8 H21 V12 H3 Z M4.5 13 H11 V21 H4.5 Z M13 13 H19.5 V21 H13 Z M11 8 H13 V21 H11 Z M12 7.5 C10 4 7 3.5 6.5 5.5 C6.2 7 8.5 7.5 12 7.5 C15.5 7.5 17.8 7 17.5 5.5 C17 3.5 14 4 12 7.5 Z";
    public static final String UPLOAD = "M12 3 L18 9 H14 V15 H10 V9 H6 Z M4 17 H20 V21 H4 Z";
    public static final String CHECK = "M9.5 16.2 L4.8 11.5 L3 13.3 L9.5 19.8 L21 8.3 L19.2 6.5 Z";
    public static final String CLOSE = "M5.6 4.2 L12 10.6 L18.4 4.2 L19.8 5.6 L13.4 12 L19.8 18.4 L18.4 19.8 L12 13.4 L5.6 19.8 L4.2 18.4 L10.6 12 L4.2 5.6 Z";
    public static final String OFFLINE = "M2.1 3.5 L3.5 2.1 L21.9 20.5 L20.5 21.9 L15.9 17.3 C15 18 13.6 18.5 12 18.5 L12 21 L12 18.5 Z M12 4 C15.8 4 19.3 5.5 22 8 L20.3 9.7 C18.1 7.7 15.2 6.5 12 6.5 C11.2 6.5 10.4 6.6 9.7 6.7 L7.6 4.6 C9 4.2 10.5 4 12 4 Z M12 9.5 C14 9.5 15.8 10.2 17.2 11.4 L15.5 13.1 C14.6 12.4 13.6 12 12.5 12 Z";
    public static final String EYE = "M12 4.5 C6.8 4.5 2.6 7.9 1 12 C2.6 16.1 6.8 19.5 12 19.5 C17.2 19.5 21.4 16.1 23 12 C21.4 7.9 17.2 4.5 12 4.5 Z M12 7 C15.9 7 19 9.3 20.4 12 C19 14.7 15.9 17 12 17 C8.1 17 5 14.7 3.6 12 C5 9.3 8.1 7 12 7 Z M12 8.8 A3.2 3.2 0 1 0 12.01 8.8 Z";
    public static final String EYE_OFF = "M12 4.5 C6.8 4.5 2.6 7.9 1 12 C2.6 16.1 6.8 19.5 12 19.5 C17.2 19.5 21.4 16.1 23 12 C21.4 7.9 17.2 4.5 12 4.5 Z M12 7 C15.9 7 19 9.3 20.4 12 C19 14.7 15.9 17 12 17 C8.1 17 5 14.7 3.6 12 C5 9.3 8.1 7 12 7 Z M2 3.3 L20.7 22 L22 20.7 L3.3 2 Z";
    public static final String ARROW_LEFT = "M11 5 L12.4 6.4 L7.8 11 H20 V13 H7.8 L12.4 17.6 L11 19 L4 12 Z";
    public static final String CHEVRON_RIGHT = "M9 5.6 L10.4 4.2 L18.2 12 L10.4 19.8 L9 18.4 L15.4 12 Z";
    public static final String CHEVRON_DOWN = "M5.6 8.6 L4.2 10 L12 17.8 L19.8 10 L18.4 8.6 L12 15 Z";
    public static final String INVENTORY = "M9 2.5 H15 V5 H18 C19.7 5 21 6.3 21 8 V20 C21 21.1 20.1 22 19 22 H5 C3.9 22 3 21.1 3 20 V8 C3 6.3 4.3 5 6 5 H9 Z M10.5 4 V5 H13.5 V4 Z M7 11 V13 H17 V11 Z";
    public static final String CLOCK = "M12 2 A10 10 0 1 1 11.99 2 Z M12 4.5 A7.5 7.5 0 1 0 12.01 4.5 Z M11 7 H13 V11.6 L16.2 14.8 L14.8 16.2 L11 12.4 Z";
    public static final String GRID = "M3 3 H10 V10 H3 Z M14 3 H21 V10 H14 Z M3 14 H10 V21 H3 Z M14 14 H21 V21 H14 Z";
    public static final String ROTATE = "M12 4 C14.6 4 16.9 5.3 18.3 7.2 L20.5 5 V11 H14.5 L16.9 8.6 C15.8 7.1 14 6.2 12 6.2 C8.6 6.2 5.9 8.9 5.9 12.2 C5.9 15.5 8.6 18.2 12 18.2 C14.6 18.2 16.8 16.6 17.6 14.3 L19.8 14.9 C18.7 18.1 15.6 20.4 12 20.4 C7.4 20.4 3.7 16.7 3.7 12.2 C3.7 7.7 7.4 4 12 4 Z";
    public static final String MAIL = "M2 5 H22 V19 H2 Z M4.2 7 L12 12.4 L19.8 7 Z";
    public static final String LOCK = "M7 10 V7.5 C7 4.7 9.2 2.5 12 2.5 C14.8 2.5 17 4.7 17 7.5 V10 H19 V22 H5 V10 Z M9.5 10 H14.5 V7.5 C14.5 6.1 13.4 5 12 5 C10.6 5 9.5 6.1 9.5 7.5 Z";
    public static final String BLOCK = "M12 2 A10 10 0 1 1 11.99 2 Z M12 4.5 A7.5 7.5 0 1 0 12.01 4.5 Z M5.3 7 L7 5.3 L18.7 17 L17 18.7 Z";
    public static final String MONITOR = "M2 4 H22 V17 H14 V19 H17 V21 H7 V19 H10 V17 H2 Z M4 6 V15 H20 V6 Z";
    public static final String PHONE = "M7 1.5 H17 C18.1 1.5 19 2.4 19 3.5 V20.5 C19 21.6 18.1 22.5 17 22.5 H7 C5.9 22.5 5 21.6 5 20.5 V3.5 C5 2.4 5.9 1.5 7 1.5 Z M7 4.5 V18 H17 V4.5 Z M11 19.2 V21 H13 V19.2 Z";
    public static final String SPARKLE = "M12 2 L14 10 L22 12 L14 14 L12 22 L10 14 L2 12 L10 10 Z";
    public static final String FIRE = "M12 2 C13 6 18 8 18 14 C18 18.4 15.3 22 12 22 C8.7 22 6 18.4 6 14 C6 11 7.5 9 9 7.5 C9 10 10 11.5 11.5 12 C11 8 11 5 12 2 Z";
    public static final String MENU = "M3 5 H21 V7.5 H3 Z M3 10.75 H21 V13.25 H3 Z M3 16.5 H21 V19 H3 Z";
    public static final String INFO = "M12 2 A10 10 0 1 1 11.99 2 Z M12 4.5 A7.5 7.5 0 1 0 12.01 4.5 Z M11 10.5 H13 V17 H11 Z M11 7 H13 V9 H11 Z";
    public static final String EDIT = "M3 17.2 V21 H6.8 L18 9.8 L14.2 6 Z M20.7 7.1 C21.1 6.7 21.1 6.1 20.7 5.7 L18.3 3.3 C17.9 2.9 17.3 2.9 16.9 3.3 L15.3 4.9 L19.1 8.7 Z";
    public static final String MOUNTAIN = "M2 20 L9 8 L13 14 L16 10 L22 20 Z";
    public static final String PUZZLE = "M4 4 H10 C10 2.3 11.3 1.5 12 1.5 C12.7 1.5 14 2.3 14 4 H20 V10 C21.7 10 22.5 11.3 22.5 12 C22.5 12.7 21.7 14 20 14 V20 H4 Z";
    public static final String PALETTE = "M12 2 C6.5 2 2 6.1 2 11.5 C2 16.2 5.8 20 10.5 20 H12 C13.1 20 13.6 19.2 13.2 18.3 C12.8 17.4 13.4 16.5 14.4 16.5 H16.5 C19.5 16.5 22 14 22 11 C22 6 17.5 2 12 2 Z M7.5 8.5 A1.6 1.6 0 1 1 7.51 8.5 Z M11.5 5.6 A1.6 1.6 0 1 1 11.51 5.6 Z M16 8 A1.6 1.6 0 1 1 16.01 8 Z";
    public static final String TROPHY = "M6 2 H18 V4 H22 V7 C22 9.8 19.9 12 17.3 12.4 C16.5 14.2 14.9 15.5 13 15.9 V18 H17 V21 H7 V18 H11 V15.9 C9.1 15.5 7.5 14.2 6.7 12.4 C4.1 12 2 9.8 2 7 V4 H6 Z M4 6 V7 C4 8.4 5 9.6 6.2 9.9 C6.1 9.3 6 8.7 6 8 V6 Z M18 6 V8 C18 8.7 17.9 9.3 17.8 9.9 C19 9.6 20 8.4 20 7 V6 Z";
    public static final String HISTORY = "M13 3 C17.97 3 22 7.03 22 12 C22 16.97 17.97 21 13 21 C10.4 21 8.1 19.9 6.5 18.2 L8.1 16.8 C9.3 18.1 11.1 18.9 13 18.9 C16.8 18.9 19.9 15.8 19.9 12 C19.9 8.2 16.8 5.1 13 5.1 C9.4 5.1 6.4 7.9 6.1 11.4 H9 L5 15.5 L1 11.4 H4 C4.3 6.7 8.2 3 13 3 Z M12 7.5 H14 V11.6 L17 13.4 L16 15.1 L12 12.7 Z";
    public static final String SLOT_HAT = "M4 16 C4 10 7.6 5 12 5 C16.4 5 20 10 20 16 Z M2 17 H22 V19.5 H2 Z";
    public static final String SLOT_HAIR = "M4 13 C4 7 7.5 3 12 3 C16.5 3 20 7 20 13 V16 H17.5 V11 C15 11 12 9.5 11 7.5 C10 9.5 8.5 11 6.5 11 V16 H4 Z";
    public static final String SLOT_FACE = "M12 2 A10 10 0 1 1 11.99 2 Z M12 4.5 A7.5 7.5 0 1 0 12.01 4.5 Z M8 8.5 H10 V11 H8 Z M14 8.5 H16 V11 H14 Z M7.5 13.5 H16.5 C16 16 14.2 17.5 12 17.5 C9.8 17.5 8 16 7.5 13.5 Z";
    public static final String SLOT_SHIRT = "M8 3 L4 5 L2 10 L5.5 11.5 L6 9.5 V21 H18 V9.5 L18.5 11.5 L22 10 L20 5 L16 3 C15.5 4.7 13.9 6 12 6 C10.1 6 8.5 4.7 8 3 Z";
    public static final String SLOT_PANTS = "M6 2 H18 L19.5 22 H14.5 L12 9 L9.5 22 H4.5 Z";
    public static final String SLOT_SHOES = "M2 14 L3 7 H8 L10 11 C13 12 18 12.5 20 13.5 C21.4 14.2 22 15.5 22 17 V18 H2 Z";
    public static final String SLOT_BACK = "M7 3 H17 L20 21 L12 18.5 L4 21 Z";

    public static Node icon(String path, double size) {
        SVGPath p = new SVGPath();
        p.setContent(path);
        p.getStyleClass().add("icon");
        double scale = size / 24.0;
        p.setScaleX(scale);
        p.setScaleY(scale);
        StackPane box = new StackPane(p);
        box.setMinSize(size, size);
        box.setPrefSize(size, size);
        box.setMaxSize(size, size);
        return box;
    }
}
