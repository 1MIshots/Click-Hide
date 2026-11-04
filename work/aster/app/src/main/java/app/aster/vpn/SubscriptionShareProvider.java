package app.aster.vpn;
import android.content.*;
import android.database.*;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.*;

/** A separately scoped, read-only grant exposes QR images, never profiles or update files. */
public final class SubscriptionShareProvider extends ContentProvider {
    public boolean onCreate(){return true;}
    private File file(Uri uri)throws FileNotFoundException{if(uri==null||uri.getPathSegments().size()!=2||!"qr".equals(uri.getPathSegments().get(0))||!uri.getLastPathSegment().matches("[a-f0-9-]{36}\\.png"))throw new FileNotFoundException();File file=new File(getContext().getCacheDir(),"shared-qr/"+uri.getLastPathSegment());if(!file.isFile())throw new FileNotFoundException();return file;}
    public String getType(Uri uri){return "image/png";}
    public ParcelFileDescriptor openFile(Uri uri,String mode)throws FileNotFoundException{if(!"r".equals(mode))throw new FileNotFoundException();return ParcelFileDescriptor.open(file(uri),ParcelFileDescriptor.MODE_READ_ONLY);}
    public Cursor query(Uri uri,String[] projection,String selection,String[] args,String order){try{File file=file(uri);String[] columns=projection==null?new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE}:projection;MatrixCursor result=new MatrixCursor(columns);Object[] values=new Object[columns.length];for(int i=0;i<columns.length;i++)values[i]=OpenableColumns.DISPLAY_NAME.equals(columns[i])?"ClickHide-subscription.png":OpenableColumns.SIZE.equals(columns[i])?file.length():null;result.addRow(values);return result;}catch(Exception missing){return null;}}
    public Uri insert(Uri uri,ContentValues values){throw new UnsupportedOperationException();}public int update(Uri uri,ContentValues values,String selection,String[] args){throw new UnsupportedOperationException();}public int delete(Uri uri,String selection,String[] args){throw new UnsupportedOperationException();}
}
