package com.total.ai;
import org.junit.jupiter.api.Test;
import java.util.concurrent.*;import java.util.concurrent.atomic.*;import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
class AiAdmissionTest {
 @Test void concurrentRequestsCannotOverspendTheSameWindow()throws Exception{AiAdmission limits=new AiAdmission(100,100);ExecutorService pool=Executors.newFixedThreadPool(20);CountDownLatch start=new CountDownLatch(1);AtomicInteger accepted=new AtomicInteger();List<Future<?>> jobs=new ArrayList<>();for(int i=0;i<100;i++)jobs.add(pool.submit(()->{try{start.await();try(AiAdmission.Lease ignored=limits.acquire("one",5,10,100)){accepted.incrementAndGet();}}catch(AiAdmission.Limit expected){}catch(InterruptedException e){Thread.currentThread().interrupt();}}));start.countDown();for(Future<?> f:jobs)f.get();pool.shutdownNow();assertEquals(5,accepted.get());}
 @Test void leasesAreIdempotentAndWindowsRecover(){AtomicLong clock=new AtomicLong();AiAdmission limits=new AiAdmission(3,2,clock::get);AiAdmission.Lease one=limits.acquire("a",5,2,1);assertThrows(AiAdmission.Limit.class,()->limits.acquire("a",5,2,1));one.close();one.close();try(AiAdmission.Lease ignored=limits.acquire("a",5,2,1)){}assertThrows(AiAdmission.Limit.class,()->limits.acquire("a",5,2,1));clock.set(86400001);assertNotNull(limits.acquire("a",5,2,1));}
}
