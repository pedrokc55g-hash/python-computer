package com.pythoncomputer.lang;

import java.util.Map;

public interface PyHost {
    void print(String text);

    long getGameTicks();

    /**
     * Native modules provided by the environment (e.g., computer, monitor, disk, redstone).
     */
    Map<String, PyValue.PyModule> getExtraModules();

    /**
     * Reads a file from the virtual filesystem (returns null if not found).
     */
    String readFile(String path);

    /**
     * Writes a file to the virtual filesystem.
     */
    void writeFile(String path, String content);

    /**
     * Checks if a file exists in the virtual filesystem.
     */
    boolean fileExists(String path);
}
