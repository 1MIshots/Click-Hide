package app.aster.vpn;

import android.app.ActivityManager;
import android.content.Context;
import android.os.Debug;
import android.os.SystemClock;
import java.io.*;
import java.util.*;

/** Resident RAM of our UID, including native children. Never measures storage or heap limits. */
final class AppMemory {
    static final class Sample {
        final long kb;final int processes;final boolean approximate;
        Sample(long kb,int processes,boolean approximate){this.kb=kb;this.processes=processes;this.approximate=approximate;}
        String label(){return String.format(Locale.getDefault(),"ОЗУ %s: %s%.1f МБ",AppInfo.DISPLAY_NAME,approximate?"≈":"",kb/1024.0);}
        String detail(){return processes+" процессов · "+(approximate?"PSS/RSS":"PSS");}
    }
    private static Sample cached;private static long sampledAt;
    private static final java.util.concurrent.ConcurrentHashMap<java.lang.Process,File> nativeRecords=new java.util.concurrent.ConcurrentHashMap<>();
    static void register(Context context,java.lang.Process process,int pid){try{File directory=new File(context.getNoBackupFilesDir(),"native-pids");if(!directory.isDirectory()&&!directory.mkdirs())return;File record=new File(directory,pid+"-"+UUID.randomUUID()+".pid");try(FileWriter writer=new FileWriter(record)){writer.write(String.valueOf(android.os.Process.myPid()));}nativeRecords.put(process,record);}catch(IOException ignored){}}
    static void unregister(java.lang.Process process){File record=nativeRecords.remove(process);if(record!=null)record.delete();}
    static synchronized Sample read(Context context){long now=SystemClock.elapsedRealtime();if(cached!=null&&now-sampledAt<5000)return cached;cached=measure(context);sampledAt=now;return cached;}
    static Sample measure(Context context){
        LinkedHashSet<Integer> pids=new LinkedHashSet<>();pids.add(android.os.Process.myPid());ActivityManager manager=(ActivityManager)context.getSystemService(Context.ACTIVITY_SERVICE);
        try{List<ActivityManager.RunningAppProcessInfo> running=manager.getRunningAppProcesses();if(running!=null)for(ActivityManager.RunningAppProcessInfo process:running)if(process.uid==android.os.Process.myUid())pids.add(process.pid);}catch(Exception ignored){}
        Set<Integer> owners=new HashSet<>(pids);File[] records=new File(context.getNoBackupFilesDir(),"native-pids").listFiles();if(records!=null)for(File record:records)try(BufferedReader reader=new BufferedReader(new FileReader(record))){int owner=Integer.parseInt(reader.readLine());if(owners.contains(owner)&&pids.size()<16)pids.add(Integer.parseInt(record.getName().split("-",2)[0]));else record.delete();}catch(Exception ignored){}
        for(int depth=0;depth<2;depth++)for(int pid:new ArrayList<>(pids)){File[] threads=new File("/proc/"+pid+"/task").listFiles();if(threads==null)continue;for(File thread:threads)try(BufferedReader in=new BufferedReader(new FileReader(new File(thread,"children")))){String line=in.readLine();if(line!=null)for(String child:line.trim().split("\\s+")){if(pids.size()>=16)break;int id=Integer.parseInt(child);if(ownUid(id))pids.add(id);}}catch(Exception ignored){}}
        int[] ids=pids.stream().mapToInt(Integer::intValue).toArray();Debug.MemoryInfo[] memory=null;try{memory=manager.getProcessMemoryInfo(ids);}catch(Exception ignored){}
        long total=0;int measured=0;boolean approximate=false;
        for(int i=0;i<ids.length;i++){long kb=memory!=null&&i<memory.length?memory[i].getTotalPss():0;if(kb<=0&&ids[i]==android.os.Process.myPid()){Debug.MemoryInfo own=new Debug.MemoryInfo();Debug.getMemoryInfo(own);kb=own.getTotalPss();}if(kb<=0)kb=readValue(new File("/proc/"+ids[i]+"/smaps_rollup"),"Pss:");if(kb<=0){kb=readValue(new File("/proc/"+ids[i]+"/status"),"VmRSS:");if(kb>0)approximate=true;}if(kb>0){total+=kb;measured++;}else approximate=true;}
        return new Sample(total,measured,approximate);
    }
    static void stopOwnedChildren(Context context){
        Set<Integer> owners=new HashSet<>();owners.add(android.os.Process.myPid());ActivityManager manager=(ActivityManager)context.getSystemService(Context.ACTIVITY_SERVICE);List<ActivityManager.RunningAppProcessInfo> running=manager==null?null:manager.getRunningAppProcesses();if(running!=null)for(ActivityManager.RunningAppProcessInfo process:running)if(process.uid==android.os.Process.myUid())owners.add(process.pid);
        File[] records=new File(context.getNoBackupFilesDir(),"native-pids").listFiles();if(records==null)return;for(File record:records)try(BufferedReader reader=new BufferedReader(new FileReader(record))){int owner=Integer.parseInt(reader.readLine()),pid=Integer.parseInt(record.getName().split("-",2)[0]);if(pid!=android.os.Process.myPid()&&owners.contains(owner)&&ownUid(pid)&&readValue(new File("/proc/"+pid+"/status"),"PPid:")==owner)android.os.Process.killProcess(pid);record.delete();}catch(Exception ignored){}
    }
    private static boolean ownUid(int pid){return readValue(new File("/proc/"+pid+"/status"),"Uid:")==android.os.Process.myUid();}
    private static long readValue(File file,String key){try(BufferedReader in=new BufferedReader(new FileReader(file))){String line;while((line=in.readLine())!=null)if(line.startsWith(key))return Long.parseLong(line.substring(key.length()).trim().split("\\s+")[0]);}catch(Exception ignored){}return 0;}
}
