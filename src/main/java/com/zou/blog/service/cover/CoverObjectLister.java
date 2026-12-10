package com.zou.blog.service.cover;

import java.util.List;

/** 列出某个前缀下的对象。单独抽出来，是为了让选择器逻辑不依赖真实七牛也能测试。 */
public interface CoverObjectLister {

    List<StoredObject> list(String bucket, String prefix);

    final class StoredObject {
        private final String key;
        private final String mimeType;

        public StoredObject(String key, String mimeType) {
            this.key = key;
            this.mimeType = mimeType;
        }

        public String getKey() {
            return key;
        }

        public String getMimeType() {
            return mimeType;
        }
    }
}
