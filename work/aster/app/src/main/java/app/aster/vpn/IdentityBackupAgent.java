package app.aster.vpn;

import android.app.backup.*;
import android.os.ParcelFileDescriptor;
import org.json.JSONObject;
import java.io.*;
import java.nio.charset.StandardCharsets;

/** System key/value backup contains only a same-device HWID binding, never subscriptions. */
public final class IdentityBackupAgent extends BackupAgent {
    public void onBackup(ParcelFileDescriptor previous,BackupDataOutput data,ParcelFileDescriptor state)throws IOException{try{JSONObject binding=ClientIdentity.binding(this);if(binding==null)return;byte[] bytes=binding.toString().getBytes(StandardCharsets.UTF_8);data.writeEntityHeader("identity-v1",bytes.length);data.writeEntityData(bytes,bytes.length);}catch(Exception unavailable){throw new IOException("Identity backup unavailable");}}
    public void onRestore(BackupDataInput data,int version,ParcelFileDescriptor state)throws IOException{while(data.readNextHeader()){if(!data.getKey().equals("identity-v1")||data.getDataSize()<1||data.getDataSize()>4096){data.skipEntityData();continue;}byte[] bytes=new byte[data.getDataSize()];int offset=0;while(offset<bytes.length){int count=data.readEntityData(bytes,offset,bytes.length-offset);if(count<=0)break;offset+=count;}if(offset==bytes.length)try{ClientIdentity.restoreBinding(this,new JSONObject(new String(bytes,StandardCharsets.UTF_8)));}catch(Exception ignored){}}}
    @Override public void onFullBackup(FullBackupDataOutput data){} // No full-data or device-transfer backup.
    @Override public void onRestoreFile(ParcelFileDescriptor data,long size,File destination,int type,long mode,long time)throws IOException{try(InputStream in=new ParcelFileDescriptor.AutoCloseInputStream(data)){byte[] buffer=new byte[4096];while(size>0){int count=in.read(buffer,0,(int)Math.min(buffer.length,size));if(count<0)break;size-=count;}}}
}
