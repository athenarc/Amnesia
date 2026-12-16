package data;

import java.io.Closeable;
import java.io.IOException;

/**
 * Closes what a method opened, also when the method fails. The readers of the datasets closed their file only when
 * nothing went wrong: after a dataset that could not be loaded (a wrong type, a date in another format) the file stayed
 * open, and on Windows an open file cannot be deleted, so the working copy of the data stayed on the disk after
 * Amnesia was closed.
 */
final class Closing {

    private Closing() {
    }

    static void quietly(Closeable... all) {
        for (Closeable one : all) {
            if (one != null) {
                try {
                    one.close();
                } catch (IOException e) {
                    // Nothing more can be done with it.
                }
            }
        }
    }
}
