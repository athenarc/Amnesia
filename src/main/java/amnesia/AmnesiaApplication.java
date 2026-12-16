package amnesia;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Starts the Amnesia back end (embedded web server + the existing controllers).
 *
 * <p>The edition (windows or linux) is chosen at build time with a Maven profile and
 * selects the matching application-&lt;edition&gt;.properties file.</p>
 */
@SpringBootApplication(scanBasePackages = {"amnesia", "controller"})
public class AmnesiaApplication {

    public static void main(String[] args) {
        // An error in a worker thread is logged without its message (see DebugOutput.exception).
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> amnesia.config.DebugOutput.exception(error));
        SpringApplication.run(AmnesiaApplication.class, args);
    }
}
