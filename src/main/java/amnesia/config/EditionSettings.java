package amnesia.config;

import amnesia.AmnesiaApplication;
import controller.AppCon;
import java.io.File;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.system.ApplicationHome;
import org.springframework.stereotype.Component;

/**
 * Applies the edition settings to the legacy static fields that the rest of the code reads
 * ({@link AppCon#os}, {@link AppCon#desktopRoot}, ...). Replaces editing those fields by hand
 * before each release.
 */
@Component
public class EditionSettings {

    public static final Set<String> EDITIONS = Set.of("windows", "linux");

    private final String edition;
    private final File storageRoot;

    public EditionSettings(
            @Value("${amnesia.edition}") String edition,
            @Value("${amnesia.storage.desktop-root:${user.home}}") String desktopRoot,
            @Value("${amnesia.data-dir:}") String dataDir,
            @Value("${amnesia.debug-output:false}") boolean debugOutput) {

        // Diagnostic prints of the anonymization code contain dataset values: off unless asked.
        DebugOutput.setEnabled(debugOutput);

        if (!EDITIONS.contains(edition)) {
            throw new IllegalStateException("Unknown Amnesia edition '" + edition
                    + "'. Build with -Pwindows or -Plinux.");
        }
        this.edition = edition;

        AppCon.os = edition;
        AppCon.desktopRoot = desktopRoot;
        // Folder with the shipped data files (e.g. countryDistributionZip.ser): next to the jar by default.
        AppCon.parentDir = dataDir.isBlank()
                ? new ApplicationHome(AmnesiaApplication.class).getDir().getAbsolutePath()
                : dataDir;

        // Every per-session working folder lives under this root (see AppCon upload handling).
        this.storageRoot = new File(desktopRoot, "amnesiaResults");
        AppCon.storageRoot = this.storageRoot.getAbsolutePath();
    }

    public String getEdition() {
        return edition;
    }

    public File getStorageRoot() {
        return storageRoot;
    }
}
