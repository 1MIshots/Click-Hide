package app.aster.vpn;
import android.content.*;
import android.database.*;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.*;

public final class UpdateFileProvider extends ContentProvider {
    public boolean onCreate(){return true;}public String getType(Uri uri){return "application/vnd.android.package-archive";}
    public ParcelFileDescriptor openFile(Uri uri,String mode)throws FileNotFoundException{
        if (!"r".equals(mode)) throw new FileNotFoundException();
        synchronized (AppUpdates.class) {
            AppUpdates.Release release = AppUpdates.readyForUri(getContext(), uri);
            if (release == null) throw new FileNotFoundException();
            try {
                AppUpdates.verifyReady(getContext(), release);
                return ParcelFileDescriptor.open(AppUpdates.ready(getContext()), ParcelFileDescriptor.MODE_READ_ONLY);
            } catch (Exception invalid) { throw new FileNotFoundException("APK недоступен или не прошёл проверку"); }
        }
    }
    public Cursor query(Uri uri,String[] projection,String selection,String[] args,String order){AppUpdates.Release release=AppUpdates.readyForUri(getContext(),uri);if(release==null)return null;String[] columns=projection==null?new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE}:projection;MatrixCursor cursor=new MatrixCursor(columns);Object[] values=new Object[columns.length];for(int i=0;i<columns.length;i++)values[i]=columns[i].equals(OpenableColumns.DISPLAY_NAME)?"ClickHide-update.apk":columns[i].equals(OpenableColumns.SIZE)?release.size:null;cursor.addRow(values);return cursor;}
    public Uri insert(Uri uri,ContentValues values){throw new UnsupportedOperationException();}public int update(Uri uri,ContentValues values,String selection,String[] args){throw new UnsupportedOperationException();}public int delete(Uri uri,String selection,String[] args){throw new UnsupportedOperationException();}
}
