package com.total.ai;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.LongSupplier;

/** Atomic admission across minute/day/in-flight limits; one lease is held for the full async request. */
public final class AiAdmission {
 private final Map<String,Bucket> actors=new HashMap<>();private final Bucket global=new Bucket();private final LongSupplier clock;private final int globalDaily,globalActive;
 public AiAdmission(int globalDaily,int globalActive){this(globalDaily,globalActive,()->System.nanoTime()/1000000);}
 public AiAdmission(int daily,int active,LongSupplier clock){this.globalDaily=daily;this.globalActive=active;this.clock=clock;}
 public Lease acquire(String identity,int perMinute,int perDay,int concurrent){return acquire(identity,perMinute,perDay,concurrent,1);}
 public synchronized Lease acquire(String identity,int perMinute,int perDay,int concurrent,int units){
  if(units<1||units>100)throw new Limit();
  long now=clock.getAsLong();reset(global,now);
  Bucket actor=actors.get(identity);
  if(actor==null){if(actors.size()>=20000)actors.entrySet().removeIf(e->e.getValue().active==0&&now-e.getValue().seen>86400000L);if(actors.size()>=20000)throw new Limit();actor=new Bucket();actors.put(identity,actor);}
  reset(actor,now);actor.seen=now;
  if(actor.minute>=perMinute||actor.day+units>perDay||actor.active>=concurrent||global.day+units>globalDaily||global.active>=globalActive)throw new Limit();
  actor.minute++;actor.day+=units;actor.active++;global.day+=units;global.active++;return new Lease(actor);
 }
 public void count(String identity,int perMinute,int perDay){try(Lease ignored=acquire(identity,perMinute,perDay,Integer.MAX_VALUE)){} }
 public void count(String identity,int perMinute,int perDay,int units){try(Lease ignored=acquire(identity,perMinute,perDay,Integer.MAX_VALUE,units)){} }
 private void reset(Bucket b,long now){if(!b.initialized){b.minuteAt=now;b.dayAt=now;b.initialized=true;}if(now-b.minuteAt>=60000){b.minuteAt=now;b.minute=0;}if(now-b.dayAt>=86400000){b.dayAt=now;b.day=0;}}
 private static final class Bucket{boolean initialized;long minuteAt,dayAt,seen;int minute,day,active;}
 public final class Lease implements AutoCloseable{private final Bucket bucket;private final AtomicBoolean closed=new AtomicBoolean();private Lease(Bucket b){bucket=b;}public void close(){if(closed.compareAndSet(false,true))synchronized(AiAdmission.this){bucket.active--;global.active--;}}}
 public static final class Limit extends RuntimeException{public Limit(){super("AI 请求频率或用量已达安全上限，请稍后再试。");}}
}
