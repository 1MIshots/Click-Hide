package app.aster.vpn;
import java.util.concurrent.*;
/** Workers are created on demand and release their stacks after idle time. */
final class ResourceExecutors {
    static ThreadPoolExecutor fixed(int count,String name){
        ThreadPoolExecutor pool=new ThreadPoolExecutor(count,count,30,TimeUnit.SECONDS,new LinkedBlockingQueue<>(),task->new Thread(()->{android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);task.run();},name));
        pool.allowCoreThreadTimeOut(true);return pool;
    }
}
