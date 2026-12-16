package amnesia.desktop;

import amnesia.config.EditionSettings;
import controller.LogoutListener;
import java.io.File;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Desktop editions only: ties the back end's life to the desktop window.
 *
 * <ul>
 *   <li>{@code --amnesia.parent-pid=<pid>}: exit when that process (the Amnesia window) ends,
 *       even if it crashed, so no background Java process is left behind;</li>
 *   <li>{@code POST /internal/shutdown}: clean shutdown requested by the window (protected by the
 *       access token like every other request);</li>
 *   <li>at start-up, removes session folders left over from a previous run (sessions do not
 *       survive a restart). Only folders named like a session id are touched.</li>
 * </ul>
 */
@RestController
@ConditionalOnProperty(name = "amnesia.security.local-only", havingValue = "true")
public class DesktopLifecycle {

    private static final Logger log = LoggerFactory.getLogger(DesktopLifecycle.class);

    private final ConfigurableApplicationContext context;

    public DesktopLifecycle(ConfigurableApplicationContext context, EditionSettings edition,
                            @Value("${amnesia.parent-pid:0}") long parentPid) {
        this.context = context;
        removeLeftoverSessions(edition.getStorageRoot());
        if (parentPid > 0) {
            ProcessHandle.of(parentPid).ifPresentOrElse(
                    parent -> parent.onExit().thenRun(() -> {
                        log.info("Amnesia window (PID {}) has closed; stopping", parentPid);
                        shutdown();
                    }),
                    () -> {
                        log.warn("Parent process {} not found; stopping", parentPid);
                        shutdown();
                    });
        }
    }

    @PostMapping("/internal/shutdown")
    public ResponseEntity<Void> shutdownRequest() {
        log.info("Shutdown requested by the Amnesia window");
        shutdown();
        return ResponseEntity.accepted().build();
    }

    private void shutdown() {
        Thread t = new Thread(() -> {
            try {
                Thread.sleep(200); // let the HTTP response go out
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            int code = SpringApplication.exit(context, () -> 0);
            System.exit(code);
        }, "amnesia-shutdown");
        t.setDaemon(false);
        t.start();
    }

    static void removeLeftoverSessions(File storageRoot) {
        File[] children = storageRoot.listFiles();
        if (children == null) {
            return;
        }
        for (File f : children) {
            if (f.isDirectory() && f.getName().matches("[0-9A-F]{32}")) {
                try {
                    LogoutListener.delete(f.getAbsolutePath());
                } catch (IOException e) {
                    log.warn("Could not remove old session folder {}", f, e);
                }
            }
        }
    }
}
