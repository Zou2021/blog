package com.zou.blog.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.zou.blog.mapper.custom.MusicMapper;
import com.zou.blog.model.domain.Music;
import com.zou.blog.model.dto.NeteaseSong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestTemplate;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 博客音乐播放列表。
 *
 * <p>曲目可以有两种来源：直接填音频直链（例如自己七牛上的文件，最稳），
 * 或者给一个网易云歌曲 ID，由 {@link #resolveFromNetease} 拉取曲名/艺人/专辑/封面，
 * 并把外链地址填进去。外链不保证长期有效，所以 sourceId 一并存下来，
 * 将来失效时可以在后台点一下重新解析。</p>
 */
@Service
public class MusicService {

    private static final Logger log = LoggerFactory.getLogger(MusicService.class);

    public static final String MUSIC_CACHE_NAME = "music";

    /** 网易云歌曲详情，返回曲名、艺人、专辑和封面。 */
    private static final String NETEASE_DETAIL = "https://music.163.com/api/song/detail/?ids=[%s]";

    /** 网易云外链。播放时由它 302 到真正的音频文件。 */
    private static final String NETEASE_OUTER = "https://music.163.com/song/media/outer/url?id=%s.mp3";

    /** 网易云关键词搜索，只搜单曲（type=1）。 */
    private static final String NETEASE_SEARCH = "https://music.163.com/api/search/get/";

    /** 一次搜索最多带回多少条：后台是个挑歌的列表，多了反而不好翻。 */
    private static final int SEARCH_LIMIT = 20;

    /** 从 ID、完整链接或分享文案里都能取出歌曲 ID。 */
    private static final Pattern SONG_ID = Pattern.compile("(?:^|[^0-9])(\\d{4,16})(?:$|[^0-9])");

    private static final String BROWSER_UA = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) "
            + "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36";

    /** 搜索结果逐条探测可播性时的并发上限：20 条结果大约一两秒测完，又不至于把网易云打得太狠。 */
    private static final int PROBE_THREADS = 6;
    private static final long PROBE_BUDGET_SECONDS = 15;

    private final MusicMapper musicMapper;
    private final RestTemplate restTemplate;
    private final MusicPlaybackProbe playbackProbe;

    public MusicService(MusicMapper musicMapper, RestTemplate restTemplate, MusicPlaybackProbe playbackProbe) {
        this.musicMapper = musicMapper;
        this.restTemplate = restTemplate;
        this.playbackProbe = playbackProbe;
    }

    /** 前台播放列表：只取上架的，按 sort、id 排。 */
    @Cacheable(value = MUSIC_CACHE_NAME, key = "'playlist'")
    public List<Music> playlist() {
        QueryWrapper<Music> wrapper = new QueryWrapper<>();
        wrapper.eq("enabled", 1).orderByAsc("sort").orderByAsc("id");
        List<Music> list = musicMapper.selectList(wrapper);
        return list == null ? new ArrayList<Music>() : list;
    }

    /** 后台列表：全部曲目，可按曲名/艺人筛。 */
    public List<Music> findAll(String keyword) {
        QueryWrapper<Music> wrapper = new QueryWrapper<>();
        if (keyword != null && !keyword.trim().isEmpty()) {
            String like = keyword.trim();
            wrapper.and(w -> w.like("title", like).or().like("artist", like).or().like("album", like));
        }
        wrapper.orderByAsc("sort").orderByAsc("id");
        List<Music> list = musicMapper.selectList(wrapper);
        return list == null ? new ArrayList<Music>() : list;
    }

    public Music findById(Integer id) {
        return id == null ? null : musicMapper.selectById(id);
    }

    @CacheEvict(value = MUSIC_CACHE_NAME, allEntries = true)
    public void save(Music music) {
        normalize(music);
        Date now = new Date();
        if (music.getId() == null) {
            music.setCreateTime(now);
            music.setUpdateTime(now);
            musicMapper.insert(music);
        } else {
            music.setUpdateTime(now);
            musicMapper.updateById(music);
        }
    }

    @CacheEvict(value = MUSIC_CACHE_NAME, allEntries = true)
    public void delete(Integer id) {
        if (id != null) {
            musicMapper.deleteById(id);
        }
    }

    /** 上/下架。 */
    @CacheEvict(value = MUSIC_CACHE_NAME, allEntries = true)
    public void toggleEnabled(Integer id) {
        Music music = findById(id);
        if (music == null) {
            return;
        }
        music.setEnabled(music.getEnabled() != null && music.getEnabled() == 1 ? 0 : 1);
        music.setUpdateTime(new Date());
        musicMapper.updateById(music);
    }

    private void normalize(Music music) {
        if (music.getSort() == null) {
            music.setSort(0);
        }
        if (music.getEnabled() == null) {
            music.setEnabled(1);
        }
        if (music.getDuration() == null) {
            music.setDuration(0);
        }
        music.setArtist(trimToEmpty(music.getArtist()));
        music.setAlbum(trimToEmpty(music.getAlbum()));
        music.setCoverUrl(trimToEmpty(music.getCoverUrl()));
        music.setSourceId(trimToEmpty(music.getSourceId()));
        music.setTitle(trimToEmpty(music.getTitle()));
        music.setAudioUrl(trimToEmpty(music.getAudioUrl()));
    }

    private String trimToEmpty(String value) {
        return value == null ? "" : value.trim();
    }

    /**
     * 用网易云歌曲 ID 拉一首曲目的信息。
     *
     * <p>只在后台保存时调用一次，不在播放路径上——前台播放走的是存下来的 audioUrl，
     * 不依赖这个接口可用。拉不到就抛 IllegalArgumentException，由控制器转成提示。</p>
     */
    public Music resolveFromNetease(String input) {
        String songId = extractSongId(input);
        if (songId == null) {
            throw new IllegalArgumentException("没认出歌曲 ID，请填网易云歌曲 ID 或歌曲链接");
        }

        Music music = new Music();
        music.setSourceId(songId);
        music.setAudioUrl(String.format(NETEASE_OUTER, songId));

        try {
            HttpHeaders headers = new HttpHeaders();
            headers.set("User-Agent", BROWSER_UA);
            headers.set("Referer", "https://music.163.com/");
            ResponseEntity<Map> response = restTemplate.exchange(
                    String.format(NETEASE_DETAIL, songId), HttpMethod.GET,
                    new HttpEntity<>(headers), Map.class);

            Map body = response.getBody();
            List songs = body == null ? null : (List) body.get("songs");
            if (songs == null || songs.isEmpty()) {
                throw new IllegalArgumentException("这个 ID 查不到歌曲，确认一下是不是网易云的歌曲 ID");
            }
            Map song = (Map) songs.get(0);
            music.setTitle(text(song.get("name")));
            music.setArtist(artistNames((List) song.get("artists")));

            Map album = (Map) song.get("album");
            if (album != null) {
                music.setAlbum(text(album.get("name")));
                music.setCoverUrl(text(album.get("picUrl")));
            }
            music.setDuration(seconds(song.get("duration")));
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            // 拉不到元数据不代表不能播：外链照样能用，留空曲名让人自己补
            log.warn("网易云歌曲详情拉取失败，songId={}", songId, e);
            music.setTitle("");
        }
        return music;
    }

    /**
     * 这个地址对普通访客能不能完整播放（不带网易云 Cookie、取到的必须是整首），见 {@link MusicPlaybackProbe}。
     */
    public MusicPlaybackProbe.Result checkPlayback(String audioUrl, Integer durationSeconds) {
        return playbackProbe.probe(audioUrl, durationSeconds);
    }

    /**
     * 按关键词直接搜网易云，给后台一个可以挑的列表。
     *
     * <p>在此之前后台只认歌曲 ID/链接，得先去网易云找一遍再把 ID 贴回来。
     * 这里把这一步收进来：搜出来的每条都能一键添加。</p>
     *
     * <p>搜索接口本身不返回封面（只有 picId），所以拿到 ID 后再批量查一次详情
     * 补封面和版权标记；补不到不影响挑歌，列表照常显示。</p>
     *
     * @throws IllegalArgumentException 关键词为空或网易云那边没给出结果时，消息可直接展示
     */
    public List<NeteaseSong> searchNetease(String keyword) {
        if (keyword == null || keyword.trim().isEmpty()) {
            return new ArrayList<NeteaseSong>();
        }

        List<NeteaseSong> found = new ArrayList<NeteaseSong>();
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.set("User-Agent", BROWSER_UA);
            headers.set("Referer", "https://music.163.com/");
            headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);

            MultiValueMap<String, String> form = new LinkedMultiValueMap<String, String>();
            form.add("s", keyword.trim());
            form.add("type", "1");
            form.add("offset", "0");
            form.add("limit", String.valueOf(SEARCH_LIMIT));

            ResponseEntity<Map> response = restTemplate.exchange(NETEASE_SEARCH, HttpMethod.POST,
                    new HttpEntity<MultiValueMap<String, String>>(form, headers), Map.class);

            Map body = response.getBody();
            Object result = body == null ? null : body.get("result");
            List songs = result instanceof Map ? (List) ((Map) result).get("songs") : null;
            if (songs == null) {
                return found;
            }
            for (Object item : songs) {
                if (!(item instanceof Map)) {
                    continue;
                }
                Map song = (Map) item;
                String songId = text(song.get("id"));
                if (songId.isEmpty()) {
                    continue;
                }
                NeteaseSong candidate = new NeteaseSong();
                candidate.setSongId(songId);
                candidate.setTitle(text(song.get("name")));
                candidate.setArtist(artistNames((List) song.get("artists")));
                Object album = song.get("album");
                candidate.setAlbum(album instanceof Map ? text(((Map) album).get("name")) : "");
                candidate.setDuration(seconds(song.get("duration")));
                candidate.setDurationText(durationText(candidate.getDuration()));
                found.add(candidate);
            }
        } catch (Exception e) {
            log.warn("网易云搜索失败，keyword={}", keyword, e);
            throw new IllegalArgumentException("网易云搜索没成功，可能是那边限流或网络不通，过一会儿再试");
        }

        fillCovers(found);
        markAlreadyAdded(found);
        markPlayability(found);
        return found;
    }

    /**
     * 一键添加：按歌曲 ID 重新解析一遍再入库。
     *
     * <p>刻意不信任页面回传的曲名艺人，只收 ID——页面上的那份是搜索结果的快照，
     * 重新解析一次拿到的才是和直链导入完全一致的数据。</p>
     *
     * <p>注解打在这里而不是靠内部调用的 {@link #save}：同一个 bean 内部调用不过代理，
     * save 上的 CacheEvict 不会生效，前台播放列表会继续读到旧缓存。</p>
     *
     * @throws IllegalArgumentException 已经添加过、ID 不对、拉不到信息或访客放不了整首时，消息可直接展示
     */
    @CacheEvict(value = MUSIC_CACHE_NAME, allEntries = true)
    public Music addFromNetease(String source) {
        String songId = extractSongId(source);
        if (songId == null) {
            throw new IllegalArgumentException("没认出歌曲 ID，请重新搜索后再点添加");
        }

        List<Music> existing = findAll(null);
        for (Music music : existing) {
            if (songId.equals(music.getSourceId())) {
                throw new IllegalArgumentException("《" + music.getTitle() + "》已经在列表里了，不用重复添加");
            }
        }

        Music resolved = resolveFromNetease(songId);
        if (resolved.getTitle() == null || resolved.getTitle().trim().isEmpty()) {
            // 详情拉不到时 resolveFromNetease 会把曲名留空，这种半拉子数据不入库
            throw new IllegalArgumentException("这首歌的信息没拉下来，过一会儿再试，或者用下面的表单手工填");
        }

        MusicPlaybackProbe.Result playback = playbackProbe.probe(resolved.getAudioUrl(), resolved.getDuration());
        if (!playback.isPlayable()) {
            throw new IllegalArgumentException("《" + resolved.getTitle() + "》" + playback.getReason()
                    + "，没有添加。换一个版本，或者把完整音频传到自己的图床后用下面的表单填直链。");
        }

        int maxSort = 0;
        for (Music music : existing) {
            if (music.getSort() != null && music.getSort() > maxSort) {
                maxSort = music.getSort();
            }
        }
        resolved.setSort(maxSort + 1);
        resolved.setEnabled(1);
        save(resolved);
        return resolved;
    }

    /** 批量查详情补封面。补不到就算了，不影响挑歌。 */
    private void fillCovers(List<NeteaseSong> songs) {
        if (songs.isEmpty()) {
            return;
        }
        StringBuilder ids = new StringBuilder();
        for (NeteaseSong song : songs) {
            if (ids.length() > 0) {
                ids.append(',');
            }
            ids.append(song.getSongId());
        }
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.set("User-Agent", BROWSER_UA);
            headers.set("Referer", "https://music.163.com/");
            ResponseEntity<Map> response = restTemplate.exchange(
                    String.format(NETEASE_DETAIL, ids.toString()), HttpMethod.GET,
                    new HttpEntity<>(headers), Map.class);

            Map body = response.getBody();
            List details = body == null ? null : (List) body.get("songs");
            if (details == null) {
                return;
            }
            Map<String, Map> byId = new HashMap<String, Map>();
            for (Object item : details) {
                if (item instanceof Map) {
                    byId.put(text(((Map) item).get("id")), (Map) item);
                }
            }
            for (NeteaseSong song : songs) {
                Map detail = byId.get(song.getSongId());
                if (detail == null) {
                    continue;
                }
                Object album = detail.get("album");
                if (album instanceof Map) {
                    song.setCoverUrl(text(((Map) album).get("picUrl")));
                }
            }
        } catch (Exception e) {
            log.debug("网易云封面补全失败，忽略：ids={}", ids, e);
        }
    }

    /** 标出已经在播放列表里的，前端把按钮置灰，省得重复点。 */
    private void markAlreadyAdded(List<NeteaseSong> songs) {
        if (songs.isEmpty()) {
            return;
        }
        Set<String> owned = new HashSet<String>();
        for (Music music : findAll(null)) {
            if (music.getSourceId() != null && !music.getSourceId().isEmpty()) {
                owned.add(music.getSourceId());
            }
        }
        for (NeteaseSong song : songs) {
            song.setAlreadyAdded(owned.contains(song.getSongId()));
        }
    }

    /**
     * 逐条像访客一样试一下外链，标出放不了整首的。
     *
     * <p>以前看详情里的 fee：fee 不为 0 就标「版权受限」，把 fee=8（标准音质免费、外链给整首）的
     * 起风了也标成了受限；真正受限的 fee=1 在登录过网易云的浏览器里又能响 30 秒，看着像能用。</p>
     */
    private void markPlayability(List<NeteaseSong> songs) {
        List<NeteaseSong> pending = new ArrayList<NeteaseSong>();
        for (NeteaseSong song : songs) {
            if (!song.isAlreadyAdded()) {
                pending.add(song);
            }
        }
        if (pending.isEmpty()) {
            return;
        }
        ExecutorService pool = Executors.newFixedThreadPool(Math.min(PROBE_THREADS, pending.size()));
        try {
            List<Future<MusicPlaybackProbe.Result>> results = new ArrayList<Future<MusicPlaybackProbe.Result>>();
            for (NeteaseSong song : pending) {
                String url = String.format(NETEASE_OUTER, song.getSongId());
                Integer duration = song.getDuration();
                results.add(pool.submit(() -> playbackProbe.probe(url, duration)));
            }
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(PROBE_BUDGET_SECONDS);
            for (int i = 0; i < pending.size(); i++) {
                NeteaseSong song = pending.get(i);
                try {
                    long left = Math.max(1, deadline - System.nanoTime());
                    MusicPlaybackProbe.Result result = results.get(i).get(left, TimeUnit.NANOSECONDS);
                    song.setCopyrightRestricted(!result.isPlayable());
                    song.setRestrictionReason(result.getReason());
                } catch (Exception e) {
                    // 没测出来不代表不能放：不挡按钮，真正点添加时还会再测一次，放不了会拒绝
                    results.get(i).cancel(true);
                    log.debug("可播性探测超时或失败，songId={}", song.getSongId(), e);
                }
            }
        } finally {
            pool.shutdownNow();
        }
    }

    /** 多个艺人拼成 "周杰伦 / 温岚"。 */
    private String artistNames(List artists) {
        StringBuilder names = new StringBuilder();
        if (artists != null) {
            for (Object artist : artists) {
                if (!(artist instanceof Map)) {
                    continue;
                }
                if (names.length() > 0) {
                    names.append(" / ");
                }
                names.append(text(((Map) artist).get("name")));
            }
        }
        return names.toString();
    }

    /** 网易云的时长是毫秒。 */
    private Integer seconds(Object duration) {
        return duration instanceof Number ? ((Number) duration).intValue() / 1000 : 0;
    }

    /** 秒数转 3:58。 */
    public static String durationText(Integer seconds) {
        if (seconds == null || seconds <= 0) {
            return "—";
        }
        return seconds / 60 + ":" + (seconds % 60 < 10 ? "0" : "") + seconds % 60;
    }

    /** 从纯 ID、歌曲链接或分享文案里取出歌曲 ID，取不到返回 null。 */
    public static String extractSongId(String input) {
        if (input == null) {
            return null;
        }
        String trimmed = input.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.matches("\\d{4,16}")) {
            return trimmed;
        }
        Matcher matcher = SONG_ID.matcher(trimmed);
        return matcher.find() ? matcher.group(1) : null;
    }

    private String text(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }
}
