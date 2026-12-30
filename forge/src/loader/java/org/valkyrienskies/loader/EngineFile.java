package org.valkyrienskies.loader;

import java.io.BufferedReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * One file of the physics engine, as listed by the build in {@code META-INF/valkyrienskies/engine.txt}.
 *
 * @param nested whether the mod carries the file as a nested jar, or its contents are part of the mod itself
 */
record EngineFile(String sha256, long size, boolean nested, String name, String url) {

    static List<EngineFile> readList(final BufferedReader reader) throws IOException {
        final List<EngineFile> files = new ArrayList<>();
        String line;
        while ((line = reader.readLine()) != null) {
            if (line.isBlank()) {
                continue;
            }
            final String[] parts = line.split("\t");
            if (parts.length != 5) {
                throw new IOException("Invalid line in the list of engine files: " + line);
            }
            files.add(new EngineFile(parts[0], Long.parseLong(parts[1]), parts[2].equals("nested"), parts[3], parts[4]));
        }
        return files;
    }
}
