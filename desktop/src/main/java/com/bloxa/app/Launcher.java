package com.bloxa.app;

import javafx.application.Application;

/** Plain main class so the fat JAR can start JavaFX without module-path flags. */
public final class Launcher {
    private Launcher() {}

    public static void main(String[] args) {
        Application.launch(BloxaApp.class, args);
    }
}
