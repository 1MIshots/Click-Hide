package app.aster.vpn;
import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import java.io.*;

/** Test-APK-only destination for real ContentResolver import/export, without user documents. */
public final class BackupTestProvider extends ContentProvider {
    public boolean onCreate(){return true;}
    static Uri uri(){return Uri.parse("content://app.aster.vpn.qa.backup/fixture.chbak");}
    static File file(Context context){return new File(context.getCacheDir(),"qa-export.chbak");}
    public ParcelFileDescriptor openFile(Uri uri,String mode)throws FileNotFoundException{
        if(!"app.aster.vpn.qa.backup".equals(uri.getAuthority())||!"/fixture.chbak".equals(uri.getPath()))throw new FileNotFoundException();
        return ParcelFileDescriptor.open(file(getContext()),ParcelFileDescriptor.parseMode(mode));
    }
    public String getType(Uri uri){return "application/octet-stream";}
    public Cursor query(Uri u,String[] p,String s,String[] a,String order){return null;}
    public Uri insert(Uri u,ContentValues v){throw new UnsupportedOperationException();}
    public int delete(Uri u,String s,String[] a){throw new UnsupportedOperationException();}
    public int update(Uri u,ContentValues v,String s,String[] a){throw new UnsupportedOperationException();}
}
