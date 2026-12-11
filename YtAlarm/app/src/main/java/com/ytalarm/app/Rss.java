package com.ytalarm.app;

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

        Video(String id, String title, String published) {
            this.id = id;
            this.title = title;
            this.published = published;
        }
    }

    private static final Pattern ENTRY = Pattern.compile("<entry>(.*?)</entry>", Pattern.DOTALL);
    private static final Pattern VIDEO_ID = Pattern.compile("<yt:videoId>([^<]+)</yt:videoId>");
    private static final Pattern TITLE = Pattern.compile("<title>([^<]*)</title>");
    private static final Pattern PUBLISHED = Pattern.compile("<published>([^<]*)</published>");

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
                pub = pm.group(1);
            }
            return new Video(id, title, pub);
        }
        return null;
    }

    private static String unescape(String s) {
        return s.replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'");
    }
}
