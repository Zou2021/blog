package com.zou.blog.service.image;

import com.qiniu.common.QiniuException;
import com.qiniu.storage.BucketManager;
import com.qiniu.storage.Configuration;
import com.qiniu.storage.Region;
import com.qiniu.storage.UploadManager;
import com.qiniu.storage.model.FileInfo;
import com.qiniu.storage.model.FileListing;
import com.qiniu.util.Auth;
import com.qiniu.util.StringMap;
import com.zou.blog.config.QiniuCoverProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/** 七牛上的图片读写。凭证只在服务器上签发，浏览器拿不到 AK/SK，也拿不到上传凭证。 */
@Component
public class QiniuImageObjectStore implements ImageObjectStore {

    /** 凭证只用这一次，给够慢网速下传 20 MB 的时间即可。 */
    private static final long TOKEN_TTL_SECONDS = 600;
    private static final int PAGE_SIZE = 1000;
    /** 防止游标异常时无限翻页。img/ 现在不到 500 个文件。 */
    private static final int MAX_PAGES = 50;

    private final com.github.benmanes.caffeine.cache.Cache<String,List<StoredImage>> inventories =
            com.github.benmanes.caffeine.cache.Caffeine.newBuilder().maximumSize(8)
                    .expireAfterWrite(60,java.util.concurrent.TimeUnit.SECONDS).build();

    private final QiniuCoverProperties properties;

    public QiniuImageObjectStore(QiniuCoverProperties properties) {
        this.properties = properties;
    }

    @Override
    public void put(String bucket, String key, byte[] content, String contentType) {
        Auth auth = auth();
        // insertOnly：对象名是随机 uuid，理论上不会撞；万一撞了宁可失败也不覆盖已发布文章里的图。
        // mimeLimit：七牛那边再按内容校验一次，只收图片。
        StringMap policy = new StringMap()
                .put("insertOnly", 1)
                .put("mimeLimit", "image/*")
                .put("fsizeLimit", properties.getImage().getMaxBytes());
        String token = auth.uploadToken(bucket, key, TOKEN_TTL_SECONDS, policy);
        // 空间在华南（z2）。autoRegion 会按空间查询实际区域，改区域不用改代码。
        UploadManager uploader = new UploadManager(new Configuration(Region.autoRegion()));
        try {
            uploader.put(content, key, token, null, contentType, false);
            inventories.invalidateAll();
        } catch (QiniuException e) {
            throw new ImageUploadException("上传七牛失败（HTTP " + status(e) + "）", e);
        }
    }

    @Override
    public List<StoredImage> list(String bucket, String prefix) {
        return inventories.get(bucket + "\n" + prefix, ignored -> loadInventory(bucket,prefix));
    }

    private List<StoredImage> loadInventory(String bucket,String prefix) {
        BucketManager bucketManager = new BucketManager(auth(), new Configuration(Region.autoRegion()));
        List<StoredImage> result = new ArrayList<>();
        String marker = null;
        try {
            for (int page = 0; page < MAX_PAGES; page++) {
                FileListing listing = bucketManager.listFiles(bucket, prefix, marker, PAGE_SIZE, null);
                if (listing.items != null) {
                    for (FileInfo item : listing.items) {
                        // putTime 单位是 100 纳秒
                        result.add(new StoredImage(item.key, item.fsize, item.putTime / 10_000, item.mimeType));
                    }
                }
                marker = listing.marker;
                if (isBlank(marker)) {
                    result.sort(java.util.Comparator.comparingLong(StoredImage::getPutTime).reversed().thenComparing(StoredImage::getKey));
                    return java.util.Collections.unmodifiableList(result);
                }
            }
        } catch (QiniuException e) {
            throw new ImageUploadException("读取七牛目录失败（HTTP " + status(e) + "）", e);
        }
        throw new ImageUploadException("七牛目录分页超过 " + MAX_PAGES + " 页，已停止读取");
    }

    @Override
    public void delete(String bucket, String key) {
        try {
            new BucketManager(auth(), new Configuration(Region.autoRegion())).delete(bucket, key);
            inventories.invalidateAll();
        } catch (QiniuException e) {
            if (status(e) == 612) {
                inventories.invalidateAll();
                return; // 已经不存在，删除的目的已达到
            }
            throw new ImageUploadException("删除七牛文件失败（HTTP " + status(e) + "）", e);
        }
    }

    private Auth auth() {
        String accessKey = properties.getAccessKey();
        String secretKey = properties.getSecretKey();
        if (isBlank(accessKey) || isBlank(secretKey)) {
            throw new ImageUploadException("服务器未配置七牛密钥（QINIU_ACCESS_KEY / QINIU_SECRET_KEY）");
        }
        return Auth.create(accessKey, secretKey);
    }

    private static int status(QiniuException e) {
        return e.response == null ? -1 : e.response.statusCode;
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
