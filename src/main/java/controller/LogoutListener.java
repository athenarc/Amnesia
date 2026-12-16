/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
package controller;

import amnesia.security.SafeFiles;
import jakarta.servlet.http.HttpSessionEvent;
import jakarta.servlet.http.HttpSessionListener;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Comparator;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;


/**
 * Deletes a session's working folder when the session ends.
 *
 * @author jimakos
 */
@Component
public class LogoutListener implements HttpSessionListener {

    @Override
    public void sessionCreated(HttpSessionEvent event) {
        amnesia.config.DebugOutput.println("Total sessions started = " + event.getSession().getId() );
    }

    @Override
    public void sessionDestroyed(HttpSessionEvent se) {
        amnesia.config.DebugOutput.println("Total sessions ended") ;
        try {
            CleanUserData (se);
        } catch (IOException ex) {
            amnesia.config.DebugOutput.exception(ex);
        }
    }

    public void CleanUserData (HttpSessionEvent event ) throws IOException  {
        String rootPath = (String)event.getSession().getAttribute("inputpath");

        if ( rootPath != null){
            delete(rootPath);
        }
        amnesia.config.DebugOutput.println("all cleannnnnnnn root = " + rootPath);
    }

    /**
     * Recursively deletes a session folder. Refuses anything that is not strictly inside
     * Amnesia's storage root, so a wrong path can never wipe other user files.
     */
    public static void delete(String file) throws IOException{
        Path dirPath = Paths.get(file);
        if (!Files.exists(dirPath)) {
            return;
        }
        if (!SafeFiles.isStrictlyInside(dirPath, Paths.get(AppCon.storageRoot))) {
            Logger.getLogger(LogoutListener.class.getName()).log(Level.WARNING,
                    "Refusing to delete {0}: not inside the Amnesia storage folder", file);
            return;
        }
        try (Stream<Path> walk = Files.walk(dirPath)) {
            walk.sorted(Comparator.reverseOrder())
                .map(Path::toFile)
                .forEach(File::delete);
        }
    }

}
