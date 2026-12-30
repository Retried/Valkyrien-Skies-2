package org.valkyrienskies.loader;

import java.io.BufferedReader;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Puts the mod together from its engine-free jar and the engine files that the player downloaded.
 *
 * <p>The physics engine (vs-core and Krunch) is not open source, so our releases do not contain it. The result is an
 * ordinary mod jar with everything in one module, which mixins, addons and jar-in-jar rely on. It never leaves the
 * player's computer, and is only written again when the mod or the engine changes.
 */
class ModAssembler {
    static final String DIRECTORY = "valkyrienskies-engine";

    private static final String RESOURCES = "/META-INF/valkyrienskies/";
    private static final String NESTED_JARS = "META-INF/jars/";
    private static final String PREFIX = "valkyrienskies-";
    /** Change this when the same input should give a different jar. */
    private static final String FORMAT = "1";

    private final Path directory;
    private final Path cache;

    ModAssembler(final Path directory) {
        this.directory = directory;
        this.cache = directory.resolve("cache");
    }

    Path assemble() throws IOException, MissingEngineException {
        final byte[] list;
        try (InputStream in = open("engine.txt")) {
            list = in.readAllBytes();
        }
        final MessageDigest key = sha256();
        key.update(FORMAT.getBytes(StandardCharsets.UTF_8));
        key.update(list);
        try (InputStream in = open("mod.jar")) {
            update(key, in);
        }
        final Path target = cache.resolve(PREFIX + hex(key).substring(0, 16) + ".jar");
        final Path checksum = cache.resolve(target.getFileName() + ".sha256");
        if (isIntact(target, checksum)) {
            return target;
        }

        final List<EngineFile> engine;
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(open("engine.txt"),
            StandardCharsets.UTF_8))) {
            engine = EngineFile.readList(reader);
        }
        final Map<EngineFile, Path> found = findEngine(engine);

        Files.createDirectories(cache);
        deleteOldJars();
        // Not createTempFile, which would make the jar unreadable for other users
        final Path temporary = cache.resolve(PREFIX + ProcessHandle.current().pid() + ".tmp");
        try {
            final String sha256 = write(temporary, engine, found);
            Files.writeString(checksum, sha256);
            Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
        return target;
    }

    /**
     * Files are recognised by their contents, because launchers and browsers may rename them.
     */
    private Map<EngineFile, Path> findEngine(final List<EngineFile> engine) throws IOException, MissingEngineException {
        final Map<String, Path> candidates = new HashMap<>();
        if (Files.isDirectory(directory)) {
            final Set<Long> sizes = new HashSet<>();
            engine.forEach(file -> sizes.add(file.size()));
            try (DirectoryStream<Path> files = Files.newDirectoryStream(directory)) {
                for (final Path file : files) {
                    if (Files.isRegularFile(file) && sizes.contains(Files.size(file))) {
                        candidates.put(sha256(file), file);
                    }
                }
            }
        }
        final Map<EngineFile, Path> found = new HashMap<>();
        final List<EngineFile> missing = new ArrayList<>();
        for (final EngineFile file : engine) {
            final Path path = candidates.get(file.sha256());
            if (path == null) {
                missing.add(file);
            } else {
                found.put(file, path);
            }
        }
        if (!missing.isEmpty()) {
            throw new MissingEngineException(directory, missing);
        }
        return found;
    }

    /**
     * The first file with a given name wins. vs-core contains changed versions of some Krunch classes, so the order in
     * the list of engine files matters.
     */
    private String write(final Path target, final List<EngineFile> engine, final Map<EngineFile, Path> found)
        throws IOException {
        final MessageDigest digest = sha256();
        final Set<String> written = new HashSet<>();
        try (OutputStream file = Files.newOutputStream(target);
             ZipOutputStream out = new ZipOutputStream(new DigestOutputStream(file, digest))) {
            out.setLevel(Deflater.BEST_SPEED);
            try (InputStream in = open("mod.jar")) {
                copyEntries(in, out, written);
            }
            for (final EngineFile engineFile : engine) {
                try (InputStream in = Files.newInputStream(found.get(engineFile))) {
                    if (engineFile.nested()) {
                        if (written.add(NESTED_JARS + engineFile.name())) {
                            out.putNextEntry(new ZipEntry(NESTED_JARS + engineFile.name()));
                            in.transferTo(out);
                            out.closeEntry();
                        }
                    } else {
                        copyEntries(in, out, written);
                    }
                }
            }
        }
        return hex(digest);
    }

    private static void copyEntries(final InputStream jar, final ZipOutputStream out, final Set<String> written)
        throws IOException {
        final ZipInputStream in = new ZipInputStream(jar);
        ZipEntry entry;
        while ((entry = in.getNextEntry()) != null) {
            if (!entry.isDirectory() && written.add(entry.getName())) {
                out.putNextEntry(new ZipEntry(entry.getName()));
                in.transferTo(out);
                out.closeEntry();
            }
        }
    }

    private static boolean isIntact(final Path jar, final Path checksum) throws IOException {
        try {
            return Files.readString(checksum).equals(sha256(jar));
        } catch (final NoSuchFileException e) {
            return false;
        }
    }

    /**
     * Only a cleanup: a jar that another running game still uses cannot be deleted on Windows, and that is fine.
     */
    private void deleteOldJars() throws IOException {
        try (DirectoryStream<Path> files = Files.newDirectoryStream(cache, PREFIX + "*.{jar,jar.sha256,tmp}")) {
            for (final Path file : files) {
                try {
                    Files.delete(file);
                } catch (final IOException ignored) {
                    // Tried again after the next update
                }
            }
        }
    }

    private static InputStream open(final String name) throws IOException {
        final InputStream in = ModAssembler.class.getResourceAsStream(RESOURCES + name);
        if (in == null) {
            throw new FileNotFoundException("The mod's jar is damaged, it has no " + RESOURCES + name);
        }
        return in;
    }

    private static String sha256(final Path file) throws IOException {
        final MessageDigest digest = sha256();
        try (InputStream in = Files.newInputStream(file)) {
            update(digest, in);
        }
        return hex(digest);
    }

    private static void update(final MessageDigest digest, final InputStream in) throws IOException {
        in.transferTo(new DigestOutputStream(OutputStream.nullOutputStream(), digest));
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (final NoSuchAlgorithmException e) {
            throw new IllegalStateException(e); // Every Java has it
        }
    }

    private static String hex(final MessageDigest digest) {
        return HexFormat.of().formatHex(digest.digest());
    }
}
