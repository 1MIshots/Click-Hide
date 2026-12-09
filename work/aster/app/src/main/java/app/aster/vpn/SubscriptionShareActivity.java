package app.aster.vpn;
import android.app.*;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import com.google.zxing.*;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import java.io.*;
import java.util.*;

public final class SubscriptionShareActivity extends Activity {
    private Bitmap qr;private Subscription subscription;
    @Override protected void attachBaseContext(Context base){super.attachBaseContext(Ui.scaledContext(base));}
    static Bitmap qr(String url)throws Exception{Map<EncodeHintType,Object> hints=new EnumMap<>(EncodeHintType.class);hints.put(EncodeHintType.CHARACTER_SET,"UTF-8");hints.put(EncodeHintType.MARGIN,4);BitMatrix code=new QRCodeWriter().encode(url,BarcodeFormat.QR_CODE,768,768,hints);Bitmap bitmap=Bitmap.createBitmap(code.getWidth(),code.getHeight(),Bitmap.Config.ARGB_8888);int[] pixels=new int[code.getWidth()*code.getHeight()];for(int y=0;y<code.getHeight();y++)for(int x=0;x<code.getWidth();x++)pixels[y*code.getWidth()+x]=code.get(x,y)?Color.BLACK:Color.WHITE;bitmap.setPixels(pixels,0,code.getWidth(),0,0,code.getWidth(),code.getHeight());return bitmap;}
    static void copyLink(Context context,String subscriptionId){
        try{
            Subscription current=new ProfileStore(context).subscription(subscriptionId);
            if(current==null||SubscriptionClient.safeWebUrl(current.url).isEmpty())
                throw new IllegalStateException();
            ClipboardManager clipboard=(ClipboardManager)context.getSystemService(CLIPBOARD_SERVICE);
            clipboard.setPrimaryClip(Ui.sensitiveClip("Подписка ClickHide",current.url));
            Toast.makeText(context,"Ссылка подписки скопирована",Toast.LENGTH_SHORT).show();
        }catch(Exception unavailable){
            Toast.makeText(context,"Не удалось скопировать ссылку подписки",Toast.LENGTH_SHORT).show();
        }
    }
    static Intent textIntent(String url){return new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,url);}
    static Intent imageIntent(Context context,Bitmap bitmap)throws Exception{File folder=new File(context.getCacheDir(),"shared-qr");if(!folder.isDirectory()&&!folder.mkdirs())throw new IOException("Не удалось подготовить QR-код");File[] older=folder.listFiles();if(older!=null)for(File file:older)if(file.getName().matches("[a-f0-9-]{36}\\.png")&&System.currentTimeMillis()-file.lastModified()>3600000)file.delete();String name=UUID.randomUUID()+".png";try(OutputStream out=new FileOutputStream(new File(folder,name))){bitmap.compress(Bitmap.CompressFormat.PNG,100,out);}Uri uri=Uri.parse("content://"+context.getPackageName()+".share/qr/"+name);Intent intent=new Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM,uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);intent.setClipData(ClipData.newRawUri("QR подписки",uri));return intent;}
    @Override public void onCreate(Bundle state){super.onCreate(state);Appearance colors=new Appearance(this,AppSettings.load(this));setTheme(colors.light?R.style.AppTheme_Light:R.style.AppTheme);getWindow().setStatusBarColor(colors.bg);getWindow().setNavigationBarColor(colors.bg);try{subscription=new ProfileStore(this).subscription(getIntent().getStringExtra("subscriptionId"));if(subscription==null)throw new Exception("Подписка уже удалена");qr=qr(subscription.url);}catch(Exception error){Toast.makeText(this,"Не удалось открыть QR подписки",Toast.LENGTH_LONG).show();finish();return;}
        LinearLayout root=new LinearLayout(this);root.setOrientation(1);root.setBackgroundColor(colors.bg);root.setOnApplyWindowInsetsListener((v,i)->{root.setPadding(Ui.dp(this,20),i.getSystemWindowInsetTop()+Ui.dp(this,10),Ui.dp(this,20),i.getSystemWindowInsetBottom()+Ui.dp(this,12));return i;});setContentView(root);LinearLayout bar=new LinearLayout(this);bar.setGravity(Gravity.CENTER_VERTICAL);bar.addView(Ui.tool(this,"back","Назад",colors,this::finish),new LinearLayout.LayoutParams(Ui.dp(this,44),Ui.dp(this,44)));TextView title=Ui.text(this,"Поделиться подпиской",20,colors.text);title.setTypeface(null,Typeface.BOLD);title.setPadding(Ui.dp(this,10),0,0,0);bar.addView(title,new LinearLayout.LayoutParams(0,-2,1));root.addView(bar);ScrollView scroll=new ScrollView(this);LinearLayout body=new LinearLayout(this);body.setOrientation(1);body.setPadding(0,Ui.dp(this,22),0,Ui.dp(this,20));scroll.addView(body);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));ImageView image=new ImageView(this);image.setImageBitmap(qr);image.setContentDescription("QR-код ссылки подписки");image.setAdjustViewBounds(true);image.setScaleType(ImageView.ScaleType.FIT_CENTER);body.addView(image,new LinearLayout.LayoutParams(-1,Ui.dp(this,290)));TextView note=Ui.text(this,"Код даёт доступ к вашей подписке. Передавайте его только тем, кому доверяете. Лимит устройств сохраняется.",13,colors.muted);note.setPadding(0,Ui.dp(this,18),0,Ui.dp(this,12));body.addView(note);add(body,"Отправить QR-код",colors,()->{try{startActivity(Intent.createChooser(imageIntent(this,qr),"Отправить QR-код"));}catch(Exception failure){Toast.makeText(this,"Не удалось отправить QR-код",Toast.LENGTH_SHORT).show();}});add(body,"Поделиться ссылкой",colors,()->startActivity(Intent.createChooser(textIntent(subscription.url),"Поделиться подпиской")));add(body,"Скопировать ссылку",colors,()->copyLink(this,subscription.id));}
    private void add(LinearLayout body,String title,Appearance colors,Runnable action){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.setMargins(0,Ui.dp(this,8),0,0);body.addView(Ui.action(this,title,colors,action),p);}
    @Override protected void onDestroy(){if(qr!=null)qr.recycle();super.onDestroy();}
}
