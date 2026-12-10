package com.zou.blog.service.cover;

import com.qiniu.common.QiniuException;
import com.qiniu.storage.BucketManager;
import com.qiniu.storage.Configuration;
import com.qiniu.storage.Region;
import com.qiniu.storage.model.FileInfo;
import com.qiniu.storage.model.FileListing;
import com.qiniu.util.Auth;
import com.zou.blog.config.QiniuCoverProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/** 用七牛 rsf 列举接口按前缀分页读取对象清单，只读，不下载文件本身。 */
@Component
public class QiniuCoverObjectLister implements CoverObjectLister {

    private static final int PAGE_SIZE = 1000;
    /** 防止游标异常时无限翻页：一个封面目录不可能超过这个量级。 */
    private static final int MAX_PAGES = 20;

    private final QiniuCoverProperties properties;

    public QiniuCoverObjectLister(QiniuCoverProperties properties) {
        this.properties = properties;
    }

    @Override
    public List<StoredObject> list(String bucket, String prefix) {
        String accessKey = properties.getAccessKey();
        String secretKey = properties.getSecretKey();
        if (isBlank(accessKey) || isBlank(secretKey)) {
            throw new CoverListingException("服务器未配置七牛密钥（QINIU_ACCESS_KEY / QINIU_SECRET_KEY）");
        }
        // 空间在华南（z2）。autoRegion 会按空间查询实际区域，改区域不用改代码。
        BucketManager bucketManager = new BucketManager(
                Auth.create(accessKey, secretKey), new Configuration(Region.autoRegion()));
        List<StoredObject> result = new ArrayList<>();
        String marker = null;
        try {
            for (int page = 0; page < MAX_PAGES; page++) {
                FileListing listing = bucketManager.listFiles(bucket, prefix, marker, PAGE_SIZE, null);
                if (listing.items != null) {
                    for (FileInfo item : listing.items) {
                        result.add(new StoredObject(item.key, item.mimeType));
                    }
                }
                marker = listing.marker;
                if (isBlank(marker)) {
                    return result;
                }
            }
        } catch (QiniuException e) {
            int status = e.response == null ? -1 : e.response.statusCode;
            throw new CoverListingException("读取七牛封面目录失败（HTTP " + status + "）", e);
        }
        throw new CoverListingException("七牛封面目录分页超过 " + MAX_PAGES + " 页，已停止读取");
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
