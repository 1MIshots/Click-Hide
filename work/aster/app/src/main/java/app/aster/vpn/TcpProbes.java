package app.aster.vpn;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;

/** A batch schedules at most four workers instead of a Future for every server. */
final class TcpProbes {
    static List<Future<?>> submit(ExecutorService executor,List<Profile> profiles,AppSettings settings,SocksHttp.Cancellation cancellation,BiConsumer<String,Long> result){
        List<Future<?>> tasks=new ArrayList<>();AtomicInteger next=new AtomicInteger();for(int i=0;i<Math.min(4,profiles.size());i++)tasks.add(executor.submit(()->{for(;;){if(Thread.currentThread().isInterrupted())return;int at=next.getAndIncrement();if(at>=profiles.size())return;Profile profile=profiles.get(at);long value=LatencyProbe.measure(profile,settings,cancellation);if(Thread.currentThread().isInterrupted())return;result.accept(profile.id,value);}}));return tasks;
    }
}
