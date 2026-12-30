package org.valkyrienskies.loader;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * Some of the engine's files are not there, or are not the ones this version needs.
 */
class MissingEngineException extends Exception {
    private static final long serialVersionUID = 1L;

    private final String dialogText;

    MissingEngineException(final Path directory, final List<EngineFile> missing) {
        super("Valkyrien Skies cannot start without its physics engine. These files are missing or damaged. Download "
            + "them and put them in " + directory + " (not in mods):" + missing.stream()
            .map(file -> "\n  " + file.url() + "  (sha256 " + file.sha256() + ")").collect(Collectors.joining()));

        final String names = missing.stream().map(file -> "\n" + file.name()).collect(Collectors.joining());
        if (Locale.getDefault().getLanguage().equals("pl")) {
            dialogText = "Brakuje plików silnika fizyki albo są uszkodzone:\n" + names
                + "\n\nPobierz je i umieść w folderze:\n" + directory
                + "\n\nAdresy do pobrania są w pliku logs/latest.log.";
        } else {
            dialogText = "Files of the physics engine are missing or damaged:\n" + names
                + "\n\nDownload them and put them in the folder:\n" + directory
                + "\n\nThe download addresses are in logs/latest.log.";
        }
    }

    /**
     * Shorter than the message, and in the player's language.
     */
    String getDialogText() {
        return dialogText;
    }
}
