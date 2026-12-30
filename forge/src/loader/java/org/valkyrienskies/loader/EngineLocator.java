package org.valkyrienskies.loader;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;
import java.util.stream.Stream;
import net.minecraftforge.fml.loading.FMLLoader;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.fml.loading.moddiscovery.AbstractJarFileModLocator;
import org.slf4j.Logger;

/**
 * Finds the mod for Forge. The released jar only contains this locator and the mod without the physics engine, see
 * {@link ModAssembler}.
 */
public class EngineLocator extends AbstractJarFileModLocator {
    private static final Logger LOGGER = LogUtils.getLogger();

    @Override
    public Stream<Path> scanCandidates() {
        final Path directory = FMLPaths.GAMEDIR.get().resolve(ModAssembler.DIRECTORY).toAbsolutePath().normalize();
        try {
            return Stream.of(new ModAssembler(directory).assemble());
        } catch (final MissingEngineException e) {
            throw stop(e.getMessage(), e.getDialogText(), null);
        } catch (final IOException e) {
            final String message = "Valkyrien Skies could not prepare its physics engine in " + directory + ": " + e;
            throw stop(message, message, e);
        }
    }

    /**
     * Forge could show errors on a screen of its own, but the game does not get that far: mixins of addons crash it
     * first when Valkyrien Skies is not there, with a message that does not help anyone.
     */
    private static IllegalStateException stop(final String message, final String dialogText, final Exception cause) {
        LOGGER.error(message, cause);
        if (FMLLoader.getDist().isClient()) {
            showDialog(dialogText);
        }
        return new IllegalStateException(message, cause);
    }

    /**
     * Uses the dialogs that Minecraft ships with LWJGL. Reflection, because LWJGL is not there on a server.
     */
    private static void showDialog(final String text) {
        try {
            Class.forName("org.lwjgl.util.tinyfd.TinyFileDialogs")
                .getMethod("tinyfd_messageBox", CharSequence.class, CharSequence.class, CharSequence.class,
                    CharSequence.class, boolean.class)
                // The dialog refuses texts with quotes
                .invoke(null, "Valkyrien Skies", text.replaceAll("[\"'`]", ""), "ok", "error", true);
        } catch (final ReflectiveOperationException | LinkageError e) {
            LOGGER.warn("Could not show the error in a window", e);
        }
    }

    @Override
    public String name() {
        return "valkyrienskies";
    }

    @Override
    public void initArguments(final Map<String, ?> arguments) {
    }
}
