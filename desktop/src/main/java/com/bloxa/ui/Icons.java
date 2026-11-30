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
