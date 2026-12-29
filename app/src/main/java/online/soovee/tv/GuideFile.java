package online.soovee.tv;

import android.content.Context;
import android.util.AtomicFile;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** Where the guide waits for the next start. Written whole or not at all: a TV is switched off at any moment. */
final class GuideFile {
    static final String AIRED = "guide.tsv", WEB = "guide-web.tsv";

    private GuideFile() { }

    private static AtomicFile file(Context context, String name) {
        return new AtomicFile(new File(context.getFilesDir(), name));
    }

    static GuideMemory read(Context context, String name, long now) {
        try {
            String text = new String(file(context, name).readFully(), StandardCharsets.UTF_8);
            return GuideMemory.from(Arrays.asList(text.split("\n")), now);
        } catch (IOException none) {
            return new GuideMemory();
        }
    }

    /** False when it could not be kept. */
    static boolean write(Context context, String name, GuideMemory memory) {
        AtomicFile file = file(context, name);
        FileOutputStream out = null;
        try {
            out = file.startWrite();
            out.write(String.join("\n", memory.lines()).getBytes(StandardCharsets.UTF_8));
            file.finishWrite(out);
            return true;
        } catch (IOException full) {
            if (out != null) file.failWrite(out);
            Events.add("guide not kept: " + full);
            return false;
        }
    }
}
