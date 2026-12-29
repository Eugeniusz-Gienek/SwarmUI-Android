package io.github.eugeniusz_gienek.swarmui;

import android.app.UiAutomation;

/** Lays the phone on its side, and puts it back. */
final class TestTurn {
    private TestTurn() {
    }

    static void turn(boolean side) {
        Phone.TEST.getUiAutomation().setRotation(side ? UiAutomation.ROTATION_FREEZE_90 : UiAutomation.ROTATION_FREEZE_0);
    }
}
