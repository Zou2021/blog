package com.zou.blog.util;

import java.util.Comparator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * map缓存实现
 */
public class MapCache {

    /**
     * 默认存储1024个缓存
     */
    private static final int DEFAULT_CACHES = 1024;

    private static final MapCache INS = new MapCache();

    public static MapCache single() {
        return INS;
    }

    /**
     * 缓存容器
     */
    private final Map<String, CacheObject> cachePool;
    private final int maxCaches;

    public MapCache() {
        this(DEFAULT_CACHES);
    }

    public MapCache(int cacheCount) {
        this.maxCaches = Math.max(1, cacheCount);
        cachePool = new ConcurrentHashMap<>(cacheCount);
    }

    /**
     * 读取一个缓存
     *
     * @param key 缓存key
     * @param <T>
     * @return
     */
    public <T> T get(String key) {
        if (key == null || key.isEmpty()) {
            return null;
        }
        CacheObject cacheObject = cachePool.get(key);
        if (null != cacheObject) {
            long cur = now();
            if (!cacheObject.isExpired(cur)) {
            //未过期直接返回
                cacheObject.touch(cur);
                Object result = cacheObject.getValue();
                return (T) result;
            }
            cachePool.remove(key, cacheObject);
            //已过期直接删除
        }
        return null;
    }

    /**
     * 读取一个hash类型缓存
     *
     * @param key   缓存key
     * @param field 缓存field
     * @param <T>
     * @return
     */
    public <T> T hget(String key, String field) {
        key = key + ":" + field;
        return this.get(key);
    }

    /**
     * 设置一个缓存
     *
     * @param key   缓存key
     * @param value 缓存value
     */
    public void set(String key, Object value) {
        this.set(key, value, -1);
    }

    /**
     * 设置一个缓存并带过期时间
     *
     * @param key     缓存key
     * @param value   缓存value
     * @param expired 过期时间，单位为秒
     */
    public void set(String key, Object value, long expired) {
        if (key == null || key.isEmpty()) {
            return;
        }
        if (value == null) {
            del(key);
            return;
        }
        long cur = now();
        long expireTime = expired > 0 ? cur + expired : expired;
        evictIfNecessary(cur);
        // 使用LRU策略：当缓存池达到阈值时，删除最老的条目而不是清空所有
        CacheObject cacheObject = new CacheObject(key, value, expireTime);
        cachePool.put(key, cacheObject);
    }

    /**
     * 设置一个hash缓存
     *
     * @param key   缓存key
     * @param field 缓存field
     * @param value 缓存value
     */
    public void hset(String key, String field, Object value) {
        this.hset(key, field, value, -1);
    }

    /**
     * 设置一个hash缓存并带过期时间
     *
     * @param key     缓存key
     * @param field   缓存field
     * @param value   缓存value
     * @param expired 过期时间，单位为秒
     */
    public void hset(String key, String field, Object value, long expired) {
        if (key == null || key.isEmpty() || field == null || field.isEmpty()) {
            return;
        }
        String cacheKey = key + ":" + field;
        if (value == null) {
            del(cacheKey);
            return;
        }
        this.set(cacheKey, value, expired);
    }

    /**
     * 根据key删除缓存
     *
     * @param key 缓存key
     */
    public void del(String key) {
        cachePool.remove(key);
    }

    /**
     * 清空缓存
     */
    public void clean() {
        cachePool.clear();
    }

    private void evictIfNecessary(long cur) {
        if (cachePool.size() < maxCaches) {
            return;
        }
        cachePool.entrySet().removeIf(entry -> entry.getValue().isExpired(cur));
        if (cachePool.size() < maxCaches) {
            return;
        }
        int removeCount = Math.max(1, maxCaches / 5);
        cachePool.entrySet().stream()
                .sorted(Comparator.comparingLong(entry -> entry.getValue().getLastAccess()))
                .limit(removeCount)
                .forEach(entry -> cachePool.remove(entry.getKey(), entry.getValue()));
    }

    private long now() {
        return System.currentTimeMillis() / 1000;
    }

    static class CacheObject {
        private String key;
        private Object value;
        private long expired;
        private volatile long lastAccess;

        public CacheObject(String key, Object value, long expired) {
            this.key = key;
            this.value = value;
            this.expired = expired;
            this.lastAccess = System.currentTimeMillis() / 1000;
        }

        public String getKey() {
            return key;
        }

        public Object getValue() {
            return value;
        }

        public long getExpired() {
            return expired;
        }

        public long getLastAccess() {
            return lastAccess;
        }

        public void touch(long timestamp) {
            this.lastAccess = timestamp;
        }

        public boolean isExpired(long timestamp) {
            return expired > 0 && expired <= timestamp;
        }
    }
}
