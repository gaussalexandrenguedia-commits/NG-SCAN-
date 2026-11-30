package cm.ngscan;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

/**
 * Partage / enregistrement de fichiers générés (CSV, HTML, JPEG) via content://.
 * Aucune permission de stockage nécessaire ; aucun envoi automatique : c'est
 * l'utilisateur qui choisit l'application de destination.
 */
public final class Share {
    private Share() {}

    public static void shareFile(Context ctx, String content, String filename, String mime, String subject) {
        try {
            File f = write(ctx, filename, content.getBytes("UTF-8"));
            share(ctx, f, mime, subject);
        } catch (Exception e) {
            Toast.makeText(ctx, "Partage impossible : " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    public static File write(Context ctx, String filename, byte[] data) throws IOException {
        File dir = ShareProvider.exportDir(ctx);
        File f = new File(dir, filename);
        FileOutputStream fos = new FileOutputStream(f);
        fos.write(data);
        fos.close();
        return f;
    }

    public static void share(Context ctx, File f, String mime, String subject) {
        Uri u = ShareProvider.uriFor(ctx, f);
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType(mime);
        i.putExtra(Intent.EXTRA_STREAM, u);
        if (subject != null) i.putExtra(Intent.EXTRA_SUBJECT, subject);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        ctx.startActivity(Intent.createChooser(i, "Partager / enregistrer " + f.getName()));
    }
}
