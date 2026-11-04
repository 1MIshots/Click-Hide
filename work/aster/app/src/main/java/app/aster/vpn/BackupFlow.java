package app.aster.vpn;

import android.app.*;
import android.content.*;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.*;
import android.text.InputType;
import android.view.Gravity;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

final class BackupFlow implements AutoCloseable {
    static final int FILE=0,QR=1,LINK=2;
    private final Activity activity;private final Runnable onRestored;private final ExecutorService io=ResourceExecutors.fixed(1,"backup-io");
    private byte[] pendingBackup,restoreBytes;private boolean includeState=true,includeSettings=true;private volatile boolean closed,busy;private int qrGeneration;
    BackupFlow(Activity activity,Runnable onRestored){this.activity=activity;this.onRestored=onRestored;}
    private int dp(float n){return Ui.dp(activity,n);}
    private void ui(Runnable action){activity.runOnUiThread(()->{if(!closed&&!activity.isDestroyed()&&!activity.isFinishing())action.run();});}
    private void error(String message){ui(()->new AppDialog(activity).setTitle("Резервная копия").setMessage(message==null?"Не удалось обработать копию":message).setPositiveButton("Закрыть",null).show());}
    private void toast(String message){Toast.makeText(activity,message,Toast.LENGTH_SHORT).show();}
    private boolean editable(){if(TunnelService.running||TunnelService.busy){toast("Сначала отключите VPN");return false;}return true;}
    public void close(){closed=true;qrGeneration++;if(pendingBackup!=null)Arrays.fill(pendingBackup,(byte)0);if(restoreBytes!=null)Arrays.fill(restoreBytes,(byte)0);io.shutdownNow();}
    void options(boolean state,boolean settings){includeState=state;includeSettings=settings;}
    void show(boolean restore){if(restore){if(editable())activity.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE),103);}else export(FILE);}
    private interface PasswordAction{void run(char[] password);}
    private void password(String title,Runnable cancelled,PasswordAction action){
        EditText password=new EditText(activity);password.setSingleLine(true);password.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);password.setHint("Пароль — минимум 8 символов");password.setPadding(dp(18),dp(12),dp(18),dp(12));
        AlertDialog dialog=new AppDialog(activity).setTitle(title).setMessage("Пароль потребуется для восстановления копии. Он не включается в файл, ссылку или QR-код.").setView(password).setNegativeButton("Отмена",(d,w)->cancelled.run()).setPositiveButton("Продолжить",null).create();
        dialog.setOnCancelListener(d->cancelled.run());dialog.setOnShowListener(d->dialog.getButton(-1).setOnClickListener(v->{char[] secret=password.getText().toString().toCharArray();if(secret.length<8){Arrays.fill(secret,'\0');password.setError("Нужно не меньше 8 символов");return;}password.setText("");android.view.inputmethod.InputMethodManager keyboard=(android.view.inputmethod.InputMethodManager)activity.getSystemService(Context.INPUT_METHOD_SERVICE);if(keyboard!=null)keyboard.hideSoftInputFromWindow(password.getWindowToken(),0);password.clearFocus();dialog.dismiss();action.run(secret);}));dialog.show();
    }
    void export(int mode){
        if(busy){toast("Дождитесь подготовки копии");return;}if(!includeState&&!includeSettings){error("Выберите данные в дополнительных параметрах");return;}
        final boolean state=includeState,settings=includeSettings;
        password("Создать резервную копию",()->{},secret->{busy=true;toast("Подготавливаем зашифрованную копию…");io.execute(()->{
            byte[] encrypted=null;try{encrypted=BackupCodec.export(activity,secret,state,settings);
                if(mode==FILE){byte[] prepared=encrypted;encrypted=null;activity.runOnUiThread(()->{if(closed||activity.isDestroyed()||activity.isFinishing()){Arrays.fill(prepared,(byte)0);return;}if(pendingBackup!=null)Arrays.fill(pendingBackup,(byte)0);pendingBackup=prepared;activity.startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/octet-stream").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE,"ClickHide-backup.chbak"),102);});}
                else if(mode==LINK){String link=BackupLink.encode(encrypted);ui(()->{ClipData clip=Ui.sensitiveClip("Зашифрованная копия ClickHide",link);((ClipboardManager)activity.getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(clip);toast("Зашифрованная ссылка скопирована");});}
                else{List<String> frames=BackupLink.frames(encrypted);ui(()->showQr(frames));}
            }catch(Exception failure){error(failure.getMessage());}finally{if(encrypted!=null)Arrays.fill(encrypted,(byte)0);Arrays.fill(secret,'\0');busy=false;}
        });});
    }
    private void showQr(List<String> frames){
        LinearLayout body=new LinearLayout(activity);body.setOrientation(1);body.setPadding(dp(16),dp(8),dp(16),dp(8));ImageView image=new ImageView(activity);image.setContentDescription("QR резервной копии");image.setScaleType(ImageView.ScaleType.FIT_CENTER);body.addView(image,new LinearLayout.LayoutParams(-1,dp(270)));
        TextView status=Ui.text(activity,"",13,new Appearance(activity,AppSettings.load(activity)).muted);status.setGravity(Gravity.CENTER);status.setPadding(0,dp(10),0,dp(10));body.addView(status);LinearLayout navigation=new LinearLayout(activity);Button previous=new Button(activity),next=new Button(activity);previous.setText("Назад");next.setText("Далее");navigation.addView(previous,new LinearLayout.LayoutParams(0,dp(52),1));navigation.addView(next,new LinearLayout.LayoutParams(0,dp(52),1));if(frames.size()>1)body.addView(navigation);
        TextView note=Ui.text(activity,"На другом устройстве откройте «Резервное копирование → Сканировать QR». Просканируйте все части, затем введите пароль копии.",12,new Appearance(activity,AppSettings.load(activity)).muted);body.addView(note);
        AlertDialog dialog=new AppDialog(activity).setTitle("Резервная копия · QR").setView(body).setPositiveButton("Закрыть",null).create();int[] page={0};Bitmap[] displayed={null};
        Runnable render=()->{int index=page[0],token=++qrGeneration;status.setText("QR "+(index+1)+" из "+frames.size());previous.setEnabled(index>0);next.setEnabled(index+1<frames.size());io.execute(()->{try{Bitmap bitmap=SubscriptionShareActivity.qr(frames.get(index));activity.runOnUiThread(()->{if(closed||token!=qrGeneration||!dialog.isShowing()){bitmap.recycle();return;}image.setImageBitmap(bitmap);if(displayed[0]!=null)displayed[0].recycle();displayed[0]=bitmap;});}catch(Exception failed){error("Не удалось создать QR-код");}});};
        previous.setOnClickListener(v->{if(page[0]>0){page[0]--;render.run();}});next.setOnClickListener(v->{if(page[0]+1<frames.size()){page[0]++;render.run();}});dialog.setOnDismissListener(d->{qrGeneration++;image.setImageDrawable(null);if(displayed[0]!=null)displayed[0].recycle();});dialog.show();render.run();
    }
    void restoreLink(String value){if(!editable())return;try{restore(BackupLink.decode(value));}catch(Exception invalid){error(invalid.getMessage());}}
    private void restore(byte[] bytes){
        if(restoreBytes!=null)Arrays.fill(restoreBytes,(byte)0);restoreBytes=bytes;
        password("Пароль резервной копии",()->{Arrays.fill(bytes,(byte)0);if(restoreBytes==bytes)restoreBytes=null;},secret->{restoreBytes=null;io.execute(()->{try{BackupCodec.Restored restored=BackupCodec.inspect(bytes,secret);ui(()->confirm(restored));}catch(Exception failure){error(failure.getMessage());}finally{Arrays.fill(bytes,(byte)0);Arrays.fill(secret,'\0');}});});
    }
    private void confirm(BackupCodec.Restored restored){
        String contents=(restored.restoreState?restored.state.subscriptions.size()+" подписок, "+restored.state.profiles.size()+" серверов":"Подписки и серверы не изменятся")+(restored.restoreSettings?" и настройки":"; настройки не изменятся");
        new AppDialog(activity).setTitle("Восстановить данные?").setMessage("В копии: "+contents+". Выбранные разделы будут заменены. HWID этого устройства сохранится.").setNegativeButton("Отмена",null).setPositiveButton("Восстановить",(d,w)->{if(!editable())return;io.execute(()->{try{BackupCodec.restore(activity,restored);ui(onRestored);}catch(Exception failure){error(failure.getMessage());}});}).show();
    }
    void result(int request,int result,Intent data){
        if(result!=Activity.RESULT_OK||data==null){if(request==102&&pendingBackup!=null){Arrays.fill(pendingBackup,(byte)0);pendingBackup=null;}return;}
        if(request==104){restoreLink(data.getStringExtra("value"));return;}Uri target=data.getData();if(target==null){if(request==102&&pendingBackup!=null){Arrays.fill(pendingBackup,(byte)0);pendingBackup=null;}return;}
        if(request==102){byte[] encrypted=pendingBackup;pendingBackup=null;if(encrypted==null){error("Повторите создание копии после перезапуска экрана");return;}io.execute(()->{try{try(OutputStream out=activity.getContentResolver().openOutputStream(target,"wt")){if(out==null)throw new IOException("Не удалось открыть файл");out.write(encrypted);}ui(()->toast("Зашифрованная копия сохранена"));}catch(Exception failure){error("Не удалось сохранить файл");}finally{Arrays.fill(encrypted,(byte)0);}});}
        else if(request==103){io.execute(()->{try(InputStream in=activity.getContentResolver().openInputStream(target)){if(in==null)throw new IOException("Не удалось открыть файл");ByteArrayOutputStream bytes=new ByteArrayOutputStream();byte[] buffer=new byte[8192];int n;while((n=in.read(buffer))!=-1){if(bytes.size()+n>8*1024*1024)throw new IOException("Копия больше 8 МБ");bytes.write(buffer,0,n);}byte[] encrypted=bytes.toByteArray();activity.runOnUiThread(()->{if(closed||activity.isDestroyed()||activity.isFinishing()){Arrays.fill(encrypted,(byte)0);return;}restore(encrypted);});}catch(Exception failure){error(failure.getMessage());}});}
    }
}
