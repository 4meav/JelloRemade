package com.mentalfrostbyte.jello.gui.host;

import java.nio.file.Path;
import java.util.List;

/** A Sigma screen that takes files dropped on the window; {@link SigmaScreenHost} passes them on. */
public interface FileDrop {
    void onFilesDrop(List<Path> files);
}
