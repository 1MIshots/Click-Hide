package app.aster.vpn;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.view.accessibility.*;
import java.io.*;
import java.net.*;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.atomic.*;
import org.json.*;
import com.google.zxing.*;
import com.google.zxing.common.HybridBinarizer;

public final class TransferAutomationTest extends Instrumentation {
    private final List<String> checks=new ArrayList<>();private SettingsActivity page;private final List<ActivityMonitor> monitors=new ArrayList<>();private volatile boolean finished;
    public void onCreate(Bundle args){super.onCreate(args);android.accessibilityservice.AccessibilityServiceInfo info=getUiAutomation().getServiceInfo();info.flags|=android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;getUiAutomation().setServiceInfo(info);start();}
    private void check(boolean ok,String label)throws Exception{if(!ok)throw new Exception(label);checks.add("PASS "+label);}
    private void idle(){waitForIdleSync();try{getUiAutomation().waitForIdle(80,1000);}catch(Exception ignored){}}
    private void await(java.util.function.BooleanSupplier condition,long timeout)throws Exception{long end=SystemClock.elapsedRealtime()+timeout;while(!condition.getAsBoolean()&&SystemClock.elapsedRealtime()<end){Thread.sleep(80);idle();}check(condition.getAsBoolean(),"Asynchronous operation completes");}
    private AccessibilityNodeInfo find(AccessibilityNodeInfo node,String label,String type){
        if(node==null)return null;if(label!=null&&label.equalsIgnoreCase(node.getText()==null?"":node.getText().toString())||type!=null&&type.contentEquals(node.getClassName()))return node;
        for(int i=0;i<node.getChildCount();i++){AccessibilityNodeInfo hit=find(node.getChild(i),label,type);if(hit!=null)return hit;}return null;
    }
    private AccessibilityNodeInfo node(String text,String type){AccessibilityNodeInfo found=find(getUiAutomation().getRootInActiveWindow(),text,type);if(found!=null)return found;for(AccessibilityWindowInfo window:getUiAutomation().getWindows()){found=find(window.getRoot(),text,type);if(found!=null)return found;}return null;}
    private void act(String text)throws Exception{await(()->node(text,null)!=null,4000);AccessibilityNodeInfo view=node(text,null);while(!view.isClickable()&&view.getParent()!=null)view=view.getParent();check(view.performAction(AccessibilityNodeInfo.ACTION_CLICK),"Click "+text);idle();}
    private void password()throws Exception{await(()->node(null,"android.widget.EditText")!=null,5000);AccessibilityNodeInfo edit=node(null,"android.widget.EditText");Bundle input=new Bundle();input.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,"transfer-fixture-password");check(edit.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,input),"Enter backup password");act("Продолжить");}
    private void click(String label)throws Exception{View view=UiReleaseTest.text(page.getWindow().getDecorView(),label);if(view==null)throw new Exception("Missing backup action "+label);View target=view;runOnMainSync(()->{target.requestRectangleOnScreen(new android.graphics.Rect(0,0,target.getWidth(),target.getHeight()),true);target.performClick();});idle();}
    private ActivityMonitor document(String action,String mime)throws Exception{IntentFilter filter=new IntentFilter(action);filter.addCategory(Intent.CATEGORY_OPENABLE);filter.addDataType(mime);ActivityMonitor monitor=addMonitor(filter,new ActivityResult(Activity.RESULT_OK,new Intent().setData(BackupTestProvider.uri())),true);monitors.add(monitor);return monitor;}
    private void screen(){page=(SettingsActivity)startActivitySync(new Intent(getTargetContext(),SettingsActivity.class).putExtra("page","backup").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));idle();}
    private void close(){if(page!=null&&!page.isDestroyed())runOnMainSync(page::finish);page=null;idle();}
    private String qr(Bitmap image)throws Exception{return QrDecoder.bitmap(image);}
    private AccessibilityNodeInfo qrStatus(AccessibilityNodeInfo node){if(node==null)return null;if(node.getText()!=null&&node.getText().toString().matches("QR \\d+ из \\d+"))return node;for(int i=0;i<node.getChildCount();i++){AccessibilityNodeInfo found=qrStatus(node.getChild(i));if(found!=null)return found;}return null;}
    @Override public void onStart(){Context context=getTargetContext();ProfileStore store=new ProfileStore(context);ProfileStore.State before=null;AppSettings old=AppSettings.load(context);String selected=store.selected();Bundle out=new Bundle();int code=0;
        Thread watchdog=new Thread(()->{try{Thread.sleep(30000);if(finished)return;StringBuilder dump=new StringBuilder();for(Map.Entry<Thread,StackTraceElement[]> entry:Thread.getAllStackTraces().entrySet()){dump.append(entry.getKey().getName()).append('\n');for(StackTraceElement frame:entry.getValue())dump.append("  ").append(frame).append('\n');}File folder=context.getExternalFilesDir("qa-01115");folder.mkdirs();Files.writeString(new File(folder,"transfer-watchdog.txt").toPath(),dump.toString());}catch(Exception ignored){}});watchdog.setDaemon(true);watchdog.start();
        try{
            before=store.loadState();AppSettings settings=new AppSettings();settings.backgroundUpdates=false;settings.updateAuto=false;settings.updateOnLaunch=false;settings.pingMethod="tcp";settings.save(context);
            Profile profile=Profile.parse("anytls://fixture@127.0.0.1:9#Transfer-fixture").get(0);ProfileStore.State state=new ProfileStore.State();state.profiles.add(profile);store.replaceState(state);store.select(profile.id);screen();
            File exported=BackupTestProvider.file(context);exported.delete();ActivityMonitor save=document(Intent.ACTION_CREATE_DOCUMENT,"application/octet-stream");click("↑  Экспортировать");password();await(()->exported.isFile()&&exported.length()>50,8000);
            check(save.getHits()==1,"File export uses the Android document-create intent");removeMonitor(save);monitors.remove(save);byte[] encrypted=Files.readAllBytes(exported.toPath());check(BackupCodec.inspect(encrypted,"transfer-fixture-password".toCharArray()).state.profiles.size()==1,"File exported through ContentResolver decrypts correctly");
            store.replaceState(new ProfileStore.State());ActivityMonitor load=document(Intent.ACTION_OPEN_DOCUMENT,"*/*");click("↓  Выбрать файл");password();await(()->node("Восстановить данные?",null)!=null,6000);check(store.load().isEmpty(),"Restore preview does not modify current data");act("Восстановить");await(()->{try{return store.load().size()==1;}catch(Exception ignored){return false;}},6000);check(load.getHits()==1&&store.selected().equals(profile.id),"Confirmed file restore applies the saved server and selection");removeMonitor(load);monitors.remove(load);
            await(page::isDestroyed,5000);page=null;
            screen();click("Копировать ссылку");password();final String[] link={""};await(()->{runOnMainSync(()->{ClipboardManager clipboard=(ClipboardManager)page.getSystemService(Context.CLIPBOARD_SERVICE);if(clipboard.hasPrimaryClip()){CharSequence value=clipboard.getPrimaryClip().getItemAt(0).coerceToText(page);if(value!=null)link[0]=value.toString();}});return BackupLink.isBackup(link[0]);},6000);
            check(BackupCodec.inspect(BackupLink.decode(link[0]),"transfer-fixture-password".toCharArray()).state.profiles.size()==1,"Copy-link UI exports a decryptable self-contained backup");
            click("Вставить ссылку");password();await(()->node("Восстановить данные?",null)!=null,6000);act("Отмена");check(store.load().size()==1,"Cancelling link restoration preserves current data");
            click("Показать QR");password();await(()->qrStatus(getUiAutomation().getRootInActiveWindow())!=null,6000);String status=qrStatus(getUiAutomation().getRootInActiveWindow()).getText().toString();int count=Integer.parseInt(status.substring(status.lastIndexOf(' ')+1));BackupLink.Collector collector=new BackupLink.Collector();String assembled=null;
            for(int i=0;i<count;i++){String frame=null;long until=SystemClock.elapsedRealtime()+5000;while(frame==null&&SystemClock.elapsedRealtime()<until){Thread.sleep(300);Bitmap image=getUiAutomation().takeScreenshot();File directory=context.getExternalFilesDir("qa-01115");directory.mkdirs();try(OutputStream stream=new FileOutputStream(new File(directory,"visible-backup-qr-"+i+".png"))){image.compress(Bitmap.CompressFormat.PNG,100,stream);}try{frame=qr(image);}catch(NotFoundException rendering){}finally{image.recycle();}}if(frame==null)throw new Exception("Visible backup QR cannot be read");assembled=collector.accept(frame);if(i+1<count)act("Далее");}
            check(assembled!=null&&BackupCodec.inspect(BackupLink.decode(assembled),"transfer-fixture-password".toCharArray()).state.profiles.size()==1,"Visible backup QR sequence scans and decrypts correctly");act("Закрыть");close();
            try(ServerSocket endpoint=new ServerSocket(0,8,InetAddress.getByName("127.0.0.1"))){AtomicInteger hits=new AtomicInteger();Thread server=new Thread(()->{try{while(!endpoint.isClosed())try(Socket socket=endpoint.accept()){hits.incrementAndGet();}}catch(Exception ignored){}});server.setDaemon(true);server.start();
                profile.config.put("server_port",endpoint.getLocalPort());state=new ProfileStore.State();state.profiles.add(profile);store.replaceState(state);
                settings=AppSettings.load(context);settings.pingOnLaunch=true;settings.save(context);MainActivity main=(MainActivity)startActivitySync(new Intent(context,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK));idle();await(()->hits.get()>0&&!ProviderPings.snapshot(AppSettings.load(context)).isEmpty(),6000);check(ProviderPings.snapshot(settings).get(profile.id)>0,"Startup ping measures a real endpoint and populates the shared results");runOnMainSync(main::finish);idle();
                ProviderPings.cancel();hits.set(0);settings.pingOnLaunch=false;settings.pingOnUpdate=true;settings.save(context);Subscription sub=new Subscription();sub.url="https://provider.example/sub/auto-ping";sub.followProvider=false;sub.refreshHours=0;sub=store.addSubscription(sub);SubscriptionClient.Result result=new SubscriptionClient.Result(Collections.singletonList(profile));SubscriptionRefresh.start(context,sub,(url,agent)->result).get(10,java.util.concurrent.TimeUnit.SECONDS);await(()->hits.get()>0&&!ProviderPings.snapshot(AppSettings.load(context)).isEmpty(),6000);check(!ProviderPings.snapshot(settings).isEmpty(),"Ping-after-update runs after a real completed refresh transaction");
                ProviderPings.cancel();hits.set(0);settings.pingOnUpdate=false;settings.save(context);SubscriptionRefresh.start(context,sub,(url,agent)->result).get(10,java.util.concurrent.TimeUnit.SECONDS);Thread.sleep(450);check(hits.get()==0,"Disabled automatic pings do not open a connection after refresh");
            }
            byte[] expanded=new byte[8*1024*1024+1];ByteArrayOutputStream compressed=new ByteArrayOutputStream();try(java.util.zip.DeflaterOutputStream zip=new java.util.zip.DeflaterOutputStream(compressed)){zip.write(expanded);}boolean rejected=false;try{BackupCodec.expand(compressed.toByteArray());}catch(Exception expected){rejected=true;}check(rejected,"Compressed backup expansion is bounded at 8 MiB");
            out.putString("stream",String.join("\n",checks)+"\nPASSED "+checks.size()+" transfer and automation checks\n");code=-1;
        }catch(Throwable failed){StringWriter trace=new StringWriter();failed.printStackTrace(new PrintWriter(trace));out.putString("stream",String.join("\n",checks)+"\nFAILED "+trace);}
        finally{for(ActivityMonitor monitor:monitors)removeMonitor(monitor);close();ProviderPings.cancel();try{if(before!=null)store.replaceState(before);store.select(selected);old.save(context);BackupTestProvider.file(context).delete();}catch(Exception ignored){}}
        finished=true;finish(code,out);
    }
}
