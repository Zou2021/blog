package com.zou.blog.web.controller.front;

import com.zou.blog.service.image.CommentPhotoRateLimiter;
import com.zou.blog.service.image.CommentPhotoService;
import com.zou.blog.service.image.ImageUploadException;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Short-lived, sequential uploads for the single blog JVM. Reserve the entire buffer before accepting part zero. */
final class CommentPhotoParts {
    static final int PART_BYTES = 256 * 1024;
    private static final int MAX_BYTES = 5 * 1024 * 1024;
    private static final int ALL_BUFFERS = 32 * 1024 * 1024;
    private static final long IDLE_MILLIS = 10 * 60 * 1000L;
    private final Map<UUID, Transfer> transfers = new HashMap<>();
    private final CommentPhotoRateLimiter starts = new CommentPhotoRateLimiter();

    static final class Expired extends ImageUploadException {
        Expired() { super("上传已过期，请重新上传"); }
    }

    private static final class Transfer {
        final String client;
        final int size;
        volatile byte[] buffer;
        int received;
        String url;
        // Access to leases and lastUsed is serialized by the registry lock.
        int leases;
        boolean cancelled;
        long lastUsed;

        Transfer(String client, int size) {
            this.client = client;
            this.size = size;
            this.buffer = new byte[size];
        }
    }

    synchronized void expire() {
        long cutoff = System.currentTimeMillis() - IDLE_MILLIS;
        transfers.values().removeIf(t -> t.leases == 0 && t.lastUsed < cutoff);
    }

    synchronized void cancel(UUID id, String client) {
        Transfer t = transfers.get(id);
        if (t != null && t.client.equals(client)) {
            t.cancelled = true;
            if (t.leases == 0) transfers.remove(id);
        }
    }

    private synchronized Transfer acquire(UUID id, String client, int size, int offset) {
        expire();
        Transfer t = transfers.get(id);
        if (t == null) {
            if (offset != 0) throw new Expired();
            int allocated = 0, mine = 0;
            for (Transfer entry : transfers.values()) {
                if (entry.buffer != null) {
                    allocated += entry.size;
                    if (entry.client.equals(client)) mine++;
                }
            }
            if (mine >= 4 || allocated + size > ALL_BUFFERS)
                throw new CommentPhotoRateLimiter.RateLimitedException("正在上传的图片较多，请稍后重试");
            starts.acquire(client);
            t = new Transfer(client, size);
            transfers.put(id, t);
        }
        if (t.cancelled || !t.client.equals(client) || t.size != size) throw new Expired();
        t.leases++;
        return t;
    }

    String accept(UUID id, String client, int size, int offset, byte[] data, CommentPhotoService photos) {
        if (size > MAX_BYTES) throw new CommentPhotoService.TooLargeException("图片超过 5 MB");
        if (size <= 0 || offset < 0 || offset >= size || offset % PART_BYTES != 0
                || data.length != Math.min(PART_BYTES, size - offset)) {
            throw new ImageUploadException("图片分片大小有误，请重新选择图片");
        }
        Transfer t = acquire(id, client, size, offset);
        try {
            synchronized (t) {
                if (t.url != null) return t.url; // The final response may have been lost.
                if (offset > t.received) throw new ImageUploadException("缺少前一段图片，请重试");
                if (offset == t.received) {
                    System.arraycopy(data, 0, t.buffer, offset, data.length);
                    t.received += data.length;
                } else {
                    for (int i = 0; i < data.length; i++) {
                        if (t.buffer[offset + i] != data[i]) throw new ImageUploadException("图片分片内容不一致");
                    }
                }
                if (t.received == size) {
                    t.url = photos.upload(t.buffer, client);
                    t.buffer = null;
                }
                return t.url;
            }
        } finally {
            synchronized (this) {
                t.lastUsed = System.currentTimeMillis();
                t.leases--;
                if (t.leases == 0 && t.cancelled) transfers.remove(id);
            }
        }
    }
}
