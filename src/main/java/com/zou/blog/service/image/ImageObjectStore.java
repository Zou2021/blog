package com.zou.blog.service.image;

import java.util.List;

/** 图片所在的对象存储（七牛）。单独抽出来是为了测试时不连七牛。 */
public interface ImageObjectStore {

    /**
     * @param bucket      目标空间
     * @param key         对象名，已带目录前缀
     * @param content     文件内容
     * @param contentType 按文件头识别出的 MIME，不是浏览器报的
     */
    void put(String bucket, String key, byte[] content, String contentType);

    /** 列出前缀下的全部对象（含子目录）。 */
    List<StoredImage> list(String bucket, String prefix);

    void delete(String bucket, String key);

    final class StoredImage {
        private final String key;
        private final long size;
        /** 上传时间，毫秒 */
        private final long putTime;
        private final String mimeType;

        public StoredImage(String key, long size, long putTime, String mimeType) {
            this.key = key;
            this.size = size;
            this.putTime = putTime;
            this.mimeType = mimeType;
        }

        public String getKey() {
            return key;
        }

        public long getSize() {
            return size;
        }

        public long getPutTime() {
            return putTime;
        }

        public String getMimeType() {
            return mimeType;
        }
    }
}
