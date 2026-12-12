package com.ytalarm.app;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 用 YouTube 官方 RSS 取频道最新一条视频。
 * 免费、无需 API key、无配额限制，唯一代价是有几分钟到十几分钟的缓存延迟。
 */
final class Rss {

    static final class Video {
        final String id;
        final String title;
        final String published;
        /** 发布时间（毫秒时间戳），解析失败为 0 */
        final long publishedMillis;

        Video(String id, String title, String published, long publishedMillis) {
            this.id = id;
            this.title = title;
            this.published = published;
            this.publishedMillis = publishedMillis;
        }

        long ageMillis() {
            return publishedMillis <= 0 ? -1L : System.currentTimeMillis() - publishedMillis;
        }
    }

    private static final Pattern ENTRY = Pattern.compile("<entry>(.*?)</entry>", Pattern.DOTALL);
    private static final Pattern VIDEO_ID = Pattern.compile("<yt:videoId>([^<]+)</yt:videoId>");
    private static final Pattern TITLE = Pattern.compile("<title>([^<]*)</title>");
    private static final Pattern PUBLISHED = Pattern.compile("<published>([^<]*)</published>");

    private static final String[] TIME_PATTERNS = {
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ss"
    };

    private Rss() {
    }

    static Video latest(String channelId) {
        if (channelId == null || channelId.length() < 3) {
            return null;
        }
        String body = Net.get(
                "https://www.youtube.com/feeds/videos.xml?channel_id=" + channelId, 15000);
        Video v = parse(body);
        if (v == null) {
            // 频道级 feed 偶尔 404，退回上传播放列表 feed（UU + channelId 后 22 位）
            String uploads = "UU" + channelId.substring(2);
            body = Net.get(
                    "https://www.youtube.com/feeds/videos.xml?playlist_id=" + uploads, 15000);
            v = parse(body);
        }
        return v;
    }

    static Video parse(String body) {
        if (body == null) {
            return null;
        }
        Matcher e = ENTRY.matcher(body);
        while (e.find()) {
            String block = e.group(1);
            Matcher idm = VIDEO_ID.matcher(block);
            if (!idm.find()) {
                continue;
            }
            String id = idm.group(1).trim();
            if (id.isEmpty()) {
                continue;
            }
            String title = "";
            Matcher tm = TITLE.matcher(block);
            if (tm.find()) {
                title = unescape(tm.group(1));
            }
            String pub = "";
            Matcher pm = PUBLISHED.matcher(block);
            if (pm.find()) {
                pub = pm.group(1).trim();
            }
            return new Video(id, title, pub, parseTime(pub));
        }
        return null;
    }

    /** 解析 ISO8601（YouTube 用 +00:00 形式，也兼容 Z 结尾）。 */
    static long parseTime(String s) {
        if (s == null || s.isEmpty()) {
            return 0L;
        }
        for (String p : TIME_PATTERNS) {
            try {
                SimpleDateFormat f = new SimpleDateFormat(p, Locale.US);
                f.setTimeZone(TimeZone.getTimeZone("UTC"));
                f.setLenient(false);
                Date d = f.parse(s);
                if (d != null) {
                    return d.getTime();
                }
            } catch (Throwable ignored) {
                // 换下一种格式
            }
        }
        return 0L;
    }

    private static String unescape(String s) {
        return s.replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'");
    }
}
